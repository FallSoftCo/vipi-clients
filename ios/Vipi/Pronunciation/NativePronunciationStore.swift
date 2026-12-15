import Foundation
import Observation
import VipiCore

/// Ownership: Two-stage privacy-preserving human pronunciation store coordinating:
/// 1. Stage 1 Offline Core Packs (`Application Support/PronunciationPacks/{lang}-core-v1.vpack`),
/// 2. Stage 2 Hybrid `k ≈ 100` CDN Privacy Buckets (`Caches/PronunciationBuckets/`, `<= 30 MB` LRU),
///    gated strictly behind local `VBF1` Bloom filters and the user's `"Offline pronunciations only"` toggle.
/// Security: Zero auth headers/cookies on CDN fetches; `clearTransientCache()` wipes Stage 2 LRU buckets
/// and Bloom filters unconditionally on sign-out and local account deletion.
@MainActor @Observable final class NativePronunciationStore {
    static let shared = NativePronunciationStore()
    static let offlineOnlyDefaultsKey = "vipi.pronunciation.offlineOnly"
    static let defaultBucketCount = 512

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
    @ObservationIgnored private var inFlightBucketFetches: [String: Task<VpackReader?, Never>] = [:]
    @ObservationIgnored private var activeCoreDownloads: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private var downloadEpochs: [String: UInt64] = [:]
    @ObservationIgnored private var hydratedLanguages: Set<String> = []
    @ObservationIgnored private var cachedCatalog: PronunciationCatalogManifest?

    private static let maxInMemoryBuckets = 16

    init(
        storage: NativePronunciationStorage = NativePronunciationStorage(),
        cdnClient: PronunciationCdnClient = PronunciationCdnClient(),
        defaults: UserDefaults = .standard
    ) {
        self.storage = storage
        self.cdnClient = cdnClient
        self.defaults = defaults
        self.offlineOnly = defaults.bool(forKey: Self.offlineOnlyDefaultsKey)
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
        if let count = loaded.2 {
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
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let filter = try storage.storeBloomFilter(data, language: code, bucketCount: bucketCount)
        bloomFilters[code] = filter
        bucketCounts[code] = bucketCount
        revision += 1
        return filter
    }

    func setBucketCount(_ count: Int, for language: String) {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return }
        bucketCounts[code] = count
        storage.setBucketCount(count, for: code)
    }

    func bucketCount(for language: String) -> Int {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if let cached = bucketCounts[code] { return cached }
        if let stored = storage.bucketCount(for: code) {
            bucketCounts[code] = stored
            return stored
        }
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
                let manifest: PronunciationCatalogManifest
                if let cached = self?.cachedCatalog {
                    manifest = cached
                } else {
                    manifest = try await client.fetchCatalog()
                    self?.cachedCatalog = manifest
                }
                guard let self, !Task.isCancelled, self.downloadEpochs[code] == epoch else { return }
                let entry = manifest.entry(for: code)
                let packPath = entry?.core_pack.path ?? "v1/\(code)/\(code)-core-v1.vpack"
                let expectedBytes = entry?.core_pack.bytes
                let expectedSha256 = entry?.core_pack.sha256

                let tempURL = FileManager.default.temporaryDirectory
                    .appendingPathComponent("vipi-core-\(code)-\(UUID().uuidString).partial")
                defer { try? FileManager.default.removeItem(at: tempURL) }

                try await client.downloadCorePack(
                    relativePath: packPath,
                    to: tempURL,
                    expectedBytes: expectedBytes,
                    expectedSha256: expectedSha256,
                    onProgress: { [weak self] received in
                        let denom = Double(max(1, expectedBytes ?? PronunciationCdnClient.maxCorePackBytes))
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

                if let entry {
                    self.setBucketCount(entry.buckets.num_buckets, for: code)
                    if let bloomBytes = try? await client.fetchBloomFilter(
                        language: code,
                        relativePath: entry.bloom.path,
                        expectedBytes: entry.bloom.bytes,
                        expectedSha256: entry.bloom.sha256
                    ) {
                        _ = try? self.installBloomFilterData(
                            bloomBytes, language: code, bucketCount: entry.buckets.num_buckets)
                    }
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

    /// Pure local lookup (Stage 1 Core Pack -> Stage 2 cached LRU bucket). Zero network calls.
    func cachedLookupTerm(rawText: String, language: String) -> PronunciationTermMatch? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        guard !candidates.isEmpty else { return nil }

        // Step 1: Stage 1 local Core Pack (0 network calls).
        if let core = loadCoreReaderIfPresent(for: code) {
            for candidate in candidates {
                if let term = core.lookup(candidate) {
                    return PronunciationTermMatch(language: code, term: term, reader: core, stage: .corePack)
                }
            }
        }

        // Step 2: Stage 2 local LRU bucket cache (0 network calls).
        let count = bucketCount(for: code)
        for candidate in candidates {
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            if let reader = loadCachedBucketReader(language: code, bucketHex: hex),
                let term = reader.lookup(candidate)
            {
                return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketCache)
            }
        }
        return nil
    }

    /// Full 4-step privacy-preserving lookup:
    /// 1. Stage 1 Core Pack (0 network)
    /// 2. Stage 2 Local LRU Cache (0 network)
    /// 3. Local `VBF1` Bloom filter + `!offlineOnly` gate (0 network on miss or offline)
    /// 4. Anonymous `k ≈ 100` CDN bucket fetch -> CRC32C/license validation -> atomic LRU write
    func lookupTerm(rawText: String, language: String, allowNetwork: Bool = true) async -> PronunciationTermMatch? {
        if let local = cachedLookupTerm(rawText: rawText, language: language) {
            return local
        }
        guard allowNetwork && !offlineOnly else { return nil }

        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        guard let bloom = loadBloomFilterIfPresent(for: code) else { return nil }

        let candidates = PronunciationTextNormalizer.lookupCandidates(rawText, language: code)
        let bloomHits = candidates.filter { bloom.mightContain(language: code, canonicalKey: $0) }
        guard !bloomHits.isEmpty else { return nil }

        let count = bucketCount(for: code)
        var triedBuckets = Set<String>()
        for candidate in bloomHits {
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: candidate, bucketCount: count)
            if triedBuckets.insert(hex).inserted {
                if let reader = await fetchAndCacheBucket(language: code, bucketHex: hex),
                    let term = reader.lookup(candidate)
                {
                    return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketFetched)
                }
            } else if let reader = loadCachedBucketReader(language: code, bucketHex: hex),
                let term = reader.lookup(candidate)
            {
                return PronunciationTermMatch(language: code, term: term, reader: reader, stage: .bucketCache)
            }
        }
        return nil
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

    func prefetchStage2Buckets(for spans: [(text: String, language: String)], timeoutSeconds: Double = 1.8) async {
        guard !offlineOnly else { return }
        let items = spans.map { PrefetchItem(text: $0.text, language: $0.language) }
        let work = Task { @MainActor [weak self] in
            guard let self else { return }
            for item in items {
                if Task.isCancelled { return }
                let code = PronunciationTextNormalizer.canonicalizeLanguage(item.language)
                guard !code.isEmpty else { continue }
                _ = await self.lookupTerm(rawText: item.text, language: code, allowNetwork: true)
                for token in PronunciationTextNormalizer.tokenize(item.text, language: code) {
                    if Task.isCancelled { return }
                    _ = await self.lookupTerm(rawText: token.token, language: code, allowNetwork: true)
                }
            }
        }
        let timer = Task {
            try? await Task.sleep(for: .milliseconds(Int(timeoutSeconds * 1000)))
            work.cancel()
        }
        await work.value
        timer.cancel()
    }

    // MARK: - Playback Cycle Capability Summary

    func cachedCapabilities(
        for spans: [(text: String, language: String)],
        hasNeuralTts: Bool = true
    ) -> PronunciationCapabilities {
        let nonEmpty = spans.filter { !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        guard !nonEmpty.isEmpty else {
            return PronunciationCapabilities(hasNeuralTts: hasNeuralTts)
        }

        // Whole-phrase match applies when the utterance is a single span (e.g. full message or single practice phrase).
        var hasHumanPhrase = false
        var phraseAccent: String?
        var phraseSpeaker: String?
        var altPhraseAccent: String?
        var altPhraseSpeaker: String?

        if nonEmpty.count == 1, let single = nonEmpty.first {
            if let match = cachedLookupTerm(rawText: single.text, language: single.language),
                let primary = Self.preferredPrimaryClip(in: match)
            {
                hasHumanPhrase = true
                phraseAccent = primary.clip.accentCode
                phraseSpeaker = primary.speaker.name
                if let alt = Self.preferredAlternateClip(in: match, excludingAccent: primary.clip.accentCode) {
                    altPhraseAccent = alt.clip.accentCode
                    altPhraseSpeaker = alt.speaker.name
                }
            }
        }

        var totalWords = 0
        var matchedWords = 0
        var wordMatches: [PronunciationTermMatch] = []
        for span in nonEmpty {
            let tokens = PronunciationTextNormalizer.tokenize(span.text, language: span.language)
            totalWords += tokens.count
            for token in tokens {
                if let match = cachedLookupTerm(rawText: token.token, language: span.language),
                    !match.term.clips.isEmpty
                {
                    matchedWords += 1
                    wordMatches.append(match)
                }
            }
        }

        let anchor = Self.selectAnchorMetadata(across: wordMatches)
        return PronunciationCapabilities(
            hasHumanPhrase: hasHumanPhrase,
            humanPhraseAccent: phraseAccent,
            humanPhraseSpeaker: phraseSpeaker,
            alternatePhraseAccent: altPhraseAccent,
            alternatePhraseSpeaker: altPhraseSpeaker,
            totalWordCount: totalWords,
            matchedHumanWordCount: matchedWords,
            anchorWordAccent: anchor.primaryAccent,
            anchorWordSpeaker: anchor.primarySpeaker,
            alternateWordAccent: anchor.alternateAccent,
            alternateWordSpeaker: anchor.alternateSpeaker,
            hasNeuralTts: hasNeuralTts
        )
    }

    // MARK: - Atomic Privacy Erasure & Attribution Registry

    /// Unconditionally wipes all transient Stage 2 LRU buckets and Bloom filters (both RAM & disk).
    /// Stage 1 offline core packs remain untouched as account-independent public language resources.
    func clearTransientCache() {
        for task in inFlightBucketFetches.values {
            task.cancel()
        }
        inFlightBucketFetches.removeAll()
        bucketReaders.removeAll()
        bucketReaderOrder.removeAll()
        bloomFilters.removeAll()
        bucketCounts.removeAll()
        storage.clearTransientCache()
        revision += 1
    }

    func loadedAttributionEntries() -> [PronunciationAttributionEntry] {
        storage.collectAllAttributionEntries()
    }

    // MARK: - Internal Helpers

    nonisolated static func preferredPrimaryClip(in match: PronunciationTermMatch) -> (
        clip: VpackClip, speaker: VpackSpeaker
    )? {
        guard !match.term.clips.isEmpty else { return nil }
        let sorted = match.term.clips.sorted { lhs, rhs in
            let lScore = (lhs.isAnchor ? 4 : 0) + (lhs.isStudio ? 2 : 0) + (lhs.isPhrase ? 1 : 0)
            let rScore = (rhs.isAnchor ? 4 : 0) + (rhs.isStudio ? 2 : 0) + (rhs.isPhrase ? 1 : 0)
            if lScore != rScore { return lScore > rScore }
            return lhs.index < rhs.index
        }
        guard let best = sorted.first else { return nil }
        return (best, match.reader.speaker(for: best))
    }

    nonisolated static func preferredAlternateClip(
        in match: PronunciationTermMatch,
        excludingAccent primaryAccent: String
    ) -> (clip: VpackClip, speaker: VpackSpeaker)? {
        let candidates = match.term.clips.filter { clip in
            !clip.accentCode.isEmpty && clip.accentCode.caseInsensitiveCompare(primaryAccent) != .orderedSame
        }.sorted { lhs, rhs in
            let lScore = (lhs.isStudio ? 2 : 0) + (lhs.isAnchor ? 1 : 0)
            let rScore = (rhs.isStudio ? 2 : 0) + (rhs.isAnchor ? 1 : 0)
            if lScore != rScore { return lScore > rScore }
            return lhs.index < rhs.index
        }
        guard let best = candidates.first else { return nil }
        return (best, match.reader.speaker(for: best))
    }

    private struct AnchorSummary {
        var primaryAccent: String?
        var primarySpeaker: String?
        var alternateAccent: String?
        var alternateSpeaker: String?
    }

    private static func selectAnchorMetadata(across matches: [PronunciationTermMatch]) -> AnchorSummary {
        guard !matches.isEmpty else { return AnchorSummary() }
        struct SpeakerTally {
            var count = 0
            var anchorCount = 0
            var studioCount = 0
            var name: String
            var accent: String
        }
        var tallies: [String: SpeakerTally] = [:]
        for match in matches {
            var countedInWord = Set<String>()
            for clip in match.term.clips {
                let speaker = match.reader.speaker(for: clip)
                let key = "\(speaker.source)|\(speaker.name)"
                guard countedInWord.insert(key).inserted else { continue }
                var entry = tallies[key] ?? SpeakerTally(name: speaker.name, accent: clip.accentCode)
                entry.count += 1
                if clip.isAnchor { entry.anchorCount += 1 }
                if clip.isStudio { entry.studioCount += 1 }
                if entry.accent.isEmpty { entry.accent = clip.accentCode }
                tallies[key] = entry
            }
        }
        let best = tallies.values.max { lhs, rhs in
            let ls = lhs.count * 100 + lhs.anchorCount * 30 + lhs.studioCount * 10
            let rs = rhs.count * 100 + rhs.anchorCount * 30 + rhs.studioCount * 10
            if ls != rs { return ls < rs }
            return lhs.name > rhs.name
        }
        let primaryAccent = best?.accent
        var altAccent: String?
        var altSpeaker: String?
        if let primaryAccent, !primaryAccent.isEmpty {
            for match in matches {
                if let alt = preferredAlternateClip(in: match, excludingAccent: primaryAccent) {
                    altAccent = alt.clip.accentCode
                    altSpeaker = alt.speaker.name
                    break
                }
            }
        }
        return AnchorSummary(
            primaryAccent: primaryAccent,
            primarySpeaker: best?.name,
            alternateAccent: altAccent,
            alternateSpeaker: altSpeaker
        )
    }

    private func hydrateCorePackIfNeeded(_ code: String) {
        guard !hydratedLanguages.contains(code), activeCoreDownloads[code] == nil else { return }
        hydratedLanguages.insert(code)
        let epoch = downloadEpochs[code] ?? 0
        let storage = self.storage
        Task { @MainActor [weak self] in
            let loaded = await Task.detached(priority: .utility) {
                storage.loadCorePack(language: code)
            }.value
            guard let self, (self.downloadEpochs[code] ?? 0) == epoch, self.activeCoreDownloads[code] == nil else {
                return
            }
            if let loaded {
                self.coreReaders[code] = loaded.reader
                self.corePackStates[code] = .installed(
                    termCount: loaded.reader.header.termCount, bytes: loaded.bytes)
                self.revision += 1
            } else {
                self.corePackStates[code] = .idle
            }
        }
    }

    private func loadCoreReaderIfPresent(for code: String) -> VpackReader? {
        if let cached = coreReaders[code] { return cached }
        if let loaded = storage.loadCorePack(language: code) {
            coreReaders[code] = loaded.reader
            corePackStates[code] = .installed(termCount: loaded.reader.header.termCount, bytes: loaded.bytes)
            hydratedLanguages.insert(code)
            return loaded.reader
        }
        return nil
    }

    private func loadBloomFilterIfPresent(for code: String) -> VpackBloomFilter? {
        if let cached = bloomFilters[code] { return cached }
        if let loaded = storage.loadBloomFilter(language: code) {
            bloomFilters[code] = loaded
            return loaded
        }
        return nil
    }

    private func loadCachedBucketReader(language: String, bucketHex: String) -> VpackReader? {
        let key = "\(language):\(bucketHex.lowercased())"
        if let cached = bucketReaders[key] {
            touchMemoryBucket(key)
            if let url = try? storage.bucketURL(language: language, bucketHex: bucketHex),
                let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize).map(Int64.init)
            {
                storage.touchBucket(language: language, bucketHex: bucketHex, bytes: size)
            }
            return cached
        }
        if let reader = storage.loadCachedBucket(language: language, bucketHex: bucketHex) {
            storeMemoryBucket(key: key, reader: reader)
            return reader
        }
        return nil
    }

    private func fetchAndCacheBucket(language: String, bucketHex: String) async -> VpackReader? {
        let key = "\(language):\(bucketHex.lowercased())"
        if let existing = inFlightBucketFetches[key] {
            return await existing.value
        }
        let client = self.cdnClient
        let storage = self.storage
        let task = Task<VpackReader?, Never> {
            do {
                let data = try await client.fetchBucket(language: language, bucketHex: bucketHex)
                try Task.checkCancellation()
                return try await Task.detached(priority: .userInitiated) {
                    try storage.storeVerifiedBucket(data, language: language, bucketHex: bucketHex)
                }.value
            } catch {
                return nil
            }
        }
        inFlightBucketFetches[key] = task
        let reader = await task.value
        if inFlightBucketFetches[key] == task {
            inFlightBucketFetches.removeValue(forKey: key)
        }
        if let reader {
            storeMemoryBucket(key: key, reader: reader)
        }
        return reader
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
