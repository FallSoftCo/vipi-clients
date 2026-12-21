package co.fallsoft.vipi.media

import co.fallsoft.vipi.crypto.VaultStore
import java.util.concurrent.atomic.AtomicLong

/**
 * Per-account AES-GCM encrypted cache of on-device voice note transcripts stored inside
 * [VaultStore] under `kind = "voice-transcript"`, `id = attachmentId`.
 *
 * Plaintext transcripts never hit unencrypted disk or leave the device. Message or conversation
 * deletion atomically purges transcript rows via [removeInTransaction] or
 * [purgeAttachmentsInTransaction] and advances [deletionEpoch] so an in-flight transcription task
 * cannot re-write a deleted message's captions.
 */
internal object VoiceTranscriptCache {
    const val VAULT_KIND = "voice-transcript"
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

    fun currentDeletionToken(): Long = deletionEpoch.get()

    fun currentGlobalPurgeEpoch(): Long = globalPurgeEpoch.get()

    fun bumpGlobalPurgeEpoch() {
        val token = deletionEpoch.incrementAndGet()
        globalPurgeEpoch.set(token)
        synchronized(purgeLock) { purgedAtEpoch.clear() }
    }

    fun read(vault: VaultStore, attachmentId: String): VoiceTranscriptMetadata? =
        vault.transaction {
            readInTransaction(vault, attachmentId)
        }

    fun readInTransaction(vault: VaultStore, attachmentId: String): VoiceTranscriptMetadata? {
        if (attachmentId.isBlank()) return null
        val bytes = vault.get(VAULT_KIND, attachmentId) ?: return null
        return VoiceTranscriptMetadata.parseJsonOrNull(bytes.toString(Charsets.UTF_8))
    }

    fun write(vault: VaultStore, attachmentId: String, metadata: VoiceTranscriptMetadata) {
        if (attachmentId.isBlank()) return
        vault.transaction { writeInTransaction(vault, attachmentId, metadata) }
    }

    /**
     * Atomically writes [metadata] unless [attachmentId] (or the whole transcript cache) was purged
     * after [startedAtToken] was captured. Returns `false` if skipped due to deletion.
     */
    fun writeIfNotDeleted(
        vault: VaultStore,
        attachmentId: String,
        metadata: VoiceTranscriptMetadata,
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

    fun writeInTransaction(
        vault: VaultStore,
        attachmentId: String,
        metadata: VoiceTranscriptMetadata,
    ) {
        if (attachmentId.isBlank()) return
        vault.put(VAULT_KIND, attachmentId, metadata.encodeJson().toByteArray(Charsets.UTF_8))
    }

    fun remove(vault: VaultStore, attachmentId: String) {
        if (attachmentId.isBlank()) return
        vault.transaction { removeInTransaction(vault, attachmentId) }
    }

    fun removeInTransaction(vault: VaultStore, attachmentId: String) {
        if (attachmentId.isBlank()) return
        vault.remove(VAULT_KIND, attachmentId)
        val token = deletionEpoch.incrementAndGet()
        synchronized(purgeLock) { purgedAtEpoch[attachmentId] = token }
    }

    fun purgeAttachments(vault: VaultStore, attachmentIds: Iterable<String>) {
        vault.transaction { purgeAttachmentsInTransaction(vault, attachmentIds) }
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

    fun purgeAll(vault: VaultStore) {
        vault.transaction { purgeAllInTransaction(vault) }
    }

    fun purgeAllInTransaction(vault: VaultStore) {
        val ids = vault.ids(VAULT_KIND)
        for (id in ids) {
            vault.remove(VAULT_KIND, id)
        }
        val token = deletionEpoch.incrementAndGet()
        globalPurgeEpoch.set(token)
        synchronized(purgeLock) { purgedAtEpoch.clear() }
    }

    private fun isPurgedSince(attachmentId: String, startedAtToken: Long): Boolean {
        if (globalPurgeEpoch.get() > startedAtToken) return true
        val purgedToken = synchronized(purgeLock) { purgedAtEpoch[attachmentId] } ?: return false
        return purgedToken > startedAtToken
    }
}
