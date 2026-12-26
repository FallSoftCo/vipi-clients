import Foundation
import VipiCore

/// Catalog reconciliation (Core Pack / Bloom / `num_buckets` / `url_template` refresh) and
/// atomic privacy erasure for `NativePronunciationStore`.
extension NativePronunciationStore {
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
        for task in inFlightCoreRefreshes.values {
            task.cancel()
        }
        inFlightCoreRefreshes.removeAll()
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
        bucketUrlTemplates = bucketUrlTemplates.filter { installed.contains($0.key) }
        resolvedCompanionStudio()?.clearTransientCache()
        resolvedCompanionStudioPhrases()?.wipeAllForLifecycleReset()
        bumpRevision()
    }

    /// Wipes Stage 2 cache, ALL Bloom filters, cancels pending downloads, clears `cachedCatalog`
    /// & orphan staging files, and resets the persisted `offlineOnly` toggle during local account deletion.
    func resetForAccountDeletion() {
        for (code, task) in activeCoreDownloads {
            _ = bumpDownloadEpoch(for: code)
            task.cancel()
            if case .downloading = corePackStates[code] {
                setCorePackState(.idle, for: code)
            }
        }
        activeCoreDownloads.removeAll()
        automaticCoreDownloads.removeAll()
        clearTransientCache()
        resolvedCompanionStudio()?.resetForAccountDeletion()
        bloomFilters.removeAll()
        bucketCounts.removeAll()
        bucketUrlTemplates.removeAll()
        storage.clearAllBloomFilters()
        offlineOnly = false
        clearOfflineOnlyPreference()
        bumpRevision()
    }

    /// Atomically cancels all downloads/fetches and wipes BOTH Core Packs (`StudioPhrasePacks/`)
    /// AND Stage-2 buckets (`StudioPhraseBuckets/`) on account deletion, sign-out, or switch.
    func wipeAllForLifecycleReset() {
        for (code, task) in activeCoreDownloads {
            _ = bumpDownloadEpoch(for: code)
            task.cancel()
        }
        activeCoreDownloads.removeAll()
        automaticCoreDownloads.removeAll()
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
        for task in inFlightCoreRefreshes.values {
            task.cancel()
        }
        inFlightCoreRefreshes.removeAll()
        bloomRehydrateBackoffUntil.removeAll()
        bloomRehydrateFailureCount.removeAll()
        coreReaders.removeAll()
        hydratedLanguages.removeAll()
        for code in Array(corePackStates.keys) {
            setCorePackState(.idle, for: code)
        }
        bloomFilters.removeAll()
        bucketReaders.removeAll()
        bucketReaderOrder.removeAll()
        bucketCounts.removeAll()
        bucketUrlTemplates.removeAll()
        cachedCatalog = nil
        storage.wipeAllDiskData()
        offlineOnly = false
        clearOfflineOnlyPreference()
        bumpRevision()
    }

    /// Reconciles installed Core Packs, persistent Blooms, `num_buckets`, and `url_template` against a
    /// freshly fetched `catalog-v1.json` so stale packs, empty 24-byte Blooms, or changed bucket layouts
    /// refresh cleanly without requiring manual delete & re-download.
    func reconcileCatalogUpdate(_ manifest: VpackCatalogManifest) {
        var installed = Set(storage.installedCorePackLanguages())
        installed.formUnion(coreReaders.keys)
        for code in installed {
            guard let entry = manifest.entry(for: code) else { continue }
            reconcileInstalledLanguage(code, entry: entry)
        }
    }

    func reconcileInstalledLanguage(_ code: String, entry: VpackCatalogEntry) {
        guard !code.isEmpty else { return }

        // 1. Reconcile Stage-2 bucket topology (`num_buckets` and `url_template`).
        let previousCount = bucketCounts[code] ?? storage.bucketCount(for: code)
        let previousTemplate = bucketUrlTemplates[code] ?? storage.bucketUrlTemplate(for: code)
        let topologyChanged =
            (previousCount != nil && previousCount != entry.buckets.numBuckets)
            || (previousTemplate != nil && previousTemplate != entry.buckets.urlTemplate)
        if topologyChanged {
            let prefix = "\(code):"
            for (key, fetch) in inFlightBucketFetches where key.hasPrefix(prefix) {
                inFlightBucketFetches.removeValue(forKey: key)
                fetch.underlying?.cancel()
                fetch.finish(with: nil)
            }
            for key in Array(bucketReaders.keys) where key.hasPrefix(prefix) {
                bucketReaders.removeValue(forKey: key)
            }
            bucketReaderOrder.removeAll { $0.hasPrefix(prefix) }
            storage.clearCachedBuckets(for: code)
        }
        bucketCounts[code] = entry.buckets.numBuckets
        bucketUrlTemplates[code] = entry.buckets.urlTemplate
        storage.setBucketCount(entry.buckets.numBuckets, for: code)
        storage.setBucketUrlTemplate(entry.buckets.urlTemplate, for: code)

        guard !offlineOnly else { return }

        // 2. Reconcile persistent Stage-2 Bloom filter (`bloom.sha256` change or missing Bloom).
        if let bloomSpec = entry.bloom {
            let savedBloomSha = storage.installedBloomSha256(for: code)
            let needsBloomRefresh =
                (savedBloomSha == nil || savedBloomSha != bloomSpec.sha256.lowercased())
                || loadBloomFilterIfPresent(for: code) == nil
            if needsBloomRefresh, inFlightBloomRehydrations[code] == nil {
                scheduleBloomRefresh(code: code, entry: entry, bloomSpec: bloomSpec)
            }
        }

        // 3. Reconcile installed Stage-1 Core Pack (`sha256` or `pack_rev` advancement).
        let savedCoreSha = storage.installedCorePackSha256(for: code)
        let savedCoreRev = storage.installedCorePackRevision(for: code)
        let coreChanged =
            (savedCoreSha != nil && savedCoreSha != entry.corePack.sha256.lowercased())
            || (savedCoreRev != nil && entry.packRevision > savedCoreRev!)
        if coreChanged, activeCoreDownloads[code] == nil, inFlightCoreRefreshes[code] == nil {
            scheduleCorePackRefresh(code: code, entry: entry)
        }
    }

    private func scheduleBloomRefresh(
        code: String,
        entry: VpackCatalogEntry,
        bloomSpec: VpackCatalogBloom
    ) {
        let epoch = downloadEpochs[code] ?? 0
        let erasureGen = storage.currentErasureGeneration()
        let task = Task<VpackBloomFilter?, Never> { @MainActor [weak self] in
            defer { self?.inFlightBloomRehydrations.removeValue(forKey: code) }
            guard let self, !Task.isCancelled, !self.offlineOnly,
                (self.downloadEpochs[code] ?? 0) == epoch,
                self.isCorePackInstalled(for: code)
            else { return nil }
            do {
                let bytes = try await self.cdnClient.fetchBloomFilter(
                    language: code,
                    relativePath: bloomSpec.path,
                    expectedBytes: bloomSpec.bytes,
                    expectedSha256: bloomSpec.sha256,
                    allowCellular: CellularDownloadPreference.isAllowed(defaults: self.defaults)
                )
                guard !Task.isCancelled, !self.offlineOnly,
                    (self.downloadEpochs[code] ?? 0) == epoch,
                    self.isCorePackInstalled(for: code)
                else { return nil }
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
            } catch {
                return nil
            }
        }
        inFlightBloomRehydrations[code] = task
    }

    private func scheduleCorePackRefresh(code: String, entry: VpackCatalogEntry) {
        let epoch = downloadEpochs[code] ?? 0
        let client = self.cdnClient
        let storage = self.storage
        let networkCheck = self.networkCheck
        let task = Task<Void, Never> { @MainActor [weak self] in
            defer { self?.inFlightCoreRefreshes.removeValue(forKey: code) }
            guard let self, !Task.isCancelled, !self.offlineOnly,
                (self.downloadEpochs[code] ?? 0) == epoch
            else { return }
            let allowed = await networkCheck(false)
            guard allowed, !Task.isCancelled, !self.offlineOnly,
                (self.downloadEpochs[code] ?? 0) == epoch
            else { return }
            let tempURL = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-core-refresh-\(code)-\(UUID().uuidString).partial")
            defer { try? FileManager.default.removeItem(at: tempURL) }
            do {
                try await client.downloadCorePack(
                    relativePath: entry.corePack.path,
                    to: tempURL,
                    expectedBytes: entry.corePack.bytes,
                    expectedSha256: entry.corePack.sha256,
                    allowCellular: false,
                    onProgress: { _ in }
                )
                guard !Task.isCancelled, !self.offlineOnly,
                    (self.downloadEpochs[code] ?? 0) == epoch
                else { return }
                let installed = try await Task.detached(priority: .utility) {
                    try storage.installVerifiedCorePack(
                        from: tempURL, language: code, expectedSha256: entry.corePack.sha256)
                }.value
                guard !Task.isCancelled, (self.downloadEpochs[code] ?? 0) == epoch else { return }
                self.coreReaders[code] = installed.reader
                self.setCorePackState(
                    .installed(termCount: installed.reader.header.termCount, bytes: installed.bytes), for: code)
                storage.recordCorePackMetadata(
                    language: code,
                    sha256: entry.corePack.sha256,
                    packRevision: entry.packRevision,
                    bucketCount: entry.buckets.numBuckets,
                    urlTemplate: entry.buckets.urlTemplate
                )
                self.bumpRevision()
            } catch {
                // Keep existing verified Core Pack intact on transient refresh errors.
            }
        }
        inFlightCoreRefreshes[code] = task
    }
}
