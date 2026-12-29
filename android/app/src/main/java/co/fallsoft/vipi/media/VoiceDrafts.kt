package co.fallsoft.vipi.media

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.crypto.VaultStore
import java.io.Closeable
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/**
 * An unsent review belongs to exactly one account and conversation. Only a stopped recording enters
 * this store. The encrypted original transfers to the outbox on Send.
 */
internal class VoiceDrafts(
    private val vault: VaultStore,
    val repository: AttachmentRepository,
    private val scopePrefix: String = "",
) : Closeable {
    init {
        require(vault.account == repository.account)
    }

    private fun key(peer: UUID): String =
        if (scopePrefix.isEmpty()) peer.toString() else "$scopePrefix:$peer"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commitLock = Any()
    private val saves = mutableMapOf<String, Deferred<AttachmentManifest>>()
    @Volatile private var closed = false

    internal var handsFreeRequestPeer by mutableStateOf<UUID?>(null)
        private set

    internal var handsFreeRequestToken by mutableIntStateOf(0)
        private set

    internal fun requestHandsFree(peer: UUID) {
        handsFreeRequestPeer = peer
        handsFreeRequestToken++
    }

    internal fun consumeHandsFree(peer: UUID) {
        if (handsFreeRequestPeer == peer) handsFreeRequestPeer = null
    }

    fun current(peer: UUID): AttachmentManifest? = vault.transaction {
        vault.get(RECORD, key(peer))?.let {
            AttachmentManifest.parse(JSONObject(it.toString(Charsets.UTF_8)))
        }
    }

    @Synchronized fun pending(peer: UUID): Deferred<AttachmentManifest>? = saves[key(peer)]

    @Synchronized
    fun save(
        peer: UUID,
        recording: File,
        context: Context? = null,
        candidateLanguageCodes: List<String> = emptyList(),
    ): Deferred<AttachmentManifest> {
        check(!closed) { "VoiceDrafts closed" }
        val storageKey = key(peer)
        check(storageKey !in saves && current(peer) == null)
        val appContext = context?.applicationContext
        val task =
            scope.async(start = CoroutineStart.LAZY) {
                var prepared: AttachmentManifest? = null
                try {
                    val rawItem = repository.prepare(Uri.fromFile(recording), AttachmentKind.VOICE)
                    prepared = rawItem
                    val durationMs = rawItem.durationMillis ?: 0L
                    val item =
                        if (
                            appContext != null &&
                                candidateLanguageCodes.isNotEmpty() &&
                                durationMs in 1L..SHORT_NOTIFICATION_TRANSCRIPT_MAX_DURATION_MS
                        ) {
                            val snippet =
                                ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
                                    context = appContext,
                                    audioFile = recording,
                                    durationMs = durationMs,
                                    candidateLanguageCodes = candidateLanguageCodes,
                                )
                            if (snippet != null) {
                                rawItem.copy(
                                    transcriptPreview = snippet.first,
                                    transcriptLang = snippet.second,
                                )
                            } else rawItem
                        } else rawItem
                    prepared = item
                    ensureActive()
                    synchronized(commitLock) {
                        if (closed) throw CancellationException("VoiceDrafts closed")
                        vault.transaction {
                            check(vault.get(RECORD, storageKey) == null)
                            vault.put(
                                RECORD,
                                storageKey,
                                item.json().toString().toByteArray(Charsets.UTF_8),
                            )
                        }
                    }
                    prepared = null
                    item
                } finally {
                    prepared?.let(repository::discard)
                    recording.delete()
                }
            }
        saves[storageKey] = task
        task.invokeOnCompletion {
            synchronized(this) { if (saves[storageKey] === task) saves.remove(storageKey) }
        }
        task.start()
        return task
    }

    fun discard(peer: UUID, expected: AttachmentManifest) {
        val storageKey = key(peer)
        vault.transaction {
            val bytes = requireNotNull(vault.get(RECORD, storageKey))
            check(AttachmentManifest.parse(JSONObject(bytes.toString(Charsets.UTF_8))) == expected)
            vault.remove(RECORD, storageKey)
            VoiceTranscriptCache.removeInTransaction(vault, expected.id.toString())
        }
        repository.discard(expected)
    }

    /** Clears the saved draft pointer after the manifest is committed to an outgoing message. */
    fun consumeRecordOnly(peer: UUID, expected: AttachmentManifest) {
        val storageKey = key(peer)
        vault.transaction {
            val bytes = vault.get(RECORD, storageKey) ?: return@transaction
            if (AttachmentManifest.parse(JSONObject(bytes.toString(Charsets.UTF_8))) == expected) {
                vault.remove(RECORD, storageKey)
            }
        }
    }

    suspend fun open(item: AttachmentManifest): ParcelFileDescriptor {
        val clear = repository.openLocal(item)
        return try {
            ParcelFileDescriptor.open(clear, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            clear.delete()
        }
    }

    /**
     * Bounded teardown for test/background callers without blocking the UI thread. On the Main
     * thread, cancels in-flight saves non-blockingly; off-Main, waits up to 2 seconds for pending
     * saves to settle.
     */
    fun finishPending() {
        val active = synchronized(this) { saves.values.toList() }
        if (active.isEmpty()) return
        val onMain = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        if (onMain) {
            active.forEach { it.cancel() }
            return
        }
        val latch = CountDownLatch(active.size)
        active.forEach { job -> job.invokeOnCompletion { latch.countDown() } }
        latch.await(2, TimeUnit.SECONDS)
    }

    /**
     * Non-blocking session teardown: cancels the single owned IO scope and prevents any in-flight
     * save from opening a new SQLite vault transaction once `close()` returns.
     */
    override fun close() {
        val active =
            synchronized(this) {
                if (closed) return
                closed = true
                saves.values.toList().also { saves.clear() }
            }
        active.forEach { it.cancel() }
        scope.cancel()
        // Avoid waiting on commitLock from the Main thread; @Volatile closed blocks any new vault
        // transaction from starting, while MessageVault.close() still serializes on MessageVault's
        // own monitor if a commit is already inside transaction().
        val onMain = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        if (!onMain) {
            synchronized(commitLock) {}
        }
    }

    companion object {
        const val RECORD = "voice-preview"
    }
}
