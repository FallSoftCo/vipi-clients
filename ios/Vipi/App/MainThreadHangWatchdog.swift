import Foundation
import os

/// Ownership: Runtime main-thread hang detector and off-main assertion helpers.
/// Threading: Watchdog polls on a dedicated serial utility `DispatchQueue` and
/// protects its bounded ring buffer and lifecycle state with `OSAllocatedUnfairLock`.
/// Security: Logs only monotonic stall durations and static operation labels;
/// zero PII and zero network egress.
enum MainThreadGuard {
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "main-thread-guard")

    static func assertOffMainThread(_ operation: StaticString) {
        guard Thread.isMainThread else { return }
        #if DEBUG
        preconditionFailure("Main-thread violation: \(operation) must run off the main thread.")
        #else
        logger.fault("main_thread_guard_violation op=\(operation, privacy: .public)")
        #endif
    }
}

#if DEBUG
/// Immediate in-process runloop watchdog flagging main-thread stalls exceeding `thresholdMs`
/// (default `250ms`) without waiting for 24h-delayed `MetricKit` delivery.
///
/// Active automatically in `#if DEBUG` app launches (outside unit test hosts unless
/// `VIPI_HANG_WATCHDOG=1` is passed via launch argument or environment variable).
final class MainThreadHangWatchdog: @unchecked Sendable {
    struct HangEvent: Equatable, Sendable {
        let durationMs: Int64
        let timestampEpochMs: Int64
    }

    private struct RecordedHang {
        let pingID: UInt64
        var event: HangEvent
    }

    private struct State {
        var isRunning = false
        var generation: UInt64 = 0
        var pendingPingID: UInt64 = 0
        var pendingPingStartNs: UInt64?
        var reportedPendingPing = false
        var hangs: [RecordedHang] = []
        var totalHangCount = 0
        var timer: DispatchSourceTimer?
    }

    static let defaultThresholdMs: Int64 = 250
    static let defaultPollIntervalMs: Int64 = 50
    static let defaultCapacity = 64
    static let shared = MainThreadHangWatchdog()

    static var shouldAutoStart: Bool {
        let info = ProcessInfo.processInfo
        let explicitOptIn =
            info.arguments.contains("VIPI_HANG_WATCHDOG=1")
            || info.environment["VIPI_HANG_WATCHDOG"] == "1"
        if explicitOptIn {
            return true
        }
        #if DEBUG
        return info.environment["XCTestConfigurationFilePath"] == nil
        #else
        return false
        #endif
    }

    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "hang-watchdog")

    private let thresholdMs: Int64
    private let pollIntervalMs: Int64
    private let capacity: Int
    private let targetQueue: DispatchQueue
    private let watchdogQueue = DispatchQueue(label: "co.fallsoft.vipi.hang-watchdog", qos: .utility)
    private let state = OSAllocatedUnfairLock(initialState: State())
    private let onHang: (@Sendable (HangEvent) -> Void)?

    init(
        thresholdMs: Int64 = MainThreadHangWatchdog.defaultThresholdMs,
        pollIntervalMs: Int64 = MainThreadHangWatchdog.defaultPollIntervalMs,
        capacity: Int = MainThreadHangWatchdog.defaultCapacity,
        targetQueue: DispatchQueue = .main,
        onHang: (@Sendable (HangEvent) -> Void)? = nil
    ) {
        self.thresholdMs = max(10, thresholdMs)
        self.pollIntervalMs = max(5, pollIntervalMs)
        self.capacity = max(1, capacity)
        self.targetQueue = targetQueue
        self.onHang = onHang
    }

    deinit {
        stop()
    }

    var isRunning: Bool {
        state.withLock { $0.isRunning }
    }

    var recordedHangs: [HangEvent] {
        state.withLock { $0.hangs.map(\.event) }
    }

    var totalHangCount: Int {
        state.withLock { $0.totalHangCount }
    }

    func resetRecords() {
        state.withLock {
            $0.hangs.removeAll(keepingCapacity: true)
            $0.totalHangCount = 0
        }
    }

    func start() {
        let timerToResume: DispatchSourceTimer? = state.withLock { s in
            guard !s.isRunning else { return nil }
            s.isRunning = true
            s.generation &+= 1
            s.pendingPingStartNs = nil
            s.reportedPendingPing = false
            let gen = s.generation
            let timer = DispatchSource.makeTimerSource(queue: watchdogQueue)
            let intervalNs = Int(clamping: pollIntervalMs)
            timer.schedule(
                deadline: .now() + .milliseconds(intervalNs),
                repeating: .milliseconds(intervalNs),
                leeway: .milliseconds(min(10, max(1, intervalNs / 4)))
            )
            timer.setEventHandler { [weak self] in
                self?.tick(generation: gen)
            }
            s.timer = timer
            return timer
        }
        timerToResume?.resume()
    }

    func stop() {
        let timerToCancel: DispatchSourceTimer? = state.withLock { s in
            guard s.isRunning || s.timer != nil else { return nil }
            s.isRunning = false
            s.generation &+= 1
            s.pendingPingStartNs = nil
            s.reportedPendingPing = false
            let existing = s.timer
            s.timer = nil
            return existing
        }
        timerToCancel?.cancel()
    }

    private func tick(generation: UInt64) {
        let nowNs = DispatchTime.now().uptimeNanoseconds
        let nowEpochMs = Int64(Date().timeIntervalSince1970 * 1000.0)
        enum Action {
            case none
            case sendPing(UInt64)
            case detectedHang(HangEvent)
        }
        let action: Action = state.withLock { s in
            guard s.isRunning, s.generation == generation else { return .none }
            if let startNs = s.pendingPingStartNs {
                let elapsedMs = Int64(clamping: (nowNs &- startNs) / 1_000_000)
                if elapsedMs >= thresholdMs, !s.reportedPendingPing {
                    s.reportedPendingPing = true
                    let event = HangEvent(durationMs: elapsedMs, timestampEpochMs: nowEpochMs)
                    appendHangLocked(&s, pingID: s.pendingPingID, event: event)
                    return .detectedHang(event)
                }
                return .none
            }
            s.pendingPingID &+= 1
            s.pendingPingStartNs = nowNs
            s.reportedPendingPing = false
            return .sendPing(s.pendingPingID)
        }

        switch action {
        case .none:
            break
        case .sendPing(let pingID):
            targetQueue.async { [weak self] in
                self?.completePing(generation: generation, pingID: pingID)
            }
        case .detectedHang(let event):
            Self.logger.warning(
                "main_thread_hang_detected duration_ms=\(event.durationMs, privacy: .public) threshold_ms=\(self.thresholdMs, privacy: .public)"
            )
            onHang?(event)
        }
    }

    private func completePing(generation: UInt64, pingID: UInt64) {
        let nowNs = DispatchTime.now().uptimeNanoseconds
        let nowEpochMs = Int64(Date().timeIntervalSince1970 * 1000.0)
        let resolvedEvent: HangEvent? = state.withLock { s in
            guard s.isRunning,
                s.generation == generation,
                s.pendingPingID == pingID,
                let startNs = s.pendingPingStartNs
            else { return nil }
            let elapsedMs = Int64(clamping: (nowNs &- startNs) / 1_000_000)
            let wasReported = s.reportedPendingPing
            s.pendingPingStartNs = nil
            s.reportedPendingPing = false
            guard elapsedMs >= thresholdMs else { return nil }
            if wasReported {
                if let idx = s.hangs.lastIndex(where: { $0.pingID == pingID }) {
                    let prev = s.hangs[idx].event
                    if elapsedMs > prev.durationMs {
                        s.hangs[idx].event = HangEvent(durationMs: elapsedMs, timestampEpochMs: prev.timestampEpochMs)
                    }
                }
                return nil
            }
            let event = HangEvent(durationMs: elapsedMs, timestampEpochMs: nowEpochMs)
            appendHangLocked(&s, pingID: pingID, event: event)
            return event
        }
        if let resolvedEvent {
            Self.logger.warning(
                "main_thread_hang_detected duration_ms=\(resolvedEvent.durationMs, privacy: .public) threshold_ms=\(self.thresholdMs, privacy: .public)"
            )
            onHang?(resolvedEvent)
        }
    }

    private func appendHangLocked(_ s: inout State, pingID: UInt64, event: HangEvent) {
        s.totalHangCount &+= 1
        s.hangs.append(RecordedHang(pingID: pingID, event: event))
        if s.hangs.count > capacity {
            s.hangs.removeFirst(s.hangs.count - capacity)
        }
    }
}
#endif
