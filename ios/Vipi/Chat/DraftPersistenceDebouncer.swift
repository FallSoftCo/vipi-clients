import Foundation
import os

/// Ownership: Per-composer debouncer collapsing rapid keystroke bursts into a single
/// serialized off-`@MainActor` encrypted draft write.
/// Threading: `@MainActor` API with synchronous `OSAllocatedUnfairLock` generation
/// invalidation so `cancelAndClear()` immediately prevents any queued or in-flight
/// stale draft write from resurrecting a sent draft.
@MainActor final class DraftPersistenceDebouncer {
    let scopeKey: UUID?
    private let delay: Duration
    private let writeOffMain: @Sendable (String, @escaping @Sendable () -> Bool) async throws -> Void
    private let onError: (@MainActor (Error) -> Void)?
    private let generationLock = OSAllocatedUnfairLock(initialState: 0)
    private var pendingText: String?
    private var debounceTask: Task<Void, Never>?
    private var writeChain: Task<Void, Never>?
    private var cancelled = false

    init(
        scopeKey: UUID? = nil,
        delay: Duration = .milliseconds(300),
        writeOffMain: @escaping @Sendable (String, @escaping @Sendable () -> Bool) async throws -> Void,
        onError: (@MainActor (Error) -> Void)? = nil
    ) {
        self.scopeKey = scopeKey
        self.delay = delay
        self.writeOffMain = writeOffMain
        self.onError = onError
    }

    convenience init(
        scopeKey: UUID? = nil,
        delay: Duration = .milliseconds(300),
        writeOffMain: @escaping @Sendable (String) async throws -> Void,
        onError: (@MainActor (Error) -> Void)? = nil
    ) {
        self.init(
            scopeKey: scopeKey,
            delay: delay,
            writeOffMain: { value, isCurrent in
                guard isCurrent() else { return }
                try await writeOffMain(value)
            },
            onError: onError)
    }

    func schedule(_ text: String) {
        guard !cancelled else { return }
        let gen = generationLock.withLock { state -> Int in
            state &+= 1
            return state
        }
        pendingText = text
        debounceTask?.cancel()
        let sleepDelay = delay
        debounceTask = Task { @MainActor [weak self] in
            do {
                try await Task.sleep(for: sleepDelay)
            } catch {
                return
            }
            guard let self, !Task.isCancelled else { return }
            self.debounceTask = nil
            self.enqueuePendingWrite(expectedGeneration: gen)
        }
    }

    func flush() async {
        debounceTask?.cancel()
        debounceTask = nil
        if let text = pendingText {
            let gen = generationLock.withLock { $0 }
            pendingText = nil
            appendWrite(text: text, expectedGeneration: gen)
        }
        await writeChain?.value
    }

    func flushDetached() {
        debounceTask?.cancel()
        debounceTask = nil
        guard let text = pendingText else { return }
        let gen = generationLock.withLock { $0 }
        pendingText = nil
        appendWrite(text: text, expectedGeneration: gen)
    }

    /// Cancels any pending or stale debounced write without writing back the old draft.
    /// Call right before sending so a late debounced save can never resurrect a sent draft.
    func cancelAndClear() {
        generationLock.withLock { $0 &+= 1 }
        pendingText = nil
        debounceTask?.cancel()
        debounceTask = nil
    }

    /// Invalidates stale writes and persists an empty draft off `@MainActor` so an
    /// earlier debounced prefix written before `send` cannot linger on reopen.
    func persistCleared() {
        guard !cancelled else { return }
        let gen = generationLock.withLock { state -> Int in
            state &+= 1
            return state
        }
        pendingText = nil
        debounceTask?.cancel()
        debounceTask = nil
        appendWrite(text: "", expectedGeneration: gen)
    }

    func cancel() {
        cancelled = true
        cancelAndClear()
        writeChain?.cancel()
        writeChain = nil
    }

    private func enqueuePendingWrite(expectedGeneration: Int) {
        guard !cancelled else { return }
        guard generationLock.withLock({ $0 == expectedGeneration }), let text = pendingText else { return }
        pendingText = nil
        appendWrite(text: text, expectedGeneration: expectedGeneration)
    }

    private func appendWrite(text: String, expectedGeneration: Int) {
        guard !cancelled else { return }
        let previous = writeChain
        let lock = generationLock
        let writer = writeOffMain
        let errorHandler = onError
        let task = Task.detached(priority: .userInitiated) {
            _ = await previous?.value
            let isCurrent: @Sendable () -> Bool = { lock.withLock { $0 == expectedGeneration } }
            guard !Task.isCancelled, isCurrent() else { return }
            do {
                try await writer(text, isCurrent)
            } catch is CancellationError {
                return
            } catch {
                guard let errorHandler, isCurrent() else { return }
                await errorHandler(error)
            }
        }
        writeChain = task
    }
}
