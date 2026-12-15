import Foundation
import Observation
import VipiCore

/// Ownership: Two-stage privacy-preserving human pronunciation store coordinating:
/// 1. Stage 1 Offline Core Packs (`Application Support/PronunciationPacks/{lang}-core-v1.vpack`),
/// 2. Stage 2 Hybrid `k ≈ 100` CDN Privacy Buckets (`Caches/PronunciationBuckets/`, `<= 30 MB` LRU),
///    gated strictly behind local `VBF1` Bloom filters and the user's `"Offline pronunciations only"` toggle.
/// Threading: `@MainActor @Observable` state publisher; ALL disk opens (`.mappedIfSafe` + `openVerified`),
/// download/install CRC32C verification, and LRU index flushes execute off `@MainActor`.
/// Security: Zero auth headers/cookies on CDN fetches; `clearTransientCache()` / `resetForAccountDeletion()`
/// wipe Stage 2 LRU buckets, Bloom filters, and offline-only preferences unconditionally.
@MainActor @Observable final class NativePronunciationStore {
    static let shared = NativePronunciationStore()
    static let offlineOnlyDefaultsKey = "vipi.pronunciation.offlineOnly"
    static let defaultBucketCount = 512
    static let catalogCacheTTLSeconds: TimeInterval = 30 * 60

    @MainActor
    private final class InFlightBucketFetch {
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

    @ObservationIgnored private var coreReaders: [String: VpackReader] = [:]
    @ObservationIgnored private var bloomFilters: [String: VpackBloomFilter] = [:]
    @ObservationIgnored private var bucketReaders: [String: VpackReader] = [:]
    @ObservationIgnored private var bucketReaderOrder: [String] = []
    @ObservationIgnored private var bucketCounts: [String: Int] = [:]
    @ObservationIgnored private var inFlightBucketFetches: [String: InFlightBucketFetch] = [:]
    @ObservationIgnored private var activeCoreDownloads: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private var downloadEpochs: [String: UInt64] = [:]
    @ObservationIgnored private var hydratedLanguages: Set<String> = []
    @ObservationIgnored private var cachedCatalog: (manifest: VpackCatalogManifest, fetchedAtUptime: TimeInterval)?
    @ObservationIgnored private let clock: @MainActor () -> TimeInterval

    private static let maxInMemoryBuckets = 16

    var hasCachedCatalog: Bool { cachedCatalog != nil }

    init(
        storage: NativePronunciationStorage = NativePronunciationStorage(),
        cdnClient: PronunciationCdnClient = PronunciationCdnClient(),
        defaults: UserDefaults = .standard,
        clock: @escaping @MainActor () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) {
        self.storage = storage
        self.cdnClient = cdnClient
        self.defaults = defaults
        self.clock = clock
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
            corePackStates[code] = .idle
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
        hydrateCorePackIfNeeded(code)
        return Self.defaultBucketCount
    }

    @discardableResult
    func startCorePackDownload(language: String) -> Bool {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return false }
        if case .installed = corePackStates[code] { return false }
        if activeCoreDownloads[code] != nil { return true }

        let epoch = bumpDownloadEpoch(for: code)
        hydratedLanguages.insert(code)
        corePackStates[code] = .downloading(progress: 0)

        let storage = self.storage
        let client = self.cdnClient

        let task = Task { @MainActor [weak self] in
            defer {
                if let self, self.downloadEpochs[code] == epoch {
                    self.activeCoreDownloads.removeValue(forKey: code)
                }
            }
            do {
                guard let self else { return }
                let nowUptime = self.clock()
                let manifest: VpackCatalogManifest
                if let cached = self.cachedCatalog,
                    nowUptime >= cached.fetchedAtUptime,
                    (nowUptime - cached.fetchedAtUptime) < Self.catalogCacheTTLSeconds
                {
                    manifest = cached.manifest
                } else {
                    manifest = try await client.fetchCatalog()
                    self.cachedCatalog = (manifest, self.clock())
                }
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
            } catch {
                if let self, self.downloadEpochs[code] == epoch {
                    self.corePackStates[code] = .failed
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

    func removeCorePack(language: String) async {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return }
        let epoch = bumpDownloadEpoch(for: code)
        let running = activeCoreDownloads.removeValue(forKey: code)
        running?.cancel()
        await running?.value

        coreReaders.removeValue(forKey: code)
        let storage = self.storage
        if downloadEpochs[code] == epoch {
            await Task.detached(priority: .utility) {
                try? storage.removeCorePack(language: code)
            }.value
            hydratedLanguages.insert(code)
            corePackStates[code] = .idle
            revision += 1
        }
    }

    // MARK: - Strict 4-Step Privacy-Preserving Lookup

    /// Pure in-memory local lookup on `@MainActor` (Stage 1 RAM Core Pack -> Stage 2 RAM LRU bucket).
    /// Zero synchronous disk I/O and zero network calls; triggers off-Main hydration if not warmed yet.
    func cachedLookupTerm(rawText: String, language: String) -> PronunciationTermMatch? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        guard !candidates.isEmpty else { return nil }

        // Step 1: Stage 1 local Core Pack (0 disk opens on MainActor, 0 network calls).
        if let core = loadCoreReaderIfPresent(for: code) {
            for candidate in candidates {
                if let term = core.lookup(candidate) {
                    return PronunciationTermMatch(language: code, term: term, reader: core, stage: .corePack)
                }
            }
        }

        // Step 2: Stage 2 in-memory LRU bucket cache (0 disk opens on MainActor, 0 network calls).
        let count = bucketCount(for: code)
        for candidate in candidates {
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            if let reader = loadInMemoryBucketReader(language: code, bucketHex: hex),
                let term = reader.lookup(candidate)
            {
                return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketCache)
            }
        }
        return nil
    }

    /// Full 4-step privacy-preserving lookup:
    /// 1. Stage 1 Core Pack (hydrated off-Main, 0 network)
    /// 2. Stage 2 Local LRU Cache (disk open off-Main via `.mappedIfSafe` + `openVerified`, 0 network)
    /// 3. Local `VBF1` Bloom filter + `!offlineOnly` gate (0 network on miss or offline)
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

        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        guard !candidates.isEmpty else { return nil }
        let count = bucketCount(for: code)

        // Check Stage 2 disk bucket cache off @MainActor (0 network calls).
        var checkedDiskHexes = Set<String>()
        for candidate in candidates {
            if Task.isCancelled { return nil }
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            let key = "\(code):\(hex.lowercased())"
            if bucketReaders[key] == nil, checkedDiskHexes.insert(hex).inserted {
                let storage = self.storage
                let loaded = await Task.detached(priority: .userInitiated) {
                    storage.loadCachedBucket(language: code, bucketHex: hex)
                }.value
                if let diskReader = loaded {
                    storeMemoryBucket(key: key, reader: diskReader)
                    if let term = diskReader.lookup(candidate) {
                        return PronunciationTermMatch(
                            language: code, term: term, reader: diskReader, stage: .bucketCache)
                    }
                }
            } else if let reader = bucketReaders[key], let term = reader.lookup(candidate) {
                touchMemoryBucket(key)
                storage.touchBucket(language: code, bucketHex: hex, bytes: Int64(reader.header.totalBytes))
                return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketCache)
            }
        }

        guard allowNetwork && !offlineOnly && !Task.isCancelled else { return nil }
        guard let bloom = loadBloomFilterIfPresent(for: code) else { return nil }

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

    /// Resolves whole-phrase or word-span matches for `HumanSpeechStitcher` so stitching runs off `@MainActor`.
    func resolveSpanMatches(
        text: String,
        language: String,
        usesWholePhrase: Bool,
        tokens: [PronunciationWordSpan],
        allowNetwork: Bool
    ) async -> (phrase: PronunciationTermMatch?, words: [Int: PronunciationTermMatch]) {
        if usesWholePhrase {
            let match = await lookupTerm(rawText: text, language: language, allowNetwork: allowNetwork)
            return (match, [:])
        }
        var matches: [Int: PronunciationTermMatch] = [:]
        matches.reserveCapacity(tokens.count)
        for (idx, span) in tokens.enumerated() {
            if Task.isCancelled { break }
            if let match = await lookupTerm(rawText: span.token, language: language, allowNetwork: allowNetwork),
                !match.term.clips.isEmpty
            {
                matches[idx] = match
            }
        }
        return (nil, matches)
    }

    func hasPendingStage2Candidates(for spans: [(text: String, language: String)]) -> Bool {
        guard !offlineOnly else { return false }
        for span in spans {
            let code = PronunciationTextNormalizer.canonicalizeLanguage(span.language)
            guard !code.isEmpty, let bloom = loadBloomFilterIfPresent(for: code) else { continue }
            if cachedLookupTerm(rawText: span.text, language: code) == nil {
                let phraseCandidates = PronunciationTextNormalizer.lookupCandidates(span.text, language: code)
                if phraseCandidates.contains(where: { bloom.mightContain(language: code, canonicalKey: $0) }) {
                    return true
                }
            }
            for token in PronunciationTextNormalizer.tokenize(span.text, language: code) {
                if cachedLookupTerm(rawText: token.token, language: code) == nil {
                    let wordCandidates = PronunciationTextNormalizer.lookupCandidates(token.token, language: code)
                    if wordCandidates.contains(where: { bloom.mightContain(language: code, canonicalKey: $0) }) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private struct PrefetchItem: Sendable {
        let text: String
        let language: String
    }

    private func runStage2Prefetch(items: [PrefetchItem]) async {
        for item in items {
            if Task.isCancelled { return }
            let code = PronunciationTextNormalizer.canonicalizeLanguage(item.language)
            guard !code.isEmpty else { continue }
            _ = await lookupTerm(rawText: item.text, language: code, allowNetwork: true)
            for token in PronunciationTextNormalizer.tokenize(item.text, language: code) {
                if Task.isCancelled { return }
                _ = await lookupTerm(rawText: token.token, language: code, allowNetwork: true)
            }
        }
    }

    /// Bounded, genuinely cancellable Stage 2 bucket prefetch. Cancelling either via `timeoutSeconds`
    /// (`1.8s` default) OR caller cancellation (e.g., rapid `cycleTap`) immediately unblocks and cancels
    /// any underlying `URLSessionDataTask` when no waiters remain.
    func prefetchStage2Buckets(for spans: [(text: String, language: String)], timeoutSeconds: Double = 1.8) async {
        guard !offlineOnly, !Task.isCancelled else { return }
        let items = spans.map { PrefetchItem(text: $0.text, language: $0.language) }
        let timeoutMs = max(1, Int((timeoutSeconds * 1000.0).rounded()))
        await withTaskGroup(of: Void.self) { group in
            group.addTask {
                await self.runStage2Prefetch(items: items)
            }
            group.addTask {
                try? await Task.sleep(for: .milliseconds(timeoutMs))
            }
            _ = await group.next()
            group.cancelAll()
        }
    }

    // MARK: - Atomic Privacy Erasure & Attribution Registry

    /// Evicts in-memory Stage 2 `VpackReader` mmaps under OS memory pressure without deleting disk caches.
    func evictInMemoryBucketReaders() {
        bucketReaders.removeAll()
        bucketReaderOrder.removeAll()
    }

    /// Unconditionally wipes all transient Stage 2 LRU buckets, Bloom filters, and cached catalog
    /// (both RAM & disk), and sweeps any orphaned `.partial` / `.tmp-*` staging files.
    /// Stage 1 offline core packs remain untouched as account-independent public language resources.
    func clearTransientCache() {
        let active = Array(inFlightBucketFetches.values)
        inFlightBucketFetches.removeAll()
        for entry in active {
            entry.underlying?.cancel()
            entry.finish(with: nil)
        }
        bucketReaders.removeAll()
        bucketReaderOrder.removeAll()
        bloomFilters.removeAll()
        bucketCounts.removeAll()
        cachedCatalog = nil
        storage.clearTransientCache()
        _ = storage.sweepOrphanTemporaryFiles()
        revision += 1
    }

    /// Wipes Stage 2 cache, cancels pending downloads, clears `cachedCatalog` & orphan staging files,
    /// and resets the persisted `offlineOnly` toggle during local account deletion.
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

    // MARK: - Internal Helpers

    private func hydrateCorePackIfNeeded(_ code: String) {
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
            } else {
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

    private func loadCoreReaderIfPresent(for code: String) -> VpackReader? {
        if let cached = coreReaders[code] { return cached }
        hydrateCorePackIfNeeded(code)
        return nil
    }

    private func loadBloomFilterIfPresent(for code: String) -> VpackBloomFilter? {
        if let cached = bloomFilters[code] { return cached }
        hydrateCorePackIfNeeded(code)
        return nil
    }

    private func loadInMemoryBucketReader(language: String, bucketHex: String) -> VpackReader? {
        let key = "\(language):\(bucketHex.lowercased())"
        guard let cached = bucketReaders[key] else { return nil }
        touchMemoryBucket(key)
        storage.touchBucket(language: language, bucketHex: bucketHex, bytes: Int64(cached.header.totalBytes))
        return cached
    }

    private func fetchAndCacheBucket(language: String, bucketHex: String) async -> VpackReader? {
        guard !Task.isCancelled else { return nil }
        let key = "\(language):\(bucketHex.lowercased())"
        let entry: InFlightBucketFetch
        if let existing = inFlightBucketFetches[key] {
            entry = existing
        } else {
            let created = InFlightBucketFetch()
            let client = self.cdnClient
            let storage = self.storage
            created.underlying = Task { @MainActor [weak self, weak created] in
                var fetchedReader: VpackReader? = nil
                defer { created?.finish(with: fetchedReader) }
                do {
                    let data = try await client.fetchBucket(language: language, bucketHex: bucketHex)
                    try Task.checkCancellation()
                    fetchedReader = try await Task.detached(priority: .userInitiated) {
                        try storage.storeVerifiedBucket(data, language: language, bucketHex: bucketHex)
                    }.value
                } catch {
                    fetchedReader = nil
                }
                guard let self, let created else { return }
                if self.inFlightBucketFetches[key] === created {
                    self.inFlightBucketFetches.removeValue(forKey: key)
                }
                if let fetchedReader {
                    self.storeMemoryBucket(key: key, reader: fetchedReader)
                }
            }
            inFlightBucketFetches[key] = created
            entry = created
        }

        let waiterID = UUID()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { (continuation: CheckedContinuation<VpackReader?, Never>) in
                if Task.isCancelled {
                    continuation.resume(returning: nil)
                    if entry.cancelWaiter(id: waiterID), self.inFlightBucketFetches[key] === entry {
                        self.inFlightBucketFetches.removeValue(forKey: key)
                    }
                    return
                }
                entry.addWaiter(id: waiterID, continuation: continuation)
            }
        } onCancel: {
            Task { @MainActor [weak self, weak entry] in
                guard let entry else { return }
                if entry.cancelWaiter(id: waiterID), let self, self.inFlightBucketFetches[key] === entry {
                    self.inFlightBucketFetches.removeValue(forKey: key)
                }
            }
        }
    }

    private func storeMemoryBucket(key: String, reader: VpackReader) {
        bucketReaders[key] = reader
        touchMemoryBucket(key)
        while bucketReaderOrder.count > Self.maxInMemoryBuckets, let oldest = bucketReaderOrder.first {
            bucketReaderOrder.removeFirst()
            bucketReaders.removeValue(forKey: oldest)
        }
    }

    private func touchMemoryBucket(_ key: String) {
        bucketReaderOrder.removeAll { $0 == key }
        bucketReaderOrder.append(key)
    }

    private func bumpDownloadEpoch(for code: String) -> UInt64 {
        let next = (downloadEpochs[code] ?? 0) &+ 1
        downloadEpochs[code] = next
        return next
    }
}
