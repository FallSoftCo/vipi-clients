package co.fallsoft.vipi.immersion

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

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
) {
    private val coreLock = Any()
    private val stage2Lock = Any()
    private val coreReaders = HashMap<String, VpackReader>()
    private val bucketReaders =
        object : LinkedHashMap<String, VpackReader>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, VpackReader>?
            ): Boolean = size > MAX_IN_MEMORY_BUCKET_READERS
        }
    private val bucketLruOrder = LinkedHashMap<String, Long>(64, 0.75f, true)
    private val bloomFilters = HashMap<String, VpackBloomFilter>()
    private val bucketCounts = HashMap<String, Int>()
    private val bloomRetryAfterMs = HashMap<String, Long>()
    private val bloomFailureCount = HashMap<String, Int>()
    private val inFlightBuckets = ConcurrentHashMap<String, CompletableDeferred<VpackReader?>>()
    private val inFlightBloom = ConcurrentHashMap<String, CompletableDeferred<VpackBloomFilter?>>()
    private val activeTempPaths = ConcurrentHashMap.newKeySet<String>()
    private var cachedCatalog: VpackCatalogManifest? = null
    private var cachedCatalogFetchedAtMs: Long = 0L
    private var lruSeeded = false
    private var lruClock = 0L

    init {
        sweepOrphanTempFiles()
    }

    internal fun inMemoryBucketReaderCount(): Int = synchronized(stage2Lock) { bucketReaders.size }

    fun evictInMemoryBucketReaders() {
        synchronized(stage2Lock) { bucketReaders.clear() }
    }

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
            cachedCatalog = fetched
            cachedCatalogFetchedAtMs = clockMs()
        }
        return fetched
    }

    private val coreDir: File
        get() = File(noBackupFilesDir, CORE_DIR_NAME)

    private val bucketsRootDir: File
        get() = File(cacheDir, BUCKETS_DIR_NAME)

    private val bloomRootDir: File
        get() = File(noBackupFilesDir, BLOOM_DIR_NAME)

    private val legacyCacheBloomRootDir: File
        get() = File(cacheDir, BLOOM_DIR_NAME)

    fun corePackFile(language: String): File =
        File(coreDir, "${canonicalSafeLang(language)}-core-v1.vpack")

    fun bloomFile(language: String): File =
        File(bloomRootDir, "${canonicalSafeLang(language)}-bloom-v1.bin")

    fun bucketMetaFile(language: String): File =
        File(bloomRootDir, "${canonicalSafeLang(language)}-meta.json")

    fun bucketFile(language: String, bucketHex: String): File {
        val baseLang = canonicalSafeLang(language)
        val hex = bucketHex.trim().lowercase()
        require(BUCKET_HEX_REGEX.matches(hex)) { "Invalid bucket hex: $bucketHex" }
        return File(File(bucketsRootDir, baseLang), "$hex.vpack")
    }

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
        val verified = VpackReader.parse(rawBytes)
        require(verified.header.packKind == VpackPackKind.CORE) {
            "Expected CORE pack, got ${verified.header.packKind}"
        }
        require(verified.header.language == baseLang) {
            "Core pack language mismatch: ${verified.header.language} != $baseLang"
        }
        val target = corePackFile(baseLang)
        atomicWrite(target, rawBytes)
        val mmapReader = openMmapVerified(target)
        synchronized(coreLock) { coreReaders[baseLang] = mmapReader }
        return mmapReader
    }

    /** Installs a verified `VBF1` Bloom filter + optional bucket count into Stage 2 cache. */
    fun installBloomFilterBytes(
        language: String,
        rawBytes: ByteArray,
        bucketCount: Int = VpackBucketKey.MIN_BUCKET_COUNT,
    ): VpackBloomFilter {
        val baseLang = canonicalSafeLang(language)
        require(
            bucketCount in 1..VpackBucketKey.MAX_BUCKET_COUNT &&
                (bucketCount and (bucketCount - 1)) == 0
        ) {
            "Invalid bucketCount=$bucketCount"
        }
        val parsed = VpackBloomFilter.parse(rawBytes)
        atomicWrite(bloomFile(baseLang), rawBytes)
        val metaJson = JSONObject().put("bucket_count", bucketCount).toString()
        atomicWrite(bucketMetaFile(baseLang), metaJson.toByteArray(Charsets.UTF_8))
        synchronized(stage2Lock) {
            bloomFilters[baseLang] = parsed
            bucketCounts[baseLang] = bucketCount
            bloomRetryAfterMs.remove(baseLang)
            bloomFailureCount.remove(baseLang)
        }
        return parsed
    }

    /** Downloads and verifies a Stage 1 Core Pack (and Bloom filter if online) from CDN catalog. */
    suspend fun downloadCorePackFromCdn(
        language: String,
        onProgress: (Float) -> Unit = {},
    ): VpackReader {
        val baseLang = canonicalSafeLang(language)
        val catalog = getCatalog()
        val entry =
            catalog.entry(baseLang)
                ?: throw IOException("No human pronunciation pack available for '$baseLang'")
        val target = corePackFile(baseLang)
        val partialPath = File(coreDir, "${target.name}.partial").absolutePath
        activeTempPaths.add(partialPath)
        val reader =
            try {
                cdnClient.downloadVerifiedCorePack(
                    language = baseLang,
                    spec = entry.corePack,
                    targetFile = target,
                    onProgress = onProgress,
                )
            } finally {
                activeTempPaths.remove(partialPath)
            }
        synchronized(coreLock) { coreReaders[baseLang] = reader }
        synchronized(stage2Lock) {
            bloomRetryAfterMs.remove(baseLang)
            bloomFailureCount.remove(baseLang)
        }
        entry.bloom?.let { bloomSpec ->
            runCatching {
                val bloomBytes = cdnClient.fetchBloomFilter(bloomSpec)
                installBloomFilterBytes(baseLang, bloomBytes, entry.buckets.numBuckets)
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
        synchronized(coreLock) { coreReaders.remove(baseLang) }
        val prefix = "$baseLang/"
        inFlightBloom.remove(baseLang)?.cancel()
        inFlightBuckets.entries.removeIf { (key, deferred) ->
            key.startsWith(prefix).also { if (it) deferred.cancel() }
        }
        synchronized(stage2Lock) {
            bucketReaders.keys.removeIf { it.startsWith(prefix) }
            bucketLruOrder.keys.removeIf { it.startsWith(prefix) }
            bloomFilters.remove(baseLang)
            bucketCounts.remove(baseLang)
            bloomRetryAfterMs.remove(baseLang)
            bloomFailureCount.remove(baseLang)
        }
        PronunciationPackDiskOps.deleteLanguageArtifacts(
            corePackFile = corePackFile(baseLang),
            bucketsLangDir = File(bucketsRootDir, baseLang),
            bloomFile = bloomFile(baseLang),
            metaFile = bucketMetaFile(baseLang),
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
        return lookupCandidatesInternal(baseLang, candidates, allowNetwork)
    }

    suspend fun lookupCanonical(
        language: String,
        canonicalKey: String,
        allowNetwork: Boolean = true,
    ): ResolvedPronunciationTerm? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang) || canonicalKey.isBlank()) return null
        return lookupCandidatesInternal(baseLang, listOf(canonicalKey), allowNetwork)
    }

    /** Strictly offline lookup (steps 1 and 2 only, guaranteed 0 network calls). */
    fun lookupOffline(language: String, rawText: String): ResolvedPronunciationTerm? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return null
        val candidates = PronunciationTextNormalizer.lookupCandidates(rawText, baseLang)
        if (candidates.isEmpty()) return null
        return lookupLocalStages(baseLang, candidates)
    }

    /**
     * Concurrently prefetches distinct missing Stage 2 buckets for all Bloom-passing terms in
     * [texts] within a strict wall-clock [timeoutMs] budget (`1,800 ms` default) so slow/hung CDN
     * responses never cause sequential multi-second hangs.
     */
    suspend fun prefetchMissingBuckets(
        language: String,
        texts: List<String>,
        timeoutMs: Long = STAGE2_PREFETCH_TIMEOUT_MS,
    ) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang) || isOfflineOnlyProvider()) return
        withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
            val bloom = ensureBloomFilter(baseLang) ?: return@withTimeoutOrNull
            val bucketCount = loadBucketCount(baseLang)
            val missingBuckets = LinkedHashSet<String>()

            fun collectCandidates(candidates: List<String>) {
                if (candidates.isEmpty() || lookupLocalStages(baseLang, candidates) != null) return
                for (candidate in candidates) {
                    if (!bloom.mightContain(baseLang, candidate)) continue
                    val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
                    if (
                        hex !in missingBuckets &&
                            loadCachedBucketReader(baseLang, hex, false) == null
                    ) {
                        missingBuckets.add(hex)
                    }
                }
            }

            fun collectFor(raw: String) {
                val candidates = PronunciationTextNormalizer.lookupCandidates(raw, baseLang)
                if (candidates.isEmpty()) return
                if (lookupLocalStages(baseLang, candidates) != null) return
                collectCandidates(candidates)
            }

            for (text in texts) {
                if (text.isBlank()) continue
                collectFor(text)
                for (span in PronunciationWordTokenizer.tokenize(text, baseLang)) {
                    val exactCandidates =
                        PronunciationTextNormalizer.lookupCandidates(span.token, baseLang)
                    if (
                        exactCandidates.isNotEmpty() &&
                            lookupLocalStages(baseLang, exactCandidates) == null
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
    ): ResolvedPronunciationTerm? {
        val core = loadCoreReader(baseLang)
        val bucketCount = loadBucketCount(baseLang)
        for (candidate in candidates) {
            // Step 1: Stage 1 Offline Core Pack exact match (0 network calls)
            core?.lookup(candidate)?.let { term ->
                return materializeTerm(core, term)
            }
            // Step 2: Stage 2 Local Bucket LRU Cache exact match (0 network calls)
            val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
            val reader = loadCachedBucketReader(baseLang, hex)
            if (reader != null) {
                reader.lookup(candidate)?.let { term ->
                    return materializeTerm(reader, term)
                }
            }
        }
        return null
    }

    private suspend fun lookupCandidatesInternal(
        baseLang: String,
        candidates: List<String>,
        allowNetwork: Boolean,
    ): ResolvedPronunciationTerm? {
        val core = loadCoreReader(baseLang)
        val initialBucketCount = loadBucketCount(baseLang)
        val canUseNetwork = allowNetwork && !isOfflineOnlyProvider()
        var bloomResolved = false
        var bloom: VpackBloomFilter? = null
        val fetchedBuckets = HashSet<String>(candidates.size)

        for (candidate in candidates) {
            // Step 1: Stage 1 Offline Core Pack exact match (0 network calls)
            core?.lookup(candidate)?.let { term ->
                return materializeTerm(core, term)
            }
            // Step 2: Stage 2 Local Bucket LRU Cache exact match (0 network calls)
            val localHex = VpackBucketKey.bucketHex(baseLang, candidate, initialBucketCount)
            loadCachedBucketReader(baseLang, localHex)?.let { cached ->
                cached.lookup(candidate)?.let { term ->
                    return materializeTerm(cached, term)
                }
            }
            // Step 3: Local VBF1 Bloom Filter (with lazy re-hydration) + Offline Gate
            if (!canUseNetwork) continue
            if (!bloomResolved) {
                bloomResolved = true
                bloom = ensureBloomFilter(baseLang)
            }
            val activeBloom = bloom ?: continue
            if (!activeBloom.mightContain(baseLang, candidate)) continue
            // Step 4: Anonymous k ~= 100 CDN Bucket Fetch + CRC32C/License Verify + Atomic LRU
            val activeBucketCount = loadBucketCount(baseLang)
            val hex = VpackBucketKey.bucketHex(baseLang, candidate, activeBucketCount)
            if (hex != localHex) {
                loadCachedBucketReader(baseLang, hex)?.let { cached ->
                    cached.lookup(candidate)?.let { term ->
                        return materializeTerm(cached, term)
                    }
                }
            }
            if (!fetchedBuckets.add(hex)) continue
            val reader = fetchAndCacheBucket(baseLang, hex) ?: continue
            reader.lookup(candidate)?.let { term ->
                return materializeTerm(reader, term)
            }
        }
        return null
    }

    private suspend fun ensureBloomFilter(baseLang: String): VpackBloomFilter? {
        loadBloomFilter(baseLang)?.let {
            return it
        }
        if (isOfflineOnlyProvider() || !isCorePackInstalled(baseLang)) return null
        val now = clockMs()
        synchronized(stage2Lock) {
            if (now < (bloomRetryAfterMs[baseLang] ?: 0L)) return null
        }
        val created = CompletableDeferred<VpackBloomFilter?>()
        val existing = inFlightBloom.putIfAbsent(baseLang, created)
        if (existing != null) return existing.await()
        return try {
            val catalog = getCatalog()
            val entry = catalog.entry(baseLang)
            val bloomSpec = entry?.bloom
            if (bloomSpec == null) {
                synchronized(stage2Lock) {
                    bloomRetryAfterMs[baseLang] = clockMs() + catalogTtlMs
                }
                created.complete(null)
                null
            } else {
                val bloomBytes = cdnClient.fetchBloomFilter(bloomSpec)
                val installed =
                    installBloomFilterBytes(baseLang, bloomBytes, entry.buckets.numBuckets)
                created.complete(installed)
                installed
            }
        } catch (cancelled: CancellationException) {
            created.cancel(cancelled)
            throw cancelled
        } catch (_: Exception) {
            synchronized(stage2Lock) {
                val failures = (bloomFailureCount[baseLang] ?: 0) + 1
                bloomFailureCount[baseLang] = failures
                val shift = (failures - 1).coerceIn(0, 4)
                val backoff = (BLOOM_RETRY_BASE_MS shl shift).coerceAtMost(BLOOM_RETRY_MAX_MS)
                bloomRetryAfterMs[baseLang] = clockMs() + backoff
            }
            created.complete(null)
            null
        } finally {
            inFlightBloom.remove(baseLang, created)
        }
    }

    private suspend fun fetchAndCacheBucket(baseLang: String, bucketHex: String): VpackReader? {
        val cacheKey = "$baseLang/$bucketHex"
        val created = CompletableDeferred<VpackReader?>()
        val existing = inFlightBuckets.putIfAbsent(cacheKey, created)
        if (existing != null) {
            return existing.await()
        }
        return try {
            val bucketsSpec = synchronized(stage2Lock) { cachedCatalog?.entry(baseLang)?.buckets }
            val rawBytes =
                try {
                    cdnClient.fetchBucket(baseLang, bucketHex, bucketsSpec)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            val parsed = rawBytes?.let { bytes ->
                runCatching { putVerifiedBucket(baseLang, bucketHex, bytes) }.getOrNull()
            }
            created.complete(parsed)
            parsed
        } catch (cancelled: CancellationException) {
            created.cancel(cancelled)
            throw cancelled
        } catch (err: Throwable) {
            created.complete(null)
            null
        } finally {
            inFlightBuckets.remove(cacheKey, created)
        }
    }

    /**
     * Validates [rawBytes] with [VpackReader.parse] (CRC32C + license allowlist `0..6` + `OggS`),
     * writes atomically into Stage 2 LRU cache, and evicts oldest buckets until total size is
     * strictly `<= maxBucketCacheBytes`.
     */
    internal fun putVerifiedBucket(
        language: String,
        bucketHex: String,
        rawBytes: ByteArray,
    ): VpackReader {
        val baseLang = canonicalSafeLang(language)
        val hex = bucketHex.trim().lowercase()
        require(BUCKET_HEX_REGEX.matches(hex)) { "Invalid bucket hex: $bucketHex" }
        val reader = VpackReader.parse(rawBytes)
        require(reader.header.packKind == VpackPackKind.BUCKET) {
            "Expected BUCKET pack, got ${reader.header.packKind}"
        }
        require(reader.header.language == baseLang) {
            "Bucket language mismatch: ${reader.header.language} != $baseLang"
        }
        require(rawBytes.size.toLong() <= maxBucketCacheBytes) {
            "Bucket ${rawBytes.size} bytes exceeds LRU budget $maxBucketCacheBytes"
        }
        val target = bucketFile(baseLang, hex)
        atomicWrite(target, rawBytes)
        val mmapReader = openMmapVerified(target)
        val key = "$baseLang/$hex"
        synchronized(stage2Lock) {
            seedLruLocked()
            bucketReaders[key] = mmapReader
            bucketLruOrder[key] = ++lruClock
            evictLruLocked(protectedKey = key)
        }
        return mmapReader
    }

    fun bucketCacheBytesUsed(): Long = PronunciationPackDiskOps.bucketCacheBytesUsed(bucketsRootDir)

    /**
     * Atomically wipes Stage 2 transient bucket caches (`buckets/`), in-memory bucket readers, and
     * cached catalog state. Preserves installed Stage 1 Core Packs AND their `VBF1` Bloom filters
     * unless [clearInstalledBloom] is `true` (used by full [AccountDeletion] / [clearAll]).
     */
    fun clearTransientCache(clearInstalledBloom: Boolean = false) {
        val installedLangs = if (clearInstalledBloom) emptySet() else installedCoreLanguages()
        synchronized(stage2Lock) {
            bucketReaders.clear()
            bucketLruOrder.clear()
            cachedCatalog = null
            cachedCatalogFetchedAtMs = 0L
            lruSeeded = false
            if (clearInstalledBloom) {
                bloomFilters.clear()
                bucketCounts.clear()
                bloomRetryAfterMs.clear()
                bloomFailureCount.clear()
            } else {
                bloomFilters.keys.retainAll(installedLangs)
                bucketCounts.keys.retainAll(installedLangs)
                bloomRetryAfterMs.keys.retainAll(installedLangs)
                bloomFailureCount.keys.retainAll(installedLangs)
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
        PronunciationPackDiskOps.collectAudioAttributions(coreDir, bucketsRootDir) { lang ->
            synchronized(coreLock) { coreReaders[lang] }
        }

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
            ) ?: return null
        synchronized(coreLock) { coreReaders[baseLang] = parsed }
        return parsed
    }

    private fun loadCachedBucketReader(
        baseLang: String,
        bucketHex: String,
        touchLru: Boolean = true,
    ): VpackReader? {
        val key = "$baseLang/$bucketHex"
        val file = bucketFile(baseLang, bucketHex)
        synchronized(stage2Lock) {
            seedLruLocked()
            bucketReaders[key]?.let { cached ->
                if (file.isFile) {
                    if (touchLru) {
                        bucketLruOrder[key] = ++lruClock
                        runCatching { file.setLastModified(System.currentTimeMillis()) }
                    }
                    return cached
                }
                bucketReaders.remove(key)
                bucketLruOrder.remove(key)
            }
        }
        val parsed =
            PronunciationPackDiskOps.openValidatedPack(file, VpackPackKind.BUCKET, baseLang)
                ?: return null
        synchronized(stage2Lock) {
            seedLruLocked()
            bucketReaders[key] = parsed
            if (touchLru) {
                bucketLruOrder[key] = ++lruClock
                runCatching { file.setLastModified(System.currentTimeMillis()) }
            } else {
                bucketLruOrder.putIfAbsent(key, ++lruClock)
            }
        }
        return parsed
    }

    private fun openMmapVerified(file: File): VpackReader =
        PronunciationPackDiskOps.openMmapVerified(file)

    private fun loadBloomFilter(baseLang: String): VpackBloomFilter? {
        val primaryFile = bloomFile(baseLang)
        synchronized(stage2Lock) {
            bloomFilters[baseLang]?.let { cached ->
                if (primaryFile.isFile) return cached
                bloomFilters.remove(baseLang)
            }
        }
        val parsed =
            PronunciationPackDiskOps.readAndMigrateBloomFile(
                primaryFile = primaryFile,
                legacyFile = File(legacyCacheBloomRootDir, "$baseLang-bloom-v1.bin"),
            ) ?: return null
        synchronized(stage2Lock) { bloomFilters[baseLang] = parsed }
        return parsed
    }

    private fun loadBucketCount(baseLang: String): Int {
        synchronized(stage2Lock) {
            bucketCounts[baseLang]?.let {
                return it
            }
        }
        val primaryMeta = bucketMetaFile(baseLang)
        val legacyMeta = File(legacyCacheBloomRootDir, "$baseLang-meta.json")
        val sourceMeta = if (primaryMeta.isFile) primaryMeta else legacyMeta
        val count =
            PronunciationPackDiskOps.readBucketCountMeta(
                metaFile = sourceMeta,
                fallback = VpackBucketKey.MIN_BUCKET_COUNT,
                maxBucketCount = VpackBucketKey.MAX_BUCKET_COUNT,
            )
        synchronized(stage2Lock) { bucketCounts[baseLang] = count }
        return count
    }

    private fun seedLruLocked() {
        if (lruSeeded) return
        lruSeeded = true
        for (key in PronunciationPackDiskOps.scanExistingBucketsByAge(bucketsRootDir)) {
            bucketLruOrder[key] = ++lruClock
        }
    }

    private fun evictLruLocked(protectedKey: String) {
        var total = bucketCacheBytesUsed()
        if (total <= maxBucketCacheBytes) return
        val iterator = bucketLruOrder.entries.iterator()
        while (total > maxBucketCacheBytes && iterator.hasNext()) {
            val key = iterator.next().key
            if (key == protectedKey) continue
            val parts = key.split('/')
            if (parts.size == 2) {
                val file = bucketFile(parts[0], parts[1])
                val len = if (file.isFile) file.length() else 0L
                if (!file.exists() || file.delete()) {
                    total = (total - len).coerceAtLeast(0L)
                    bucketReaders.remove(key)
                    iterator.remove()
                }
            } else {
                bucketReaders.remove(key)
                iterator.remove()
            }
        }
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

    private fun atomicWrite(target: File, bytes: ByteArray) =
        PronunciationPackDiskOps.atomicWrite(target, bytes)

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

        private val BUCKET_HEX_REGEX = Regex("^[0-9a-f]{2,4}$")

        internal fun isOrphanTempName(name: String): Boolean =
            PronunciationPackDiskOps.isOrphanTempName(name)
    }
}
