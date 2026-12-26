import Foundation
import VipiCore

/// Resolved Stage 1/Stage 2 human term matches for one utterance span, including exact word matches
/// and sequential constituent parts when a compound/elision misses exact lookup.
struct SpanMatchResolution: Sendable {
    let phrase: PronunciationTermMatch?
    let words: [Int: PronunciationTermMatch]
    let compoundWords: [Int: [(part: String, match: PronunciationTermMatch?)]]
    let studioSubPhraseSegments: [PhraseStitchSegment]
    let studioSubPhraseMatches: [String: PronunciationTermMatch]
}

/// Bounded parallel Stage 2 bucket prefetch, lazy Bloom re-hydration, and compound-aware span
/// match resolution for `NativePronunciationStore`.
extension NativePronunciationStore {
    private struct PrefetchItem: Sendable {
        let text: String
        let language: String
    }

    private struct BucketTarget: Hashable, Sendable {
        let language: String
        let bucketHex: String
    }

    /// Resolves whole-phrase, exact word-span, and sequential compound-fallback matches for
    /// `HumanSpeechStitcher` so DSP stitching executes completely off `@MainActor`.
    func resolveSpanMatches(
        text: String,
        language: String,
        usesWholePhrase: Bool,
        tokens: [PronunciationWordSpan],
        allowNetwork: Bool
    ) async -> SpanMatchResolution {
        if usesWholePhrase {
            let match = await lookupTerm(rawText: text, language: language, allowNetwork: allowNetwork)
            return SpanMatchResolution(
                phrase: match,
                words: [:],
                compoundWords: [:],
                studioSubPhraseSegments: [],
                studioSubPhraseMatches: [:]
            )
        }
        var subPhraseMatches: [String: PronunciationTermMatch] = [:]
        let subPhraseSegments: [PhraseStitchSegment]
        if tokens.count > PronunciationTextNormalizer.minStudioPhraseWords {
            subPhraseSegments = StudioPhraseResolver.planGreedySubPhraseSpans(tokens) { key in
                if subPhraseMatches[key] != nil { return true }
                guard let hit = cachedLookupTerm(rawText: key, language: language),
                    Self.preferredPrimaryClip(in: hit, token: key, studioOnly: true) != nil
                else {
                    return false
                }
                subPhraseMatches[key] = hit
                return true
            }
        } else {
            subPhraseSegments = []
        }
        var matches: [Int: PronunciationTermMatch] = [:]
        var compounds: [Int: [(part: String, match: PronunciationTermMatch?)]] = [:]
        matches.reserveCapacity(tokens.count)

        for (idx, span) in tokens.enumerated() {
            if Task.isCancelled { break }
            if let match = await lookupTerm(rawText: span.token, language: language, allowNetwork: allowNetwork),
                !match.allClips.isEmpty
            {
                matches[idx] = match
                continue
            }
            let parts = PronunciationTextNormalizer.splitCompoundFallback(span.token, language: language)
            guard !parts.isEmpty else { continue }
            var resolvedParts: [(part: String, match: PronunciationTermMatch?)] = []
            resolvedParts.reserveCapacity(parts.count)
            for part in parts {
                if Task.isCancelled { break }
                let partMatch = await lookupTerm(rawText: part, language: language, allowNetwork: allowNetwork)
                let usable = partMatch.flatMap { $0.allClips.isEmpty ? nil : $0 }
                resolvedParts.append((part, usable))
            }
            if resolvedParts.count == parts.count && resolvedParts.allSatisfy({ $0.match != nil }) {
                compounds[idx] = resolvedParts
            }
        }
        return SpanMatchResolution(
            phrase: nil,
            words: matches,
            compoundWords: compounds,
            studioSubPhraseSegments: subPhraseSegments,
            studioSubPhraseMatches: subPhraseMatches
        )
    }

    private func canRehydrateBloomLanguage(_ code: String) -> Bool {
        !offlineOnly && (isStudioPhrases || isCorePackInstalled(for: code))
    }

    func canAttemptLazyBloomRehydration(for language: String) -> Bool {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty, canRehydrateBloomLanguage(code) else { return false }
        if loadBloomFilterIfPresent(for: code) != nil { return false }
        if let until = bloomRehydrateBackoffUntil[code], clock() < until {
            return false
        }
        return true
    }

    /// Lazily re-fetches and verifies `{lang}-bloom-v1.bin` from the signed catalog whenever a
    /// language's Stage 1 Core Pack is installed (or for `studio-phrases-v1` Stage-2 phrase lookup),
    /// the Bloom file is missing, and `!offlineOnly`.
    func rehydrateBloomIfNeeded(for language: String) async -> VpackBloomFilter? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !code.isEmpty else { return nil }
        if let loaded = loadBloomFilterIfPresent(for: code) {
            return loaded
        }
        guard canRehydrateBloomLanguage(code), !Task.isCancelled else { return nil }
        if let until = bloomRehydrateBackoffUntil[code], clock() < until {
            return nil
        }
        if let existing = inFlightBloomRehydrations[code] {
            return await existing.value
        }

        let epoch = downloadEpochs[code] ?? 0
        let erasureGen = storage.currentErasureGeneration()
        let task = Task<VpackBloomFilter?, Never> { @MainActor [weak self] in
            defer { self?.inFlightBloomRehydrations.removeValue(forKey: code) }
            guard let self, !Task.isCancelled, (self.downloadEpochs[code] ?? 0) == epoch,
                self.canRehydrateBloomLanguage(code)
            else {
                return nil
            }
            do {
                let manifest = try await self.fetchCatalogIfNeeded()
                guard !Task.isCancelled, !self.offlineOnly, (self.downloadEpochs[code] ?? 0) == epoch else {
                    return nil
                }
                guard let entry = manifest.entry(for: code), let bloomSpec = entry.bloom else {
                    self.recordBloomRehydrationBackoff(for: code)
                    return nil
                }
                let bytes = try await self.cdnClient.fetchBloomFilter(
                    language: code,
                    relativePath: bloomSpec.path,
                    expectedBytes: bloomSpec.bytes,
                    expectedSha256: bloomSpec.sha256
                )
                guard !Task.isCancelled, (self.downloadEpochs[code] ?? 0) == epoch,
                    self.canRehydrateBloomLanguage(code)
                else {
                    return nil
                }
                let filter = try self.installBloomFilterData(
                    bytes,
                    language: code,
                    bucketCount: entry.buckets.numBuckets,
                    expectedErasureGeneration: erasureGen
                )
                self.bucketUrlTemplates[code] = entry.buckets.urlTemplate
                self.storage.recordBloomMetadata(
                    language: code,
                    sha256: bloomSpec.sha256,
                    bucketCount: entry.buckets.numBuckets,
                    urlTemplate: entry.buckets.urlTemplate
                )
                return filter
            } catch is CancellationError {
                return nil
            } catch {
                self.recordBloomRehydrationBackoff(for: code)
                return nil
            }
        }
        inFlightBloomRehydrations[code] = task
        return await task.value
    }

    /// Returns `true` when any phrase or word (including compound-fallback parts) missed local
    /// Stage 1/Stage 2 cache AND either hits the local Bloom filter or qualifies for lazy Bloom
    /// re-hydration while `!offlineOnly`.
    func hasPendingStage2Candidates(for spans: [(text: String, language: String)]) -> Bool {
        if hasPendingStage2CandidatesSelf(for: spans) { return true }
        if resolvedCompanionStudio()?.hasPendingStage2CandidatesSelf(for: spans) == true { return true }
        if let phrases = resolvedCompanionStudioPhrases() {
            let eligibleSpans = spans.filter { StudioPhrasesStore.isEligiblePhrase($0.text, language: $0.language) }
            if !eligibleSpans.isEmpty && phrases.hasPendingStage2CandidatesSelf(for: eligibleSpans) {
                return true
            }
        }
        return false
    }

    func hasPendingStage2CandidatesSelf(for spans: [(text: String, language: String)]) -> Bool {
        guard !offlineOnly else { return false }
        for span in spans {
            let code = PronunciationTextNormalizer.canonicalizeLanguage(span.language)
            guard !code.isEmpty else { continue }
            let bloom = loadBloomFilterIfPresent(for: code)
            let canLazyHydrate = bloom == nil && canAttemptLazyBloomRehydration(for: code)
            guard bloom != nil || canLazyHydrate else { continue }

            var hasLocalMiss = false
            let localPhrase = cachedLookupTermSelf(rawText: span.text, language: code)
            let needsPhraseStage2 = localPhrase == nil || (isStudioPhrases && localPhrase!.allClips.count < 2)
            if needsPhraseStage2 {
                let phraseCandidates = PronunciationTextNormalizer.lookupCandidates(span.text, language: code)
                if !phraseCandidates.isEmpty {
                    hasLocalMiss = true
                    if let bloom,
                        phraseCandidates.contains(where: { bloom.mightContain(language: code, canonicalKey: $0) })
                    {
                        return true
                    }
                }
            }
            if !isStudioPhrases {
                for token in PronunciationTokenizer.tokenize(span.text, language: code) {
                    if cachedLookupTermSelf(rawText: token.token, language: code) == nil {
                        let wordCandidates = PronunciationTextNormalizer.lookupCandidates(token.token, language: code)
                        if !wordCandidates.isEmpty {
                            hasLocalMiss = true
                            if let bloom,
                                wordCandidates.contains(where: { bloom.mightContain(language: code, canonicalKey: $0) })
                            {
                                return true
                            }
                        }
                        let parts = PronunciationTextNormalizer.splitCompoundFallback(token.token, language: code)
                        for part in parts where cachedLookupTermSelf(rawText: part, language: code) == nil {
                            hasLocalMiss = true
                            if let bloom, bloom.mightContain(language: code, canonicalKey: part) {
                                return true
                            }
                        }
                    }
                }
            }
            if hasLocalMiss && canLazyHydrate {
                return true
            }
        }
        return false
    }

    /// Bounded, genuinely cancellable parallel Stage 2 bucket prefetch (`<= 8` concurrent fetches).
    /// Cancelling either via `timeoutSeconds` (`1.8s` default) OR caller cancellation immediately
    /// unblocks and cancels any underlying `URLSessionDataTask` when no waiters remain.
    func prefetchStage2Buckets(for spans: [(text: String, language: String)], timeoutSeconds: Double = 1.8) async {
        guard !offlineOnly, !Task.isCancelled else { return }
        let items = spans.map { PrefetchItem(text: $0.text, language: $0.language) }
        let timeoutMs = max(1, Int((timeoutSeconds * 1000.0).rounded()))
        let studio = resolvedCompanionStudio()
        let phrases = resolvedCompanionStudioPhrases()
        let phraseItems =
            phrases != nil
            ? items.filter { StudioPhrasesStore.isEligiblePhrase($0.text, language: $0.language) }
            : []
        await withTaskGroup(of: Bool.self) { group in
            var workerCount = 1
            group.addTask {
                await self.runParallelStage2Prefetch(items: items)
                return true
            }
            if let studio {
                workerCount += 1
                group.addTask {
                    await studio.runParallelStage2Prefetch(items: items)
                    return true
                }
            }
            if let phrases, !phraseItems.isEmpty {
                workerCount += 1
                group.addTask {
                    await phrases.runParallelStage2Prefetch(items: phraseItems)
                    return true
                }
            }
            group.addTask {
                try? await Task.sleep(for: .milliseconds(timeoutMs))
                return false
            }
            var workersFinished = 0
            while let isWorker = await group.next() {
                if !isWorker { break }
                workersFinished += 1
                if workersFinished >= workerCount { break }
            }
            group.cancelAll()
        }
    }

    private func runParallelStage2Prefetch(items: [PrefetchItem]) async {
        var uniqueLanguages: [String] = []
        var seenLanguages = Set<String>()
        for item in items {
            let code = PronunciationTextNormalizer.canonicalizeLanguage(item.language)
            if !code.isEmpty, seenLanguages.insert(code).inserted {
                uniqueLanguages.append(code)
            }
        }

        for code in uniqueLanguages {
            if Task.isCancelled { return }
            if !hydratedLanguages.contains(code) {
                await warmLanguage(code)
            }
            if bloomFilters[code] == nil {
                _ = await rehydrateBloomIfNeeded(for: code)
            }
        }
        guard !Task.isCancelled else { return }

        var targets: [BucketTarget] = []
        var seenTargets = Set<BucketTarget>()

        func enqueueIfBloomHit(key: String, code: String, bloom: VpackBloomFilter, count: Int) {
            guard targets.count < Self.maxPrefetchBuckets else { return }
            guard !key.isEmpty, bloom.mightContain(language: code, canonicalKey: key) else { return }
            let hex = VpackBucketKey.bucketHex(language: code, canonicalKey: key, bucketCount: count)
            let memKey = "\(code):\(hex.lowercased())"
            guard bucketReaders[memKey] == nil, !storage.hasCachedBucket(language: code, bucketHex: hex) else { return }
            let target = BucketTarget(language: code, bucketHex: hex)
            if seenTargets.insert(target).inserted {
                targets.append(target)
            }
        }

        for item in items {
            if Task.isCancelled || targets.count >= Self.maxPrefetchBuckets { break }
            let code = PronunciationTextNormalizer.canonicalizeLanguage(item.language)
            guard !code.isEmpty, let bloom = bloomFilters[code] else { continue }
            collectPrefetchKeys(text: item.text, code: code, maxTargets: Self.maxPrefetchBuckets - targets.count) {
                key in
                enqueueIfBloomHit(key: key, code: code, bloom: bloom, count: bucketCount(for: code))
            }
        }

        guard !targets.isEmpty, !Task.isCancelled else { return }

        let maxConcurrency = min(Self.maxConcurrentStage2Fetches, targets.count)
        await withTaskGroup(of: Void.self) { group in
            var nextIndex = 0
            while nextIndex < maxConcurrency {
                let target = targets[nextIndex]
                nextIndex += 1
                group.addTask {
                    _ = await self.fetchAndCacheBucket(language: target.language, bucketHex: target.bucketHex)
                }
            }
            while await group.next() != nil {
                guard !Task.isCancelled, nextIndex < targets.count else { continue }
                let target = targets[nextIndex]
                nextIndex += 1
                group.addTask {
                    _ = await self.fetchAndCacheBucket(language: target.language, bucketHex: target.bucketHex)
                }
            }
        }
    }

    private func collectPrefetchKeys(
        text: String,
        code: String,
        maxTargets: Int,
        enqueue: (String) -> Void
    ) {
        guard maxTargets > 0 else { return }
        let localPhrase = cachedLookupTermSelf(rawText: text, language: code)
        if localPhrase == nil || (isStudioPhrases && localPhrase!.allClips.count < 2) {
            for key in PronunciationTextNormalizer.lookupCandidates(text, language: code) {
                enqueue(key)
            }
        }
        guard !isStudioPhrases else { return }
        for token in PronunciationTokenizer.tokenize(text, language: code) {
            if cachedLookupTermSelf(rawText: token.token, language: code) == nil {
                for key in PronunciationTextNormalizer.lookupCandidates(token.token, language: code) {
                    enqueue(key)
                }
                for part in PronunciationTextNormalizer.splitCompoundFallback(token.token, language: code)
                where cachedLookupTermSelf(rawText: part, language: code) == nil {
                    enqueue(part)
                }
            }
        }
    }

    func fetchAndCacheBucket(language: String, bucketHex: String) async -> VpackReader? {
        guard !Task.isCancelled, !offlineOnly else { return nil }
        let key = "\(language):\(bucketHex.lowercased())"
        if let existingReader = loadInMemoryBucketReader(language: language, bucketHex: bucketHex) {
            return existingReader
        }
        if let diskReader = storage.loadCachedBucket(language: language, bucketHex: bucketHex) {
            storeMemoryBucket(key: key, reader: diskReader)
            return diskReader
        }
        let relativePath = resolvedBucketRelativePath(language: language, bucketHex: bucketHex)
        let entry: InFlightBucketFetch
        if let existing = inFlightBucketFetches[key] {
            entry = existing
        } else {
            let created = InFlightBucketFetch()
            let client = self.cdnClient
            let storage = self.storage
            let erasureGen = storage.currentErasureGeneration()
            created.underlying = Task { @MainActor [weak self, weak created] in
                var fetchedReader: VpackReader? = nil
                var evictedKeys: [String] = []
                defer { created?.finish(with: fetchedReader) }
                do {
                    let data = try await client.fetchBucket(
                        language: language, bucketHex: bucketHex, relativePath: relativePath)
                    try Task.checkCancellation()
                    let stored = try await Task.detached(priority: .userInitiated) {
                        try storage.storeVerifiedBucketWithEvictions(
                            data,
                            language: language,
                            bucketHex: bucketHex,
                            expectedErasureGeneration: erasureGen
                        )
                    }.value
                    fetchedReader = stored.reader
                    evictedKeys = stored.evictedMemoryKeys
                } catch {
                    fetchedReader = nil
                }
                guard let self, let created else {
                    fetchedReader = nil
                    return
                }
                let stillCurrent = self.inFlightBucketFetches[key] === created
                if stillCurrent {
                    self.inFlightBucketFetches.removeValue(forKey: key)
                }
                guard !Task.isCancelled, !self.offlineOnly, stillCurrent else {
                    fetchedReader = nil
                    return
                }
                if let fetchedReader {
                    self.storeMemoryBucket(key: key, reader: fetchedReader)
                    for evictedKey in evictedKeys {
                        self.evictInMemoryBucketReader(key: evictedKey)
                    }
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

    func cancelInFlightNetworkWorkForOfflineOnly() {
        let activeFetches = Array(inFlightBucketFetches.values)
        inFlightBucketFetches.removeAll()
        for entry in activeFetches {
            entry.underlying?.cancel()
            entry.finish(with: nil)
        }
        for task in inFlightBloomRehydrations.values {
            task.cancel()
        }
        inFlightBloomRehydrations.removeAll()
        for task in inFlightCoreRefreshes.values {
            task.cancel()
        }
        inFlightCoreRefreshes.removeAll()
        let autoCodes = Array(automaticCoreDownloads)
        automaticCoreDownloads.removeAll()
        for code in autoCodes {
            _ = bumpDownloadEpoch(for: code)
            activeCoreDownloads.removeValue(forKey: code)?.cancel()
            if case .downloading = corePackStates[code] {
                setCorePackState(.idle, for: code)
            }
        }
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

    func installedLanguageNoticeLinks() -> [(language: String, displayName: String, url: URL)] {
        let manifest = cachedCatalog?.manifest
        var langs = Set(storage.installedCorePackLanguages())
        langs.formUnion(coreReaders.keys)
        langs.formUnion(storage.cachedBucketLanguages())
        var links: [(language: String, displayName: String, url: URL)] = []
        for lang in langs {
            let noticesPath = manifest?.entry(for: lang)?.notices ?? "v1/\(lang)/THIRD_PARTY_AUDIO_NOTICES.json"
            guard let url = try? cdnClient.resolvedURL(relativePath: noticesPath) else { continue }
            links.append((lang, PronunciationAttributionFormatter.languageDisplayName(for: lang), url))
        }
        return links.sorted { lhs, rhs in
            if lhs.displayName != rhs.displayName { return lhs.displayName < rhs.displayName }
            return lhs.language < rhs.language
        }
    }

    func hasFreshCachedCatalog() -> Bool {
        guard let cached = cachedCatalog else { return false }
        let nowUptime = clock()
        return nowUptime >= cached.fetchedAtUptime
            && (nowUptime - cached.fetchedAtUptime) < Self.catalogCacheTTLSeconds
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
                let template = storage.bucketUrlTemplate(for: code)
                return (core, bloom, count, template)
            }.value
            guard let self, (self.downloadEpochs[code] ?? 0) == epoch, self.activeCoreDownloads[code] == nil else {
                return
            }
            if let core = loaded.0 {
                self.coreReaders[code] = core.reader
                self.setCorePackState(
                    .installed(termCount: core.reader.header.termCount, bytes: core.bytes), for: code)
                self.bumpRevision()
            } else if self.corePackStates[code] != .unavailable {
                self.setCorePackState(.idle, for: code)
            }
            if let bloom = loaded.1 {
                self.bloomFilters[code] = bloom
            }
            if let count = loaded.2, PronunciationCatalogParser.isValidBucketCount(count) {
                self.bucketCounts[code] = count
            }
            if let template = loaded.3 {
                self.bucketUrlTemplates[code] = template
            }
        }
    }

    func fetchCatalogIfNeeded(allowCellular: Bool = true) async throws -> VpackCatalogManifest {
        if let cached = cachedCatalog, hasFreshCachedCatalog() {
            return cached.manifest
        }
        let manifest = try await cdnClient.fetchCatalog(allowCellular: allowCellular)
        cachedCatalog = (manifest, clock())
        reconcileCatalogUpdate(manifest)
        return manifest
    }

    func resolvedBucketRelativePath(language: String, bucketHex: String) -> String? {
        let template =
            cachedCatalog?.manifest.entry(for: language)?.buckets.urlTemplate
            ?? bucketUrlTemplates[language]
            ?? storage.bucketUrlTemplate(for: language)
        guard let template, template.contains("{bucket_hex}") else {
            return nil
        }
        return template.replacingOccurrences(of: "{bucket_hex}", with: bucketHex.lowercased())
    }

    private func recordBloomRehydrationBackoff(for code: String) {
        let failures = (bloomRehydrateFailureCount[code] ?? 0) + 1
        bloomRehydrateFailureCount[code] = failures
        let factor = Double(1 << min(failures - 1, 4))
        let delay = min(Self.maxBloomBackoffSeconds, Self.initialBloomBackoffSeconds * factor)
        bloomRehydrateBackoffUntil[code] = clock() + delay
    }
}
