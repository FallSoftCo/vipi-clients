import Foundation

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
