import CryptoKit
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

/// Streaming HTTPS-only downloader enforcing redirect protocol checks, exact byte budgets, and
/// incremental SHA-256 verification before atomic publish.
final class VerifiedVoiceDownloader: @unchecked Sendable {
    private final class DelegateProxy: NSObject, URLSessionDataDelegate, @unchecked Sendable {
        weak var owner: VerifiedVoiceDownloader?

        init(owner: VerifiedVoiceDownloader) {
            self.owner = owner
            super.init()
        }

        func urlSession(
            _ session: URLSession,
            task: URLSessionTask,
            willPerformHTTPRedirection response: HTTPURLResponse,
            newRequest request: URLRequest,
            completionHandler: @escaping @Sendable (URLRequest?) -> Void
        ) {
            guard let owner else {
                task.cancel()
                completionHandler(nil)
                return
            }
            owner.handleWillPerformHTTPRedirection(
                session, task: task, response: response, newRequest: request, completionHandler: completionHandler)
        }

        func urlSession(
            _ session: URLSession,
            dataTask: URLSessionDataTask,
            didReceive response: URLResponse,
            completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
        ) {
            guard let owner else {
                completionHandler(.cancel)
                return
            }
            owner.handleDidReceiveResponse(
                session, dataTask: dataTask, response: response, completionHandler: completionHandler)
        }

        func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
            guard let owner else {
                dataTask.cancel()
                return
            }
            owner.handleDidReceiveData(session, dataTask: dataTask, data: data)
        }

        func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
            owner?.handleDidComplete(session, task: task, error: error)
        }
    }

    private final class Transfer {
        let expectedBytes: Int64
        let expectedSha256: String
        let tempURL: URL
        let onProgress: @Sendable (Int64) -> Void
        var hasher = SHA256()
        var receivedBytes: Int64 = 0
        var lastReportedPercent = -1
        var fileHandle: FileHandle?
        var failure: Error?
        var continuation: OnceThrowingContinuation<Void>?

        init(
            expectedBytes: Int64,
            expectedSha256: String,
            tempURL: URL,
            onProgress: @escaping @Sendable (Int64) -> Void,
            continuation: OnceThrowingContinuation<Void>
        ) {
            self.expectedBytes = expectedBytes
            self.expectedSha256 = expectedSha256.lowercased()
            self.tempURL = tempURL
            self.onProgress = onProgress
            self.continuation = continuation
        }
    }

    private let lock = NSLock()
    private var transfers: [Int: Transfer] = [:]
    private let delegateQueue: OperationQueue
    private var sessionStorage: URLSession?
    private let sessionConfiguration: URLSessionConfiguration

    init(configuration: URLSessionConfiguration? = nil) {
        let queue = OperationQueue()
        queue.name = "co.fallsoft.vipi.neural-voice-download"
        queue.maxConcurrentOperationCount = 1
        self.delegateQueue = queue
        if let configuration {
            self.sessionConfiguration = configuration
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.urlCache = nil
            config.httpCookieStorage = nil
            config.timeoutIntervalForRequest = 30
            config.timeoutIntervalForResource = 600
            config.waitsForConnectivity = false
            self.sessionConfiguration = config
        }
    }

    deinit {
        sessionStorage?.invalidateAndCancel()
    }

    private func activeSession() -> URLSession {
        lock.lock()
        defer { lock.unlock() }
        if let existing = sessionStorage {
            return existing
        }
        let proxy = DelegateProxy(owner: self)
        let created = URLSession(configuration: sessionConfiguration, delegate: proxy, delegateQueue: delegateQueue)
        sessionStorage = created
        return created
    }

    func downloadFile(
        from url: URL,
        to tempURL: URL,
        expectedBytes: Int64,
        expectedSha256: String,
        onBytes: @escaping @Sendable (Int64) -> Void
    ) async throws {
        guard url.scheme?.lowercased() == "https" else {
            throw NeuralVoiceStoreError.nonHTTPSURL
        }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.cachePolicy = .reloadIgnoringLocalCacheData

        let taskBox = TaskBox()
        let urlSession = activeSession()
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
                let once = OnceThrowingContinuation(continuation)
                let dataTask = urlSession.dataTask(with: request)
                let transfer = Transfer(
                    expectedBytes: expectedBytes,
                    expectedSha256: expectedSha256,
                    tempURL: tempURL,
                    onProgress: onBytes,
                    continuation: once)
                lock.lock()
                transfers[dataTask.taskIdentifier] = transfer
                lock.unlock()
                taskBox.set(dataTask)
                if Task.isCancelled {
                    lock.lock()
                    transfers.removeValue(forKey: dataTask.taskIdentifier)
                    lock.unlock()
                    dataTask.cancel()
                    once.resume(throwing: CancellationError())
                    return
                }
                dataTask.resume()
            }
        } onCancel: {
            taskBox.cancel()
        }
    }

    private func handleWillPerformHTTPRedirection(
        _ session: URLSession,
        task: URLSessionTask,
        response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        if request.url?.scheme?.lowercased() == "https" {
            completionHandler(request)
        } else {
            recordFailure(NeuralVoiceStoreError.nonHTTPSRedirect, for: task.taskIdentifier)
            task.cancel()
            completionHandler(nil)
        }
    }

    private func handleDidReceiveResponse(
        _ session: URLSession,
        dataTask: URLSessionDataTask,
        response: URLResponse,
        completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
    ) {
        guard let http = response as? HTTPURLResponse else {
            recordFailure(NeuralVoiceStoreError.httpStatus(0), for: dataTask.taskIdentifier)
            completionHandler(.cancel)
            return
        }
        guard http.url?.scheme?.lowercased() == "https" else {
            recordFailure(NeuralVoiceStoreError.nonHTTPSRedirect, for: dataTask.taskIdentifier)
            completionHandler(.cancel)
            return
        }
        guard (200..<300).contains(http.statusCode) else {
            recordFailure(NeuralVoiceStoreError.httpStatus(http.statusCode), for: dataTask.taskIdentifier)
            completionHandler(.cancel)
            return
        }
        lock.lock()
        guard let transfer = transfers[dataTask.taskIdentifier] else {
            lock.unlock()
            completionHandler(.cancel)
            return
        }
        if http.expectedContentLength > 0 && http.expectedContentLength != transfer.expectedBytes {
            transfer.failure = NeuralVoiceStoreError.sizeMismatch(
                actual: http.expectedContentLength, expected: transfer.expectedBytes)
            lock.unlock()
            completionHandler(.cancel)
            return
        }
        do {
            FileManager.default.createFile(atPath: transfer.tempURL.path, contents: nil)
            transfer.fileHandle = try FileHandle(forWritingTo: transfer.tempURL)
        } catch {
            transfer.failure = error
            lock.unlock()
            completionHandler(.cancel)
            return
        }
        lock.unlock()
        completionHandler(.allow)
    }

    private func handleDidReceiveData(_ session: URLSession, dataTask: URLSessionDataTask, data: Data) {
        var progressReport: (@Sendable (Int64) -> Void, Int64)?
        var shouldCancel = false

        lock.lock()
        if let transfer = transfers[dataTask.taskIdentifier], transfer.failure == nil {
            transfer.receivedBytes += Int64(data.count)
            if transfer.receivedBytes > transfer.expectedBytes {
                transfer.failure = NeuralVoiceStoreError.sizeExceeded(expected: transfer.expectedBytes)
                shouldCancel = true
            } else {
                transfer.hasher.update(data: data)
                do {
                    try transfer.fileHandle?.write(contentsOf: data)
                    let pct = Int((transfer.receivedBytes * 100) / max(1, transfer.expectedBytes))
                    if pct != transfer.lastReportedPercent {
                        transfer.lastReportedPercent = pct
                        progressReport = (transfer.onProgress, transfer.receivedBytes)
                    }
                } catch {
                    transfer.failure = error
                    shouldCancel = true
                }
            }
        }
        lock.unlock()

        if shouldCancel {
            dataTask.cancel()
        } else if let (callback, bytes) = progressReport {
            callback(bytes)
        }
    }

    private func handleDidComplete(_ session: URLSession, task: URLSessionTask, error: Error?) {
        lock.lock()
        guard let transfer = transfers.removeValue(forKey: task.taskIdentifier) else {
            lock.unlock()
            return
        }
        let handle = transfer.fileHandle
        transfer.fileHandle = nil
        let recordedFailure = transfer.failure
        let continuation = transfer.continuation
        transfer.continuation = nil
        lock.unlock()

        try? handle?.synchronize()
        try? handle?.close()

        guard let continuation else { return }
        if let recordedFailure {
            continuation.resume(throwing: recordedFailure)
            return
        }
        if let error {
            if let urlError = error as? URLError, urlError.code == .cancelled {
                continuation.resume(throwing: CancellationError())
            } else {
                continuation.resume(throwing: error)
            }
            return
        }
        guard transfer.receivedBytes == transfer.expectedBytes else {
            continuation.resume(
                throwing: NeuralVoiceStoreError.sizeMismatch(
                    actual: transfer.receivedBytes, expected: transfer.expectedBytes))
            return
        }
        let actualSha = transfer.hasher.finalize().map { String(format: "%02x", $0) }.joined()
        guard actualSha == transfer.expectedSha256 else {
            continuation.resume(throwing: NeuralVoiceStoreError.checksumMismatch)
            return
        }
        continuation.resume(returning: ())
    }

    private func recordFailure(_ error: Error, for taskID: Int) {
        lock.lock()
        if let transfer = transfers[taskID], transfer.failure == nil {
            transfer.failure = error
        }
        lock.unlock()
    }

    private final class TaskBox: @unchecked Sendable {
        private let lock = NSLock()
        private var task: URLSessionDataTask?
        private var cancelled = false

        func set(_ dataTask: URLSessionDataTask) {
            lock.lock()
            let wasCancelled = cancelled
            task = dataTask
            lock.unlock()
            if wasCancelled { dataTask.cancel() }
        }

        func cancel() {
            lock.lock()
            cancelled = true
            let current = task
            lock.unlock()
            current?.cancel()
        }
    }
}
