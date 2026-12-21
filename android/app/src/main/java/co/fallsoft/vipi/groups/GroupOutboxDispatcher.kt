package co.fallsoft.vipi.groups

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Dedicated FIFO outbox delivery coordinator for [GroupsSession].
 *
 * Keeps group message Send, Retry, and TabSplit completely decoupled from global
 * `GroupsSession.busy` / `operationMutex` so background roster refreshes or slow SKDM fanouts never
 * lock out the composer or Retry buttons. Preserves strict FIFO send ordering across queued
 * outgoing messages and deduplicates concurrent retry taps for the same message ID.
 */
internal class GroupOutboxDispatcher(private val scope: CoroutineScope) {
    private val lock = Any()
    private val fifoMutex = Mutex()
    private val inFlightIds = HashSet<UUID>()
    private var closed = false
    private val queuedJobs = ArrayList<Job>()

    fun isClosed(): Boolean = synchronized(lock) { closed }

    fun enqueue(
        messageId: UUID,
        onError: ((Exception) -> Unit)? = null,
        task: suspend () -> Unit,
    ): Job? {
        synchronized(lock) {
            if (closed || !inFlightIds.add(messageId)) return null
        }
        val job = scope.launch {
            try {
                fifoMutex.withLock {
                    if (isClosed()) return@withLock
                    task()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                onError?.invoke(error)
            } finally {
                synchronized(lock) { inFlightIds.remove(messageId) }
            }
        }
        synchronized(lock) {
            if (closed) {
                job.cancel()
            } else {
                queuedJobs.add(job)
            }
        }
        job.invokeOnCompletion {
            synchronized(lock) { queuedJobs.remove(job) }
        }
        return job
    }

    suspend fun <T> runExclusive(messageId: UUID, task: suspend () -> T): T? {
        synchronized(lock) {
            if (closed || !inFlightIds.add(messageId)) return null
        }
        return try {
            fifoMutex.withLock {
                if (isClosed()) null else task()
            }
        } finally {
            synchronized(lock) { inFlightIds.remove(messageId) }
        }
    }

    fun close() {
        val toCancel: List<Job>
        synchronized(lock) {
            if (closed) return
            closed = true
            inFlightIds.clear()
            toCancel = queuedJobs.toList()
            queuedJobs.clear()
        }
        toCancel.forEach { it.cancel() }
    }
}

/**
 * Single-flight per-group coalescer for `group_changed` WebSocket bursts. Merges queued events to
 * `(maxSeq, maxEpoch)`, never wedges `running` on error, and never retries a failed pass in an
 * unbounded loop.
 */
internal class GroupChangedCoalescer {
    private val lock = Any()
    private val running = mutableSetOf<UUID>()
    private val pending = mutableMapOf<UUID, Pair<Long, Int>>()

    suspend fun dispatch(
        groupId: UUID,
        seq: Long,
        epoch: Int,
        isClosed: () -> Boolean,
        onError: ((Exception) -> Unit)? = null,
        runPass: suspend (UUID, Long, Int) -> Unit,
    ) {
        val acquired =
            synchronized(lock) {
                if (groupId in running) {
                    val existing = pending[groupId]
                    pending[groupId] =
                        if (existing == null) seq to epoch
                        else maxOf(existing.first, seq) to maxOf(existing.second, epoch)
                    false
                } else {
                    running += groupId
                    true
                }
            }
        if (!acquired) return
        var targetSeq = seq
        var targetEpoch = epoch
        var firstFailure: Exception? = null
        try {
            while (!isClosed()) {
                try {
                    runPass(groupId, targetSeq, targetEpoch)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    if (firstFailure == null) firstFailure = error
                    // Do not loop infinitely on failure; drain at most one newer coalesced event.
                    val queued = synchronized(lock) { pending.remove(groupId) }
                    if (queued == null || isClosed()) break
                    targetSeq = queued.first
                    targetEpoch = queued.second
                    continue
                }
                val next =
                    synchronized(lock) {
                        val queued = pending.remove(groupId)
                        if (queued != null && !isClosed()) queued
                        else {
                            running.remove(groupId)
                            null
                        }
                    } ?: break
                targetSeq = next.first
                targetEpoch = next.second
            }
        } finally {
            synchronized(lock) { running.remove(groupId) }
        }
        firstFailure?.let { error -> reportCoalescerError(error, onError) }
    }

    private fun reportCoalescerError(error: Exception, onError: ((Exception) -> Unit)?) {
        if (onError != null) {
            onError(error)
        } else {
            runCatching { android.util.Log.w("GroupChangedCoalescer", error.javaClass.simpleName) }
        }
    }

    fun clear() {
        synchronized(lock) {
            running.clear()
            pending.clear()
        }
    }
}
