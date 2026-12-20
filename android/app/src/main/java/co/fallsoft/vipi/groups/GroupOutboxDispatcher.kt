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
