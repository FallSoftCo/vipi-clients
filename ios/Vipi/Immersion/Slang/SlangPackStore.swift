import Darwin
import Foundation
import Observation
import VipiCore

enum SlangPackError: Error, Equatable, Sendable {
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

/// Dedicated UNAUTHENTICATED HTTPS downloader & verified pack store for Vipi's on-device
/// `VSL1` slang/idiom binary packs (`https://voices.mambovipi.app/slang-v1/`).
/// Security: Strictly enforces bundled SHA-256 / byte-length pins from `slang-catalog-v1.json`,
/// refuses all HTTP redirects (`redirectPolicy: .disallow`), validates `Vsl1PackReader` IEEE CRC32
/// before publishing atomically into the shared App Group (`group.co.fallsoft.vipi.notifications`),
/// and marks all stored files excluded from backup.
@MainActor @Observable final class SlangPackStore {
    static let shared = SlangPackStore()

    private final class BundleToken {}

    private struct InstalledReceipt: Codable {
        let schema: String
        let lang: String
        let rawBytes: Int64
        let rawSha256: String
    }

    private static let receiptSchema = "vipi-slang-installed-1"

    let baseURL: URL
    let storageRoot: URL
    let allowLoopbackHTTP: Bool
    nonisolated let lookupProvider: SlangPackLookupProvider

    private(set) var installedLanguages: Set<String> = []

    private let downloader: VerifiedFileDownloader
    private let bundledCatalog: SlangCatalog?
    private var inFlightTasks: [String: Task<URL, Error>] = [:]
    private var prefetchTasks: [UUID: Task<Void, Never>] = [:]
    private var generations: [String: UInt64] = [:]
    private var resetEpoch: UInt64 = 0

    var redirectPolicy: VerifiedFileDownloader.RedirectPolicy {
        downloader.redirectPolicy
    }

    init(
        baseURL: URL = URL(string: SlangCatalogParser.defaultCdnBaseURL)!,
        storageRoot: URL? = nil,
        allowLoopbackHTTP: Bool = false,
        requestTimeout: TimeInterval = 20,
        bundledCatalogOverride: SlangCatalog? = nil,
        lookupProvider: SlangPackLookupProvider? = nil
    ) {
        let resolvedRoot = storageRoot ?? SlangPackLookupProvider.defaultAppGroupStorageRoot()
        self.baseURL = baseURL
        self.storageRoot = resolvedRoot
        self.allowLoopbackHTTP = allowLoopbackHTTP
        self.lookupProvider =
            lookupProvider
            ?? (storageRoot == nil ? .shared : SlangPackLookupProvider(storageRoot: resolvedRoot, maxCachedPacks: 6))
        self.downloader = VerifiedFileDownloader(
            allowedOrigin: baseURL,
            allowLoopbackHTTP: allowLoopbackHTTP,
            redirectPolicy: .disallow,
            queueLabel: "co.fallsoft.vipi.slang-cdn",
            requestTimeout: requestTimeout,
            resourceTimeout: max(120, requestTimeout * 6)
        )
        self.bundledCatalog = bundledCatalogOverride ?? Self.loadBundledCatalog()
        refreshInstalledLanguages()
    }

    static func loadBundledCatalog() -> SlangCatalog? {
        let candidates = [Bundle.main, Bundle(for: BundleToken.self)]
        for bundle in candidates {
            if let url = bundle.url(forResource: "slang-catalog-v1", withExtension: "json"),
                let data = try? Data(contentsOf: url),
                let parsed = SlangCatalogParser.parseOrNil(data)
            {
                return parsed
            }
        }
        return nil
    }

    /// Hot-path zero-actor-hop `mmap`'d reader lookup (returns `nil` if not yet installed).
    nonisolated func reader(for language: String) -> Vsl1PackReader? {
        lookupProvider.reader(for: language)
    }

    /// Hot-path zero-actor-hop sorted list of canonical installed `.vsl1` pack language codes.
    nonisolated func installedPackLanguages() -> [String] {
        lookupProvider.installedLanguages()
    }

    func packSpec(for code: String) -> SlangPackSpec? {
        bundledCatalog?.pack(for: code)
    }

    func isInstalled(_ code: String) -> Bool {
        let key = SlangTranslationAugmenter.canonicalLanguage(code)
        guard !key.isEmpty else { return false }
        let fileURL = packURL(for: key)
        guard let receipt = readReceipt(for: key), receipt.lang == key else { return false }
        if let pinned = bundledCatalog?.pack(for: key) {
            guard receipt.rawBytes == pinned.rawBytes,
                receipt.rawSha256.lowercased() == pinned.rawSha256.lowercased()
            else { return false }
        }
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: fileURL.path),
            let size = (attrs[.size] as? NSNumber)?.int64Value,
            size == receipt.rawBytes
        else { return false }
        return true
    }

    func refreshInstalledLanguages() {
        var found = Set<String>()
        if let packs = bundledCatalog?.packs {
            for spec in packs where isInstalled(spec.lang) {
                found.insert(spec.lang)
            }
        }
        installedLanguages = found
    }

    /// Fire-and-forget best-effort prefetch used by language preparation & switch coordinators.
    /// Completely fail-open: never throws, never blocks, and is a no-op when catalog is empty.
    func prefetchBestEffort(languages: [String], allowCellular: Bool) {
        guard let catalog = bundledCatalog, !catalog.packs.isEmpty else { return }
        var seen = Set<String>()
        let targets = languages.compactMap { raw -> String? in
            let key = SlangTranslationAugmenter.canonicalLanguage(raw)
            guard !key.isEmpty, seen.insert(key).inserted, catalog.pack(for: key) != nil,
                !installedLanguages.contains(key)
            else {
                return nil
            }
            return key
        }
        guard !targets.isEmpty else { return }
        let epoch = resetEpoch
        let id = UUID()
        let task = Task { @MainActor [weak self] in
            guard let self else { return }
            defer { self.prefetchTasks.removeValue(forKey: id) }
            for lang in targets {
                guard !Task.isCancelled, self.resetEpoch == epoch else { break }
                guard !self.installedLanguages.contains(lang), !self.isInstalled(lang) else { continue }
                do {
                    _ = try await self.ensureInstalled(language: lang, allowCellular: allowCellular)
                } catch is CancellationError {
                    break
                } catch SlangPackError.cancelled {
                    break
                } catch {
                    // Best-effort only: never disrupt chat or language preparation.
                    continue
                }
            }
        }
        prefetchTasks[id] = task
    }

    @discardableResult
    func ensureInstalled(language code: String, allowCellular: Bool = true) async throws -> URL {
        let key = SlangTranslationAugmenter.canonicalLanguage(code)
        guard let catalog = bundledCatalog, let spec = catalog.pack(for: key) else {
            throw SlangPackError.unsupportedLanguage(code)
        }
        let targetURL = packURL(for: key)
        if isInstalled(key) {
            installedLanguages.insert(key)
            return targetURL
        }
        if let existingTask = inFlightTasks[key] {
            return try await existingTask.value
        }
        let gen = (generations[key] ?? 0) &+ 1
        generations[key] = gen
        let epoch = resetEpoch

        let task = Task<URL, Error> { [weak self] in
            guard let self else { throw SlangPackError.cancelled }
            defer {
                if self.resetEpoch == epoch && self.generations[key] == gen {
                    self.inFlightTasks.removeValue(forKey: key)
                }
            }
            let installedURL = try await self.installFromSpec(
                spec, languageCode: key, generation: gen, resetEpoch: epoch, allowCellular: allowCellular)
            if self.resetEpoch == epoch && self.generations[key] == gen {
                self.installedLanguages.insert(key)
            }
            return installedURL
        }
        inFlightTasks[key] = task
        return try await task.value
    }

    /// Cancels all in-flight downloads, clears `mmap` caches, and deletes all installed `.vsl1` packs.
    func deleteAllInstalledPacks() {
        resetEpoch &+= 1
        let prefetches = Array(prefetchTasks.values)
        prefetchTasks.removeAll()
        for task in prefetches { task.cancel() }
        for key in Array(generations.keys) {
            generations[key, default: 0] &+= 1
        }
        for key in Array(inFlightTasks.keys) {
            generations[key, default: 0] &+= 1
        }
        let tasks = Array(inFlightTasks.values)
        inFlightTasks.removeAll()
        for task in tasks { task.cancel() }
        installedLanguages.removeAll()
        lookupProvider.clearCache()
        if FileManager.default.fileExists(atPath: storageRoot.path) {
            try? FileManager.default.removeItem(at: storageRoot)
        }
    }

    func resetForAccountDeletion() {
        deleteAllInstalledPacks()
    }

    private func installFromSpec(
        _ spec: SlangPackSpec,
        languageCode: String,
        generation: UInt64,
        resetEpoch expectedResetEpoch: UInt64,
        allowCellular: Bool
    ) async throws -> URL {
        try ensureStorageRoot()
        let stagingID = UUID().uuidString
        let gzURL = storageRoot.appendingPathComponent(".\(languageCode)-\(stagingID).gz.tmp")
        let rawTmpURL = storageRoot.appendingPathComponent(".\(languageCode)-\(stagingID).vsl1.tmp")
        defer {
            try? FileManager.default.removeItem(at: gzURL)
            try? FileManager.default.removeItem(at: rawTmpURL)
        }

        let remoteURL = try resolvedURL(relativePath: spec.remotePath)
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
                    acceptedStatusCodes: 200..<201
                )
            )
        } catch let failure as VerifiedFileDownloader.Failure {
            throw Self.mapError(failure)
        }

        try ensureGenerationCurrent(languageCode, expected: generation, resetEpoch: expectedResetEpoch)

        let expectedRawBytes = spec.rawBytes
        let expectedRawSha = spec.rawSha256.lowercased()
        let decompressTask = Task.detached(priority: .utility) {
            try Task.checkCancellation()
            let written = try GrammarGzip.decompressFile(
                from: gzURL,
                to: rawTmpURL,
                maxOutputBytes: expectedRawBytes
            )
            try Task.checkCancellation()
            guard written == expectedRawBytes else {
                throw SlangPackError.sizeMismatch(actual: written, expected: expectedRawBytes)
            }
            let actualSha = try VerifiedFileDownloader.sha256File(rawTmpURL, checkCancellation: true).sha256Hex
            guard actualSha == expectedRawSha else {
                throw SlangPackError.checksumMismatch
            }
            try Task.checkCancellation()
            let rawData = try Data(contentsOf: rawTmpURL, options: .mappedIfSafe)
            let reader = try Vsl1PackReader(data: rawData)
            guard reader.lang == languageCode else {
                throw SlangPackError.invalidPack("Pack language mismatch: \(reader.lang) != \(languageCode)")
            }
        }
        try await withTaskCancellationHandler {
            try await decompressTask.value
        } onCancel: {
            decompressTask.cancel()
        }

        try ensureGenerationCurrent(languageCode, expected: generation, resetEpoch: expectedResetEpoch)
        applyProtectionAndExcludeBackup(rawTmpURL)

        let finalURL = packURL(for: languageCode)
        try ensureGenerationCurrent(languageCode, expected: generation, resetEpoch: expectedResetEpoch)
        if rename(rawTmpURL.path, finalURL.path) != 0 {
            throw SlangPackError.invalidPack("Atomic publish rename failed (\(errno))")
        }
        lookupProvider.invalidate(languageCode)
        applyProtectionAndExcludeBackup(finalURL)

        let receipt = InstalledReceipt(
            schema: Self.receiptSchema,
            lang: languageCode,
            rawBytes: spec.rawBytes,
            rawSha256: expectedRawSha
        )
        let receiptURL = receiptURL(for: languageCode)
        try ensureGenerationCurrent(languageCode, expected: generation, resetEpoch: expectedResetEpoch)
        try JSONEncoder().encode(receipt).write(
            to: receiptURL,
            options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
        )
        applyProtectionAndExcludeBackup(receiptURL)
        return finalURL
    }

    private func resolvedURL(relativePath: String) throws -> URL {
        guard !relativePath.contains("://"), !relativePath.contains("//"),
            !relativePath.contains("?"), !relativePath.contains("#"),
            !relativePath.contains(".."), !relativePath.contains("\\")
        else { throw SlangPackError.insecureURL }
        let trimmed = relativePath.hasPrefix("/") ? String(relativePath.dropFirst()) : relativePath
        guard !trimmed.isEmpty,
            let url = URL(string: trimmed, relativeTo: baseURL)?.absoluteURL,
            VerifiedFileDownloader.isAllowedURL(url, allowedOrigin: baseURL, allowLoopbackHTTP: allowLoopbackHTTP)
        else { throw SlangPackError.insecureURL }
        return url
    }

    private func ensureGenerationCurrent(
        _ key: String,
        expected: UInt64,
        resetEpoch expectedResetEpoch: UInt64
    ) throws {
        try Task.checkCancellation()
        guard resetEpoch == expectedResetEpoch, generations[key] == expected else {
            throw SlangPackError.cancelled
        }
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

    private func packURL(for key: String) -> URL {
        storageRoot.appendingPathComponent("\(key).vsl1", isDirectory: false)
    }

    private func receiptURL(for key: String) -> URL {
        storageRoot.appendingPathComponent(".ready-\(key).json", isDirectory: false)
    }

    private func readReceipt(for key: String) -> InstalledReceipt? {
        guard let data = try? Data(contentsOf: receiptURL(for: key)),
            let receipt = try? JSONDecoder().decode(InstalledReceipt.self, from: data),
            receipt.schema == Self.receiptSchema
        else { return nil }
        return receipt
    }

    private static func mapError(_ failure: VerifiedFileDownloader.Failure) -> SlangPackError {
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
