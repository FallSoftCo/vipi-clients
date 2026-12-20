package co.fallsoft.vipi.crypto

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Allocation-free exact UTF-8 byte-length bound check matching
 * `String.toByteArray(Charsets.UTF_8).size`. Avoids allocating up to 128 KiB arrays on the main
 * thread during composition and per-keystroke edits.
 */
internal object Utf8ByteBounds {
    fun exceeds(text: String, maxBytes: Int): Boolean {
        if (maxBytes < 0) return true
        val len = text.length
        // Every UTF-16 code unit encodes to at least 1 and at most 3 UTF-8 bytes
        // (surrogate pairs take 2 code units and encode to 4 bytes = 2 bytes/unit;
        // JVM/ART String.toByteArray(Charsets.UTF_8) replaces lone surrogates with '?' = 1 byte).
        if (len <= maxBytes / 3) return false
        if (len > maxBytes) return true
        var bytes = 0
        var i = 0
        while (i < len) {
            val c = text[i]
            val delta =
                when {
                    c < '\u0080' -> 1
                    c < '\u0800' -> 2
                    Character.isHighSurrogate(c) &&
                        i + 1 < len &&
                        Character.isLowSurrogate(text[i + 1]) -> {
                        i++
                        4
                    }
                    // JVM/ART String.toByteArray(Charsets.UTF_8) replaces lone surrogates with '?'
                    // (1 byte), while all other BMP code points >= U+0800 encode to 3 UTF-8 bytes.
                    Character.isSurrogate(c) -> 1
                    else -> 3
                }
            if (delta > maxBytes - bytes) return true
            bytes += delta
            i++
        }
        return false
    }
}

/**
 * Generation-guarded, FIFO-serialized debounced draft writer.
 *
 * - Coalesces rapid keystrokes with [debounceMs] delay before persisting on [ioDispatcher].
 * - Provides read-through [pendingText] so callers never lose sight of uncommitted edits.
 * - [flush] / [flushAll] immediately persist queued edits without waiting for the debounce window.
 * - [discard] cancels any pending write and enqueues a serialized clear strictly after any
 *   in-flight write (so a stale debounced flush can never resurrect a draft cleared by send).
 * - [close] increments the generation and cancels all pending timers so Account A's delayed flush
 *   can never write into a closed vault or Account B's vault.
 */
internal class DraftPersistenceDebouncer(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val persist: (UUID, String) -> Unit,
    private val clearOnDiscard: (UUID) -> Unit = { key -> persist(key, "") },
    private val onError: ((UUID, Exception) -> Unit)? = null,
) {
    private data class PendingEntry(val text: String, val seq: Long, val timerJob: Job?)

    private val lock = Any()
    // Strict lock hierarchy: persistMutex (suspending) -> sqliteWriteLock -> lock.
    // Ensures synchronous writes (saveCompose / draft(id, text)) never race with an in-flight
    // debounced write on ioDispatcher and cannot resurrect stale draft text.
    private val sqliteWriteLock = Any()
    private val persistMutex = Mutex()
    private var generation = 0L
    private var closed = false
    private val latestSeq = HashMap<UUID, Long>()
    private val pendingByKey = HashMap<UUID, PendingEntry>()
    private val activeJobs = HashMap<UUID, Job>()

    fun pendingText(key: UUID): String? =
        synchronized(lock) {
            if (closed) null else pendingByKey[key]?.text
        }

    fun schedule(key: UUID, text: String) {
        val gen: Long
        val seq: Long
        val previousTimer: Job?
        synchronized(lock) {
            if (closed) return
            gen = generation
            seq = (latestSeq[key] ?: 0L) + 1L
            latestSeq[key] = seq
            previousTimer = pendingByKey[key]?.timerJob
            pendingByKey[key] = PendingEntry(text = text, seq = seq, timerJob = null)
        }
        previousTimer?.cancel()
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                if (debounceMs > 0L) delay(debounceMs)
                writeIfCurrent(key = key, text = text, gen = gen, seq = seq)
            }
        val shouldStart =
            synchronized(lock) {
                val current = pendingByKey[key]
                if (
                    closed ||
                        gen != generation ||
                        latestSeq[key] != seq ||
                        current == null ||
                        current.seq != seq
                ) {
                    job.cancel()
                    false
                } else {
                    pendingByKey[key] = current.copy(timerJob = job)
                    true
                }
            }
        if (shouldStart) job.start()
    }

    fun flush(key: UUID): Job? {
        val entry: PendingEntry
        val gen: Long
        synchronized(lock) {
            if (closed) return null
            entry = pendingByKey[key] ?: return null
            gen = generation
            pendingByKey[key] = entry.copy(timerJob = null)
        }
        entry.timerJob?.cancel()
        val job = scope.launch {
            writeIfCurrent(key = key, text = entry.text, gen = gen, seq = entry.seq)
        }
        trackActiveJob(key, entry.seq, job)
        return job
    }

    suspend fun flushAndJoin(key: UUID) {
        flush(key)?.join()
        val inFlight = synchronized(lock) { activeJobs[key] }
        inFlight?.join()
    }

    fun flushAll(): List<Job> {
        val keys = synchronized(lock) { if (closed) emptyList() else pendingByKey.keys.toList() }
        return keys.mapNotNull(::flush)
    }

    /**
     * Cancels any pending write for [key], clears its read-through overlay, and enqueues a
     * generation/sequence-guarded clear strictly behind any in-flight write on [ioDispatcher].
     */
    fun discard(key: UUID): Job? {
        val gen: Long
        val seq: Long
        val previousTimer: Job?
        synchronized(lock) {
            if (closed) return null
            gen = generation
            seq = (latestSeq[key] ?: 0L) + 1L
            latestSeq[key] = seq
            previousTimer = pendingByKey.remove(key)?.timerJob
        }
        previousTimer?.cancel()
        val job = scope.launch {
            clearIfCurrent(key = key, gen = gen, seq = seq)
        }
        trackActiveJob(key, seq, job)
        return job
    }

    /** Cancels pending debounced writes without scheduling an async clear (used by sync saves). */
    fun discardWithoutClear(key: UUID) {
        val previousTimer: Job?
        synchronized(lock) {
            if (closed) return
            latestSeq[key] = (latestSeq[key] ?: 0L) + 1L
            previousTimer = pendingByKey.remove(key)?.timerJob
        }
        previousTimer?.cancel()
    }

    /**
     * Serializes a synchronous draft write against any in-flight debounced write or async clear so
     * an older write on [ioDispatcher] cannot overwrite the newer synchronous value. Returns `true`
     * if [block] ran, `false` if the debouncer was already closed.
     */
    fun writeSynchronously(key: UUID, block: () -> Unit): Boolean {
        val previousTimer: Job?
        synchronized(sqliteWriteLock) {
            synchronized(lock) {
                if (closed) return false
                latestSeq[key] = (latestSeq[key] ?: 0L) + 1L
                previousTimer = pendingByKey.remove(key)?.timerJob
            }
            block()
        }
        previousTimer?.cancel()
        return true
    }

    /**
     * Runs [write] under [persistMutex] and [sqliteWriteLock] on [ioDispatcher] without discarding
     * the pending draft beforehand. If [write] throws, the pending draft and timer stay intact. If
     * [write] commits and no newer edit arrived, advances the key sequence and clears the overlay.
     */
    suspend fun runSerializedWriteAndClearIfUnchanged(
        key: UUID,
        expectedText: String?,
        write: (clearDraftInTransaction: Boolean) -> Unit,
    ): Boolean = persistMutex.withLock {
        withContext(ioDispatcher) {
            val previousTimer: Job?
            val clearDraft: Boolean
            synchronized(sqliteWriteLock) {
                val seqAtStart: Long
                synchronized(lock) {
                    if (closed) return@withContext false
                    seqAtStart = latestSeq[key] ?: 0L
                    val current = pendingByKey[key]
                    clearDraft =
                        expectedText == null || current == null || current.text == expectedText
                }
                write(clearDraft)
                previousTimer =
                    if (clearDraft) {
                        synchronized(lock) {
                            if (!closed && (latestSeq[key] ?: 0L) == seqAtStart) {
                                latestSeq[key] = seqAtStart + 1L
                                pendingByKey.remove(key)?.timerJob
                            } else {
                                null
                            }
                        }
                    } else {
                        null
                    }
            }
            previousTimer?.cancel()
            clearDraft
        }
    }

    fun invalidateAndReset() {
        val toCancel = ArrayList<Job>()
        synchronized(lock) {
            generation++
            for (entry in pendingByKey.values) {
                entry.timerJob?.let(toCancel::add)
            }
            pendingByKey.clear()
            toCancel.addAll(activeJobs.values)
            activeJobs.clear()
            latestSeq.clear()
        }
        toCancel.forEach { it.cancel() }
    }

    fun close() {
        val toCancel = ArrayList<Job>()
        synchronized(lock) {
            if (closed) return
            closed = true
            generation++
            for (entry in pendingByKey.values) {
                entry.timerJob?.let(toCancel::add)
            }
            pendingByKey.clear()
            toCancel.addAll(activeJobs.values)
            activeJobs.clear()
            latestSeq.clear()
        }
        toCancel.forEach { it.cancel() }
    }

    private fun isCurrent(key: UUID, gen: Long, seq: Long): Boolean =
        synchronized(lock) {
            !closed && gen == generation && latestSeq[key] == seq
        }

    private fun trackActiveJob(key: UUID, seq: Long, job: Job) {
        synchronized(lock) {
            if (!closed && latestSeq[key] == seq) {
                activeJobs[key] = job
            }
        }
        job.invokeOnCompletion {
            synchronized(lock) {
                if (activeJobs[key] === job) activeJobs.remove(key)
            }
        }
    }

    private suspend fun writeIfCurrent(key: UUID, text: String, gen: Long, seq: Long) {
        if (!isCurrent(key, gen, seq)) return
        var failure: Exception? = null
        try {
            persistMutex.withLock {
                if (!isCurrent(key, gen, seq)) return
                withContext(ioDispatcher) {
                    synchronized(sqliteWriteLock) {
                        if (isCurrent(key, gen, seq)) {
                            persist(key, text)
                        }
                    }
                }
                synchronized(lock) {
                    if (!closed && gen == generation && latestSeq[key] == seq) {
                        pendingByKey.remove(key)
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            failure = error
        }
        if (failure != null && isCurrent(key, gen, seq)) {
            onError?.invoke(key, failure)
        }
    }

    private suspend fun clearIfCurrent(key: UUID, gen: Long, seq: Long) {
        if (!isCurrent(key, gen, seq)) return
        var failure: Exception? = null
        try {
            persistMutex.withLock {
                if (!isCurrent(key, gen, seq)) return
                withContext(ioDispatcher) {
                    synchronized(sqliteWriteLock) {
                        if (isCurrent(key, gen, seq)) {
                            clearOnDiscard(key)
                        }
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            failure = error
        }
        if (failure != null && isCurrent(key, gen, seq)) {
            onError?.invoke(key, failure)
        }
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 250L
    }
}
