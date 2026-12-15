import Foundation
import Observation
import VipiCore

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
@MainActor @Observable final class NativePronunciationStore {
    static let shared = NativePronunciationStore()
    static let offlineOnlyDefaultsKey = "vipi.pronunciation.offlineOnly"
    static let defaultBucketCount = 512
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
    private let defaults: UserDefaults

    private(set) var corePackStates: [String: PronunciationPackState] = [:]
    private(set) var revision: Int = 0
    var offlineOnly: Bool {
        didSet {
            defaults.set(offlineOnly, forKey: Self.offlineOnlyDefaultsKey)
            revision += 1
        }
    }

    @ObservationIgnored var coreReaders: [String: VpackReader] = [:]
    @ObservationIgnored var bloomFilters: [String: VpackBloomFilter] = [:]
    @ObservationIgnored var bucketReaders: [String: VpackReader] = [:]
    @ObservationIgnored var bucketReaderOrder: [String] = []
    @ObservationIgnored var bucketCounts: [String: Int] = [:]
    @ObservationIgnored var inFlightBucketFetches: [String: InFlightBucketFetch] = [:]
    @ObservationIgnored var inFlightBloomRehydrations: [String: Task<VpackBloomFilter?, Never>] = [:]
    @ObservationIgnored var bloomRehydrateBackoffUntil: [String: TimeInterval] = [:]
    @ObservationIgnored var bloomRehydrateFailureCount: [String: Int] = [:]
    @ObservationIgnored var activeCoreDownloads: [String: Task<Void, Never>] = [:]
    @ObservationIgnored var downloadEpochs: [String: UInt64] = [:]
    @ObservationIgnored var hydratedLanguages: Set<String> = []
    @ObservationIgnored var cachedCatalog: (manifest: VpackCatalogManifest, fetchedAtUptime: TimeInterval)?
    @ObservationIgnored let clock: @MainActor () -> TimeInterval
    @ObservationIgnored let networkCheck: @Sendable (Bool) async -> Bool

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

    func warmLanguage(_ language: String) async {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return }
        let storage = self.storage
        let loaded = await Task.detached(priority: .utility) {
            let core = storage.loadCorePack(language: code)
            let bloom = storage.loadBloomFilter(language: code)
            let count = storage.bucketCount(for: code)
            return (core, bloom, count)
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
    func installBloomFilterData(_ data: Data, language: String, bucketCount: Int) throws -> VpackBloomFilter {
        guard PronunciationCatalogParser.isValidBucketCount(bucketCount) else {
            throw PronunciationCatalogError.invalidBucketCount
        }
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let filter = try storage.storeBloomFilter(data, language: code, bucketCount: bucketCount)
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
        if case .installed = corePackStates[code] { return false }
        if activeCoreDownloads[code] != nil { return true }
        return beginCorePackDownload(code: code, allowCellular: true, automatic: false)
    }

    /// Checks whether `language` is published in the signed catalog so Settings can show an
    /// explicit unavailable / coming-soon state instead of a misleading download button.
    func refreshCatalogAvailability(for language: String) async {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty, !offlineOnly, !isCorePackInstalled(for: code), activeCoreDownloads[code] == nil else {
            return
        }
        guard let manifest = try? await fetchCatalogIfNeeded() else { return }
        guard !Task.isCancelled, !isCorePackInstalled(for: code), activeCoreDownloads[code] == nil else { return }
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

        let storage = self.storage
        let client = self.cdnClient
        let networkCheck = self.networkCheck

        let task = Task { @MainActor [weak self] in
            defer {
                if let self, self.downloadEpochs[code] == epoch {
                    self.activeCoreDownloads.removeValue(forKey: code)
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
                let manifest = try await self.fetchCatalogIfNeeded()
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
                if let bloomSpec = entry.bloom,
                    let bloomBytes = try? await client.fetchBloomFilter(
                        language: code,
                        relativePath: bloomSpec.path,
                        expectedBytes: bloomSpec.bytes,
                        expectedSha256: bloomSpec.sha256
                    )
                {
                    _ = try? self.installBloomFilterData(
                        bloomBytes, language: code, bucketCount: entry.buckets.numBuckets)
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

    func cancelCorePackDownload(language: String) {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        _ = bumpDownloadEpoch(for: code)
        activeCoreDownloads.removeValue(forKey: code)?.cancel()
        if case .installed = corePackStates[code] { return }
        corePackStates[code] = .idle
    }

    /// Removes a downloaded Core Pack along with its persistent Bloom filter, cached Stage 2
    /// buckets (`PronunciationBuckets/{lang}/`), and all in-memory readers for that language.
    func deleteCorePack(for language: String) async {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return }
        let epoch = bumpDownloadEpoch(for: code)
        let running = activeCoreDownloads.removeValue(forKey: code)
        running?.cancel()
        await running?.value

        inFlightBloomRehydrations.removeValue(forKey: code)?.cancel()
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
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        guard !candidates.isEmpty else { return nil }

        let core = loadCoreReaderIfPresent(for: code)
        let count = bucketCount(for: code)

        for candidate in candidates {
            // Step 1: Stage 1 exact local Core Pack.
            if let core, let term = core.lookup(candidate) {
                return PronunciationTermMatch(language: code, term: term, reader: core, stage: .corePack)
            }
            // Step 2: Stage 2 in-memory LRU bucket cache.
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            if let reader = loadInMemoryBucketReader(language: code, bucketHex: hex) {
                if let term = reader.lookup(candidate) {
                    return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketCache)
                }
                continue
            }
            // Step 3: Cold Stage 2 disk bucket cache opened lazily via zero-copy `.mappedIfSafe` `openVerified`.
            if let diskReader = storage.loadCachedBucket(language: code, bucketHex: hex) {
                let key = "\(code):\(hex.lowercased())"
                storeMemoryBucket(key: key, reader: diskReader)
                if let term = diskReader.lookup(candidate) {
                    return PronunciationTermMatch(language: code, term: term, reader: diskReader, stage: .bucketCache)
                }
            }
        }
        return nil
    }

    /// Full 4-step privacy-preserving lookup:
    /// 1. Stage 1 Core Pack (0 network)
    /// 2. Stage 2 Local LRU Cache (RAM + zero-copy disk `.mappedIfSafe` `openVerified`, 0 network)
    /// 3. Local `VBF1` Bloom filter (with lazy re-hydration if missing while Core Pack is installed) + `!offlineOnly`
    /// 4. Cancellable anonymous `k ≈ 100` CDN bucket fetch -> CRC32C/license validation -> atomic LRU write
    func lookupTerm(rawText: String, language: String, allowNetwork: Bool = true) async -> PronunciationTermMatch? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        if !hydratedLanguages.contains(code) {
            await warmLanguage(code)
            if Task.isCancelled { return nil }
        }
        if let local = cachedLookupTerm(rawText: rawText, language: code) {
            return local
        }

        guard allowNetwork && !offlineOnly && !Task.isCancelled else { return nil }
        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        guard !candidates.isEmpty else { return nil }

        let bloom: VpackBloomFilter
        if let loaded = loadBloomFilterIfPresent(for: code) {
            bloom = loaded
        } else if let rehydrated = await rehydrateBloomIfNeeded(for: code) {
            bloom = rehydrated
        } else {
            return nil
        }
        guard !Task.isCancelled else { return nil }

        let count = bucketCount(for: code)
        let bloomHits = candidates.filter { bloom.mightContain(language: code, canonicalKey: $0) }
        guard !bloomHits.isEmpty else { return nil }

        var triedBuckets = Set<String>()
        for candidate in bloomHits {
            if Task.isCancelled { return nil }
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            if triedBuckets.insert(hex).inserted {
                if let reader = await fetchAndCacheBucket(language: code, bucketHex: hex),
                    let term = reader.lookup(candidate)
                {
                    return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketFetched)
                }
            } else if let reader = loadInMemoryBucketReader(language: code, bucketHex: hex),
                let term = reader.lookup(candidate)
            {
                return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketCache)
            }
        }
        return nil
    }

    // MARK: - Atomic Privacy Erasure & Attribution Registry

    /// Evicts in-memory Stage 2 `VpackReader` mmaps under OS memory pressure without deleting disk caches.
    func evictInMemoryBucketReaders() {
        bucketReaders.removeAll()
        bucketReaderOrder.removeAll()
    }

    /// Wipes transient Stage 2 LRU buckets and cached catalog while PRESERVING installed-language
    /// `bloom-v1.bin` files so Stage 2 survives sign-out and cache sweeps.
    func clearTransientCache() {
        let active = Array(inFlightBucketFetches.values)
        inFlightBucketFetches.removeAll()
        for entry in active {
            entry.underlying?.cancel()
            entry.finish(with: nil)
        }
        for task in inFlightBloomRehydrations.values {
            task.cancel()
        }
        inFlightBloomRehydrations.removeAll()
        bloomRehydrateBackoffUntil.removeAll()
        bloomRehydrateFailureCount.removeAll()
        bucketReaders.removeAll()
        bucketReaderOrder.removeAll()
        cachedCatalog = nil
        storage.clearTransientCache()
        _ = storage.sweepOrphanTemporaryFiles()
        let installed = Set(storage.installedCorePackLanguages())
        bloomFilters = bloomFilters.filter { installed.contains($0.key) }
        bucketCounts = bucketCounts.filter { installed.contains($0.key) }
        revision += 1
    }

    /// Wipes Stage 2 cache, ALL Bloom filters, cancels pending downloads, clears `cachedCatalog`
    /// & orphan staging files, and resets the persisted `offlineOnly` toggle during local account deletion.
    func resetForAccountDeletion() {
        for (code, task) in activeCoreDownloads {
            _ = bumpDownloadEpoch(for: code)
            task.cancel()
            if case .downloading = corePackStates[code] {
                corePackStates[code] = .idle
            }
        }
        activeCoreDownloads.removeAll()
        clearTransientCache()
        bloomFilters.removeAll()
        bucketCounts.removeAll()
        storage.clearAllBloomFilters()
        offlineOnly = false
        defaults.removeObject(forKey: Self.offlineOnlyDefaultsKey)
        revision += 1
    }

    func loadedAttributionEntries() -> [PronunciationAttributionEntry] {
        storage.collectAllAttributionEntries()
    }

    func loadAttributionEntries() async -> [PronunciationAttributionEntry] {
        let storage = self.storage
        return await Task.detached(priority: .utility) {
            storage.collectAllAttributionEntries()
        }.value
    }

    // MARK: - Internal Helpers Shared With Prefetch Extension

    func hasFreshCachedCatalog() -> Bool {
        guard let cached = cachedCatalog else { return false }
        let nowUptime = clock()
        return nowUptime >= cached.fetchedAtUptime
            && (nowUptime - cached.fetchedAtUptime) < Self.catalogCacheTTLSeconds
    }

    func fetchCatalogIfNeeded() async throws -> VpackCatalogManifest {
        if let cached = cachedCatalog, hasFreshCachedCatalog() {
            return cached.manifest
        }
        let manifest = try await cdnClient.fetchCatalog()
        cachedCatalog = (manifest, clock())
        return manifest
    }

    func hydrateCorePackIfNeeded(_ code: String) {
        guard !hydratedLanguages.contains(code), activeCoreDownloads[code] == nil else { return }
        hydratedLanguages.insert(code)
        let epoch = downloadEpochs[code] ?? 0
        let storage = self.storage
        Task { @MainActor [weak self] in
            let loaded = await Task.detached(priority: .utility) {
                let core = storage.loadCorePack(language: code)
                let bloom = storage.loadBloomFilter(language: code)
                let count = storage.bucketCount(for: code)
                return (core, bloom, count)
            }.value
            guard let self, (self.downloadEpochs[code] ?? 0) == epoch, self.activeCoreDownloads[code] == nil else {
                return
            }
            if let core = loaded.0 {
                self.coreReaders[code] = core.reader
                self.corePackStates[code] = .installed(
                    termCount: core.reader.header.termCount, bytes: core.bytes)
                self.revision += 1
            } else if self.corePackStates[code] != .unavailable {
                self.corePackStates[code] = .idle
            }
            if let bloom = loaded.1 {
                self.bloomFilters[code] = bloom
            }
            if let count = loaded.2, PronunciationCatalogParser.isValidBucketCount(count) {
                self.bucketCounts[code] = count
            }
        }
    }

    func loadCoreReaderIfPresent(for code: String) -> VpackReader? {
        if let cached = coreReaders[code] { return cached }
        if !hydratedLanguages.contains(code), storage.hasCorePackFile(language: code),
            let loaded = storage.loadCorePack(language: code)
        {
            coreReaders[code] = loaded.reader
            corePackStates[code] = .installed(termCount: loaded.reader.header.termCount, bytes: loaded.bytes)
            if bloomFilters[code] == nil, let bloom = storage.loadBloomFilter(language: code) {
                bloomFilters[code] = bloom
            }
            if let count = storage.bucketCount(for: code), PronunciationCatalogParser.isValidBucketCount(count) {
                bucketCounts[code] = count
            }
            hydratedLanguages.insert(code)
            return loaded.reader
        }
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

    private func bumpDownloadEpoch(for code: String) -> UInt64 {
        let next = (downloadEpochs[code] ?? 0) &+ 1
        downloadEpochs[code] = next
        return next
    }
}
