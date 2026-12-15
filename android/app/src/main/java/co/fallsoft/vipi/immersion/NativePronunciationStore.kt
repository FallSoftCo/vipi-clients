package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.ByteBufferSource
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackBucketKey
import co.fallsoft.vipi.pronunciation.VpackClip
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.pronunciation.VpackSpeaker
import co.fallsoft.vipi.pronunciation.VpackTerm
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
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
 * NativePronunciationStore — Two-stage privacy-preserving native human pronunciation store.
 *
 * Stage 1 (Offline Core Packs, ~15 MB/lang):
 *   - Persisted under `noBackupFilesDir/pronunciation-packs/{lang}-core-v1.vpack`.
 *   - SHA-256 + `VpackReader` CRC32C/license-verified with atomic temp-file publish.
 *   - Account-independent (like `NeuralVoiceStore`), 100% offline with zero network calls.
 *
 * Stage 2 (Hybrid `k ~= 100` Privacy CDN LRU Cache, <= 30 MB):
 *   - Persisted under `cacheDir/pronunciation-buckets/{lang}/{bucketHex}.vpack` with strict LRU
 *     eviction capped at <= 30 MiB.
 *   - Gated by local `VBF1` Bloom filter (`cacheDir/pronunciation-bloom/{lang}-bloom-v1.bin`) and
 *     the user-controlled "Offline pronunciations only" preference.
 *   - Strict 4-step lookup order: Stage 1 Core -> Stage 2 Local LRU -> Bloom + Offline Gate ->
 *     Unauthenticated anonymous `v1/{lang}/b/{bucketHex}.vpack` fetch + `VpackReader` verification.
 *   - Atomically wiped via `clearTransientCache()` on `AccountDeletion.eraseLocal` and
 *     `Authentication.signOutLocally`.
 */
internal data class ResolvedPronunciationClip(
    val clip: VpackClip,
    val speaker: VpackSpeaker,
    val audioBytes: ByteArray,
    val packKind: VpackPackKind,
    val language: String,
)

internal data class ResolvedPronunciationTerm(
    val term: VpackTerm,
    val clips: List<ResolvedPronunciationClip>,
    val packKind: VpackPackKind,
    val language: String,
)

internal data class PronunciationAudioAttribution(
    val language: String,
    val packKind: VpackPackKind,
    val speakerName: String,
    val source: String,
    val baseUrl: String,
    val license: VpackLicense,
)

internal sealed interface PronunciationPackState {
    data object Idle : PronunciationPackState

    data class Downloading(val progress: Float) : PronunciationPackState

    data class Installed(val bytes: Long, val termCount: Int, val speakerCount: Int) :
        PronunciationPackState

    data object Failed : PronunciationPackState
}

internal class PronunciationStoreInstance(
    private val noBackupFilesDir: File,
    private val cacheDir: File,
    private val cdnClient: PronunciationCdnClient = PronunciationCdnClient(),
    private val isOfflineOnlyProvider: () -> Boolean = { false },
    val maxBucketCacheBytes: Long = DEFAULT_MAX_BUCKET_CACHE_BYTES,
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
    private val inFlightBuckets = ConcurrentHashMap<String, CompletableDeferred<VpackReader?>>()
    private var lruSeeded = false
    private var lruClock = 0L

    internal fun inMemoryBucketReaderCount(): Int = synchronized(stage2Lock) { bucketReaders.size }

    private val coreDir: File
        get() = File(noBackupFilesDir, CORE_DIR_NAME)

    private val bucketsRootDir: File
        get() = File(cacheDir, BUCKETS_DIR_NAME)

    private val bloomRootDir: File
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
        }
        return parsed
    }

    /** Downloads and verifies a Stage 1 Core Pack (and Bloom filter if online) from CDN catalog. */
    suspend fun downloadCorePackFromCdn(
        language: String,
        onProgress: (Float) -> Unit = {},
    ): VpackReader {
        val baseLang = canonicalSafeLang(language)
        val catalog = cdnClient.fetchCatalog()
        val entry =
            catalog.languages[baseLang]
                ?: throw IOException("No human pronunciation pack available for '$baseLang'")
        val target = corePackFile(baseLang)
        val reader =
            cdnClient.downloadVerifiedCorePack(
                language = baseLang,
                spec = entry.corePack,
                targetFile = target,
                onProgress = onProgress,
            )
        synchronized(coreLock) { coreReaders[baseLang] = reader }
        entry.bloom?.let { bloomSpec ->
            runCatching {
                val bloomBytes = cdnClient.fetchBloomFilter(bloomSpec)
                installBloomFilterBytes(baseLang, bloomBytes, entry.buckets.numBuckets)
            }
        }
        return reader
    }

    /** Removes a Stage 1 Offline Core Pack for [language]. */
    fun removeCorePack(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        synchronized(coreLock) { coreReaders.remove(baseLang) }
        corePackFile(baseLang).delete()
    }

    /**
     * Strict 4-step privacy-preserving lookup:
     * 1. Stage 1 local `{lang}-core-v1.vpack` (0 network calls)
     * 2. Stage 2 local LRU cache (`cacheDir/pronunciation-buckets/{lang}/{bucketHex}.vpack`, 0
     *    network calls)
     * 3. Local `VBF1` Bloom filter + `"Offline pronunciations only"` gate (if Bloom missing,
     *    `mightContain == false`, or offline-only ON -> 0 network calls)
     * 4. Unauthenticated CDN fetch `v1/{lang}/b/{bucketHex}.vpack` -> `VpackReader` CRC32C &
     *    license validation -> atomic LRU write -> resolve clip.
     */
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
        val bloom = loadBloomFilter(baseLang) ?: return
        val bucketCount = loadBucketCount(baseLang)
        val missingBuckets = LinkedHashSet<String>()

        fun collectFor(raw: String) {
            val candidates = PronunciationTextNormalizer.lookupCandidates(raw, baseLang)
            if (candidates.isEmpty() || lookupLocalStages(baseLang, candidates) != null) return
            for (candidate in candidates) {
                if (!bloom.mightContain(baseLang, candidate)) continue
                val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
                if (
                    hex !in missingBuckets && loadCachedBucketReader(baseLang, hex, false) == null
                ) {
                    missingBuckets.add(hex)
                }
            }
        }

        for (text in texts) {
            if (text.isBlank()) continue
            collectFor(text)
            for (span in PronunciationTextNormalizer.tokenize(text, baseLang)) {
                collectFor(span.token)
            }
        }
        if (missingBuckets.isEmpty()) return

        withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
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
        // Step 1: Stage 1 Offline Core Pack (0 network calls)
        val core = loadCoreReader(baseLang)
        if (core != null) {
            for (candidate in candidates) {
                core.lookup(candidate)?.let { term ->
                    return materializeTerm(core, term)
                }
            }
        }
        // Step 2: Stage 2 Local Bucket LRU Cache (0 network calls)
        val bucketCount = loadBucketCount(baseLang)
        val seenBuckets = HashSet<String>(candidates.size)
        for (candidate in candidates) {
            val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
            val reader = loadCachedBucketReader(baseLang, hex)
            seenBuckets.add(hex)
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
        lookupLocalStages(baseLang, candidates)?.let {
            return it
        }

        // Step 3: Local VBF1 Bloom Filter + "Offline pronunciations only" Gate
        if (!allowNetwork || isOfflineOnlyProvider()) return null
        val bloom = loadBloomFilter(baseLang) ?: return null
        val passingCandidates = candidates.filter { bloom.mightContain(baseLang, it) }
        if (passingCandidates.isEmpty()) return null

        // Step 4: Anonymous k ~= 100 CDN Bucket Fetch + VpackReader validation + Atomic LRU Cache
        val bucketCount = loadBucketCount(baseLang)
        val fetchedBuckets = HashSet<String>(passingCandidates.size)
        for (candidate in passingCandidates) {
            val hex = VpackBucketKey.bucketHex(baseLang, candidate, bucketCount)
            if (!fetchedBuckets.add(hex)) continue
            if (loadCachedBucketReader(baseLang, hex) != null) continue
            val reader = fetchAndCacheBucket(baseLang, hex) ?: continue
            reader.lookup(candidate)?.let { term ->
                return materializeTerm(reader, term)
            }
        }
        return null
    }

    private suspend fun fetchAndCacheBucket(baseLang: String, bucketHex: String): VpackReader? {
        val cacheKey = "$baseLang/$bucketHex"
        val created = CompletableDeferred<VpackReader?>()
        val existing = inFlightBuckets.putIfAbsent(cacheKey, created)
        if (existing != null) {
            return existing.await()
        }
        return try {
            val rawBytes =
                try {
                    cdnClient.fetchBucket(baseLang, bucketHex)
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

    fun bucketCacheBytesUsed(): Long {
        if (!bucketsRootDir.isDirectory) return 0L
        var total = 0L
        for (langDir in bucketsRootDir.listFiles().orEmpty()) {
            if (!langDir.isDirectory) continue
            for (file in langDir.listFiles().orEmpty()) {
                if (file.isFile && file.name.endsWith(".vpack")) {
                    total += file.length()
                }
            }
        }
        return total
    }

    /**
     * Atomically wipes all Stage 2 transient privacy caches (LRU bucket `.vpack` files, `VBF1`
     * Bloom filters, metadata, and in-memory caches) while leaving account-independent Stage 1
     * offline core packs intact.
     */
    fun clearTransientCache() {
        synchronized(stage2Lock) {
            bucketReaders.clear()
            bucketLruOrder.clear()
            bloomFilters.clear()
            bucketCounts.clear()
            lruSeeded = false
        }
        inFlightBuckets.values.forEach { it.cancel() }
        inFlightBuckets.clear()
        if (bucketsRootDir.exists()) {
            bucketsRootDir.deleteRecursively()
        }
        if (bloomRootDir.exists()) {
            bloomRootDir.deleteRecursively()
        }
    }

    /**
     * Collects deduplicated speaker & SPDX license attributions from all loaded/installed packs.
     */
    fun collectAudioAttributions(): List<PronunciationAudioAttribution> {
        val seen = LinkedHashMap<String, PronunciationAudioAttribution>()
        fun addFromReader(reader: VpackReader) {
            for (speaker in reader.speakers) {
                val dedupKey =
                    "${reader.header.language}|${reader.header.packKind.name}|" +
                        "${speaker.name}|${speaker.source}|${speaker.license.spdxLabel}|${speaker.baseUrl}"
                seen.putIfAbsent(
                    dedupKey,
                    PronunciationAudioAttribution(
                        language = reader.header.language,
                        packKind = reader.header.packKind,
                        speakerName = speaker.name,
                        source = speaker.source,
                        baseUrl = speaker.baseUrl,
                        license = speaker.license,
                    ),
                )
            }
        }
        // Scan Stage 1 installed core packs (zero-copy mmap header + speaker table only!)
        if (coreDir.isDirectory) {
            for (file in coreDir.listFiles().orEmpty().sortedBy { it.name }) {
                if (!file.isFile || !file.name.endsWith("-core-v1.vpack")) continue
                val lang = file.name.removeSuffix("-core-v1.vpack")
                if (!PronunciationCdnClient.isSafeLangCode(lang)) continue
                val reader =
                    synchronized(coreLock) { coreReaders[lang] }
                        ?: runCatching {
                            openMmapVerified(file).also {
                                require(
                                    it.header.packKind == VpackPackKind.CORE &&
                                        it.header.language == lang
                                )
                            }
                        }
                            .getOrNull()
                reader?.let(::addFromReader)
            }
        }
        // Scan Stage 2 cached buckets via lightweight mmap speaker headers (never bloats heap!)
        if (bucketsRootDir.isDirectory) {
            for (langDir in bucketsRootDir.listFiles().orEmpty().sortedBy { it.name }) {
                if (!langDir.isDirectory) continue
                val lang = langDir.name
                if (!PronunciationCdnClient.isSafeLangCode(lang)) continue
                for (file in langDir.listFiles().orEmpty().sortedBy { it.name }) {
                    if (!file.isFile || !file.name.endsWith(".vpack")) continue
                    val hex = file.name.removeSuffix(".vpack")
                    if (!BUCKET_HEX_REGEX.matches(hex)) continue
                    val reader = runCatching {
                        openMmapVerified(file).also {
                            require(
                                it.header.packKind == VpackPackKind.BUCKET &&
                                    it.header.language == lang
                            )
                        }
                    }
                        .getOrNull()
                    reader?.let(::addFromReader)
                }
            }
        }
        return seen.values.sortedWith(
            compareBy<PronunciationAudioAttribution> { it.language }
                .thenBy { it.packKind.wireValue }
                .thenBy { it.source }
                .thenBy { it.speakerName }
        )
    }

    private fun loadCoreReader(baseLang: String): VpackReader? {
        synchronized(coreLock) {
            coreReaders[baseLang]?.let {
                return it
            }
        }
        val file = corePackFile(baseLang)
        if (!file.isFile) return null
        val parsed = runCatching {
            val reader = openMmapVerified(file)
            require(reader.header.packKind == VpackPackKind.CORE)
            require(reader.header.language == baseLang)
            reader
        }
            .getOrNull()
        if (parsed == null) {
            file.delete()
            return null
        }
        synchronized(coreLock) { coreReaders[baseLang] = parsed }
        return parsed
    }

    private fun loadCachedBucketReader(
        baseLang: String,
        bucketHex: String,
        touchLru: Boolean = true,
    ): VpackReader? {
        val key = "$baseLang/$bucketHex"
        synchronized(stage2Lock) {
            seedLruLocked()
            bucketReaders[key]?.let { cached ->
                if (bucketFile(baseLang, bucketHex).isFile) {
                    if (touchLru) {
                        bucketLruOrder[key] = ++lruClock
                        runCatching {
                            bucketFile(baseLang, bucketHex)
                                .setLastModified(System.currentTimeMillis())
                        }
                    }
                    return cached
                } else {
                    bucketReaders.remove(key)
                    bucketLruOrder.remove(key)
                }
            }
        }
        val file = bucketFile(baseLang, bucketHex)
        if (!file.isFile) return null
        val parsed = runCatching {
            val reader = openMmapVerified(file)
            require(reader.header.packKind == VpackPackKind.BUCKET)
            require(reader.header.language == baseLang)
            reader
        }
            .getOrNull()
        if (parsed == null) {
            file.delete()
            return null
        }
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

    private fun openMmapVerified(file: File): VpackReader {
        val length = file.length()
        if (length < VpackReader.HEADER_BYTES.toLong() || length > Int.MAX_VALUE.toLong()) {
            throw IOException("Invalid .vpack file size: $length")
        }
        val mapped =
            FileChannel.open(file.toPath(), StandardOpenOption.READ).use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0L, length)
            }
        return VpackReader.openVerified(ByteBufferSource(mapped))
    }

    private fun loadBloomFilter(baseLang: String): VpackBloomFilter? {
        synchronized(stage2Lock) {
            bloomFilters[baseLang]?.let {
                return it
            }
        }
        val file = bloomFile(baseLang)
        if (!file.isFile) return null
        val parsed = runCatching { VpackBloomFilter.parse(file.readBytes()) }.getOrNull()
        if (parsed == null) {
            file.delete()
            return null
        }
        synchronized(stage2Lock) { bloomFilters[baseLang] = parsed }
        return parsed
    }

    private fun loadBucketCount(baseLang: String): Int {
        synchronized(stage2Lock) {
            bucketCounts[baseLang]?.let {
                return it
            }
        }
        val file = bucketMetaFile(baseLang)
        val count =
            if (file.isFile) {
                runCatching {
                        val value = JSONObject(file.readText()).optInt("bucket_count", -1)
                        if (
                            value in 1..VpackBucketKey.MAX_BUCKET_COUNT &&
                                (value and (value - 1)) == 0
                        ) {
                            value
                        } else {
                            VpackBucketKey.MIN_BUCKET_COUNT
                        }
                    }
                    .getOrDefault(VpackBucketKey.MIN_BUCKET_COUNT)
            } else {
                VpackBucketKey.MIN_BUCKET_COUNT
            }
        synchronized(stage2Lock) { bucketCounts[baseLang] = count }
        return count
    }

    private fun seedLruLocked() {
        if (lruSeeded) return
        lruSeeded = true
        if (!bucketsRootDir.isDirectory) return
        val existing = ArrayList<Pair<String, Long>>()
        for (langDir in bucketsRootDir.listFiles().orEmpty()) {
            if (!langDir.isDirectory) continue
            val lang = langDir.name
            if (!PronunciationCdnClient.isSafeLangCode(lang)) continue
            for (file in langDir.listFiles().orEmpty()) {
                if (!file.isFile || !file.name.endsWith(".vpack")) continue
                val hex = file.name.removeSuffix(".vpack")
                if (!BUCKET_HEX_REGEX.matches(hex)) continue
                existing.add("$lang/$hex" to file.lastModified())
            }
        }
        existing.sortWith(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first })
        for ((key, _) in existing) {
            bucketLruOrder[key] = ++lruClock
        }
    }

    private fun evictLruLocked(protectedKey: String) {
        var total = bucketCacheBytesUsed()
        if (total <= maxBucketCacheBytes) return
        val iterator = bucketLruOrder.entries.iterator()
        while (total > maxBucketCacheBytes && iterator.hasNext()) {
            val entry = iterator.next()
            val key = entry.key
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

    private fun atomicWrite(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: throw IOException("Missing parent directory")
        check(parent.isDirectory || parent.mkdirs()) { "Could not create directory ${parent.path}" }
        val tmp = File(parent, "${target.name}.tmp-${UUID.randomUUID()}")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun canonicalSafeLang(language: String): String =
        PronunciationTextNormalizer.canonicalizeLanguage(language).also {
            require(PronunciationCdnClient.isSafeLangCode(it)) {
                "Unsupported language code: $language"
            }
        }

    companion object {
        const val DEFAULT_MAX_BUCKET_CACHE_BYTES = 30L * 1024L * 1024L
        const val MAX_IN_MEMORY_BUCKET_READERS = 8
        const val STAGE2_PREFETCH_TIMEOUT_MS = 1_800L
        const val MAX_CONCURRENT_PREFETCH_BUCKETS = 16
        const val CORE_DIR_NAME = "pronunciation-packs"
        const val BUCKETS_DIR_NAME = "pronunciation-buckets"
        const val BLOOM_DIR_NAME = "pronunciation-bloom"

        private val BUCKET_HEX_REGEX = Regex("^[0-9a-f]{2,4}$")
    }
}
