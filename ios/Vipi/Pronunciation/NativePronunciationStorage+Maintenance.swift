import Foundation
import VipiCore

struct PronunciationAttributionEntry: Sendable, Equatable, Hashable, Identifiable {
    let language: String
    let speakerName: String
    let source: String
    let license: VpackLicense
    let baseURL: String

    var licenseSPDX: String { license.spdxLabel }
    var licenseURL: String { license.legalURL }
    var displaySource: String {
        PronunciationAttributionFormatter.displaySource(source: source, license: license, baseURL: baseURL)
    }
    var languageDisplayName: String {
        PronunciationAttributionFormatter.languageDisplayName(for: language)
    }

    init(
        language: String,
        speakerName: String,
        source: String,
        license: VpackLicense,
        baseURL: String
    ) {
        self.language = language
        self.speakerName = speakerName
        self.source = source
        self.license = license
        self.baseURL = PronunciationAttributionFormatter.normalizedBaseURL(baseURL)
    }

    var id: String {
        "\(language)|\(source)|\(speakerName)|\(licenseSPDX)|\(baseURL)"
    }
}

/// Canonical attribution metadata formatting, URL sanitization, and Wikimedia bare-prefix normalization
/// for open-licensed human pronunciation speakers.
enum PronunciationAttributionFormatter: Sendable {
    static let cdnFullNoticesURLString = "https://voices.mambovipi.app/v1/THIRD_PARTY_AUDIO_NOTICES.json"

    static func normalizedBaseURL(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }
        let lowered = trimmed.lowercased()
        if lowered == "https://commons.wikimedia.org/wiki/file:"
            || lowered == "http://commons.wikimedia.org/wiki/file:"
            || lowered == "https://commons.wikimedia.org/wiki/file:/"
            || lowered == "http://commons.wikimedia.org/wiki/file:/"
            || lowered == "https://commons.wikimedia.org/wiki/special:filepath"
            || lowered == "http://commons.wikimedia.org/wiki/special:filepath"
            || lowered == "https://commons.wikimedia.org/wiki/special:filepath/"
            || lowered == "http://commons.wikimedia.org/wiki/special:filepath/"
        {
            return "https://commons.wikimedia.org/"
        }
        return trimmed
    }

    static func displaySource(source: String, license: VpackLicense, baseURL: String) -> String {
        let trimmed = source.trimmingCharacters(in: .whitespacesAndNewlines)
        let slug = trimmed.lowercased()
        let urlLower = baseURL.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        switch slug {
        case "commons_studio":
            return "Wikimedia Commons"
        case "lingualibre_wikipa":
            return "Lingua Libre / WikIPA"
        case "lingualibre":
            return "Lingua Libre"
        case "wiktionary_commons":
            return "Wiktionary / Wikimedia Commons"
        case "shtooka_swac":
            return "Shtooka"
        case "common_voice":
            return "Mozilla Common Voice"
        case "fleurs":
            return "Google FLEURS"
        case "tatoeba":
            return "Tatoeba"
        case "cv_extracted":
            if license == .ccBy4_0 || urlLower.contains("fleurs") {
                return "Google FLEURS (Word-Extracted)"
            }
            if license == .cc0_1_0 || urlLower.contains("commonvoice") {
                return "Mozilla Common Voice (Word-Extracted)"
            }
            return "Open-Licensed Speech (Word-Extracted)"
        default:
            return trimmed.isEmpty ? "Open-licensed audio" : trimmed
        }
    }

    static func languageDisplayName(for code: String) -> String {
        let canonical = PronunciationTextNormalizer.canonicalizeLanguage(code)
        guard !canonical.isEmpty else { return code.uppercased() }
        if VipiLanguage.initial.contains(where: { $0.id == canonical }) {
            return VipiLanguage.named(canonical).localizedName
        }
        let locale = Bundle.main.preferredLocalizations.first.map { Locale(identifier: $0) } ?? .current
        return locale.localizedString(forLanguageCode: canonical) ?? canonical.uppercased()
    }

    static func allowedAttributionURL(_ raw: String) -> URL? {
        let normalized = normalizedBaseURL(raw)
        guard !normalized.isEmpty,
            let url = URL(string: normalized),
            let scheme = url.scheme?.lowercased(),
            scheme == "https" || scheme == "http",
            let host = url.host,
            !host.isEmpty
        else { return nil }
        return url
    }
}

/// Maintenance, selective erasure, orphan sweep, and attribution registry helpers for
/// `NativePronunciationStorage`.
extension NativePronunciationStorage {
    func bucketUrlTemplate(for language: String) -> String? {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        return readPackMetadataLocked().urlTemplates[lang]
    }

    func setBucketUrlTemplate(_ template: String, for language: String) {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty, template.contains("{bucket_hex}") else { return }
        lock.lock()
        defer { lock.unlock() }
        var meta = readPackMetadataLocked()
        meta.urlTemplates[lang] = template
        persistPackMetadataLocked(meta)
    }

    func installedCorePackSha256(for language: String) -> String? {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        return readPackMetadataLocked().corePackSha256s[lang]
    }

    func installedCorePackRevision(for language: String) -> UInt32? {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        return readPackMetadataLocked().corePackRevisions[lang]
    }

    func installedBloomSha256(for language: String) -> String? {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        return readPackMetadataLocked().bloomSha256s[lang]
    }

    func recordCorePackMetadata(
        language: String,
        sha256: String?,
        packRevision: UInt32?,
        bucketCount: Int?,
        urlTemplate: String?
    ) {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty else { return }
        lock.lock()
        defer { lock.unlock() }
        var meta = readPackMetadataLocked()
        if let sha256 { meta.corePackSha256s[lang] = sha256.lowercased() }
        if let packRevision { meta.corePackRevisions[lang] = packRevision }
        if let bucketCount, PronunciationCatalogParser.isValidBucketCount(bucketCount) {
            meta.bucketCounts[lang] = bucketCount
            var index = readLRUIndexLocked()
            index.bucketCounts[lang] = bucketCount
            persistLRUIndexLocked(index)
        }
        if let urlTemplate, urlTemplate.contains("{bucket_hex}") {
            meta.urlTemplates[lang] = urlTemplate
        }
        persistPackMetadataLocked(meta)
    }

    func recordBloomMetadata(
        language: String,
        sha256: String?,
        bucketCount: Int?,
        urlTemplate: String?
    ) {
        let lang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !lang.isEmpty else { return }
        lock.lock()
        defer { lock.unlock() }
        var meta = readPackMetadataLocked()
        if let sha256 { meta.bloomSha256s[lang] = sha256.lowercased() }
        if let bucketCount, PronunciationCatalogParser.isValidBucketCount(bucketCount) {
            meta.bucketCounts[lang] = bucketCount
            var index = readLRUIndexLocked()
            index.bucketCounts[lang] = bucketCount
            persistLRUIndexLocked(index)
        }
        if let urlTemplate, urlTemplate.contains("{bucket_hex}") {
            meta.urlTemplates[lang] = urlTemplate
        }
        persistPackMetadataLocked(meta)
    }

    func hasCachedBucket(language: String, bucketHex: String) -> Bool {
        guard let url = try? bucketURL(language: language, bucketHex: bucketHex) else { return false }
        return FileManager.default.fileExists(atPath: url.path)
    }

    func cachedBucketLanguages() -> [String] {
        var langs = Set<String>()
        for rel in cachedBucketRelativePaths() {
            if let first = rel.split(separator: "/", maxSplits: 1).first, !first.isEmpty {
                langs.insert(String(first))
            }
        }
        return langs.sorted()
    }

    /// Wipes cached Stage 2 buckets for a single language (e.g., when catalog `num_buckets` or
    /// `url_template` changes) without touching the installed Core Pack or Bloom filter.
    func clearCachedBuckets(for language: String) {
        guard let lang = try? sanitizeLanguage(language) else { return }
        let fm = FileManager.default
        lock.lock()
        defer { lock.unlock() }
        guard let bucketRoot = try? bucketCacheDirectory() else { return }
        let langDir = bucketRoot.appendingPathComponent(lang, isDirectory: true)
        if fm.fileExists(atPath: langDir.path) {
            try? fm.removeItem(at: langDir)
        }
        var index = readLRUIndexLocked()
        let prefix = "\(lang)/"
        if index.entries.keys.contains(where: { $0.hasPrefix(prefix) }) {
            index.entries = index.entries.filter { !$0.key.hasPrefix(prefix) }
            persistLRUIndexLocked(index)
        }
    }

    /// Sweeps orphaned `.partial*` and `.tmp-*` staging files left behind by SIGKILL/OOM
    /// inside `PronunciationPacks/` and `PronunciationBuckets/`.
    @discardableResult
    func sweepOrphanTemporaryFiles() -> Int {
        lock.lock()
        defer { lock.unlock() }
        let activePaths = activeTempFilePaths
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
        erasureGeneration &+= 1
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
        let filteredCounts = meta.bucketCounts.filter { installed.contains($0.key) }
        let filteredTemplates = meta.urlTemplates.filter { installed.contains($0.key) }
        let filteredCoreShas = meta.corePackSha256s.filter { installed.contains($0.key) }
        let filteredCoreRevs = meta.corePackRevisions.filter { installed.contains($0.key) }
        let filteredBloomShas = meta.bloomSha256s.filter { installed.contains($0.key) }
        if filteredCounts != meta.bucketCounts || filteredTemplates != meta.urlTemplates
            || filteredCoreShas != meta.corePackSha256s || filteredCoreRevs != meta.corePackRevisions
            || filteredBloomShas != meta.bloomSha256s
        {
            meta.bucketCounts = filteredCounts
            meta.urlTemplates = filteredTemplates
            meta.corePackSha256s = filteredCoreShas
            meta.corePackRevisions = filteredCoreRevs
            meta.bloomSha256s = filteredBloomShas
            if meta.isEmpty, let coreRoot = try? corePacksDirectory() {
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
        erasureGeneration &+= 1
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

    /// Atomically wipes BOTH the isolated Core Pack directory (`StudioPhrasePacks/`) AND the
    /// Stage-2 bucket directory (`StudioPhraseBuckets/`), invalidating any in-flight writes.
    func wipeAllDiskData() {
        lock.lock()
        defer { lock.unlock() }
        erasureGeneration &+= 1
        pendingFlushWorkItem?.cancel()
        pendingFlushWorkItem = nil
        cachedLRUIndex = nil
        cachedPackMetadata = nil
        lruDirty = false
        let fm = FileManager.default
        if let coreRoot = try? corePacksDirectory(), fm.fileExists(atPath: coreRoot.path) {
            try? fm.removeItem(at: coreRoot)
        }
        if let bucketRoot = try? bucketCacheDirectory(), fm.fileExists(atPath: bucketRoot.path) {
            try? fm.removeItem(at: bucketRoot)
        }
    }

    /// Completely removes one language's Stage 1 Core Pack, persistent Bloom filter, cached Stage 2
    /// bucket directory (`PronunciationBuckets/{lang}/`), and LRU/metadata entries.
    func removeLanguageData(language: String) throws {
        let lang = try sanitizeLanguage(language)
        let fm = FileManager.default
        lock.lock()
        defer { lock.unlock() }
        erasureGeneration &+= 1
        try removeCorePack(language: lang)
        if let bloomURL = try? bloomFilterURL(for: lang), fm.fileExists(atPath: bloomURL.path) {
            try? fm.removeItem(at: bloomURL)
        }
        if let legacyBloom = try? legacyBloomFilterURL(for: lang), fm.fileExists(atPath: legacyBloom.path) {
            try? fm.removeItem(at: legacyBloom)
        }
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
        let removedCount = meta.bucketCounts.removeValue(forKey: lang) != nil
        let removedTemplate = meta.urlTemplates.removeValue(forKey: lang) != nil
        let removedCoreSha = meta.corePackSha256s.removeValue(forKey: lang) != nil
        let removedCoreRev = meta.corePackRevisions.removeValue(forKey: lang) != nil
        let removedBloomSha = meta.bloomSha256s.removeValue(forKey: lang) != nil
        if removedCount || removedTemplate || removedCoreSha || removedCoreRev || removedBloomSha {
            if meta.isEmpty, let coreRoot = try? corePacksDirectory() {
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
                for speaker in loaded.reader.speakers where speaker.license != .studioVoice {
                    seen.insert(
                        PronunciationAttributionEntry(
                            language: loaded.reader.header.language,
                            speakerName: speaker.name,
                            source: speaker.source,
                            license: speaker.license,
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
                    let reader = try? openRuntimeReader(mappedData: data),
                    reader.header.packKind == .bucket
                {
                    for speaker in reader.speakers where speaker.license != .studioVoice {
                        seen.insert(
                            PronunciationAttributionEntry(
                                language: reader.header.language,
                                speakerName: speaker.name,
                                source: speaker.source,
                                license: speaker.license,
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
            if lhs.speakerName != rhs.speakerName { return lhs.speakerName < rhs.speakerName }
            if lhs.licenseSPDX != rhs.licenseSPDX { return lhs.licenseSPDX < rhs.licenseSPDX }
            return lhs.baseURL < rhs.baseURL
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
