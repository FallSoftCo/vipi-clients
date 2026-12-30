import Foundation
import VipiCore

/// A wake-up hint contains no message, sender, ciphertext or translation. The
/// ordinary authenticated inbox/receipt path remains the only delivery path.
@MainActor protocol ForegroundEventSocket: AnyObject {
    var failureCode: Int { get }
    var hasAcceptedConnection: Bool { get }
    var retryAfterSeconds: TimeInterval? { get }
    func receiveHint() async throws
    func receiveEvent() async throws -> ChatForegroundEvent
    func refreshAuthorization() async throws
    func onSocketOpen(_ handler: @escaping @MainActor () -> Void)
    func close()
}

extension ForegroundEventSocket {
    var hasAcceptedConnection: Bool { false }
    var retryAfterSeconds: TimeInterval? { nil }
    func receiveEvent() async throws -> ChatForegroundEvent {
        try await receiveHint()
        return .inbox
    }
    func onSocketOpen(_ handler: @escaping @MainActor () -> Void) {
        _ = handler
    }
}

final class EventSocketSessionDelegate: NSObject, URLSessionWebSocketDelegate, @unchecked Sendable {
    private let lock = NSLock()
    private var statusByTask: [Int: Int] = [:]
    private var openedTasks: Set<Int> = []
    private var openCallbacks: [Int: @Sendable () -> Void] = [:]
    private var retryAfterByTask: [Int: TimeInterval] = [:]

    func registerOpenCallback(taskIdentifier: Int, callback: @escaping @Sendable () -> Void) {
        lock.lock()
        let alreadyOpen = openedTasks.contains(taskIdentifier)
        if !alreadyOpen {
            openCallbacks[taskIdentifier] = callback
        }
        lock.unlock()
        if alreadyOpen {
            callback()
        }
    }

    private func record(taskIdentifier: Int, code: Int) {
        guard code != 0 else { return }
        lock.lock()
        defer { lock.unlock() }
        let priorityCodes: Set<Int> = [4401, 4403, 401, 403, 421, 4421]
        if let existing = statusByTask[taskIdentifier],
            priorityCodes.contains(existing),
            !priorityCodes.contains(code)
        {
            return
        }
        statusByTask[taskIdentifier] = code
    }

    func didOpen(taskIdentifier: Int) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return openedTasks.contains(taskIdentifier)
    }

    func failureCode(for task: URLSessionWebSocketTask) -> Int {
        lock.lock()
        let recorded = statusByTask[task.taskIdentifier]
        lock.unlock()
        let httpStatus = (task.response as? HTTPURLResponse)?.statusCode
        let priorityCodes: Set<Int> = [4401, 4403, 401, 403, 421, 4421]
        if let recorded, priorityCodes.contains(recorded) {
            return recorded
        }
        if let httpStatus, [401, 403, 421].contains(httpStatus) {
            return httpStatus
        }
        let closeCode = task.closeCode.rawValue
        if [4401, 4403, 4421].contains(closeCode) {
            return closeCode
        }
        if let recorded, recorded != 0 {
            return recorded
        }
        return closeCode == 0 ? (httpStatus ?? 0) : closeCode
    }

    func retryAfter(for task: URLSessionWebSocketTask) -> TimeInterval? {
        lock.lock()
        let recorded = retryAfterByTask[task.taskIdentifier]
        lock.unlock()
        if let recorded { return recorded }
        if let http = task.response as? HTTPURLResponse {
            return ServiceFailure.parseRetryAfter(http)
        }
        return nil
    }

    func clear(taskIdentifier: Int) {
        lock.lock()
        statusByTask.removeValue(forKey: taskIdentifier)
        openedTasks.remove(taskIdentifier)
        openCallbacks.removeValue(forKey: taskIdentifier)
        retryAfterByTask.removeValue(forKey: taskIdentifier)
        lock.unlock()
    }

    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }

    func urlSession(
        _ session: URLSession, webSocketTask: URLSessionWebSocketTask,
        didOpenWithProtocol protocol: String?
    ) {
        lock.lock()
        openedTasks.insert(webSocketTask.taskIdentifier)
        let callback = openCallbacks.removeValue(forKey: webSocketTask.taskIdentifier)
        lock.unlock()
        callback?()
    }

    func urlSession(
        _ session: URLSession, webSocketTask: URLSessionWebSocketTask,
        didCloseWith closeCode: URLSessionWebSocketTask.CloseCode, reason: Data?
    ) {
        record(taskIdentifier: webSocketTask.taskIdentifier, code: closeCode.rawValue)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let http = task.response as? HTTPURLResponse {
            if http.statusCode != 0 {
                record(taskIdentifier: task.taskIdentifier, code: http.statusCode)
            }
            if let retryAfter = ServiceFailure.parseRetryAfter(http) {
                lock.lock()
                retryAfterByTask[task.taskIdentifier] = retryAfter
                lock.unlock()
            }
        }
        if let webSocketTask = task as? URLSessionWebSocketTask, webSocketTask.closeCode != .invalid {
            record(taskIdentifier: webSocketTask.taskIdentifier, code: webSocketTask.closeCode.rawValue)
        }
    }
}

@MainActor final class NativeEventSocket: ForegroundEventSocket {
    private let task: URLSessionWebSocketTask
    private weak var delegate: EventSocketSessionDelegate?
    private let refresh: @MainActor () async throws -> Void
    private var heartbeat: Task<Void, Never>?
    private var closedCode: Int?
    private var closedAccepted = false
    private var closedRetryAfter: TimeInterval?
    var failureCode: Int {
        if let closedCode { return closedCode }
        if let delegate { return delegate.failureCode(for: task) }
        let code = task.closeCode.rawValue
        let httpStatus = (task.response as? HTTPURLResponse)?.statusCode
        if let httpStatus, [401, 403, 421].contains(httpStatus), ![4401, 4403, 4421].contains(code) {
            return httpStatus
        }
        return code == 0 ? (httpStatus ?? 0) : code
    }
    var hasAcceptedConnection: Bool {
        if closedCode != nil { return closedAccepted }
        return delegate?.didOpen(taskIdentifier: task.taskIdentifier) ?? false
    }
    var retryAfterSeconds: TimeInterval? {
        if closedCode != nil { return closedRetryAfter }
        if let delegate { return delegate.retryAfter(for: task) }
        return (task.response as? HTTPURLResponse).flatMap { ServiceFailure.parseRetryAfter($0) }
    }
    init(
        task: URLSessionWebSocketTask,
        delegate: EventSocketSessionDelegate? = nil,
        refresh: @escaping @MainActor () async throws -> Void
    ) {
        self.task = task
        self.delegate = delegate
        self.refresh = refresh
        task.maximumMessageSize = 131_072
        task.resume()
        heartbeat = Task { @MainActor [task] in
            do {
                while !Task.isCancelled {
                    try await Task.sleep(for: .seconds(25))
                    let watchdog = Task { @MainActor [task] in
                        do {
                            try await Task.sleep(for: .seconds(10))
                            if !Task.isCancelled && task.state == .running {
                                task.cancel(with: .goingAway, reason: nil)
                            }
                        } catch {}
                    }
                    defer { watchdog.cancel() }
                    try await Self.performOneShotPing { completion in
                        task.sendPing(pongReceiveHandler: completion)
                    }
                }
            } catch {
                if !Task.isCancelled && task.state == .running {
                    task.cancel(with: .goingAway, reason: nil)
                }
            }
        }
    }

    private final class PingCancelBox: @unchecked Sendable {
        private let lock = NSLock()
        private var cancelled = false
        private var continuation: OnceThrowingContinuation<Void>?

        func bind(_ continuation: OnceThrowingContinuation<Void>) -> Bool {
            lock.withLock {
                if cancelled { return true }
                self.continuation = continuation
                return false
            }
        }

        func cancel() {
            let active: OnceThrowingContinuation<Void>? = lock.withLock {
                cancelled = true
                let current = continuation
                continuation = nil
                return current
            }
            active?.resume(throwing: CancellationError())
        }
    }

    /// Wraps callback-based WebSocket ping completion in a lock-guarded one-shot continuation so
    /// CFNetwork double-invocations on `cancel()` during app backgrounding can never trap (`SIGTRAP`).
    nonisolated static func performOneShotPing(
        _ send: @Sendable (@escaping @Sendable (Error?) -> Void) -> Void
    ) async throws {
        let cancelBox = PingCancelBox()
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
                let once = OnceThrowingContinuation(continuation)
                if cancelBox.bind(once) {
                    once.resume(throwing: CancellationError())
                    return
                }
                send { error in
                    if let error {
                        once.resume(throwing: error)
                    } else {
                        once.resume()
                    }
                }
            }
        } onCancel: {
            cancelBox.cancel()
        }
    }
    func receiveHint() async throws { _ = try await receiveEvent() }
    func receiveEvent() async throws -> ChatForegroundEvent {
        let message = try await task.receive()
        guard case let .string(text) = message, let event = ChatForegroundEvent.decode(text) else {
            throw ServiceFailure(status: 0, code: "invalid_event")
        }
        return event
    }
    static func validHint(_ text: String) -> Bool {
        guard text.utf8.count <= 4096,
            let values = try? JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: String]
        else { return false }
        return values == ["event": "inbox_changed"]
    }
    func refreshAuthorization() async throws { try await refresh() }
    func onSocketOpen(_ handler: @escaping @MainActor () -> Void) {
        delegate?.registerOpenCallback(taskIdentifier: task.taskIdentifier) {
            Task { @MainActor in handler() }
        }
    }
    func close() {
        if closedCode == nil {
            closedCode = failureCode
            closedAccepted = delegate?.didOpen(taskIdentifier: task.taskIdentifier) ?? false
            closedRetryAfter = delegate?.retryAfter(for: task)
        }
        heartbeat?.cancel()
        heartbeat = nil
        if task.state == .running || task.state == .suspended {
            task.cancel(with: .goingAway, reason: nil)
        }
        delegate?.clear(taskIdentifier: task.taskIdentifier)
    }
}

/// Exactly one foreground connection. Cancellation is generation-bound so a
/// suspended old connection cannot update a new account or restart itself.
@MainActor final class ForegroundEvents {
    typealias Connect = @MainActor () async throws -> any ForegroundEventSocket
    private let connect: Connect
    private let hint: @MainActor () async -> Void
    private let onConnected: @MainActor () async -> Void
    private let activity: @MainActor (ChatForegroundEvent) -> Void
    private let authorizationEnded: @MainActor () -> Void
    private let verifyAuthorizationEnded: (@MainActor () async -> Bool)?
    private let onWrongCell: (@MainActor () async -> Void)?
    private let sleep: @MainActor (Double) async throws -> Void
    private let jitter: @MainActor () -> Double
    private let clock: @MainActor () -> ContinuousClock.Instant
    private let endpointProvider: (@MainActor () -> URL?)?
    private var work: Task<Void, Never>?
    private var backoffSleep: (id: UUID, task: Task<Void, Error>)?
    private var wakeRequested = false
    private var socket: (any ForegroundEventSocket)?
    private var generation = UUID()
    private(set) var blocked = false
    init(
        connect: @escaping Connect, hint: @escaping @MainActor () async -> Void,
        onConnected: @escaping @MainActor () async -> Void = {},
        activity: @escaping @MainActor (ChatForegroundEvent) -> Void = { _ in },
        authorizationEnded: @escaping @MainActor () -> Void = {},
        verifyAuthorizationEnded: (@MainActor () async -> Bool)? = nil,
        onWrongCell: (@MainActor () async -> Void)? = nil,
        sleep: @escaping @MainActor (Double) async throws -> Void = { try await Task.sleep(for: .seconds($0)) },
        jitter: @escaping @MainActor () -> Double = { Double.random(in: 0...1) },
        clock: @escaping @MainActor () -> ContinuousClock.Instant = { .now },
        endpointProvider: (@MainActor () -> URL?)? = nil
    ) {
        self.connect = connect
        self.hint = hint
        self.onConnected = onConnected
        self.activity = activity
        self.authorizationEnded = authorizationEnded
        self.verifyAuthorizationEnded = verifyAuthorizationEnded
        self.onWrongCell = onWrongCell
        self.sleep = sleep
        self.jitter = jitter
        self.clock = clock
        self.endpointProvider = endpointProvider
    }
    /// Full exponential jitter `[0, min(60s, 2^k)]`, `[2s, 15s]` anti-herd spread after healthy
    /// disconnects (`>= 30s`), and explicit `Retry-After` compliance on `429`/`503`.
    static func reconnectDelay(
        failures: Int,
        healthyDuration: Duration,
        retryAfter: TimeInterval?,
        unitRandom: Double
    ) -> Double {
        let u = min(1.0, max(0.0, unitRandom))
        if let retryAfter {
            return min(300.0, max(1.0, retryAfter)) + u * 3.0
        }
        if healthyDuration >= .seconds(30) {
            return 2.0 + u * 13.0
        }
        let cap = min(60.0, pow(2.0, Double(min(max(0, failures), 6))))
        return cap * u
    }
    func start() {
        guard work == nil, !blocked else { return }
        let id = UUID()
        generation = id
        wakeRequested = false
        work = Task { @MainActor [weak self] in await self?.run(id) }
    }
    /// Wakes an active reconnect loop immediately when connectivity recovers or switches
    /// interfaces (e.g. Airplane Mode off or Wi-Fi <-> LTE), resetting exponential backoff.
    func wakeForNetworkRecovery() {
        guard work != nil, !blocked else { return }
        wakeRequested = true
        if let pending = backoffSleep {
            backoffSleep = nil
            pending.task.cancel()
        } else if let activeSocket = socket {
            activeSocket.close()
        }
    }
    func stop() {
        generation = UUID()
        wakeRequested = false
        backoffSleep?.task.cancel()
        backoffSleep = nil
        work?.cancel()
        work = nil
        socket?.close()
        socket = nil
        blocked = false
    }
    private func resetRefreshIfEndpointChanged(lastEndpointURL: inout URL?, refreshed: inout Bool) {
        let currentEndpointURL = endpointProvider?()
        if let currentEndpointURL, let previous = lastEndpointURL, currentEndpointURL != previous {
            refreshed = false
        }
        if currentEndpointURL != nil {
            lastEndpointURL = currentEndpointURL
        }
    }

    /// Sleeps for `delay` seconds unless woken for network recovery or cancelled by `stop()`.
    /// Returns `(shouldContinue: true, woke: true)` when woken early, `(true, false)` after full
    /// sleep, or `(false, false)` when cancelled/stopped.
    private func sleepForReconnect(_ delay: Double, id: UUID) async -> (shouldContinue: Bool, woke: Bool) {
        let sleepID = UUID()
        let sleepTask = Task { @MainActor [sleep] in
            try await sleep(delay)
        }
        backoffSleep = (sleepID, sleepTask)
        defer {
            if backoffSleep?.id == sleepID { backoffSleep = nil }
        }
        do {
            try await withTaskCancellationHandler {
                try await sleepTask.value
            } onCancel: {
                sleepTask.cancel()
            }
            return (true, false)
        } catch {
            guard generation == id, !Task.isCancelled else { return (false, false) }
            if wakeRequested {
                wakeRequested = false
                return (true, true)
            }
            return (false, false)
        }
    }

    private func run(_ id: UUID) async {
        var failures = 0, refreshed = false
        var lastEndpointURL: URL? = endpointProvider?()
        defer {
            if generation == id {
                backoffSleep?.task.cancel()
                backoffSleep = nil
                socket?.close()
                socket = nil
                work = nil
            }
        }
        while generation == id && !Task.isCancelled {
            resetRefreshIfEndpointChanged(lastEndpointURL: &lastEndpointURL, refreshed: &refreshed)
            var connection: (any ForegroundEventSocket)?
            let began = clock()
            do {
                let value = try await connect()
                connection = value
                guard generation == id, !Task.isCancelled else {
                    value.close()
                    return
                }
                socket = value
                wakeRequested = false
                activity(.inbox)
                value.onSocketOpen { [weak self] in
                    guard let self, self.generation == id else { return }
                    Task { @MainActor [weak self] in
                        guard let self, self.generation == id else { return }
                        await self.hint()
                        guard self.generation == id else { return }
                        await self.onConnected()
                    }
                }
                while generation == id && !Task.isCancelled {
                    let event = try await value.receiveEvent()
                    guard generation == id, !Task.isCancelled else { return }
                    refreshed = false
                    if event == .inbox { await hint() } else { activity(event) }
                }
            } catch {
                guard generation == id, !Task.isCancelled else { return }
                let code = connection?.failureCode ?? (error as? ServiceFailure)?.status ?? 0
                let retryAfter = connection?.retryAfterSeconds ?? (error as? ServiceFailure)?.retryAfterSeconds
                let elapsed = began.duration(to: clock())
                let shouldContinue = await handleDisconnectFailure(
                    error: error,
                    connection: connection,
                    id: id,
                    code: code,
                    elapsed: elapsed,
                    refreshed: &refreshed
                )
                guard shouldContinue else { return }
                if wakeRequested {
                    wakeRequested = false
                    failures = 0
                    continue
                }
                if elapsed >= .seconds(30) { failures = 0 }
                let delay = Self.reconnectDelay(
                    failures: failures,
                    healthyDuration: elapsed,
                    retryAfter: (code == 429 || code == 503 || retryAfter != nil) ? retryAfter : nil,
                    unitRandom: jitter()
                )
                failures = min(failures + 1, 6)
                let sleepResult = await sleepForReconnect(delay, id: id)
                guard sleepResult.shouldContinue else { return }
                if sleepResult.woke { failures = 0 }
            }
        }
    }

    private func handleDisconnectFailure(
        error: Error,
        connection: (any ForegroundEventSocket)?,
        id: UUID,
        code: Int,
        elapsed: Duration,
        refreshed: inout Bool
    ) async -> Bool {
        let accepted = connection?.hasAcceptedConnection == true || elapsed >= .seconds(5)
        if accepted { refreshed = false }
        connection?.close()
        socket = nil
        if code == 421 || code == 4421 {
            refreshed = false
            if let onWrongCell {
                await onWrongCell()
                guard generation == id, !Task.isCancelled else { return false }
            }
            return true
        }
        if code == 4403 || code == 403 {
            if let verifyAuthorizationEnded {
                let revoked = await verifyAuthorizationEnded()
                guard generation == id, !Task.isCancelled else { return false }
                if revoked {
                    blocked = true
                    authorizationEnded()
                    return false
                }
            } else {
                blocked = true
                authorizationEnded()
                return false
            }
        }
        if code == 4401 || code == 401 {
            guard !refreshed, let connection else {
                blocked = true
                authorizationEnded()
                return false
            }
            do {
                try await connection.refreshAuthorization()
                refreshed = true
            } catch {
                if Self.isPermanentAuthFailure(error) {
                    blocked = true
                    authorizationEnded()
                    return false
                }
            }
        } else if Self.isPermanentAuthFailure(error) {
            blocked = true
            authorizationEnded()
            return false
        }
        return true
    }

    private static func isPermanentAuthFailure(_ error: Error) -> Bool {
        if error is AuthenticationManager.SessionFailure {
            return true
        }
        if AuthenticationManager.refreshRequiresSignIn(error) {
            return true
        }
        if let failure = error as? ServiceFailure,
            ["sign_in_required", "recent_sign_in_required", "guest_expired"].contains(failure.code)
        {
            return true
        }
        return false
    }
}
