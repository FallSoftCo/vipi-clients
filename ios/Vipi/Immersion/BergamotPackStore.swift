import CryptoKit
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
/// Threading: `@unchecked Sendable` with lock-protected streaming transfers and actor-serialized
/// per-language downloads so concurrent callers share one download.
/// Security: Strictly HTTPS-only (loopback HTTP allowed only when `allowLoopbackHTTP == true`),
/// refuses cross-origin/protocol-downgrade redirects, verifies compressed SHA-256 while streaming,
/// bounds Zstandard decompression to prevent zip bombs, verifies decompressed SHA-256, excludes
/// model directories from iCloud backups (`isExcludedFromBackup = true`), and swaps atomically.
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

    private final class DelegateProxy: NSObject, URLSessionDataDelegate, @unchecked Sendable {
        weak var owner: BergamotPackStore?
        init(owner: BergamotPackStore) {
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
        let maxBytes: Int64
        let expectedBytes: Int64?
        let expectedSha256: String?
        let destinationFile: URL?
        var buffer = Data()
        var fileHandle: FileHandle?
        var hasher = SHA256()
        var receivedBytes: Int64 = 0
        var failure: Error?
        var continuation: OnceThrowingContinuation<Data>?

        init(
            maxBytes: Int64,
            expectedBytes: Int64?,
            expectedSha256: String?,
            destinationFile: URL?,
            continuation: OnceThrowingContinuation<Data>
        ) {
            self.maxBytes = maxBytes
            self.expectedBytes = expectedBytes
            self.expectedSha256 = expectedSha256?.lowercased()
            self.destinationFile = destinationFile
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

    private static let receiptSchema = "vipi-bergamot-installed-1"

    let baseURL: URL
    let storageRoot: URL
    let allowLoopbackHTTP: Bool

    private let lock = NSLock()
    private var transfers: [Int: StreamTransfer] = [:]
    private var inFlightDownloads: [String: Task<Void, Error>] = [:]
    private let delegateQueue: OperationQueue
    private var sessionStorage: URLSession?
    private let requestTimeout: TimeInterval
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
        self.requestTimeout = requestTimeout
        let queue = OperationQueue()
        queue.name = "co.fallsoft.vipi.bergamot-cdn"
        queue.maxConcurrentOperationCount = 1
        self.delegateQueue = queue
        self.bundledCatalogCache = Self.loadBundledCatalog()
    }

    deinit {
        sessionStorage?.invalidateAndCancel()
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

    func fetchCatalog() async throws -> BergamotCdnCatalog {
        let url = try resolvedURL(relativePath: "\(BergamotCatalogParser.defaultCdnPrefix)/catalog-v1.json")
        let data = try await fetchData(
            from: url,
            accept: "application/json",
            maxBytes: BergamotCatalogParser.maxCatalogBytes,
            expectedBytes: nil,
            expectedSha256: nil,
            destinationFile: nil
        )
        return try BergamotCatalogParser.parse(data, allowLoopbackHTTP: allowLoopbackHTTP)
    }

    func ensureLanguageInstalled(_ code: String) async throws {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        if canonical == "en" { return }
        guard BergamotCatalogParser.supportedPackCodes.contains(canonical) else {
            throw BergamotPackError.unsupportedLanguage(canonical)
        }
        if isInstalled(canonical) { return }

        let task: Task<Void, Error> = lock.withLock {
            if let existing = inFlightDownloads[canonical] {
                return existing
            }
            let created = Task { [weak self] in
                guard let self else { throw BergamotPackError.cancelled }
                defer {
                    self.lock.withLock { _ = self.inFlightDownloads.removeValue(forKey: canonical) }
                }
                try await self.performDownloadAndInstall(languageCode: canonical)
            }
            inFlightDownloads[canonical] = created
            return created
        }
        try await task.value
    }

    func ensurePairInstalled(_ pair: TranslationPair) async throws {
        guard supportsPair(pair) else {
            throw BergamotPackError.unsupportedLanguage("\(pair.source)->\(pair.target)")
        }
        for code in BergamotCatalogParser.requiredPacks(source: pair.source, target: pair.target) {
            try Task.checkCancellation()
            try await ensureLanguageInstalled(code)
        }
    }

    func removeLanguage(_ code: String) throws {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        guard canonical != "en", BergamotCatalogParser.supportedPackCodes.contains(canonical) else { return }
        let dir = languageDirectory(for: canonical)
        if FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.removeItem(at: dir)
        }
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
        guard let scheme = url.scheme?.lowercased(),
            let host = url.host?.lowercased(), !host.isEmpty,
            let baseHost = baseURL.host?.lowercased(), !baseHost.isEmpty,
            host == baseHost,
            effectivePort(for: url) == effectivePort(for: baseURL),
            url.user == nil, url.password == nil
        else { return false }
        if scheme == "https" { return true }
        if allowLoopbackHTTP && scheme == "http" {
            return host == "127.0.0.1" || host == "localhost" || host == "::1"
        }
        return false
    }

    private func performDownloadAndInstall(languageCode: String) async throws {
        let catalog: BergamotCdnCatalog
        do {
            catalog = try await fetchCatalog()
        } catch {
            if let bundled = bundledCatalogCache, !allowLoopbackHTTP {
                catalog = bundled
            } else {
                throw error
            }
        }
        guard let spec = catalog.language(for: languageCode) else {
            throw BergamotPackError.unsupportedLanguage(languageCode)
        }

        try ensureStorageRoot()
        let stagingDir = storageRoot.appendingPathComponent(
            ".staging-\(languageCode)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: stagingDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: stagingDir) }

        let enToXxEntries = try await downloadDirection(
            spec.enToXx, dirName: "en_to_xx", into: stagingDir)
        let xxToEnEntries = try await downloadDirection(
            spec.xxToEn, dirName: "xx_to_en", into: stagingDir)

        let receipt = InstalledReceipt(
            schema: Self.receiptSchema,
            languageCode: languageCode,
            enToXx: enToXxEntries,
            xxToEn: xxToEnEntries
        )
        let receiptData = try JSONEncoder().encode(receipt)
        try receiptData.write(to: stagingDir.appendingPathComponent(".ready-v1.json"), options: .atomic)
        excludeFromBackup(stagingDir)

        let finalDir = languageDirectory(for: languageCode)
        if FileManager.default.fileExists(atPath: finalDir.path) {
            try FileManager.default.removeItem(at: finalDir)
        }
        try FileManager.default.moveItem(at: stagingDir, to: finalDir)
        excludeFromBackup(finalDir)
    }

    private func downloadDirection(
        _ spec: BergamotDirectionSpec,
        dirName: String,
        into stagingDir: URL
    ) async throws -> [InstalledReceipt.FileEntry] {
        let dirURL = stagingDir.appendingPathComponent(dirName, isDirectory: true)
        try FileManager.default.createDirectory(at: dirURL, withIntermediateDirectories: true)
        var entries: [InstalledReceipt.FileEntry] = []
        entries.reserveCapacity(spec.files.count)

        for file in spec.files {
            try Task.checkCancellation()
            let zstURL = dirURL.appendingPathComponent(".\(file.name).download.zst")
            let rawURL = dirURL.appendingPathComponent(file.name)
            defer { try? FileManager.default.removeItem(at: zstURL) }

            let remoteURL = try resolvedURL(relativePath: file.path)
            _ = try await fetchData(
                from: remoteURL,
                accept: "application/octet-stream",
                maxBytes: file.compressedBytes,
                expectedBytes: file.compressedBytes,
                expectedSha256: file.compressedSha256,
                destinationFile: zstURL
            )
            let written = try await Task.detached(priority: .userInitiated) {
                try BergamotNative.decompressZstd(
                    from: zstURL.path,
                    to: rawURL.path,
                    maxOutputBytes: UInt64(file.decompressedBytes)
                )
            }.value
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

    static func sha256File(_ url: URL) throws -> String {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        while true {
            let chunk = try handle.read(upToCount: 1_048_576) ?? Data()
            if chunk.isEmpty { break }
            hasher.update(data: chunk)
        }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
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
        lock.withLock {
            if let existing = sessionStorage { return existing }
            let config = URLSessionConfiguration.ephemeral
            config.urlCache = nil
            config.httpCookieStorage = nil
            config.httpShouldSetCookies = false
            config.httpAdditionalHeaders = nil
            config.timeoutIntervalForRequest = requestTimeout
            config.timeoutIntervalForResource = max(600, requestTimeout * 10)
            config.waitsForConnectivity = false
            let created = URLSession(
                configuration: config, delegate: DelegateProxy(owner: self), delegateQueue: delegateQueue)
            sessionStorage = created
            return created
        }
    }

    private func fetchData(
        from url: URL,
        accept: String,
        maxBytes: Int64,
        expectedBytes: Int64?,
        expectedSha256: String?,
        destinationFile: URL?
    ) async throws -> Data {
        guard isAllowedURL(url) else { throw BergamotPackError.insecureURL }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue(accept, forHTTPHeaderField: "Accept")
        request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")

        let taskBox = TaskBox()
        let session = activeSession()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let once = OnceThrowingContinuation(continuation)
                let dataTask = session.dataTask(with: request)
                let transfer = StreamTransfer(
                    maxBytes: maxBytes,
                    expectedBytes: expectedBytes,
                    expectedSha256: expectedSha256,
                    destinationFile: destinationFile,
                    continuation: once
                )
                lock.withLock { transfers[dataTask.taskIdentifier] = transfer }
                taskBox.set(dataTask)
                if Task.isCancelled {
                    lock.withLock { _ = transfers.removeValue(forKey: dataTask.taskIdentifier) }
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

    private func handleRedirect(
        task: URLSessionTask,
        newRequest: URLRequest,
        completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        guard let nextURL = newRequest.url, isAllowedURL(nextURL) else {
            lock.withLock {
                if let transfer = transfers[task.taskIdentifier], transfer.failure == nil {
                    transfer.failure = BergamotPackError.insecureRedirect
                }
            }
            task.cancel()
            completionHandler(nil)
            return
        }
        var sanitized = URLRequest(url: nextURL)
        sanitized.httpMethod = "GET"
        sanitized.cachePolicy = .reloadIgnoringLocalCacheData
        sanitized.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        completionHandler(sanitized)
    }

    private func handleResponse(
        dataTask: URLSessionDataTask,
        response: URLResponse,
        completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
    ) {
        guard let transfer = lock.withLock({ transfers[dataTask.taskIdentifier] }) else {
            completionHandler(.cancel)
            return
        }
        guard let http = response as? HTTPURLResponse else {
            transfer.failure = BergamotPackError.httpStatus(0)
            completionHandler(.cancel)
            return
        }
        guard http.statusCode == 200 else {
            transfer.failure = BergamotPackError.httpStatus(http.statusCode)
            completionHandler(.cancel)
            return
        }
        let announced = http.expectedContentLength
        if announced > transfer.maxBytes {
            transfer.failure = BergamotPackError.sizeExceeded(announced)
            completionHandler(.cancel)
            return
        }
        if let expectedBytes = transfer.expectedBytes, announced >= 0, announced != expectedBytes {
            transfer.failure = BergamotPackError.sizeMismatch(actual: announced, expected: expectedBytes)
            completionHandler(.cancel)
            return
        }
        if let dest = transfer.destinationFile {
            do {
                try FileManager.default.createDirectory(
                    at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
                FileManager.default.createFile(atPath: dest.path, contents: nil)
                transfer.fileHandle = try FileHandle(forWritingTo: dest)
            } catch {
                transfer.failure = error
                completionHandler(.cancel)
                return
            }
        }
        completionHandler(.allow)
    }

    private func handleData(dataTask: URLSessionDataTask, data: Data) {
        guard let transfer = lock.withLock({ transfers[dataTask.taskIdentifier] }),
            transfer.failure == nil
        else {
            dataTask.cancel()
            return
        }
        let nextTotal = transfer.receivedBytes + Int64(data.count)
        if nextTotal > transfer.maxBytes {
            transfer.failure = BergamotPackError.sizeExceeded(nextTotal)
            dataTask.cancel()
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
                dataTask.cancel()
            }
        } else {
            transfer.buffer.append(data)
        }
    }

    private func handleComplete(task: URLSessionTask, error: Error?) {
        guard let transfer = lock.withLock({ transfers.removeValue(forKey: task.taskIdentifier) }) else { return }
        if let handle = transfer.fileHandle {
            try? handle.close()
            transfer.fileHandle = nil
        }
        guard let continuation = transfer.continuation else { return }
        transfer.continuation = nil

        if let explicit = transfer.failure {
            if let dest = transfer.destinationFile { try? FileManager.default.removeItem(at: dest) }
            continuation.resume(throwing: explicit)
            return
        }
        if let error {
            if let dest = transfer.destinationFile { try? FileManager.default.removeItem(at: dest) }
            if let urlError = error as? URLError, urlError.code == .cancelled {
                continuation.resume(throwing: CancellationError())
            } else {
                continuation.resume(throwing: error)
            }
            return
        }
        if let expected = transfer.expectedBytes, transfer.receivedBytes != expected {
            if let dest = transfer.destinationFile { try? FileManager.default.removeItem(at: dest) }
            continuation.resume(
                throwing: BergamotPackError.sizeMismatch(actual: transfer.receivedBytes, expected: expected))
            return
        }
        if let expectedSha = transfer.expectedSha256 {
            let actual = transfer.hasher.finalize().map { String(format: "%02x", $0) }.joined()
            guard actual == expectedSha else {
                if let dest = transfer.destinationFile { try? FileManager.default.removeItem(at: dest) }
                continuation.resume(throwing: BergamotPackError.checksumMismatch)
                return
            }
        }
        continuation.resume(returning: transfer.buffer)
    }
}
