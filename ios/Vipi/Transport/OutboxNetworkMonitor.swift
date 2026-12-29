import Foundation
import Network
import os

/// Snapshot of the active network path used for deterministic state-machine transitions.
struct OutboxNetworkSnapshot: Equatable, Sendable {
    enum InterfaceKind: Equatable, Sendable {
        case wifi
        case cellular
        case wiredEthernet
        case other
        case none
    }

    let isSatisfied: Bool
    let interfaceKind: InterfaceKind

    init(isSatisfied: Bool, interfaceKind: InterfaceKind) {
        self.isSatisfied = isSatisfied
        self.interfaceKind = interfaceKind
    }

    init(path: NWPath) {
        let satisfied = path.status == .satisfied
        self.isSatisfied = satisfied
        if !satisfied {
            self.interfaceKind = .none
        } else if path.usesInterfaceType(.wifi) {
            self.interfaceKind = .wifi
        } else if path.usesInterfaceType(.cellular) {
            self.interfaceKind = .cellular
        } else if path.usesInterfaceType(.wiredEthernet) {
            self.interfaceKind = .wiredEthernet
        } else {
            self.interfaceKind = .other
        }
    }
}

/// Lifecycle-safe connectivity observer wrapping `NWPathMonitor` that fires `onReconnected`
/// strictly on `unsatisfied -> satisfied` or active interface-type switch (e.g. Wi-Fi <-> LTE).
/// Mirrors Android's `OutboxNetworkMonitor.kt`: never fires a spurious reconnect burst when
/// registered while already online, and cleanly cancels its monitor on `stop()`.
final class OutboxNetworkMonitor: @unchecked Sendable {
    private struct State: Sendable {
        var started = false
        var stopped = false
        var hasObservedInitial = false
        var wasUnsatisfied = false
        var lastInterface: OutboxNetworkSnapshot.InterfaceKind?
    }

    private let state = OSAllocatedUnfairLock(initialState: State())
    private let monitorLock = NSLock()
    private var monitor: NWPathMonitor?
    private let queue: DispatchQueue
    private let onReconnected: @Sendable () -> Void

    init(
        queueLabel: String = "co.fallsoft.vipi.outbox-network-monitor",
        onReconnected: @escaping @Sendable () -> Void
    ) {
        self.queue = DispatchQueue(label: queueLabel, qos: .utility)
        self.onReconnected = onReconnected
    }

    func start() {
        let shouldStart = state.withLock { s -> Bool in
            guard !s.started, !s.stopped else { return false }
            s.started = true
            return true
        }
        guard shouldStart else { return }
        let nwMonitor = NWPathMonitor()
        monitorLock.lock()
        let alreadyStopped = state.withLock { $0.stopped }
        if alreadyStopped {
            monitorLock.unlock()
            nwMonitor.cancel()
            return
        }
        monitor = nwMonitor
        nwMonitor.pathUpdateHandler = { [weak self] path in
            self?.handleSnapshot(OutboxNetworkSnapshot(path: path))
        }
        nwMonitor.start(queue: queue)
        monitorLock.unlock()
    }

    /// Evaluates one path snapshot and invokes `onReconnected` strictly on `unsatisfied -> satisfied`
    /// or active interface switch. Returns `true` iff `onReconnected` was triggered.
    @discardableResult
    func handleSnapshot(_ snapshot: OutboxNetworkSnapshot) -> Bool {
        let shouldTrigger = state.withLock { s -> Bool in
            guard !s.stopped else { return false }
            if !s.hasObservedInitial {
                s.hasObservedInitial = true
                s.wasUnsatisfied = !snapshot.isSatisfied
                s.lastInterface = snapshot.isSatisfied ? snapshot.interfaceKind : nil
                return false
            }
            if !snapshot.isSatisfied {
                s.wasUnsatisfied = true
                s.lastInterface = nil
                return false
            }
            let switchedInterface =
                s.lastInterface != nil && s.lastInterface != snapshot.interfaceKind
            let reconnected = s.wasUnsatisfied || switchedInterface
            s.wasUnsatisfied = false
            s.lastInterface = snapshot.interfaceKind
            return reconnected
        }
        if shouldTrigger {
            onReconnected()
        }
        return shouldTrigger
    }

    func stop() {
        let didStop = state.withLock { s -> Bool in
            guard !s.stopped else { return false }
            s.stopped = true
            return true
        }
        guard didStop else { return }
        monitorLock.lock()
        let existing = monitor
        monitor = nil
        monitorLock.unlock()
        existing?.pathUpdateHandler = nil
        existing?.cancel()
    }

    deinit {
        stop()
    }
}
