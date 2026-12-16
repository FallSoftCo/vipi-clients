import CoreML
import CryptoKit
import Foundation
import VipiCore

/// Ownership: Manages bundled SigLIP2 FP16 hierarchical word packs and on-device CoreML
/// vision pack storage (`Application Support/vision/dfine-siglip2-v1/`) with SHA-256
/// integrity verification, atomic installation, and cache eviction.
/// Threading: Synchronized via `NSLock` (`@unchecked Sendable`).
/// Security: Excludes local model artifacts from iCloud backup (`isExcludedFromBackup`),
/// verifies SHA-256 checksums before promotion, and performs zero unprompted network I/O.
final class PhotoVisionStore: @unchecked Sendable {
    static let shared = PhotoVisionStore()

    /// Honest availability flag: remains `false` until a verified remote CoreML artifact URL
    /// is configured so the UI never displays a non-functional download button.
    static let hasDownloadableCoreMLPack = false

    static let coreMLPackFolderName = "dfine-siglip2-v1"
    static let dfineModelFileName = "dfine_s.mlmodelc"
    static let siglip2ModelFileName = "siglip2_vision.mlmodelc"

    enum Failure: Error {
        case invalidModelName
        case checksumMismatch
        case missingFile
        case storageUnavailable
    }

    private struct VocabManifestJSON: Decodable {
        struct CorePackJSON: Decodable {
            let file: String
            let labels: [String]
        }
        struct SubPackJSON: Decodable {
            let file: String
            let labels: [String]
            let trigger_core: [String]
            let trigger_dfine: [String]
        }
        let schema: Int
        let embedding_dim: Int
        let dfine_labels: [String]
        let core: CorePackJSON
        let sub_packs: [String: SubPackJSON]
    }

    private let bundle: Bundle
    private let baseDirectoryOverride: URL?
    private let lock = NSLock()
    private var cachedWordPacks: PhotoVisionWordPacks?
    private var coreMLDisabledDueToCorruption = false
    private var consecutiveCoreMLFailures = 0
    static let maxConsecutiveCoreMLFailures = 2

    init(bundle: Bundle = .main, baseDirectory: URL? = nil) {
        self.bundle = bundle
        self.baseDirectoryOverride = baseDirectory
    }

    // MARK: - Bundled FP16 Word Packs

    /// Lazily loads and decodes `vision/vocab-packs.json` and its sibling FP16 binary matrices.
    func loadBundledWordPacks() -> PhotoVisionWordPacks? {
        lock.lock()
        if let cachedWordPacks {
            lock.unlock()
            return cachedWordPacks
        }
        lock.unlock()

        guard let decoded = decodeBundledWordPacks() else { return nil }
        lock.lock()
        if let existing = cachedWordPacks {
            lock.unlock()
            return existing
        }
        cachedWordPacks = decoded
        lock.unlock()
        return decoded
    }

    func evictWordPackMemoryCache() {
        lock.lock()
        cachedWordPacks = nil
        lock.unlock()
    }

    var hasCachedWordPacks: Bool {
        performLocked { cachedWordPacks != nil }
    }

    private func decodeBundledWordPacks() -> PhotoVisionWordPacks? {
        let vocabURL =
            bundle.url(forResource: "vocab-packs", withExtension: "json", subdirectory: "vision")
            ?? bundle.url(forResource: "vocab-packs", withExtension: "json")
        guard let vocabURL,
            let manifestBytes = try? Data(contentsOf: vocabURL),
            let manifest = try? JSONDecoder().decode(VocabManifestJSON.self, from: manifestBytes),
            manifest.schema == 1,
            manifest.embedding_dim > 0
        else { return nil }

        let folder = vocabURL.deletingLastPathComponent()
        let dim = manifest.embedding_dim

        guard let coreBytes = try? Data(contentsOf: folder.appendingPathComponent(manifest.core.file)) else {
            return nil
        }
        let coreEmbeddings = PhotoVisionPipelineCore.decodeFP16Matrix(
            data: coreBytes, count: manifest.core.labels.count, dim: dim)
        guard coreEmbeddings.count == manifest.core.labels.count * dim else { return nil }

        let coreMatrix = PhotoVisionPackMatrix(
            name: "core", labels: manifest.core.labels, embeddings: coreEmbeddings, dim: dim)

        var subPacks: [String: PhotoVisionPackMatrix] = [:]
        for (name, sub) in manifest.sub_packs {
            guard let subBytes = try? Data(contentsOf: folder.appendingPathComponent(sub.file)) else {
                continue
            }
            let subEmbeddings = PhotoVisionPipelineCore.decodeFP16Matrix(
                data: subBytes, count: sub.labels.count, dim: dim)
            guard subEmbeddings.count == sub.labels.count * dim else { continue }
            subPacks[name] = PhotoVisionPackMatrix(
                name: name,
                labels: sub.labels,
                embeddings: subEmbeddings,
                dim: dim,
                triggerCore: Set(sub.trigger_core),
                triggerDFine: Set(sub.trigger_dfine))
        }

        return PhotoVisionWordPacks(
            embeddingDim: dim,
            dfineLabels: manifest.dfine_labels,
            core: coreMatrix,
            subPacks: subPacks)
    }

    // MARK: - CoreML Pack Storage & Verification

    func packDirectory() throws -> URL {
        let root: URL
        if let baseDirectoryOverride {
            root = baseDirectoryOverride
        } else if let appSupport = FileManager.default.urls(
            for: .applicationSupportDirectory, in: .userDomainMask
        ).first {
            root = appSupport
        } else {
            throw Failure.storageUnavailable
        }
        return
            root
            .appendingPathComponent("vision", isDirectory: true)
            .appendingPathComponent(Self.coreMLPackFolderName, isDirectory: true)
    }

    func modelURLs() -> (dfine: URL, siglip2: URL)? {
        performLocked {
            guard let dir = try? packDirectory() else { return nil }
            let dfine = dir.appendingPathComponent(Self.dfineModelFileName, isDirectory: true)
            let siglip2 = dir.appendingPathComponent(Self.siglip2ModelFileName, isDirectory: true)
            let fm = FileManager.default
            var dfineIsDir: ObjCBool = false
            var siglipIsDir: ObjCBool = false
            guard fm.fileExists(atPath: dfine.path, isDirectory: &dfineIsDir), dfineIsDir.boolValue,
                fm.fileExists(atPath: siglip2.path, isDirectory: &siglipIsDir), siglipIsDir.boolValue
            else { return nil }
            return (dfine, siglip2)
        }
    }

    func isCoreMLPackInstalled() -> Bool {
        performLocked {
            guard !coreMLDisabledDueToCorruption else { return false }
            return modelURLsUnlocked() != nil
        }
    }

    private func modelURLsUnlocked() -> (dfine: URL, siglip2: URL)? {
        guard let dir = try? packDirectory() else { return nil }
        let dfine = dir.appendingPathComponent(Self.dfineModelFileName, isDirectory: true)
        let siglip2 = dir.appendingPathComponent(Self.siglip2ModelFileName, isDirectory: true)
        let fm = FileManager.default
        var dfineIsDir: ObjCBool = false
        var siglipIsDir: ObjCBool = false
        guard fm.fileExists(atPath: dfine.path, isDirectory: &dfineIsDir), dfineIsDir.boolValue,
            fm.fileExists(atPath: siglip2.path, isDirectory: &siglipIsDir), siglipIsDir.boolValue
        else { return nil }
        return (dfine, siglip2)
    }

    func recordCoreMLSuccess() {
        performLocked {
            consecutiveCoreMLFailures = 0
            coreMLDisabledDueToCorruption = false
        }
    }

    /// Breaks infinite CoreML upgrade retry loops when an installed `.mlmodelc` pack is corrupt:
    /// immediately quarantines and deletes the corrupt pack on load failure or repeated failures.
    func recordCoreMLFailure(isModelLoadFailure: Bool) {
        performLocked {
            consecutiveCoreMLFailures += 1
            if isModelLoadFailure || consecutiveCoreMLFailures >= Self.maxConsecutiveCoreMLFailures {
                coreMLDisabledDueToCorruption = true
                if let dir = try? packDirectory(), FileManager.default.fileExists(atPath: dir.path) {
                    try? FileManager.default.removeItem(at: dir)
                }
            }
        }
    }

    /// Computes streaming SHA-256 over a file in 64 KiB chunks and compares to `expectedHex`.
    func verifyFileSHA256(_ url: URL, expectedHex: String) throws -> Bool {
        let fm = FileManager.default
        var isDir: ObjCBool = false
        guard fm.fileExists(atPath: url.path, isDirectory: &isDir), !isDir.boolValue else {
            throw Failure.missingFile
        }
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        while let chunk = try handle.read(upToCount: 65_536), !chunk.isEmpty {
            try Task.checkCancellation()
            hasher.update(data: chunk)
        }
        let digest = hasher.finalize().map { String(format: "%02x", $0) }.joined()
        return digest == expectedHex.lowercased()
    }

    /// Atomically installs a verified `.mlmodelc` directory (or compiles `.mlpackage`/`.mlmodel`)
    /// into `Application Support/vision/dfine-siglip2-v1/<modelName>`.
    func installCompiledModel(
        from stagedURL: URL,
        named modelName: String,
        expectedFileSHA256: String? = nil
    ) async throws {
        guard [Self.dfineModelFileName, Self.siglip2ModelFileName].contains(modelName) else {
            throw Failure.invalidModelName
        }
        if let expectedFileSHA256 {
            guard try verifyFileSHA256(stagedURL, expectedHex: expectedFileSHA256) else {
                throw Failure.checksumMismatch
            }
        }
        let compiledSource: URL
        var shouldRemoveCompiledTemp = false
        if stagedURL.pathExtension == "mlpackage" || stagedURL.pathExtension == "mlmodel" {
            compiledSource = try await MLModel.compileModel(at: stagedURL)
            shouldRemoveCompiledTemp = true
        } else {
            compiledSource = stagedURL
        }
        defer {
            if shouldRemoveCompiledTemp { try? FileManager.default.removeItem(at: compiledSource) }
        }

        try performLocked {
            let fm = FileManager.default
            let directory = try ensurePackDirectory()
            let destination = directory.appendingPathComponent(modelName, isDirectory: true)
            let staging = directory.appendingPathComponent(
                ".\(modelName).staging-\(UUID().uuidString)", isDirectory: true)
            try? fm.removeItem(at: staging)
            try fm.copyItem(at: compiledSource, to: staging)
            do {
                if fm.fileExists(atPath: destination.path) {
                    _ = try fm.replaceItemAt(destination, withItemAt: staging)
                } else {
                    try fm.moveItem(at: staging, to: destination)
                }
                coreMLDisabledDueToCorruption = false
                consecutiveCoreMLFailures = 0
            } catch {
                try? fm.removeItem(at: staging)
                throw error
            }
        }
    }

    func removeInstalledPack() throws {
        try performLocked {
            let dir = try packDirectory()
            if FileManager.default.fileExists(atPath: dir.path) {
                try FileManager.default.removeItem(at: dir)
            }
        }
    }

    private func performLocked<T>(_ body: () throws -> T) rethrows -> T {
        lock.lock()
        defer { lock.unlock() }
        return try body()
    }

    func installedPackBytes() -> Int64 {
        performLocked {
            guard let dir = try? packDirectory(),
                let enumerator = FileManager.default.enumerator(
                    at: dir, includingPropertiesForKeys: [.fileSizeKey, .isRegularFileKey])
            else { return 0 }
            var total: Int64 = 0
            for case let fileURL as URL in enumerator {
                guard let values = try? fileURL.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey]),
                    values.isRegularFile == true, let size = values.fileSize
                else { continue }
                total += Int64(size)
            }
            return total
        }
    }

    private func ensurePackDirectory() throws -> URL {
        var dir = try packDirectory()
        try FileManager.default.createDirectory(
            at: dir,
            withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try dir.setResourceValues(values)
        return dir
    }
}
