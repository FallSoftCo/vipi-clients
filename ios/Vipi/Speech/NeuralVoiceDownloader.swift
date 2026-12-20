import Foundation
import Network
import VipiCore

/// Observes network path state via `NWPathMonitor` to gate background auto-downloads on Wi-Fi.
final class NeuralVoiceNetworkMonitor: @unchecked Sendable {
    private let lock = NSLock()
    private let monitor = NWPathMonitor()
    private let queue = DispatchQueue(label: "co.fallsoft.vipi.neural-voice-network", qos: .utility)
    private var latestPath: NWPath?
    private var started = false
    private var waiters: [UUID: OnceContinuation<NWPath?>] = [:]

    func startIfNeeded() {
        lock.lock()
        guard !started else {
            lock.unlock()
            return
        }
        started = true
        lock.unlock()

        monitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            self.lock.lock()
            self.latestPath = path
            let pending = Array(self.waiters.values)
            self.waiters.removeAll()
            self.lock.unlock()
            for continuation in pending {
                continuation.resume(returning: path)
            }
        }
        monitor.start(queue: queue)
    }

    func canDownload(allowCellular: Bool) async -> Bool {
        startIfNeeded()
        let path: NWPath?
        if let snapshot = currentPath() {
            path = snapshot
        } else {
            path = await waitForInitialPath(timeout: .milliseconds(500))
        }
        guard let path, path.status == .satisfied else { return false }
        if allowCellular { return true }
        return !path.isExpensive && !path.isConstrained
    }

    private func currentPath() -> NWPath? {
        lock.lock()
        defer { lock.unlock() }
        return latestPath
    }

    private func waitForInitialPath(timeout: Duration) async -> NWPath? {
        await withTaskGroup(of: NWPath?.self) { group in
            group.addTask {
                let waiterID = UUID()
                return await withTaskCancellationHandler {
                    await withCheckedContinuation { continuation in
                        let once = OnceContinuation(continuation)
                        self.lock.lock()
                        if let existing = self.latestPath {
                            self.lock.unlock()
                            once.resume(returning: existing)
                            return
                        }
                        if Task.isCancelled {
                            self.lock.unlock()
                            once.resume(returning: nil)
                            return
                        }
                        self.waiters[waiterID] = once
                        self.lock.unlock()
                    }
                } onCancel: {
                    self.lock.lock()
                    let pending = self.waiters.removeValue(forKey: waiterID)
                    self.lock.unlock()
                    pending?.resume(returning: nil)
                }
            }
            group.addTask {
                try? await Task.sleep(for: timeout)
                return nil
            }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first ?? currentPath()
        }
    }

    deinit {
        monitor.cancel()
    }
}

/// Thin domain adapter over `VerifiedFileDownloader` preserving `NeuralVoiceStoreError` semantics.
/// Hugging Face piper-voice downloads redirect across HTTPS LFS/Xet hosts, so `.httpsOnly` is
/// explicitly opted in while enforcing exact pinned byte length, SHA-256, zero cookies/auth headers,
/// and per-request `allowsCellularAccess`.
final class VerifiedVoiceDownloader: @unchecked Sendable {
    private let downloader: VerifiedFileDownloader

    init(configuration: URLSessionConfiguration? = nil) {
        self.downloader = VerifiedFileDownloader(
            allowedOrigin: nil,
            allowLoopbackHTTP: false,
            redirectPolicy: .httpsOnly(allowedHosts: nil, maxRedirects: 5),
            configuration: configuration,
            queueLabel: "co.fallsoft.vipi.neural-voice-download",
            requestTimeout: 30,
            resourceTimeout: 600
        )
    }

    func downloadFile(
        from url: URL,
        to tempURL: URL,
        expectedBytes: Int64,
        expectedSha256: String,
        allowCellular: Bool = true,
        onBytes: @escaping @Sendable (Int64) -> Void
    ) async throws {
        do {
            try await downloader.downloadFile(
                from: url,
                to: tempURL,
                options: .init(
                    accept: "application/octet-stream",
                    maxBytes: expectedBytes,
                    expectedBytes: expectedBytes,
                    expectedSha256: expectedSha256,
                    allowsCellularAccess: allowCellular,
                    stripIdentityHeaders: true,
                    onProgress: onBytes
                )
            )
        } catch let failure as VerifiedFileDownloader.Failure {
            throw Self.mapError(failure, expectedBytes: expectedBytes)
        }
    }

    private static func mapError(
        _ failure: VerifiedFileDownloader.Failure,
        expectedBytes: Int64
    ) -> NeuralVoiceStoreError {
        switch failure {
        case .insecureURL: .nonHTTPSURL
        case .insecureRedirect: .nonHTTPSRedirect
        case .httpStatus(let code): .httpStatus(code)
        case .sizeExceeded: .sizeExceeded(expected: expectedBytes)
        case .sizeMismatch(let actual, let expected): .sizeMismatch(actual: actual, expected: expected)
        case .checksumMismatch: .checksumMismatch
        }
    }
}
