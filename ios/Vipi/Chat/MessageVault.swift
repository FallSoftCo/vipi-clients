import Foundation
import CryptoKit
import SQLite3
import os

/// Ownership: Per-account encrypted SQLite key-value store backing Signal ratchet
/// state, message journals, group rosters, and cached derivative records.
/// Threading: Synchronized via `NSRecursiveLock` (`@unchecked Sendable`); reads run
/// in `readTransaction` (`BEGIN DEFERRED`) and writes run in `writeTransaction` /
/// `transaction` (`BEGIN IMMEDIATE`), rejecting nested transactions and writes inside
/// read-only transactions.
/// Security: Encrypts every value with AES-GCM under a Keychain-resident account key
/// and blinds low-entropy lookup keys via `HMAC-SHA256` (`opaqueID`).
final class MessageVault: @unchecked Sendable {
    enum DatabaseErrorKind: Equatable, Sendable {
        case storageFull
        case corrupt
        case busy
        case other(Int32)
    }
    enum WalCheckpointMode: String, Sendable {
        case passive = "PASSIVE"
        case truncate = "TRUNCATE"
    }
    struct WalCheckpointResult: Equatable, Sendable {
        let busy: Int32
        let log: Int32
        let checkpointed: Int32
        var isFullyCheckpointed: Bool {
            busy == 0 && log >= 0 && checkpointed >= log
        }
    }
    struct WalCheckpointRecord: Equatable, Sendable {
        let mode: WalCheckpointMode
        let result: WalCheckpointResult?
        let errorCode: Int32?
    }
    enum Failure: Error {
        case database(Int32), missingKey, incompatible, transactionRequired, nestedTransaction, invalidRecord,
            readOnlyTransaction

        var databaseErrorKind: DatabaseErrorKind? {
            guard case .database(let code) = self else { return nil }
            return MessageVault.classifyDatabaseCode(code)
        }
    }
    static func classifyDatabaseCode(_ code: Int32) -> DatabaseErrorKind {
        switch code & 0xFF {
        case SQLITE_FULL:
            return .storageFull
        case SQLITE_CORRUPT, SQLITE_NOTADB:
            return .corrupt
        case SQLITE_BUSY, SQLITE_LOCKED:
            return .busy
        default:
            return .other(code)
        }
    }
    static func classify(_ error: Error) -> DatabaseErrorKind? {
        if let vaultError = error as? Failure, case .database(let code) = vaultError {
            return classifyDatabaseCode(code)
        }
        if let posix = error as? POSIXError, posix.code == .ENOSPC || posix.code == .EDQUOT {
            return .storageFull
        }
        let nsError = error as NSError
        if nsError.domain == NSCocoaErrorDomain && nsError.code == NSFileWriteOutOfSpaceError {
            return .storageFull
        }
        if nsError.domain == NSPOSIXErrorDomain
            && (nsError.code == Int(ENOSPC) || nsError.code == Int(EDQUOT))
        {
            return .storageFull
        }
        return nil
    }
    static func nonPIILogDescription(_ error: Error) -> String {
        if let vaultError = error as? Failure {
            switch vaultError {
            case .database(let code):
                switch classifyDatabaseCode(code) {
                case .storageFull: return "sqlite_full(\(code))"
                case .corrupt: return "sqlite_corrupt(\(code))"
                case .busy: return "sqlite_busy(\(code))"
                case .other: return "sqlite(\(code))"
                }
            case .missingKey: return "vault_missing_key"
            case .incompatible: return "vault_incompatible"
            case .transactionRequired: return "vault_tx_required"
            case .nestedTransaction: return "vault_nested_tx"
            case .invalidRecord: return "vault_invalid_record"
            case .readOnlyTransaction: return "vault_read_only"
            }
        }
        if classify(error) == .storageFull {
            let ns = error as NSError
            return "storage_full(\(ns.domain):\(ns.code))"
        }
        let ns = error as NSError
        return "\(ns.domain)(\(ns.code))"
    }
    private enum TransactionMode {
        case readOnly, readWrite
    }
    private enum PreparedQuery: Int {
        case get, put, remove, ids, pageIDs
    }
    let account: UUID
    let url: URL
    private var database: OpaquePointer?
    private let key: SymmetricKey
    private let isPreviewConnection: Bool
    private var isSuspended = false
    private var recordedWalCheckpoint: WalCheckpointRecord?
    private let lock = NSRecursiveLock()
    private var transactionThread: Thread?
    private var transactionMode: TransactionMode?
    private var preparedStatements: [PreparedQuery: OpaquePointer] = [:]
    #if DEBUG
    private var readTransactionCounter = 0
    private var writeTransactionCounter = 0
    var debugReadTransactionCount: Int { lock.withLock { readTransactionCounter } }
    var debugWriteTransactionCount: Int { lock.withLock { writeTransactionCounter } }
    var debugIsInTransaction: Bool { lock.withLock { transactionThread != nil } }
    func debugResetTransactionCounts() {
        lock.withLock {
            readTransactionCounter = 0
            writeTransactionCounter = 0
        }
    }
    #endif
    private static let keyLock = NSLock()
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "vault")
    private let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

    /// Low-entropy vocabulary is never exposed as a plain hash in SQLite keys.
    func opaqueID(scope: String, value: String) -> String {
        HMAC<SHA256>.authenticationCode(for: Data((scope + "\0" + value).utf8), using: key)
            .map { String(format: "%02x", $0) }.joined()
    }

    init(account: UUID, directory: URL? = nil, previewKey: Data? = nil) throws {
        self.account = account
        self.isPreviewConnection = previewKey != nil
        Self.keyLock.lock()
        defer { Self.keyLock.unlock() }
        let root: URL
        #if VIPI_NOTIFICATION_EXTENSION
        guard let directory, previewKey != nil else { throw Failure.missingKey }
        root = directory
        #else
        root = try directory ?? NotificationAccess.storageRoot(for: account)
        #endif
        var folder = root.appendingPathComponent(account.uuidString.lowercased(), isDirectory: true)
        url = folder.appendingPathComponent("messages.sqlite")
        var newAccount = false
        #if !VIPI_NOTIFICATION_EXTENSION
        let initializationKey = "messages-initializing-" + account.uuidString.lowercased()
        #endif
        if let previewKey {
            guard previewKey.count == 32, FileManager.default.fileExists(atPath: url.path) else {
                throw Failure.missingKey
            }
            key = SymmetricKey(data: previewKey)
        } else {
            #if VIPI_NOTIFICATION_EXTENSION
            throw Failure.missingKey
            #else
            let keyName = "messages-\(account.uuidString.lowercased())"
            if directory == nil { newAccount = try KeychainStore.read(account: initializationKey) == Data([1]) }
            if let data = try KeychainStore.read(account: keyName) {
                guard data.count == 32,
                    directory != nil || newAccount || FileManager.default.fileExists(atPath: url.path)
                else { throw Failure.missingKey }
                key = SymmetricKey(data: data)
            } else {
                guard !FileManager.default.fileExists(atPath: url.path) else { throw Failure.missingKey }
                // A first launch can end after writing its key but before creating SQLite.
                // Only this explicit initialization may recover a missing production database.
                if directory == nil { try KeychainStore.save(Data([1]), account: initializationKey) }
                let created = SymmetricKey(size: .bits256)
                try KeychainStore.save(created.withUnsafeBytes { Data($0) }, account: keyName)
                key = created
                newAccount = true
            }
            try FileManager.default.createDirectory(
                at: folder, withIntermediateDirectories: true,
                attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try folder.setResourceValues(values)
            #endif
        }
        let flags =
            SQLITE_OPEN_READWRITE | SQLITE_OPEN_FULLMUTEX
            | SQLITE_OPEN_FILEPROTECTION_COMPLETEUNTILFIRSTUSERAUTHENTICATION
            | (previewKey == nil ? SQLITE_OPEN_CREATE : 0)
        let code = sqlite3_open_v2(url.path, &database, flags, nil)
        guard code == SQLITE_OK else {
            if let database { sqlite3_close(database) }
            database = nil
            throw Failure.database(code)
        }
        do {
            try configureOpenConnection(createTable: previewKey == nil)
            if previewKey != nil {
                try readTransaction {
                    guard try get("metadata", "schema") == Data([1]) else { throw Failure.incompatible }
                }
            } else {
                try writeTransaction {
                    if let version = try get("metadata", "schema") {
                        guard version == Data([1]) else { throw Failure.incompatible }
                    } else {
                        try put("metadata", "schema", Data([1]))
                        if newAccount {
                            try put("local", "outside-previews", JSONEncoder().encode(NotificationConsent()))
                            try put("local", "foreground-previews", Data([1]))
                        }
                    }
                }
            }
            NotificationAccess.applyBackgroundSafeProtection(to: folder, databaseURL: url)
            #if !VIPI_NOTIFICATION_EXTENSION
            if previewKey == nil, directory == nil, newAccount {
                try KeychainStore.deleteChecked(account: initializationKey)
            }
            #endif
        } catch {
            finalizePreparedStatements()
            sqlite3_close(database)
            database = nil
            throw error
        }
    }

    private func configureOpenConnection(createTable: Bool) throws {
        sqlite3_busy_timeout(database, 5000)
        if !isPreviewConnection && createTable {
            try execute("PRAGMA auto_vacuum=INCREMENTAL")
            try execute("PRAGMA journal_mode=WAL")
        }
        try execute("PRAGMA synchronous=FULL")
        try execute("PRAGMA mmap_size=0")
        if isPreviewConnection {
            try execute("PRAGMA cache_size=-1000")
            try execute("PRAGMA wal_autocheckpoint=0")
        } else {
            try execute("PRAGMA cache_size=-4000")
            try execute("PRAGMA wal_autocheckpoint=1000")
            if createTable {
                try execute(
                    "CREATE TABLE IF NOT EXISTS records (kind TEXT NOT NULL, id TEXT NOT NULL, value BLOB NOT NULL, PRIMARY KEY(kind,id))"
                )
            }
        }
    }

    private func reopenIfSuspendedLocked() throws {
        guard database == nil, isSuspended else { return }
        let flags =
            SQLITE_OPEN_READWRITE | SQLITE_OPEN_FULLMUTEX
            | SQLITE_OPEN_FILEPROTECTION_COMPLETEUNTILFIRSTUSERAUTHENTICATION
        var handle: OpaquePointer?
        let code = sqlite3_open_v2(url.path, &handle, flags, nil)
        guard code == SQLITE_OK, let handle else {
            if let handle { sqlite3_close(handle) }
            throw Failure.database(code)
        }
        database = handle
        do {
            try configureOpenConnection(createTable: false)
            NotificationAccess.applyBackgroundSafeProtection(
                to: url.deletingLastPathComponent(), databaseURL: url)
            isSuspended = false
        } catch {
            finalizePreparedStatements()
            sqlite3_close(handle)
            database = nil
            throw error
        }
    }

    /// Executes `PRAGMA wal_checkpoint(<mode>)`, returning `(busy, log, checkpointed)` and
    /// logging SQLite error codes or incomplete checkpoints instead of silently discarding them.
    @discardableResult
    func checkpointWal(_ mode: WalCheckpointMode) throws -> WalCheckpointResult {
        lock.lock()
        defer { lock.unlock() }
        guard transactionThread == nil else { throw Failure.nestedTransaction }
        return try checkpointWalLocked(mode)
    }

    var lastWalCheckpoint: WalCheckpointRecord? {
        lock.lock()
        defer { lock.unlock() }
        return recordedWalCheckpoint
    }

    private func checkpointWalLocked(_ mode: WalCheckpointMode) throws -> WalCheckpointResult {
        guard let database else {
            recordedWalCheckpoint = WalCheckpointRecord(mode: mode, result: nil, errorCode: SQLITE_MISUSE)
            Self.logger.error(
                "vault_wal_checkpoint_failed mode=\(mode.rawValue, privacy: .public) code=\(SQLITE_MISUSE, privacy: .public)"
            )
            throw Failure.database(SQLITE_MISUSE)
        }
        var stmt: OpaquePointer?
        let sql = "PRAGMA wal_checkpoint(\(mode.rawValue))"
        let prepareCode = sqlite3_prepare_v2(database, sql, -1, &stmt, nil)
        guard prepareCode == SQLITE_OK, let stmt else {
            if let stmt { sqlite3_finalize(stmt) }
            recordedWalCheckpoint = WalCheckpointRecord(mode: mode, result: nil, errorCode: prepareCode)
            Self.logger.error(
                "vault_wal_checkpoint_prepare_failed mode=\(mode.rawValue, privacy: .public) code=\(prepareCode, privacy: .public)"
            )
            throw Failure.database(prepareCode)
        }
        defer { sqlite3_finalize(stmt) }
        let stepCode = sqlite3_step(stmt)
        guard stepCode == SQLITE_ROW || stepCode == SQLITE_DONE else {
            recordedWalCheckpoint = WalCheckpointRecord(mode: mode, result: nil, errorCode: stepCode)
            Self.logger.error(
                "vault_wal_checkpoint_failed mode=\(mode.rawValue, privacy: .public) code=\(stepCode, privacy: .public)"
            )
            throw Failure.database(stepCode)
        }
        let result: WalCheckpointResult
        if stepCode == SQLITE_ROW {
            result = WalCheckpointResult(
                busy: sqlite3_column_int(stmt, 0),
                log: sqlite3_column_int(stmt, 1),
                checkpointed: sqlite3_column_int(stmt, 2)
            )
        } else {
            result = WalCheckpointResult(busy: 0, log: 0, checkpointed: 0)
        }
        recordedWalCheckpoint = WalCheckpointRecord(mode: mode, result: result, errorCode: nil)
        if !result.isFullyCheckpointed {
            Self.logger.notice(
                "vault_wal_checkpoint_incomplete mode=\(mode.rawValue, privacy: .public) busy=\(result.busy, privacy: .public) log=\(result.log, privacy: .public) checkpointed=\(result.checkpointed, privacy: .public)"
            )
        }
        return result
    }

    /// Runs a WAL checkpoint and closes the SQLite handle cleanly before iOS background
    /// suspension so zero WAL/SHM POSIX locks remain open (`0xdead10cc` prevention).
    /// Pass `passive: true` and `shouldAbort` from foreground-contention-sensitive paths
    /// so returning to foreground aborts cleanly without blocking on `TRUNCATE`.
    /// Pass `skipCheckpoint` when a background task lease expires while still backgrounded
    /// so the handle closes immediately without running a slow checkpoint.
    /// Any subsequent transaction transparently reopens the connection.
    func checkpointAndSuspend(
        passive: Bool = false,
        shouldAbort: (() -> Bool)? = nil,
        skipCheckpoint: (() -> Bool)? = nil
    ) throws {
        lock.lock()
        defer { lock.unlock() }
        guard shouldAbort?() != true else { return }
        guard transactionThread == nil else { throw Failure.nestedTransaction }
        guard let database else { return }
        var fatalCheckpointError: Error?
        if skipCheckpoint?() != true {
            let mode: WalCheckpointMode = passive ? .passive : .truncate
            do {
                _ = try checkpointWalLocked(mode)
            } catch {
                let kind = Self.classify(error)
                let errSummary = Self.nonPIILogDescription(error)
                Self.logger.error(
                    "vault_wal_checkpoint_suspend_failed mode=\(mode.rawValue, privacy: .public) error=\(errSummary, privacy: .public)"
                )
                if kind == .storageFull || kind == .corrupt {
                    fatalCheckpointError = error
                }
            }
        }
        guard shouldAbort?() != true else { return }
        NotificationAccess.applyBackgroundSafeProtection(
            to: url.deletingLastPathComponent(), databaseURL: url)
        finalizePreparedStatements()
        let code = sqlite3_close(database)
        guard code == SQLITE_OK else { throw Failure.database(code) }
        self.database = nil
        self.isSuspended = true
        if let fatalCheckpointError {
            throw fatalCheckpointError
        }
    }

    /// Runs a bounded non-blocking `PRAGMA wal_checkpoint(PASSIVE)` when the `-wal` file
    /// exceeds `thresholdBytes` (default 2 MiB) so NSE previews never let WAL bloat approach
    /// iOS's 24 MiB extension Jetsam limit while never stalling behind another process.
    @discardableResult
    func checkpointWalPassivelyIfNeeded(thresholdBytes: Int64 = 2 * 1024 * 1024) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard transactionThread == nil, database != nil else { return false }
        let walPath = url.path + "-wal"
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: walPath),
            let sizeNumber = attrs[.size] as? NSNumber,
            sizeNumber.int64Value > thresholdBytes
        else { return false }
        do {
            return try checkpointWalLocked(.passive).isFullyCheckpointed
        } catch {
            return false
        }
    }

    var isHandleOpen: Bool {
        lock.lock()
        defer { lock.unlock() }
        return database != nil
    }
    #if DEBUG
    func setBusyTimeoutForTesting(_ milliseconds: Int32) {
        lock.lock()
        defer { lock.unlock() }
        if let database {
            sqlite3_busy_timeout(database, max(0, milliseconds))
        }
    }
    #endif
    func notificationConsent() throws -> NotificationConsent? {
        guard let data = try get("local", "outside-previews"), data != Data([0]) else { return nil }
        return try JSONDecoder().decode(NotificationConsent.self, from: data)
    }
    #if !VIPI_NOTIFICATION_EXTENSION
    func authorizeNotifications(_ consent: NotificationConsent) throws {
        guard
            url.deletingLastPathComponent().deletingLastPathComponent().standardizedFileURL
                == NotificationAccess.root?.standardizedFileURL
        else { return }
        try NotificationAccess.authorize(
            .init(account: account, epoch: consent.epoch, key: key.withUnsafeBytes { Data($0) }))
    }
    #endif
    private func finalizePreparedStatements() {
        for stmt in preparedStatements.values {
            sqlite3_finalize(stmt)
        }
        preparedStatements.removeAll()
    }
    deinit {
        finalizePreparedStatements()
        if let database { sqlite3_close(database) }
    }
    func close() throws {
        lock.lock()
        defer { lock.unlock() }
        guard transactionThread == nil else { throw Failure.nestedTransaction }
        isSuspended = false
        guard let database else { return }
        finalizePreparedStatements()
        let code = sqlite3_close(database)
        guard code == SQLITE_OK else { throw Failure.database(code) }
        self.database = nil
    }
    func incrementalVacuum(pages: Int = 64) throws {
        lock.lock()
        defer { lock.unlock() }
        guard transactionThread == nil else { throw Failure.nestedTransaction }
        try reopenIfSuspendedLocked()
        try execute("PRAGMA incremental_vacuum(\(max(1, pages)))")
    }
    /// Read-only transaction using `BEGIN DEFERRED` (never `BEGIN IMMEDIATE`).
    /// Main-app UI and sync paths must invoke `MessageVault` off `@MainActor` (e.g. via
    /// `VaultWorkRunner`) so AES-GCM decryption and WAL contention never stall frame rendering.
    func readTransaction<T>(shouldAbort: (() -> Bool)? = nil, _ operation: () throws -> T) throws -> T {
        try runTransaction(mode: .readOnly, beginSQL: "BEGIN DEFERRED", shouldAbort: shouldAbort, operation)
    }
    func writeTransaction<T>(shouldAbort: (() -> Bool)? = nil, _ operation: () throws -> T) throws -> T {
        try runTransaction(mode: .readWrite, beginSQL: "BEGIN IMMEDIATE", shouldAbort: shouldAbort, operation)
    }
    func transaction<T>(shouldAbort: (() -> Bool)? = nil, _ operation: () throws -> T) throws -> T {
        try writeTransaction(shouldAbort: shouldAbort, operation)
    }
    private func runTransaction<T>(
        mode: TransactionMode, beginSQL: String, shouldAbort: (() -> Bool)? = nil, _ operation: () throws -> T
    ) throws -> T {
        lock.lock()
        defer { lock.unlock() }
        guard transactionThread == nil else { throw Failure.nestedTransaction }
        if shouldAbort?() == true { throw CancellationError() }
        try reopenIfSuspendedLocked()
        try execute(beginSQL)
        #if DEBUG
        switch mode {
        case .readOnly: readTransactionCounter &+= 1
        case .readWrite: writeTransactionCounter &+= 1
        }
        #endif
        transactionThread = Thread.current
        transactionMode = mode
        defer {
            transactionThread = nil
            transactionMode = nil
        }
        do {
            let value = try operation()
            if shouldAbort?() == true { throw CancellationError() }
            try execute("COMMIT")
            return value
        } catch {
            try? execute("ROLLBACK")
            throw error
        }
    }
    private func execute(_ sql: String) throws {
        guard database != nil else { throw Failure.database(SQLITE_MISUSE) }
        let code = sqlite3_exec(database, sql, nil, nil, nil)
        guard code == SQLITE_OK else { throw Failure.database(code) }
    }
    private static func isValidKind(_ kind: String) -> Bool {
        let utf8 = kind.utf8
        guard (1...48).contains(utf8.count) else { return false }
        for byte in utf8 {
            if !((byte >= 97 && byte <= 122) || byte == 45) { return false }
        }
        return true
    }
    private func aad(_ kind: String, _ id: String, requiresWrite: Bool = false) throws -> Data {
        guard transactionThread === Thread.current else { throw Failure.transactionRequired }
        if requiresWrite && transactionMode != .readWrite {
            throw Failure.readOnlyTransaction
        }
        guard Self.isValidKind(kind), (1...512).contains(id.utf16.count), !id.utf8.contains(0) else {
            throw Failure.invalidRecord
        }
        return Data("vipi.messages.v1\0\(account.uuidString.lowercased())\0\(kind)\0\(id)".utf8)
    }
    private func cachedStatement(for query: PreparedQuery, sql: String) throws -> OpaquePointer {
        guard let database else { throw Failure.database(SQLITE_MISUSE) }
        if let existing = preparedStatements[query] { return existing }
        var raw: OpaquePointer?
        let code = sqlite3_prepare_v2(database, sql, -1, &raw, nil)
        guard code == SQLITE_OK, let raw else { throw Failure.database(code) }
        preparedStatements[query] = raw
        return raw
    }
    private func statement<T>(
        _ query: PreparedQuery, _ sql: String, _ kind: String, _ id: String? = nil,
        body: (OpaquePointer) throws -> T
    ) throws -> T {
        let raw = try cachedStatement(for: query, sql: sql)
        defer {
            sqlite3_clear_bindings(raw)
            sqlite3_reset(raw)
        }
        guard sqlite3_bind_text(raw, 1, kind, -1, transient) == SQLITE_OK else { throw Failure.invalidRecord }
        if let id {
            guard sqlite3_bind_text(raw, 2, id, -1, transient) == SQLITE_OK else { throw Failure.invalidRecord }
        }
        return try body(raw)
    }
    func get(_ kind: String, _ id: String) throws -> Data? {
        lock.lock()
        defer { lock.unlock() }
        let associated = try aad(kind, id)
        return try statement(.get, "SELECT value FROM records WHERE kind=? AND id=?", kind, id) { raw in
            let code = sqlite3_step(raw)
            if code == SQLITE_DONE { return nil }
            guard code == SQLITE_ROW else { throw Failure.database(code) }
            let length = Int(sqlite3_column_bytes(raw, 0))
            guard (29...2_097_181).contains(length), let pointer = sqlite3_column_blob(raw, 0) else {
                throw Failure.invalidRecord
            }
            let bytes = Data(bytes: pointer, count: length)
            guard bytes.first == 1 else { throw Failure.invalidRecord }
            return try AES.GCM.open(
                AES.GCM.SealedBox(combined: bytes.dropFirst()), using: key, authenticating: associated)
        }
    }
    func put(_ kind: String, _ id: String, _ value: Data) throws {
        lock.lock()
        defer { lock.unlock() }
        let associated = try aad(kind, id, requiresWrite: true)
        guard value.count <= 2_097_152 else { throw Failure.invalidRecord }
        let encrypted = try AES.GCM.seal(value, using: key, authenticating: associated)
        guard let combined = encrypted.combined else { throw Failure.invalidRecord }
        let bytes = Data([1]) + combined
        try statement(.put, "INSERT OR REPLACE INTO records(kind,id,value) VALUES(?,?,?)", kind, id) { raw in
            let bound = bytes.withUnsafeBytes { sqlite3_bind_blob(raw, 3, $0.baseAddress, Int32($0.count), transient) }
            guard bound == SQLITE_OK else { throw Failure.database(bound) }
            let code = sqlite3_step(raw)
            guard code == SQLITE_DONE else { throw Failure.database(code) }
        }
    }
    func remove(_ kind: String, _ id: String) throws {
        lock.lock()
        defer { lock.unlock() }
        _ = try aad(kind, id, requiresWrite: true)
        try statement(.remove, "DELETE FROM records WHERE kind=? AND id=?", kind, id) { raw in
            let code = sqlite3_step(raw)
            guard code == SQLITE_DONE else { throw Failure.database(code) }
        }
    }
    #if DEBUG
    private var debugIDsQueryCountByKind: [String: Int] = [:]

    func resetDebugQueryCounts() {
        lock.lock()
        defer { lock.unlock() }
        debugIDsQueryCountByKind.removeAll()
    }

    func debugIDsQueryCount(for kind: String) -> Int {
        lock.lock()
        defer { lock.unlock() }
        return debugIDsQueryCountByKind[kind, default: 0]
    }
    #endif

    func ids(_ kind: String) throws -> [String] {
        lock.lock()
        defer { lock.unlock() }
        #if DEBUG
        debugIDsQueryCountByKind[kind, default: 0] += 1
        #endif
        _ = try aad(kind, "enumerate")
        return try statement(.ids, "SELECT id FROM records WHERE kind=? ORDER BY id", kind) { raw in
            var result: [String] = []
            while true {
                let code = sqlite3_step(raw)
                if code == SQLITE_DONE { return result }
                guard code == SQLITE_ROW, let text = sqlite3_column_text(raw, 0) else { throw Failure.database(code) }
                result.append(String(cString: text))
            }
        }
    }
    /// Indexed keyset pagination. Prefixes contain only opaque conversation IDs.
    func pageIDs(_ kind: String, prefix: String, before: String? = nil, limit: Int = 50) throws -> [String] {
        lock.lock()
        defer { lock.unlock() }
        _ = try aad(kind, prefix.isEmpty ? "enumerate" : prefix)
        guard (1...100).contains(limit) else { throw Failure.invalidRecord }
        let upper = prefix + "\u{FFFF}"
        return try statement(
            .pageIDs,
            "SELECT id FROM records WHERE kind=? AND id>=? AND id<? AND id<? ORDER BY id DESC LIMIT ?", kind, prefix
        ) { raw in
            guard sqlite3_bind_text(raw, 3, upper, -1, transient) == SQLITE_OK,
                sqlite3_bind_text(raw, 4, before ?? upper, -1, transient) == SQLITE_OK,
                sqlite3_bind_int(raw, 5, Int32(limit)) == SQLITE_OK
            else { throw Failure.invalidRecord }
            var result: [String] = []
            while true {
                let code = sqlite3_step(raw)
                if code == SQLITE_DONE { return result }
                guard code == SQLITE_ROW, let text = sqlite3_column_text(raw, 0) else { throw Failure.database(code) }
                result.append(String(cString: text))
            }
        }
    }
}
