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
/// Security: Delegates streaming, redirect refusal, per-request `allowsCellularAccess`, byte budgets,
/// and SHA-256 verification to `VerifiedFileDownloader`.
final class PronunciationCdnClient: @unchecked Sendable {
    static let defaultBaseURL = URL(string: "https://voices.mambovipi.app")!
    static let studioPhrasesCatalogURL = URL(string: PronunciationCatalogParser.studioPhrasesCatalogUrl)!
    static let maxCatalogBytes: Int64 = 512 * 1024
    static let maxBloomBytes: Int64 = 4 * 1024 * 1024
    static let maxBucketBytes: Int64 = 2 * 1024 * 1024
    static let maxCorePackBytes: Int64 = PronunciationCatalogParser.maxCorePackBytes

    let baseURL: URL
    let allowLoopbackHTTP: Bool
    let catalogPath: String
    let allowStudio: Bool
    let isStudioPhrases: Bool
    private let downloader: VerifiedFileDownloader

    var delegateQueueMaxConcurrentOperationCount: Int {
        downloader.delegateQueueMaxConcurrentOperationCount
    }

    init(
        baseURL: URL = PronunciationCdnClient.defaultBaseURL,
        allowLoopbackHTTP: Bool = false,
        requestTimeout: TimeInterval = 15,
        catalogPath: String = PronunciationCatalogParser.defaultCatalogPath,
        allowStudio: Bool = false,
        isStudioPhrases: Bool = false
    ) {
        self.baseURL = baseURL
        self.allowLoopbackHTTP = allowLoopbackHTTP
        self.catalogPath = catalogPath
        self.allowStudio = allowStudio
        self.isStudioPhrases = isStudioPhrases
        let queueLabel: String
        if isStudioPhrases {
            queueLabel = "co.fallsoft.vipi.studio-phrases-cdn"
        } else if allowStudio {
            queueLabel = "co.fallsoft.vipi.studio-voice-cdn"
        } else {
            queueLabel = "co.fallsoft.vipi.pronunciation-cdn"
        }
        self.downloader = VerifiedFileDownloader(
            allowedOrigin: baseURL,
            allowLoopbackHTTP: allowLoopbackHTTP,
            redirectPolicy: .refuseAll,
            queueLabel: queueLabel,
            requestTimeout: requestTimeout,
            resourceTimeout: max(requestTimeout * 4, 120),
            maxConnectionsPerHost: 8
        )
    }

    /// Dedicated client for the disjoint Studio Voice (`studio-v1/`, `.vpack` v2) CDN tree.
    static func studio(
        baseURL: URL = PronunciationCdnClient.defaultBaseURL,
        allowLoopbackHTTP: Bool = false,
        requestTimeout: TimeInterval = 15
    ) -> PronunciationCdnClient {
        PronunciationCdnClient(
            baseURL: baseURL,
            allowLoopbackHTTP: allowLoopbackHTTP,
            requestTimeout: requestTimeout,
            catalogPath: PronunciationCatalogParser.studioCatalogPath,
            allowStudio: true
        )
    }

    /// Dedicated client for the disjoint Studio Phrases (`studio-phrases-v1/`, `.vpack` v2) CDN tree.
    static func studioPhrases(
        baseURL: URL = PronunciationCdnClient.defaultBaseURL,
        allowLoopbackHTTP: Bool = false,
        requestTimeout: TimeInterval = 15
    ) -> PronunciationCdnClient {
        PronunciationCdnClient(
            baseURL: baseURL,
            allowLoopbackHTTP: allowLoopbackHTTP,
            requestTimeout: requestTimeout,
            catalogPath: PronunciationCatalogParser.studioPhrasesCatalogPath,
            allowStudio: true,
            isStudioPhrases: true
        )
    }

    func fetchCatalog(allowCellular: Bool = true) async throws -> VpackCatalogManifest {
        let url = try resolvedURL(relativePath: catalogPath)
        let data = try await fetchData(
            from: url,
            accept: "application/json",
            maxBytes: Self.maxCatalogBytes,
            expectedBytes: nil,
            expectedSha256: nil,
            allowsCellularAccess: allowCellular
        )
        let manifest = try PronunciationCatalogParser.parse(data, allowLoopbackHTTP: allowLoopbackHTTP)
        if allowStudio && !manifest.isStudioCatalog {
            throw PronunciationCdnError.invalidPayload
        }
        if !allowStudio && manifest.isStudioCatalog {
            throw PronunciationCdnError.invalidPayload
        }
        if isStudioPhrases && !manifest.isStudioPhrasesCatalog {
            throw PronunciationCdnError.invalidPayload
        }
        if allowStudio && !isStudioPhrases && manifest.isStudioPhrasesCatalog {
            throw PronunciationCdnError.invalidPayload
        }
        return manifest
    }

    func fetchBloomFilter(
        language: String,
        relativePath: String? = nil,
        expectedBytes: Int64? = nil,
        expectedSha256: String? = nil,
        allowCellular: Bool = true
    ) async throws -> Data {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard PronunciationCatalogParser.isSafeLanguageCode(baseLang) else {
            throw PronunciationCdnError.invalidPayload
        }
        if let expectedSha256, !PronunciationCatalogParser.isValidSha256Hex(expectedSha256.lowercased()) {
            throw PronunciationCdnError.invalidPayload
        }
        let prefix = isStudioPhrases ? "studio-phrases-v1" : (allowStudio ? "studio-v1" : "v1")
        let path = relativePath ?? "\(prefix)/\(baseLang)/bloom-v1.bin"
        let url = try resolvedURL(relativePath: path)
        let data = try await fetchData(
            from: url,
            accept: "application/octet-stream",
            maxBytes: Self.maxBloomBytes,
            expectedBytes: expectedBytes,
            expectedSha256: expectedSha256,
            allowsCellularAccess: allowCellular
        )
        _ = try VpackBloomFilter.parse(data)
        return data
    }

    func fetchBucket(
        language: String,
        bucketHex: String,
        relativePath: String? = nil,
        allowCellular: Bool = true
    ) async throws -> Data {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let cleanHex = bucketHex.lowercased()
        guard PronunciationCatalogParser.isSafeLanguageCode(baseLang),
            PronunciationCatalogParser.isValidBucketHex(cleanHex)
        else {
            throw PronunciationCdnError.invalidPayload
        }
        let prefix = isStudioPhrases ? "studio-phrases-v1" : (allowStudio ? "studio-v1" : "v1")
        let path = relativePath ?? "\(prefix)/\(baseLang)/b/\(cleanHex).vpack"
        let url = try resolvedURL(relativePath: path)
        return try await fetchData(
            from: url,
            accept: "application/octet-stream",
            maxBytes: Self.maxBucketBytes,
            expectedBytes: nil,
            expectedSha256: nil,
            allowsCellularAccess: allowCellular
        )
    }

    /// Streams a Stage 1 Core Pack to `tempURL` with mandatory pinned `expectedBytes` and 64-hex `expectedSha256`
    /// (fails closed; never downloads unpinned core packs).
    func downloadCorePack(
        relativePath: String,
        to tempURL: URL,
        expectedBytes: Int64,
        expectedSha256: String,
        allowCellular: Bool = true,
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
        do {
            try await downloader.downloadFile(
                from: url,
                to: tempURL,
                options: .init(
                    accept: "application/octet-stream",
                    maxBytes: expectedBytes,
                    expectedBytes: expectedBytes,
                    expectedSha256: normalizedSha,
                    allowsCellularAccess: allowCellular,
                    stripIdentityHeaders: true,
                    onProgress: onProgress
                )
            )
        } catch let failure as VerifiedFileDownloader.Failure {
            throw Self.mapError(failure, maxBytes: expectedBytes)
        }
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
        VerifiedFileDownloader.isAllowedURL(
            url,
            allowedOrigin: baseURL,
            allowLoopbackHTTP: allowLoopbackHTTP
        )
    }

    private func fetchData(
        from url: URL,
        accept: String,
        maxBytes: Int64,
        expectedBytes: Int64?,
        expectedSha256: String?,
        allowsCellularAccess: Bool
    ) async throws -> Data {
        do {
            return try await downloader.fetchData(
                from: url,
                options: .init(
                    accept: accept,
                    maxBytes: maxBytes,
                    expectedBytes: expectedBytes,
                    expectedSha256: expectedSha256,
                    allowsCellularAccess: allowsCellularAccess,
                    stripIdentityHeaders: true
                )
            )
        } catch let failure as VerifiedFileDownloader.Failure {
            throw Self.mapError(failure, maxBytes: maxBytes)
        }
    }

    private static func mapError(_ failure: VerifiedFileDownloader.Failure, maxBytes: Int64) -> PronunciationCdnError {
        switch failure {
        case .insecureURL: .insecureURL
        case .insecureRedirect: .insecureRedirect
        case .httpStatus(let code): .httpStatus(code)
        case .sizeExceeded: .sizeExceeded(maxBytes)
        case .sizeMismatch(let actual, let expected): .sizeMismatch(actual: actual, expected: expected)
        case .checksumMismatch: .checksumMismatch
        }
    }
}
