import CryptoKit
import Foundation
import VipiCore

enum PronunciationPackState: Equatable, Sendable {
    case idle
    case downloading(progress: Double)
    case installed(termCount: Int, bytes: Int64)
    case unavailable
    case failed
}

struct PronunciationClipRef: Sendable {
    let clip: VpackClip
    let speaker: VpackSpeaker
    let reader: VpackReader

    var isStudioVoice: Bool { speaker.license == .studioVoice }
}

struct PronunciationTermMatch: Sendable {
    enum Stage: Sendable, Equatable {
        case corePack
        case bucketCache
        case bucketFetched
    }

    let language: String
    let term: VpackTerm
    let reader: VpackReader
    let stage: Stage
    let extraClips: [PronunciationClipRef]

    init(
        language: String,
        term: VpackTerm,
        reader: VpackReader,
        stage: Stage,
        extraClips: [PronunciationClipRef] = []
    ) {
        self.language = language
        self.term = term
        self.reader = reader
        self.stage = stage
        self.extraClips = extraClips
    }

    var allClips: [PronunciationClipRef] {
        var combined = term.clips.map {
            PronunciationClipRef(clip: $0, speaker: reader.speaker(for: $0), reader: reader)
        }
        if !extraClips.isEmpty {
            combined.append(contentsOf: extraClips)
        }
        return combined
    }
}

/// Thread-safe disk storage and bounded LRU cache for Vipi's two-stage pronunciation packs:
/// - Stage 1 Core Packs & Persistent Blooms: `Application Support/PronunciationPacks/{lang}-core-v1.vpack`
///   and `{lang}-bloom-v1.bin` (survive OS cache purges & sign-out cache clears).
/// - Stage 2 Privacy Buckets: `Caches/PronunciationBuckets/{lang}/{hex}.vpack` (`<= 30 MB` LRU).
///
/// Runtime reads open `.vpack` files zero-copy via `Data(contentsOf:options: .mappedIfSafe)` +
/// `VpackReader.openVerified(mappedData:)` (zero 15 MB heap copy, zero runtime full-file CRC32C),
/// while download/install paths run full `VpackReader.parse(_:)` once and enforce strict `packKind`
/// (`.core` vs `.bucket`). LRU `touchBucket` updates in-memory sequence state immediately and
/// flushes `lru-index.json` asynchronously off `@MainActor` after a 500 ms debounce.
final class NativePronunciationStorage: @unchecked Sendable {
    static let defaultMaxBucketCacheBytes: Int64 = 30 * 1024 * 1024  // 30 MB hard cap
    static let lruFlushDebounceMs: Int = 500
    static let lruIndexFileName = "lru-index.json"
    static let packMetadataFileName = "pack-metadata.json"

    struct LRUEntry: Codable, Equatable {
        let relativePath: String
        let bytes: Int64
        var accessSeq: UInt64
    }

    struct LRUIndex: Codable {
        var nextSeq: UInt64 = 1
        var bucketCounts: [String: Int] = [:]
        var entries: [String: LRUEntry] = [:]
    }

    struct PackMetadata: Codable {
        var bucketCounts: [String: Int] = [:]
        var urlTemplates: [String: String] = [:]
        var corePackSha256s: [String: String] = [:]
        var corePackRevisions: [String: UInt32] = [:]
        var bloomSha256s: [String: String] = [:]

        init() {}

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            bucketCounts = try c.decodeIfPresent([String: Int].self, forKey: .bucketCounts) ?? [:]
            urlTemplates = try c.decodeIfPresent([String: String].self, forKey: .urlTemplates) ?? [:]
            corePackSha256s = try c.decodeIfPresent([String: String].self, forKey: .corePackSha256s) ?? [:]
            corePackRevisions = try c.decodeIfPresent([String: UInt32].self, forKey: .corePackRevisions) ?? [:]
            bloomSha256s = try c.decodeIfPresent([String: String].self, forKey: .bloomSha256s) ?? [:]
        }

        var isEmpty: Bool {
            bucketCounts.isEmpty && urlTemplates.isEmpty && corePackSha256s.isEmpty
                && corePackRevisions.isEmpty && bloomSha256s.isEmpty
        }
    }

    let maxBucketCacheBytes: Int64
    let allowStudio: Bool
    let isStudioPhrases: Bool
    private let corePacksRootOverride: URL?
    private let bucketCacheRootOverride: URL?
    let lock = NSLock()
    let lruFlushQueue = DispatchQueue(label: "co.fallsoft.vipi.pronunciation-lru", qos: .utility)
    var cachedLRUIndex: LRUIndex?
    var cachedPackMetadata: PackMetadata?
    var lruDirty = false
    var pendingFlushWorkItem: DispatchWorkItem?
    var activeTempFilePaths: Set<String> = []
    var erasureGeneration: UInt64 = 0

    func currentErasureGeneration() -> UInt64 {
        lock.lock()
        defer { lock.unlock() }
        return erasureGeneration
    }

    init(
        corePacksDirectory: URL? = nil,
        bucketCacheDirectory: URL? = nil,
        maxBucketCacheBytes: Int64 = NativePronunciationStorage.defaultMaxBucketCacheBytes,
        allowStudio: Bool = false,
        isStudioPhrases: Bool = false
    ) {
        self.corePacksRootOverride = corePacksDirectory
        self.bucketCacheRootOverride = bucketCacheDirectory
        self.maxBucketCacheBytes = max(1, maxBucketCacheBytes)
        self.allowStudio = allowStudio || isStudioPhrases
        self.isStudioPhrases = isStudioPhrases
    }

    func corePacksDirectory() throws -> URL {
        if let corePacksRootOverride {
            return corePacksRootOverride
        }
        guard let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
        else {
            throw CocoaError(.fileNoSuchFile)
        }
        let folder = isStudioPhrases ? "StudioPhrasePacks" : (allowStudio ? "StudioVoicePacks" : "PronunciationPacks")
        return appSupport.appendingPathComponent(folder, isDirectory: true)
    }

    func bucketCacheDirectory() throws -> URL {
        if let bucketCacheRootOverride {
            return bucketCacheRootOverride
        }
        guard let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first else {
            throw CocoaError(.fileNoSuchFile)
        }
        let folder =
            isStudioPhrases ? "StudioPhraseBuckets" : (allowStudio ? "StudioVoiceBuckets" : "PronunciationBuckets")
        return caches.appendingPathComponent(folder, isDirectory: true)
    }

    func openRuntimeReader(mappedData: Data) throws -> VpackReader {
        allowStudio
            ? try VpackReader.openVerifiedStudio(mappedData: mappedData)
            : try VpackReader.openVerified(mappedData: mappedData)
    }

    func corePackURL(for language: String) throws -> URL {
        let lang = try sanitizeLanguage(language)
        return try corePacksDirectory().appendingPathComponent("\(lang)-core-v1.vpack")
    }

    func bloomFilterURL(for language: String) throws -> URL {
        let lang = try sanitizeLanguage(language)
        return try corePacksDirectory().appendingPathComponent("\(lang)-bloom-v1.bin")
    }

    func legacyBloomFilterURL(for language: String) throws -> URL {
        let lang = try sanitizeLanguage(language)
        return try bucketCacheDirectory()
            .appendingPathComponent(lang, isDirectory: true)
            .appendingPathComponent("\(lang)-bloom-v1.bin")
    }

    func bucketURL(language: String, bucketHex: String) throws -> URL {
        let lang = try sanitizeLanguage(language)
        let hex = try sanitizeHex(bucketHex)
        return try bucketCacheDirectory()
            .appendingPathComponent(lang, isDirectory: true)
            .appendingPathComponent("\(hex).vpack")
    }

    // MARK: - Stage 1 Offline Core Packs

    func hasCorePackFile(language: String) -> Bool {
        guard let url = try? corePackURL(for: language) else { return false }
        return FileManager.default.fileExists(atPath: url.path)
    }

    /// Zero-copy runtime open over `.mappedIfSafe` using `VpackReader.openVerified(mappedData:)`.
    /// Enforces `packKind == .core` and canonical language match; auto-deletes corrupted on-disk files.
    func loadCorePack(language: String) -> (reader: VpackReader, bytes: Int64)? {
        guard let url = try? corePackURL(for: language),
            FileManager.default.fileExists(atPath: url.path)
        else {
            return nil
        }
        guard let data = try? Data(contentsOf: url, options: .mappedIfSafe),
            let reader = try? openRuntimeReader(mappedData: data),
            reader.header.packKind == .core,
            reader.header.language == PronunciationTextNormalizer.canonicalizeLanguage(language)
        else {
            try? FileManager.default.removeItem(at: url)
            return nil
        }
        return (reader, Int64(data.count))
    }

    /// Download/install-time full CRC32C + exhaustive structural validation via `VpackReader.parse(_:)`,
    /// enforcing `packKind == .core` before atomically publishing and re-opening zero-copy.
    func installVerifiedCorePack(from tempURL: URL, language: String, expectedSha256: String? = nil) throws -> (
        reader: VpackReader, bytes: Int64
    ) {
        let lang = try sanitizeLanguage(language)
        let data = try Data(contentsOf: tempURL, options: .mappedIfSafe)
        if let expectedSha256 {
            let actual = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            guard actual == expectedSha256.lowercased() else {
                throw PronunciationCdnError.checksumMismatch
            }
        }
        let verified = try allowStudio ? VpackReader.parseStudio(data) : VpackReader.parse(data)
        guard verified.header.packKind == .core else {
            throw VpackError.invalidPackKind
        }
        guard verified.header.language == lang else {
            throw PronunciationCdnError.languageMismatch(expected: lang, actual: verified.header.language)
        }
        var root = try corePacksDirectory()
        try ensureProtectedExcludedDirectory(&root)
        let target = root.appendingPathComponent("\(lang)-core-v1.vpack")
        try atomicPublish(from: tempURL, to: target)
        let mapped = try Data(contentsOf: target, options: .mappedIfSafe)
        let runtimeReader = try openRuntimeReader(mappedData: mapped)
        return (runtimeReader, Int64(mapped.count))
    }

    func installVerifiedCorePackData(_ data: Data, language: String, expectedSha256: String? = nil) throws -> (
        reader: VpackReader, bytes: Int64
    ) {
        let lang = try sanitizeLanguage(language)
        var root = try corePacksDirectory()
        try ensureProtectedExcludedDirectory(&root)
        let temp = root.appendingPathComponent(".\(lang)-core-v1.partial-\(UUID().uuidString)")
        registerActiveTemp(temp)
        defer {
            try? FileManager.default.removeItem(at: temp)
            unregisterActiveTemp(temp)
        }
        try data.write(to: temp, options: .atomic)
        return try installVerifiedCorePack(from: temp, language: lang, expectedSha256: expectedSha256)
    }

    func removeCorePack(language: String) throws {
        let url = try corePackURL(for: language)
        if FileManager.default.fileExists(atPath: url.path) {
            try FileManager.default.removeItem(at: url)
        }
    }

    func installedCorePackLanguages() -> [String] {
        guard let root = try? corePacksDirectory(),
            let items = try? FileManager.default.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)
        else {
            return []
        }
        return items.compactMap { url -> String? in
            let name = url.lastPathComponent
            guard name.hasSuffix("-core-v1.vpack") else { return nil }
            let lang = String(name.dropLast("-core-v1.vpack".count))
            return lang.isEmpty ? nil : lang
        }.sorted()
    }

    // MARK: - Stage 2 Privacy Buckets & Persistent Bloom Filters

    func bucketCount(for language: String) -> Int? {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        if let persistent = readPackMetadataLocked().bucketCounts[lang] {
            return persistent
        }
        return readLRUIndexLocked().bucketCounts[lang]
    }

    func setBucketCount(_ count: Int, for language: String) {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty, PronunciationCatalogParser.isValidBucketCount(count) else {
            return
        }
        lock.lock()
        defer { lock.unlock() }
        var meta = readPackMetadataLocked()
        meta.bucketCounts[lang] = count
        persistPackMetadataLocked(meta)
        var index = readLRUIndexLocked()
        index.bucketCounts[lang] = count
        persistLRUIndexLocked(index)
    }

    func loadBloomFilter(language: String) -> VpackBloomFilter? {
        let candidates = [try? bloomFilterURL(for: language), try? legacyBloomFilterURL(for: language)]
            .compactMap { $0 }
        for url in candidates where FileManager.default.fileExists(atPath: url.path) {
            if let data = try? Data(contentsOf: url), let filter = try? VpackBloomFilter.parse(data) {
                return filter
            }
            try? FileManager.default.removeItem(at: url)
        }
        return nil
    }

    func storeBloomFilter(
        _ data: Data,
        language: String,
        bucketCount: Int? = nil,
        expectedErasureGeneration: UInt64? = nil
    ) throws -> VpackBloomFilter {
        let capturedGeneration = expectedErasureGeneration ?? currentErasureGeneration()
        let lang = try sanitizeLanguage(language)
        let filter = try VpackBloomFilter.parse(data)
        lock.lock()
        defer { lock.unlock() }
        guard erasureGeneration == capturedGeneration else {
            throw CancellationError()
        }
        var root = try corePacksDirectory()
        try ensureProtectedExcludedDirectory(&root)
        let target = root.appendingPathComponent("\(lang)-bloom-v1.bin")
        let temp = root.appendingPathComponent(".\(lang)-bloom.partial-\(UUID().uuidString)")
        activeTempFilePaths.insert(temp.path)
        defer {
            try? FileManager.default.removeItem(at: temp)
            activeTempFilePaths.remove(temp.path)
        }
        try data.write(to: temp, options: .atomic)
        try atomicPublish(from: temp, to: target)
        if let legacy = try? legacyBloomFilterURL(for: lang), FileManager.default.fileExists(atPath: legacy.path) {
            try? FileManager.default.removeItem(at: legacy)
        }
        if let bucketCount, PronunciationCatalogParser.isValidBucketCount(bucketCount) {
            var meta = readPackMetadataLocked()
            meta.bucketCounts[lang] = bucketCount
            persistPackMetadataLocked(meta)
            var index = readLRUIndexLocked()
            index.bucketCounts[lang] = bucketCount
            persistLRUIndexLocked(index)
        }
        return filter
    }

    /// Zero-copy runtime open over `.mappedIfSafe` using `VpackReader.openVerified(mappedData:)`.
    /// Enforces `packKind == .bucket` and canonical language match; auto-deletes ONLY on verified
    /// parse/header corruption under `lock` (never unlinks on transient missing-file read errors).
    func loadCachedBucket(language: String, bucketHex: String) -> VpackReader? {
        guard let lang = try? sanitizeLanguage(language),
            let hex = try? sanitizeHex(bucketHex),
            let url = try? bucketURL(language: lang, bucketHex: hex)
        else {
            return nil
        }
        lock.lock()
        guard FileManager.default.fileExists(atPath: url.path) else {
            lock.unlock()
            return nil
        }
        let data: Data
        do {
            data = try Data(contentsOf: url, options: .mappedIfSafe)
        } catch {
            lock.unlock()
            return nil
        }
        guard let reader = try? openRuntimeReader(mappedData: data),
            reader.header.packKind == .bucket,
            reader.header.language == lang
        else {
            try? FileManager.default.removeItem(at: url)
            var index = readLRUIndexLocked()
            let rel = "\(lang)/\(hex).vpack"
            if index.entries.removeValue(forKey: rel) != nil {
                persistLRUIndexLocked(index)
            }
            lock.unlock()
            return nil
        }
        lock.unlock()
        touchBucket(language: lang, bucketHex: hex, bytes: Int64(data.count))
        return reader
    }

    /// Download/install-time full CRC32C + structural validation via `VpackReader.parse(_:)`,
    /// enforcing `packKind == .bucket` before atomic publish and LRU eviction.
    func storeVerifiedBucket(
        _ data: Data,
        language: String,
        bucketHex: String,
        expectedErasureGeneration: UInt64? = nil
    ) throws -> VpackReader {
        try storeVerifiedBucketWithEvictions(
            data, language: language, bucketHex: bucketHex, expectedErasureGeneration: expectedErasureGeneration
        ).reader
    }

    /// Variant of `storeVerifiedBucket` that also returns memory-cache keys (`"{lang}:{hex}"`) for
    /// any buckets evicted from disk so RAM `bucketReaders` remain strictly coherent with disk LRU.
    func storeVerifiedBucketWithEvictions(
        _ data: Data,
        language: String,
        bucketHex: String,
        expectedErasureGeneration: UInt64? = nil
    ) throws -> (reader: VpackReader, evictedMemoryKeys: [String]) {
        let capturedGeneration = expectedErasureGeneration ?? currentErasureGeneration()
        let lang = try sanitizeLanguage(language)
        let hex = try sanitizeHex(bucketHex)
        let size = Int64(data.count)
        guard size <= maxBucketCacheBytes else {
            throw PronunciationCdnError.sizeExceeded(maxBucketCacheBytes)
        }
        let verified = try allowStudio ? VpackReader.parseStudio(data) : VpackReader.parse(data)
        guard verified.header.packKind == .bucket else {
            throw VpackError.invalidPackKind
        }
        guard verified.header.language == lang else {
            throw PronunciationCdnError.languageMismatch(expected: lang, actual: verified.header.language)
        }

        lock.lock()
        defer { lock.unlock() }
        guard erasureGeneration == capturedGeneration else {
            throw CancellationError()
        }
        var root = try bucketCacheDirectory()
        try ensureProtectedExcludedDirectory(&root)
        var langDir = root.appendingPathComponent(lang, isDirectory: true)
        try ensureProtectedExcludedDirectory(&langDir)

        let target = langDir.appendingPathComponent("\(hex).vpack")
        let temp = langDir.appendingPathComponent(".\(hex).partial-\(UUID().uuidString)")
        activeTempFilePaths.insert(temp.path)
        defer {
            try? FileManager.default.removeItem(at: temp)
            activeTempFilePaths.remove(temp.path)
        }
        try data.write(to: temp, options: .atomic)
        try atomicPublish(from: temp, to: target)

        let rel = "\(lang)/\(hex).vpack"
        var index = reconcileLRUIndexLocked(root: root)
        let seq = index.nextSeq
        index.nextSeq &+= 1
        index.entries[rel] = LRUEntry(relativePath: rel, bytes: size, accessSeq: seq)
        let evictedKeys = evictIfNeededLocked(index: &index, root: root, protectedKey: rel)
        persistLRUIndexLocked(index)

        let mapped = try Data(contentsOf: target, options: .mappedIfSafe)
        let reader = try openRuntimeReader(mappedData: mapped)
        return (reader, evictedKeys)
    }

    /// Records a bucket hit in-memory immediately and schedules an off-Main debounced flush
    /// (`500 ms`) to `lru-index.json` so sentence playback never blocks on synchronous JSON rewrites.
    func touchBucket(language: String, bucketHex: String, bytes: Int64) {
        guard let lang = try? sanitizeLanguage(language),
            let hex = try? sanitizeHex(bucketHex)
        else {
            return
        }
        lock.lock()
        var index = readLRUIndexLocked()
        let rel = "\(lang)/\(hex).vpack"
        let seq = index.nextSeq
        index.nextSeq &+= 1
        index.entries[rel] = LRUEntry(relativePath: rel, bytes: bytes, accessSeq: seq)
        cachedLRUIndex = index
        lruDirty = true
        pendingFlushWorkItem?.cancel()
        let work = DispatchWorkItem { [weak self] in
            self?.flushPendingLRUIndex()
        }
        pendingFlushWorkItem = work
        lock.unlock()
        lruFlushQueue.asyncAfter(deadline: .now() + .milliseconds(Self.lruFlushDebounceMs), execute: work)
    }

    /// Flushes any pending debounced LRU index updates to disk (safe to call from any thread).
    func flushPendingLRUIndex() {
        lock.lock()
        defer { lock.unlock() }
        guard lruDirty, let snapshot = cachedLRUIndex else { return }
        lruDirty = false
        pendingFlushWorkItem = nil
        try? writeLRUIndexLocked(snapshot)
    }

    func totalBucketCacheBytes() -> Int64 {
        lock.lock()
        defer { lock.unlock() }
        guard let root = try? bucketCacheDirectory() else { return 0 }
        return enumerateBucketFiles(root: root).values.reduce(0, +)
    }

    func cachedBucketRelativePaths() -> [String] {
        lock.lock()
        defer { lock.unlock() }
        guard let root = try? bucketCacheDirectory() else { return [] }
        return Array(enumerateBucketFiles(root: root).keys).sorted()
    }

    // MARK: - Internal Helpers Shared With Maintenance Extension

    func sanitizeLanguage(_ language: String) throws -> String {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty, lang.count <= 8,
            lang.allSatisfy({ ("a"..."z").contains($0) || ("0"..."9").contains($0) })
        else {
            throw VpackError.invalidLanguage
        }
        return lang
    }

    func sanitizeHex(_ hex: String) throws -> String {
        let lower = hex.lowercased()
        guard !lower.isEmpty, lower.count <= 16,
            lower.allSatisfy({ ("0"..."9").contains($0) || ("a"..."f").contains($0) })
        else {
            throw PronunciationCdnError.invalidPayload
        }
        return lower
    }

    func ensureProtectedExcludedDirectory(_ url: inout URL) throws {
        try FileManager.default.createDirectory(
            at: url,
            withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        )
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try url.setResourceValues(values)
    }

    func atomicPublish(from tempURL: URL, to targetURL: URL) throws {
        let fm = FileManager.default
        try? fm.setAttributes(
            [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
            ofItemAtPath: tempURL.path
        )
        if fm.fileExists(atPath: targetURL.path) {
            _ = try fm.replaceItemAt(targetURL, withItemAt: tempURL)
        } else {
            try fm.moveItem(at: tempURL, to: targetURL)
        }
        var excluded = targetURL
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? excluded.setResourceValues(values)
    }

    func readLRUIndexLocked() -> LRUIndex {
        if let cached = cachedLRUIndex {
            return cached
        }
        guard let root = try? bucketCacheDirectory() else { return LRUIndex() }
        let file = root.appendingPathComponent(Self.lruIndexFileName)
        let loaded: LRUIndex
        if let data = try? Data(contentsOf: file),
            let decoded = try? JSONDecoder().decode(LRUIndex.self, from: data)
        {
            loaded = decoded
        } else {
            loaded = LRUIndex()
        }
        cachedLRUIndex = loaded
        return loaded
    }

    func persistLRUIndexLocked(_ index: LRUIndex) {
        pendingFlushWorkItem?.cancel()
        pendingFlushWorkItem = nil
        cachedLRUIndex = index
        lruDirty = false
        try? writeLRUIndexLocked(index)
    }

    func writeLRUIndexLocked(_ index: LRUIndex) throws {
        var root = try bucketCacheDirectory()
        try ensureProtectedExcludedDirectory(&root)
        let file = root.appendingPathComponent(Self.lruIndexFileName)
        let temp = root.appendingPathComponent(".\(Self.lruIndexFileName).partial-\(UUID().uuidString)")
        activeTempFilePaths.insert(temp.path)
        defer {
            try? FileManager.default.removeItem(at: temp)
            activeTempFilePaths.remove(temp.path)
        }
        try JSONEncoder().encode(index).write(to: temp, options: .atomic)
        try atomicPublish(from: temp, to: file)
    }

    func readPackMetadataLocked() -> PackMetadata {
        if let cached = cachedPackMetadata {
            return cached
        }
        guard let root = try? corePacksDirectory() else { return PackMetadata() }
        let file = root.appendingPathComponent(Self.packMetadataFileName)
        let loaded: PackMetadata
        if let data = try? Data(contentsOf: file),
            let decoded = try? JSONDecoder().decode(PackMetadata.self, from: data)
        {
            loaded = decoded
        } else {
            loaded = PackMetadata()
        }
        cachedPackMetadata = loaded
        return loaded
    }

    func persistPackMetadataLocked(_ metadata: PackMetadata) {
        cachedPackMetadata = metadata
        try? writePackMetadataLocked(metadata)
    }

    func writePackMetadataLocked(_ metadata: PackMetadata) throws {
        var root = try corePacksDirectory()
        try ensureProtectedExcludedDirectory(&root)
        let file = root.appendingPathComponent(Self.packMetadataFileName)
        let temp = root.appendingPathComponent(".\(Self.packMetadataFileName).partial-\(UUID().uuidString)")
        activeTempFilePaths.insert(temp.path)
        defer {
            try? FileManager.default.removeItem(at: temp)
            activeTempFilePaths.remove(temp.path)
        }
        try JSONEncoder().encode(metadata).write(to: temp, options: .atomic)
        try atomicPublish(from: temp, to: file)
    }

    private func registerActiveTemp(_ url: URL) {
        lock.lock()
        activeTempFilePaths.insert(url.path)
        lock.unlock()
    }

    private func unregisterActiveTemp(_ url: URL) {
        lock.lock()
        activeTempFilePaths.remove(url.path)
        lock.unlock()
    }

    func enumerateBucketFiles(root: URL) -> [String: Int64] {
        var files: [String: Int64] = [:]
        let fm = FileManager.default
        guard let langDirs = try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: [.isDirectoryKey]) else {
            return files
        }
        for langDir in langDirs {
            guard (try? langDir.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) == true else { continue }
            let lang = langDir.lastPathComponent
            guard
                let items = try? fm.contentsOfDirectory(
                    at: langDir, includingPropertiesForKeys: [.isRegularFileKey, .fileSizeKey])
            else { continue }
            for item in items where item.pathExtension == "vpack" {
                guard let values = try? item.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey]),
                    values.isRegularFile == true,
                    let size = values.fileSize
                else { continue }
                files["\(lang)/\(item.lastPathComponent)"] = Int64(size)
            }
        }
        return files
    }

    private func reconcileLRUIndexLocked(root: URL) -> LRUIndex {
        var index = readLRUIndexLocked()
        let onDisk = enumerateBucketFiles(root: root)
        index.entries = index.entries.filter { onDisk[$0.key] != nil }
        for (rel, bytes) in onDisk {
            if let existing = index.entries[rel] {
                if existing.bytes != bytes {
                    index.entries[rel] = LRUEntry(relativePath: rel, bytes: bytes, accessSeq: existing.accessSeq)
                }
            } else {
                let seq = index.nextSeq
                index.nextSeq &+= 1
                index.entries[rel] = LRUEntry(relativePath: rel, bytes: bytes, accessSeq: seq)
            }
        }
        return index
    }

    private func evictIfNeededLocked(index: inout LRUIndex, root: URL, protectedKey: String) -> [String] {
        var total = index.entries.values.reduce(Int64(0)) { $0 + $1.bytes }
        guard total > maxBucketCacheBytes else { return [] }
        let ordered = index.entries.values
            .filter { $0.relativePath != protectedKey }
            .sorted { $0.accessSeq < $1.accessSeq }
        var evictedKeys: [String] = []
        for victim in ordered {
            guard total > maxBucketCacheBytes else { break }
            let fileURL = root.appendingPathComponent(victim.relativePath)
            try? FileManager.default.removeItem(at: fileURL)
            index.entries.removeValue(forKey: victim.relativePath)
            total -= victim.bytes
            if let memKey = Self.memoryBucketKey(fromRelativePath: victim.relativePath) {
                evictedKeys.append(memKey)
            }
        }
        return evictedKeys
    }

    static func memoryBucketKey(fromRelativePath relativePath: String) -> String? {
        let parts = relativePath.split(separator: "/", maxSplits: 1)
        guard parts.count == 2 else { return nil }
        let lang = String(parts[0]).lowercased()
        let filename = String(parts[1])
        guard filename.hasSuffix(".vpack") else { return nil }
        let hex = String(filename.dropLast(".vpack".count)).lowercased()
        guard !lang.isEmpty, !hex.isEmpty else { return nil }
        return "\(lang):\(hex)"
    }
}
