import CryptoKit
import Foundation
import VipiCore

enum PronunciationCdnError: Error, Equatable, Sendable {
    case insecureURL
    case insecureRedirect
    case httpStatus(Int)
    case sizeExceeded(Int64)
    case sizeMismatch(actual: Int64, expected: Int64)
    case checksumMismatch
    case invalidPayload
    case languageUnavailable(String)
    case languageMismatch(expected: String, actual: String)
}

/// Ownership: Dedicated UNAUTHENTICATED ephemeral HTTPS client for Vipi's static pronunciation CDN
/// (`https://voices.mambovipi.app`). Never shares cookies, caches, or identity headers with Vipi API.
/// Security: Strictly enforces HTTPS-only URLs and redirects (allowing loopback HTTP solely when
/// `allowLoopbackHTTP == true` for local tests), zero `Authorization`/`Cookie`/`X-Vipi-*` headers,
/// and hard response byte budgets.
final class PronunciationCdnClient: @unchecked Sendable {
    static let defaultBaseURL = URL(string: "https://voices.mambovipi.app")!
    static let maxCatalogBytes: Int64 = 512 * 1024
    static let maxBloomBytes: Int64 = 4 * 1024 * 1024
    static let maxBucketBytes: Int64 = 2 * 1024 * 1024
    static let maxCorePackBytes: Int64 = PronunciationCatalogParser.maxCorePackBytes

    let baseURL: URL
    let allowLoopbackHTTP: Bool

    private final class DelegateProxy: NSObject, URLSessionDataDelegate, @unchecked Sendable {
        weak var owner: PronunciationCdnClient?

        init(owner: PronunciationCdnClient) {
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

    private final class StreamTransfer {
        let maxBytes: Int64
        let expectedBytes: Int64?
        let expectedSha256: String?
        let destinationFile: URL?
        let onProgress: (@Sendable (Int64) -> Void)?
        var buffer = Data()
        var fileHandle: FileHandle?
        var hasher = SHA256()
        var receivedBytes: Int64 = 0
        var lastReportedPercent = -1
        var failure: Error?
        var continuation: OnceThrowingContinuation<Data>?

        init(
            maxBytes: Int64,
            expectedBytes: Int64?,
            expectedSha256: String?,
            destinationFile: URL?,
            onProgress: (@Sendable (Int64) -> Void)?,
            continuation: OnceThrowingContinuation<Data>
        ) {
            self.maxBytes = maxBytes
            self.expectedBytes = expectedBytes
            self.expectedSha256 = expectedSha256?.lowercased()
            self.destinationFile = destinationFile
            self.onProgress = onProgress
            self.continuation = continuation
        }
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

    private let lock = NSLock()
    private var transfers: [Int: StreamTransfer] = [:]
    private let delegateQueue: OperationQueue
    private var sessionStorage: URLSession?
    private let requestTimeout: TimeInterval

    var delegateQueueMaxConcurrentOperationCount: Int {
        delegateQueue.maxConcurrentOperationCount
    }

    init(
        baseURL: URL = PronunciationCdnClient.defaultBaseURL,
        allowLoopbackHTTP: Bool = false,
        requestTimeout: TimeInterval = 15
    ) {
        self.baseURL = baseURL
        self.allowLoopbackHTTP = allowLoopbackHTTP
        self.requestTimeout = requestTimeout
        let queue = OperationQueue()
        queue.name = "co.fallsoft.vipi.pronunciation-cdn"
        queue.maxConcurrentOperationCount = 1
        self.delegateQueue = queue
    }

    deinit {
        sessionStorage?.invalidateAndCancel()
    }

    func fetchCatalog() async throws -> VpackCatalogManifest {
        let url = try resolvedURL(relativePath: "v1/catalog-v1.json")
        let data = try await fetchData(
            from: url,
            accept: "application/json",
            maxBytes: Self.maxCatalogBytes,
            expectedBytes: nil,
            expectedSha256: nil,
            destinationFile: nil,
            onProgress: nil
        )
        return try PronunciationCatalogParser.parse(data, allowLoopbackHTTP: allowLoopbackHTTP)
    }

    func fetchBloomFilter(
        language: String,
        relativePath: String? = nil,
        expectedBytes: Int64? = nil,
        expectedSha256: String? = nil
    ) async throws -> Data {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard PronunciationCatalogParser.isSafeLanguageCode(baseLang) else {
            throw PronunciationCdnError.invalidPayload
        }
        if let expectedSha256, !PronunciationCatalogParser.isValidSha256Hex(expectedSha256.lowercased()) {
            throw PronunciationCdnError.invalidPayload
        }
        let path = relativePath ?? "v1/\(baseLang)/bloom-v1.bin"
        let url = try resolvedURL(relativePath: path)
        let data = try await fetchData(
            from: url,
            accept: "application/octet-stream",
            maxBytes: Self.maxBloomBytes,
            expectedBytes: expectedBytes,
            expectedSha256: expectedSha256,
            destinationFile: nil,
            onProgress: nil
        )
        _ = try VpackBloomFilter.parse(data)
        return data
    }

    func fetchBucket(language: String, bucketHex: String, relativePath: String? = nil) async throws -> Data {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let cleanHex = bucketHex.lowercased()
        guard PronunciationCatalogParser.isSafeLanguageCode(baseLang),
            PronunciationCatalogParser.isValidBucketHex(cleanHex)
        else {
            throw PronunciationCdnError.invalidPayload
        }
        let path = relativePath ?? "v1/\(baseLang)/b/\(cleanHex).vpack"
        let url = try resolvedURL(relativePath: path)
        return try await fetchData(
            from: url,
            accept: "application/octet-stream",
            maxBytes: Self.maxBucketBytes,
            expectedBytes: nil,
            expectedSha256: nil,
            destinationFile: nil,
            onProgress: nil
        )
    }

    /// Streams a Stage 1 Core Pack to `tempURL` with mandatory pinned `expectedBytes` and 64-hex `expectedSha256`
    /// (fails closed; never downloads unpinned core packs).
    func downloadCorePack(
        relativePath: String,
        to tempURL: URL,
        expectedBytes: Int64,
        expectedSha256: String,
        onProgress: @escaping @Sendable (Int64) -> Void
    ) async throws {
        let normalizedSha = expectedSha256.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard expectedBytes >= PronunciationCatalogParser.minCorePackBytes,
            expectedBytes <= Self.maxCorePackBytes,
            PronunciationCatalogParser.isValidSha256Hex(normalizedSha)
        else {
            throw PronunciationCdnError.invalidPayload
        }
        let url = try resolvedURL(relativePath: relativePath)
        _ = try await fetchData(
            from: url,
            accept: "application/octet-stream",
            maxBytes: expectedBytes,
            expectedBytes: expectedBytes,
            expectedSha256: normalizedSha,
            destinationFile: tempURL,
            onProgress: onProgress
        )
    }

    func resolvedURL(relativePath: String) throws -> URL {
        guard !relativePath.contains("://"),
            !relativePath.contains("//"),
            !relativePath.contains("?"),
            !relativePath.contains("#"),
            !relativePath.contains(".."),
            !relativePath.contains("\\")
        else {
            throw PronunciationCdnError.insecureURL
        }
        let trimmed = relativePath.hasPrefix("/") ? String(relativePath.dropFirst()) : relativePath
        guard !trimmed.isEmpty,
            let url = URL(string: trimmed, relativeTo: baseURL)?.absoluteURL,
            isAllowedURL(url)
        else {
            throw PronunciationCdnError.insecureURL
        }
        return url
    }

    func isAllowedURL(_ url: URL) -> Bool {
        guard let scheme = url.scheme?.lowercased(),
            let host = url.host?.lowercased(),
            !host.isEmpty,
            let baseHost = baseURL.host?.lowercased(),
            !baseHost.isEmpty,
            host == baseHost,
            effectivePort(for: url) == effectivePort(for: baseURL),
            url.user == nil,
            url.password == nil
        else {
            return false
        }
        if scheme == "https" {
            return true
        }
        if allowLoopbackHTTP && scheme == "http" {
            return host == "127.0.0.1" || host == "localhost" || host == "::1"
        }
        return false
    }

    private func effectivePort(for url: URL) -> Int? {
        if let port = url.port { return port }
        switch url.scheme?.lowercased() {
        case "https": return 443
        case "http": return 80
        default: return nil
        }
    }

    private func activeSession() -> URLSession {
        lock.lock()
        defer { lock.unlock() }
        if let existing = sessionStorage {
            return existing
        }
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieStorage = nil
        config.httpCookieAcceptPolicy = .never
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = requestTimeout
        config.timeoutIntervalForResource = max(requestTimeout * 4, 120)
        config.httpMaximumConnectionsPerHost = 8
        config.waitsForConnectivity = false
        config.httpAdditionalHeaders = nil
        let proxy = DelegateProxy(owner: self)
        let created = URLSession(configuration: config, delegate: proxy, delegateQueue: delegateQueue)
        sessionStorage = created
        return created
    }

    private func fetchData(
        from url: URL,
        accept: String,
        maxBytes: Int64,
        expectedBytes: Int64?,
        expectedSha256: String?,
        destinationFile: URL?,
        onProgress: (@Sendable (Int64) -> Void)?
    ) async throws -> Data {
        guard isAllowedURL(url) else {
            throw PronunciationCdnError.insecureURL
        }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.httpShouldHandleCookies = false
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.timeoutInterval = requestTimeout
        request.setValue(accept, forHTTPHeaderField: "Accept")
        // Explicitly strip any identity headers so anonymous CDN requests carry zero user metadata.
        request.setValue(nil, forHTTPHeaderField: "Authorization")
        request.setValue(nil, forHTTPHeaderField: "Cookie")

        let taskBox = TaskBox()
        let urlSession = activeSession()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let once = OnceThrowingContinuation(continuation)
                let dataTask = urlSession.dataTask(with: request)
                let transfer = StreamTransfer(
                    maxBytes: maxBytes,
                    expectedBytes: expectedBytes,
                    expectedSha256: expectedSha256,
                    destinationFile: destinationFile,
                    onProgress: onProgress,
                    continuation: once
                )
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
        // Static CDN endpoints must never redirect (blocks cross-origin redirect tracking & SSRF).
        recordFailure(PronunciationCdnError.insecureRedirect, for: task.taskIdentifier)
        task.cancel()
        completionHandler(nil)
    }

    private func handleDidReceiveResponse(
        _ session: URLSession,
        dataTask: URLSessionDataTask,
        response: URLResponse,
        completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
    ) {
        guard let http = response as? HTTPURLResponse else {
            recordFailure(PronunciationCdnError.httpStatus(0), for: dataTask.taskIdentifier)
            completionHandler(.cancel)
            return
        }
        guard let finalURL = http.url, isAllowedURL(finalURL) else {
            recordFailure(PronunciationCdnError.insecureRedirect, for: dataTask.taskIdentifier)
            completionHandler(.cancel)
            return
        }
        guard (200..<300).contains(http.statusCode) else {
            recordFailure(PronunciationCdnError.httpStatus(http.statusCode), for: dataTask.taskIdentifier)
            completionHandler(.cancel)
            return
        }

        lock.lock()
        guard let transfer = transfers[dataTask.taskIdentifier] else {
            lock.unlock()
            completionHandler(.cancel)
            return
        }
        if http.expectedContentLength > 0 {
            if http.expectedContentLength > transfer.maxBytes {
                transfer.failure = PronunciationCdnError.sizeExceeded(transfer.maxBytes)
                lock.unlock()
                completionHandler(.cancel)
                return
            }
            if let expected = transfer.expectedBytes, http.expectedContentLength != expected {
                transfer.failure = PronunciationCdnError.sizeMismatch(
                    actual: http.expectedContentLength, expected: expected)
                lock.unlock()
                completionHandler(.cancel)
                return
            }
        }
        if let destinationFile = transfer.destinationFile {
            do {
                FileManager.default.createFile(atPath: destinationFile.path, contents: nil)
                transfer.fileHandle = try FileHandle(forWritingTo: destinationFile)
            } catch {
                transfer.failure = error
                lock.unlock()
                completionHandler(.cancel)
                return
            }
        }
        lock.unlock()
        completionHandler(.allow)
    }

    private func handleDidReceiveData(_ session: URLSession, dataTask: URLSessionDataTask, data: Data) {
        var progressEvent: (@Sendable (Int64) -> Void, Int64)?
        var shouldCancel = false

        lock.lock()
        if let transfer = transfers[dataTask.taskIdentifier], transfer.failure == nil {
            transfer.receivedBytes += Int64(data.count)
            if transfer.receivedBytes > transfer.maxBytes {
                transfer.failure = PronunciationCdnError.sizeExceeded(transfer.maxBytes)
                shouldCancel = true
            } else {
                transfer.hasher.update(data: data)
                if let handle = transfer.fileHandle {
                    do {
                        try handle.write(contentsOf: data)
                    } catch {
                        transfer.failure = error
                        shouldCancel = true
                    }
                } else {
                    transfer.buffer.append(data)
                }
                if !shouldCancel, let callback = transfer.onProgress {
                    let denom = max(1, transfer.expectedBytes ?? transfer.maxBytes)
                    let pct = Int((transfer.receivedBytes * 100) / denom)
                    if pct != transfer.lastReportedPercent {
                        transfer.lastReportedPercent = pct
                        progressEvent = (callback, transfer.receivedBytes)
                    }
                }
            }
        }
        lock.unlock()

        if shouldCancel {
            dataTask.cancel()
        } else if let (callback, received) = progressEvent {
            callback(received)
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
        if let expectedBytes = transfer.expectedBytes, transfer.receivedBytes != expectedBytes {
            continuation.resume(
                throwing: PronunciationCdnError.sizeMismatch(actual: transfer.receivedBytes, expected: expectedBytes))
            return
        }
        if let expectedSha256 = transfer.expectedSha256 {
            let actual = transfer.hasher.finalize().map { String(format: "%02x", $0) }.joined()
            guard actual == expectedSha256 else {
                continuation.resume(throwing: PronunciationCdnError.checksumMismatch)
                return
            }
        }
        continuation.resume(returning: transfer.buffer)
    }

    private func recordFailure(_ error: Error, for taskID: Int) {
        lock.lock()
        if let transfer = transfers[taskID], transfer.failure == nil {
            transfer.failure = error
        }
        lock.unlock()
    }
}
