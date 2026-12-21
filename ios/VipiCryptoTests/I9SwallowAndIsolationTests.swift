import Foundation
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class I9SwallowAndIsolationTests: XCTestCase {
    private final class NoOpReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        func authorizationStatus() async -> UNAuthorizationStatus { .authorized }
        func requestAlertAndSoundAuthorization() async throws -> Bool { true }
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    private final class StubTransport: ChatTransport, @unchecked Sendable {
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            try JSONDecoder().decode(type, from: Data("{}".utf8))
        }
    }

    private func makeIsolatedPronunciationStore(
        label: String
    ) throws -> (store: NativePronunciationStore, root: URL, suite: String, defaults: UserDefaults) {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-i9-\(label)-\(UUID().uuidString)", isDirectory: true)
        let suite = "vipi.i9.\(label).\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let storage = NativePronunciationStorage(
            corePacksDirectory: root.appendingPathComponent("PronunciationPacks", isDirectory: true),
            bucketCacheDirectory: root.appendingPathComponent("PronunciationBuckets", isDirectory: true)
        )
        let store = NativePronunciationStore(storage: storage, defaults: defaults)
        return (store, root, suite, defaults)
    }

    private func loadFixture(named name: String) throws -> Data {
        let url = try XCTUnwrap(
            Bundle(for: Self.self).url(forResource: "pronunciation-vectors-v1", withExtension: "json")
        )
        let root = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let fixtures = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        let entry = try XCTUnwrap(fixtures.first { ($0["name"] as? String) == name })
        let hex = try XCTUnwrap(entry["vpack_hex"] as? String)
        var bytes = [UInt8]()
        bytes.reserveCapacity(hex.count / 2)
        var index = hex.startIndex
        while index < hex.endIndex {
            let next = hex.index(index, offsetBy: 2)
            bytes.append(try XCTUnwrap(UInt8(hex[index..<next], radix: 16)))
            index = next
        }
        return Data(bytes)
    }

    func testAccountDeletionEraseLocalClearsOnlyInjectedPronunciationStore() async throws {
        let (target, targetRoot, targetSuite, targetDefaults) = try makeIsolatedPronunciationStore(label: "target")
        let (untouched, untouchedRoot, untouchedSuite, untouchedDefaults) = try makeIsolatedPronunciationStore(
            label: "untouched")
        let savedSharedOfflineOnly = UserDefaults.standard.object(
            forKey: NativePronunciationStore.offlineOnlyDefaultsKey)
        let savedGrant = try? NotificationAccess.grant()
        let savedKeychain = ["session", "pending-sign-in", "pending-identity-link"].map {
            ($0, try? KeychainStore.read(account: $0))
        }
        let savedDefaultsKeys = [
            "onboardingStep", "knownLanguage", "targetLanguage", "immersionMode", "guestMode",
            "full-message-gestures-v1-seen", "voiceNoteCaptionsEnabled", "invitationUsername",
            "pendingNotificationPreviews", AuthenticationManager.ephemeralNextSignInKey
        ]
        let savedDefaults: [(String, Any?)] = savedDefaultsKeys.map { ($0, UserDefaults.standard.object(forKey: $0)) }
        defer {
            targetDefaults.removePersistentDomain(forName: targetSuite)
            untouchedDefaults.removePersistentDomain(forName: untouchedSuite)
            try? FileManager.default.removeItem(at: targetRoot)
            try? FileManager.default.removeItem(at: untouchedRoot)
            if let savedSharedOfflineOnly {
                UserDefaults.standard.set(
                    savedSharedOfflineOnly, forKey: NativePronunciationStore.offlineOnlyDefaultsKey)
            } else {
                UserDefaults.standard.removeObject(forKey: NativePronunciationStore.offlineOnlyDefaultsKey)
            }
            if let savedGrant {
                try? NotificationAccess.authorize(savedGrant)
            } else {
                try? NotificationAccess.revoke()
            }
            for (key, data) in savedKeychain {
                if let data { try? KeychainStore.save(data, account: key) } else { KeychainStore.delete(account: key) }
            }
            for (key, value) in savedDefaults {
                if let value {
                    UserDefaults.standard.set(value, forKey: key)
                } else {
                    UserDefaults.standard.removeObject(forKey: key)
                }
            }
        }

        let arData = try loadFixture(named: "ar_bucket_single_term")
        let bloom = VpackBloomFilter.build(language: "ar", canonicalKeys: ["نعم"], bitCount: 2_048, hashCount: 7)
        try target.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: 512)
        _ = try target.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "1b9")
        target.offlineOnly = true

        try untouched.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: 512)
        _ = try untouched.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "1b9")
        untouched.offlineOnly = true

        let sentinelKey = NativePronunciationStore.offlineOnlyDefaultsKey
        UserDefaults.standard.set(true, forKey: sentinelKey)

        let record = DeletionRecord(
            account: UUID(),
            userID: "user_i9_erase_\(UUID().uuidString)",
            secret: String(repeating: "x", count: 43),
            createdAt: Date(),
            phase: .requested
        )
        try await AccountDeletion.eraseLocal(
            record, reminderCenter: NoOpReminderCenter(), pronunciationStore: target)

        XCTAssertFalse(target.offlineOnly)
        XCTAssertNil(targetDefaults.object(forKey: sentinelKey))
        XCTAssertNil(target.storage.loadBloomFilter(language: "ar"))
        XCTAssertTrue(target.storage.cachedBucketRelativePaths().isEmpty)

        XCTAssertTrue(untouched.offlineOnly, "Unrelated store must remain untouched")
        XCTAssertNotNil(untouched.storage.loadBloomFilter(language: "ar"))
        XCTAssertFalse(untouched.storage.cachedBucketRelativePaths().isEmpty)
        XCTAssertEqual(
            UserDefaults.standard.object(forKey: sentinelKey) as? Bool, true,
            "Injecting an isolated PronunciationStorage must not mutate UserDefaults.standard offlineOnly")
    }

    func testAuthenticationSignOutLocallyClearsOnlyInjectedPronunciationStore() throws {
        let (target, targetRoot, targetSuite, targetDefaults) = try makeIsolatedPronunciationStore(label: "so-target")
        let (untouched, untouchedRoot, untouchedSuite, untouchedDefaults) = try makeIsolatedPronunciationStore(
            label: "so-untouched")
        let savedKeychain = ["session", "pending-sign-in", "pending-identity-link"].map {
            ($0, try? KeychainStore.read(account: $0))
        }
        let savedDefaultsKeys = [
            "invitationUsername", "pendingNotificationPreviews", AuthenticationManager.ephemeralNextSignInKey
        ]
        let savedDefaults: [(String, Any?)] = savedDefaultsKeys.map { ($0, UserDefaults.standard.object(forKey: $0)) }
        defer {
            targetDefaults.removePersistentDomain(forName: targetSuite)
            untouchedDefaults.removePersistentDomain(forName: untouchedSuite)
            try? FileManager.default.removeItem(at: targetRoot)
            try? FileManager.default.removeItem(at: untouchedRoot)
            for (key, data) in savedKeychain {
                if let data { try? KeychainStore.save(data, account: key) } else { KeychainStore.delete(account: key) }
            }
            for (key, value) in savedDefaults {
                if let value {
                    UserDefaults.standard.set(value, forKey: key)
                } else {
                    UserDefaults.standard.removeObject(forKey: key)
                }
            }
        }

        let arData = try loadFixture(named: "ar_bucket_single_term")
        let bloom = VpackBloomFilter.build(language: "ar", canonicalKeys: ["نعم"], bitCount: 2_048, hashCount: 7)
        try target.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: 512)
        _ = try target.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "1b9")

        try untouched.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: 512)
        _ = try untouched.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "1b9")

        let auth = AuthenticationManager(
            qualificationKeychainRead: { _ in nil },
            qualificationKeychainSave: { _, _ in }
        )
        auth.signOutLocally(pronunciationStore: target)

        XCTAssertTrue(target.storage.cachedBucketRelativePaths().isEmpty)
        XCTAssertNil(target.storage.loadBloomFilter(language: "ar"))

        XCTAssertFalse(untouched.storage.cachedBucketRelativePaths().isEmpty)
        XCTAssertNotNil(untouched.storage.loadBloomFilter(language: "ar"))
    }

    func testVoiceMessageRecorderDelayedTeardownRespectsNewerSessionGeneration() async {
        final class Owner {}
        let owner = Owner()
        var deactivationCount = 0
        AudioSessionCoordinator.endCall(owner: owner)
        AudioSessionCoordinator.deactivateActionForTesting = { deactivationCount += 1 }
        addTeardownBlock {
            AudioSessionCoordinator.endCall(owner: owner)
            AudioSessionCoordinator.deactivateActionForTesting = nil
        }

        // Recorder #1 activates generation G1; Recorder #2 supersedes with G2 before Recorder #1 deallocates.
        var recorder1: VoiceMessageRecorder? = VoiceMessageRecorder()
        let gen1 = AudioSessionCoordinator.markNonCallAudioActivated()
        recorder1?.simulateOwnedSessionForTesting(generation: gen1)

        var recorder2: VoiceMessageRecorder? = VoiceMessageRecorder()
        let gen2 = AudioSessionCoordinator.markNonCallAudioActivated()
        XCTAssertNotEqual(gen1, gen2)
        recorder2?.simulateOwnedSessionForTesting(generation: gen2)

        // Deallocating Recorder #1 triggers ResourceBox.teardown() with gen1 -> MUST NOT deactivate gen2!
        recorder1 = nil
        try? await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(deactivationCount, 0, "Delayed Recorder #1 teardown must not deactivate Recorder #2's session")

        // Deallocating Recorder #2 triggers ResourceBox.teardown() with gen2 -> MUST deactivate normally!
        recorder2 = nil
        let deadline = ContinuousClock.now + .seconds(1)
        while deactivationCount < 1 && ContinuousClock.now < deadline {
            try? await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertEqual(deactivationCount, 1)
    }

    func testClearOutsidePreviewsIfMatchingRequiresAttachedMatchingChat() async throws {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-i9-push-\(UUID().uuidString)", isDirectory: true)
        let account = UUID()
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let chat = ChatSession(
            qualificationAPI: StubTransport(),
            userID: "user_i9_push",
            ready: true,
            profile: ChatProfile(id: account, username: "i9push", display_name: "I9"),
            vault: vault
        )
        chat.core = core
        let savedGrant = try? NotificationAccess.grant()
        var clearCount = 0
        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .authorized) },
            registerRemoteNotificationsHandler: {},
            removeDeliveredNotificationsHandler: { clearCount += 1 },
            resetBadgeCountHandler: {}
        )
        defer {
            push.detach(forcePushKitDetach: true)
            try? chat.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
            if let savedGrant {
                try? NotificationAccess.authorize(savedGrant)
            } else {
                try? NotificationAccess.revoke()
            }
        }

        // Detached PushNotifications (`chat == nil`) MUST NOT clear previews for an unattached chat.
        XCTAssertNil(push.attachedChatForTesting)
        push.clearOutsidePreviewsIfMatching(chat)
        XCTAssertEqual(clearCount, 0, "clearOutsidePreviewsIfMatching must require chat === target (not chat == nil)")

        // Attached to matching chat -> MUST clear previews.
        await push.attach(chat)
        XCTAssertTrue(push.attachedChatForTesting === chat)
        push.clearOutsidePreviewsIfMatching(chat)
        XCTAssertEqual(clearCount, 1)
    }

    func testGroupsV2BlockedReadFailsClosedInBroadcastAndReplay() throws {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-i9-grp-\(UUID().uuidString)", isDirectory: true)
        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)
        let membership = GroupsMembership(vault: vault)
        let senderKeys = GroupsV2SenderKeys(vault: vault, core: core)
        let worker = GroupsV2CryptoWorker(
            account: account, deviceID: core.device.id, store: store, membership: membership, senderKeys: senderKeys)
        defer {
            worker.debugBlockedReadError = nil
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let memberA = GroupMember(
            user_id: account, display_name: "A", username: "a", role: .owner, joined_epoch: 1,
            device_id: core.device.id)
        let memberB = GroupMember(
            user_id: peer, display_name: "B", username: "b", role: .member, joined_epoch: 1,
            device_id: UUID())
        let snapshot = GroupSnapshot(
            id: groupID, title: "I9 Group", epoch: 1, state: "active",
            members: [memberA, memberB], invitations: [], protocol_version: 2)
        let approved = GroupApprovedRoster(
            group_id: groupID, revision: 1,
            members: [.init(user_id: account, role: .owner), .init(user_id: peer, role: .member)],
            epoch: 1)
        try vault.transaction {
            try vault.put("group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(approved))
        }

        let createdAt = ISO8601DateFormatter().string(from: Date())
        let expiresAt = ISO8601DateFormatter().string(from: Date().addingTimeInterval(3600))
        let item = GroupBroadcastItem(
            seq: 1, message_id: UUID(), sender_id: peer, sender_device_id: memberB.device_id!,
            epoch: 1, kind: "message", cipher_type: GroupsV2SenderKeys.senderKeyCipherType,
            ciphertext: Data(repeating: 0xAA, count: 64), attachment_ids: [], silent: false,
            created_at: createdAt, expires_at: expiresAt)
        let quarantined = GroupV2QuarantinedBroadcast(
            group_id: groupID, seq: item.seq, message_id: item.message_id, sender_id: item.sender_id,
            sender_device_id: item.sender_device_id, epoch: item.epoch, kind: item.kind,
            cipher_type: item.cipher_type, ciphertext: item.ciphertext, attachment_ids: item.attachment_ids,
            silent: item.silent, created_at: item.created_at, expires_at: item.expires_at,
            quarantined_at_ms: nowMs)
        try senderKeys.quarantineBroadcast(quarantined)

        let injectedError = MessageVault.Failure.database(10)
        worker.debugBlockedReadError = injectedError

        // 1. processBroadcastPage must pass initialState and fail closed at the `blocked` read.
        var pageError: Error?
        do {
            _ = try worker.processBroadcastPage(items: [item], group: snapshot, blockedSnapshot: [], nowMs: nowMs)
        } catch {
            pageError = error
        }
        guard case .some(.database(10)) = pageError as? MessageVault.Failure else {
            return XCTFail(
                "Expected sqlite(10) from processBroadcastPage blocked read, got \(String(describing: pageError))"
            )
        }

        // 2. replayPendingQuarantined must fail closed at the `blocked` read and keep the queued entry intact.
        var replayError: Error?
        do {
            _ = try worker.replayPendingQuarantined(group: snapshot, blockedSnapshot: [], nowMs: nowMs)
        } catch {
            replayError = error
        }
        guard case .some(.database(10)) = replayError as? MessageVault.Failure else {
            return XCTFail(
                "Expected sqlite(10) from replayPendingQuarantined blocked read, got \(String(describing: replayError))"
            )
        }
        XCTAssertEqual(
            try senderKeys.quarantinedBroadcasts(groupID: groupID, senderID: nil).count, 1,
            "Failed blocked read during quarantine replay must NOT purge the quarantined broadcast"
        )

        // 3. Clearing the fault proves initialState & quarantine lookups are healthy and only the blocked read threw.
        worker.debugBlockedReadError = nil
        XCTAssertNoThrow(
            try worker.processBroadcastPage(items: [item], group: snapshot, blockedSnapshot: [], nowMs: nowMs)
        )
    }
}
