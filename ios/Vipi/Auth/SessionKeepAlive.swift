import BackgroundTasks
import Foundation
import UIKit
import VipiCore

/// Awaits an unstructured single-flight `Task` while allowing the individual
/// caller to exit promptly on cancellation without aborting or clearing the
/// underlying token-rotation task.
final class SingleFlightWaiter: @unchecked Sendable {
    private let lock = NSLock()
    private var continuation: OnceThrowingContinuation<String>?
    private var settled = false

    func wait(on task: Task<String, Error>) async throws -> String {
        try Task.checkCancellation()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let once = OnceThrowingContinuation(continuation)
                lock.lock()
                if settled {
                    lock.unlock()
                    once.resume(throwing: CancellationError())
                    return
                }
                self.continuation = once
                lock.unlock()

                Task {
                    let result = await task.result
                    self.resume(with: result)
                }
            }
        } onCancel: {
            self.resume(with: .failure(CancellationError()))
        }
    }

    private func resume(with result: Result<String, Error>) {
        lock.lock()
        guard !settled else {
            lock.unlock()
            return
        }
        settled = true
        let active = continuation
        continuation = nil
        lock.unlock()
        active?.resume(with: result)
    }
}

/// Guards a token refresh, vault checkpoint, or sync pass against iOS process suspension.
final class BackgroundTaskLease: @unchecked Sendable {
    private let lock = NSLock()
    private var identifier: UIBackgroundTaskIdentifier = .invalid
    private var ended = false
    private var expired = false
    private var beginReturnedInvalid = false
    private var expirationCallback: (@Sendable () -> Void)?
    private let endTask: @MainActor (UIBackgroundTaskIdentifier) -> Void

    @MainActor init(
        name: String,
        beginTask: @MainActor (String, @escaping @Sendable () -> Void) -> UIBackgroundTaskIdentifier = {
            taskName, handler in
            UIApplication.shared.beginBackgroundTask(withName: taskName, expirationHandler: handler)
        },
        endTask: @escaping @MainActor (UIBackgroundTaskIdentifier) -> Void = {
            UIApplication.shared.endBackgroundTask($0)
        },
        onExpiration: (@Sendable () -> Void)? = nil
    ) {
        self.endTask = endTask
        self.expirationCallback = onExpiration
        let id = beginTask(name) { [weak self] in
            self?.handleExpiration()
        }
        var shouldEndStale = false
        lock.lock()
        if ended || expired {
            shouldEndStale = (id != .invalid)
        } else {
            identifier = id
            beginReturnedInvalid = (id == .invalid)
        }
        lock.unlock()
        if shouldEndStale {
            endTask(id)
        }
    }

    deinit {
        let (stale, _) = takeIdentifierAndCallback(markExpired: false)
        guard stale != .invalid else { return }
        let endTask = self.endTask
        Task { @MainActor in
            endTask(stale)
        }
    }

    var hasActiveTask: Bool {
        lock.lock()
        defer { lock.unlock() }
        return !ended && !expired && identifier != .invalid
    }

    var hasExpired: Bool {
        lock.lock()
        defer { lock.unlock() }
        return expired
    }

    var wasLeaseDenied: Bool {
        lock.lock()
        defer { lock.unlock() }
        return beginReturnedInvalid
    }

    private func handleExpiration() {
        let (stale, callback) = takeIdentifierAndCallback(markExpired: true)
        callback?()
        guard stale != .invalid else { return }
        let endTask = self.endTask
        // UIKit invokes the expiration handler on the main thread and requires
        // `endBackgroundTask` to run synchronously before returning.
        if Thread.isMainThread {
            MainActor.assumeIsolated {
                endTask(stale)
            }
        } else {
            Task { @MainActor in
                endTask(stale)
            }
        }
    }

    private func takeIdentifierAndCallback(markExpired: Bool) -> (UIBackgroundTaskIdentifier, (@Sendable () -> Void)?) {
        lock.lock()
        defer { lock.unlock() }
        guard !ended else {
            return (.invalid, nil)
        }
        ended = true
        if markExpired {
            expired = true
        }
        let current = identifier
        let callback = expirationCallback
        identifier = .invalid
        expirationCallback = nil
        return (current, callback)
    }

    func setExpirationHandler(_ handler: @escaping @Sendable () -> Void) {
        var invokeNow = false
        lock.lock()
        if expired {
            invokeNow = true
        } else if !ended && !beginReturnedInvalid {
            expirationCallback = handler
        }
        lock.unlock()
        if invokeNow {
            handler()
        }
    }

    @MainActor func end() {
        let (current, _) = takeIdentifierAndCallback(markExpired: false)
        guard current != .invalid else { return }
        endTask(current)
    }
}

/// Ownership: Registers and schedules the periodic `BGAppRefreshTask` that keeps
/// single-use rotating refresh tokens alive across long periods of inactivity.
/// Threading: `@MainActor`; task registration runs once during app launch.
@MainActor final class SessionKeepAlive {
    static let shared = SessionKeepAlive()
    static let taskIdentifier = "co.fallsoft.vipi.session-refresh"
    static let refreshInterval: TimeInterval = 12 * 3600

    private final class RefreshCompletion: @unchecked Sendable {
        private let lock = NSLock()
        private var task: BGAppRefreshTask?

        init(_ task: BGAppRefreshTask) {
            self.task = task
        }

        func complete(success: Bool) {
            lock.lock()
            let current = task
            task = nil
            lock.unlock()
            current?.setTaskCompleted(success: success)
        }
    }

    private weak var authentication: AuthenticationManager?
    private var registered = false

    private init() {}

    func bind(authentication: AuthenticationManager) {
        self.authentication = authentication
    }

    func register() {
        guard !registered else { return }
        registered = BGTaskScheduler.shared.register(
            forTaskWithIdentifier: Self.taskIdentifier,
            using: .main
        ) { [weak self] task in
            guard let appRefreshTask = task as? BGAppRefreshTask else {
                task.setTaskCompleted(success: false)
                return
            }
            MainActor.assumeIsolated {
                self?.handle(appRefreshTask)
            }
        }
    }

    func scheduleIfAuthenticated(authentication: AuthenticationManager? = nil) {
        let auth = authentication ?? self.authentication
        guard let auth, (auth.session != nil || auth.pendingProtectedDataReload), !auth.isGuest else {
            cancel()
            return
        }
        let request = BGAppRefreshTaskRequest(identifier: Self.taskIdentifier)
        request.earliestBeginDate = Date(timeIntervalSinceNow: Self.refreshInterval)
        try? BGTaskScheduler.shared.submit(request)
    }

    func cancel() {
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.taskIdentifier)
    }

    private func handle(_ task: BGAppRefreshTask) {
        scheduleIfAuthenticated()
        let completion = RefreshCompletion(task)
        let work = Task { @MainActor [weak self] in
            guard let self, let authentication = self.authentication else {
                completion.complete(success: true)
                return
            }
            authentication.reloadSessionIfNeeded()
            if authentication.session == nil {
                if !authentication.pendingProtectedDataReload {
                    self.cancel()
                }
                completion.complete(success: true)
                return
            }
            let outcome = await authentication.refreshSessionIfNeeded()
            let shouldFinishCleanly = outcome || authentication.lastRefreshBlockedBySignIn
            completion.complete(success: shouldFinishCleanly)
        }
        task.expirationHandler = {
            work.cancel()
            completion.complete(success: false)
        }
    }
}
