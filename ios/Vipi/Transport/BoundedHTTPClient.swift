import Foundation
import VipiCore

/// Bounded, redirect-refusing chunked HTTP reader built on `URLSessionDataDelegate`.
/// Streams OS-level data chunks off `@MainActor` with strict byte limits enforced
/// before unbounded buffering and immediate task cancellation on Swift Task cancel.
enum BoundedHTTPClient {
    enum Failure: Error {
        case invalidResponse
        case responseTooLarge
    }

    struct ResponseMeta: Sendable {
        let wasRedirected: Bool
        let servedFromCache: Bool
    }

    /// Reads an HTTP response body into memory in bounded chunks off `@MainActor`.
    static func data(
        for request: URLRequest,
        using session: URLSession,
        maxBytes: Int,
        overflowError: Error = Failure.responseTooLarge,
        invalidResponseError: Error = Failure.invalidResponse
    ) async throws -> (Data, HTTPURLResponse) {
        let (data, response, _) = try await dataWithMeta(
            for: request,
            using: session,
            maxBytes: maxBytes,
            overflowError: overflowError,
            invalidResponseError: invalidResponseError
        )
        return (data, response)
    }

    /// Reads an HTTP response body alongside redirect/cache provenance for clock calibration.
    static func dataWithMeta(
        for request: URLRequest,
        using session: URLSession,
        maxBytes: Int,
        overflowError: Error = Failure.responseTooLarge,
        invalidResponseError: Error = Failure.invalidResponse
    ) async throws -> (Data, HTTPURLResponse, ResponseMeta) {
        try Task.checkCancellation()
        let delegate = MemoryStreamDelegate(
            maxBytes: maxBytes,
            overflowError: overflowError,
            invalidResponseError: invalidResponseError
        )
        let task = session.dataTask(with: request)
        task.delegate = delegate
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                delegate.start(task: task, continuation: continuation)
            }
        } onCancel: {
            delegate.cancel()
        }
    }

    /// Streams an HTTP response body chunk-by-chunk through caller callbacks off `@MainActor`.
    /// When `acceptResponse` returns `false`, the body is accumulated up to `errorBodyLimit`
    /// and returned in the result so callers can parse structured error JSON without streaming
    /// into a destination file.
    static func stream(
        for request: URLRequest,
        using session: URLSession,
        maxBytes: Int,
        errorBodyLimit: Int = 8_192,
        overflowError: Error = Failure.responseTooLarge,
        invalidResponseError: Error = Failure.invalidResponse,
        validateResponse: @escaping @Sendable (HTTPURLResponse) throws -> Bool,
        onChunk: @escaping @Sendable (Data) throws -> Void
    ) async throws -> (response: HTTPURLResponse, streamed: Bool, errorBody: Data) {
        try Task.checkCancellation()
        let delegate = ChunkedStreamDelegate(
            maxBytes: maxBytes,
            errorBodyLimit: errorBodyLimit,
            overflowError: overflowError,
            invalidResponseError: invalidResponseError,
            validateResponse: validateResponse,
            onChunk: onChunk
        )
        let task = session.dataTask(with: request)
        task.delegate = delegate
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                delegate.start(task: task, continuation: continuation)
            }
        } onCancel: {
            delegate.cancel()
        }
    }

    /// Creates an isolated, ephemeral, non-caching `URLSession` owned by a centralized
    /// transport delegate (`VerifiedFileDownloader`). Per-request `allowsCellularAccess`
    /// governs cellular policy unless the caller supplies a custom restrictive configuration.
    static func makeEphemeralSession(
        configuration: URLSessionConfiguration? = nil,
        requestTimeout: TimeInterval = 30,
        resourceTimeout: TimeInterval = 600,
        maxConnectionsPerHost: Int = 8,
        delegate: URLSessionDelegate,
        delegateQueue: OperationQueue
    ) -> URLSession {
        let resolved: URLSessionConfiguration
        if let configuration, let copied = configuration.copy() as? URLSessionConfiguration {
            resolved = copied
        } else if let configuration {
            resolved = configuration
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.urlCache = nil
            config.httpCookieStorage = nil
            config.httpShouldSetCookies = false
            config.httpCookieAcceptPolicy = .never
            config.requestCachePolicy = .reloadIgnoringLocalCacheData
            config.httpAdditionalHeaders = nil
            config.timeoutIntervalForRequest = requestTimeout
            config.timeoutIntervalForResource = resourceTimeout
            config.httpMaximumConnectionsPerHost = maxConnectionsPerHost
            config.waitsForConnectivity = false
            config.allowsCellularAccess = true
            resolved = config
        }
        return URLSession(configuration: resolved, delegate: delegate, delegateQueue: delegateQueue)
    }
}

private final class MemoryStreamDelegate: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    typealias MemoryResult = (Data, HTTPURLResponse, BoundedHTTPClient.ResponseMeta)

    private let lock = NSLock()
    private let maxBytes: Int
    private let overflowError: Error
    private let invalidResponseError: Error
    private weak var task: URLSessionDataTask?
    private var continuation: OnceThrowingContinuation<MemoryResult>?
    private var response: HTTPURLResponse?
    private var buffer = Data()
    private var terminalError: Error?
    private var cancelled = false
    private var wasRedirected = false
    private var servedFromCache = false

    init(maxBytes: Int, overflowError: Error, invalidResponseError: Error) {
        self.maxBytes = maxBytes
        self.overflowError = overflowError
        self.invalidResponseError = invalidResponseError
    }

    func start(
        task: URLSessionDataTask,
        continuation: CheckedContinuation<MemoryResult, Error>
    ) {
        let once = OnceThrowingContinuation(continuation)
        let shouldCancel: Bool = lock.withLock {
            self.task = task
            if cancelled { return true }
            self.continuation = once
            return false
        }
        if shouldCancel {
            task.cancel()
            once.resume(throwing: CancellationError())
            return
        }
        task.resume()
    }

    func cancel() {
        let (activeTask, cont): (URLSessionDataTask?, OnceThrowingContinuation<MemoryResult>?) =
            lock.withLock {
                cancelled = true
                let t = task
                let c = continuation
                continuation = nil
                return (t, c)
            }
        activeTask?.cancel()
        cont?.resume(throwing: CancellationError())
    }

    private func fail(_ error: Error, cancelTask: URLSessionTask? = nil) {
        let cont: OnceThrowingContinuation<MemoryResult>? = lock.withLock {
            terminalError = terminalError ?? error
            let c = continuation
            continuation = nil
            return c
        }
        cancelTask?.cancel()
        cont?.resume(throwing: error)
    }

    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        lock.withLock { wasRedirected = true }
        completionHandler(nil)
    }

    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        didFinishCollecting metrics: URLSessionTaskMetrics
    ) {
        lock.withLock {
            if metrics.redirectCount > 0 {
                wasRedirected = true
            }
            if metrics.transactionMetrics.contains(where: { $0.resourceFetchType == .localCache }) {
                servedFromCache = true
            }
        }
    }

    func urlSession(
        _ session: URLSession,
        dataTask: URLSessionDataTask,
        didReceive response: URLResponse,
        completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
    ) {
        guard let http = response as? HTTPURLResponse else {
            completionHandler(.cancel)
            fail(invalidResponseError, cancelTask: dataTask)
            return
        }
        if http.expectedContentLength > Int64(maxBytes) {
            completionHandler(.cancel)
            fail(overflowError, cancelTask: dataTask)
            return
        }
        lock.withLock {
            self.response = http
            if http.expectedContentLength > 0 {
                buffer.reserveCapacity(min(Int(http.expectedContentLength), min(maxBytes, 65_536)))
            }
        }
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        let exceeded: Bool = lock.withLock {
            guard continuation != nil else { return false }
            if buffer.count + data.count > maxBytes {
                return true
            }
            buffer.append(data)
            return false
        }
        if exceeded {
            fail(overflowError, cancelTask: dataTask)
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        let outcome:
            (
                cont: OnceThrowingContinuation<MemoryResult>?,
                result: Result<MemoryResult, Error>
            ) = lock.withLock {
                let c = continuation
                continuation = nil
                if let terminalError {
                    return (c, .failure(terminalError))
                }
                if cancelled {
                    return (c, .failure(CancellationError()))
                }
                if let error {
                    return (c, .failure(error))
                }
                guard let http = response else {
                    return (c, .failure(invalidResponseError))
                }
                let meta = BoundedHTTPClient.ResponseMeta(
                    wasRedirected: wasRedirected,
                    servedFromCache: servedFromCache
                )
                return (c, .success((buffer, http, meta)))
            }
        outcome.cont?.resume(with: outcome.result)
    }
}

private final class ChunkedStreamDelegate: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    typealias StreamResult = (response: HTTPURLResponse, streamed: Bool, errorBody: Data)

    private let lock = NSLock()
    private let maxBytes: Int
    private let errorBodyLimit: Int
    private let overflowError: Error
    private let invalidResponseError: Error
    private let validateResponse: @Sendable (HTTPURLResponse) throws -> Bool
    private let onChunk: @Sendable (Data) throws -> Void

    private weak var task: URLSessionDataTask?
    private var continuation: OnceThrowingContinuation<StreamResult>?
    private var response: HTTPURLResponse?
    private var streaming = false
    private var receivedBytes = 0
    private var errorBuffer = Data()
    private var terminalError: Error?
    private var cancelled = false

    init(
        maxBytes: Int,
        errorBodyLimit: Int,
        overflowError: Error,
        invalidResponseError: Error,
        validateResponse: @escaping @Sendable (HTTPURLResponse) throws -> Bool,
        onChunk: @escaping @Sendable (Data) throws -> Void
    ) {
        self.maxBytes = maxBytes
        self.errorBodyLimit = errorBodyLimit
        self.overflowError = overflowError
        self.invalidResponseError = invalidResponseError
        self.validateResponse = validateResponse
        self.onChunk = onChunk
    }

    func start(
        task: URLSessionDataTask,
        continuation: CheckedContinuation<StreamResult, Error>
    ) {
        let once = OnceThrowingContinuation(continuation)
        let shouldCancel: Bool = lock.withLock {
            self.task = task
            if cancelled { return true }
            self.continuation = once
            return false
        }
        if shouldCancel {
            task.cancel()
            once.resume(throwing: CancellationError())
            return
        }
        task.resume()
    }

    func cancel() {
        let (activeTask, cont): (URLSessionDataTask?, OnceThrowingContinuation<StreamResult>?) = lock.withLock {
            cancelled = true
            let t = task
            let c = continuation
            continuation = nil
            return (t, c)
        }
        activeTask?.cancel()
        cont?.resume(throwing: CancellationError())
    }

    private func fail(_ error: Error, cancelTask: URLSessionTask? = nil) {
        let cont: OnceThrowingContinuation<StreamResult>? = lock.withLock {
            terminalError = terminalError ?? error
            let c = continuation
            continuation = nil
            return c
        }
        cancelTask?.cancel()
        cont?.resume(throwing: error)
    }

    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }

    func urlSession(
        _ session: URLSession,
        dataTask: URLSessionDataTask,
        didReceive response: URLResponse,
        completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
    ) {
        guard let http = response as? HTTPURLResponse else {
            completionHandler(.cancel)
            fail(invalidResponseError, cancelTask: dataTask)
            return
        }
        do {
            let shouldStream = try validateResponse(http)
            if shouldStream, http.expectedContentLength > Int64(maxBytes) {
                completionHandler(.cancel)
                fail(overflowError, cancelTask: dataTask)
                return
            }
            if !shouldStream, http.expectedContentLength > Int64(errorBodyLimit) {
                completionHandler(.cancel)
                fail(overflowError, cancelTask: dataTask)
                return
            }
            lock.withLock {
                self.response = http
                self.streaming = shouldStream
            }
            completionHandler(.allow)
        } catch {
            completionHandler(.cancel)
            fail(error, cancelTask: dataTask)
        }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        let mode: (active: Bool, isStream: Bool, exceeded: Bool) = lock.withLock {
            guard continuation != nil else { return (false, false, false) }
            if streaming {
                if receivedBytes + data.count > maxBytes {
                    return (true, true, true)
                }
                receivedBytes += data.count
                return (true, true, false)
            } else {
                if errorBuffer.count + data.count > errorBodyLimit {
                    return (true, false, true)
                }
                errorBuffer.append(data)
                return (true, false, false)
            }
        }
        guard mode.active else { return }
        if mode.exceeded {
            fail(overflowError, cancelTask: dataTask)
            return
        }
        if mode.isStream {
            do {
                try onChunk(data)
            } catch {
                fail(error, cancelTask: dataTask)
            }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        let outcome: (cont: OnceThrowingContinuation<StreamResult>?, result: Result<StreamResult, Error>) =
            lock.withLock {
                let c = continuation
                continuation = nil
                if let terminalError {
                    return (c, .failure(terminalError))
                }
                if cancelled {
                    return (c, .failure(CancellationError()))
                }
                if let error {
                    return (c, .failure(error))
                }
                guard let http = response else {
                    return (c, .failure(invalidResponseError))
                }
                return (c, .success((http, streaming, errorBuffer)))
            }
        outcome.cont?.resume(with: outcome.result)
    }
}
