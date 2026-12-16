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
        clearBloomBackoffLocked(baseLang)
    }

    fun clearTransientLocked(clearInstalledBloom: Boolean, installedLangs: Set<String>) {
        bucketReaders.clear()
        bucketLruOrder.clear()
        lruSeeded = false
        if (clearInstalledBloom) {
            bloomFilters.clear()
            bucketCounts.clear()
            bucketUrlTemplates.clear()
            bloomRetryAfterMs.clear()
            bloomFailureCount.clear()
        } else {
            bloomFilters.keys.retainAll(installedLangs)
            bucketCounts.keys.retainAll(installedLangs)
            bucketUrlTemplates.keys.retainAll(installedLangs)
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
        val safeTemplate = PronunciationPackDiskOps.sanitizeBucketUrlTemplate(urlTemplate)
        val bloomTarget = bloomFile(baseLang)
        val metaTarget = bucketMetaFile(baseLang)
        PronunciationPackDiskOps.atomicWrite(bloomTarget, rawBytes)
        PronunciationPackDiskOps.writeBucketMeta(metaTarget, bucketCount, safeTemplate)
        val committed =
            synchronized(stage2Lock) {
                if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) {
                    false
                } else {
                    bloomFilters[baseLang] = parsed
                    bucketCounts[baseLang] = bucketCount
                    if (safeTemplate != null) bucketUrlTemplates[baseLang] = safeTemplate
                    else bucketUrlTemplates.remove(baseLang)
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
        if (expectedEpoch != null && purgeEpoch.get() != expectedEpoch) return null
        val target = bucketFile(baseLang, hex)
        PronunciationPackDiskOps.atomicWrite(target, rawBytes)
        val mmapReader = PronunciationPackDiskOps.openMmapVerified(target)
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
                return PronunciationPackDiskOps.BucketMeta(count, bucketUrlTemplates[baseLang])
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
