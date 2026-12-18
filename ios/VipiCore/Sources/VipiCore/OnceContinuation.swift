import Foundation

/// Lock-guarded one-shot wrapper around `CheckedContinuation<T, Never>` preventing
/// double-resume `SIGTRAP` traps when OS, Obj-C, or CFNetwork callbacks fire more than once.
public final class OnceContinuation<T>: @unchecked Sendable {
    private let lock = NSLock()
    private var continuation: CheckedContinuation<T, Never>?

    public init(_ continuation: CheckedContinuation<T, Never>) {
        self.continuation = continuation
    }

    @discardableResult
    public func resume(returning value: sending T) -> Bool {
        let active: CheckedContinuation<T, Never>? = lock.withLock {
            let current = continuation
            continuation = nil
            return current
        }
        guard let active else { return false }
        active.resume(returning: value)
        return true
    }

    @discardableResult
    public func resume() -> Bool where T == Void {
        resume(returning: ())
    }
}

/// Lock-guarded one-shot wrapper around `CheckedContinuation<T, Error>` preventing
/// double-resume `SIGTRAP` traps when OS, Obj-C, or CFNetwork callbacks fire more than once
/// (e.g., `URLSessionWebSocketTask.sendPing` completion firing twice on `cancel()`).
public final class OnceThrowingContinuation<T>: @unchecked Sendable {
    private let lock = NSLock()
    private var continuation: CheckedContinuation<T, Error>?

    public init(_ continuation: CheckedContinuation<T, Error>) {
        self.continuation = continuation
    }

    @discardableResult
    public func resume(returning value: sending T) -> Bool {
        let active: CheckedContinuation<T, Error>? = lock.withLock {
            let current = continuation
            continuation = nil
            return current
        }
        guard let active else { return false }
        active.resume(returning: value)
        return true
    }

    @discardableResult
    public func resume() -> Bool where T == Void {
        resume(returning: ())
    }

    @discardableResult
    public func resume(throwing error: Error) -> Bool {
        let active: CheckedContinuation<T, Error>? = lock.withLock {
            let current = continuation
            continuation = nil
            return current
        }
        guard let active else { return false }
        active.resume(throwing: error)
        return true
    }

    @discardableResult
    public func resume(with result: sending Result<T, Error>) -> Bool {
        let active: CheckedContinuation<T, Error>? = lock.withLock {
            let current = continuation
            continuation = nil
            return current
        }
        guard let active else { return false }
        active.resume(with: result)
        return true
    }
}
