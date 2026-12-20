import Darwin
import Foundation
import LibSignalClient
import SQLite3
import UIKit
import UserNotifications
import VipiCore
import XCTest
import os
@testable import Vipi

private final class I5TestURLProtocol: URLProtocol {
    final class State: @unchecked Sendable {
        private let lock = NSLock()
        var handler: (@Sendable (URLRequest) -> (Int, Data, UInt64))?
        func set(_ handler: (@Sendable (URLRequest) -> (Int, Data, UInt64))?) {
            lock.withLock { self.handler = handler }
        }
        func invoke(_ request: URLRequest) -> (Int, Data, UInt64) {
            let fn = lock.withLock { handler }
            return fn?(request) ?? (500, Data(), 0)
        }
    }
    static let state = State()
    private let cancelled = OSAllocatedUnfairLock(initialState: false)

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let (status, body, delayMs) = Self.state.invoke(request)
        let url = request.url ?? NotificationServiceProcessor.defaultEndpoint
        let cancelFlag = cancelled
        nonisolated(unsafe) let proto = self
        DispatchQueue.global(qos: .userInitiated).async {
            if delayMs > 0 {
                Thread.sleep(forTimeInterval: Double(delayMs) / 1_000.0)
            }
            guard !cancelFlag.withLock({ $0 }) else { return }
            let response = HTTPURLResponse(
                url: url, statusCode: status, httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": "application/json"])!
            proto.client?.urlProtocol(proto, didReceive: response, cacheStoragePolicy: .notAllowed)
            if !body.isEmpty {
                proto.client?.urlProtocol(proto, didLoad: body)
            }
            proto.client?.urlProtocolDidFinishLoading(proto)
        }
    }

    override func stopLoading() {
        cancelled.withLock { $0 = true }
    }
}

@MainActor private final class I5ThrowingTransport: ChatTransport {
    let errorToThrow: Error
    init(_ errorToThrow: Error) { self.errorToThrow = errorToThrow }
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        throw errorToThrow
    }
}

@MainActor private final class I5HangingTransport: ChatTransport {
    private(set) var didEnter = false
    private var waiter: CheckedContinuation<Void, Never>?

    func waitUntilEntered() async {
        if didEnter { return }
        await withCheckedContinuation { continuation in
            if didEnter {
                continuation.resume()
            } else {
                waiter = continuation
            }
        }
    }

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        didEnter = true
        waiter?.resume()
        waiter = nil
        try await Task.sleep(for: .seconds(30))
        throw CancellationError()
    }
}

/// Real SQLite, real 600k-iteration PBKDF2, real filesystem TOCTOU, real `BackgroundTaskLease`,
/// and real `NotificationServiceProcessor` expiration-drain coverage for Slice I5.
final class I5StorageAndBackupSafetyTests: XCTestCase {
    private let password = "i5 backup safety passphrase 2026"
    private let allLocales = [
        "en", "ar", "de", "es", "fr", "it", "ja", "ko", "pt", "pt-BR", "pt-PT", "sw", "zh-Hans", "zh-Hant"
    ]

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("i5-\(label)-\(UUID().uuidString)", isDirectory: true)
            .standardizedFileURL.resolvingSymlinksInPath()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeVault(account: UUID = UUID(), root: URL) throws -> MessageVault {
        let vault = try MessageVault(account: account, directory: root)
        addTeardownBlock {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return vault
    }

    private func writeBackup(
        to url: URL, account: UUID, peer: UUID, messageText: String, messageID: UUID = UUID(),
        createdAt: Int64 = 1_794_900_000_000
    ) throws {
        let writer = try HistoryBackupCodec.Writer(url: url, password: password, account: account)
        try writer.append(.metadata(account: account, createdAt: createdAt))
        try writer.append(.peer(HistoryBackupPeer(id: peer, username: "i5_peer", displayName: "I5 Peer")))
        try writer.append(
            .message(
                HistoryBackupMessage(
                    id: messageID, peer: peer, outgoing: false, createdAt: createdAt, text: messageText)))
        try writer.append(.end(records: 3, peers: 1, messages: 1))
        try writer.finish()
    }

    // MARK: - 1. Typed storage error classification (real corrupt DB, real locked DB, SQLITE_FULL mapping)

    @MainActor func testTypedStorageErrorClassificationRealCorruptAndRealBusy() throws {
        let root = try makeTempDir("sqlite-errors")

        // Real corrupt file bytes on disk -> SQLITE_NOTADB (26) -> .corrupt (NOT busy, NOT full).
        let corruptAccount = UUID()
        let corruptFolder = root.appendingPathComponent(corruptAccount.uuidString.lowercased(), isDirectory: true)
        try FileManager.default.createDirectory(at: corruptFolder, withIntermediateDirectories: true)
        let corruptDB = corruptFolder.appendingPathComponent("messages.sqlite")
        try Data(repeating: 0xAB, count: 4096).write(to: corruptDB)
        let previewKey = Data(repeating: 0x11, count: 32)
        do {
            _ = try MessageVault(account: corruptAccount, directory: root, previewKey: previewKey)
            XCTFail("Expected corrupt SQLite database to throw")
        } catch let failure as MessageVault.Failure {
            XCTAssertEqual(failure.databaseErrorKind, .corrupt)
            XCTAssertTrue(ChatSession.isDatabaseCorruptError(failure))
            XCTAssertFalse(ChatSession.isStorageFullError(failure))
            XCTAssertFalse(ChatSession.isSQLiteBusyError(failure))
            let explained = ChatSession.explanation(failure)
            XCTAssertEqual(
                explained,
                String(
                    localized:
                        "Your saved messages couldn’t be read right now. Your data hasn’t been deleted — restart Vipi or contact support."
                ))
            XCTAssertEqual(GroupsSession.explanation(failure), explained)
            XCTAssertEqual(HistoryBackupView.explanation(failure, restoring: true), explained)
            XCTAssertTrue(NotificationServiceProcessor.classifyNonPIIError(failure).hasPrefix("sqlite_corrupt("))
        }

        // Real locked second SQLite connection -> SQLITE_BUSY (5) -> .busy (NOT corrupt, NOT full).
        let busyVault = try makeVault(root: root)
        try busyVault.transaction { try busyVault.put("local", "seed", Data("ok".utf8)) }
        busyVault.setBusyTimeoutForTesting(50)
        var lockDB: OpaquePointer?
        XCTAssertEqual(
            sqlite3_open_v2(busyVault.url.path, &lockDB, SQLITE_OPEN_READWRITE, nil),
            SQLITE_OK)
        defer { if let lockDB { sqlite3_close(lockDB) } }
        XCTAssertEqual(sqlite3_exec(lockDB, "BEGIN IMMEDIATE", nil, nil, nil), SQLITE_OK)
        defer { _ = sqlite3_exec(lockDB, "ROLLBACK", nil, nil, nil) }
        do {
            try busyVault.transaction { try busyVault.put("local", "blocked", Data("no".utf8)) }
            XCTFail("Expected SQLITE_BUSY from real locked second connection")
        } catch let failure as MessageVault.Failure {
            XCTAssertEqual(failure.databaseErrorKind, .busy)
            XCTAssertTrue(ChatSession.isSQLiteBusyError(failure))
            XCTAssertFalse(ChatSession.isStorageFullError(failure))
            XCTAssertFalse(ChatSession.isDatabaseCorruptError(failure))
            let expectedBusy = String(localized: "Your conversations are updating. Please try again in a moment.")
            XCTAssertEqual(ChatSession.explanation(failure), expectedBusy)
            XCTAssertEqual(GroupsSession.explanation(failure), expectedBusy)
            XCTAssertEqual(HistoryBackupView.explanation(failure, restoring: false), expectedBusy)
            XCTAssertTrue(NotificationServiceProcessor.classifyNonPIIError(failure).hasPrefix("sqlite_busy("))
        }

        // Distinct SQLITE_FULL / ENOSPC / EDQUOT / extended error codes mapping (never confused with corrupt or busy).
        let fullCases: [Error] = [
            MessageVault.Failure.database(SQLITE_FULL),
            POSIXError(.ENOSPC),
            POSIXError(.EDQUOT),
            CocoaError(.fileWriteOutOfSpace),
            NSError(domain: NSPOSIXErrorDomain, code: Int(ENOSPC)),
            NSError(domain: NSPOSIXErrorDomain, code: Int(EDQUOT))
        ]
        let expectedFull = String(
            localized: "Your device storage is full. Free up space to keep sending and saving messages.")
        for fullError in fullCases {
            XCTAssertEqual(MessageVault.classify(fullError), .storageFull)
            XCTAssertTrue(ChatSession.isStorageFullError(fullError))
            XCTAssertFalse(ChatSession.isDatabaseCorruptError(fullError))
            XCTAssertFalse(ChatSession.isSQLiteBusyError(fullError))
            XCTAssertEqual(ChatSession.explanation(fullError), expectedFull)
            XCTAssertEqual(GroupsSession.explanation(fullError), expectedFull)
            XCTAssertEqual(HistoryBackupView.explanation(fullError, restoring: true), expectedFull)
        }
        XCTAssertEqual(
            NotificationServiceProcessor.classifyNonPIIError(MessageVault.Failure.database(SQLITE_FULL)),
            "sqlite_full(\(SQLITE_FULL))")
        XCTAssertTrue(
            NotificationServiceProcessor.classifyNonPIIError(POSIXError(.ENOSPC)).hasPrefix("storage_full("))
        XCTAssertTrue(
            NotificationServiceProcessor.classifyNonPIIError(POSIXError(.EDQUOT)).hasPrefix("storage_full("))
        XCTAssertTrue(
            NotificationServiceProcessor.classifyNonPIIError(CocoaError(.fileWriteOutOfSpace))
                .hasPrefix("storage_full("))
        XCTAssertEqual(MessageVault.classifyDatabaseCode(SQLITE_CORRUPT | (1 << 8)), .corrupt)
        XCTAssertEqual(MessageVault.classifyDatabaseCode(SQLITE_BUSY | (2 << 8)), .busy)
    }

    // MARK: - 2. wal_checkpoint reports busy/incomplete and errors instead of silently discarding

    func testWalCheckpointLogsResultBusyAndClosedError() throws {
        let root = try makeTempDir("wal-cp")
        let vault = try makeVault(root: root)
        try vault.transaction {
            try vault.put("local", "a", Data(repeating: 0x42, count: 4096))
            try vault.put("local", "b", Data(repeating: 0x43, count: 4096))
        }

        // Hold a real reader snapshot on a second connection so TRUNCATE cannot reset WAL.
        var reader: OpaquePointer?
        XCTAssertEqual(sqlite3_open_v2(vault.url.path, &reader, SQLITE_OPEN_READONLY, nil), SQLITE_OK)
        defer { if let reader { sqlite3_close(reader) } }
        XCTAssertEqual(sqlite3_exec(reader, "BEGIN DEFERRED", nil, nil, nil), SQLITE_OK)
        var stmt: OpaquePointer?
        XCTAssertEqual(sqlite3_prepare_v2(reader, "SELECT count(*) FROM records", -1, &stmt, nil), SQLITE_OK)
        XCTAssertEqual(sqlite3_step(stmt), SQLITE_ROW)
        sqlite3_finalize(stmt)

        // Write another frame after reader's snapshot so WAL has uncheckpointable frames.
        try vault.transaction {
            try vault.put("local", "c", Data(repeating: 0x44, count: 4096))
        }

        vault.setBusyTimeoutForTesting(50)
        let blockedResult = try vault.checkpointWal(.truncate)
        XCTAssertFalse(
            blockedResult.isFullyCheckpointed,
            "Active reader snapshot must prevent full TRUNCATE checkpoint: \(blockedResult)")
        XCTAssertEqual(vault.lastWalCheckpoint?.mode, .truncate)
        XCTAssertEqual(vault.lastWalCheckpoint?.result, blockedResult)
        XCTAssertNil(vault.lastWalCheckpoint?.errorCode)

        // Release reader -> full checkpoint succeeds cleanly.
        XCTAssertEqual(sqlite3_exec(reader, "COMMIT", nil, nil, nil), SQLITE_OK)
        let cleanResult = try vault.checkpointWal(.truncate)
        XCTAssertTrue(cleanResult.isFullyCheckpointed)
        XCTAssertEqual(cleanResult.busy, 0)
        XCTAssertEqual(vault.lastWalCheckpoint?.result, cleanResult)

        // Passive checkpoint helper respects threshold & returns true when uncontended.
        try vault.transaction {
            try vault.put("local", "d", Data(repeating: 0x45, count: 4096))
        }
        XCTAssertTrue(vault.checkpointWalPassivelyIfNeeded(thresholdBytes: 0))

        // Closed / non-WAL sentinel result `(0, -1, -1)` is NOT considered fully checkpointed.
        XCTAssertFalse(MessageVault.WalCheckpointResult(busy: 0, log: -1, checkpointed: -1).isFullyCheckpointed)

        // Closed vault records SQLITE_MISUSE error code instead of discarding silently.
        try vault.close()
        XCTAssertThrowsError(try vault.checkpointWal(.passive)) { err in
            guard case MessageVault.Failure.database(let code) = err else {
                return XCTFail("Expected SQLITE_MISUSE, got \(err)")
            }
            XCTAssertEqual(code, SQLITE_MISUSE)
        }
        XCTAssertEqual(vault.lastWalCheckpoint?.errorCode, SQLITE_MISUSE)
    }

    // MARK: - 3. PBKDF2 runs strictly outside vault transaction & lock

    func testPBKDF2RunsOutsideVaultTransaction() throws {
        let root = try makeTempDir("pbkdf2-outside-tx")
        let account = UUID(), peer = UUID()
        let vault = try makeVault(account: account, root: root)
        let backupURL = root.appendingPathComponent("source.vipihistory")
        try writeBackup(to: backupURL, account: account, peer: peer, messageText: "Hello outside tx!")
        let verified = try HistoryBackupCodec.inspect(url: backupURL, password: password, account: account)

        let concurrentSucceeded = expectation(description: "concurrent writer succeeds during PBKDF2")
        let derivationInTransaction = OSAllocatedUnfairLock(initialState: true)
        let concurrentElapsedMs = OSAllocatedUnfairLock(initialState: Double.infinity)

        let result = try HistoryBackupStore.merge(
            vault: vault, staged: backupURL, password: password, verified: verified,
            onKeyDerivationStart: {
                let inTx = vault.debugIsInTransaction
                derivationInTransaction.withLock { $0 = inTx }
                DispatchQueue.global(qos: .userInitiated).async {
                    let started = ProcessInfo.processInfo.systemUptime
                    do {
                        try vault.transaction {
                            try vault.put("local", "concurrent-marker", Data("written-during-pbkdf2".utf8))
                        }
                        let elapsed = (ProcessInfo.processInfo.systemUptime - started) * 1_000
                        concurrentElapsedMs.withLock { $0 = elapsed }
                    } catch {
                        XCTFail("Concurrent write during PBKDF2 failed: \(error)")
                    }
                    concurrentSucceeded.fulfill()
                }
            },
            beforeImportTransaction: nil)

        wait(for: [concurrentSucceeded], timeout: 5)
        XCTAssertFalse(derivationInTransaction.withLock { $0 }, "PBKDF2 must run outside any vault transaction")
        XCTAssertLessThan(
            concurrentElapsedMs.withLock { $0 }, 250,
            "Concurrent writer must not be blocked behind 600k-iteration PBKDF2")
        XCTAssertEqual(result.added, 1)
        let marker = try vault.readTransaction { try vault.get("local", "concurrent-marker") }
        XCTAssertEqual(marker, Data("written-during-pbkdf2".utf8))
    }

    // MARK: - 4. SHA-256 TOCTOU mismatch rejects in-place mutation, atomic swap, and symlink

    func testBackupTOCTOUMismatchFailsClosedAtomically() throws {
        let root = try makeTempDir("toctou")
        let account = UUID(), peer = UUID()
        let vault = try makeVault(account: account, root: root)
        try vault.transaction { try vault.put("local", "sentinel", Data("untouched".utf8)) }

        let backupA = root.appendingPathComponent("a.vipihistory")
        let backupB = root.appendingPathComponent("b.vipihistory")
        try writeBackup(to: backupA, account: account, peer: peer, messageText: "Backup A")
        try writeBackup(to: backupB, account: account, peer: peer, messageText: "Backup B")
        let verifiedA = try HistoryBackupCodec.inspect(url: backupA, password: password, account: account)

        // Subcase A: in-place mutation after precheck and before import transaction.
        let stagedInPlace = root.appendingPathComponent("staged-inplace.vipihistory")
        try Data(contentsOf: backupA).write(to: stagedInPlace)
        do {
            _ = try HistoryBackupStore.merge(
                vault: vault, staged: stagedInPlace, password: password, verified: verifiedA,
                onKeyDerivationStart: nil,
                beforeImportTransaction: {
                    let fh = try FileHandle(forUpdating: stagedInPlace)
                    defer { try? fh.close() }
                    let end = try fh.seekToEnd()
                    try fh.seek(toOffset: end - 1)
                    let last = try fh.read(upToCount: 1) ?? Data()
                    try fh.seek(toOffset: end - 1)
                    try fh.write(contentsOf: Data([last[0] ^ 0xFF]))
                    try fh.synchronize()
                })
            XCTFail("Expected in-place TOCTOU mutation to fail")
        } catch HistoryBackupCodec.Failure.damaged {}

        // Subcase B: atomic rename swap to valid backup B (different SHA-256 / inode).
        let stagedSwap = root.appendingPathComponent("staged-swap.vipihistory")
        try Data(contentsOf: backupA).write(to: stagedSwap)
        do {
            _ = try HistoryBackupStore.merge(
                vault: vault, staged: stagedSwap, password: password, verified: verifiedA,
                onKeyDerivationStart: nil,
                beforeImportTransaction: {
                    let rc = rename(backupB.path, stagedSwap.path)
                    XCTAssertEqual(rc, 0)
                })
            XCTFail("Expected atomic rename swap to fail")
        } catch HistoryBackupCodec.Failure.damaged {}

        // Subcase C: symlink rejected at open via O_NOFOLLOW.
        let symlinkURL = root.appendingPathComponent("staged-link.vipihistory")
        try FileManager.default.createSymbolicLink(at: symlinkURL, withDestinationURL: backupA)
        do {
            _ = try HistoryBackupStore.merge(vault: vault, staged: symlinkURL, password: password, verified: verifiedA)
            XCTFail("Expected symlink staged backup to be rejected by O_NOFOLLOW")
        } catch HistoryBackupCodec.Failure.damaged {}

        try vault.readTransaction {
            XCTAssertEqual(try vault.get("local", "sentinel"), Data("untouched".utf8))
            XCTAssertTrue(try vault.ids("imported").isEmpty)
            XCTAssertTrue(try vault.ids("imported-peer").isEmpty)
        }
    }

    // MARK: - 5. Writer.init cleanup on failure & derived key zeroing

    func testWriterInitFailureCleansUpTempFileAndZeroesKeyBuffer() throws {
        let root = try makeTempDir("writer-cleanup")
        let account = UUID()
        let partialURL = root.appendingPathComponent("partial.vipihistory")

        do {
            _ = try HistoryBackupCodec.Writer(
                url: partialURL, password: password, account: account,
                writeHeader: { _, _ in throw POSIXError(.ENOSPC) })
            XCTFail("Expected Writer.init to fail when header write fails")
        } catch let error as POSIXError {
            XCTAssertEqual(error.code, .ENOSPC)
        }
        XCTAssertFalse(
            FileManager.default.fileExists(atPath: partialURL.path),
            "Writer.init failure must remove newly created partial file")
        XCTAssertTrue(try FileManager.default.contentsOfDirectory(atPath: root.path).isEmpty)

        // Existing destination must never be deleted on rejection.
        let existingURL = root.appendingPathComponent("existing.vipihistory")
        try Data("preserve-me".utf8).write(to: existingURL)
        do {
            _ = try HistoryBackupCodec.Writer(url: existingURL, password: password, account: account)
            XCTFail("Expected Writer.init to reject existing file")
        } catch HistoryBackupCodec.Failure.damaged {}
        XCTAssertEqual(try Data(contentsOf: existingURL), Data("preserve-me".utf8))

        // Real PBKDF2 derived key buffer is completely zeroed via memset_s.
        let salt = try HistoryBackupCodec.random(16)
        var derived = try HistoryBackupCodec.deriveKey(password: password, salt: salt)
        XCTAssertEqual(derived.count, 32)
        XCTAssertTrue(derived.contains { $0 != 0 })
        HistoryBackupCodec.zeroBytes(&derived)
        XCTAssertTrue(derived.allSatisfy { $0 == 0 }, "zeroBytes must zero all 32 bytes")
    }

    // MARK: - 6. BackgroundTaskLease idempotency, expiration & ChatSession suspension

    @MainActor func testBackgroundTaskLeaseExpirationAndChatSessionSuspension() async throws {
        let root = try makeTempDir("lease")

        // Deterministic end-twice & expire-after-end invariants.
        var endedIDs: [UIBackgroundTaskIdentifier] = []
        var capturedExpire: (@Sendable () -> Void)?
        let callbackCount = OSAllocatedUnfairLock(initialState: 0)
        let lease1 = BackgroundTaskLease(
            name: "i5-end-idempotent",
            beginTask: { _, handler in
                capturedExpire = handler
                return UIBackgroundTaskIdentifier(rawValue: 101)
            },
            endTask: { endedIDs.append($0) }
        )
        lease1.setExpirationHandler { callbackCount.withLock { $0 += 1 } }
        XCTAssertTrue(lease1.hasActiveTask)
        lease1.end()
        lease1.end()
        capturedExpire?()
        lease1.setExpirationHandler { callbackCount.withLock { $0 += 1 } }
        XCTAssertEqual(endedIDs, [UIBackgroundTaskIdentifier(rawValue: 101)])
        XCTAssertEqual(callbackCount.withLock { $0 }, 0)

        // Expiration invokes callback once, ends ID once, and subsequent end() is a no-op.
        var endedIDs2: [UIBackgroundTaskIdentifier] = []
        var expireHandler2: (@Sendable () -> Void)?
        let callbackCount2 = OSAllocatedUnfairLock(initialState: 0)
        let lease2 = BackgroundTaskLease(
            name: "i5-expire-once",
            beginTask: { _, handler in
                expireHandler2 = handler
                return UIBackgroundTaskIdentifier(rawValue: 202)
            },
            endTask: { endedIDs2.append($0) }
        )
        lease2.setExpirationHandler { callbackCount2.withLock { $0 += 1 } }
        expireHandler2?()
        expireHandler2?()
        lease2.end()
        XCTAssertTrue(lease2.hasExpired)
        XCTAssertEqual(endedIDs2, [UIBackgroundTaskIdentifier(rawValue: 202)])
        XCTAssertEqual(callbackCount2.withLock { $0 }, 1)

        // Synchronous expiration during beginTask still ends returned ID cleanly once.
        var endedIDs3: [UIBackgroundTaskIdentifier] = []
        let callbackCount3 = OSAllocatedUnfairLock(initialState: 0)
        let lease3 = BackgroundTaskLease(
            name: "i5-sync-expire",
            beginTask: { _, handler in
                handler()
                return UIBackgroundTaskIdentifier(rawValue: 303)
            },
            endTask: { endedIDs3.append($0) },
            onExpiration: { callbackCount3.withLock { $0 += 1 } }
        )
        lease3.end()
        XCTAssertTrue(lease3.hasExpired)
        XCTAssertEqual(endedIDs3, [UIBackgroundTaskIdentifier(rawValue: 303)])
        XCTAssertEqual(callbackCount3.withLock { $0 }, 1)

        // Real UIKit lease sanity check (idempotent double end).
        let realLease = BackgroundTaskLease(name: "i5-real-uikit-lease")
        realLease.end()
        realLease.end()

        // ChatSession.synchronize() cancels cleanly and closes vault when background lease expires.
        let account = UUID()
        let vault = try makeVault(account: account, root: root)
        try vault.transaction { try vault.put("local", "keep", Data("1".utf8)) }
        let transport = I5HangingTransport()
        let chat = try ChatSession(api: transport, userID: account.uuidString)
        chat.vault = vault
        chat.core = try MessagingCore(vault: vault)
        chat.history = try ConversationHistory(vault: vault)
        chat.profile = ChatProfile(id: account, username: "i5sync", display_name: "I5 Sync")
        chat.ready = true
        defer { try? chat.close() }
        var syncExpire: (@Sendable () -> Void)?
        var syncEnded: [UIBackgroundTaskIdentifier] = []
        chat.backgroundLeaseFactory = { name in
            BackgroundTaskLease(
                name: name,
                beginTask: { _, handler in
                    if name == "vipi-vault-sync" { syncExpire = handler }
                    return UIBackgroundTaskIdentifier(rawValue: name == "vipi-vault-sync" ? 404 : 405)
                },
                endTask: { syncEnded.append($0) })
        }
        chat.prepareForBackgroundSuspension()
        await chat.backgroundSuspendTask?.value
        // Reopen handle so synchronize() runs while backgrounded.
        try vault.transaction { try vault.put("local", "keep2", Data("2".utf8)) }
        XCTAssertTrue(vault.isHandleOpen)
        let syncTask = Task { @MainActor in await chat.synchronize() }
        await transport.waitUntilEntered()
        syncExpire?()
        await syncTask.value
        for _ in 0..<40 where vault.isHandleOpen {
            try? await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertFalse(vault.isHandleOpen, "Expired background sync must close MessageVault handle")
        XCTAssertTrue(syncEnded.contains(UIBackgroundTaskIdentifier(rawValue: 404)))
    }

    private func makeEnvelopeJSON(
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

    // MARK: - 7. NSE cancel-guarded checkpoint & <= 250ms drain

    func testNSECancelGuardedCheckpointDrainAndProcessorReuse() async throws {
        let root = try makeTempDir("nse-drain")
        let aliceAccount = UUID(), bobAccount = UUID()
        let aliceDir = root.appendingPathComponent("alice", isDirectory: true)
        let bobDir = root.appendingPathComponent("bob", isDirectory: true)
        try FileManager.default.createDirectory(at: aliceDir, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: bobDir, withIntermediateDirectories: true)
        let aliceVault = try makeVault(account: aliceAccount, root: aliceDir)
        let bobVault = try makeVault(account: bobAccount, root: bobDir)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobPub = try bobCore.keys.publication(now: now, count: 2)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bobAccount, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bobAccount, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))
        let alicePub = try aliceCore.keys.publication(now: now, count: 2)
        let reqID2 = UUID()
        _ = try bobCore.keys.establish(
            peer: aliceAccount, requestID: reqID2,
            response: ClaimedKeys(
                request_id: reqID2, user_id: aliceAccount, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: alicePub.registration_id, identity_key: alicePub.identity_key,
                signed: alicePub.signed, one_time: try XCTUnwrap(alicePub.one_time.first)))

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -5))
        try aliceVault.transaction { try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bobAccount) }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: aliceAccount)
        }
        try bobVault.close()
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bobAccount.uuidString.lowercased()))
        let grant = NotificationGrant(account: bobAccount, epoch: consent.epoch, key: bobKey)

        let msg1 = try aliceCore.queue(
            id: UUID(), peer: bobAccount, text: "Hello NSE I5", createdAt: now, now: now)
        let payloadJSON1 = try makeEnvelopeJSON(
            routed: msg1, peer: aliceAccount, displayName: "Alice", acceptedAt: Double(now) / 1000.0)
        I5TestURLProtocol.state.set { _ in (200, payloadJSON1, 0) }
        defer { I5TestURLProtocol.state.set(nil) }

        let sessionFactory: @Sendable () -> URLSession = {
            let config = URLSessionConfiguration.ephemeral
            config.protocolClasses = [I5TestURLProtocol.self]
            return URLSession(configuration: config)
        }

        // Subcase A: Fast drain (80ms in-flight Phase 3) finishes cleanly <= 250ms & skips checkpoint.
        let phase3Entered = DispatchSemaphore(value: 0)
        let checkpointDecisions = OSAllocatedUnfairLock(initialState: [Bool]())
        let grantCalls = OSAllocatedUnfairLock(initialState: 0)
        let processor = NotificationServiceProcessor(
            sessionFactory: sessionFactory,
            grantProvider: {
                let count = grantCalls.withLock { c -> Int in
                    c += 1
                    return c
                }
                if count == 2 {
                    phase3Entered.signal()
                    Thread.sleep(forTimeInterval: 0.08)
                }
                return grant
            },
            rootProvider: { bobDir },
            onVaultCommitted: {},
            onVaultCheckpointDecision: { skipped in
                checkpointDecisions.withLock { $0.append(skipped) }
            })

        let content = UNMutableNotificationContent()
        content.title = "New message"
        content.body = "Open Vipi"
        content.userInfo = ["kind": "inbox_changed", "preview": String(repeating: "t", count: 96)]
        let request = UNNotificationRequest(identifier: "i5-nse-1", content: content, trigger: nil)
        let delivered = expectation(description: "expired NSE delivers fallback once")
        let deliveryCount = OSAllocatedUnfairLock(initialState: 0)
        processor.didReceive(request) { out in
            let count = deliveryCount.withLock { c -> Int in
                c += 1
                return c
            }
            XCTAssertEqual(count, 1)
            XCTAssertEqual(out.body, "Open Vipi")
            delivered.fulfill()
        }
        XCTAssertEqual(phase3Entered.wait(timeout: .now() + 3), .success)
        let expireStart = ProcessInfo.processInfo.systemUptime
        processor.serviceExtensionTimeWillExpire()
        let expireElapsedMs = (ProcessInfo.processInfo.systemUptime - expireStart) * 1_000
        await fulfillment(of: [delivered], timeout: 2)
        XCTAssertLessThanOrEqual(expireElapsedMs, 260, "NSE drain must complete within <= 250ms budget")
        XCTAssertEqual(checkpointDecisions.withLock { $0.first }, true, "Checkpoint must be skipped when expiring")

        // Subcase B: Reusing the same processor for a fresh message works cleanly (per-invocation cancel latch).
        let msg2 = try aliceCore.queue(
            id: UUID(), peer: bobAccount, text: "Second NSE I5", createdAt: now + 1000, now: now + 1000)
        let payloadJSON2 = try makeEnvelopeJSON(
            routed: msg2, peer: aliceAccount, displayName: "Alice", acceptedAt: Double(now + 1000) / 1000.0)
        I5TestURLProtocol.state.set { _ in (200, payloadJSON2, 0) }
        let delivered2 = expectation(description: "second NSE push succeeds after prior expiry")
        let req2 = UNNotificationRequest(identifier: "i5-nse-2", content: content, trigger: nil)
        processor.didReceive(req2) { out in
            XCTAssertEqual(out.body, "Second NSE I5")
            delivered2.fulfill()
        }
        await fulfillment(of: [delivered2], timeout: 5)
        XCTAssertEqual(checkpointDecisions.withLock { $0.last }, false, "Fresh invocation must allow checkpoint")

        // Subcase C: Slow Phase 3 (> 250ms) is bounded at ~250ms so contentHandler never hangs.
        let msg3 = try aliceCore.queue(
            id: UUID(), peer: bobAccount, text: "Slow NSE I5", createdAt: now + 2000, now: now + 2000)
        let payloadJSON3 = try makeEnvelopeJSON(
            routed: msg3, peer: aliceAccount, displayName: "Alice", acceptedAt: Double(now + 2000) / 1000.0)
        I5TestURLProtocol.state.set { _ in (200, payloadJSON3, 0) }
        let slowEntered = DispatchSemaphore(value: 0)
        let slowGrantCalls = OSAllocatedUnfairLock(initialState: 0)
        let releaseSlow = DispatchSemaphore(value: 0)
        let slowProcessor = NotificationServiceProcessor(
            sessionFactory: sessionFactory,
            grantProvider: {
                let count = slowGrantCalls.withLock { c -> Int in
                    c += 1
                    return c
                }
                if count == 2 {
                    slowEntered.signal()
                    _ = releaseSlow.wait(timeout: .now() + 2)
                }
                return grant
            },
            rootProvider: { bobDir },
            onVaultCommitted: {})
        let slowDelivered = expectation(description: "slow NSE bounded drain delivers fallback")
        slowProcessor.didReceive(UNNotificationRequest(identifier: "i5-nse-3", content: content, trigger: nil)) { out in
            XCTAssertEqual(out.body, "Open Vipi")
            slowDelivered.fulfill()
        }
        XCTAssertEqual(slowEntered.wait(timeout: .now() + 3), .success)
        let slowExpireStart = ProcessInfo.processInfo.systemUptime
        slowProcessor.serviceExtensionTimeWillExpire()
        let slowExpireMs = (ProcessInfo.processInfo.systemUptime - slowExpireStart) * 1_000
        releaseSlow.signal()
        await fulfillment(of: [slowDelivered], timeout: 2)
        XCTAssertGreaterThanOrEqual(slowExpireMs, 200, "Drain must wait for active vault section up to budget")
        XCTAssertLessThan(slowExpireMs, 450, "Drain must stop at ~250ms budget instead of hanging")
    }

    // MARK: - 8. "history_busy" & storage strings localized across all 14 locales

    @MainActor func testHistoryBusyAndStorageStringsAcrossAll14Locales() {
        let keys = [
            "Your conversations are updating. Please try again in a moment.",
            "Your device storage is full. Free up space to keep sending and saving messages.",
            "Your saved messages couldn’t be read right now. Your data hasn’t been deleted — restart Vipi or contact support."
        ]
        let busyError = ServiceFailure(status: 0, code: "history_busy")
        XCTAssertEqual(ChatSession.explanation(busyError), String(localized: String.LocalizationValue(keys[0])))
        XCTAssertEqual(GroupsSession.explanation(busyError), String(localized: String.LocalizationValue(keys[0])))
        XCTAssertEqual(
            HistoryBackupView.explanation(busyError, restoring: true),
            String(localized: String.LocalizationValue(keys[0])))

        let appBundle = Bundle.main
        for locale in allLocales {
            let lproj = appBundle.path(forResource: locale, ofType: "lproj").flatMap(Bundle.init(path:))
            XCTAssertNotNil(lproj, "Missing .lproj bundle for locale \(locale)")
            for key in keys {
                let localized = lproj?.localizedString(forKey: key, value: "__MISSING__", table: nil) ?? "__MISSING__"
                XCTAssertNotEqual(localized, "__MISSING__", "Missing \(locale) localization for: \(key)")
                XCTAssertFalse(localized.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
    }

    // MARK: - 9. Round 2 P1/P2 regressions (sync-expire suspend, fatal-storage close, stale sync vs historyWork, FIFO)

    @MainActor func testRound2SuspensionFatalStorageStaleSyncAndFIFORegressions() async throws {
        let root = try makeTempDir("r2-regressions")

        // P1 #1: Synchronously expiring suspension lease must still fast-close MessageVault without checkpointing.
        let account1 = UUID()
        let vault1 = try makeVault(account: account1, root: root)
        try vault1.transaction { try vault1.put("local", "p1", Data("1".utf8)) }
        let chat1 = try ChatSession(
            api: I5ThrowingTransport(URLError(.notConnectedToInternet)), userID: account1.uuidString)
        chat1.vault = vault1
        chat1.core = try MessagingCore(vault: vault1)
        chat1.history = try ConversationHistory(vault: vault1)
        chat1.profile = ChatProfile(id: account1, username: "i5p1", display_name: "I5 P1")
        chat1.ready = true
        defer { try? chat1.close() }
        chat1.backgroundLeaseFactory = { name in
            BackgroundTaskLease(
                name: name,
                beginTask: { _, handler in
                    handler()
                    return UIBackgroundTaskIdentifier(rawValue: 701)
                },
                endTask: { _ in })
        }
        chat1.prepareForBackgroundSuspension()
        await chat1.backgroundSuspendTask?.value
        XCTAssertFalse(vault1.isHandleOpen, "Sync-expiring suspension lease must close MessageVault")
        XCTAssertNil(vault1.lastWalCheckpoint, "Expired suspension lease must skip WAL checkpoint")

        // P1 #2: Fatal storage error during background synchronize() still suspends & closes vault without checkpoint.
        let account2 = UUID()
        let vault2 = try makeVault(account: account2, root: root)
        try vault2.transaction { try vault2.put("local", "p2", Data("2".utf8)) }
        let chat2 = try ChatSession(
            api: I5ThrowingTransport(MessageVault.Failure.database(SQLITE_FULL)), userID: account2.uuidString)
        chat2.vault = vault2
        chat2.core = try MessagingCore(vault: vault2)
        chat2.history = try ConversationHistory(vault: vault2)
        chat2.profile = ChatProfile(id: account2, username: "i5p2", display_name: "I5 P2")
        chat2.ready = true
        defer { try? chat2.close() }
        chat2.isInBackground = true
        chat2.backgroundGate.isInBackground = true
        await chat2.synchronize()
        await chat2.backgroundSuspendTask?.value
        XCTAssertEqual(
            chat2.notice,
            String(localized: "Your device storage is full. Free up space to keep sending and saving messages."))
        XCTAssertFalse(vault2.isHandleOpen, "Fatal storage error while backgrounded must close MessageVault")
        XCTAssertNil(vault2.lastWalCheckpoint, "Fatal storage error suspend must skip WAL checkpoint")

        // P1 #3: Stale sync-lease expiration must NOT cancel unrelated active historyWork.
        let account3 = UUID()
        let vault3 = try makeVault(account: account3, root: root)
        let chat3 = try ChatSession(api: I5HangingTransport(), userID: account3.uuidString)
        chat3.vault = vault3
        chat3.core = try MessagingCore(vault: vault3)
        chat3.history = try ConversationHistory(vault: vault3)
        chat3.profile = ChatProfile(id: account3, username: "i5p3", display_name: "I5 P3")
        chat3.ready = true
        defer { try? chat3.close() }
        var staleSyncExpire: (@Sendable () -> Void)?
        chat3.backgroundLeaseFactory = { name in
            BackgroundTaskLease(
                name: name,
                beginTask: { _, handler in
                    if name == "vipi-vault-sync" { staleSyncExpire = handler }
                    return UIBackgroundTaskIdentifier(rawValue: 703)
                },
                endTask: { _ in })
        }
        let syncTask = Task { @MainActor in await chat3.synchronize() }
        await (chat3.api as! I5HangingTransport).waitUntilEntered()
        syncTask.cancel()
        await syncTask.value
        let historyEntered = OSAllocatedUnfairLock(initialState: false)
        let releaseHistory = DispatchSemaphore(value: 0)
        let historyTask = Task { @MainActor in
            try await chat3.historyWork { _ in
                historyEntered.withLock { $0 = true }
                _ = releaseHistory.wait(timeout: .now() + 2)
                return !Task.isCancelled
            }
        }
        var enteredOK = false
        for _ in 0..<200 {
            if historyEntered.withLock({ $0 }) {
                enteredOK = true
                break
            }
            try? await Task.sleep(for: .milliseconds(5))
        }
        XCTAssertTrue(enteredOK)
        staleSyncExpire?()
        releaseHistory.signal()
        let survivedStaleSyncExpire = try await historyTask.value
        XCTAssertTrue(survivedStaleSyncExpire, "Stale sync-lease expiration must never cancel historyWork")

        // P2 #7: Denied background lease skips historyWork and closes MessageVault.
        chat3.isInBackground = true
        chat3.backgroundGate.isInBackground = true
        try vault3.transaction { try vault3.put("local", "p7", Data("7".utf8)) }
        chat3.backgroundLeaseFactory = { name in
            BackgroundTaskLease(
                name: name,
                beginTask: { _, _ in .invalid },
                endTask: { _ in })
        }
        let ranDeniedWork = OSAllocatedUnfairLock(initialState: false)
        do {
            _ = try await chat3.historyWork { _ in
                ranDeniedWork.withLock { $0 = true }
                return true
            }
            XCTFail("Expected denied background historyWork to throw CancellationError")
        } catch is CancellationError {}
        XCTAssertFalse(ranDeniedWork.withLock { $0 })
        await chat3.backgroundSuspendTask?.value
        XCTAssertFalse(vault3.isHandleOpen)

        // P2 #8: O_NONBLOCK defeats FIFO hang in HistoryBackupCodec.openNoFollowForReading.
        let fifoURL = root.appendingPathComponent("trap.vipihistory")
        XCTAssertEqual(mkfifo(fifoURL.path, 0o600), 0)
        let start = ProcessInfo.processInfo.systemUptime
        XCTAssertThrowsError(try HistoryBackupCodec.openNoFollowForReading(url: fifoURL)) { error in
            guard case HistoryBackupCodec.Failure.damaged = error else {
                return XCTFail("Expected Failure.damaged for FIFO, got \(error)")
            }
        }
        XCTAssertLessThan((ProcessInfo.processInfo.systemUptime - start) * 1_000, 500)
    }
}
