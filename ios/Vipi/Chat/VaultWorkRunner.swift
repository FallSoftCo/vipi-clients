import Foundation
import os

/// Holds a single-owner reference (such as `MessagingCore`, `GroupsCrypto`, or
/// `GroupsV2CryptoWorker`) for strictly serialized execution inside a
/// `VaultWorkRunner` actor without enabling concurrent cross-thread access.
/// SQLite `MessageVault` handles remain synchronized independently via
/// `MessageVault.lock`; never pass a `VaultWorkBox` outside `vaultWork.run`.
final class VaultWorkBox<Value>: @unchecked Sendable {
    let value: Value

    init(_ value: Value) {
        self.value = value
    }
}

/// Thread-safe background/foreground state gate read synchronously by vault
/// checkpoint jobs without hopping back to `@MainActor` while holding SQLite locks.
final class VaultBackgroundGate: Sendable {
    private let state = OSAllocatedUnfairLock(initialState: false)

    var isInBackground: Bool {
        get { state.withLock { $0 } }
        set { state.withLock { $0 = newValue } }
    }
}

/// Ownership: Serial background executor running `MessageVault`, `LibSignalClient`,
/// and cryptographic journal work completely off `@MainActor`.
/// Threading: Swift `actor` executor guarantees FIFO, non-reentrant execution on
/// the cooperative background pool (`Thread.isMainThread == false`) when closures
/// stay synchronous.
/// Security: Synchronous `invalidate()` bumps an atomic closed/generation latch so
/// late tasks queued before `close()` / sign-out abort before touching a closed vault.
actor VaultWorkRunner {
    private struct LifecycleState {
        var closed = false
        var generation = 0
    }

    private let lifecycle = OSAllocatedUnfairLock(initialState: LifecycleState())

    nonisolated var currentGeneration: Int {
        lifecycle.withLock { $0.generation }
    }

    nonisolated var isClosed: Bool {
        lifecycle.withLock { $0.closed }
    }

    nonisolated func invalidate() {
        lifecycle.withLock {
            $0.closed = true
            $0.generation &+= 1
        }
    }

    nonisolated func checkOpen(expectedGeneration: Int? = nil) throws {
        try Task.checkCancellation()
        let snapshot = lifecycle.withLock { $0 }
        guard !snapshot.closed else { throw CancellationError() }
        if let expectedGeneration, snapshot.generation != expectedGeneration {
            throw CancellationError()
        }
    }

    func run<T: Sendable>(
        expectedGeneration: Int? = nil,
        _ operation: @Sendable () throws -> T
    ) throws -> T {
        try checkOpen(expectedGeneration: expectedGeneration)
        return try operation()
    }
}
