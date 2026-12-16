import CryptoKit
import Foundation
import Observation

enum NeuralVoiceState: Equatable, Sendable {
    case idle
    case downloading(progress: Double)
    case installed
    case failed
}

enum NeuralVoiceStoreError: Error, Equatable, Sendable {
    case unsupportedLanguage(String)
    case storageUnavailable
    case invalidVoiceID(String)
    case nonHTTPSURL
    case nonHTTPSRedirect
    case httpStatus(Int)
    case sizeExceeded(expected: Int64)
    case sizeMismatch(actual: Int64, expected: Int64)
    case checksumMismatch
    case networkUnavailable
}

/// Thread-safe, value-type storage layer for on-device Piper neural voice packs.
/// Packs live under `Application Support/Vipi/speech/neural/<voiceId>/` with iCloud backup disabled.
struct NeuralVoiceStorage: Sendable {
    static let modelFileName = "model.onnx"
    static let configFileName = "model.onnx.json"
    static let markerFileName = "verified.sha256"

    let catalog: NeuralVoiceCatalog
    private let baseDirectoryOverride: URL?

    init(catalog: NeuralVoiceCatalog = .shared, baseDirectory: URL? = nil) {
        self.catalog = catalog
        self.baseDirectoryOverride = baseDirectory
    }

    func rootDirectory() throws -> URL {
        let base: URL
        if let baseDirectoryOverride {
            base = baseDirectoryOverride
        } else if let appSupport = FileManager.default.urls(
            for: .applicationSupportDirectory, in: .userDomainMask
        ).first {
            base = appSupport.appendingPathComponent("Vipi", isDirectory: true)
        } else {
            throw NeuralVoiceStoreError.storageUnavailable
        }
        return
            base
            .appendingPathComponent("speech", isDirectory: true)
            .appendingPathComponent("neural", isDirectory: true)
    }

    func voiceDirectory(for spec: NeuralVoiceSpec) throws -> URL {
        guard !spec.id.isEmpty, !spec.id.contains("/"), !spec.id.contains("\\"), !spec.id.contains("..") else {
            throw NeuralVoiceStoreError.invalidVoiceID(spec.id)
        }
        return try rootDirectory().appendingPathComponent(spec.id, isDirectory: true)
    }

    func ensureVoiceDirectory(for spec: NeuralVoiceSpec) throws -> URL {
        var root = try rootDirectory()
        try createExcludedDirectory(at: &root)
        var voiceDir = try voiceDirectory(for: spec)
        try createExcludedDirectory(at: &voiceDir)
        return voiceDir
    }

    func installedFiles(for language: String) -> (model: URL, config: URL, spec: NeuralVoiceSpec)? {
        guard let spec = catalog.voice(for: language),
            let dir = try? voiceDirectory(for: spec)
        else { return nil }
        let model = dir.appendingPathComponent(Self.modelFileName)
        let config = dir.appendingPathComponent(Self.configFileName)
        let marker = dir.appendingPathComponent(Self.markerFileName)
        guard isRegularFile(model, expectedBytes: spec.onnxBytes),
            isRegularFile(config, expectedBytes: spec.configBytes),
            let saved = try? String(contentsOf: marker, encoding: .utf8)
                .trimmingCharacters(in: .whitespacesAndNewlines),
            saved == spec.verificationMarker
        else { return nil }
        return (model, config, spec)
    }

    func isInstalled(_ language: String) -> Bool {
        installedFiles(for: language) != nil
    }

    func installedLanguages() -> Set<String> {
        var result: Set<String> = []
        for spec in catalog.all {
            let code = LocalLanguageCatalog.canonicalCode(spec.language)
            if isInstalled(code) { result.insert(code) }
        }
        return result
    }

    func verifyFileSHA256(_ url: URL, expectedBytes: Int64, expectedHex: String) throws -> Bool {
        guard isRegularFile(url, expectedBytes: expectedBytes) else { return false }
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        var total: Int64 = 0
        while let chunk = try handle.read(upToCount: 65_536), !chunk.isEmpty {
            try Task.checkCancellation()
            total += Int64(chunk.count)
            if total > expectedBytes { return false }
            hasher.update(data: chunk)
        }
        guard total == expectedBytes else { return false }
        let actual = hasher.finalize().map { String(format: "%02x", $0) }.joined()
        return actual == expectedHex.lowercased()
    }

    func publishVerifiedFile(from tempURL: URL, to targetURL: URL) throws {
        let fm = FileManager.default
        if fm.fileExists(atPath: targetURL.path) {
            _ = try fm.replaceItemAt(targetURL, withItemAt: tempURL)
        } else {
            try fm.moveItem(at: tempURL, to: targetURL)
        }
    }

    func writeVerifiedMarker(for spec: NeuralVoiceSpec, in directory: URL) throws {
        let marker = directory.appendingPathComponent(Self.markerFileName)
        let partial = directory.appendingPathComponent("\(Self.markerFileName).partial-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: partial) }
        try Data((spec.verificationMarker + "\n").utf8).write(to: partial, options: .atomic)
        try publishVerifiedFile(from: partial, to: marker)
    }

    func removeVoice(for spec: NeuralVoiceSpec) throws {
        let dir = try voiceDirectory(for: spec)
        if FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.removeItem(at: dir)
        }
    }

    func sweepOrphanPartialFiles(onlyVoiceID: String? = nil, excludingVoiceIDs: Set<String> = []) {
        let fm = FileManager.default
        guard let root = try? rootDirectory(), fm.fileExists(atPath: root.path) else { return }
        var targetDirs: [URL] = []
        if let onlyVoiceID {
            let dir = root.appendingPathComponent(onlyVoiceID, isDirectory: true)
            if fm.fileExists(atPath: dir.path) {
                targetDirs.append(dir)
            }
        } else {
            let children =
                (try? fm.contentsOfDirectory(
                    at: root,
                    includingPropertiesForKeys: [.isDirectoryKey],
                    options: [])) ?? []
            for url in children {
                guard (try? url.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) == true else { continue }
                if !excludingVoiceIDs.contains(url.lastPathComponent) {
                    targetDirs.append(url)
                }
            }
        }
        for dir in targetDirs {
            guard
                let items = try? fm.contentsOfDirectory(
                    at: dir,
                    includingPropertiesForKeys: [.isRegularFileKey],
                    options: [])
            else { continue }
            for item in items where item.lastPathComponent.contains(".partial-") {
                try? fm.removeItem(at: item)
            }
        }
    }

    private func createExcludedDirectory(at url: inout URL) throws {
        try FileManager.default.createDirectory(
            at: url,
            withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try url.setResourceValues(values)
    }

    private func isRegularFile(_ url: URL, expectedBytes: Int64) -> Bool {
        guard let values = try? url.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey]),
            values.isRegularFile == true,
            let size = values.fileSize
        else { return false }
        return Int64(size) == expectedBytes
    }
}

/// Ownership: Account-independent on-device downloader and SHA-256 verified store for Vipi's Piper
/// neural VITS voice packs (`Application Support/Vipi/speech/neural/<voiceId>/`).
/// Threading: `@MainActor @Observable` UI state coordinated with streaming background verification.
/// Security: Enforces HTTPS-only requests and redirects, streaming SHA-256 + byte-length pinning,
/// atomic promotion, `isExcludedFromBackup = true`, and zero message plaintext network egress.
@MainActor @Observable final class NeuralVoiceStore {
    static let shared = NeuralVoiceStore()

    let storage: NeuralVoiceStorage
    private(set) var states: [String: NeuralVoiceState] = [:]
    private(set) var revision: Int = 0

    @ObservationIgnored private let downloader: VerifiedVoiceDownloader
    @ObservationIgnored private let networkCheck: @Sendable (Bool) async -> Bool
    @ObservationIgnored private let onEvictVoice: @Sendable (String) async -> Void
    @ObservationIgnored private var activeTasks: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private var epochs: [String: UInt64] = [:]
    @ObservationIgnored private var hydratedLanguages: Set<String> = []

    init(
        storage: NeuralVoiceStorage = NeuralVoiceStorage(),
        downloader: VerifiedVoiceDownloader = VerifiedVoiceDownloader(),
        networkCheck: (@Sendable (Bool) async -> Bool)? = nil,
        onEvictVoice: (@Sendable (String) async -> Void)? = nil
    ) {
        self.storage = storage
        self.downloader = downloader
        if let networkCheck {
            self.networkCheck = networkCheck
        } else {
            let monitor = NeuralVoiceNetworkMonitor()
            self.networkCheck = { allowCellular in await monitor.canDownload(allowCellular: allowCellular) }
        }
        self.onEvictVoice = onEvictVoice ?? { voiceID in await NeuralSpeech.shared.evict(voiceID: voiceID) }
        Task.detached(priority: .utility) {
            storage.sweepOrphanPartialFiles()
        }
    }

    func handleMemoryWarning() {
        let storage = self.storage
        var activeVoiceIDs: Set<String> = []
        for languageCode in activeTasks.keys {
            if let id = storage.catalog.voice(for: languageCode)?.id {
                activeVoiceIDs.insert(id)
            }
        }
        let excluded = activeVoiceIDs
        Task.detached(priority: .utility) {
            storage.sweepOrphanPartialFiles(excludingVoiceIDs: excluded)
        }
    }

    /// Returns cached voice state without synchronous disk I/O on the main thread, triggering a
    /// one-shot background hydration pass the first time a language is observed.
    func state(for language: String) -> NeuralVoiceState {
        let code = LocalLanguageCatalog.canonicalCode(language)
        guard storage.catalog.voice(for: code) != nil else { return .idle }
        hydrateIfNeeded(code)
        return states[code] ?? .idle
    }

    func isInstalled(_ language: String) -> Bool {
        storage.isInstalled(language)
    }

    @discardableResult
    func startDownload(language: String, allowCellular: Bool = false) -> Bool {
        let code = LocalLanguageCatalog.canonicalCode(language)
        guard let spec = storage.catalog.voice(for: code) else { return false }
        if states[code] == .installed { return false }
        if activeTasks[code] != nil { return true }

        let epoch = bumpEpoch(for: code)
        hydratedLanguages.insert(code)
        states[code] = .downloading(progress: 0)

        let storage = self.storage
        let downloader = self.downloader
        let networkCheck = self.networkCheck

        let task = Task { @MainActor [weak self] in
            defer {
                if let self, self.epochs[code] == epoch {
                    self.activeTasks.removeValue(forKey: code)
                }
            }
            let alreadyInstalled = await Task.detached(priority: .utility) {
                storage.isInstalled(code)
            }.value
            guard let self, self.epochs[code] == epoch else { return }
            if alreadyInstalled {
                self.states[code] = .installed
                self.revision += 1
                return
            }
            let allowed = await networkCheck(allowCellular)
            guard !Task.isCancelled, self.epochs[code] == epoch else { return }
            guard allowed else {
                self.states[code] = allowCellular ? .failed : .idle
                return
            }
            do {
                try await Self.downloadSpec(
                    spec,
                    storage: storage,
                    downloader: downloader,
                    onProgress: { [weak self] progress in
                        Task { @MainActor [weak self] in
                            guard let self, self.epochs[code] == epoch else { return }
                            self.states[code] = .downloading(progress: progress)
                        }
                    })
                guard !Task.isCancelled, self.epochs[code] == epoch else { return }
                LocalVoice.clearFailedNeuralIdentifiers()
                self.states[code] = .installed
                self.revision += 1
            } catch is CancellationError {
                if self.epochs[code] == epoch {
                    self.states[code] = .idle
                }
            } catch {
                if self.epochs[code] == epoch {
                    self.states[code] = .failed
                }
            }
        }
        activeTasks[code] = task
        return true
    }

    func cancelDownload(language: String) {
        let code = LocalLanguageCatalog.canonicalCode(language)
        _ = bumpEpoch(for: code)
        activeTasks.removeValue(forKey: code)?.cancel()
        if states[code] != .installed {
            states[code] = .idle
        }
    }

    func remove(language: String) async {
        let code = LocalLanguageCatalog.canonicalCode(language)
        guard let spec = storage.catalog.voice(for: code) else { return }
        let epoch = bumpEpoch(for: code)
        let running = activeTasks.removeValue(forKey: code)
        running?.cancel()
        await running?.value

        await onEvictVoice(spec.id)
        LocalVoice.invalidateVoice(identifier: NeuralSpeech.identifier(for: spec))

        let storage = self.storage
        let shouldDelete = self.epochs[code] == epoch
        if shouldDelete {
            await Task.detached(priority: .utility) {
                storage.sweepOrphanPartialFiles(onlyVoiceID: spec.id)
                try? storage.removeVoice(for: spec)
            }.value
        }
        if self.epochs[code] == epoch {
            hydratedLanguages.insert(code)
            states[code] = .idle
            revision += 1
        }
    }

    /// Starts downloading Vipi's curated neural voice pack in the background when not yet installed,
    /// honoring Wi-Fi-only policy (`!path.isExpensive && !path.isConstrained`) unless `allowCellular`.
    func autoDownloadIfNeeded(language: String, allowCellular: Bool = false) async {
        let code = LocalLanguageCatalog.canonicalCode(language)
        guard storage.catalog.voice(for: code) != nil, activeTasks[code] == nil else { return }
        let storage = self.storage
        let installed = await Task.detached(priority: .utility) {
            storage.isInstalled(code)
        }.value
        guard !installed, !Task.isCancelled else { return }
        guard await networkCheck(allowCellular), !Task.isCancelled else { return }
        _ = startDownload(language: code, allowCellular: allowCellular)
    }

    private func hydrateIfNeeded(_ code: String) {
        guard !hydratedLanguages.contains(code), activeTasks[code] == nil else { return }
        hydratedLanguages.insert(code)
        let epoch = epochs[code] ?? 0
        let storage = self.storage
        Task { @MainActor [weak self] in
            let installed = await Task.detached(priority: .utility) {
                storage.isInstalled(code)
            }.value
            guard let self, (self.epochs[code] ?? 0) == epoch, self.activeTasks[code] == nil else { return }
            let resolved: NeuralVoiceState = installed ? .installed : .idle
            let previous = self.states[code]
            self.states[code] = resolved
            if installed && previous != .installed {
                self.revision += 1
            }
        }
    }

    private func bumpEpoch(for code: String) -> UInt64 {
        let next = (epochs[code] ?? 0) &+ 1
        epochs[code] = next
        return next
    }

    nonisolated private static func downloadSpec(
        _ spec: NeuralVoiceSpec,
        storage: NeuralVoiceStorage,
        downloader: VerifiedVoiceDownloader,
        onProgress: @escaping @Sendable (Double) -> Void
    ) async throws {
        guard let configURL = spec.configURL, let onnxURL = spec.onnxURL else {
            throw NeuralVoiceStoreError.nonHTTPSURL
        }
        let voiceDir = try await Task.detached(priority: .utility) {
            let dir = try storage.ensureVoiceDirectory(for: spec)
            storage.sweepOrphanPartialFiles(onlyVoiceID: spec.id)
            return dir
        }.value

        let configTarget = voiceDir.appendingPathComponent(NeuralVoiceStorage.configFileName)
        let modelTarget = voiceDir.appendingPathComponent(NeuralVoiceStorage.modelFileName)

        try await downloadVerifiedFile(
            url: configURL,
            target: configTarget,
            expectedBytes: spec.configBytes,
            expectedSha256: spec.configSha256,
            storage: storage,
            downloader: downloader,
            onBytes: { _ in })

        try await downloadVerifiedFile(
            url: onnxURL,
            target: modelTarget,
            expectedBytes: spec.onnxBytes,
            expectedSha256: spec.onnxSha256,
            storage: storage,
            downloader: downloader,
            onBytes: { received in
                let fraction = min(max(Double(received) / Double(max(1, spec.onnxBytes)), 0), 1)
                onProgress(fraction)
            })

        try Task.checkCancellation()
        try await Task.detached(priority: .utility) {
            try storage.writeVerifiedMarker(for: spec, in: voiceDir)
        }.value
    }

    nonisolated private static func downloadVerifiedFile(
        url: URL,
        target: URL,
        expectedBytes: Int64,
        expectedSha256: String,
        storage: NeuralVoiceStorage,
        downloader: VerifiedVoiceDownloader,
        onBytes: @escaping @Sendable (Int64) -> Void
    ) async throws {
        let alreadyVerified = await Task.detached(priority: .utility) {
            (try? storage.verifyFileSHA256(target, expectedBytes: expectedBytes, expectedHex: expectedSha256)) ?? false
        }.value
        if alreadyVerified {
            onBytes(expectedBytes)
            return
        }
        let tempURL = target.deletingLastPathComponent()
            .appendingPathComponent(".\(target.lastPathComponent).partial-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: tempURL) }

        try await downloader.downloadFile(
            from: url,
            to: tempURL,
            expectedBytes: expectedBytes,
            expectedSha256: expectedSha256,
            onBytes: onBytes)

        try Task.checkCancellation()
        try await Task.detached(priority: .utility) {
            try storage.publishVerifiedFile(from: tempURL, to: target)
        }.value
    }
}
