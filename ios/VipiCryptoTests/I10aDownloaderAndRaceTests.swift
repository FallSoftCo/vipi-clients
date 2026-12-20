import CryptoKit
import Foundation
import Network
import os
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

// MARK: - Test-Local Stub URLProtocol

private final class I10aProtocolBox: @unchecked Sendable {
    weak var value: I10aStubURLProtocol?
    init(_ value: I10aStubURLProtocol) { self.value = value }
}

private final class I10aStubURLProtocol: URLProtocol {
    struct Reply: Sendable {
        var statusCode: Int
        var headers: [String: String] = [:]
        var chunks: [Data] = []
        var redirectURL: URL? = nil
        var error: Error? = nil
        var gate: DispatchSemaphore? = nil
        var onStart: (@Sendable () -> Void)? = nil
    }

    private struct State {
        var handler: (@Sendable (URLRequest) -> Reply)?
        var recordedRequests: [URLRequest] = []
    }

    private static let state = OSAllocatedUnfairLock(initialState: State())
    private let cancelled = OSAllocatedUnfairLock(initialState: false)
    private var worker: Thread?

    static func reset(handler: (@Sendable (URLRequest) -> Reply)?) {
        state.withLock {
            $0.handler = handler
            $0.recordedRequests = []
        }
    }

    static func recordedRequests() -> [URLRequest] {
        state.withLock { $0.recordedRequests }
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let req = request
        let handler = Self.state.withLock { state -> (@Sendable (URLRequest) -> Reply)? in
            state.recordedRequests.append(req)
            return state.handler
        }
        guard let handler else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }
        let reply = handler(req)
        let box = I10aProtocolBox(self)
        let thread = Thread {
            guard let proto = box.value else { return }
            reply.onStart?()
            if let gate = reply.gate {
                _ = gate.wait(timeout: .now() + 5)
            }
            guard !proto.cancelled.withLock({ $0 }) else { return }
            if let error = reply.error {
                proto.client?.urlProtocol(proto, didFailWithError: error)
                return
            }
            if let redirectURL = reply.redirectURL,
                let response = HTTPURLResponse(
                    url: req.url!, statusCode: reply.statusCode, httpVersion: "HTTP/1.1",
                    headerFields: ["Location": redirectURL.absoluteString])
            {
                var next = URLRequest(url: redirectURL)
                next.httpMethod = "GET"
                proto.client?.urlProtocol(proto, wasRedirectedTo: next, redirectResponse: response)
                return
            }
            let response = HTTPURLResponse(
                url: req.url!, statusCode: reply.statusCode, httpVersion: "HTTP/1.1", headerFields: reply.headers)!
            proto.client?.urlProtocol(proto, didReceive: response, cacheStoragePolicy: .notAllowed)
            for chunk in reply.chunks {
                if proto.cancelled.withLock({ $0 }) { return }
                proto.client?.urlProtocol(proto, didLoad: chunk)
            }
            if !proto.cancelled.withLock({ $0 }) {
                proto.client?.urlProtocolDidFinishLoading(proto)
            }
        }
        worker = thread
        thread.start()
    }

    override func stopLoading() {
        cancelled.withLock { $0 = true }
    }
}

// MARK: - Test-Local Gated Loopback HTTP Server (Real TCP Socket)

private final class I10aGatedLoopbackServer: @unchecked Sendable {
    private let listener: NWListener
    private let queue = DispatchQueue(label: "co.fallsoft.vipi.i10a-loopback")
    private let state = OSAllocatedUnfairLock(initialState: ServerState())

    private struct ServerState {
        var routes: [String: (contentType: String, body: Data, gate: DispatchSemaphore?)] = [:]
        var hitSignals: [String: DispatchSemaphore] = [:]
        var activeConnections: [NWConnection] = []
        var started = false
    }

    init() throws {
        listener = try NWListener(using: .tcp, on: .any)
    }

    func setRoute(
        _ pathPrefix: String,
        contentType: String,
        body: Data,
        gate: DispatchSemaphore? = nil,
        hitSignal: DispatchSemaphore? = nil
    ) {
        state.withLock {
            $0.routes[pathPrefix] = (contentType, body, gate)
            if let hitSignal { $0.hitSignals[pathPrefix] = hitSignal }
        }
    }

    func start() async throws -> URL {
        let port: UInt16 = try await withCheckedThrowingContinuation { cont in
            listener.stateUpdateHandler = { [weak self] newState in
                guard let self else { return }
                switch newState {
                case .ready:
                    let shouldResume = self.state.withLock { s -> Bool in
                        guard !s.started else { return false }
                        s.started = true
                        return true
                    }
                    if shouldResume, let p = self.listener.port?.rawValue {
                        cont.resume(returning: p)
                    }
                case .failed(let err):
                    let shouldResume = self.state.withLock { s -> Bool in
                        guard !s.started else { return false }
                        s.started = true
                        return true
                    }
                    if shouldResume { cont.resume(throwing: err) }
                default:
                    break
                }
            }
            listener.newConnectionHandler = { [weak self] conn in
                self?.handle(conn)
            }
            listener.start(queue: queue)
        }
        return URL(string: "http://127.0.0.1:\(port)")!
    }

    func stop() {
        let conns = state.withLock { s -> [NWConnection] in
            let list = s.activeConnections
            s.activeConnections.removeAll()
            return list
        }
        for c in conns { c.cancel() }
        listener.cancel()
    }

    private func handle(_ conn: NWConnection) {
        state.withLock { $0.activeConnections.append(conn) }
        conn.start(queue: queue)
        conn.receive(minimumIncompleteLength: 1, maximumLength: 8192) { [weak self] data, _, _, _ in
            guard let self else {
                conn.cancel()
                return
            }
            let req = String(decoding: data ?? Data(), as: UTF8.self)
            let matched = self.state.withLock { s -> (String, Data, DispatchSemaphore?, DispatchSemaphore?)? in
                for (prefix, entry) in s.routes where req.contains(prefix) {
                    return (entry.contentType, entry.body, entry.gate, s.hitSignals[prefix])
                }
                return nil
            }
            guard let (ctype, body, gate, signal) = matched else {
                let notFound = Data("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".utf8)
                conn.send(content: notFound, isComplete: true, completion: .contentProcessed { _ in conn.cancel() })
                return
            }
            signal?.signal()
            let sendResponse: @Sendable () -> Void = {
                let head =
                    "HTTP/1.1 200 OK\r\nContent-Type: \(ctype)\r\n"
                    + "Content-Length: \(body.count)\r\nConnection: close\r\n\r\n"
                var wire = Data(head.utf8)
                wire.append(body)
                conn.send(content: wire, isComplete: true, completion: .contentProcessed { _ in conn.cancel() })
            }
            if let gate {
                DispatchQueue.global(qos: .userInitiated).async {
                    _ = gate.wait(timeout: .now() + 5)
                    sendResponse()
                }
            } else {
                sendResponse()
            }
        }
    }
}

// MARK: - I10a Real Runtime & Race Tests

final class I10aDownloaderAndRaceTests: XCTestCase {
    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-i10a-\(label)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    /// Encodes a valid RFC 8878 single-segment uncompressed Zstd frame (for payloads < 256 bytes).
    private func makeRawZstdFrame(_ payload: Data) -> Data {
        precondition(payload.count < 256)
        var frame = Data([0x28, 0xB5, 0x2F, 0xFD, 0x20, UInt8(payload.count)])
        let blockHeader = (UInt32(payload.count) << 3) | 0x01  // Last_Block=1, Block_Type=00 (raw)
        frame.append(UInt8(blockHeader & 0xFF))
        frame.append(UInt8((blockHeader >> 8) & 0xFF))
        frame.append(UInt8((blockHeader >> 16) & 0xFF))
        frame.append(payload)
        return frame
    }

    // MARK: - 1. VerifiedFileDownloader Contracts, Security, Cellular, Retry & Retain-Cycle Safety

    func testVerifiedFileDownloaderAtomicCommitIntegritySizeRedirectsCancelAndCellular() async throws {
        let tempDir = try makeTempDir("downloader")
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [I10aStubURLProtocol.self]
        defer { I10aStubURLProtocol.reset(handler: nil) }

        let payload = Data("verified-stream-part-one-".utf8) + Data("verified-stream-part-two".utf8)
        let goodSha = sha256Hex(payload)
        let target = tempDir.appendingPathComponent("model.bin")
        let url = URL(string: "https://voices.mambovipi.app/models/test.bin")!

        // 1. Valid multi-chunk download commits atomically with zero leftover temp files and clean deinit.
        weak var weakDownloader: VerifiedFileDownloader?
        do {
            let downloader = VerifiedFileDownloader(
                allowedOrigin: URL(string: "https://voices.mambovipi.app")!,
                allowLoopbackHTTP: false,
                redirectPolicy: .sameOrigin(maxRedirects: 3),
                configuration: config
            )
            weakDownloader = downloader
            I10aStubURLProtocol.reset { _ in
                I10aStubURLProtocol.Reply(
                    statusCode: 200,
                    headers: ["Content-Length": "\(payload.count)"],
                    chunks: [Data(payload.prefix(20)), Data(payload.dropFirst(20))]
                )
            }
            let progress = OSAllocatedUnfairLock(initialState: [Int64]())
            try await downloader.downloadFile(
                from: url,
                to: target,
                options: .init(
                    maxBytes: Int64(payload.count),
                    expectedBytes: Int64(payload.count),
                    expectedSha256: goodSha,
                    allowsCellularAccess: false,
                    stripIdentityHeaders: true,
                    onProgress: { bytes in progress.withLock { $0.append(bytes) } }
                )
            )
            XCTAssertEqual(try Data(contentsOf: target), payload)
            XCTAssertEqual(progress.withLock { $0.last }, Int64(payload.count))
            let items = try FileManager.default.contentsOfDirectory(atPath: tempDir.path)
            XCTAssertEqual(items, ["model.bin"])
            let sent = try XCTUnwrap(I10aStubURLProtocol.recordedRequests().first)
            XCTAssertFalse(sent.allowsCellularAccess, "allowsCellularAccess=false must propagate to URLRequest")
            XCTAssertNil(sent.value(forHTTPHeaderField: "Authorization"))
            XCTAssertNil(sent.value(forHTTPHeaderField: "Cookie"))

            // 2. SHA-256 mismatch rejects, deletes temp file, and preserves existing target bytes.
            I10aStubURLProtocol.reset { _ in
                I10aStubURLProtocol.Reply(
                    statusCode: 200,
                    headers: ["Content-Length": "\(payload.count)"],
                    chunks: [Data(repeating: 0xAA, count: payload.count)]
                )
            }
            do {
                try await downloader.downloadFile(
                    from: url,
                    to: target,
                    options: .init(
                        maxBytes: Int64(payload.count),
                        expectedBytes: Int64(payload.count),
                        expectedSha256: goodSha,
                        allowsCellularAccess: true
                    )
                )
                XCTFail("Expected checksumMismatch")
            } catch let err as VerifiedFileDownloader.Failure {
                XCTAssertEqual(err, .checksumMismatch)
            }
            XCTAssertEqual(try Data(contentsOf: target), payload, "Existing target must stay intact on SHA mismatch")
            XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: tempDir.path), ["model.bin"])
            XCTAssertTrue(try XCTUnwrap(I10aStubURLProtocol.recordedRequests().first).allowsCellularAccess)

            // 3. Unannounced max-byte overflow aborts, deletes temp file, and preserves existing target.
            I10aStubURLProtocol.reset { _ in
                I10aStubURLProtocol.Reply(
                    statusCode: 200,
                    headers: [:],
                    chunks: [Data(repeating: 0x01, count: 16), Data(repeating: 0x02, count: 32)]
                )
            }
            do {
                try await downloader.downloadFile(
                    from: url,
                    to: target,
                    options: .init(maxBytes: 24, allowsCellularAccess: true)
                )
                XCTFail("Expected sizeExceeded")
            } catch let err as VerifiedFileDownloader.Failure {
                guard case .sizeExceeded(_, let cap) = err else {
                    return XCTFail("Unexpected failure: \(err)")
                }
                XCTAssertEqual(cap, 24)
            }
            XCTAssertEqual(try Data(contentsOf: target), payload)
            XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: tempDir.path), ["model.bin"])

            // 4. Cross-origin and HTTP downgrade redirects rejected under .sameOrigin.
            for badTarget in [
                URL(string: "http://voices.mambovipi.app/models/test.bin")!,
                URL(string: "https://evil.example/models/test.bin")!
            ] {
                I10aStubURLProtocol.reset { _ in
                    I10aStubURLProtocol.Reply(statusCode: 302, redirectURL: badTarget)
                }
                do {
                    try await downloader.downloadFile(from: url, to: target, options: .init(maxBytes: 128))
                    XCTFail("Expected insecureRedirect for \(badTarget)")
                } catch let err as VerifiedFileDownloader.Failure {
                    XCTAssertEqual(err, .insecureRedirect)
                }
            }
            XCTAssertEqual(try Data(contentsOf: target), payload)

            // 5. Same-origin HTTPS redirect preserves allowsCellularAccess=false.
            let redirected = URL(string: "https://voices.mambovipi.app/models/v2/test.bin")!
            I10aStubURLProtocol.reset { req in
                if req.url == url {
                    return I10aStubURLProtocol.Reply(statusCode: 302, redirectURL: redirected)
                }
                return I10aStubURLProtocol.Reply(
                    statusCode: 200,
                    headers: ["Content-Length": "\(payload.count)"],
                    chunks: [payload]
                )
            }
            try await downloader.downloadFile(
                from: url,
                to: target,
                options: .init(
                    maxBytes: Int64(payload.count),
                    expectedBytes: Int64(payload.count),
                    expectedSha256: goodSha,
                    allowsCellularAccess: false
                )
            )
            let reqs = I10aStubURLProtocol.recordedRequests()
            XCTAssertEqual(reqs.count, 2)
            XCTAssertFalse(reqs[1].allowsCellularAccess, "Redirected URLRequest must preserve allowsCellularAccess")

            // 6. Plain HTTP URL rejected when allowLoopbackHTTP == false.
            do {
                _ = try await downloader.fetchData(
                    from: URL(string: "http://127.0.0.1:8080/x")!,
                    options: .init(maxBytes: 64)
                )
                XCTFail("Expected insecureURL")
            } catch let err as VerifiedFileDownloader.Failure {
                XCTAssertEqual(err, .insecureURL)
            }

            // 7. Cancellation mid-flight throws CancellationError, deletes temp file, and preserves target.
            let gate = DispatchSemaphore(value: 0)
            let started = DispatchSemaphore(value: 0)
            I10aStubURLProtocol.reset { _ in
                I10aStubURLProtocol.Reply(
                    statusCode: 200,
                    chunks: [Data("partial-".utf8)],
                    gate: gate,
                    onStart: { started.signal() }
                )
            }
            let inflight = Task {
                try await downloader.downloadFile(from: url, to: target, options: .init(maxBytes: 1024))
            }
            XCTAssertEqual(started.wait(timeout: .now() + 2), .success)
            inflight.cancel()
            gate.signal()
            do {
                try await inflight.value
                XCTFail("Expected CancellationError")
            } catch is CancellationError {
                // Expected.
            }
            XCTAssertEqual(try Data(contentsOf: target), payload)
            XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: tempDir.path), ["model.bin"])

            // 8. Transient retry succeeds on 503 -> 200.
            let counter = OSAllocatedUnfairLock(initialState: 0)
            I10aStubURLProtocol.reset { _ in
                let hit = counter.withLock { c -> Int in
                    c += 1
                    return c
                }
                if hit == 1 {
                    return I10aStubURLProtocol.Reply(statusCode: 503)
                }
                return I10aStubURLProtocol.Reply(
                    statusCode: 200,
                    headers: ["Content-Length": "\(payload.count)"],
                    chunks: [payload]
                )
            }
            let retried = try await downloader.fetchData(
                from: url,
                options: .init(
                    maxBytes: Int64(payload.count),
                    expectedBytes: Int64(payload.count),
                    expectedSha256: goodSha,
                    maxRetries: 2,
                    retryBaseDelay: .milliseconds(10)
                )
            )
            XCTAssertEqual(retried, payload)
            XCTAssertEqual(counter.withLock { $0 }, 2)

            // 9. Non-transient SHA-256 mismatch, downgrade redirect & TLS errors never retry.
            I10aStubURLProtocol.reset { _ in
                I10aStubURLProtocol.Reply(
                    statusCode: 200,
                    headers: ["Content-Length": "\(payload.count)"],
                    chunks: [Data(repeating: 0xBB, count: payload.count)]
                )
            }
            do {
                _ = try await downloader.fetchData(
                    from: url,
                    options: .init(
                        maxBytes: Int64(payload.count),
                        expectedBytes: Int64(payload.count),
                        expectedSha256: goodSha,
                        maxRetries: 2,
                        retryBaseDelay: .milliseconds(10)
                    )
                )
                XCTFail("Expected checksumMismatch")
            } catch let err as VerifiedFileDownloader.Failure {
                XCTAssertEqual(err, .checksumMismatch)
            }
            XCTAssertEqual(I10aStubURLProtocol.recordedRequests().count, 1)

            I10aStubURLProtocol.reset { _ in
                I10aStubURLProtocol.Reply(
                    statusCode: 302,
                    redirectURL: URL(string: "http://voices.mambovipi.app/models/test.bin")!
                )
            }
            do {
                _ = try await downloader.fetchData(
                    from: url,
                    options: .init(maxBytes: 128, maxRetries: 2, retryBaseDelay: .milliseconds(10))
                )
                XCTFail("Expected insecureRedirect")
            } catch let err as VerifiedFileDownloader.Failure {
                XCTAssertEqual(err, .insecureRedirect)
            }
            XCTAssertEqual(I10aStubURLProtocol.recordedRequests().count, 1)

            I10aStubURLProtocol.reset { _ in
                I10aStubURLProtocol.Reply(statusCode: 0, error: URLError(.serverCertificateUntrusted))
            }
            do {
                _ = try await downloader.fetchData(
                    from: url,
                    options: .init(maxBytes: 128, maxRetries: 2, retryBaseDelay: .milliseconds(10))
                )
                XCTFail("Expected TLS error")
            } catch let err as URLError {
                XCTAssertEqual(err.code, .serverCertificateUntrusted)
            }
            XCTAssertEqual(I10aStubURLProtocol.recordedRequests().count, 1)

            // 10. Negative maxBytes rejected upfront without issuing a request.
            I10aStubURLProtocol.reset { _ in I10aStubURLProtocol.Reply(statusCode: 200) }
            do {
                _ = try await downloader.fetchData(from: url, options: .init(maxBytes: -1))
                XCTFail("Expected sizeExceeded for negative maxBytes")
            } catch let err as VerifiedFileDownloader.Failure {
                XCTAssertEqual(err, .sizeExceeded(actual: 0, maxBytes: -1))
            }
            XCTAssertEqual(I10aStubURLProtocol.recordedRequests().count, 0)
        }
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertNil(weakDownloader, "VerifiedFileDownloader must deallocate with zero URLSession retain cycle")
    }

    func testSameOriginSchemePinAndHttpsOnlyAllowlistHeaderStripAndRedirectCap() async throws {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [I10aStubURLProtocol.self]
        defer { I10aStubURLProtocol.reset(handler: nil) }

        // 1. .sameOrigin with allowLoopbackHTTP == true must still pin exact scheme!
        let httpsOrigin = URL(string: "https://127.0.0.1:8443")!
        let httpSameHost = URL(string: "http://127.0.0.1:8443/model.zst")!
        let httpsSameHost = URL(string: "https://127.0.0.1:8443/model.zst")!
        XCTAssertFalse(
            VerifiedFileDownloader.isAllowedURL(
                httpSameHost, allowedOrigin: httpsOrigin, allowLoopbackHTTP: true)
        )
        XCTAssertFalse(
            VerifiedFileDownloader.isAllowedURL(
                httpsSameHost,
                allowedOrigin: URL(string: "http://127.0.0.1:8443")!,
                allowLoopbackHTTP: true
            )
        )
        XCTAssertTrue(
            VerifiedFileDownloader.isAllowedURL(
                httpsSameHost, allowedOrigin: httpsOrigin, allowLoopbackHTTP: true)
        )

        let loopbackDl = VerifiedFileDownloader(
            allowedOrigin: httpsOrigin,
            allowLoopbackHTTP: true,
            redirectPolicy: .sameOrigin(maxRedirects: 2),
            configuration: config
        )
        I10aStubURLProtocol.reset { _ in
            I10aStubURLProtocol.Reply(statusCode: 302, redirectURL: httpSameHost)
        }
        do {
            _ = try await loopbackDl.fetchData(from: httpsSameHost, options: .init(maxBytes: 128))
            XCTFail("Expected insecureRedirect on HTTPS -> HTTP loopback scheme change")
        } catch let err as VerifiedFileDownloader.Failure {
            XCTAssertEqual(err, .insecureRedirect)
        }

        // 2. .httpsOnly enforces case-insensitive allowedHosts, redirect cap & strips identity headers.
        let body = Data("cdn-ok".utf8)
        let sha = sha256Hex(body)
        let cdnDl = VerifiedFileDownloader(
            allowedOrigin: nil,
            allowLoopbackHTTP: false,
            redirectPolicy: .httpsOnly(allowedHosts: ["CDN.EXAMPLE.COM"], maxRedirects: 1),
            configuration: config
        )
        let startURL = URL(string: "https://origin.example.com/voice.onnx")!
        let allowedHop = URL(string: "https://cdn.example.com/voice.onnx")!
        let secondHop = URL(string: "https://cdn.example.com/voice-final.onnx")!
        let blockedHop = URL(string: "https://evil.example.com/voice.onnx")!

        I10aStubURLProtocol.reset { req in
            if req.url == startURL {
                return I10aStubURLProtocol.Reply(statusCode: 302, redirectURL: allowedHop)
            }
            return I10aStubURLProtocol.Reply(
                statusCode: 200, headers: ["Content-Length": "\(body.count)"], chunks: [body]
            )
        }
        let fetched = try await cdnDl.fetchData(
            from: startURL,
            options: .init(
                maxBytes: Int64(body.count),
                expectedBytes: Int64(body.count),
                expectedSha256: sha,
                allowsCellularAccess: false,
                stripIdentityHeaders: true
            )
        )
        XCTAssertEqual(fetched, body)
        let hopReqs = I10aStubURLProtocol.recordedRequests()
        XCTAssertEqual(hopReqs.count, 2)
        XCTAssertNil(hopReqs[1].value(forHTTPHeaderField: "Authorization"))
        XCTAssertNil(hopReqs[1].value(forHTTPHeaderField: "Cookie"))
        XCTAssertFalse(hopReqs[1].allowsCellularAccess)

        I10aStubURLProtocol.reset { req in
            if req.url == startURL {
                return I10aStubURLProtocol.Reply(statusCode: 302, redirectURL: blockedHop)
            }
            return I10aStubURLProtocol.Reply(statusCode: 200, chunks: [body])
        }
        do {
            _ = try await cdnDl.fetchData(from: startURL, options: .init(maxBytes: 64))
            XCTFail("Expected insecureRedirect for disallowed host")
        } catch let err as VerifiedFileDownloader.Failure {
            XCTAssertEqual(err, .insecureRedirect)
        }

        I10aStubURLProtocol.reset { req in
            if req.url == startURL {
                return I10aStubURLProtocol.Reply(statusCode: 302, redirectURL: allowedHop)
            }
            if req.url == allowedHop {
                return I10aStubURLProtocol.Reply(statusCode: 302, redirectURL: secondHop)
            }
            return I10aStubURLProtocol.Reply(statusCode: 200, chunks: [body])
        }
        do {
            _ = try await cdnDl.fetchData(from: startURL, options: .init(maxBytes: 64))
            XCTFail("Expected insecureRedirect when exceeding maxRedirects == 1")
        } catch let err as VerifiedFileDownloader.Failure {
            XCTAssertEqual(err, .insecureRedirect)
        }
    }

    // MARK: - 2. BergamotPackStore.removeLanguage Mid-Flight Race & Atomic replaceItemAt

    func testBergamotPackStoreRemoveLanguageRaceAndAtomicReplace() async throws {
        let storageRoot = try makeTempDir("bergamot-race")
        let server = try I10aGatedLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let modelV1 = Data("bergamot-model-v1-bytes".utf8)
        let vocabV1 = Data("bergamot-vocab-v1-bytes".utf8)
        let modelV1Zst = makeRawZstdFrame(modelV1)
        let vocabV1Zst = makeRawZstdFrame(vocabV1)

        func makeCatalogJSON(modelRaw: Data, modelZst: Data, vocabRaw: Data, vocabZst: Data) -> Data {
            let mZstLen = modelZst.count
            let mRawLen = modelRaw.count
            let mZstSha = sha256Hex(modelZst)
            let mRawSha = sha256Hex(modelRaw)
            let vZstLen = vocabZst.count
            let vRawLen = vocabRaw.count
            let vZstSha = sha256Hex(vocabZst)
            let vRawSha = sha256Hex(vocabRaw)
            let base = baseURL.absoluteString
            let filesJSON: (String) -> String = { dir in
                let prefix = "models/bergamot/v1/sw/\(dir)"
                return """
                    [
                      {"file_type": "model", "name": "m.bin", "path": "\(prefix)/m.zst",
                       "compressed_bytes": \(mZstLen), "compressed_sha256": "\(mZstSha)",
                       "decompressed_bytes": \(mRawLen), "decompressed_sha256": "\(mRawSha)"},
                      {"file_type": "vocab", "name": "v.spm", "path": "\(prefix)/v.zst",
                       "compressed_bytes": \(vZstLen), "compressed_sha256": "\(vZstSha)",
                       "decompressed_bytes": \(vRawLen), "decompressed_sha256": "\(vRawSha)"}
                    ]
                    """
            }
            let json = """
                {
                  "schema": "vipi-bergamot-cdn-catalog-1",
                  "generated_at": "2026-12-20T00:00:00Z",
                  "cdn_base_url": "\(base)",
                  "cdn_prefix": "models/bergamot/v1",
                  "pivot_language": "en",
                  "languages": [{
                    "vipi_code": "sw", "name_en": "Swahili", "pack_name": "bergamot_sw",
                    "license": "CC-BY-4.0", "source_provider": "test",
                    "directions": {
                      "en_to_xx": {
                        "source": "en", "target": "sw", "version": "1",
                        "architecture": "tiny", "license": "CC-BY-4.0",
                        "files": \(filesJSON("en_to_xx"))
                      },
                      "xx_to_en": {
                        "source": "sw", "target": "en", "version": "1",
                        "architecture": "tiny", "license": "CC-BY-4.0",
                        "files": \(filesJSON("xx_to_en"))
                      }
                    }
                  }]
                }
                """
            return Data(json.utf8)
        }

        let catalogV1 = makeCatalogJSON(
            modelRaw: modelV1, modelZst: modelV1Zst, vocabRaw: vocabV1, vocabZst: vocabV1Zst)
        let modelGate = DispatchSemaphore(value: 0)
        let modelHit = DispatchSemaphore(value: 0)
        server.setRoute("/models/bergamot/v1/catalog-v1.json", contentType: "application/json", body: catalogV1)
        server.setRoute(
            "/models/bergamot/v1/sw/en_to_xx/m.zst",
            contentType: "application/octet-stream",
            body: modelV1Zst,
            gate: modelGate,
            hitSignal: modelHit
        )
        server.setRoute(
            "/models/bergamot/v1/sw/en_to_xx/v.zst", contentType: "application/octet-stream", body: vocabV1Zst)
        server.setRoute(
            "/models/bergamot/v1/sw/xx_to_en/m.zst", contentType: "application/octet-stream", body: modelV1Zst)
        server.setRoute(
            "/models/bergamot/v1/sw/xx_to_en/v.zst", contentType: "application/octet-stream", body: vocabV1Zst)

        let store = BergamotPackStore(baseURL: baseURL, storageRoot: storageRoot, allowLoopbackHTTP: true)

        // 1. Mid-flight removeLanguage cancels download, bumps generation, and blocks resurrection!
        let dlTask = Task { try await store.ensureLanguageInstalled("sw") }
        XCTAssertEqual(modelHit.wait(timeout: .now() + 3), .success, "Loopback download must start mid-flight")
        let genBeforeRemove = store.currentGeneration(for: "sw")
        try store.removeLanguage("sw")
        XCTAssertGreaterThan(store.currentGeneration(for: "sw"), genBeforeRemove)
        modelGate.signal()

        do {
            try await dlTask.value
            XCTFail("Removed language download must NOT succeed or resurrect pack")
        } catch is CancellationError {
            // Expected.
        } catch BergamotPackError.cancelled {
            // Expected.
        }
        XCTAssertFalse(store.isInstalled("sw"))
        let leftoverAfterRace = try FileManager.default.contentsOfDirectory(atPath: storageRoot.path)
        XCTAssertTrue(leftoverAfterRace.isEmpty, "No sw/ or .staging-* may remain: \(leftoverAfterRace)")

        // 2. Real valid loopback download installs cleanly (real arm64 Zstd decompress + SHA-256 + receipt).
        server.setRoute(
            "/models/bergamot/v1/sw/en_to_xx/m.zst", contentType: "application/octet-stream", body: modelV1Zst)
        try await store.ensureLanguageInstalled("sw")
        XCTAssertTrue(store.isInstalled("sw"))
        let resolvedV1 = try store.resolveDirection(languageCode: "sw", enToXx: true)
        XCTAssertEqual(try Data(contentsOf: URL(fileURLWithPath: resolvedV1.modelPath)), modelV1)

        // 3. Stale generation token refuses to overwrite/resurrect after removeLanguage.
        let staleGen = store.currentGeneration(for: "sw")
        let staleStaging = storageRoot.appendingPathComponent(".staging-stale-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.copyItem(
            at: storageRoot.appendingPathComponent("sw", isDirectory: true),
            to: staleStaging
        )
        defer { try? FileManager.default.removeItem(at: staleStaging) }
        try store.removeLanguage("sw")
        XCTAssertThrowsError(try store.commitStagingDirectory(staleStaging, for: "sw", expectedGeneration: staleGen)) {
            err in
            XCTAssertEqual(err as? BergamotPackError, .cancelled)
        }
        XCTAssertFalse(store.isInstalled("sw"))

        // 4. Atomic replaceItemAt swaps v1 pack -> v2 pack cleanly under current generation.
        try await store.ensureLanguageInstalled("sw")
        let currentGen = store.currentGeneration(for: "sw")
        let v2Staging = storageRoot.appendingPathComponent(".staging-v2-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.copyItem(
            at: storageRoot.appendingPathComponent("sw", isDirectory: true),
            to: v2Staging
        )
        defer { try? FileManager.default.removeItem(at: v2Staging) }
        let modelV2 = Data("bergamot-model-v2-bytes".utf8)
        XCTAssertEqual(modelV2.count, modelV1.count)
        try modelV2.write(
            to: v2Staging.appendingPathComponent("en_to_xx/m.bin"),
            options: .atomic
        )
        try store.commitStagingDirectory(v2Staging, for: "sw", expectedGeneration: currentGen)
        XCTAssertTrue(store.isInstalled("sw"))
        let resolvedV2 = try store.resolveDirection(languageCode: "sw", enToXx: true)
        XCTAssertEqual(try Data(contentsOf: URL(fileURLWithPath: resolvedV2.modelPath)), modelV2)
    }

    // MARK: - 3. ChatFooterModeBar Pure Body & Off-Main Badge Loading

    @MainActor
    func testChatFooterModeBarLoadsCountsOffMainWithoutSyncVaultRead() async throws {
        let dir = try makeTempDir("footer-bar")
        let account = UUID()
        let vault = try MessageVault(account: account, directory: dir)
        addTeardownBlock {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let groupID = UUID()
        let ref = ConversationRef.group(groupID)
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let collabID = UUID().uuidString.lowercased()
        let collab = VipiCollabObject(
            id: collabID,
            kind: .checklist,
            hlc: VipiCollabHLC.next(nowMs: nowMs, last: nil, actorID: account.uuidString.lowercased()).rawValue,
            title: "Groceries",
            updatedAtMs: nowMs
        )
        try vault.transaction {
            let collabBytes = try JSONEncoder().encode(collab)
            try vault.put(
                VipiCollabStore.objectKind,
                VipiCollabStore.recordKey(ref: ref, objectID: collabID),
                collabBytes
            )
            var counts = DrawerCategoryCounts()
            counts.photos = 3
            counts.articles = 2
            let bytes = try JSONEncoder().encode(counts)
            try vault.put(ChatMediaDrawerStore.countsKind, ref.storageKey, bytes)
        }

        let runner = VaultWorkRunner()
        vault.debugResetTransactionCounts()
        var mode: ConversationFooterMode = .chat
        let host = ConversationFooterModeBarHost(
            mode: Binding(get: { mode }, set: { mode = $0 }),
            vault: vault,
            ref: ref,
            revision: 1,
            vaultWork: runner,
            isHidden: false
        )
        _ = host.body
        XCTAssertEqual(
            vault.debugReadTransactionCount, 0,
            "Evaluating ConversationFooterModeBarHost.body must perform zero synchronous vault reads"
        )

        let loaded = await ConversationFooterModeBarHost.loadBadgeCountsAsync(
            vault: vault,
            ref: ref,
            vaultWork: runner
        )
        XCTAssertEqual(loaded.plans, 1)
        XCTAssertEqual(loaded.media, 5)

        // Nil vault returns zeroed counts cleanly without touching storage.
        let nilVaultCounts = await ConversationFooterModeBarHost.loadBadgeCountsAsync(
            vault: nil,
            ref: ref,
            vaultWork: runner
        )
        XCTAssertEqual(nilVaultCounts.plans, 0)
        XCTAssertEqual(nilVaultCounts.media, 0)

        // Invalidated runner refuses late work and returns zeroed counts cleanly.
        runner.invalidate()
        let afterClose = await ConversationFooterModeBarHost.loadBadgeCountsAsync(
            vault: vault,
            ref: ref,
            vaultWork: runner
        )
        XCTAssertEqual(afterClose.plans, 0)
        XCTAssertEqual(afterClose.media, 0)
    }

    // MARK: - 4. A-M2..A-M4 Memory Warning Eviction & Cache Bounds

    @MainActor
    func testMemoryWarningEvictsBoundedCachesAM2ToAM4() throws {
        // TimelineDayDivider: bounded formatter LRU + memory-warning clear.
        TimelineDayDivider.handleMemoryWarning()
        XCTAssertEqual(TimelineDayDivider.cachedFormatterCount, 0)
        let cal = Calendar(identifier: .gregorian)
        let now = Date(timeIntervalSince1970: 1_766_000_000)
        for index in 0..<(TimelineDayDivider.maxCachedFormatters + 6) {
            var tzCal = cal
            tzCal.timeZone = TimeZone(secondsFromGMT: index * 1_800) ?? .gmt
            _ = TimelineDayDivider.formattedDay(
                date: now,
                targetLanguage: nil,
                showingMeaning: false,
                fallbackLocale: Locale(identifier: "en_US"),
                calendar: tzCal
            )
        }
        XCTAssertEqual(TimelineDayDivider.cachedFormatterCount, TimelineDayDivider.maxCachedFormatters)
        TimelineDayDivider.handleMemoryWarning()
        XCTAssertEqual(TimelineDayDivider.cachedFormatterCount, 0)

        // LocalSpeechPair: memory-warning evicts active pair PCM buffer cache.
        let speechDir = try makeTempDir("speech-cache")
        let pair = try LocalSpeechPair(source: "en", target: "sw", root: speechDir)
        let pcm = BufferedPCM(sampleRate: 22_050, channels: 1, samples: [Float](repeating: 0.1, count: 1_024))
        pair.cacheInMemoryForTesting(
            key: "sample",
            speech: RenderedSpeech(
                file: speechDir.appendingPathComponent("a.caf"),
                milliseconds: 50,
                sampleRate: 22_050,
                channels: 1,
                pcm: pcm
            )
        )
        XCTAssertGreaterThan(pair.memoryCacheByteCount, 0)
        LocalSpeechPair.evictActiveMemoryCaches()
        XCTAssertEqual(pair.memoryCacheByteCount, 0)

        // IndicXlitNormalizer: populated cache evicts to 0 and weak registry never leaks.
        weak var weakNormalizer: IndicXlitNormalizer?
        do {
            let normalizer = IndicXlitNormalizer(bundle: .main)
            weakNormalizer = normalizer
            normalizer.seedWordCacheForTesting(key: "hi\u{0}namaste", ranked: [("नमस्ते", -0.1)])
            XCTAssertEqual(normalizer.wordCacheCount, 1)
            IndicXlitNormalizer.evictActiveMemoryCaches()
            XCTAssertEqual(normalizer.wordCacheCount, 0)
        }
        XCTAssertNil(weakNormalizer)

        // NativePronunciationStore: evictInMemoryBucketReaders clears cached catalog metadata too.
        let pronDir = try makeTempDir("pron-mem")
        let pronStore = NativePronunciationStore(
            storage: NativePronunciationStorage(corePacksDirectory: pronDir, bucketCacheDirectory: pronDir),
            defaults: UserDefaults(suiteName: "i10a.pron.\(UUID().uuidString)")!
        )
        pronStore.cachedCatalog = (
            VpackCatalogManifest(
                schemaVersion: 1,
                cdnBaseUrl: "https://voices.mambovipi.app",
                generatedAt: "2026-12-20T00:00:00Z",
                languages: [:],
                orderedLanguages: []
            ),
            0
        )
        XCTAssertTrue(pronStore.hasCachedCatalog)
        pronStore.evictInMemoryBucketReaders()
        XCTAssertFalse(pronStore.hasCachedCatalog)
        XCTAssertTrue(pronStore.bucketReaders.isEmpty)

        // GroupsSession: handleMemoryWarning prunes departed unbootstrappedCache entries, keeps live groups.
        let groupDir = try makeTempDir("groups-mem")
        let account = UUID()
        let groupVault = try MessageVault(account: account, directory: groupDir)
        addTeardownBlock {
            try? groupVault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let core = try MessagingCore(vault: groupVault)
        let liveGroupID = UUID()
        let departedID = UUID()
        let snapshot = GroupSnapshot(
            id: liveGroupID,
            title: "Live",
            epoch: 1,
            state: "active",
            members: [
                GroupMember(
                    user_id: account,
                    display_name: "Owner",
                    username: "owner",
                    role: .owner,
                    joined_epoch: 1,
                    device_id: UUID(),
                    chat_features_version: 1)
            ],
            invitations: []
        )
        let store = GroupsStore(vault: groupVault)
        try store.save(snapshot)
        try store.saveActiveIDs([liveGroupID])
        let transport = I10aOfflineTransport()
        let api = GroupsAPI(transport: transport, device: core.device)
        let crypto = GroupsCrypto(vault: groupVault, core: core, store: store)
        let groups = try GroupsSession(
            account: account,
            api: api,
            store: store,
            crypto: crypto,
            preparePeer: { _ in },
            identityReview: { _ in false }
        )
        addTeardownBlock { groups.close() }
        groups.unbootstrappedCache[liveGroupID] = true
        groups.unbootstrappedCache[departedID] = true
        groups.handleMemoryWarning()
        XCTAssertEqual(groups.unbootstrappedCache[liveGroupID], true)
        XCTAssertNil(groups.unbootstrappedCache[departedID])
    }
}

private final class I10aOfflineTransport: ChatTransport, @unchecked Sendable {
    func request<T: Decodable>(
        _ method: String,
        _ path: String,
        body: Data?,
        device: DeviceCredential?,
        query: [String: String],
        as type: T.Type
    ) async throws -> T {
        throw ServiceFailure(status: 503, code: "offline")
    }
}
