import Foundation
import VipiCore

/// Maintenance, selective erasure, orphan sweep, and attribution registry helpers for
/// `NativePronunciationStorage`.
extension NativePronunciationStorage {
    /// Sweeps orphaned `.partial*` and `.tmp-*` staging files left behind by SIGKILL/OOM
    /// inside `PronunciationPacks/` and `PronunciationBuckets/`.
    @discardableResult
    func sweepOrphanTemporaryFiles() -> Int {
        lock.lock()
        let activePaths = activeTempFilePaths
        lock.unlock()
        var removed = 0
        if let coreRoot = try? corePacksDirectory() {
            removed += sweepOrphans(in: coreRoot, recursive: false, activePaths: activePaths)
        }
        if let bucketRoot = try? bucketCacheDirectory() {
            removed += sweepOrphans(in: bucketRoot, recursive: true, activePaths: activePaths)
        }
        return removed
    }

    /// Wipes transient Stage 2 LRU buckets while preserving persistent `bloom-v1.bin` files
    /// and `bucketCounts` for every installed Stage 1 Core Pack language. Any orphaned Bloom
    /// files for languages without an installed Core Pack are also cleaned up.
    func clearTransientCache() {
        let installed = Set(installedCorePackLanguages())
        lock.lock()
        defer { lock.unlock() }
        pendingFlushWorkItem?.cancel()
        pendingFlushWorkItem = nil
        cachedLRUIndex = nil
        lruDirty = false
        let fm = FileManager.default
        if let root = try? bucketCacheDirectory(), fm.fileExists(atPath: root.path) {
            try? fm.removeItem(at: root)
        }
        if let coreRoot = try? corePacksDirectory(),
            let items = try? fm.contentsOfDirectory(at: coreRoot, includingPropertiesForKeys: nil)
        {
            for item in items {
                let name = item.lastPathComponent
                guard name.hasSuffix("-bloom-v1.bin") else { continue }
                let lang = String(name.dropLast("-bloom-v1.bin".count))
                if !installed.contains(lang) {
                    try? fm.removeItem(at: item)
                }
            }
        }
        var meta = readPackMetadataLocked()
        let filtered = meta.bucketCounts.filter { installed.contains($0.key) }
        if filtered != meta.bucketCounts {
            meta.bucketCounts = filtered
            if filtered.isEmpty, let coreRoot = try? corePacksDirectory() {
                cachedPackMetadata = nil
                try? fm.removeItem(at: coreRoot.appendingPathComponent(Self.packMetadataFileName))
            } else {
                persistPackMetadataLocked(meta)
            }
        }
    }

    /// Unconditionally wipes all persisted Bloom filters and pack metadata (called only during
    /// full account deletion). Stage 1 Core Packs remain untouched as account-independent resources.
    func clearAllBloomFilters() {
        lock.lock()
        defer { lock.unlock() }
        cachedPackMetadata = nil
        let fm = FileManager.default
        if let coreRoot = try? corePacksDirectory(),
            let items = try? fm.contentsOfDirectory(at: coreRoot, includingPropertiesForKeys: nil)
        {
            for item in items {
                let name = item.lastPathComponent
                if name.hasSuffix("-bloom-v1.bin") || name == Self.packMetadataFileName {
                    try? fm.removeItem(at: item)
                }
            }
        }
    }

    /// Completely removes one language's Stage 1 Core Pack, persistent Bloom filter, cached Stage 2
    /// bucket directory (`PronunciationBuckets/{lang}/`), and LRU/metadata entries.
    func removeLanguageData(language: String) throws {
        let lang = try sanitizeLanguage(language)
        let fm = FileManager.default
        try removeCorePack(language: lang)
        if let bloomURL = try? bloomFilterURL(for: lang), fm.fileExists(atPath: bloomURL.path) {
            try? fm.removeItem(at: bloomURL)
        }
        if let legacyBloom = try? legacyBloomFilterURL(for: lang), fm.fileExists(atPath: legacyBloom.path) {
            try? fm.removeItem(at: legacyBloom)
        }
        lock.lock()
        defer { lock.unlock() }
        if let bucketRoot = try? bucketCacheDirectory() {
            let langDir = bucketRoot.appendingPathComponent(lang, isDirectory: true)
            if fm.fileExists(atPath: langDir.path) {
                try? fm.removeItem(at: langDir)
            }
            var index = readLRUIndexLocked()
            let prefix = "\(lang)/"
            let hadEntries = index.entries.keys.contains { $0.hasPrefix(prefix) }
            let hadCount = index.bucketCounts.removeValue(forKey: lang) != nil
            if hadEntries {
                index.entries = index.entries.filter { !$0.key.hasPrefix(prefix) }
            }
            if hadEntries || hadCount {
                if index.entries.isEmpty && index.bucketCounts.isEmpty {
                    cachedLRUIndex = nil
                    lruDirty = false
                    pendingFlushWorkItem?.cancel()
                    pendingFlushWorkItem = nil
                    try? fm.removeItem(at: bucketRoot.appendingPathComponent(Self.lruIndexFileName))
                } else {
                    persistLRUIndexLocked(index)
                }
            }
        }
        var meta = readPackMetadataLocked()
        if meta.bucketCounts.removeValue(forKey: lang) != nil {
            if meta.bucketCounts.isEmpty, let coreRoot = try? corePacksDirectory() {
                cachedPackMetadata = nil
                try? fm.removeItem(at: coreRoot.appendingPathComponent(Self.packMetadataFileName))
            } else {
                persistPackMetadataLocked(meta)
            }
        }
    }

    /// Collects speaker attribution entries from Stage 1 and Stage 2 packs using zero-copy
    /// `VpackReader.openVerified(mappedData:)` (reads header + lightweight speaker table only).
    func collectAllAttributionEntries() -> [PronunciationAttributionEntry] {
        var seen = Set<PronunciationAttributionEntry>()
        for lang in installedCorePackLanguages() {
            if let loaded = loadCorePack(language: lang) {
                for speaker in loaded.reader.speakers {
                    seen.insert(
                        PronunciationAttributionEntry(
                            language: loaded.reader.header.language,
                            speakerName: speaker.name,
                            source: speaker.source,
                            licenseSPDX: speaker.license.spdxLabel,
                            baseURL: speaker.baseURL
                        )
                    )
                }
            }
        }
        if let root = try? bucketCacheDirectory() {
            for rel in cachedBucketRelativePaths() {
                let url = root.appendingPathComponent(rel)
                if let data = try? Data(contentsOf: url, options: .mappedIfSafe),
                    let reader = try? VpackReader.openVerified(mappedData: data),
                    reader.header.packKind == .bucket
                {
                    for speaker in reader.speakers {
                        seen.insert(
                            PronunciationAttributionEntry(
                                language: reader.header.language,
                                speakerName: speaker.name,
                                source: speaker.source,
                                licenseSPDX: speaker.license.spdxLabel,
                                baseURL: speaker.baseURL
                            )
                        )
                    }
                }
            }
        }
        return seen.sorted { lhs, rhs in
            if lhs.language != rhs.language { return lhs.language < rhs.language }
            if lhs.source != rhs.source { return lhs.source < rhs.source }
            return lhs.speakerName < rhs.speakerName
        }
    }

    private func sweepOrphans(in directory: URL, recursive: Bool, activePaths: Set<String>) -> Int {
        let fm = FileManager.default
        guard
            let items = try? fm.contentsOfDirectory(
                at: directory, includingPropertiesForKeys: [.isDirectoryKey, .isRegularFileKey])
        else {
            return 0
        }
        var removed = 0
        for item in items {
            let isDir = (try? item.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) == true
            if isDir {
                if recursive {
                    removed += sweepOrphans(in: item, recursive: true, activePaths: activePaths)
                }
                continue
            }
            let name = item.lastPathComponent
            if (name.contains(".partial") || name.contains(".tmp-")) && !activePaths.contains(item.path) {
                if (try? fm.removeItem(at: item)) != nil {
                    removed += 1
                }
            }
        }
        return removed
    }
}
