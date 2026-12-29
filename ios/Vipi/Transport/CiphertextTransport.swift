import Foundation
import CryptoKit

struct MediaUploadState: Decodable, Sendable {
    let id: String
    let state: String
    let ciphertext_bytes: Int
    let ciphertext_sha256: String
    let upload_url: String?
    let upload_method: String?
    func matches(_ part: MediaPart) -> Bool {
        id == part.blobID && ciphertext_bytes == part.ciphertextBytes && ciphertext_sha256 == part.ciphertextSHA256
    }
}
private struct MediaDownloadDescriptor: Decodable, Sendable {
    let id: String
    let ciphertext_bytes: Int
    let ciphertext_sha256: String
    let url: String?
}
private struct MediaServiceError: Decodable { let error: String }
private final class NoCiphertextRedirects: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

/// Opaque streaming transport. No filename, MIME, key or plaintext enters it.
/// The production caller supplies its immutable-account authentication method.
final class CiphertextTransport: Sendable {
    private let endpoint: URL
    private let endpointProvider: (@Sendable () -> URL)?
    private let http: URLSession
    private let authorize: @MainActor @Sendable (String?) async throws -> String
    init(
        endpoint: URL,
        protocolClasses: [AnyClass]? = nil,
        endpointProvider: (@Sendable () -> URL)? = nil,
        authorize: @escaping @MainActor @Sendable (String?) async throws -> String
    ) throws {
        var permitted = endpoint.scheme == "https"
        #if DEBUG
        permitted = permitted || (endpoint.scheme == "http" && endpoint.host == "127.0.0.1")
        #endif
        guard permitted, endpoint.user == nil, endpoint.password == nil, endpoint.query == nil,
            endpoint.fragment == nil,
            endpoint.path.isEmpty || endpoint.path == "/"
        else { throw ServiceFailure(status: 0, code: "invalid_service_address") }
        self.endpoint = endpoint
        self.endpointProvider = endpointProvider
        self.authorize = authorize
        let configuration = URLSessionConfiguration.ephemeral
        configuration.urlCache = nil
        configuration.httpCookieStorage = nil
        configuration.timeoutIntervalForRequest = 30
        configuration.timeoutIntervalForResource = 300
        configuration.httpMaximumConnectionsPerHost = 2
        if let protocolClasses { configuration.protocolClasses = protocolClasses }
        http = URLSession(configuration: configuration, delegate: NoCiphertextRedirects(), delegateQueue: nil)
    }
    deinit { http.invalidateAndCancel() }
    private func request(_ method: String, path: String, accept: String, device: DeviceCredential, token: String)
        -> URLRequest?
    {
        let baseURL = endpointProvider?() ?? endpoint
        guard let url = URL(string: path, relativeTo: baseURL)?.absoluteURL else { return nil }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        request.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        request.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        request.setValue(accept, forHTTPHeaderField: "Accept")
        return request
    }
    private func request(_ method: String, part: MediaPart, device: DeviceCredential, token: String) throws
        -> URLRequest
    {
        try part.validate()
        guard
            let req = request(
                method, path: "/v1/media/\(part.blobID)/ciphertext",
                accept: method == "GET" ? "application/octet-stream" : "application/json",
                device: device, token: token)
        else {
            throw ServiceFailure(status: 0, code: "invalid_request")
        }
        return req
    }
    private func validatedExternalURL(_ raw: String) throws -> URL {
        guard let url = URL(string: raw), let scheme = url.scheme?.lowercased(), url.user == nil, url.password == nil,
            url.fragment == nil
        else {
            throw ServiceFailure(status: 0, code: "invalid_media_response")
        }
        var permitted = scheme == "https"
        #if DEBUG
        permitted = permitted || (scheme == "http" && url.host == "127.0.0.1")
        #endif
        guard permitted else { throw ServiceFailure(status: 0, code: "invalid_media_response") }
        return url
    }
    private func readSmallResponse(for request: URLRequest) async throws -> (Data, HTTPURLResponse) {
        try await BoundedHTTPClient.data(
            for: request,
            using: http,
            maxBytes: 8192,
            overflowError: ServiceFailure(status: 0, code: "media_response_too_large"),
            invalidResponseError: ServiceFailure(status: 0, code: "invalid_response")
        )
    }
    private func checked(_ response: HTTPURLResponse, body: Data) throws {
        guard (200...299).contains(response.statusCode) else {
            throw ServiceFailure(
                status: response.statusCode,
                code: (try? JSONDecoder().decode(MediaServiceError.self, from: body).error) ?? "media_unavailable",
                retryAfterSeconds: ServiceFailure.parseRetryAfter(response)
            )
        }
    }
    private func authenticated<T: Sendable>(_ operation: @Sendable (String) async throws -> T) async throws -> T {
        var token = try await authorize(nil)
        for attempt in 0...1 {
            try Task.checkCancellation()
            do { return try await operation(token) } catch let error as ServiceFailure {
                if attempt == 0, error.status == 401,
                    !["device_revoked", "recent_sign_in_required", "guest_expired"].contains(error.code)
                {
                    token = try await authorize(token)
                } else {
                    throw error
                }
            }
        }
        throw ServiceFailure(status: 401, code: "sign_in_required")
    }
    private func sleepForRateLimit(_ error: ServiceFailure) async throws {
        let seconds = min(max(error.retryAfterSeconds ?? 1.0, 0.25), 15.0)
        try await Task.sleep(for: .milliseconds(Int64((seconds * 1_000).rounded())))
    }
    func upload(_ part: MediaPart, source: URL, device: DeviceCredential) async throws -> MediaUploadState {
        try part.validate()
        let values = try source.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
        guard values.isRegularFile == true, values.fileSize == part.ciphertextBytes else {
            throw MediaCryptography.Failure.invalidFile
        }
        for retry in 0...2 {
            try Task.checkCancellation()
            do {
                return try await authenticated { token in
                    var request = try self.request("PUT", part: part, device: device, token: token)
                    request.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
                    request.setValue(String(part.ciphertextBytes), forHTTPHeaderField: "Content-Length")
                    // A fresh stream for each explicit retry; no whole-video Data body.
                    guard let input = InputStream(url: source) else { throw MediaCryptography.Failure.invalidFile }
                    request.httpBodyStream = input
                    let (data, response) = try await self.readSmallResponse(for: request)
                    try self.checked(response, body: data)
                    let state = try JSONDecoder().decode(MediaUploadState.self, from: data)
                    guard state.state == "ready", state.matches(part) else {
                        throw ServiceFailure(status: 0, code: "invalid_media_response")
                    }
                    return state
                }
            } catch let error as ServiceFailure where error.status == 429 && retry < 2 {
                try await sleepForRateLimit(error)
                continue
            }
        }
        throw ServiceFailure(status: 429, code: "rate_limited")
    }
    func uploadDirect(_ part: MediaPart, source: URL, to rawURL: String, method: String = "PUT") async throws {
        try part.validate()
        guard method == "PUT" else { throw ServiceFailure(status: 0, code: "invalid_media_response") }
        let values = try source.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
        guard values.isRegularFile == true, values.fileSize == part.ciphertextBytes else {
            throw MediaCryptography.Failure.invalidFile
        }
        let targetURL = try validatedExternalURL(rawURL)
        var request = URLRequest(url: targetURL)
        request.httpMethod = "PUT"
        request.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        request.setValue(String(part.ciphertextBytes), forHTTPHeaderField: "Content-Length")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        guard let input = InputStream(url: source) else { throw MediaCryptography.Failure.invalidFile }
        request.httpBodyStream = input
        let (data, response) = try await readSmallResponse(for: request)
        try checked(response, body: data)
    }
    private var isEffectiveEndpointHTTPS: Bool {
        (endpointProvider?() ?? endpoint).scheme?.lowercased() == "https"
    }
    func download(_ part: MediaPart, destination: URL, device: DeviceCredential) async throws -> URL {
        try part.validate()
        if isEffectiveEndpointHTTPS {
            return try await downloadRemoteWithRefresh(part, destination: destination, device: device)
        }
        do {
            return try await downloadOriginCiphertext(part, destination: destination, device: device)
        } catch let error as ServiceFailure where error.status == 409 && error.code == "media_direct_download_required"
        {
            return try await downloadRemoteWithRefresh(part, destination: destination, device: device)
        }
    }
    private func downloadRemoteWithRefresh(_ part: MediaPart, destination: URL, device: DeviceCredential) async throws
        -> URL
    {
        for attempt in 0...1 {
            try Task.checkCancellation()
            let descriptor = try await fetchDownloadDescriptor(part, device: device)
            guard let rawURL = descriptor.url else {
                if attempt == 0, isEffectiveEndpointHTTPS {
                    return try await downloadOriginCiphertext(part, destination: destination, device: device)
                }
                throw ServiceFailure(status: 0, code: "invalid_media_response")
            }
            var request = URLRequest(url: try validatedExternalURL(rawURL))
            request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
            do {
                return try await downloadStream(
                    part, request: request, requireHashHeader: false, destination: destination)
            } catch is CancellationError {
                throw CancellationError()
            } catch let error as ServiceFailure where attempt == 0 && error.status == 429 {
                try await sleepForRateLimit(error)
                continue
            } catch let error as ServiceFailure where attempt == 0 && (error.status == 403 || error.status >= 500) {
                continue
            } catch is URLError where attempt == 0 {
                continue
            }
        }
        throw ServiceFailure(status: 0, code: "media_unavailable")
    }
    private func fetchDownloadDescriptor(_ part: MediaPart, device: DeviceCredential) async throws
        -> MediaDownloadDescriptor
    {
        try await authenticated { token in
            guard
                let req = self.request(
                    "GET", path: "/v1/media/\(part.blobID)/download",
                    accept: "application/json", device: device, token: token)
            else {
                throw ServiceFailure(status: 0, code: "invalid_request")
            }
            let (data, response) = try await self.readSmallResponse(for: req)
            try self.checked(response, body: data)
            let descriptor = try JSONDecoder().decode(MediaDownloadDescriptor.self, from: data)
            guard descriptor.id == part.blobID, descriptor.ciphertext_bytes == part.ciphertextBytes,
                descriptor.ciphertext_sha256 == part.ciphertextSHA256
            else {
                throw MediaCryptography.Failure.authentication
            }
            return descriptor
        }
    }
    private func downloadOriginCiphertext(_ part: MediaPart, destination: URL, device: DeviceCredential) async throws
        -> URL
    {
        try await authenticated { token in
            let request = try self.request("GET", part: part, device: device, token: token)
            return try await self.downloadStream(
                part, request: request, requireHashHeader: true, destination: destination)
        }
    }
    private final class CiphertextFileSink: @unchecked Sendable {
        private let lock = NSLock()
        private let output: FileHandle
        private var digest = SHA256()
        private(set) var count = 0
        private var closed = false
        let expectedBytes: Int

        init(output: FileHandle, expectedBytes: Int) {
            self.output = output
            self.expectedBytes = expectedBytes
        }

        func append(_ chunk: Data) throws {
            try lock.withLock {
                guard !closed else { throw CancellationError() }
                guard count + chunk.count <= expectedBytes else {
                    throw MediaCryptography.Failure.authentication
                }
                count += chunk.count
                digest.update(data: chunk)
                try output.write(contentsOf: chunk)
            }
        }

        func finalizeHash() -> (count: Int, hash: String) {
            lock.withLock {
                let hash = digest.finalize().map { String(format: "%02x", $0) }.joined()
                return (count, hash)
            }
        }

        func synchronizeAndClose() throws {
            try lock.withLock {
                guard !closed else { return }
                closed = true
                try output.synchronize()
                try output.close()
            }
        }

        func close() {
            lock.withLock {
                guard !closed else { return }
                closed = true
                try? output.close()
            }
        }
    }
    private func downloadStream(
        _ part: MediaPart, request: URLRequest, requireHashHeader: Bool, destination: URL
    ) async throws -> URL {
        let temporary = destination.deletingLastPathComponent().appendingPathComponent("download-\(UUID()).partial")
        guard
            FileManager.default.createFile(
                atPath: temporary.path, contents: nil, attributes: [.posixPermissions: 0o600])
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        defer { try? FileManager.default.removeItem(at: temporary) }
        let output = try FileHandle(forWritingTo: temporary)
        let sink = CiphertextFileSink(output: output, expectedBytes: part.ciphertextBytes)
        defer { sink.close() }
        let expectedBytes = part.ciphertextBytes
        let expectedHash = part.ciphertextSHA256
        let outcome = try await BoundedHTTPClient.stream(
            for: request,
            using: http,
            maxBytes: expectedBytes,
            errorBodyLimit: 8192,
            overflowError: MediaCryptography.Failure.authentication,
            invalidResponseError: ServiceFailure(status: 0, code: "invalid_response"),
            validateResponse: { response in
                if !(200...299).contains(response.statusCode) {
                    return false
                }
                let knownLength = response.expectedContentLength
                guard (!requireHashHeader && knownLength < 0) || knownLength == Int64(expectedBytes),
                    !requireHashHeader || response.value(forHTTPHeaderField: "X-Ciphertext-SHA256") == expectedHash
                else {
                    throw MediaCryptography.Failure.authentication
                }
                return true
            },
            onChunk: { chunk in
                try sink.append(chunk)
            }
        )
        if !outcome.streamed {
            try checked(outcome.response, body: outcome.errorBody)
            throw ServiceFailure(status: 0, code: "invalid_response")
        }
        let (count, hash) = sink.finalizeHash()
        guard count == part.ciphertextBytes, hash == part.ciphertextSHA256 else {
            throw MediaCryptography.Failure.authentication
        }
        try sink.synchronizeAndClose()
        try Task.checkCancellation()
        try VerifiedFileDownloader.publishAtomically(from: temporary, to: destination)
        try MediaDurability.sync(destination)
        return destination
    }
}
