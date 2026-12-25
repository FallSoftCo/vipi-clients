import Foundation
import Observation
import VipiCore

enum GrammarPackError: Error, Equatable, Sendable {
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

/// Dedicated UNAUTHENTICATED HTTPS downloader & local verified pack store for Vipi's offline
/// 8-language grammar packs (`https://voices.mambovipi.app/grammar-v1/`).
/// Modeled directly on `BergamotPackStore` using `VerifiedFileDownloader` (no `URLSession.shared`
/// and no raw `URLSessionConfiguration` outside allowlist).
@MainActor @Observable final class GrammarPackStore {
    static let shared = GrammarPackStore()

    enum DownloadState: Equatable {
        case idle
        case downloading(Double)
        case verifying
        case installed
        case failed(String)
    }

    private struct InstalledReceipt: Codable {
        let schema: String
        let language: String
        let runtimeData: String
        let bytes: Int64
        let sha256: String
    }

    private static let receiptSchema = "vipi-grammar-installed-1"

    let baseURL: URL
    let storageRoot: URL
    let allowLoopbackHTTP: Bool

    private(set) var states: [String: DownloadState] = [:]
    private(set) var installedLanguages: Set<String> = []

    private let downloader: VerifiedFileDownloader
    private let bundledCatalog: GrammarCatalog?
    private var inFlightTasks: [String: Task<URL, Error>] = [:]
    private var generations: [String: UInt64] = [:]

    init(
        baseURL: URL = URL(string: GrammarCatalogParser.defaultCdnBaseURL)!,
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
            queueLabel: "co.fallsoft.vipi.grammar-cdn",
            requestTimeout: requestTimeout,
            resourceTimeout: max(300, requestTimeout * 10)
        )
        self.bundledCatalog = Self.loadBundledCatalog()
        refreshInstalledLanguages()
    }

    static func defaultStorageRoot() -> URL {
        let appSupport =
            FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return appSupport.appendingPathComponent("VipiGrammar", isDirectory: true)
    }

    private static func loadBundledCatalog() -> GrammarCatalog? {
        guard let url = Bundle.main.url(forResource: "grammar-catalog-v1", withExtension: "json"),
            let data = try? Data(contentsOf: url)
        else { return nil }
        return try? GrammarCatalogParser.parse(data)
    }

    func supports(_ code: String) -> Bool {
        GrammarLanguage.resolve(code) != nil
    }

    func packSpec(for code: String) -> GrammarPackSpec? {
        guard let lang = GrammarLanguage.resolve(code) else { return nil }
        return bundledCatalog?.pack(for: lang.rawValue)
    }

    func gzipSizeMiB(for code: String) -> Double? {
        packSpec(for: code).map { Double($0.gzipBytes) / (1024.0 * 1024.0) }
    }

    func state(for code: String) -> DownloadState {
        guard let lang = GrammarLanguage.resolve(code) else { return .idle }
        if let active = states[lang.rawValue] { return active }
        return isInstalled(lang.rawValue) ? .installed : .idle
    }

    func isInstalled(_ code: String) -> Bool {
        guard let lang = GrammarLanguage.resolve(code) else { return false }
        let dir = languageDirectory(for: lang.rawValue)
        guard let receipt = readReceipt(in: dir), receipt.language == lang.rawValue else { return false }
        let dbURL = dir.appendingPathComponent(receipt.runtimeData)
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: dbURL.path),
            let size = (attrs[.size] as? NSNumber)?.int64Value,
            size == receipt.bytes
        else { return false }
        return true
    }

    func databaseURL(for code: String) -> URL? {
        guard let lang = GrammarLanguage.resolve(code) else { return nil }
        let dir = languageDirectory(for: lang.rawValue)
        guard let receipt = readReceipt(in: dir), receipt.language == lang.rawValue else { return nil }
        let dbURL = dir.appendingPathComponent(receipt.runtimeData)
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: dbURL.path),
            let size = (attrs[.size] as? NSNumber)?.int64Value,
            size == receipt.bytes
        else { return nil }
        return dbURL
    }

    func refreshInstalledLanguages() {
        var found = Set<String>()
        for lang in GrammarLanguage.allCases where isInstalled(lang.rawValue) {
            found.insert(lang.rawValue)
        }
        installedLanguages = found
    }

    func fetchCatalog(allowCellular: Bool = true) async throws -> GrammarCatalog {
        let url = try resolvedURL(relativePath: GrammarCatalogParser.defaultCatalogPath)
        let data: Data
        do {
            data = try await downloader.fetchData(
                from: url,
                options: .init(
                    accept: "application/json",
                    maxBytes: GrammarCatalogParser.maxCatalogBytes,
                    allowsCellularAccess: allowCellular,
                    acceptedStatusCodes: 200..<201
                )
            )
        } catch let failure as VerifiedFileDownloader.Failure {
            throw Self.mapError(failure)
        }
        return try GrammarCatalogParser.parse(data)
    }

    @discardableResult
    func ensurePackInstalled(_ code: String, allowCellular: Bool = true) async throws -> URL {
        guard let lang = GrammarLanguage.resolve(code) else {
            throw GrammarPackError.unsupportedLanguage(code)
        }
        let key = lang.rawValue
        if let existingURL = databaseURL(for: key) {
            states[key] = .installed
            installedLanguages.insert(key)
            return existingURL
        }
        if let existingTask = inFlightTasks[key] {
            return try await existingTask.value
        }
        let gen = (generations[key] ?? 0) &+ 1
        generations[key] = gen
        states[key] = .downloading(0)

        let task = Task<URL, Error> { [weak self] in
            guard let self else { throw GrammarPackError.cancelled }
            defer {
                if self.generations[key] == gen {
                    self.inFlightTasks.removeValue(forKey: key)
                }
            }
            do {
                let installedURL = try await self.performDownloadAndInstall(
                    languageCode: key,
                    generation: gen,
                    allowCellular: allowCellular
                )
                if self.generations[key] == gen {
                    self.states[key] = .installed
                    self.installedLanguages.insert(key)
                }
                return installedURL
            } catch {
                if self.generations[key] == gen {
                    let message = Self.userFacingMessage(for: error)
                    self.states[key] = .failed(message)
                }
                throw error
            }
        }
        inFlightTasks[key] = task
        return try await task.value
    }

    /// Removes one language pack and bumps its generation token so stale downloads cannot resurrect it.
    func removePack(_ code: String) throws {
        guard let lang = GrammarLanguage.resolve(code) else { return }
        let key = lang.rawValue
        generations[key, default: 0] &+= 1
        inFlightTasks.removeValue(forKey: key)?.cancel()
        states[key] = .idle
        installedLanguages.remove(key)
        let dir = languageDirectory(for: key)
        if FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.removeItem(at: dir)
        }
    }

    /// Atomically removes all downloaded grammar packs during full local account erasure.
    func resetForAccountDeletion() {
        for key in GrammarLanguage.allCases.map(\.rawValue) {
            generations[key, default: 0] &+= 1
        }
        let tasks = Array(inFlightTasks.values)
        inFlightTasks.removeAll()
        for task in tasks { task.cancel() }
        states.removeAll()
        installedLanguages.removeAll()
        Task { await GrammarEngine.shared.closeAll() }
        if FileManager.default.fileExists(atPath: storageRoot.path) {
            try? FileManager.default.removeItem(at: storageRoot)
        }
    }

    /// Installs a pack directly from an override spec (used by hardware tests for tamper verification).
    func downloadAndInstall(spec: GrammarPackSpec, allowCellular: Bool = true) async throws -> URL {
        let key = spec.language
        let gen = (generations[key] ?? 0) &+ 1
        generations[key] = gen
        return try await installFromSpec(spec, languageCode: key, generation: gen, allowCellular: allowCellular)
    }

    private func performDownloadAndInstall(
        languageCode: String,
        generation: UInt64,
        allowCellular: Bool
    ) async throws -> URL {
        let catalog: GrammarCatalog
        do {
            catalog = try await fetchCatalog(allowCellular: allowCellular)
        } catch {
            if let bundled = bundledCatalog, !allowLoopbackHTTP {
                catalog = bundled
            } else {
                throw error
            }
        }
        try ensureGenerationCurrent(languageCode, expected: generation)
        guard let spec = catalog.pack(for: languageCode) else {
            throw GrammarPackError.unsupportedLanguage(languageCode)
        }
        return try await installFromSpec(
            spec, languageCode: languageCode, generation: generation, allowCellular: allowCellular)
    }

    private func installFromSpec(
        _ spec: GrammarPackSpec,
        languageCode: String,
        generation: UInt64,
        allowCellular: Bool
    ) async throws -> URL {
        try ensureStorageRoot()
        let stagingDir = storageRoot.appendingPathComponent(
            ".staging-\(languageCode)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: stagingDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: stagingDir) }

        let gzURL = stagingDir.appendingPathComponent(".\(spec.runtimeData).download.gz")
        let rawURL = stagingDir.appendingPathComponent(spec.runtimeData)
        defer { try? FileManager.default.removeItem(at: gzURL) }

        let remoteURL = try resolvedURL(relativePath: spec.path)
        let expectedGzip = spec.gzipBytes
        do {
            try await downloader.downloadFile(
                from: remoteURL,
                to: gzURL,
                options: .init(
                    accept: "application/octet-stream",
                    maxBytes: spec.gzipBytes,
                    expectedBytes: spec.gzipBytes,
                    expectedSha256: spec.gzipSha256,
                    allowsCellularAccess: allowCellular,
                    acceptedStatusCodes: 200..<201,
                    onProgress: { [weak self] received in
                        let frac = min(1.0, max(0.0, Double(received) / Double(max(1, expectedGzip))))
                        Task { @MainActor [weak self] in
                            guard let self, self.generations[languageCode] == generation else { return }
                            self.states[languageCode] = .downloading(frac)
                        }
                    }
                )
            )
        } catch let failure as VerifiedFileDownloader.Failure {
            throw Self.mapError(failure)
        }

        try ensureGenerationCurrent(languageCode, expected: generation)
        states[languageCode] = .verifying

        let expectedRawBytes = spec.bytes
        let expectedRawSha = spec.sha256.lowercased()
        let actualRawSha = try await Task.detached(priority: .userInitiated) {
            let written = try GrammarGzip.decompressFile(
                from: gzURL,
                to: rawURL,
                maxOutputBytes: expectedRawBytes
            )
            guard written == expectedRawBytes else {
                throw GrammarPackError.sizeMismatch(actual: written, expected: expectedRawBytes)
            }
            return try VerifiedFileDownloader.sha256File(rawURL, checkCancellation: true).sha256Hex
        }.value

        try ensureGenerationCurrent(languageCode, expected: generation)
        guard actualRawSha == expectedRawSha else {
            throw GrammarPackError.checksumMismatch
        }

        let receipt = InstalledReceipt(
            schema: Self.receiptSchema,
            language: languageCode,
            runtimeData: spec.runtimeData,
            bytes: spec.bytes,
            sha256: expectedRawSha
        )
        let receiptURL = stagingDir.appendingPathComponent(".ready-v1.json")
        try JSONEncoder().encode(receipt).write(to: receiptURL, options: .atomic)
        applyProtectionAndExcludeBackup(stagingDir)
        applyProtectionAndExcludeBackup(rawURL)
        applyProtectionAndExcludeBackup(receiptURL)

        let finalDir = languageDirectory(for: languageCode)
        let committed = try VerifiedFileDownloader.publishAtomically(from: stagingDir, to: finalDir)
        applyProtectionAndExcludeBackup(committed)
        return committed.appendingPathComponent(spec.runtimeData)
    }

    private func resolvedURL(relativePath: String) throws -> URL {
        guard !relativePath.contains("://"), !relativePath.contains("//"),
            !relativePath.contains("?"), !relativePath.contains("#"),
            !relativePath.contains(".."), !relativePath.contains("\\")
        else { throw GrammarPackError.insecureURL }
        let trimmed = relativePath.hasPrefix("/") ? String(relativePath.dropFirst()) : relativePath
        guard !trimmed.isEmpty,
            let url = URL(string: trimmed, relativeTo: baseURL)?.absoluteURL,
            VerifiedFileDownloader.isAllowedURL(url, allowedOrigin: baseURL, allowLoopbackHTTP: allowLoopbackHTTP)
        else { throw GrammarPackError.insecureURL }
        return url
    }

    private func ensureGenerationCurrent(_ key: String, expected: UInt64) throws {
        try Task.checkCancellation()
        guard generations[key] == expected else { throw GrammarPackError.cancelled }
    }

    private func ensureStorageRoot() throws {
        try FileManager.default.createDirectory(at: storageRoot, withIntermediateDirectories: true)
        applyProtectionAndExcludeBackup(storageRoot)
    }

    private func applyProtectionAndExcludeBackup(_ url: URL) {
        var mutable = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? mutable.setResourceValues(values)
        try? FileManager.default.setAttributes(
            [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
            ofItemAtPath: url.path
        )
    }

    private func languageDirectory(for key: String) -> URL {
        storageRoot.appendingPathComponent(key, isDirectory: true)
    }

    private func readReceipt(in dir: URL) -> InstalledReceipt? {
        let url = dir.appendingPathComponent(".ready-v1.json")
        guard let data = try? Data(contentsOf: url),
            let receipt = try? JSONDecoder().decode(InstalledReceipt.self, from: data),
            receipt.schema == Self.receiptSchema
        else { return nil }
        return receipt
    }

    private static func mapError(_ failure: VerifiedFileDownloader.Failure) -> GrammarPackError {
        switch failure {
        case .insecureURL: .insecureURL
        case .insecureRedirect: .insecureRedirect
        case .httpStatus(let code): .httpStatus(code)
        case .sizeExceeded(let actual, _): .sizeExceeded(actual)
        case .sizeMismatch(let actual, let expected): .sizeMismatch(actual: actual, expected: expected)
        case .checksumMismatch: .checksumMismatch
        }
    }

    private static func userFacingMessage(for error: Error) -> String {
        if let packError = error as? GrammarPackError, packError == .checksumMismatch {
            return String(localized: "Grammar pack verification failed. Please try again.")
        }
        return String(localized: "Couldn’t download the grammar pack. Check your connection and try again.")
    }
}
