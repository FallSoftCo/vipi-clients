package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackBucketKey
import co.fallsoft.vipi.pronunciation.VpackCatalogBuckets
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Stage 2 local cache manager for anonymous `k ~= 100` pronunciation buckets, persistent `VBF1`
 * Bloom filters, persisted `url_template` + `bucket_count` metadata, and byte-budgeted LRU
 * eviction. All state mutations are synchronized on [stage2Lock] and fenced by [purgeEpoch] so
 * in-flight network writes racing with sign-out or account erasure are strictly refused.
 */
internal class PronunciationStage2Cache(
    private val bucketsRootDir: File,
    private val bloomRootDir: File,
    private val legacyCacheBloomRootDir: File,
    private val stage2Lock: Any,
    private val purgeEpoch: AtomicLong,
    val maxBucketCacheBytes: Long,
    private val clockMs: () -> Long,
    private val allowStudio: Boolean = false,
) {
    private val bucketReaders =
        object : LinkedHashMap<String, VpackReader>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, VpackReader>?
            ): Boolean = size > PronunciationStoreInstance.MAX_IN_MEMORY_BUCKET_READERS
        }
    private val bucketLruOrder = LinkedHashMap<String, Long>(64, 0.75f, true)
    private val bloomFilters = HashMap<String, VpackBloomFilter>()
    private val bucketCounts = HashMap<String, Int>()
    private val bucketUrlTemplates = HashMap<String, String>()
    private val coreSha256s = HashMap<String, String>()
    private val corePackRevs = HashMap<String, Long>()
    private val bloomSha256s = HashMap<String, String>()
    private val bloomRetryAfterMs = HashMap<String, Long>()
    private val bloomFailureCount = HashMap<String, Int>()
    private var lruSeeded = false
    private var lruClock = 0L

    fun bloomFile(baseLang: String): File = File(bloomRootDir, "$baseLang-bloom-v1.bin")

    fun bucketMetaFile(baseLang: String): File = File(bloomRootDir, "$baseLang-meta.json")

    fun bucketFile(baseLang: String, bucketHex: String): File {
        val hex = bucketHex.trim().lowercase()
        require(BUCKET_HEX_REGEX.matches(hex)) { "Invalid bucket hex: $bucketHex" }
        return File(File(bucketsRootDir, baseLang), "$hex.vpack")
    }

    fun inMemoryBucketReaderCount(): Int = synchronized(stage2Lock) { bucketReaders.size }

    fun evictInMemoryBucketReaders() {
        synchronized(stage2Lock) { bucketReaders.clear() }
    }

    fun cachedBucketReader(baseLang: String, hex: String): VpackReader? =
        synchronized(stage2Lock) { bucketReaders["$baseLang/$hex"] }

    fun isBloomInBackoff(baseLang: String): Boolean {
        val now = clockMs()
        return synchronized(stage2Lock) { now < (bloomRetryAfterMs[baseLang] ?: 0L) }
    }

    fun clearBloomBackoffLocked(baseLang: String) {
        bloomRetryAfterMs.remove(baseLang)
        bloomFailureCount.remove(baseLang)
    }

    fun noteBloomNoSpec(baseLang: String, expectedEpoch: Long, catalogTtlMs: Long) {
        synchronized(stage2Lock) {
            if (purgeEpoch.get() == expectedEpoch) {
                bloomRetryAfterMs[baseLang] = clockMs() + catalogTtlMs
            }
        }
    }

    fun noteBloomFailure(baseLang: String, expectedEpoch: Long) {
        synchronized(stage2Lock) {
            if (purgeEpoch.get() == expectedEpoch) {
                val failures = (bloomFailureCount[baseLang] ?: 0) + 1
                bloomFailureCount[baseLang] = failures
                val shift = (failures - 1).coerceIn(0, 4)
                val backoff =
                    (PronunciationStoreInstance.BLOOM_RETRY_BASE_MS shl shift).coerceAtMost(
                        PronunciationStoreInstance.BLOOM_RETRY_MAX_MS
                    )
                bloomRetryAfterMs[baseLang] = clockMs() + backoff
            }
        }
    }

    fun removeLanguageLocked(baseLang: String) {
        val prefix = "$baseLang/"
        bucketReaders.keys.removeIf { it.startsWith(prefix) }
        bucketLruOrder.keys.removeIf { it.startsWith(prefix) }
        bloomFilters.remove(baseLang)
        bucketCounts.remove(baseLang)
        bucketUrlTemplates.remove(baseLang)
        coreSha256s.remove(baseLang)
        corePackRevs.remove(baseLang)
        bloomSha256s.remove(baseLang)
        clearBloomBackoffLocked(baseLang)
    }

    /**
     * Purges Stage 2 cached buckets for [baseLang] only (both in-memory readers and disk files),
     * keeping the installed Stage 1 Core Pack intact. Invoked when catalog `num_buckets` or
     * `url_template` changes (F-P1-2).
     */
    fun purgeLanguageBucketsOnly(baseLang: String) {
        val prefix = "$baseLang/"
        synchronized(stage2Lock) {
            bucketReaders.keys.removeIf { it.startsWith(prefix) }
            bucketLruOrder.keys.removeIf { it.startsWith(prefix) }
        }
        val langDir = File(bucketsRootDir, baseLang)
        if (langDir.exists()) langDir.deleteRecursively()
    }

    /**
     * Invalidates a stale Bloom filter for [baseLang] so the next lookup or refresh fetches the
     * updated Bloom specified in `catalog-v1.json` (F-P1-2).
     */
    fun invalidateBloomForRefresh(baseLang: String) {
        synchronized(stage2Lock) {
            bloomFilters.remove(baseLang)
            bloomSha256s.remove(baseLang)
            clearBloomBackoffLocked(baseLang)
        }
        bloomFile(baseLang).delete()
        File(legacyCacheBloomRootDir, "$baseLang-bloom-v1.bin").delete()
    }

    /** Persists updated core pack / bucket metadata without disturbing an already-valid Bloom. */
    fun persistMetadataIfEpoch(
        baseLang: String,
        bucketCount: Int? = null,
        urlTemplate: String? = null,
        coreSha256: String? = null,
        packRev: Long? = null,
        bloomSha256: String? = null,
        clearBloomSha: Boolean = false,
        expectedEpoch: Long? = null,
    ): Boolean {
        val existing = loadBucketMeta(baseLang)
        val nextCount = bucketCount ?: existing.bucketCount
        require(
            nextCount in 1..VpackBucketKey.MAX_BUCKET_COUNT && (nextCount and (nextCount - 1)) == 0
        ) {
            "Invalid bucketCount=$nextCount"
        }
        val nextTemplate =
            if (urlTemplate != null) PronunciationPackDiskOps.sanitizeBucketUrlTemplate(urlTemplate)
            else existing.urlTemplate
        val nextCoreSha = coreSha256 ?: existing.coreSha256
        val nextPackRev = packRev ?: existing.packRev
        val nextBloomSha = if (clearBloomSha) null else (bloomSha256 ?: existing.bloomSha256)
        if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) return false
        val metaTarget = bucketMetaFile(baseLang)
        PronunciationPackDiskOps.writeBucketMeta(
            metaFile = metaTarget,
            bucketCount = nextCount,
            urlTemplate = nextTemplate,
            coreSha256 = nextCoreSha,
            packRev = nextPackRev,
            bloomSha256 = nextBloomSha,
        )
        return synchronized(stage2Lock) {
            if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) {
                false
            } else {
                bucketCounts[baseLang] = nextCount
                if (nextTemplate != null) bucketUrlTemplates[baseLang] = nextTemplate
                else bucketUrlTemplates.remove(baseLang)
                if (nextCoreSha != null) coreSha256s[baseLang] = nextCoreSha
                else coreSha256s.remove(baseLang)
                if (nextPackRev != null) corePackRevs[baseLang] = nextPackRev
                else corePackRevs.remove(baseLang)
                if (nextBloomSha != null) bloomSha256s[baseLang] = nextBloomSha
                else bloomSha256s.remove(baseLang)
                true
            }
        }
    }

    fun clearTransientLocked(clearInstalledBloom: Boolean, installedLangs: Set<String>) {
        bucketReaders.clear()
        bucketLruOrder.clear()
        lruSeeded = false
        if (clearInstalledBloom) {
            bloomFilters.clear()
            bucketCounts.clear()
            bucketUrlTemplates.clear()
            coreSha256s.clear()
            corePackRevs.clear()
            bloomSha256s.clear()
            bloomRetryAfterMs.clear()
            bloomFailureCount.clear()
        } else {
            bloomFilters.keys.retainAll(installedLangs)
            bucketCounts.keys.retainAll(installedLangs)
            bucketUrlTemplates.keys.retainAll(installedLangs)
            coreSha256s.keys.retainAll(installedLangs)
            corePackRevs.keys.retainAll(installedLangs)
            bloomSha256s.keys.retainAll(installedLangs)
            bloomRetryAfterMs.keys.retainAll(installedLangs)
            bloomFailureCount.keys.retainAll(installedLangs)
        }
    }

    fun installBloomFilterBytesIfEpoch(
        language: String,
        rawBytes: ByteArray,
        bucketCount: Int,
        urlTemplate: String?,
        expectedEpoch: Long?,
        bloomSha256: String? = null,
    ): VpackBloomFilter? {
        val baseLang = canonicalSafeLang(language)
        require(
            bucketCount in 1..VpackBucketKey.MAX_BUCKET_COUNT &&
                (bucketCount and (bucketCount - 1)) == 0
        ) {
            "Invalid bucketCount=$bucketCount"
        }
        val parsed = VpackBloomFilter.parse(rawBytes)
        if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) return null
        val existing = loadBucketMeta(baseLang)
        val resolvedBloomSha = bloomSha256 ?: PronunciationCdnClient.sha256Hex(rawBytes)
        val safeTemplate = PronunciationPackDiskOps.sanitizeBucketUrlTemplate(urlTemplate)
        val bloomTarget = bloomFile(baseLang)
        val metaTarget = bucketMetaFile(baseLang)
        PronunciationPackDiskOps.atomicWrite(bloomTarget, rawBytes)
        PronunciationPackDiskOps.writeBucketMeta(
            metaFile = metaTarget,
            bucketCount = bucketCount,
            urlTemplate = safeTemplate,
            coreSha256 = existing.coreSha256,
            packRev = existing.packRev,
            bloomSha256 = resolvedBloomSha,
        )
        val committed =
            synchronized(stage2Lock) {
                if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) {
                    false
                } else {
                    bloomFilters[baseLang] = parsed
                    bucketCounts[baseLang] = bucketCount
                    if (safeTemplate != null) bucketUrlTemplates[baseLang] = safeTemplate
                    else bucketUrlTemplates.remove(baseLang)
                    bloomSha256s[baseLang] = resolvedBloomSha
                    clearBloomBackoffLocked(baseLang)
                    true
                }
            }
        if (!committed) {
            bloomTarget.delete()
            metaTarget.delete()
            return null
        }
        return parsed
    }

    fun putVerifiedBucketInternal(
        language: String,
        bucketHex: String,
        rawBytes: ByteArray,
        expectedEpoch: Long?,
    ): VpackReader? {
        val baseLang = canonicalSafeLang(language)
        val hex = bucketHex.trim().lowercase()
        require(BUCKET_HEX_REGEX.matches(hex)) { "Invalid bucket hex: $bucketHex" }
        val reader =
            if (allowStudio) VpackReader.parseStudio(rawBytes) else VpackReader.parse(rawBytes)
        require(reader.header.packKind == VpackPackKind.BUCKET) {
            "Expected BUCKET pack, got ${reader.header.packKind}"
        }
        require(reader.header.language == baseLang) {
            "Bucket language mismatch: ${reader.header.language} != $baseLang"
        }
        require(rawBytes.size.toLong() <= maxBucketCacheBytes) {
            "Bucket ${rawBytes.size} bytes exceeds LRU budget $maxBucketCacheBytes"
        }
        if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) return null
        val target = bucketFile(baseLang, hex)
        PronunciationPackDiskOps.atomicWrite(target, rawBytes)
        val mmapReader =
            PronunciationPackDiskOps.openMmapVerified(target, allowStudio = allowStudio)
        val key = "$baseLang/$hex"
        val committed =
            synchronized(stage2Lock) {
                if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) {
                    false
                } else {
                    seedLruLocked()
                    bucketReaders[key] = mmapReader
                    bucketLruOrder[key] = ++lruClock
                    evictLruLocked(protectedKey = key)
                    true
                }
            }
        if (!committed) {
            target.delete()
            return null
        }
        return mmapReader
    }

    fun loadCachedBucketReader(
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
            PronunciationPackDiskOps.openValidatedPack(
                file,
                VpackPackKind.BUCKET,
                baseLang,
                allowStudio = allowStudio,
            ) ?: return null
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

    fun loadBloomFilter(baseLang: String): VpackBloomFilter? {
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

    fun loadBucketMeta(baseLang: String): PronunciationPackDiskOps.BucketMeta {
        synchronized(stage2Lock) {
            bucketCounts[baseLang]?.let { count ->
                return PronunciationPackDiskOps.BucketMeta(
                    bucketCount = count,
                    urlTemplate = bucketUrlTemplates[baseLang],
                    coreSha256 = coreSha256s[baseLang],
                    packRev = corePackRevs[baseLang],
                    bloomSha256 = bloomSha256s[baseLang],
                )
            }
        }
        val primaryMeta = bucketMetaFile(baseLang)
        val legacyMeta = File(legacyCacheBloomRootDir, "$baseLang-meta.json")
        val sourceMeta = if (primaryMeta.isFile) primaryMeta else legacyMeta
        val meta =
            PronunciationPackDiskOps.readBucketMeta(
                metaFile = sourceMeta,
                fallback = VpackBucketKey.MIN_BUCKET_COUNT,
                maxBucketCount = VpackBucketKey.MAX_BUCKET_COUNT,
            )
        synchronized(stage2Lock) {
            bucketCounts[baseLang] = meta.bucketCount
            meta.urlTemplate?.let { bucketUrlTemplates[baseLang] = it }
            meta.coreSha256?.let { coreSha256s[baseLang] = it }
            meta.packRev?.let { corePackRevs[baseLang] = it }
            meta.bloomSha256?.let { bloomSha256s[baseLang] = it }
        }
        return meta
    }

    fun loadBucketCount(baseLang: String): Int = loadBucketMeta(baseLang).bucketCount

    fun loadPersistedBucketsSpec(baseLang: String): VpackCatalogBuckets? {
        val meta = loadBucketMeta(baseLang)
        val template = meta.urlTemplate ?: return null
        return VpackCatalogBuckets(numBuckets = meta.bucketCount, urlTemplate = template)
    }

    private fun seedLruLocked() {
        if (lruSeeded) return
        lruSeeded = true
        for (key in PronunciationPackDiskOps.scanExistingBucketsByAge(bucketsRootDir)) {
            bucketLruOrder[key] = ++lruClock
        }
    }

    private fun evictLruLocked(protectedKey: String) {
        var total = PronunciationPackDiskOps.bucketCacheBytesUsed(bucketsRootDir)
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

    private fun canonicalSafeLang(language: String): String =
        PronunciationTextNormalizer.canonicalizeLanguage(language).also {
            require(PronunciationCdnClient.isSafeLangCode(it)) {
                "Unsupported language code: $language"
            }
        }

    companion object {
        private val BUCKET_HEX_REGEX = Regex("^[0-9a-f]{2,4}$")
    }
}
