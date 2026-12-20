package co.fallsoft.vipi.media

import co.fallsoft.vipi.crypto.VaultStore
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

/*
 * VoicePlaybackResumeStore — encrypted bounded per-attachment resume memory for 1:1 voice notes
 * >= 15 seconds, stored inside MessageVault under `kind = "voice-resume"`.
 *
 * Security/failure invariants: Cleared on playback finish and atomically purged on conversation
 * deletion; tracks a monotonic purge epoch so an in-flight pause/dispose callback cannot resurrect
 * a deleted conversation's resume position.
 */
internal object VoicePlaybackResumeStore {
    const val VAULT_KIND = "voice-resume"
    const val MAX_ENTRIES = 200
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

    fun currentPurgeEpoch(): Long = globalPurgeEpoch.get()

    fun bumpGlobalPurgeEpoch() {
        val token = deletionEpoch.incrementAndGet()
        globalPurgeEpoch.set(token)
        synchronized(purgeLock) { purgedAtEpoch.clear() }
    }

    fun readPosition(vault: VaultStore, attachmentId: String, durationMs: Long): Long =
        vault.transaction {
            readPositionInTransaction(vault, attachmentId, durationMs)
        }

    fun readPositionInTransaction(
        vault: VaultStore,
        attachmentId: String,
        durationMs: Long,
    ): Long {
        if (attachmentId.isBlank()) return 0L
        val bytes = vault.get(VAULT_KIND, attachmentId) ?: return 0L
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return 0L
        if (obj.optInt("v", 0) != 1) return 0L
        val savedPos = obj.optLong("pos", 0L)
        val storedDur = obj.optLong("dur", 0L)
        val effectiveDuration = if (durationMs > 0L) durationMs else storedDur
        return VoicePlaybackResumePolicy.sanitizeRestoredPosition(savedPos, effectiveDuration)
    }

    /**
     * Persists [positionMs] when [durationMs] >= 15s and progress is meaningfully mid-note;
     * otherwise clears any existing resume entry. Returns `true` if persisted.
     */
    fun savePosition(
        vault: VaultStore,
        attachmentId: String,
        positionMs: Long,
        durationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        startedAtToken: Long = currentDeletionToken(),
    ): Boolean {
        if (attachmentId.isBlank()) return false
        return vault.transaction {
            if (isPurgedSince(attachmentId, startedAtToken)) return@transaction false
            if (!VoicePlaybackResumePolicy.shouldPersistPosition(positionMs, durationMs)) {
                vault.remove(VAULT_KIND, attachmentId)
                return@transaction false
            }
            val payload =
                JSONObject()
                    .put("v", 1)
                    .put("pos", positionMs)
                    .put("dur", durationMs)
                    .put("updated", nowMs.coerceAtLeast(0L))
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            vault.put(VAULT_KIND, attachmentId, payload)
            trimToLimitInTransaction(vault)
            true
        }
    }

    fun clear(vault: VaultStore, attachmentId: String) {
        if (attachmentId.isBlank()) return
        vault.transaction { vault.remove(VAULT_KIND, attachmentId) }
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

    fun purgeAllInTransaction(vault: VaultStore) {
        for (id in vault.ids(VAULT_KIND)) {
            vault.remove(VAULT_KIND, id)
        }
        val token = deletionEpoch.incrementAndGet()
        globalPurgeEpoch.set(token)
        synchronized(purgeLock) { purgedAtEpoch.clear() }
    }

    private fun trimToLimitInTransaction(vault: VaultStore) {
        val ids = vault.ids(VAULT_KIND)
        if (ids.size <= MAX_ENTRIES) return
        val dated = ids.map { id ->
            val updated =
                vault.get(VAULT_KIND, id)?.let {
                    runCatching { JSONObject(it.toString(Charsets.UTF_8)).optLong("updated", 0L) }
                        .getOrDefault(0L)
                } ?: 0L
            id to updated
        }
        val overflow = ids.size - MAX_ENTRIES
        dated
            .sortedBy { it.second }
            .take(overflow)
            .forEach { (id, _) -> vault.remove(VAULT_KIND, id) }
    }

    private fun isPurgedSince(attachmentId: String, startedAtToken: Long): Boolean {
        if (globalPurgeEpoch.get() > startedAtToken) return true
        val purgedToken = synchronized(purgeLock) { purgedAtEpoch[attachmentId] } ?: return false
        return purgedToken > startedAtToken
    }
}
