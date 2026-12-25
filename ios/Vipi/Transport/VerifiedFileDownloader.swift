import CryptoKit
import Foundation
import VipiCore

/// Ownership: Single cohesive, unauthenticated streaming HTTPS downloader & atomic verified-file
/// publisher shared by `BergamotPackStore`, `PronunciationCdnClient`, and `VerifiedVoiceDownloader`.
/// Threading: `@unchecked Sendable` with lock-protected active transfer state, strictly serial
/// `delegateQueue` (`maxConcurrentOperationCount == 1`), and weak delegate proxy to prevent retain cycles.
/// Security: Enforces HTTPS-only URLs (loopback HTTP solely when `allowLoopbackHTTP == true`),
/// explicit redirect policy (`.refuseAll` default; `.sameOrigin` / `.httpsOnly` opt-in with sanitized
/// headers & redirect caps), per-request `allowsCellularAccess`, hard byte caps with overflow checks,
/// streaming SHA-256 verification before atomic `replaceItemAt`, and unconditional temp cleanup on
/// mismatch, error, or cancellation.
final class VerifiedFileDownloader: @unchecked Sendable {
    enum Failure: Error, Equatable, Sendable {
        case insecureURL
        case insecureRedirect
        case httpStatus(Int)
        case sizeExceeded(actual: Int64, maxBytes: Int64)
        case sizeMismatch(actual: Int64, expected: Int64)
        case checksumMismatch
    }

    enum RedirectPolicy: Equatable, Sendable {
        case refuseAll
        case sameOrigin(maxRedirects: Int = 5)
        case httpsOnly(allowedHosts: Set<String>? = nil, maxRedirects: Int = 5)

        static let disallow: RedirectPolicy = .refuseAll
    }

    struct RequestOptions: Sendable {
        var accept: String = "application/octet-stream"
        var acceptEncoding: String? = "identity"
        var maxBytes: Int64
        var expectedBytes: Int64? = nil
        var expectedSha256: String? = nil
        var allowsCellularAccess: Bool = true
        var stripIdentityHeaders: Bool = true
        var acceptedStatusCodes: Range<Int> = 200..<300
        var maxRetries: Int = 0
        var retryBaseDelay: Duration = .milliseconds(250)
        var onProgress: (@Sendable (Int64) -> Void)? = nil
    }

    private final class DelegateProxy: NSObject, URLSessionDataDelegate, @unchecked Sendable {
        weak var owner: VerifiedFileDownloader?

        init(owner: VerifiedFileDownloader) {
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
            owner.handleRedirect(task: task, newRequest: request, completionHandler: completionHandler)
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
            owner.handleResponse(dataTask: dataTask, response: response, completionHandler: completionHandler)
        }

        func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
            guard let owner else {
                dataTask.cancel()
                return
            }
            owner.handleData(dataTask: dataTask, data: data)
        }

        func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
            owner?.handleComplete(task: task, error: error)
        }
    }

    private final class StreamTransfer {
        let originalURL: URL
        let options: RequestOptions
        let expectedSha256: String?
        let tempFileURL: URL?
        let posixPermissions: Int?
        var redirectCount = 0
        var buffer = Data()
        var fileHandle: FileHandle?
        var hasher = SHA256()
        var receivedBytes: Int64 = 0
        var lastReportedPercent = -1
        var failure: Error?
        var continuation: OnceThrowingContinuation<Data>?

        init(
            originalURL: URL,
            options: RequestOptions,
            tempFileURL: URL?,
            posixPermissions: Int?,
            continuation: OnceThrowingContinuation<Data>
        ) {
            self.originalURL = originalURL
            self.options = options
            self.expectedSha256 = options.expectedSha256?.lowercased()
            self.tempFileURL = tempFileURL
            self.posixPermissions = posixPermissions
            self.continuation = continuation
        }
    }

    private final class TaskBox: @unchecked Sendable {
        private let lock = NSLock()
        private var task: URLSessionDataTask?
        private var cancelled = false

        func set(_ dataTask: URLSessionDataTask) {
            let wasCancelled = lock.withLock {
                task = dataTask
                return cancelled
            }
            if wasCancelled { dataTask.cancel() }
        }

        func cancel() {
            let current = lock.withLock { () -> URLSessionDataTask? in
                cancelled = true
                return task
            }
            current?.cancel()
        }
    }

    let allowedOrigin: URL?
    let allowLoopbackHTTP: Bool
    let redirectPolicy: RedirectPolicy

    private let lock = NSLock()
    private var transfers: [Int: StreamTransfer] = [:]
    private let delegateQueue: OperationQueue
    private var sessionStorage: URLSession?
    private let sessionConfiguration: URLSessionConfiguration?
    private let requestTimeout: TimeInterval
    private let resourceTimeout: TimeInterval
    private let maxConnectionsPerHost: Int

    var delegateQueueMaxConcurrentOperationCount: Int {
        delegateQueue.maxConcurrentOperationCount
    }

    init(
        allowedOrigin: URL? = nil,
        allowLoopbackHTTP: Bool = false,
        redirectPolicy: RedirectPolicy = .refuseAll,
        configuration: URLSessionConfiguration? = nil,
        queueLabel: String = "co.fallsoft.vipi.verified-downloader",
        requestTimeout: TimeInterval = 30,
        resourceTimeout: TimeInterval = 600,
        maxConnectionsPerHost: Int = 8
    ) {
        self.allowedOrigin = allowedOrigin
        self.allowLoopbackHTTP = allowLoopbackHTTP
        self.redirectPolicy = redirectPolicy
        self.sessionConfiguration = configuration?.copy() as? URLSessionConfiguration ?? configuration
        self.requestTimeout = requestTimeout
        self.resourceTimeout = resourceTimeout
        self.maxConnectionsPerHost = maxConnectionsPerHost
        let queue = OperationQueue()
        queue.name = queueLabel
        queue.maxConcurrentOperationCount = 1
        self.delegateQueue = queue
    }

    deinit {
        sessionStorage?.invalidateAndCancel()
    }

    func fetchData(from url: URL, options: RequestOptions) async throws -> Data {
        try await executeWithRetry(from: url, tempFileURL: nil, posixPermissions: nil, options: options)
    }

    /// Streams `url` into a unique sibling temp file, enforces `options.maxBytes`, `expectedBytes`,
    /// and streaming SHA-256, then atomically commits to `destinationURL` (preserving any existing
    /// file on mismatch, error, `beforeCommit` failure, or cancellation).
    func downloadFile(
        from url: URL,
        to destinationURL: URL,
        posixPermissions: Int? = nil,
        options: RequestOptions,
        beforeCommit: (@Sendable () throws -> Void)? = nil
    ) async throws {
        let parentDir = destinationURL.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: parentDir, withIntermediateDirectories: true)
        let tempURL = parentDir.appendingPathComponent(
            ".\(destinationURL.lastPathComponent).partial-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: tempURL) }

        _ = try await executeWithRetry(
            from: url,
            tempFileURL: tempURL,
            posixPermissions: posixPermissions,
            options: options
        )
        try Task.checkCancellation()
        try beforeCommit?()
        _ = try Self.publishAtomically(from: tempURL, to: destinationURL)
    }

    // MARK: - Shared File Verification & Atomic Commit Helpers

    static func sha256File(
        _ url: URL,
        maxBytes: Int64? = nil,
        checkCancellation: Bool = true
    ) throws -> (bytes: Int64, sha256Hex: String) {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        var total: Int64 = 0
        while let chunk = try handle.read(upToCount: 65_536), !chunk.isEmpty {
            if checkCancellation { try Task.checkCancellation() }
            let chunkBytes = Int64(chunk.count)
            if let maxBytes, chunkBytes > maxBytes - total {
                throw Failure.sizeExceeded(actual: total + chunkBytes, maxBytes: maxBytes)
            }
            total += chunkBytes
            hasher.update(data: chunk)
        }
        return (total, hexDigest(hasher.finalize()))
    }

    static func verifyFileSHA256(
        _ url: URL,
        expectedBytes: Int64? = nil,
        expectedHex: String,
        checkCancellation: Bool = true
    ) throws -> Bool {
        guard let values = try? url.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey]),
            values.isRegularFile == true
        else { return false }
        if let expectedBytes, let fileSize = values.fileSize, Int64(fileSize) != expectedBytes {
            return false
        }
        let result = try sha256File(url, maxBytes: expectedBytes, checkCancellation: checkCancellation)
        if let expectedBytes, result.bytes != expectedBytes { return false }
        return result.sha256Hex == expectedHex.lowercased()
    }

    @discardableResult
    static func publishAtomically(from tempURL: URL, to destinationURL: URL) throws -> URL {
        let fm = FileManager.default
        if fm.fileExists(atPath: destinationURL.path) {
            return try fm.replaceItemAt(destinationURL, withItemAt: tempURL) ?? destinationURL
        }
        try fm.moveItem(at: tempURL, to: destinationURL)
        return destinationURL
    }

    static func effectivePort(for url: URL) -> Int? {
        if let port = url.port { return port }
        switch url.scheme?.lowercased() {
        case "https": return 443
        case "http": return 80
        default: return nil
        }
    }

    static func isAllowedURL(
        _ url: URL,
        allowedOrigin: URL?,
        allowLoopbackHTTP: Bool
    ) -> Bool {
        guard let scheme = url.scheme?.lowercased(),
            let host = url.host?.lowercased(), !host.isEmpty,
            url.user == nil, url.password == nil
        else { return false }

        if let origin = allowedOrigin {
            guard let originScheme = origin.scheme?.lowercased(),
                let originHost = origin.host?.lowercased(), !originHost.isEmpty,
                scheme == originScheme,
                host == originHost,
                effectivePort(for: url) == effectivePort(for: origin)
            else { return false }
        }
        if scheme == "https" { return true }
        if allowLoopbackHTTP && scheme == "http" {
            return host == "127.0.0.1" || host == "localhost" || host == "::1"
        }
        return false
    }

    // MARK: - Transfer Execution & Retry

    private func executeWithRetry(
        from url: URL,
        tempFileURL: URL?,
        posixPermissions: Int?,
        options: RequestOptions
    ) async throws -> Data {
        guard options.maxBytes >= 0 else {
            throw Failure.sizeExceeded(actual: 0, maxBytes: options.maxBytes)
        }
        guard Self.isAllowedURL(url, allowedOrigin: allowedOrigin, allowLoopbackHTTP: allowLoopbackHTTP) else {
            throw Failure.insecureURL
        }
        let maxAttempts = max(0, options.maxRetries) + 1
        var lastError: Error = Failure.httpStatus(0)
        for attempt in 0..<maxAttempts {
            try Task.checkCancellation()
            do {
                return try await performSingleAttempt(
                    from: url,
                    tempFileURL: tempFileURL,
                    posixPermissions: posixPermissions,
                    options: options
                )
            } catch {
                if let tempFileURL { try? FileManager.default.removeItem(at: tempFileURL) }
                lastError = error
                guard attempt + 1 < maxAttempts, Self.isTransient(error) else {
                    throw error
                }
                let shift = min(attempt, 6)
                let delay = options.retryBaseDelay * (1 << shift)
                try await Task.sleep(for: delay)
            }
        }
        throw lastError
    }

    private static func isTransient(_ error: Error) -> Bool {
        if error is CancellationError { return false }
        if let failure = error as? Failure {
            if case .httpStatus(let code) = failure {
                return code == 429 || (500...599).contains(code)
            }
            return false
        }
        if let urlError = error as? URLError {
            switch urlError.code {
            case .timedOut, .cannotFindHost, .cannotConnectToHost, .networkConnectionLost,
                .dnsLookupFailed, .notConnectedToInternet, .internationalRoamingOff,
                .callIsActive, .dataNotAllowed, .resourceUnavailable:
                return true
            default:
                return false
            }
        }
        return false
    }

    private func performSingleAttempt(
        from url: URL,
        tempFileURL: URL?,
        posixPermissions: Int?,
        options: RequestOptions
    ) async throws -> Data {
        let request = makeSanitizedRequest(url: url, options: options)
        let taskBox = TaskBox()
        let session = activeSession()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let once = OnceThrowingContinuation(continuation)
                let dataTask = session.dataTask(with: request)
                let transfer = StreamTransfer(
                    originalURL: url,
                    options: options,
                    tempFileURL: tempFileURL,
                    posixPermissions: posixPermissions,
                    continuation: once
                )
                lock.withLock { transfers[dataTask.taskIdentifier] = transfer }
                taskBox.set(dataTask)
                if Task.isCancelled {
                    lock.withLock { _ = transfers.removeValue(forKey: dataTask.taskIdentifier) }
                    dataTask.cancel()
                    if let tempFileURL { try? FileManager.default.removeItem(at: tempFileURL) }
                    once.resume(throwing: CancellationError())
                    return
                }
                dataTask.resume()
            }
        } onCancel: {
            taskBox.cancel()
        }
    }

    private func makeSanitizedRequest(url: URL, options: RequestOptions) -> URLRequest {
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.httpShouldHandleCookies = false
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.timeoutInterval = requestTimeout
        request.allowsCellularAccess = options.allowsCellularAccess
        request.setValue(options.accept, forHTTPHeaderField: "Accept")
        if let encoding = options.acceptEncoding {
            request.setValue(encoding, forHTTPHeaderField: "Accept-Encoding")
        }
        if options.stripIdentityHeaders {
            request.setValue(nil, forHTTPHeaderField: "Authorization")
            request.setValue(nil, forHTTPHeaderField: "Cookie")
        }
        return request
    }

    private func activeSession() -> URLSession {
        lock.withLock {
            if let existing = sessionStorage { return existing }
            let created = BoundedHTTPClient.makeEphemeralSession(
                configuration: sessionConfiguration,
                requestTimeout: requestTimeout,
                resourceTimeout: resourceTimeout,
                maxConnectionsPerHost: maxConnectionsPerHost,
                delegate: DelegateProxy(owner: self),
                delegateQueue: delegateQueue
            )
            sessionStorage = created
            return created
        }
    }

    private func isPermittedRedirectURL(_ url: URL, originalURL: URL, redirectCount: Int) -> Bool {
        switch redirectPolicy {
        case .refuseAll:
            return false
        case .sameOrigin(let maxRedirects):
            guard redirectCount <= maxRedirects else { return false }
            return Self.isAllowedURL(
                url,
                allowedOrigin: allowedOrigin ?? originalURL,
                allowLoopbackHTTP: allowLoopbackHTTP
            )
        case .httpsOnly(let allowedHosts, let maxRedirects):
            guard redirectCount <= maxRedirects,
                Self.isAllowedURL(url, allowedOrigin: nil, allowLoopbackHTTP: allowLoopbackHTTP)
            else { return false }
            if let allowedHosts {
                guard let host = url.host?.lowercased() else { return false }
                return allowedHosts.contains { $0.lowercased() == host }
            }
            return true
        }
    }

    private func isPermittedResponseURL(_ url: URL, originalURL: URL, redirectCount: Int) -> Bool {
        if redirectCount > 0 {
            return isPermittedRedirectURL(url, originalURL: originalURL, redirectCount: redirectCount)
        }
        return Self.isAllowedURL(url, allowedOrigin: allowedOrigin, allowLoopbackHTTP: allowLoopbackHTTP)
    }

    // MARK: - URLSessionDataDelegate Handlers

    private func handleRedirect(
        task: URLSessionTask,
        newRequest: URLRequest,
        completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        let decision: (URLRequest?, Bool) = lock.withLock {
            guard let transfer = transfers[task.taskIdentifier] else { return (nil, false) }
            transfer.redirectCount += 1
            guard let nextURL = newRequest.url,
                isPermittedRedirectURL(
                    nextURL,
                    originalURL: transfer.originalURL,
                    redirectCount: transfer.redirectCount
                )
            else {
                if transfer.failure == nil {
                    transfer.failure = Failure.insecureRedirect
                }
                return (nil, true)
            }
            return (makeSanitizedRequest(url: nextURL, options: transfer.options), false)
        }
        if let sanitized = decision.0 {
            completionHandler(sanitized)
        } else {
            if decision.1 { task.cancel() }
            completionHandler(nil)
        }
    }

    private func handleResponse(
        dataTask: URLSessionDataTask,
        response: URLResponse,
        completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
    ) {
        let disposition: URLSession.ResponseDisposition = lock.withLock {
            guard let transfer = transfers[dataTask.taskIdentifier] else { return .cancel }
            guard let http = response as? HTTPURLResponse else {
                transfer.failure = transfer.failure ?? Failure.httpStatus(0)
                return .cancel
            }
            guard let finalURL = http.url,
                isPermittedResponseURL(
                    finalURL,
                    originalURL: transfer.originalURL,
                    redirectCount: transfer.redirectCount
                )
            else {
                transfer.failure = transfer.failure ?? Failure.insecureRedirect
                return .cancel
            }
            guard transfer.options.acceptedStatusCodes.contains(http.statusCode) else {
                transfer.failure = transfer.failure ?? Failure.httpStatus(http.statusCode)
                return .cancel
            }
            let announced = http.expectedContentLength
            if announced > transfer.options.maxBytes {
                transfer.failure =
                    transfer.failure ?? Failure.sizeExceeded(actual: announced, maxBytes: transfer.options.maxBytes)
                return .cancel
            }
            if let expected = transfer.options.expectedBytes, announced >= 0, announced != expected {
                transfer.failure = transfer.failure ?? Failure.sizeMismatch(actual: announced, expected: expected)
                return .cancel
            }
            if let tempURL = transfer.tempFileURL {
                do {
                    var attrs: [FileAttributeKey: Any]?
                    if let perms = transfer.posixPermissions {
                        attrs = [.posixPermissions: perms]
                    }
                    try FileManager.default.createDirectory(
                        at: tempURL.deletingLastPathComponent(), withIntermediateDirectories: true)
                    FileManager.default.createFile(atPath: tempURL.path, contents: nil, attributes: attrs)
                    transfer.fileHandle = try FileHandle(forWritingTo: tempURL)
                } catch {
                    transfer.failure = error
                    return .cancel
                }
            }
            return .allow
        }
        completionHandler(disposition)
    }

    private func handleData(dataTask: URLSessionDataTask, data: Data) {
        var progressEvent: (@Sendable (Int64) -> Void, Int64)?
        var shouldCancel = false

        lock.withLock {
            guard let transfer = transfers[dataTask.taskIdentifier], transfer.failure == nil else {
                shouldCancel = true
                return
            }
            let chunkBytes = Int64(data.count)
            let (nextTotal, overflow) = transfer.receivedBytes.addingReportingOverflow(chunkBytes)
            if overflow || chunkBytes > transfer.options.maxBytes - transfer.receivedBytes {
                transfer.failure = Failure.sizeExceeded(
                    actual: overflow ? Int64.max : nextTotal, maxBytes: transfer.options.maxBytes)
                shouldCancel = true
                return
            }
            transfer.receivedBytes = nextTotal
            if transfer.expectedSha256 != nil {
                transfer.hasher.update(data: data)
            }
            if let handle = transfer.fileHandle {
                do {
                    try handle.write(contentsOf: data)
                } catch {
                    transfer.failure = error
                    shouldCancel = true
                    return
                }
            } else {
                transfer.buffer.append(data)
            }
            if let callback = transfer.options.onProgress {
                let denom = max(1, transfer.options.expectedBytes ?? transfer.options.maxBytes)
                let pct = Int(((Double(transfer.receivedBytes) / Double(denom)) * 100.0).rounded(.down))
                if pct != transfer.lastReportedPercent {
                    transfer.lastReportedPercent = pct
                    progressEvent = (callback, transfer.receivedBytes)
                }
            }
        }

        if shouldCancel {
            dataTask.cancel()
        } else if let (callback, received) = progressEvent {
            callback(received)
        }
    }

    private func handleComplete(task: URLSessionTask, error: Error?) {
        let state = lock.withLock { () -> (StreamTransfer, FileHandle?, OnceThrowingContinuation<Data>?)? in
            guard let transfer = transfers.removeValue(forKey: task.taskIdentifier) else { return nil }
            let handle = transfer.fileHandle
            transfer.fileHandle = nil
            let continuation = transfer.continuation
            transfer.continuation = nil
            return (transfer, handle, continuation)
        }
        guard let (transfer, handle, continuation) = state else { return }

        let hadError = transfer.failure != nil || error != nil
        var syncError: Error?
        if !hadError {
            do {
                try handle?.synchronize()
            } catch {
                syncError = error
            }
        }
        try? handle?.close()
        guard let continuation else {
            if let temp = transfer.tempFileURL { try? FileManager.default.removeItem(at: temp) }
            return
        }

        func fail(_ thrown: Error) {
            if let temp = transfer.tempFileURL { try? FileManager.default.removeItem(at: temp) }
            continuation.resume(throwing: thrown)
        }

        if let explicit = transfer.failure {
            fail(explicit)
            return
        }
        if let syncError {
            fail(syncError)
            return
        }
        if let error {
            if let urlError = error as? URLError, urlError.code == .cancelled {
                fail(CancellationError())
            } else {
                fail(error)
            }
            return
        }
        if let expected = transfer.options.expectedBytes, transfer.receivedBytes != expected {
            fail(Failure.sizeMismatch(actual: transfer.receivedBytes, expected: expected))
            return
        }
        if let expectedSha = transfer.expectedSha256 {
            let actual = Self.hexDigest(transfer.hasher.finalize())
            guard actual == expectedSha else {
                fail(Failure.checksumMismatch)
                return
            }
        }
        continuation.resume(returning: transfer.buffer)
    }

    private static func hexDigest(_ digest: SHA256.Digest) -> String {
        digest.map { String(format: "%02x", $0) }.joined()
    }
}
