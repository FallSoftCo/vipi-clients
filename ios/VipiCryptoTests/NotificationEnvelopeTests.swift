import Foundation
import XCTest
import VipiCore
@testable import Vipi

final class NotificationEnvelopeTests: XCTestCase {
    func testFirstConversationAcrossTwoConnectionsCommitsBeforePresentation() throws {
        let friend = UUID(), account = UUID(), now = Int64(Date().timeIntervalSince1970 * 1000)
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            for id in [friend, account] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let friendVault = try MessageVault(account: friend, directory: root)
        let appVault = try MessageVault(account: account, directory: root)
        let sender = try MessagingCore(vault: friendVault)
        let receiver = try MessagingCore(vault: appVault)
        let history = try ConversationHistory(vault: appVault)
        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -2))
        try appVault.transaction {
            try appVault.put("local", "registered-device", Data(receiver.device.id.uuidString.lowercased().utf8))
            try appVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(appVault, peer: friend)
        }
        let grant = NotificationGrant(
            account: account, epoch: consent.epoch,
            key: try XCTUnwrap(KeychainStore.read(account: "messages-" + account.uuidString.lowercased())))
        let extensionVault = try MessageVault(account: account, directory: root, previewKey: grant.key)
        let publication = try receiver.keys.publication(now: now)
        let request = UUID()
        let keys = ClaimedKeys(
            request_id: request, user_id: account, device_id: receiver.device.id, signal_device_id: 1,
            registration_id: publication.registration_id, identity_key: publication.identity_key,
            signed: publication.signed, one_time: publication.one_time[0])
        _ = try sender.keys.establish(peer: account, requestID: request, response: keys)
        let messages = try ["See you outside.", "Coffee at six?"].enumerated().map { index, text in
            try sender.queue(
                id: UUID(), peer: account, text: text, createdAt: now + Int64(index), now: now + Int64(index))
        }
        let date = ISO8601DateFormatter()
        date.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let wire = messages.map { routed in
            RoutedMessage.Received(
                id: routed.envelope.id, sender_id: friend, sender_device_id: sender.device.id,
                recipient_device_id: receiver.device.id,
                created_at: date.string(from: Date(timeIntervalSince1970: Double(routed.envelope.createdAt) / 1000)),
                cipher_type: routed.envelope.type, ciphertext: routed.envelope.ciphertext,
                group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        }
        let match = NotificationEnvelope(
            id: wire[1].id, peer: friend, display_name: "Sam", accepted_at: Double(now) / 1000, messages: wire)
        XCTAssertThrowsError(try match.preview(grant: grant, vault: extensionVault, device: receiver.device) { nil })
        XCTAssertEqual(try receiver.journal.pendingReceipts(), [])
        let preview = try match.preview(grant: grant, vault: extensionVault, device: receiver.device) { grant }
        XCTAssertEqual(preview.0, "Sam")
        XCTAssertEqual(preview.1, "Coffee at six?")
        XCTAssertEqual(Set(try receiver.journal.pendingReceipts()), Set(wire.map(\.id)))
        XCTAssertEqual(try history.threads().first?.unread, 2)
        XCTAssertEqual(try history.messages(peer: friend).map(\.text), ["Coffee at six?", "See you outside."])
        let duplicate = try match.preview(grant: grant, vault: extensionVault, device: receiver.device) { grant }
        XCTAssertTrue(duplicate.repeated)
        XCTAssertEqual(duplicate.body, preview.body)
        XCTAssertEqual(try history.threads().first?.unread, 2)
        // The extension resolves the peer override from the same encrypted vault and
        // may render learned equivalents without starting a model or recording a lesson.
        let language = NotificationLanguage(source: "en", target: "es", full: false)
        try ConversationLanguageStore(vault: appVault).set(.direct(friend), target: "fr")
        try appVault.transaction {
            try appVault.put("local", "notification-language", JSONEncoder().encode(language))
            let key = appVault.opaqueID(
                scope: "introduced-word-v1", value: ["en", "fr", "coffee"].joined(separator: "\u{0}"))
            let word = IntroducedWord(source: "en", target: "fr", key: "coffee", translation: "café", reading: nil)
            try appVault.put("introduced-word", key, JSONEncoder().encode(word))
        }
        let shallow = try XCTUnwrap(
            match.preview(grant: grant, vault: extensionVault, device: receiver.device) { grant }.immersion)
        XCTAssertEqual(shallow.language.target, "fr")
        XCTAssertEqual(shallow.face(prediction: nil), "café at six?")
        try appVault.transaction {
            let deep = NotificationLanguage(source: "en", target: "es", full: true)
            try appVault.put("local", "notification-language", JSONEncoder().encode(deep))
        }
        XCTAssertNotEqual(
            try match.currentLanguage(grant: grant, vault: extensionVault, device: receiver.device) { grant },
            shallow.language)
        let deep = try XCTUnwrap(
            match.preview(grant: grant, vault: extensionVault, device: receiver.device) { grant }.immersion)
        XCTAssertTrue(deep.language.full)
        XCTAssertEqual(deep.face(prediction: "Un café à six heures ?"), "Un café à six heures ?")
        XCTAssertEqual(deep.face(prediction: nil), "Coffee at six?")
        XCTAssertThrowsError(
            try match.currentLanguage(grant: grant, vault: extensionVault, device: receiver.device) { nil })
        try appVault.transaction { try appVault.put("blocked", friend.uuidString.lowercased(), Data([1])) }
        XCTAssertThrowsError(
            try match.currentLanguage(grant: grant, vault: extensionVault, device: receiver.device) { grant })
        try appVault.transaction {
            try appVault.remove("blocked", friend.uuidString.lowercased())
            try appVault.put("local", "outside-previews", Data([0]))
        }
        XCTAssertThrowsError(try match.preview(grant: grant, vault: extensionVault, device: receiver.device) { grant })
        try appVault.transaction { try appVault.put("local", "outside-previews", JSONEncoder().encode(consent)) }
        try history.markRead(friend)
        try appVault.transaction { try appVault.remove("notification-shown", friend.uuidString.lowercased()) }
        XCTAssertThrowsError(try match.preview(grant: grant, vault: extensionVault, device: receiver.device) { grant })
    }

    func testOfflineDeepCacheRequiresExactMessageSourceAndPair() throws {
        let account = UUID(), peer = UUID(), id = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let vault = try MessageVault(account: account, directory: root)
        let original = "The library opens at nine."
        let language = NotificationLanguage(source: "en", target: "es", full: true)
        try vault.transaction {
            XCTAssertNil(try NotificationImmersion.plan(vault: vault, peer: peer, id: id, original: original))
            try vault.put("local", "notification-language", JSONEncoder().encode(language))
            let value = FullMessageTranslation(
                original: original, practiceText: "La biblioteca abre a las nueve.",
                meaningText: original, inputLanguage: "en", practiceLanguage: "es", meaningLanguage: "en")
            let policy = MessageTranslationCache.policy(full: true)
            let key = MessageTranslationCache.key(
                policy: policy, messageID: id.uuidString, source: "en",
                target: "es", inputLanguage: nil, text: original)
            let record = MessageTranslationCache.Record(
                policy: policy, messageID: id.uuidString, source: "en", target: "es", value: value)
            try vault.put("full-message-translation", key, JSONEncoder().encode(record))
            let hit = try XCTUnwrap(NotificationImmersion.plan(vault: vault, peer: peer, id: id, original: original))
            XCTAssertNil(hit.request)
            XCTAssertEqual(hit.face(prediction: nil), value.practiceText)
            XCTAssertNil(
                try NotificationImmersion.plan(vault: vault, peer: peer, id: UUID(), original: original)?.cached)
            XCTAssertNil(
                try NotificationImmersion.plan(vault: vault, peer: peer, id: id, original: "A different original.")?
                    .cached)
        }
        try ConversationLanguageStore(vault: vault).set(.direct(peer), target: "fr")
        try vault.transaction {
            XCTAssertNil(try NotificationImmersion.plan(vault: vault, peer: peer, id: id, original: original)?.cached)
            XCTAssertNil(
                try NotificationImmersion.plan(
                    vault: vault, peer: peer, id: id, original: String(repeating: "x", count: 513)))
        }
    }

    func testPreviewDeadlineFallsBackWhileModelIsStillBusy() async {
        let clock = ContinuousClock()
        let start = clock.now
        let value = await NotificationImmersion.boundedPrediction(timeout: .milliseconds(20)) {
            try? await Task.sleep(for: .seconds(4))
            return "late"
        }
        XCTAssertNil(value)
        XCTAssertLessThan(start.duration(to: clock.now), .seconds(1))
    }

    func testOnlyInterruptedFirstCreationMayRecoverAnAbsentCanonicalDatabase() throws {
        let id = UUID(), name = id.uuidString.lowercased()
        defer {
            for prefix in ["messages-", "messages-initializing-", "notification-store-location-"] {
                KeychainStore.delete(account: prefix + name)
            }
            for root in [NotificationAccess.legacyRoot, NotificationAccess.root].compactMap({ $0 }) {
                try? FileManager.default.removeItem(at: root.appendingPathComponent(name))
            }
        }
        try KeychainStore.save(Data(repeating: 7, count: 32), account: "messages-" + name)
        XCTAssertThrowsError(try MessageVault(account: id))
        try KeychainStore.save(Data([1]), account: "messages-initializing-" + name)
        let created = try MessageVault(account: id)
        XCTAssertNotNil(try created.transaction { try created.notificationConsent() })
        XCTAssertNil(try KeychainStore.read(account: "messages-initializing-" + name))
        let folder = created.url.deletingLastPathComponent()
        try created.close()
        try FileManager.default.removeItem(at: folder)
        XCTAssertThrowsError(try MessageVault(account: id))
    }

    func testPinnedVaultLocationSurvivesRestartAndMissingEntitlement() throws {
        let id = UUID(), root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let legacy = root.appendingPathComponent("legacy"), shared = root.appendingPathComponent("shared")
        let name = id.uuidString.lowercased()
        defer {
            KeychainStore.delete(account: "notification-store-location-" + name)
            try? FileManager.default.removeItem(at: root)
        }
        let old = legacy.appendingPathComponent(name)
        try FileManager.default.createDirectory(at: old, withIntermediateDirectories: true)
        for name in ["messages.sqlite", "messages.sqlite-wal", "messages.sqlite-shm"] {
            try Data(name.utf8).write(to: old.appendingPathComponent(name))
        }
        XCTAssertEqual(try NotificationAccess.storageRoot(for: id, shared: nil, legacy: legacy), legacy)
        XCTAssertEqual(try NotificationAccess.storageRoot(for: id, shared: shared, legacy: legacy), shared)
        XCTAssertEqual(try NotificationAccess.storageRoot(for: id, shared: shared, legacy: legacy), shared)
        XCTAssertThrowsError(try NotificationAccess.storageRoot(for: id, shared: nil, legacy: legacy))
        XCTAssertFalse(FileManager.default.fileExists(atPath: old.path))
        for file in ["messages.sqlite", "messages.sqlite-wal", "messages.sqlite-shm"] {
            XCTAssertEqual(
                try Data(contentsOf: shared.appendingPathComponent(name).appendingPathComponent(file)), Data(file.utf8))
        }
    }

    func testLegacyVaultKeepsGenericPreviewUntilExplicitChoice() throws {
        let account = UUID(), root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }
        let initial = try MessageVault(account: account, directory: root)
        try initial.transaction {
            XCTAssertNotNil(try initial.notificationConsent())
            try initial.remove("local", "outside-previews")
            try initial.put("local", "foreground-previews", Data([1]))
        }
        try initial.close()
        let upgraded = try MessageVault(account: account, directory: root)
        try upgraded.transaction {
            XCTAssertNil(try upgraded.notificationConsent())
            XCTAssertEqual(try upgraded.get("local", "foreground-previews"), Data([1]))
        }
    }

    func testUnacceptedMessageRequestSuppressesPreviewTextAndImmersion() throws {
        let stranger = UUID(), account = UUID(), now = Int64(Date().timeIntervalSince1970 * 1000)
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            for id in [stranger, account] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let strangerVault = try MessageVault(account: stranger, directory: root)
        let appVault = try MessageVault(account: account, directory: root)
        let sender = try MessagingCore(vault: strangerVault)
        let receiver = try MessagingCore(vault: appVault)
        _ = try ConversationHistory(vault: appVault)
        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -2))
        try appVault.transaction {
            try appVault.put("local", "registered-device", Data(receiver.device.id.uuidString.lowercased().utf8))
            try appVault.put("local", "outside-previews", JSONEncoder().encode(consent))
        }
        let grant = NotificationGrant(
            account: account, epoch: consent.epoch,
            key: try XCTUnwrap(KeychainStore.read(account: "messages-" + account.uuidString.lowercased())))
        let extensionVault = try MessageVault(account: account, directory: root, previewKey: grant.key)
        let publication = try receiver.keys.publication(now: now)
        let request = UUID()
        let keys = ClaimedKeys(
            request_id: request, user_id: account, device_id: receiver.device.id, signal_device_id: 1,
            registration_id: publication.registration_id, identity_key: publication.identity_key,
            signed: publication.signed, one_time: publication.one_time[0])
        _ = try sender.keys.establish(peer: account, requestID: request, response: keys)
        let routed = try sender.queue(
            id: UUID(), peer: account, text: "Unsolicited secret text", createdAt: now, now: now)
        let date = ISO8601DateFormatter()
        date.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let wire = RoutedMessage.Received(
            id: routed.envelope.id, sender_id: stranger, sender_device_id: sender.device.id,
            recipient_device_id: receiver.device.id,
            created_at: date.string(from: Date(timeIntervalSince1970: Double(routed.envelope.createdAt) / 1000)),
            cipher_type: routed.envelope.type, ciphertext: routed.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let match = NotificationEnvelope(
            id: wire.id, peer: stranger, display_name: "Stranger", accepted_at: Double(now) / 1000, messages: [wire])
        let preview = try match.preview(grant: grant, vault: extensionVault, device: receiver.device) { grant }
        XCTAssertEqual(preview.sender, String(localized: "Vipi"))
        XCTAssertEqual(preview.body, String(localized: "New message request"))
        XCTAssertNotEqual(preview.body, "Unsolicited secret text")
        XCTAssertNil(preview.immersion)
    }
}
