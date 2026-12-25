package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackBucketKey
import co.fallsoft.vipi.pronunciation.VpackCatalogManifest
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.pronunciation.VpackTerm
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Two-stage privacy-preserving native human pronunciation store:
 * - Stage 1 (Core Packs): `noBackupFilesDir/pronunciation-packs/{lang}-core-v1.vpack` (100% offline).
 * - Stage 2 (Hybrid `k ~= 100` LRU Cache <= 30 MiB): `cacheDir/pronunciation-buckets/{lang}/{hex}.vpack`
 *   gated by persistent `VBF1` Bloom (`noBackupFilesDir/pronunciation-bloom/{lang}-bloom-v1.bin`)
 *   with lazy single-flight re-hydration + bounded backoff and exact-first Stage 1 -> Stage 2 lookup.
 */
internal class PronunciationStoreInstance(
    private val noBackupFilesDir: File,
    private val cacheDir: File,
    private val cdnClient: PronunciationCdnClient = PronunciationCdnClient(),
    private val isOfflineOnlyProvider: () -> Boolean = { false },
    val maxBucketCacheBytes: Long = DEFAULT_MAX_BUCKET_CACHE_BYTES,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val catalogTtlMs: Long = DEFAULT_CATALOG_TTL_MS,
    private val coreDirName: String = CORE_DIR_NAME,
    private val bucketsDirName: String = BUCKETS_DIR_NAME,
    private val bloomDirName: String = BLOOM_DIR_NAME,
    internal val allowStudio: Boolean = cdnClient.allowStudio,
    internal val companionStudioStore: PronunciationStoreInstance? = null,
) {
    internal val isStudioPhrases: Boolean = cdnClient.isStudioPhrases
    @Volatile internal var companionStudioPhrasesStore: PronunciationStoreInstance? = null

    private val coreLock = Any()
    private val stage2Lock = Any()
    private val purgeEpoch = AtomicLong(0L)
    private val coreReaders = HashMap<String, VpackReader>()
    private val inFlightBuckets = ConcurrentHashMap<String, CompletableDeferred<VpackReader?>>()
    private val inFlightBloom = ConcurrentHashMap<String, CompletableDeferred<VpackBloomFilter?>>()
    private val activeTempPaths = ConcurrentHashMap.newKeySet<String>()
    private var cachedCatalog: VpackCatalogManifest? = null
    private var cachedCatalogFetchedAtMs: Long = 0L

    private val coreDir: File
        get() = File(noBackupFilesDir, coreDirName)

    private val bucketsRootDir: File
        get() = File(if (isStudioPhrases) noBackupFilesDir else cacheDir, bucketsDirName)

    private val bloomRootDir: File
        get() = File(noBackupFilesDir, bloomDirName)

    private val legacyCacheBloomRootDir: File
        get() = File(cacheDir, bloomDirName)

    private val stage2 =
        PronunciationStage2Cache(
            bucketsRootDir = bucketsRootDir,
            bloomRootDir = bloomRootDir,
            legacyCacheBloomRootDir = legacyCacheBloomRootDir,
            stage2Lock = stage2Lock,
            purgeEpoch = purgeEpoch,
            maxBucketCacheBytes = maxBucketCacheBytes,
            clockMs = clockMs,
            allowStudio = allowStudio,
        )

    init {
        sweepOrphanTempFiles()
    }

    internal fun inMemoryBucketReaderCount(): Int = stage2.inMemoryBucketReaderCount()

    internal fun cachedCatalogSnapshot(): VpackCatalogManifest? =
        synchronized(stage2Lock) { cachedCatalog }

    fun evictInMemoryBucketReaders() = stage2.evictInMemoryBucketReaders()

    /** Sweeps stale `.partial`/`.tmp-*` orphan files without touching active downloads or packs. */
    internal fun sweepOrphanTempFiles(extraActiveFiles: Set<File> = emptySet()): Int {
        val protectedPaths = HashSet<String>(activeTempPaths.size + extraActiveFiles.size)
        protectedPaths.addAll(activeTempPaths)
        extraActiveFiles.forEach { protectedPaths.add(it.absolutePath) }
        return PronunciationPackDiskOps.sweepOrphanTempFiles(
            listOf(coreDir, bucketsRootDir, bloomRootDir, legacyCacheBloomRootDir),
            protectedPaths,
        )
    }

    /** Returns `v1/catalog-v1.json`, reusing an in-memory copy within [catalogTtlMs]. */
    suspend fun getCatalog(forceRefresh: Boolean = false): VpackCatalogManifest {
        val epoch = purgeEpoch.get()
        if (!forceRefresh) {
            val now = clockMs()
            synchronized(stage2Lock) {
                val cached = cachedCatalog
                if (cached != null && now - cachedCatalogFetchedAtMs in 0L until catalogTtlMs) {
                    return cached
                }
            }
        }
        val fetched = cdnClient.fetchCatalog()
        synchronized(stage2Lock) {
            if (purgeEpoch.get() == epoch) {
                cachedCatalog = fetched
                cachedCatalogFetchedAtMs = clockMs()
            }
        }
        if (purgeEpoch.get() == epoch) {
            reconcileCachedStage2StateAgainstCatalog(fetched, epoch)
        }
        return fetched
    }

    /**
     * Reconciles Stage 2 bucket partitioning (`num_buckets` / `url_template`) and Bloom filter
     * digests (`bloom.sha256`) for all installed languages whenever `catalog-v1.json` refreshes
     * (F-P1-2). Clears stale Stage 2 buckets on `num_buckets` change and invalidates stale Bloom
     * filters so updated Bloom/buckets are fetched cleanly without breaking offline Core Packs.
     */
    private fun reconcileCachedStage2StateAgainstCatalog(
        catalog: VpackCatalogManifest,
        epoch: Long,
    ) {
        val installed = installedCoreLanguages()
        for (baseLang in installed) {
            if (purgeEpoch.get() != epoch) return
            val entry = catalog.entry(baseLang) ?: continue
            val meta = stage2.loadBucketMeta(baseLang)
            val bucketsChanged =
                meta.bucketCount != entry.buckets.numBuckets ||
                    (meta.urlTemplate != null && meta.urlTemplate != entry.buckets.urlTemplate)
            if (bucketsChanged) {
                stage2.purgeLanguageBucketsOnly(baseLang)
                stage2.persistMetadataIfEpoch(
                    baseLang = baseLang,
                    bucketCount = entry.buckets.numBuckets,
                    urlTemplate = entry.buckets.urlTemplate,
                    expectedEpoch = epoch,
                )
            }
            val catalogBloomSha = entry.bloom?.sha256
            val hasLocalBloom = stage2.bloomFile(baseLang).isFile
            if (catalogBloomSha == null) {
                if (hasLocalBloom || meta.bloomSha256 != null) {
                    stage2.invalidateBloomForRefresh(baseLang)
                    stage2.persistMetadataIfEpoch(
                        baseLang = baseLang,
                        clearBloomSha = true,
                        expectedEpoch = epoch,
                    )
                }
            } else if (hasLocalBloom && meta.bloomSha256 != catalogBloomSha) {
                stage2.invalidateBloomForRefresh(baseLang)
                stage2.persistMetadataIfEpoch(
                    baseLang = baseLang,
                    bucketCount = entry.buckets.numBuckets,
                    urlTemplate = entry.buckets.urlTemplate,
                    clearBloomSha = true,
                    expectedEpoch = epoch,
                )
            }
        }
    }

    /**
     * Returns `true` when the locally installed Core Pack for [language] differs from [catalog] in
     * `core_pack.sha256` or `pack_rev` (F-P1-2).
     */
    fun isCorePackOutdated(language: String, catalog: VpackCatalogManifest): Boolean {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return false
        val entry = catalog.entry(baseLang) ?: return false
        val reader = loadCoreReader(baseLang) ?: return false
        val meta = stage2.loadBucketMeta(baseLang)
        val installedRev = meta.packRev ?: reader.header.packRevision
        if (installedRev != entry.packRevision) return true
        val installedSha = meta.coreSha256 ?: computeFileSha256(corePackFile(baseLang))
        return installedSha != null && installedSha != entry.corePack.sha256
    }

    /**
     * Reconciles an installed [language] against a refreshed `catalog-v1.json` (F-P1-2):
     * - Purges Stage 2 buckets whenever `buckets.num_buckets` or `url_template` changed.
     * - Auto-refreshes the Stage 2 Bloom filter whenever `bloom.sha256` changed.
     * - Auto-refreshes the Stage 1 Core Pack when [refreshCorePack] is true and `core_pack.sha256`
     *   or `pack_rev` changed.
     *
     * Returns `true` if any artifact (Core Pack, Bloom, or Stage 2 buckets) was updated.
     */
    suspend fun reconcileInstalledWithCatalog(
        language: String,
        catalog: VpackCatalogManifest? = null,
        refreshCorePack: Boolean = true,
        forceCatalogRefresh: Boolean = false,
    ): Boolean {
        val baseLang = canonicalSafeLang(language)
        if (!isCorePackInstalled(baseLang)) return false
        val epoch = purgeEpoch.get()
        val activeCatalog = catalog ?: getCatalog(forceRefresh = forceCatalogRefresh)
        val entry = activeCatalog.entry(baseLang) ?: return false
        var updated = false

        val metaBefore = stage2.loadBucketMeta(baseLang)
        val bucketsChanged =
            metaBefore.bucketCount != entry.buckets.numBuckets ||
                (metaBefore.urlTemplate != null &&
                    metaBefore.urlTemplate != entry.buckets.urlTemplate)
        if (bucketsChanged) {
            stage2.purgeLanguageBucketsOnly(baseLang)
            stage2.persistMetadataIfEpoch(
                baseLang = baseLang,
                bucketCount = entry.buckets.numBuckets,
                urlTemplate = entry.buckets.urlTemplate,
                expectedEpoch = epoch,
            )
            updated = true
        }

        val coreOutdated = isCorePackOutdated(baseLang, activeCatalog)
        if (coreOutdated && refreshCorePack && !isOfflineOnlyProvider()) {
            downloadCorePackFromCdn(baseLang)
            return true
        }

        val bloomSpec = entry.bloom
        val metaNow = stage2.loadBucketMeta(baseLang)
        if (bloomSpec == null) {
            if (stage2.bloomFile(baseLang).isFile || metaNow.bloomSha256 != null) {
                stage2.invalidateBloomForRefresh(baseLang)
                stage2.persistMetadataIfEpoch(
                    baseLang = baseLang,
                    clearBloomSha = true,
                    expectedEpoch = epoch,
                )
                updated = true
            }
        } else if (
            !isOfflineOnlyProvider() &&
                (metaNow.bloomSha256 != bloomSpec.sha256 || !stage2.bloomFile(baseLang).isFile)
        ) {
            if (purgeEpoch.get() == epoch) {
                val bloomBytes = cdnClient.fetchBloomFilter(bloomSpec)
                stage2.installBloomFilterBytesIfEpoch(
                    language = baseLang,
                    rawBytes = bloomBytes,
                    bucketCount = entry.buckets.numBuckets,
                    urlTemplate = entry.buckets.urlTemplate,
                    expectedEpoch = epoch,
                    bloomSha256 = bloomSpec.sha256,
                )
                updated = true
            }
        }
        return updated
    }

    private fun computeFileSha256(file: File): String? {
        if (!file.isFile) return null
        return runCatching {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(32_768)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
            .getOrNull()
    }

    fun corePackFile(language: String): File =
        File(coreDir, "${canonicalSafeLang(language)}-core-v1.vpack")

    fun bloomFile(language: String): File = stage2.bloomFile(canonicalSafeLang(language))

    fun bucketMetaFile(language: String): File = stage2.bucketMetaFile(canonicalSafeLang(language))

    fun bucketFile(language: String, bucketHex: String): File =
        stage2.bucketFile(canonicalSafeLang(language), bucketHex)

    fun isCorePackInstalled(language: String): Boolean {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return false
        return loadCoreReader(baseLang) != null
    }

    fun installedCoreLanguages(): Set<String> {
        val found = HashSet<String>()
        synchronized(coreLock) { found.addAll(coreReaders.keys) }
        if (coreDir.isDirectory) {
            for (file in coreDir.listFiles().orEmpty()) {
                if (!file.isFile || !file.name.endsWith("-core-v1.vpack")) continue
                val lang = file.name.removeSuffix("-core-v1.vpack")
                if (PronunciationCdnClient.isSafeLangCode(lang) && loadCoreReader(lang) != null) {
                    found.add(lang)
                }
            }
        }
        return found
    }

    fun corePackStats(language: String): PronunciationPackState.Installed? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return null
        val file = corePackFile(baseLang)
        val reader = loadCoreReader(baseLang) ?: return null
        return PronunciationPackState.Installed(
            bytes = file.length(),
            termCount = reader.header.termCount,
            speakerCount = reader.header.speakerCount,
        )
    }

    /**
     * Atomically installs verified Stage 1 Core Pack bytes onto disk and opens via zero-copy mmap.
     */
    fun installCorePackBytes(language: String, rawBytes: ByteArray): VpackReader {
        val baseLang = canonicalSafeLang(language)
        val verified =
            if (allowStudio) VpackReader.parseStudio(rawBytes) else VpackReader.parse(rawBytes)
        require(verified.header.packKind == VpackPackKind.CORE) {
            "Expected CORE pack, got ${verified.header.packKind}"
        }
        require(verified.header.language == baseLang) {
            "Core pack language mismatch: ${verified.header.language} != $baseLang"
        }
        val target = corePackFile(baseLang)
        PronunciationPackDiskOps.atomicWrite(target, rawBytes)
        val mmapReader =
            PronunciationPackDiskOps.openMmapVerified(target, allowStudio = allowStudio)
        synchronized(coreLock) { coreReaders[baseLang] = mmapReader }
        stage2.persistMetadataIfEpoch(
            baseLang = baseLang,
            coreSha256 = PronunciationCdnClient.sha256Hex(rawBytes),
            packRev = mmapReader.header.packRevision,
            expectedEpoch = null,
        )
        return mmapReader
    }

    /** Installs a verified `VBF1` Bloom filter + optional bucket count/template into Stage 2. */
    fun installBloomFilterBytes(
        language: String,
        rawBytes: ByteArray,
        bucketCount: Int = VpackBucketKey.MIN_BUCKET_COUNT,
        urlTemplate: String? = null,
    ): VpackBloomFilter =
        requireNotNull(
            stage2.installBloomFilterBytesIfEpoch(
                language,
                rawBytes,
                bucketCount,
                urlTemplate,
                expectedEpoch = null,
            )
        )

    /** Downloads and verifies a Stage 1 Core Pack (and Bloom filter if online) from CDN catalog. */
    suspend fun downloadCorePackFromCdn(
        language: String,
        onProgress: (Float) -> Unit = {},
    ): VpackReader {
        val baseLang = canonicalSafeLang(language)
        val epoch = purgeEpoch.get()
        val catalog = getCatalog()
        val entry =
            catalog.entry(baseLang)
                ?: throw IOException("No human pronunciation pack available for '$baseLang'")
        val target = corePackFile(baseLang)
        var partialPath: String? = null
        val reader =
            try {
                cdnClient.downloadVerifiedCorePack(
                    language = baseLang,
                    spec = entry.corePack,
                    targetFile = target,
                    onProgress = onProgress,
                    shouldCommit = { purgeEpoch.get() == epoch },
                    onTempFile = { file ->
                        val prev = partialPath
                        if (prev != null) activeTempPaths.remove(prev)
                        partialPath = file?.absolutePath
                        if (partialPath != null) activeTempPaths.add(partialPath!!)
                    },
                )
            } finally {
                partialPath?.let(activeTempPaths::remove)
            }
        val committed =
            synchronized(coreLock) {
                synchronized(stage2Lock) {
                    if (purgeEpoch.get() != epoch) {
                        false
                    } else {
                        coreReaders[baseLang] = reader
                        stage2.clearBloomBackoffLocked(baseLang)
                        true
                    }
                }
            }
        if (!committed) {
            target.delete()
            throw CancellationException("Pronunciation store purged during core pack download")
        }
        val prevMeta = stage2.loadBucketMeta(baseLang)
        if (
            prevMeta.bucketCount != entry.buckets.numBuckets ||
                (prevMeta.urlTemplate != null && prevMeta.urlTemplate != entry.buckets.urlTemplate)
        ) {
            stage2.purgeLanguageBucketsOnly(baseLang)
        }
        stage2.persistMetadataIfEpoch(
            baseLang = baseLang,
            bucketCount = entry.buckets.numBuckets,
            urlTemplate = entry.buckets.urlTemplate,
            coreSha256 = entry.corePack.sha256,
            packRev = entry.packRevision,
            clearBloomSha = entry.bloom == null,
            expectedEpoch = epoch,
        )
        val bloomSpec = entry.bloom
        if (bloomSpec == null) {
            stage2.invalidateBloomForRefresh(baseLang)
        } else {
            try {
                if (purgeEpoch.get() == epoch) {
                    val bloomBytes = cdnClient.fetchBloomFilter(bloomSpec)
                    stage2.installBloomFilterBytesIfEpoch(
                        baseLang,
                        bloomBytes,
                        entry.buckets.numBuckets,
                        entry.buckets.urlTemplate,
                        expectedEpoch = epoch,
                        bloomSha256 = bloomSpec.sha256,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Bloom can be lazily re-hydrated on demand.
            }
        }
        return reader
    }

    /**
     * Removes a Stage 1 Offline Core Pack for [language] AND wipes that language's Stage 2 bucket
     * cache (`buckets/{lang}/`), Bloom filter, metadata, and in-memory readers cleanly.
     */
    fun removeCorePack(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        val prefix = "$baseLang/"
        synchronized(coreLock) {
            coreReaders.remove(baseLang)
            synchronized(stage2Lock) {
                purgeEpoch.incrementAndGet()
                stage2.removeLanguageLocked(baseLang)
            }
        }
        inFlightBloom.remove(baseLang)?.cancel()
        inFlightBuckets.entries.removeIf { (key, deferred) ->
            key.startsWith(prefix).also { if (it) deferred.cancel() }
        }
        PronunciationPackDiskOps.deleteLanguageArtifacts(
            corePackFile = corePackFile(baseLang),
            bucketsLangDir = File(bucketsRootDir, baseLang),
            bloomFile = stage2.bloomFile(baseLang),
            metaFile = stage2.bucketMetaFile(baseLang),
            legacyBloomDir = legacyCacheBloomRootDir,
            baseLang = baseLang,
        )
    }

    fun deleteCorePack(language: String) = removeCorePack(language)

    /** Strict exact-first 4-step lookup: Stage 1 -> Stage 2 LRU -> Bloom/Offline gate -> CDN. */
    suspend fun lookupTerm(
        language: String,
        rawText: String,
        allowNetwork: Boolean = true,
    ): ResolvedPronunciationTerm? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return null
        val candidates = PronunciationTextNormalizer.lookupCandidates(rawText, baseLang)
        if (candidates.isEmpty()) return null
        val includePhrases =
            !isStudioPhrases && StudioPhrasesStore.isEligiblePhrase(rawText, baseLang)
        return lookupCandidatesInternal(baseLang, candidates, allowNetwork, includePhrases)
    }

    suspend fun lookupCanonical(
        language: String,
        canonicalKey: String,
        allowNetwork: Boolean = true,
    ): ResolvedPronunciationTerm? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang) || canonicalKey.isBlank()) return null
        val includePhrases =
            !isStudioPhrases && StudioPhrasesStore.isEligiblePhrase(canonicalKey, baseLang)
        return lookupCandidatesInternal(
            baseLang,
            listOf(canonicalKey),
            allowNetwork,
            includePhrases,
        )
    }

    /** Strictly offline lookup (steps 1 and 2 only, guaranteed 0 network calls). */
    fun lookupOffline(language: String, rawText: String): ResolvedPronunciationTerm? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return null
        val candidates = PronunciationTextNormalizer.lookupCandidates(rawText, baseLang)
        if (candidates.isEmpty()) return null
        val includePhrases =
            !isStudioPhrases && StudioPhrasesStore.isEligiblePhrase(rawText, baseLang)
        return lookupLocalStages(baseLang, candidates, includePhrases)
    }

    /**
     * Concurrently prefetches distinct missing Stage 2 buckets for all Bloom-passing terms in
     * [texts] within a strict wall-clock [timeoutMs] budget (`1,800 ms` default).
     */
    suspend fun prefetchMissingBuckets(
        language: String,
        texts: List<String>,
        timeoutMs: Long = STAGE2_PREFETCH_TIMEOUT_MS,
    ) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang) || isOfflineOnlyProvider()) return
        val studio = companionStudioStore
        val phrases = companionStudioPhrasesStore
        val eligiblePhraseTexts =
            if (phrases != null) {
                texts.filter { StudioPhrasesStore.isEligiblePhrase(it, baseLang) }
            } else {
                emptyList()
            }
        if (studio == null && eligiblePhraseTexts.isEmpty()) {
            prefetchMissingBucketsSelf(baseLang, texts, timeoutMs)
        } else {
            withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
                coroutineScope {
                    val humanJob =
                        async(Dispatchers.IO) {
                            prefetchMissingBucketsSelf(baseLang, texts, timeoutMs)
                        }
                    val studioJob = studio?.let { studioStore ->
                        async(Dispatchers.IO) {
                            try {
                                studioStore.prefetchMissingBucketsSelf(
                                    baseLang,
                                    texts,
                                    timeoutMs,
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (ex: Exception) {
                                // Studio Voice CDN may be offline/unpublished; never block
                                // human audio.
                                android.util.Log.d(
                                    "PronunciationStore",
                                    "Studio prefetch skipped: ${ex.javaClass.simpleName}",
                                )
                            }
                        }
                    }
                    val phrasesJob =
                        if (phrases != null && eligiblePhraseTexts.isNotEmpty()) {
                            async(Dispatchers.IO) {
                                try {
                                    phrases.prefetchMissingPhraseBucketsSelf(
                                        baseLang,
                                        eligiblePhraseTexts,
                                        timeoutMs,
                                    )
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (ex: Exception) {
                                    android.util.Log.d(
                                        "PronunciationStore",
                                        "Studio phrases prefetch skipped: ${ex.javaClass.simpleName}",
                                    )
                                }
                            }
                        } else {
                            null
                        }
                    humanJob.await()
                    studioJob?.await()
                    phrasesJob?.await()
                }
            }
        }
    }

    private suspend fun prefetchMissingPhraseBucketsSelf(
        baseLang: String,
        phraseTexts: List<String>,
        timeoutMs: Long,
    ) {
        withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
            val bloom = ensureBloomFilter(baseLang) ?: return@withTimeoutOrNull
            val bucketCount = stage2.loadBucketCount(baseLang)
            val missingBuckets = LinkedHashSet<String>()
            for (text in phraseTexts) {
                val candidates = PronunciationTextNormalizer.lookupCandidates(text, baseLang)
                val local = lookupLocalStagesSelf(baseLang, candidates)
                if (local != null && local.clips.size >= 2) continue
                for (candidate in candidates) {
                    if (!bloom.mightContain(baseLang, candidate)) continue
                    val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
                    if (
                        hex !in missingBuckets &&
                            stage2.loadCachedBucketReader(baseLang, hex, false) == null
                    ) {
                        missingBuckets.add(hex)
                    }
                }
            }
            if (missingBuckets.isEmpty()) return@withTimeoutOrNull
            coroutineScope {
                missingBuckets
                    .take(MAX_CONCURRENT_PREFETCH_BUCKETS)
                    .map { hex -> async(Dispatchers.IO) { fetchAndCacheBucket(baseLang, hex) } }
                    .awaitAll()
            }
        }
    }

    private suspend fun prefetchMissingBucketsSelf(
        baseLang: String,
        texts: List<String>,
        timeoutMs: Long,
    ) {
        withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
            val bloom = ensureBloomFilter(baseLang) ?: return@withTimeoutOrNull
            val bucketCount = stage2.loadBucketCount(baseLang)
            val missingBuckets = LinkedHashSet<String>()

            fun collectCandidates(candidates: List<String>) {
                if (candidates.isEmpty() || lookupLocalStagesSelf(baseLang, candidates) != null)
                    return
                for (candidate in candidates) {
                    if (!bloom.mightContain(baseLang, candidate)) continue
                    val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
                    if (
                        hex !in missingBuckets &&
                            stage2.loadCachedBucketReader(baseLang, hex, false) == null
                    ) {
                        missingBuckets.add(hex)
                    }
                }
            }

            for (text in texts) {
                if (text.isBlank()) continue
                collectCandidates(PronunciationTextNormalizer.lookupCandidates(text, baseLang))
                for (span in PronunciationWordTokenizer.tokenize(text, baseLang)) {
                    val exactCandidates =
                        PronunciationTextNormalizer.lookupCandidates(span.token, baseLang)
                    if (
                        exactCandidates.isNotEmpty() &&
                            lookupLocalStagesSelf(baseLang, exactCandidates) == null
                    ) {
                        collectCandidates(exactCandidates)
                        val compoundParts =
                            PronunciationTextNormalizer.splitCompoundFallback(span.token, baseLang)
                        for (part in compoundParts) {
                            collectCandidates(listOf(part))
                        }
                    }
                }
            }
            if (missingBuckets.isEmpty()) return@withTimeoutOrNull

            coroutineScope {
                missingBuckets
                    .take(MAX_CONCURRENT_PREFETCH_BUCKETS)
                    .map { hex -> async(Dispatchers.IO) { fetchAndCacheBucket(baseLang, hex) } }
                    .awaitAll()
            }
        }
    }

    private fun lookupLocalStages(
        baseLang: String,
        candidates: List<String>,
        includePhrases: Boolean = false,
    ): ResolvedPronunciationTerm? {
        val human = lookupLocalStagesSelf(baseLang, candidates)
        val phrases =
            if (includePhrases) {
                companionStudioPhrasesStore?.lookupLocalStagesSelf(baseLang, candidates)
            } else {
                null
            }
        val studio = companionStudioStore?.lookupLocalStagesSelf(baseLang, candidates)
        return mergeResolvedTerms(mergeResolvedTerms(human, phrases), studio)
    }

    private fun lookupLocalStagesSelf(
        baseLang: String,
        candidates: List<String>,
    ): ResolvedPronunciationTerm? {
        val core = loadCoreReader(baseLang)
        val bucketCount = stage2.loadBucketCount(baseLang)
        for (candidate in candidates) {
            val coreHit = core?.lookup(candidate)?.let { materializeTerm(core, it) }
            if (coreHit != null && !isStudioPhrases) {
                return coreHit
            }
            val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
            val reader = stage2.loadCachedBucketReader(baseLang, hex)
            val bucketHit = reader?.lookup(candidate)?.let { materializeTerm(reader, it) }
            if (isStudioPhrases) {
                mergeLocalCoreAndBucket(coreHit, bucketHit)?.let {
                    return it
                }
            } else if (bucketHit != null) {
                return bucketHit
            }
        }
        return null
    }

    private suspend fun lookupCandidatesInternal(
        baseLang: String,
        candidates: List<String>,
        allowNetwork: Boolean,
        includePhrases: Boolean = false,
    ): ResolvedPronunciationTerm? {
        val studio = companionStudioStore
        val phrases = if (includePhrases) companionStudioPhrasesStore else null
        if (studio == null && phrases == null) {
            return lookupCandidatesSelf(baseLang, candidates, allowNetwork)
        }
        val human = lookupCandidatesSelf(baseLang, candidates, allowNetwork)
        val phraseHit =
            if (phrases != null) {
                try {
                    phrases.lookupCandidatesSelf(baseLang, candidates, allowNetwork)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (ex: Exception) {
                    android.util.Log.d(
                        "PronunciationStore",
                        "Studio phrases lookup skipped: ${ex.javaClass.simpleName}",
                    )
                    null
                }
            } else {
                null
            }
        val studioHit =
            if (studio != null) {
                try {
                    studio.lookupCandidatesSelf(baseLang, candidates, allowNetwork)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (ex: Exception) {
                    android.util.Log.d(
                        "PronunciationStore",
                        "Studio lookup skipped: ${ex.javaClass.simpleName}",
                    )
                    null
                }
            } else {
                null
            }
        return mergeResolvedTerms(mergeResolvedTerms(human, phraseHit), studioHit)
    }

    private fun mergeResolvedTerms(
        primary: ResolvedPronunciationTerm?,
        secondary: ResolvedPronunciationTerm?,
    ): ResolvedPronunciationTerm? {
        if (primary == null) return secondary
        if (secondary == null) return primary
        return primary.copy(clips = primary.clips + secondary.clips)
    }

    private fun mergeLocalCoreAndBucket(
        core: ResolvedPronunciationTerm?,
        bucket: ResolvedPronunciationTerm?,
    ): ResolvedPronunciationTerm? {
        if (core == null) return bucket
        if (bucket == null) return core
        val seen = HashSet<String>(core.clips.size + bucket.clips.size)
        val combined = ArrayList<ResolvedPronunciationClip>(core.clips.size + bucket.clips.size)
        for (clip in bucket.clips + core.clips) {
            val dedupKey = "${clip.speaker.name}|${clip.clip.sourceSlug}|${clip.clip.accentCode}"
            if (seen.add(dedupKey)) combined.add(clip)
        }
        return bucket.copy(clips = combined)
    }

    private suspend fun lookupCandidatesSelf(
        baseLang: String,
        candidates: List<String>,
        allowNetwork: Boolean,
    ): ResolvedPronunciationTerm? {
        val core = loadCoreReader(baseLang)
        val initialBucketCount = stage2.loadBucketCount(baseLang)
        val canUseNetwork = allowNetwork && !isOfflineOnlyProvider()
        var bloomResolved = false
        var bloom: VpackBloomFilter? = null
        val fetchedBuckets = HashSet<String>(candidates.size)

        for (candidate in candidates) {
            val coreHit = core?.lookup(candidate)?.let { materializeTerm(core, it) }
            if (coreHit != null && !isStudioPhrases) {
                return coreHit
            }
            val localHex = VpackBucketKey.bucketHex(baseLang, candidate, initialBucketCount)
            val localBucketHit =
                stage2.loadCachedBucketReader(baseLang, localHex)?.let { cached ->
                    cached.lookup(candidate)?.let { materializeTerm(cached, it) }
                }
            val localMerged = mergeLocalCoreAndBucket(coreHit, localBucketHit)
            if (localMerged != null && (!isStudioPhrases || localMerged.clips.size >= 2)) {
                return localMerged
            }
            if (!canUseNetwork) {
                if (localMerged != null) return localMerged
                continue
            }
            if (!bloomResolved) {
                bloomResolved = true
                bloom = ensureBloomFilter(baseLang)
            }
            val activeBloom = bloom
            if (activeBloom == null || !activeBloom.mightContain(baseLang, candidate)) {
                if (localMerged != null) return localMerged
                continue
            }
            val activeBucketCount = stage2.loadBucketCount(baseLang)
            val hex = VpackBucketKey.bucketHex(baseLang, candidate, activeBucketCount)
            if (hex != localHex) {
                val recalcBucketHit =
                    stage2.loadCachedBucketReader(baseLang, hex)?.let { cached ->
                        cached.lookup(candidate)?.let { materializeTerm(cached, it) }
                    }
                val recalcMerged = mergeLocalCoreAndBucket(coreHit, recalcBucketHit)
                if (recalcMerged != null && (!isStudioPhrases || recalcMerged.clips.size >= 2)) {
                    return recalcMerged
                }
            }
            if (fetchedBuckets.add(hex)) {
                val reader = fetchAndCacheBucket(baseLang, hex)
                val fetchedHit = reader?.lookup(candidate)?.let { materializeTerm(reader, it) }
                val merged = mergeLocalCoreAndBucket(coreHit, fetchedHit)
                if (merged != null) return merged
            }
            if (localMerged != null) return localMerged
        }
        return null
    }

    private suspend fun ensureBloomFilter(baseLang: String): VpackBloomFilter? {
        val localBloom = stage2.loadBloomFilter(baseLang)
        if (localBloom != null) {
            val cachedEntry = synchronized(stage2Lock) { cachedCatalog?.entry(baseLang) }
            val cachedBloom = cachedEntry?.bloom
            val meta = stage2.loadBucketMeta(baseLang)
            val staleAgainstCatalog =
                cachedEntry != null &&
                    ((cachedBloom != null && meta.bloomSha256 != cachedBloom.sha256) ||
                        cachedEntry.buckets.numBuckets != meta.bucketCount)
            if (!staleAgainstCatalog || isOfflineOnlyProvider()) {
                return localBloom
            }
            if (cachedEntry.buckets.numBuckets != meta.bucketCount) {
                stage2.purgeLanguageBucketsOnly(baseLang)
            }
            stage2.invalidateBloomForRefresh(baseLang)
        }
        if (isOfflineOnlyProvider() || (!isStudioPhrases && !isCorePackInstalled(baseLang)))
            return null
        val epoch = purgeEpoch.get()
        if (stage2.isBloomInBackoff(baseLang)) return null
        val created = CompletableDeferred<VpackBloomFilter?>()
        val existing = inFlightBloom.putIfAbsent(baseLang, created)
        if (existing != null) return existing.await()
        return try {
            val catalog = getCatalog()
            val entry = catalog.entry(baseLang)
            val bloomSpec = entry?.bloom
            if (bloomSpec == null) {
                stage2.noteBloomNoSpec(baseLang, epoch, catalogTtlMs)
                created.complete(null)
                null
            } else {
                val bloomBytes = cdnClient.fetchBloomFilter(bloomSpec)
                val installed =
                    stage2.installBloomFilterBytesIfEpoch(
                        baseLang,
                        bloomBytes,
                        entry.buckets.numBuckets,
                        entry.buckets.urlTemplate,
                        expectedEpoch = epoch,
                        bloomSha256 = bloomSpec.sha256,
                    )
                created.complete(installed)
                installed
            }
        } catch (cancelled: CancellationException) {
            created.cancel(cancelled)
            throw cancelled
        } catch (_: Exception) {
            stage2.noteBloomFailure(baseLang, epoch)
            created.complete(null)
            null
        } finally {
            inFlightBloom.remove(baseLang, created)
        }
    }

    private suspend fun fetchAndCacheBucket(baseLang: String, bucketHex: String): VpackReader? {
        val cacheKey = "$baseLang/$bucketHex"
        val epoch = purgeEpoch.get()
        val created = CompletableDeferred<VpackReader?>()
        val existing = inFlightBuckets.putIfAbsent(cacheKey, created)
        if (existing != null) return existing.await()
        return try {
            val bucketsSpec =
                synchronized(stage2Lock) { cachedCatalog?.entry(baseLang)?.buckets }
                    ?: stage2.loadPersistedBucketsSpec(baseLang)
            val rawBytes =
                try {
                    cdnClient.fetchBucket(baseLang, bucketHex, bucketsSpec)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            val parsed =
                if (rawBytes != null && purgeEpoch.get() == epoch) {
                    suspendRunCatching {
                        stage2.putVerifiedBucketInternal(baseLang, bucketHex, rawBytes, epoch)
                    }
                        .getOrNull()
                } else {
                    null
                }
            created.complete(parsed)
            parsed
        } catch (cancelled: CancellationException) {
            created.cancel(cancelled)
            throw cancelled
        } catch (_: Throwable) {
            created.complete(null)
            null
        } finally {
            inFlightBuckets.remove(cacheKey, created)
        }
    }

    internal fun putVerifiedBucket(
        language: String,
        bucketHex: String,
        rawBytes: ByteArray,
    ): VpackReader =
        requireNotNull(
            stage2.putVerifiedBucketInternal(language, bucketHex, rawBytes, expectedEpoch = null)
        )

    fun bucketCacheBytesUsed(): Long = PronunciationPackDiskOps.bucketCacheBytesUsed(bucketsRootDir)

    /**
     * Atomically wipes Stage 2 transient bucket caches (`buckets/`), in-memory bucket readers, and
     * cached catalog state. Preserves installed Stage 1 Core Packs AND their `VBF1` Bloom filters
     * unless [clearInstalledBloom] is `true` (used by full [AccountDeletion] / [clearAll]).
     */
    fun clearTransientCache(clearInstalledBloom: Boolean = false) {
        val installedLangs = if (clearInstalledBloom) emptySet() else installedCoreLanguages()
        synchronized(coreLock) {
            synchronized(stage2Lock) {
                purgeEpoch.incrementAndGet()
                cachedCatalog = null
                cachedCatalogFetchedAtMs = 0L
                stage2.clearTransientLocked(clearInstalledBloom, installedLangs)
            }
        }
        inFlightBuckets.values.forEach { it.cancel() }
        inFlightBuckets.clear()
        if (bucketsRootDir.exists()) bucketsRootDir.deleteRecursively()
        if (clearInstalledBloom) {
            inFlightBloom.values.forEach { it.cancel() }
            inFlightBloom.clear()
            if (bloomRootDir.exists()) bloomRootDir.deleteRecursively()
            if (legacyCacheBloomRootDir.exists()) legacyCacheBloomRootDir.deleteRecursively()
        } else {
            PronunciationPackDiskOps.pruneUninstalledBloomFiles(bloomRootDir, installedLangs)
            if (legacyCacheBloomRootDir.exists()) legacyCacheBloomRootDir.deleteRecursively()
        }
        sweepOrphanTempFiles()
    }

    /** Clears both transient Stage 2/catalog caches, Bloom filters, and Stage 1 core packs. */
    fun clearAll() {
        clearTransientCache(clearInstalledBloom = true)
        synchronized(coreLock) { coreReaders.clear() }
        if (coreDir.exists()) coreDir.deleteRecursively()
    }

    /**
     * Collects deduplicated speaker & SPDX license attributions from all loaded/installed packs.
     */
    fun collectAudioAttributions(): List<PronunciationAudioAttribution> =
        PronunciationPackDiskOps.collectAudioAttributions(
            coreDir = coreDir,
            bucketsRootDir = bucketsRootDir,
            cachedCoreReader = { lang -> synchronized(coreLock) { coreReaders[lang] } },
            cachedBucketReader = stage2::cachedBucketReader,
            allowStudio = allowStudio,
        )

    private fun loadCoreReader(baseLang: String): VpackReader? {
        synchronized(coreLock) {
            coreReaders[baseLang]?.let {
                return it
            }
        }
        val parsed =
            PronunciationPackDiskOps.openValidatedPack(
                corePackFile(baseLang),
                VpackPackKind.CORE,
                baseLang,
                allowStudio = allowStudio,
            ) ?: return null
        synchronized(coreLock) { coreReaders[baseLang] = parsed }
        return parsed
    }

    private fun materializeTerm(reader: VpackReader, term: VpackTerm): ResolvedPronunciationTerm {
        val kind = reader.header.packKind
        val lang = reader.header.language
        val clips =
            term.clips.map { clip ->
                ResolvedPronunciationClip(
                    clip,
                    reader.speakerFor(clip),
                    reader.readClipAudio(clip),
                    kind,
                    lang,
                )
            }
        return ResolvedPronunciationTerm(term, clips, kind, lang)
    }

    private fun canonicalSafeLang(language: String): String =
        PronunciationTextNormalizer.canonicalizeLanguage(language).also {
            require(PronunciationCdnClient.isSafeLangCode(it)) {
                "Unsupported language code: $language"
            }
        }

    companion object {
        const val DEFAULT_MAX_BUCKET_CACHE_BYTES = 30L * 1024L * 1024L
        const val DEFAULT_CATALOG_TTL_MS = 30L * 60_000L
        const val MAX_IN_MEMORY_BUCKET_READERS = 8
        const val STAGE2_PREFETCH_TIMEOUT_MS = 1_800L
        const val MAX_CONCURRENT_PREFETCH_BUCKETS = 16
        const val BLOOM_RETRY_BASE_MS = 30_000L
        const val BLOOM_RETRY_MAX_MS = 300_000L
        const val CORE_DIR_NAME = "pronunciation-packs"
        const val BUCKETS_DIR_NAME = "pronunciation-buckets"
        const val BLOOM_DIR_NAME = "pronunciation-bloom"

        internal fun isOrphanTempName(name: String): Boolean =
            PronunciationPackDiskOps.isOrphanTempName(name)
    }
}
