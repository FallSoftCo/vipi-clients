import Foundation
import XCTest
@testable import Vipi

@MainActor final class AccountDeletionTests: XCTestCase {
    private final class Store: DeletionStore {
        var record: DeletionRecord?
        var failSave = false
        var failLoad = false
        func load() throws -> DeletionRecord? {
            if failLoad { throw CocoaError(.fileReadUnknown) }
            return record
        }
        func save(_ record: DeletionRecord) throws {
            if failSave {
                failSave = false
                throw CocoaError(.fileWriteUnknown)
            }
            self.record = record
        }
        func remove() throws { record = nil }
    }
    private final class Transport: DeletionTransport {
        var submitCount = 0
        var statusCount = 0
        var submitBlock: ((DeletionRecord) throws -> DeletionReply)?
        var statusBlock: ((DeletionRecord) throws -> DeletionReply)?
        func submit(_ record: DeletionRecord) async throws -> DeletionReply {
            submitCount += 1
            return try submitBlock!(record)
        }
        func status(_ record: DeletionRecord) async throws -> DeletionReply {
            statusCount += 1
            if let statusBlock { return try statusBlock(record) }
            throw ServiceFailure(status: 404, code: "deletion_receipt_unavailable")
        }
    }
    func testActualVaultCloseRefusalStopsDeletionAndCanRetryAfterTransactionEnds() throws {
        let account = UUID(),
            folder = FileManager.default.temporaryDirectory.appendingPathComponent(
                "vault-close-refusal-" + UUID().uuidString)
        let vault = try MessageVault(account: account, directory: folder)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let store = Store(), api = Transport()
        var chatClosed = 0, erased = 0
        let manager = AccountDeletion(store: store, service: api, erase: { _ in erased += 1 }, signOut: { _ in })
        try vault.transaction {
            // MessageVault.close refuses an actual active SQLite transaction.
            XCTAssertThrowsError(
                try manager.begin(account: account, userID: "vault_close_refusal_qa") {
                    try vault.close()
                    chatClosed += 1
                })
            XCTAssertNil(store.record)
            XCTAssertFalse(manager.active)
            XCTAssertEqual(chatClosed, 0)
            XCTAssertNotNil(try vault.get("metadata", "schema"), "The refused close retains its handle for retry")
        }
        try manager.begin(account: account, userID: "vault_close_refusal_qa") {
            try vault.close()
            chatClosed += 1
        }
        XCTAssertEqual(chatClosed, 1)
        XCTAssertNotNil(store.record)
        XCTAssertTrue(manager.active)
        XCTAssertThrowsError(
            try vault.transaction { try vault.get("metadata", "schema") },
            "Explicit retry must actually close the retained handle")
        XCTAssertEqual(erased, 0)
        XCTAssertEqual(api.submitCount, 0)
        XCTAssertEqual(api.statusCount, 0)
    }
    func testLostResponseRecoversAfterRestartWithoutResubmission() async throws {
        let store = Store(), api = Transport(), account = UUID()
        var closed = false, erased = 0, signedOut = [String]()
        let first = AccountDeletion(
            store: store, service: api, erase: { _ in erased += 1 }, signOut: { signedOut.append($0) })
        try first.begin(account: account, userID: "user_deletion_qa") { closed = true }
        let saved = try XCTUnwrap(store.record)
        XCTAssertTrue(closed)
        XCTAssertEqual(saved.secret.count, 43)
        api.submitBlock = { record in
            XCTAssertEqual(store.record?.secret, record.secret)
            api.statusBlock = { receipt in
                XCTAssertEqual(receipt.secret, saved.secret)
                return DeletionReply(account_id: account, status: "deleted")
            }
            throw URLError(.networkConnectionLost)
        }
        await first.resume()
        XCTAssertEqual(erased, 0)
        XCTAssertEqual(first.pending?.phase, .prepared)
        XCTAssertNotNil(first.notice)
        let restarted = AccountDeletion(
            store: store, service: api, erase: { _ in erased += 1 }, signOut: { signedOut.append($0) })
        await restarted.resume()
        XCTAssertEqual(api.submitCount, 1)
        XCTAssertEqual(erased, 1)
        XCTAssertEqual(restarted.pending?.phase, .completed)
        XCTAssertEqual(signedOut, ["user_deletion_qa"])
        restarted.finish()
        XCTAssertNil(store.record)
        XCTAssertFalse(restarted.active)
    }
    func testMismatchedReplyAndMissingReceiptNeverEraseOrInventSuccess() async throws {
        let store = Store(), api = Transport()
        let manager = AccountDeletion(
            store: store, service: api, erase: { _ in XCTFail("Unconfirmed deletion erased local data") },
            signOut: { _ in XCTFail() })
        try manager.begin(account: UUID(), userID: "user_qa") {}
        api.submitBlock = { _ in DeletionReply(account_id: UUID(), status: "deleted") }
        await manager.resume()
        XCTAssertEqual(manager.pending?.phase, .prepared)
        XCTAssertNotNil(manager.notice)
        let secret = store.record!.secret
        api.submitBlock = { _ in throw ServiceFailure(status: 401, code: "recent_sign_in_required") }
        await manager.resume()
        XCTAssertTrue(manager.needsSignIn)
        XCTAssertEqual(store.record?.secret, secret)
        var old = store.record!
        old = DeletionRecord(
            account: old.account, userID: old.userID, secret: old.secret,
            createdAt: Date(timeIntervalSinceNow: -8 * 86400))
        store.record = old
        let restart = AccountDeletion(
            store: store, service: api, erase: { _ in XCTFail() }, signOut: { _ in XCTFail() })
        let count = api.submitCount
        await restart.resume()
        XCTAssertEqual(api.submitCount, count)
        XCTAssertTrue(restart.active)
        XCTAssertNotNil(restart.notice)
    }
    func testReceiptWriteAndCleanupFailuresRemainRecoverable() async throws {
        let store = Store(), api = Transport()
        var eraseAttempts = 0
        let manager = AccountDeletion(
            store: store, service: api,
            erase: { _ in
                eraseAttempts += 1
                if eraseAttempts == 1 { throw CocoaError(.fileWriteUnknown) }
            }, signOut: { _ in })
        try manager.begin(account: UUID(), userID: "user_qa") {}
        api.statusBlock = { DeletionReply(account_id: $0.account, status: "deleted") }
        store.failSave = true
        await manager.resume()
        XCTAssertEqual(eraseAttempts, 0)
        XCTAssertEqual(manager.pending?.phase, .prepared)
        await manager.resume()
        XCTAssertEqual(eraseAttempts, 1)
        XCTAssertEqual(manager.pending?.phase, .completed)
        XCTAssertFalse(manager.pending!.localErased)
        manager.finish()
        XCTAssertTrue(manager.active)
        let checks = api.statusCount
        await manager.resume()
        XCTAssertEqual(eraseAttempts, 2)
        XCTAssertEqual(api.statusCount, checks)
        XCTAssertTrue(manager.pending!.localErased)
        manager.finish()
        XCTAssertFalse(manager.active)
        store.failLoad = true
        let unreadable = AccountDeletion(
            store: store, service: api, erase: { _ in XCTFail() }, signOut: { _ in XCTFail() })
        XCTAssertTrue(unreadable.active)
        XCTAssertTrue(unreadable.loadFailed)
    }
    func testErasureOnlyRemovesConfirmedAccountsFilesAndKeys() async throws {
        let account = UUID(), other = UUID(), user = "delete-fixture-" + UUID().uuidString
        let target = try MessageVault(account: account), preserved = try MessageVault(account: other)
        let folder = target.url.deletingLastPathComponent(), otherFolder = preserved.url.deletingLastPathComponent()
        let savedDefaultsKeys = [
            "onboardingStep", "knownLanguage", "targetLanguage", "immersionMode", "guestMode",
            "full-message-gestures-v1-seen", "voiceNoteCaptionsEnabled", "invitationUsername",
            "pendingNotificationPreviews", NativePronunciationStore.offlineOnlyDefaultsKey,
            AuthenticationManager.ephemeralNextSignInKey
        ]
        let savedDefaults: [(String, Any?)] = savedDefaultsKeys.map { ($0, UserDefaults.standard.object(forKey: $0)) }
        let savedPendingLink = try? KeychainStore.read(account: "pending-identity-link")
        defer {
            try? target.close()
            try? preserved.close()
            for id in [account, other] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
            KeychainStore.delete(account: "profile-" + user)
            if let savedPendingLink {
                try? KeychainStore.save(savedPendingLink, account: "pending-identity-link")
            }
            for (key, value) in savedDefaults {
                if let value {
                    UserDefaults.standard.set(value, forKey: key)
                } else {
                    UserDefaults.standard.removeObject(forKey: key)
                }
            }
            try? FileManager.default.removeItem(at: folder)
            try? FileManager.default.removeItem(at: otherFolder)
        }
        try target.transaction { try target.put("test", "body", Data("secret".utf8)) }
        try preserved.transaction { try preserved.put("test", "body", Data("keep".utf8)) }
        try KeychainStore.save(Data("profile".utf8), account: "profile-" + user)
        let cacheRoot = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        let privateSpeech = MessageSpeechCache.directory
        let unrelated = cacheRoot.appendingPathComponent("unrelated-deletion-qa-" + UUID().uuidString)
        try FileManager.default.createDirectory(at: privateSpeech, withIntermediateDirectories: true)
        try Data("private spoken message".utf8).write(to: privateSpeech.appendingPathComponent("deletion-fixture.caf"))
        try Data("keep".utf8).write(to: unrelated)
        defer { try? FileManager.default.removeItem(at: unrelated) }
        try target.close()
        let record = DeletionRecord(
            account: account, userID: user, secret: String(repeating: "a", count: 43), createdAt: Date(),
            phase: .requested)
        try await AccountDeletion.eraseLocal(record)
        try await AccountDeletion.eraseLocal(record)
        XCTAssertFalse(FileManager.default.fileExists(atPath: folder.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: privateSpeech.path))
        let newSpeech = MessageSpeechCache.directory
        XCTAssertNotEqual(privateSpeech, newSpeech)
        try FileManager.default.createDirectory(at: newSpeech, withIntermediateDirectories: true)
        XCTAssertThrowsError(
            try Data("late old private audio".utf8).write(to: privateSpeech.appendingPathComponent("late.caf")))
        XCTAssertTrue(try FileManager.default.contentsOfDirectory(atPath: newSpeech.path).isEmpty)
        XCTAssertEqual(try Data(contentsOf: unrelated), Data("keep".utf8))
        XCTAssertNil(try KeychainStore.read(account: "messages-" + account.uuidString.lowercased()))
        XCTAssertNil(try KeychainStore.read(account: "profile-" + user))
        XCTAssertEqual(try preserved.transaction { try preserved.get("test", "body") }, Data("keep".utf8))
    }
    func testCannotFinishUntilSavedSignInIsRemoved() async throws {
        let store = Store(), api = Transport()
        var attempts = 0
        let manager = AccountDeletion(
            store: store, service: api, erase: { _ in },
            signOut: { _ in
                attempts += 1
                if attempts == 1 { throw CocoaError(.fileWriteUnknown) }
            })
        try manager.begin(account: UUID(), userID: "user_qa") {}
        api.statusBlock = { DeletionReply(account_id: $0.account, status: "deleted") }
        await manager.resume()
        manager.finish()
        XCTAssertTrue(manager.active)
        XCTAssertFalse(manager.pending!.localErased)
        await manager.resume()
        manager.finish()
        XCTAssertFalse(manager.active)
        XCTAssertEqual(attempts, 2)
    }
    func testNeedsSignInOffersForceClearEscapeAndCancelsUnconfirmedDeletion() async throws {
        let store = Store(), api = Transport()
        var erased = false
        let manager = AccountDeletion(
            store: store, service: api, erase: { _ in erased = true }, signOut: { _ in })
        try manager.begin(account: UUID(), userID: "user_locked") {}
        api.statusBlock = { _ in throw ServiceFailure(status: 401, code: "recent_sign_in_required") }
        await manager.resume()
        XCTAssertTrue(manager.needsSignIn)
        XCTAssertTrue(manager.canOfferForceClearEscape)
        XCTAssertTrue(manager.cancelPendingDeletionIfUnconfirmed())
        XCTAssertFalse(manager.active)
        XCTAssertFalse(manager.needsSignIn)
        XCTAssertFalse(erased)

        // Server-accepted requests MUST refuse local cancellation.
        try manager.begin(account: UUID(), userID: "user_accepted") {}
        api.statusBlock = { DeletionReply(account_id: $0.account, status: "deletion_requested") }
        await manager.resume()
        XCTAssertEqual(manager.pending?.phase, .requested)
        XCTAssertFalse(manager.cancelPendingDeletionIfUnconfirmed())
        XCTAssertTrue(manager.active)
    }
    func testSweepTemporaryDirectoryRemovesPickerMediaAndSubdirectories() throws {
        let fm = FileManager.default
        let tempRoot = fm.temporaryDirectory.appendingPathComponent(
            "account-deletion-tmp-sweep-" + UUID().uuidString,
            isDirectory: true
        )
        defer { try? fm.removeItem(at: tempRoot) }
        let nestedDir = tempRoot.appendingPathComponent("picker-staging", isDirectory: true)
        try fm.createDirectory(at: nestedDir, withIntermediateDirectories: true)
        let movFile = tempRoot.appendingPathComponent("82021888445__9B16E189-EF64-49F4-B18B-28A35903040B.MOV")
        let thumbFile = tempRoot.appendingPathComponent(".largeThumbnail")
        let nestedMovThumb = nestedDir.appendingPathComponent("video-circle.MOV.largeThumbnail")
        try Data(repeating: 0x01, count: 1024).write(to: movFile)
        try Data(repeating: 0x02, count: 256).write(to: thumbFile)
        try Data(repeating: 0x03, count: 128).write(to: nestedMovThumb)

        XCTAssertEqual(
            try fm.contentsOfDirectory(at: tempRoot, includingPropertiesForKeys: nil, options: []).count,
            3
        )
        AccountDeletion.sweepTemporaryDirectory(tempRoot)
        let remaining = try fm.contentsOfDirectory(at: tempRoot, includingPropertiesForKeys: nil, options: [])
        XCTAssertTrue(remaining.isEmpty, "Expected tmp dir empty after sweep, found: \(remaining)")
    }
}
