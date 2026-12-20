import Foundation
import VipiCore

enum BergamotPackError: Error, Equatable, Sendable {
    case unsupportedLanguage(String)
    case insecureURL
    case insecureRedirect
    case httpStatus(Int)
    case sizeExceeded(Int64)
    case sizeMismatch(actual: Int64, expected: Int64)
    case checksumMismatch
    case invalidPack(String)
    case cancelled
}

/// Resolved local decompressed paths for one Bergamot direction (`en_to_xx` or `xx_to_en`).
struct ResolvedBergamotDirection: Equatable, Sendable {
    let languageCode: String
    let enToXx: Bool
    let modelPath: String
    let vocabPaths: [String]
    let shortlistPath: String?
}

/// Ownership: Dedicated UNAUTHENTICATED ephemeral HTTPS downloader & local verified storage for
/// Vipi's 63 bidirectional Bergamot packs (`https://voices.mambovipi.app/models/bergamot/v1/`).
/// Threading: `@unchecked Sendable` with lock-protected per-language generation tokens & in-flight
/// deduplication, serialized `installLock` for atomic commit vs `removeLanguage`, and streaming
/// transfers delegated to `VerifiedFileDownloader`.
/// Security: Strictly HTTPS-only (loopback HTTP allowed only when `allowLoopbackHTTP == true`),
/// refuses cross-origin/protocol-downgrade redirects, verifies compressed SHA-256 while streaming,
/// bounds Zstandard decompression to prevent zip bombs, verifies decompressed SHA-256, excludes
/// model directories from iCloud backups (`isExcludedFromBackup = true`), and swaps atomically via
/// `replaceItemAt`.
final class BergamotPackStore: @unchecked Sendable {
    static let shared = BergamotPackStore()

    private struct InstalledReceipt: Codable {
        struct FileEntry: Codable {
            let fileType: String
            let name: String
            let decompressedBytes: Int64
            let decompressedSha256: String
        }
        let schema: String
        let languageCode: String
        let enToXx: [FileEntry]
        let xxToEn: [FileEntry]
    }

    private struct InFlightEntry {
        let generation: UInt64
        let task: Task<Void, Error>
    }

    private static let receiptSchema = "vipi-bergamot-installed-1"

    let baseURL: URL
    let storageRoot: URL
    let allowLoopbackHTTP: Bool

    /// Lock ordering: always acquire `installLock` before `lock` (never reverse).
    private let installLock = NSLock()
    private let lock = NSLock()
    private var inFlightDownloads: [String: InFlightEntry] = [:]
    private var languageGenerations: [String: UInt64] = [:]
    private let downloader: VerifiedFileDownloader
    private let bundledCatalogCache: BergamotCdnCatalog?

    init(
        baseURL: URL = URL(string: BergamotCatalogParser.defaultCdnBaseUrl)!,
        storageRoot: URL? = nil,
        allowLoopbackHTTP: Bool = false,
        requestTimeout: TimeInterval = 30
    ) {
        self.baseURL = baseURL
        self.storageRoot = storageRoot ?? Self.defaultStorageRoot()
        self.allowLoopbackHTTP = allowLoopbackHTTP
        self.downloader = VerifiedFileDownloader(
            allowedOrigin: baseURL,
            allowLoopbackHTTP: allowLoopbackHTTP,
            redirectPolicy: .sameOrigin(maxRedirects: 5),
            queueLabel: "co.fallsoft.vipi.bergamot-cdn",
            requestTimeout: requestTimeout,
            resourceTimeout: max(600, requestTimeout * 10)
        )
        self.bundledCatalogCache = Self.loadBundledCatalog()
    }

    static func defaultStorageRoot() -> URL {
        let appSupport =
            FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return appSupport.appendingPathComponent("bergamot", isDirectory: true)
    }

    private static func loadBundledCatalog() -> BergamotCdnCatalog? {
        guard let url = Bundle.main.url(forResource: "bergamot-ios-catalog-v1", withExtension: "json"),
            let data = try? Data(contentsOf: url)
        else { return nil }
        return try? BergamotCatalogParser.parse(data)
    }

    func supports(_ code: String) -> Bool {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        if canonical == "en" { return true }
        return BergamotCatalogParser.supportedPackCodes.contains(canonical)
    }

    func supportsPair(_ pair: TranslationPair) -> Bool {
        pair.valid && supports(pair.source) && supports(pair.target)
    }

    func isInstalled(_ code: String) -> Bool {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        if canonical == "en" { return true }
        guard BergamotCatalogParser.supportedPackCodes.contains(canonical) else { return false }
        let dir = languageDirectory(for: canonical)
        guard let receipt = readReceipt(in: dir), receipt.languageCode == canonical else { return false }
        return verifyReceiptSizes(receipt, in: dir)
    }

    func isPairInstalled(_ pair: TranslationPair) -> Bool {
        guard supportsPair(pair) else { return false }
        return BergamotCatalogParser.requiredPacks(source: pair.source, target: pair.target).allSatisfy {
            isInstalled($0)
        }
    }

    func resolveDirection(languageCode: String, enToXx: Bool) throws -> ResolvedBergamotDirection {
        let canonical = LocalLanguageCatalog.canonicalCode(languageCode)
        let dir = languageDirectory(for: canonical)
        guard let receipt = readReceipt(in: dir), receipt.languageCode == canonical else {
            throw BergamotPackError.invalidPack("Pack '\(canonical)' is not installed")
        }
        let dirKey = enToXx ? "en_to_xx" : "xx_to_en"
        let entries = enToXx ? receipt.enToXx : receipt.xxToEn
        let dirURL = dir.appendingPathComponent(dirKey, isDirectory: true)

        for entry in entries {
            let fileURL = dirURL.appendingPathComponent(entry.name)
            guard let attrs = try? FileManager.default.attributesOfItem(atPath: fileURL.path),
                let size = (attrs[.size] as? NSNumber)?.int64Value,
                size == entry.decompressedBytes
            else {
                throw BergamotPackError.invalidPack("Missing or truncated file \(entry.name)")
            }
        }

        guard let model = entries.first(where: { $0.fileType == "model" }) else {
            throw BergamotPackError.invalidPack("Missing model entry for \(canonical)/\(dirKey)")
        }
        let srcVocab =
            entries.first(where: { $0.fileType == "srcvocab" })
            ?? entries.first(where: { $0.fileType == "vocab" })
        let trgVocab =
            entries.first(where: { $0.fileType == "trgvocab" })
            ?? entries.first(where: { $0.fileType == "vocab" })
        guard let srcVocab, let trgVocab else {
            throw BergamotPackError.invalidPack("Missing vocab entry for \(canonical)/\(dirKey)")
        }
        let vocabPaths: [String] =
            srcVocab.name == trgVocab.name
            ? [dirURL.appendingPathComponent(srcVocab.name).path]
            : [
                dirURL.appendingPathComponent(srcVocab.name).path,
                dirURL.appendingPathComponent(trgVocab.name).path
            ]
        let lexPath = entries.first(where: { $0.fileType == "lex" }).map {
            dirURL.appendingPathComponent($0.name).path
        }
        return ResolvedBergamotDirection(
            languageCode: canonical,
            enToXx: enToXx,
            modelPath: dirURL.appendingPathComponent(model.name).path,
            vocabPaths: vocabPaths,
            shortlistPath: lexPath
        )
    }

    func fetchCatalog(allowCellular: Bool = true) async throws -> BergamotCdnCatalog {
        let url = try resolvedURL(relativePath: "\(BergamotCatalogParser.defaultCdnPrefix)/catalog-v1.json")
        let data: Data
        do {
            data = try await downloader.fetchData(
                from: url,
                options: .init(
                    accept: "application/json",
                    maxBytes: BergamotCatalogParser.maxCatalogBytes,
                    allowsCellularAccess: allowCellular,
                    acceptedStatusCodes: 200..<201
                )
            )
        } catch let failure as VerifiedFileDownloader.Failure {
            throw Self.mapError(failure)
        }
        return try BergamotCatalogParser.parse(data, allowLoopbackHTTP: allowLoopbackHTTP)
    }

    func ensureLanguageInstalled(_ code: String, allowCellular: Bool = true) async throws {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        if canonical == "en" { return }
        guard BergamotCatalogParser.supportedPackCodes.contains(canonical) else {
            throw BergamotPackError.unsupportedLanguage(canonical)
        }
        if isInstalled(canonical) { return }

        let task: Task<Void, Error> = lock.withLock {
            if let existing = inFlightDownloads[canonical] {
                return existing.task
            }
            let generation = (languageGenerations[canonical] ?? 0) &+ 1
            languageGenerations[canonical] = generation
            let created = Task { [weak self] in
                guard let self else { throw BergamotPackError.cancelled }
                defer {
                    self.lock.withLock {
                        if self.inFlightDownloads[canonical]?.generation == generation {
                            _ = self.inFlightDownloads.removeValue(forKey: canonical)
                        }
                    }
                }
                try await self.performDownloadAndInstall(
                    languageCode: canonical,
                    generation: generation,
                    allowCellular: allowCellular
                )
            }
            inFlightDownloads[canonical] = InFlightEntry(generation: generation, task: created)
            return created
        }
        try await task.value
    }

    func ensurePairInstalled(_ pair: TranslationPair, allowCellular: Bool = true) async throws {
        guard supportsPair(pair) else {
            throw BergamotPackError.unsupportedLanguage("\(pair.source)->\(pair.target)")
        }
        for code in BergamotCatalogParser.requiredPacks(source: pair.source, target: pair.target) {
            try Task.checkCancellation()
            try await ensureLanguageInstalled(code, allowCellular: allowCellular)
        }
    }

    /// Cancels any in-flight download for `code`, bumps its monotonic generation token so a stale
    /// download can never resurrect it, and deletes the installed pack directory atomically under
    /// `installLock`.
    func removeLanguage(_ code: String) throws {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        guard canonical != "en", BergamotCatalogParser.supportedPackCodes.contains(canonical) else { return }
        let taskToCancel: Task<Void, Error>? = try installLock.withLock {
            let active = lock.withLock { () -> Task<Void, Error>? in
                languageGenerations[canonical, default: 0] &+= 1
                return inFlightDownloads.removeValue(forKey: canonical)?.task
            }
            let dir = languageDirectory(for: canonical)
            if FileManager.default.fileExists(atPath: dir.path) {
                try FileManager.default.removeItem(at: dir)
            }
            return active
        }
        taskToCancel?.cancel()
    }

    func currentGeneration(for code: String) -> UInt64 {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        return lock.withLock { languageGenerations[canonical] ?? 0 }
    }

    func resolvedURL(relativePath: String) throws -> URL {
        guard !relativePath.contains("://"), !relativePath.contains("//"),
            !relativePath.contains("?"), !relativePath.contains("#"),
            !relativePath.contains(".."), !relativePath.contains("\\")
        else {
            throw BergamotPackError.insecureURL
        }
        let trimmed = relativePath.hasPrefix("/") ? String(relativePath.dropFirst()) : relativePath
        guard !trimmed.isEmpty,
            let url = URL(string: trimmed, relativeTo: baseURL)?.absoluteURL,
            isAllowedURL(url)
        else {
            throw BergamotPackError.insecureURL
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

    /// Commits a prepared staging directory into `finalDir` via atomic `replaceItemAt` (or
    /// `moveItem` on first install) only if `expectedGeneration` still matches the language's
    /// monotonic generation token.
    func commitStagingDirectory(
        _ stagingDir: URL,
        for canonical: String,
        expectedGeneration: UInt64
    ) throws {
        try installLock.withLock {
            try Task.checkCancellation()
            let stillCurrent = lock.withLock {
                languageGenerations[canonical] == expectedGeneration
            }
            guard stillCurrent else {
                throw BergamotPackError.cancelled
            }
            excludeFromBackup(stagingDir)
            let finalDir = languageDirectory(for: canonical)
            let committed = try VerifiedFileDownloader.publishAtomically(from: stagingDir, to: finalDir)
            excludeFromBackup(committed)
        }
    }

    static func sha256File(_ url: URL) throws -> String {
        try VerifiedFileDownloader.sha256File(url, checkCancellation: false).sha256Hex
    }

    private func ensureGenerationCurrent(_ canonical: String, expected: UInt64) throws {
        try Task.checkCancellation()
        let current = lock.withLock { languageGenerations[canonical] == expected }
        guard current else { throw BergamotPackError.cancelled }
    }

    private func performDownloadAndInstall(
        languageCode: String,
        generation: UInt64,
        allowCellular: Bool
    ) async throws {
        let catalog: BergamotCdnCatalog
        do {
            catalog = try await fetchCatalog(allowCellular: allowCellular)
        } catch {
            if let bundled = bundledCatalogCache, !allowLoopbackHTTP {
                catalog = bundled
            } else {
                throw error
            }
        }
        try ensureGenerationCurrent(languageCode, expected: generation)
        guard let spec = catalog.language(for: languageCode) else {
            throw BergamotPackError.unsupportedLanguage(languageCode)
        }

        try ensureStorageRoot()
        let stagingDir = storageRoot.appendingPathComponent(
            ".staging-\(languageCode)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: stagingDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: stagingDir) }

        let enToXxEntries = try await downloadDirection(
            spec.enToXx,
            dirName: "en_to_xx",
            languageCode: languageCode,
            generation: generation,
            allowCellular: allowCellular,
            into: stagingDir
        )
        let xxToEnEntries = try await downloadDirection(
            spec.xxToEn,
            dirName: "xx_to_en",
            languageCode: languageCode,
            generation: generation,
            allowCellular: allowCellular,
            into: stagingDir
        )
        try ensureGenerationCurrent(languageCode, expected: generation)

        let receipt = InstalledReceipt(
            schema: Self.receiptSchema,
            languageCode: languageCode,
            enToXx: enToXxEntries,
            xxToEn: xxToEnEntries
        )
        let receiptData = try JSONEncoder().encode(receipt)
        try receiptData.write(to: stagingDir.appendingPathComponent(".ready-v1.json"), options: .atomic)
        try commitStagingDirectory(stagingDir, for: languageCode, expectedGeneration: generation)
    }

    private func downloadDirection(
        _ spec: BergamotDirectionSpec,
        dirName: String,
        languageCode: String,
        generation: UInt64,
        allowCellular: Bool,
        into stagingDir: URL
    ) async throws -> [InstalledReceipt.FileEntry] {
        let dirURL = stagingDir.appendingPathComponent(dirName, isDirectory: true)
        try FileManager.default.createDirectory(at: dirURL, withIntermediateDirectories: true)
        var entries: [InstalledReceipt.FileEntry] = []
        entries.reserveCapacity(spec.files.count)

        for file in spec.files {
            try ensureGenerationCurrent(languageCode, expected: generation)
            let zstURL = dirURL.appendingPathComponent(".\(file.name).download.zst")
            let rawURL = dirURL.appendingPathComponent(file.name)
            defer { try? FileManager.default.removeItem(at: zstURL) }

            let remoteURL = try resolvedURL(relativePath: file.path)
            do {
                try await downloader.downloadFile(
                    from: remoteURL,
                    to: zstURL,
                    options: .init(
                        accept: "application/octet-stream",
                        maxBytes: file.compressedBytes,
                        expectedBytes: file.compressedBytes,
                        expectedSha256: file.compressedSha256,
                        allowsCellularAccess: allowCellular,
                        acceptedStatusCodes: 200..<201
                    ),
                    beforeCommit: { [weak self] in
                        guard let self else { throw BergamotPackError.cancelled }
                        try self.ensureGenerationCurrent(languageCode, expected: generation)
                    }
                )
            } catch let failure as VerifiedFileDownloader.Failure {
                throw Self.mapError(failure)
            }
            try ensureGenerationCurrent(languageCode, expected: generation)
            let written = try await Task.detached(priority: .userInitiated) {
                try BergamotNative.decompressZstd(
                    from: zstURL.path,
                    to: rawURL.path,
                    maxOutputBytes: UInt64(file.decompressedBytes)
                )
            }.value
            try ensureGenerationCurrent(languageCode, expected: generation)
            guard Int64(written) == file.decompressedBytes else {
                throw BergamotPackError.sizeMismatch(actual: Int64(written), expected: file.decompressedBytes)
            }
            let actualSha = try Self.sha256File(rawURL)
            guard actualSha == file.decompressedSha256.lowercased() else {
                throw BergamotPackError.checksumMismatch
            }
            entries.append(
                .init(
                    fileType: file.fileType,
                    name: file.name,
                    decompressedBytes: file.decompressedBytes,
                    decompressedSha256: file.decompressedSha256.lowercased()
                ))
        }
        return entries
    }

    private func ensureStorageRoot() throws {
        try FileManager.default.createDirectory(at: storageRoot, withIntermediateDirectories: true)
        excludeFromBackup(storageRoot)
    }

    private func excludeFromBackup(_ url: URL) {
        var mutable = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? mutable.setResourceValues(values)
    }

    private func languageDirectory(for canonical: String) -> URL {
        storageRoot.appendingPathComponent(canonical, isDirectory: true)
    }

    private func readReceipt(in dir: URL) -> InstalledReceipt? {
        let url = dir.appendingPathComponent(".ready-v1.json")
        guard let data = try? Data(contentsOf: url),
            let receipt = try? JSONDecoder().decode(InstalledReceipt.self, from: data),
            receipt.schema == Self.receiptSchema
        else { return nil }
        return receipt
    }

    private func verifyReceiptSizes(_ receipt: InstalledReceipt, in dir: URL) -> Bool {
        for (dirName, entries) in [("en_to_xx", receipt.enToXx), ("xx_to_en", receipt.xxToEn)] {
            if entries.isEmpty { return false }
            let sub = dir.appendingPathComponent(dirName, isDirectory: true)
            for entry in entries {
                let path = sub.appendingPathComponent(entry.name).path
                guard let attrs = try? FileManager.default.attributesOfItem(atPath: path),
                    let size = (attrs[.size] as? NSNumber)?.int64Value,
                    size == entry.decompressedBytes
                else { return false }
            }
        }
        return true
    }

    private static func mapError(_ failure: VerifiedFileDownloader.Failure) -> BergamotPackError {
        switch failure {
        case .insecureURL: .insecureURL
        case .insecureRedirect: .insecureRedirect
        case .httpStatus(let code): .httpStatus(code)
        case .sizeExceeded(let actual, _): .sizeExceeded(actual)
        case .sizeMismatch(let actual, let expected): .sizeMismatch(actual: actual, expected: expected)
        case .checksumMismatch: .checksumMismatch
        }
    }
}
