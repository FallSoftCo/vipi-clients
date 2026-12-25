import Foundation
import Observation
import VipiCore

/// Shared preference key & reader for automatic cellular language-pack and voice downloads.
/// Lives in `Pronunciation` so lower-layer stores stay acyclic relative to `AppState`.
enum CellularDownloadPreference {
    static let defaultsKey = "allowCellularDownloads"

    static func isAllowed(defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: defaultsKey)
    }
}

/// Ownership: Two-stage privacy-preserving human pronunciation store coordinating:
/// 1. Stage 1 Offline Core Packs (`Application Support/PronunciationPacks/{lang}-core-v1.vpack`),
/// 2. Stage 2 Hybrid `k ≈ 100` CDN Privacy Buckets (`Caches/PronunciationBuckets/`, `<= 30 MB` LRU),
///    gated strictly behind persistent local `VBF1` Bloom filters and `"Offline pronunciations only"`.
/// Threading: `@MainActor @Observable` state publisher; download/install CRC32C verification and
/// LRU index flushes execute off `@MainActor`, while cold disk reads use zero-copy `.mappedIfSafe`
/// `openVerified`.
/// Security: Zero auth headers/cookies on CDN fetches; `clearTransientCache()` wipes Stage 2 LRU
/// buckets while preserving installed-language Blooms, and `resetForAccountDeletion()` wipes all
/// transient buckets, Blooms, cached catalog, and `offlineOnly` state.
@MainActor protocol PronunciationStorage: AnyObject {
    func clearTransientCache()
    func resetForAccountDeletion()
}

@MainActor @Observable final class NativePronunciationStore: PronunciationStorage {
    static let shared = NativePronunciationStore()
    static let offlineOnlyDefaultsKey = "vipi.pronunciation.offlineOnly"
    static let defaultBucketCount = 64
    static let catalogCacheTTLSeconds: TimeInterval = 30 * 60
    static let maxConcurrentStage2Fetches = 8
    static let maxPrefetchBuckets = 16
    static let initialBloomBackoffSeconds: TimeInterval = 30
    static let maxBloomBackoffSeconds: TimeInterval = 300

    @MainActor
    final class InFlightBucketFetch {
        var underlying: Task<Void, Never>?
        private var waiters: [UUID: CheckedContinuation<VpackReader?, Never>] = [:]
        private var completed = false
        private var result: VpackReader?

        func addWaiter(id: UUID, continuation: CheckedContinuation<VpackReader?, Never>) {
            if completed {
                continuation.resume(returning: result)
            } else {
                waiters[id] = continuation
            }
        }

        func cancelWaiter(id: UUID) -> Bool {
            if let cont = waiters.removeValue(forKey: id) {
                cont.resume(returning: nil)
            }
            if !completed && waiters.isEmpty {
                completed = true
                underlying?.cancel()
                return true
            }
            return false
        }

        func finish(with reader: VpackReader?) {
            guard !completed else { return }
            completed = true
            result = reader
            let pending = waiters
            waiters.removeAll()
            for cont in pending.values {
                cont.resume(returning: reader)
            }
        }
    }

    let storage: NativePronunciationStorage
    let cdnClient: PronunciationCdnClient
    let defaults: UserDefaults

    private(set) var corePackStates: [String: PronunciationPackState] = [:]
    private(set) var revision: Int = 0
    var offlineOnly: Bool {
        didSet {
            defaults.set(offlineOnly, forKey: Self.offlineOnlyDefaultsKey)
            if offlineOnly {
                cancelInFlightNetworkWorkForOfflineOnly()
            }
            if let studio = resolvedCompanionStudio(), studio.offlineOnly != offlineOnly {
                studio.offlineOnly = offlineOnly
            }
            if let phrases = resolvedCompanionStudioPhrases(), phrases.offlineOnly != offlineOnly {
                phrases.offlineOnly = offlineOnly
            }
            revision += 1
        }
    }

    @ObservationIgnored var coreReaders: [String: VpackReader] = [:]
    @ObservationIgnored var bloomFilters: [String: VpackBloomFilter] = [:]
    @ObservationIgnored var bucketReaders: [String: VpackReader] = [:]
    @ObservationIgnored var bucketReaderOrder: [String] = []
    @ObservationIgnored var bucketCounts: [String: Int] = [:]
    @ObservationIgnored var bucketUrlTemplates: [String: String] = [:]
    @ObservationIgnored var inFlightBucketFetches: [String: InFlightBucketFetch] = [:]
    @ObservationIgnored var inFlightBloomRehydrations: [String: Task<VpackBloomFilter?, Never>] = [:]
    @ObservationIgnored var inFlightCoreRefreshes: [String: Task<Void, Never>] = [:]
    @ObservationIgnored var bloomRehydrateBackoffUntil: [String: TimeInterval] = [:]
    @ObservationIgnored var bloomRehydrateFailureCount: [String: Int] = [:]
    @ObservationIgnored var activeCoreDownloads: [String: Task<Void, Never>] = [:]
    @ObservationIgnored var automaticCoreDownloads: Set<String> = []
    @ObservationIgnored var downloadEpochs: [String: UInt64] = [:]
    @ObservationIgnored var hydratedLanguages: Set<String> = []
    @ObservationIgnored var cachedCatalog: (manifest: VpackCatalogManifest, fetchedAtUptime: TimeInterval)?
    @ObservationIgnored var companionStudioStore: NativePronunciationStore?
    @ObservationIgnored var companionStudioPhrasesStore: NativePronunciationStore?
    @ObservationIgnored let clock: @MainActor () -> TimeInterval
    @ObservationIgnored let networkCheck: @Sendable (Bool) async -> Bool

    var isStudioPhrases: Bool { storage.isStudioPhrases || cdnClient.isStudioPhrases }

    func resolvedCompanionStudio() -> NativePronunciationStore? {
        if storage.allowStudio || cdnClient.allowStudio { return nil }
        if let companionStudioStore { return companionStudioStore }
        return self === Self.shared ? StudioVoiceStore.shared.store : nil
    }

    func resolvedCompanionStudioPhrases() -> NativePronunciationStore? {
        if storage.allowStudio || cdnClient.allowStudio { return nil }
        if let companionStudioPhrasesStore { return companionStudioPhrasesStore }
        return self === Self.shared ? StudioPhrasesStore.shared.store : nil
    }

    private static let maxInMemoryBuckets = 16

    var hasCachedCatalog: Bool { cachedCatalog != nil }

    /// Returns the published Core Pack byte size from the cached signed catalog when available.
    func catalogCorePackBytes(for language: String) -> Int64? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        return cachedCatalog?.manifest.entry(for: code)?.corePack.bytes
    }

    init(
        storage: NativePronunciationStorage = NativePronunciationStorage(),
        cdnClient: PronunciationCdnClient = PronunciationCdnClient(),
        defaults: UserDefaults = .standard,
        clock: @escaping @MainActor () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        networkCheck: (@Sendable (Bool) async -> Bool)? = nil
    ) {
        self.storage = storage
        self.cdnClient = cdnClient
        self.defaults = defaults
        self.clock = clock
        if let networkCheck {
            self.networkCheck = networkCheck
        } else {
            let monitor = NeuralVoiceNetworkMonitor()
            self.networkCheck = { allowCellular in await monitor.canDownload(allowCellular: allowCellular) }
        }
        self.offlineOnly = defaults.bool(forKey: Self.offlineOnlyDefaultsKey)
        let storeStorage = storage
        Task.detached(priority: .utility) {
            _ = storeStorage.sweepOrphanTemporaryFiles()
        }
    }

    // MARK: - Stage 1 Core Pack Management

    func corePackState(for language: String) -> PronunciationPackState {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return .idle }
        hydrateCorePackIfNeeded(code)
        return corePackStates[code] ?? .idle
    }

    /// Returns `true` if a Stage 1 Core Pack is already installed in memory or on disk.
    func isCorePackInstalled(for language: String) -> Bool {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return false }
        if coreReaders[code] != nil { return true }
        if case .installed = corePackStates[code] { return true }
        hydrateCorePackIfNeeded(code)
        return storage.hasCorePackFile(language: code)
    }

    /// Returns `true` if either a human (`v1/`), companion Studio Voice (`studio-v1/`), or
    /// companion Studio Phrases (`studio-phrases-v1/`) Core Pack is installed for `language`.
    func hasAnyCorePackInstalled(for language: String) -> Bool {
        isCorePackInstalled(for: language)
            || (resolvedCompanionStudio()?.isCorePackInstalled(for: language) ?? false)
            || (resolvedCompanionStudioPhrases()?.isCorePackInstalled(for: language) ?? false)
    }

    func warmLanguage(_ language: String) async {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return }
        let storage = self.storage
        let loaded = await Task.detached(priority: .utility) {
            let core = storage.loadCorePack(language: code)
            let bloom = storage.loadBloomFilter(language: code)
            let count = storage.bucketCount(for: code)
            let template = storage.bucketUrlTemplate(for: code)
            return (core, bloom, count, template)
        }.value
        guard !Task.isCancelled else { return }
        hydratedLanguages.insert(code)
        if let core = loaded.0 {
            coreReaders[code] = core.reader
            corePackStates[code] = .installed(termCount: core.reader.header.termCount, bytes: core.bytes)
        } else if activeCoreDownloads[code] == nil {
            coreReaders.removeValue(forKey: code)
            if corePackStates[code] != .unavailable {
                corePackStates[code] = .idle
            }
        }
        if let bloom = loaded.1 {
            bloomFilters[code] = bloom
        }
        if let count = loaded.2, PronunciationCatalogParser.isValidBucketCount(count) {
            bucketCounts[code] = count
        }
        if let template = loaded.3 {
            bucketUrlTemplates[code] = template
        }
    }

    @discardableResult
    func installCorePackData(_ data: Data, language: String, expectedSha256: String? = nil) throws -> VpackReader {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let installed = try storage.installVerifiedCorePackData(data, language: code, expectedSha256: expectedSha256)
        hydratedLanguages.insert(code)
        coreReaders[code] = installed.reader
        corePackStates[code] = .installed(termCount: installed.reader.header.termCount, bytes: installed.bytes)
        bloomRehydrateBackoffUntil.removeValue(forKey: code)
        bloomRehydrateFailureCount.removeValue(forKey: code)
        revision += 1
        return installed.reader
    }

    @discardableResult
    func installBloomFilterData(
        _ data: Data,
        language: String,
        bucketCount: Int,
        expectedErasureGeneration: UInt64? = nil
    ) throws -> VpackBloomFilter {
        try Task.checkCancellation()
        guard PronunciationCatalogParser.isValidBucketCount(bucketCount) else {
            throw PronunciationCatalogError.invalidBucketCount
        }
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let filter = try storage.storeBloomFilter(
            data,
            language: code,
            bucketCount: bucketCount,
            expectedErasureGeneration: expectedErasureGeneration
        )
        bloomFilters[code] = filter
        bucketCounts[code] = bucketCount
        bloomRehydrateBackoffUntil.removeValue(forKey: code)
        bloomRehydrateFailureCount.removeValue(forKey: code)
        revision += 1
        return filter
    }

    func setBucketCount(_ count: Int, for language: String) {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty, PronunciationCatalogParser.isValidBucketCount(count) else { return }
        bucketCounts[code] = count
        storage.setBucketCount(count, for: code)
    }

    func bucketCount(for language: String) -> Int {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if let cached = bucketCounts[code], PronunciationCatalogParser.isValidBucketCount(cached) {
            return cached
        }
        if let stored = storage.bucketCount(for: code), PronunciationCatalogParser.isValidBucketCount(stored) {
            bucketCounts[code] = stored
            return stored
        }
        hydrateCorePackIfNeeded(code)
        return Self.defaultBucketCount
    }

    /// Wi-Fi-friendly, non-blocking, idempotent automatic Core Pack download used by onboarding,
    /// practice-language switching, and `LanguageDownloadView`. Strictly honors `offlineOnly`,
    /// deduplicates installed/in-flight requests, and safely swallows transient offline errors.
    @discardableResult
    func startCorePackDownload(for language: String, allowCellular: Bool = false) -> Bool {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty, !offlineOnly else { return false }
        if let studio = resolvedCompanionStudio() {
            _ = studio.startCorePackDownload(for: code, allowCellular: allowCellular)
        }
        if let phrases = resolvedCompanionStudioPhrases() {
            _ = phrases.startCorePackDownload(for: code, allowCellular: allowCellular)
        }
        if isCorePackInstalled(for: code) { return false }
        if corePackStates[code] == .unavailable && hasFreshCachedCatalog() { return false }
        if activeCoreDownloads[code] != nil { return true }
        return beginCorePackDownload(code: code, allowCellular: allowCellular, automatic: true)
    }

    /// User-initiated Core Pack download from Settings.
    @discardableResult
    func startCorePackDownload(language: String) -> Bool {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return false }
        if let studio = resolvedCompanionStudio() {
            _ = studio.startCorePackDownload(for: code, allowCellular: true)
        }
        if let phrases = resolvedCompanionStudioPhrases() {
            _ = phrases.startCorePackDownload(for: code, allowCellular: true)
        }
        if case .installed = corePackStates[code] { return false }
        if activeCoreDownloads[code] != nil { return true }
        return beginCorePackDownload(code: code, allowCellular: true, automatic: false)
    }

    /// Checks whether `language` is published in the signed catalog so Settings can show an
    /// explicit unavailable / coming-soon state instead of a misleading download button.
    func refreshCatalogAvailability(for language: String) async {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty, !offlineOnly, activeCoreDownloads[code] == nil else {
            return
        }
        guard let manifest = try? await fetchCatalogIfNeeded() else { return }
        guard !Task.isCancelled, activeCoreDownloads[code] == nil else { return }
        if isCorePackInstalled(for: code) {
            if let entry = manifest.entry(for: code) {
                reconcileInstalledLanguage(code, entry: entry)
            }
            return
        }
        if manifest.entry(for: code) == nil {
            if corePackStates[code] != .unavailable {
                corePackStates[code] = .unavailable
                revision += 1
            }
        } else {
            if corePackStates[code] == .unavailable {
                corePackStates[code] = .idle
            }
            revision += 1
        }
    }

    private func beginCorePackDownload(code: String, allowCellular: Bool, automatic: Bool) -> Bool {
        let epoch = bumpDownloadEpoch(for: code)
        hydratedLanguages.insert(code)
        corePackStates[code] = .downloading(progress: 0)
        if automatic {
            automaticCoreDownloads.insert(code)
        } else {
            automaticCoreDownloads.remove(code)
        }

        let storage = self.storage
        let client = self.cdnClient
        let networkCheck = self.networkCheck

        let task = Task { @MainActor [weak self] in
            defer {
                if let self, self.downloadEpochs[code] == epoch {
                    self.activeCoreDownloads.removeValue(forKey: code)
                    self.automaticCoreDownloads.remove(code)
                }
            }
            do {
                guard let self else { return }
                let existing = await Task.detached(priority: .utility) {
                    storage.loadCorePack(language: code)
                }.value
                if let existing {
                    guard !Task.isCancelled, self.downloadEpochs[code] == epoch else { return }
                    self.coreReaders[code] = existing.reader
                    self.corePackStates[code] = .installed(
                        termCount: existing.reader.header.termCount, bytes: existing.bytes)
                    self.revision += 1
                    return
                }
                if automatic || !allowCellular {
                    let allowed = await networkCheck(allowCellular)
                    guard !Task.isCancelled, self.downloadEpochs[code] == epoch else { return }
                    guard allowed else {
                        self.corePackStates[code] = .idle
                        return
                    }
                }
                let manifest = try await self.fetchCatalogIfNeeded(allowCellular: allowCellular)
                guard !Task.isCancelled, self.downloadEpochs[code] == epoch else { return }
                // Fail closed when the language is absent from the signed catalog: never download unpinned packs.
                guard let entry = manifest.entry(for: code) else {
                    throw PronunciationCdnError.languageUnavailable(code)
                }
                let packPath = entry.corePack.path
                let expectedBytes = entry.corePack.bytes
                let expectedSha256 = entry.corePack.sha256

                let tempURL = FileManager.default.temporaryDirectory
                    .appendingPathComponent("vipi-core-\(code)-\(UUID().uuidString).partial")
                defer { try? FileManager.default.removeItem(at: tempURL) }

                try await client.downloadCorePack(
                    relativePath: packPath,
                    to: tempURL,
                    expectedBytes: expectedBytes,
                    expectedSha256: expectedSha256,
                    allowCellular: allowCellular,
                    onProgress: { [weak self] received in
                        let denom = Double(max(1, expectedBytes))
                        let fraction = min(max(Double(received) / denom, 0), 1)
                        Task { @MainActor [weak self] in
                            guard let self, self.downloadEpochs[code] == epoch else { return }
                            self.corePackStates[code] = .downloading(progress: fraction)
                        }
                    }
                )
                guard !Task.isCancelled, self.downloadEpochs[code] == epoch else { return }

                let installed = try await Task.detached(priority: .utility) {
                    try storage.installVerifiedCorePack(
                        from: tempURL, language: code, expectedSha256: expectedSha256)
                }.value
                guard !Task.isCancelled, self.downloadEpochs[code] == epoch else { return }

                self.coreReaders[code] = installed.reader
                self.corePackStates[code] = .installed(
                    termCount: installed.reader.header.termCount, bytes: installed.bytes)

                self.setBucketCount(entry.buckets.numBuckets, for: code)
                self.bucketUrlTemplates[code] = entry.buckets.urlTemplate
                storage.recordCorePackMetadata(
                    language: code,
                    sha256: expectedSha256,
                    packRevision: entry.packRevision,
                    bucketCount: entry.buckets.numBuckets,
                    urlTemplate: entry.buckets.urlTemplate
                )
                if let bloomSpec = entry.bloom {
                    await self.fetchAndInstallBloom(
                        bloomSpec,
                        code: code,
                        entry: entry,
                        epoch: epoch,
                        allowCellular: allowCellular
                    )
                }
                self.revision += 1
            } catch is CancellationError {
                if let self, self.downloadEpochs[code] == epoch {
                    self.corePackStates[code] = .idle
                }
            } catch PronunciationCdnError.languageUnavailable {
                if let self, self.downloadEpochs[code] == epoch {
                    self.corePackStates[code] = .unavailable
                    self.revision += 1
                }
            } catch {
                if let self, self.downloadEpochs[code] == epoch {
                    self.corePackStates[code] = automatic ? .idle : .failed
                }
            }
        }
        activeCoreDownloads[code] = task
        return true
    }

    private func fetchAndInstallBloom(
        _ bloomSpec: VpackCatalogBloom,
        code: String,
        entry: VpackCatalogEntry,
        epoch: UInt64,
        allowCellular: Bool
    ) async {
        let bloomGen = storage.currentErasureGeneration()
        guard
            let bloomBytes = try? await cdnClient.fetchBloomFilter(
                language: code,
                relativePath: bloomSpec.path,
                expectedBytes: bloomSpec.bytes,
                expectedSha256: bloomSpec.sha256,
                allowCellular: allowCellular
            )
        else { return }
        guard !Task.isCancelled, downloadEpochs[code] == epoch else { return }
        if (try? installBloomFilterData(
            bloomBytes,
            language: code,
            bucketCount: entry.buckets.numBuckets,
            expectedErasureGeneration: bloomGen
        )) != nil {
            storage.recordBloomMetadata(
                language: code,
                sha256: bloomSpec.sha256,
                bucketCount: entry.buckets.numBuckets,
                urlTemplate: entry.buckets.urlTemplate
            )
        }
    }

    func cancelCorePackDownload(language: String) {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        resolvedCompanionStudio()?.cancelCorePackDownload(language: code)
        resolvedCompanionStudioPhrases()?.cancelCorePackDownload(language: code)
        _ = bumpDownloadEpoch(for: code)
        automaticCoreDownloads.remove(code)
        activeCoreDownloads.removeValue(forKey: code)?.cancel()
        if case .installed = corePackStates[code] { return }
        corePackStates[code] = .idle
    }

    /// Removes a downloaded Core Pack along with its persistent Bloom filter, cached Stage 2
    /// buckets (`PronunciationBuckets/{lang}/`), and all in-memory readers for that language.
    func deleteCorePack(for language: String) async {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return }
        if let studio = resolvedCompanionStudio() {
            await studio.deleteCorePack(for: code)
        }
        if let phrases = resolvedCompanionStudioPhrases() {
            await phrases.deleteCorePack(for: code)
        }
        let epoch = bumpDownloadEpoch(for: code)
        automaticCoreDownloads.remove(code)
        let running = activeCoreDownloads.removeValue(forKey: code)
        running?.cancel()
        await running?.value

        inFlightBloomRehydrations.removeValue(forKey: code)?.cancel()
        inFlightCoreRefreshes.removeValue(forKey: code)?.cancel()
        bloomRehydrateBackoffUntil.removeValue(forKey: code)
        bloomRehydrateFailureCount.removeValue(forKey: code)

        let prefix = "\(code):"
        for (key, fetch) in inFlightBucketFetches where key.hasPrefix(prefix) {
            inFlightBucketFetches.removeValue(forKey: key)
            fetch.underlying?.cancel()
            fetch.finish(with: nil)
        }
        coreReaders.removeValue(forKey: code)
        bloomFilters.removeValue(forKey: code)
        bucketCounts.removeValue(forKey: code)
        bucketUrlTemplates.removeValue(forKey: code)
        for key in Array(bucketReaders.keys) where key.hasPrefix(prefix) {
            bucketReaders.removeValue(forKey: key)
        }
        bucketReaderOrder.removeAll { $0.hasPrefix(prefix) }

        let storage = self.storage
        if downloadEpochs[code] == epoch {
            await Task.detached(priority: .utility) {
                try? storage.removeLanguageData(language: code)
            }.value
            hydratedLanguages.insert(code)
            corePackStates[code] = .idle
            revision += 1
        }
    }

    func removeCorePack(language: String) async {
        await deleteCorePack(for: language)
    }

    // MARK: - Strict Exact-Before-Fallback Privacy-Preserving Lookup

    /// Local zero-network lookup on `@MainActor`:
    /// Stage 1 Core Pack -> Stage 2 RAM LRU -> Stage 2 Disk LRU (zero-copy `.mappedIfSafe` `openVerified`).
    /// Strictly evaluates each candidate across all local stages before any fallback candidate so
    /// Stage 1 can never shadow an exact Stage 2 match.
    func cachedLookupTerm(rawText: String, language: String) -> PronunciationTermMatch? {
        let human = cachedLookupTermSelf(rawText: rawText, language: language)
        let phrases: PronunciationTermMatch?
        if !isStudioPhrases && StudioPhrasesStore.isEligiblePhrase(rawText, language: language) {
            phrases = resolvedCompanionStudioPhrases()?.cachedLookupTermSelf(rawText: rawText, language: language)
        } else {
            phrases = nil
        }
        let studio = resolvedCompanionStudio()?.cachedLookupTermSelf(rawText: rawText, language: language)
        return Self.mergeTermMatches(Self.mergeTermMatches(human, phrases), studio)
    }

    func cachedLookupTermSelf(rawText: String, language: String) -> PronunciationTermMatch? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        guard !candidates.isEmpty else { return nil }

        let core = loadCoreReaderIfPresent(for: code)
        let count = bucketCount(for: code)

        for candidate in candidates {
            // Step 1: Stage 1 exact local Core Pack.
            let coreMatch: PronunciationTermMatch?
            if let core, let term = core.lookup(candidate) {
                coreMatch = PronunciationTermMatch(language: code, term: term, reader: core, stage: .corePack)
            } else {
                coreMatch = nil
            }
            if let coreMatch, !isStudioPhrases {
                return coreMatch
            }
            // Step 2: Stage 2 in-memory LRU bucket cache or cold disk bucket cache.
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            let bucketMatch: PronunciationTermMatch?
            if let reader = loadInMemoryBucketReader(language: code, bucketHex: hex) {
                bucketMatch = reader.lookup(candidate).map {
                    PronunciationTermMatch(language: code, term: $0, reader: reader, stage: .bucketCache)
                }
            } else if let diskReader = storage.loadCachedBucket(language: code, bucketHex: hex) {
                let key = "\(code):\(hex.lowercased())"
                storeMemoryBucket(key: key, reader: diskReader)
                bucketMatch = diskReader.lookup(candidate).map {
                    PronunciationTermMatch(language: code, term: $0, reader: diskReader, stage: .bucketCache)
                }
            } else {
                bucketMatch = nil
            }
            if isStudioPhrases {
                if let merged = Self.mergeCoreAndBucketMatch(core: coreMatch, bucket: bucketMatch) {
                    return merged
                }
            } else if let bucketMatch {
                return bucketMatch
            }
        }
        return nil
    }

    static func mergeTermMatches(
        _ primary: PronunciationTermMatch?,
        _ secondary: PronunciationTermMatch?
    ) -> PronunciationTermMatch? {
        guard let primary else { return secondary }
        guard let secondary else { return primary }
        return PronunciationTermMatch(
            language: primary.language,
            term: primary.term,
            reader: primary.reader,
            stage: primary.stage,
            extraClips: primary.extraClips + secondary.allClips
        )
    }

    static func mergeCoreAndBucketMatch(
        core: PronunciationTermMatch?,
        bucket: PronunciationTermMatch?
    ) -> PronunciationTermMatch? {
        guard let core else { return bucket }
        guard let bucket else { return core }
        var seen = Set<String>()
        for ref in bucket.allClips {
            seen.insert("\(ref.speaker.name)|\(ref.clip.sourceSlug)|\(ref.clip.accentCode)")
        }
        var extras: [PronunciationClipRef] = []
        for ref in core.allClips {
            let key = "\(ref.speaker.name)|\(ref.clip.sourceSlug)|\(ref.clip.accentCode)"
            if seen.insert(key).inserted {
                extras.append(ref)
            }
        }
        if extras.isEmpty { return bucket }
        return PronunciationTermMatch(
            language: bucket.language,
            term: bucket.term,
            reader: bucket.reader,
            stage: bucket.stage,
            extraClips: bucket.extraClips + extras
        )
    }

    /// Full 4-step privacy-preserving lookup:
    /// 1. Stage 1 Core Pack (0 network)
    /// 2. Stage 2 Local LRU Cache (RAM + zero-copy disk `.mappedIfSafe` `openVerified`, 0 network)
    /// 3. Local `VBF1` Bloom filter (with lazy re-hydration if missing while Core Pack is installed) + `!offlineOnly`
    /// 4. Cancellable anonymous `k ≈ 100` CDN bucket fetch -> CRC32C/license validation -> atomic LRU write
    func lookupTerm(rawText: String, language: String, allowNetwork: Bool = true) async -> PronunciationTermMatch? {
        let human = await lookupTermSelf(rawText: rawText, language: language, allowNetwork: allowNetwork)
        let phrases: PronunciationTermMatch?
        if !isStudioPhrases && StudioPhrasesStore.isEligiblePhrase(rawText, language: language),
            let phraseStore = resolvedCompanionStudioPhrases()
        {
            phrases = await phraseStore.lookupTermSelf(
                rawText: rawText, language: language, allowNetwork: allowNetwork)
        } else {
            phrases = nil
        }
        let studioHit: PronunciationTermMatch?
        if let studio = resolvedCompanionStudio() {
            studioHit = await studio.lookupTermSelf(
                rawText: rawText, language: language, allowNetwork: allowNetwork)
        } else {
            studioHit = nil
        }
        return Self.mergeTermMatches(Self.mergeTermMatches(human, phrases), studioHit)
    }

    func lookupTermSelf(rawText: String, language: String, allowNetwork: Bool = true) async -> PronunciationTermMatch? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        if !hydratedLanguages.contains(code) {
            await warmLanguage(code)
            if Task.isCancelled { return nil }
        }
        let local = cachedLookupTermSelf(rawText: rawText, language: code)
        if let local, !isStudioPhrases || local.allClips.count >= 2 {
            return local
        }

        guard allowNetwork && !offlineOnly && !Task.isCancelled else { return local }
        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        guard !candidates.isEmpty else { return local }

        let bloom: VpackBloomFilter
        if let loaded = loadBloomFilterIfPresent(for: code) {
            bloom = loaded
        } else if let rehydrated = await rehydrateBloomIfNeeded(for: code) {
            bloom = rehydrated
        } else {
            return local
        }
        guard !Task.isCancelled else { return local }

        let count = bucketCount(for: code)
        let bloomHits = candidates.filter { bloom.mightContain(language: code, canonicalKey: $0) }
        guard !bloomHits.isEmpty else { return local }

        var triedBuckets = Set<String>()
        for candidate in bloomHits {
            if Task.isCancelled { return local }
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            if triedBuckets.insert(hex).inserted {
                if let reader = await fetchAndCacheBucket(language: code, bucketHex: hex),
                    let term = reader.lookup(candidate)
                {
                    let fetched = PronunciationTermMatch(
                        language: code, term: term, reader: reader, stage: .bucketFetched)
                    return isStudioPhrases
                        ? Self.mergeCoreAndBucketMatch(core: local, bucket: fetched) : fetched
                }
            } else if let reader = loadInMemoryBucketReader(language: code, bucketHex: hex),
                let term = reader.lookup(candidate)
            {
                let cached = PronunciationTermMatch(
                    language: code, term: term, reader: reader, stage: .bucketCache)
                return isStudioPhrases
                    ? Self.mergeCoreAndBucketMatch(core: local, bucket: cached) : cached
            }
        }
        return local
    }

    // MARK: - Atomic Privacy Erasure & Attribution Registry

    /// Evicts in-memory Stage 2 `VpackReader` mmaps and cached catalog metadata under OS memory
    /// pressure without deleting disk caches.
    func evictInMemoryBucketReaders() {
        bucketReaders.removeAll()
        bucketReaderOrder.removeAll()
        cachedCatalog = nil
        resolvedCompanionStudio()?.evictInMemoryBucketReaders()
        resolvedCompanionStudioPhrases()?.evictInMemoryBucketReaders()
    }

    func clearOfflineOnlyPreference() {
        defaults.removeObject(forKey: Self.offlineOnlyDefaultsKey)
    }

    // MARK: - Internal Helpers Shared With Prefetch Extension

    func loadCoreReaderIfPresent(for code: String) -> VpackReader? {
        if let cached = coreReaders[code] { return cached }
        hydrateCorePackIfNeeded(code)
        return nil
    }

    func loadBloomFilterIfPresent(for code: String) -> VpackBloomFilter? {
        if let cached = bloomFilters[code] { return cached }
        if let loaded = storage.loadBloomFilter(language: code) {
            bloomFilters[code] = loaded
            return loaded
        }
        hydrateCorePackIfNeeded(code)
        return nil
    }

    func loadInMemoryBucketReader(language: String, bucketHex: String) -> VpackReader? {
        let key = "\(language):\(bucketHex.lowercased())"
        guard let cached = bucketReaders[key] else { return nil }
        touchMemoryBucket(key)
        storage.touchBucket(language: language, bucketHex: bucketHex, bytes: Int64(cached.header.totalBytes))
        return cached
    }

    func storeMemoryBucket(key: String, reader: VpackReader) {
        bucketReaders[key] = reader
        touchMemoryBucket(key)
        while bucketReaderOrder.count > Self.maxInMemoryBuckets, let oldest = bucketReaderOrder.first {
            bucketReaderOrder.removeFirst()
            bucketReaders.removeValue(forKey: oldest)
        }
    }

    func touchMemoryBucket(_ key: String) {
        bucketReaderOrder.removeAll { $0 == key }
        bucketReaderOrder.append(key)
    }

    func setCorePackState(_ state: PronunciationPackState, for code: String) {
        corePackStates[code] = state
    }

    func bumpRevision() {
        revision += 1
    }

    func evictInMemoryBucketReader(key: String) {
        bucketReaders.removeValue(forKey: key)
        bucketReaderOrder.removeAll { $0 == key }
    }

    func bumpDownloadEpoch(for code: String) -> UInt64 {
        let next = (downloadEpochs[code] ?? 0) &+ 1
        downloadEpochs[code] = next
        return next
    }
}
