package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.crypto.VaultStore
import java.util.concurrent.atomic.AtomicLong

/**
 * Per-account AES-GCM encrypted cache of on-device photo vision tags stored inside [VaultStore]
 * under `kind = "photo-vision"`, `id = attachmentId`.
 *
 * Plaintext photo tags never touch unencrypted disk or leave the device. Conversation deletion
 * purges all associated attachment entries atomically via [purgeAttachmentsInTransaction] and
 * advances [deletionEpoch] so an in-flight inference run cannot resurrect deleted tags.
 */
internal object PhotoVisionCache {
    const val VAULT_KIND = "photo-vision"
    private const val MAX_TRACKED_PURGES = 512

    private val deletionEpoch = AtomicLong(0L)
    private val globalPurgeEpoch = AtomicLong(0L)
    private val purgeLock = Any()
    private val purgedAtEpoch =
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Long>?
            ): Boolean = size > MAX_TRACKED_PURGES
        }

    /** Captures a monotonic deletion token before starting asynchronous photo inference. */
    fun currentDeletionToken(): Long = deletionEpoch.get()

    /** Advances a global purge watermark on account erasure so in-flight inference cannot write. */
    fun bumpGlobalPurgeEpoch() {
        val token = deletionEpoch.incrementAndGet()
        globalPurgeEpoch.set(token)
        synchronized(purgeLock) { purgedAtEpoch.clear() }
    }

    fun read(vault: VaultStore, attachmentId: String): PhotoVisionMetadata? = vault.transaction {
        readInTransaction(vault, attachmentId)
    }

    fun readInTransaction(vault: VaultStore, attachmentId: String): PhotoVisionMetadata? {
        if (attachmentId.isBlank()) return null
        val bytes = vault.get(VAULT_KIND, attachmentId) ?: return null
        return PhotoVisionMetadata.parseJsonOrNull(bytes.toString(Charsets.UTF_8))
    }

    fun write(vault: VaultStore, attachmentId: String, metadata: PhotoVisionMetadata) {
        if (attachmentId.isBlank()) return
        vault.transaction { writeInTransaction(vault, attachmentId, metadata) }
    }

    /**
     * Atomically writes [metadata] unless [attachmentId] was purged by conversation deletion after
     * [startedAtToken] was captured. Returns `false` if skipped due to deletion.
     */
    fun writeIfNotDeleted(
        vault: VaultStore,
        attachmentId: String,
        metadata: PhotoVisionMetadata,
        startedAtToken: Long,
    ): Boolean {
        if (attachmentId.isBlank()) return false
        return vault.transaction {
            if (isPurgedSince(attachmentId, startedAtToken)) {
                false
            } else {
                writeInTransaction(vault, attachmentId, metadata)
                true
            }
        }
    }

    fun writeInTransaction(vault: VaultStore, attachmentId: String, metadata: PhotoVisionMetadata) {
        if (attachmentId.isBlank()) return
        vault.put(VAULT_KIND, attachmentId, metadata.encodeJson().toByteArray(Charsets.UTF_8))
    }

    fun removeInTransaction(vault: VaultStore, attachmentId: String) {
        if (attachmentId.isBlank()) return
        vault.remove(VAULT_KIND, attachmentId)
        recordPurge(attachmentId)
    }

    fun purgeAttachmentsInTransaction(vault: VaultStore, attachmentIds: Iterable<String>) {
        var token = 0L
        for (id in attachmentIds) {
            if (id.isNotBlank()) {
                vault.remove(VAULT_KIND, id)
                if (token == 0L) token = deletionEpoch.incrementAndGet()
                synchronized(purgeLock) { purgedAtEpoch[id] = token }
            }
        }
    }

    private fun recordPurge(attachmentId: String) {
        val token = deletionEpoch.incrementAndGet()
        synchronized(purgeLock) { purgedAtEpoch[attachmentId] = token }
    }

    private fun isPurgedSince(attachmentId: String, startedAtToken: Long): Boolean {
        if (globalPurgeEpoch.get() > startedAtToken) return true
        val purgedToken = synchronized(purgeLock) { purgedAtEpoch[attachmentId] } ?: return false
        return purgedToken > startedAtToken
    }

    /**
     * Returns true when a photo needs (re-)analysis: either no cache exists, or an OCR-only record
     * (`os-ocr-v1`) can now be upgraded after the full `dfine-siglip2-v1` object pack is installed.
     */
    fun needsUpgrade(cached: PhotoVisionMetadata?, fullVisionInstalled: Boolean): Boolean {
        if (cached == null) return true
        return fullVisionInstalled && cached.engine == PhotoVisionMetadata.ENGINE_OCR_ONLY
    }
}
