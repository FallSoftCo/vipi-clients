package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.readings.FullMessageReadingStatus
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Owns single-flight background replay and durable catch-up warming queues for one
 * [ConversationTranslation] instance. Visible/foreground requests preempt both queues.
 */
internal class ConversationTranslationQueues(
    private val lock: Any,
    private val scope: CoroutineScope,
    private val uiState: ConversationTranslationUiState,
    private val isClosed: () -> Boolean,
    private val hasForegroundRequests: () -> Boolean,
    private val resolveBackground: suspend (String, String) -> Unit,
) {
    private val durablePending = linkedMapOf<String, () -> String?>()
    private var durableJob: Job? = null
    private var durableGeneration = 0L
    private var durableInFlight: String? = null

    private var replayJob: Job? = null
    private var replayRevision = 0L
    private var replayGeneration = 0L
    private var replaySource: (() -> Sequence<ConversationTranslation.SavedMessage>)? = null

    val durableActive: Boolean
        get() =
            synchronized(lock) { durableJob?.let { !it.isCompleted && !it.isCancelled } == true }

    val pendingDurableCount: Int
        get() = synchronized(lock) { durablePending.size }

    val replayActive: Boolean
        get() = synchronized(lock) { replayJob?.let { !it.isCompleted && !it.isCancelled } == true }

    fun replaySaved(source: () -> Sequence<ConversationTranslation.SavedMessage>) {
        var syncNow = false
        val job =
            synchronized(lock) {
                if (isClosed()) return
                replaySource = source
                replayRevision++
                uiState.setReplayFailureLocked(null)
                syncNow = uiState.scheduleSyncLocked()
                if (replayJob?.let { !it.isCompleted && !it.isCancelled } == true) null
                else {
                    val generation = ++replayGeneration
                    scope
                        .launch(start = CoroutineStart.LAZY) { runReplayLoop(generation) }
                        .also { replayJob = it }
                }
            }
        if (syncNow) uiState.applyPendingUiUpdates()
        job?.start()
    }

    fun enqueueStored(id: String, load: () -> String?) {
        val job =
            synchronized(lock) {
                if (isClosed() || id == durableInFlight || id in durablePending) return
                durablePending[id] = load
                if (durableJob?.let { !it.isCompleted && !it.isCancelled } == true) return
                val generation = ++durableGeneration
                scope
                    .launch(start = CoroutineStart.LAZY) { runDurableCatchUpLoop(generation) }
                    .also { durableJob = it }
            }
        job.start()
    }

    fun forgetLocked(removedIds: Set<String>) {
        for (id in removedIds) {
            durablePending.remove(id)
        }
        if (durableInFlight in removedIds) durableGeneration++
    }

    fun clearLocked() {
        replaySource = null
        durablePending.clear()
        durableInFlight = null
        durableGeneration++
    }

    private suspend fun runReplayLoop(generation: Long) {
        try {
            while (true) {
                val (revision, input) =
                    synchronized(lock) { replayRevision to requireNotNull(replaySource) }
                val iterator = input().iterator()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (synchronized(lock) { revision != replayRevision }) break
                    if (!iterator.hasNext()) break
                    val message = iterator.next()
                    while (hasForegroundRequests()) delay(10)
                    try {
                        resolveBackground(message.id, message.text)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        /* Visible request exposes its own failure/retry state. */
                    }
                    yield()
                }
                val finished =
                    synchronized(lock) {
                        if (revision == replayRevision) {
                            replayJob = null
                            true
                        } else false
                    }
                if (finished) return
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val recorded =
                synchronized(lock) {
                    if (!isClosed()) {
                        uiState.setReplayFailureLocked(failure.javaClass.simpleName)
                        true
                    } else false
                }
            if (recorded) uiState.flushOnMain()
        } finally {
            synchronized(lock) { if (generation == replayGeneration) replayJob = null }
        }
    }

    private suspend fun runDurableCatchUpLoop(generation: Long) {
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                while (hasForegroundRequests()) delay(10)
                val next =
                    synchronized(lock) {
                        durablePending.entries.firstOrNull()?.let { (id, loader) ->
                            durablePending.remove(id)
                            durableInFlight = id
                            id to loader
                        }
                            ?: run {
                                durableJob = null
                                null
                            }
                    } ?: break
                try {
                    val text = withContext(Dispatchers.IO) { next.second() }
                    if (text != null) resolveBackground(next.first, text)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    /* Existing visible state exposes retry; no auto replay. */
                } finally {
                    synchronized(lock) {
                        if (generation == durableGeneration) durableInFlight = null
                    }
                }
                yield()
            }
        } finally {
            synchronized(lock) {
                if (generation == durableGeneration) {
                    durableJob = null
                    durableInFlight = null
                }
            }
        }
    }
}

internal class QuotaPausedTaskException : IllegalStateException("Immersion paused by quota")

/**
 * Execution body for one single-flight [ConversationTranslation] task. Never holds
 * [ConversationTranslation.lock] across disk I/O and publishes Compose state exclusively on Main.
 */
internal suspend fun ConversationTranslation.executeTranslationTask(
    id: String,
    text: String,
    key: String,
    retry: Boolean,
    resident: FullMessageTranslation?,
    inputOverride: String?,
): FullMessageTranslation {
    var needsQuotaRelease = false
    try {
        val gate = preflightQuotaForTask(id, text, key, retry, resident, inputOverride)
        if (gate == ConversationTranslation.QuotaTaskGate.PAUSED) {
            uiState.flushOnMain()
            throw QuotaPausedTaskException()
        }
        needsQuotaRelease = gate == ConversationTranslation.QuotaTaskGate.NEEDS_COMMIT
        if (resident == null) {
            publish(key, MessageTranslationState(MessageTranslationPhase.PREPARING))
        }
        var committedEarlyInPipeline = false
        val translated =
            if (mode == ImmersionMode.FULL_MESSAGES) {
                resolveFullMessage(text, key, resident, inputOverride)
            } else {
                val planKey =
                    withContext(Dispatchers.IO) {
                        vocabulary.planKey(id, text, source, target, inputOverride)
                    }
                resolveIncrementalMessage(
                    id = id,
                    text = text,
                    key = key,
                    planKey = planKey,
                    resident = resident,
                    inputOverride = inputOverride,
                    onBeforePersist =
                        if (gate == ConversationTranslation.QuotaTaskGate.NEEDS_COMMIT) {
                            { candidate ->
                                committedEarlyInPipeline = true
                                needsQuotaRelease = false
                                commitQuotaAfterTranslation(id, text, key, candidate)
                            }
                        } else null,
                )
            }
        val retryReading = retry && translated.readingStatus == FullMessageReadingStatus.UNAVAILABLE
        val value =
            if (
                translated.readingPolicy == readingPolicy &&
                    translated.readingStatus != null &&
                    !retryReading
            ) {
                translated
            } else if (translated.words != null) {
                refreshWordReading(translated)
            } else {
                val current = safeReading(translated.practiceText)
                translated.copy(
                    practiceReading = current.text,
                    readingPolicy = readingPolicy,
                    readingStatus = current.status,
                    readingFailure = current.failure,
                )
            }
        currentCoroutineContext().ensureActive()
        if (synchronized(lock) { closed }) {
            throw CancellationException("Translation owner closed")
        }
        if (
            gate == ConversationTranslation.QuotaTaskGate.NEEDS_COMMIT && !committedEarlyInPipeline
        ) {
            needsQuotaRelease = false
            if (!commitQuotaAfterTranslation(id, text, key, value)) {
                uiState.flushOnMain()
                throw QuotaPausedTaskException()
            }
        }
        if (resident == null || resident != value) {
            withContext(Dispatchers.IO) { store?.write(key, value, messageId = id) }
        }
        currentCoroutineContext().ensureActive()
        completeTaskSuccess(key, value)
        uiState.flushOnMain()
        return value
    } catch (paused: QuotaPausedTaskException) {
        throw paused
    } catch (timeout: TimeoutCancellationException) {
        val failure = IOException("Local translation timed out", timeout)
        recordQuotaTranslationFailure(id)
        recordTaskFailure(key, failure.javaClass.simpleName)
        uiState.flushOnMain()
        throw failure
    } catch (error: Exception) {
        if (error !is CancellationException) {
            recordQuotaTranslationFailure(id)
            recordTaskFailure(key, error.javaClass.simpleName)
            uiState.flushOnMain()
        }
        throw error
    } finally {
        if (needsQuotaRelease) {
            quota?.releaseCountableReservation(id)
        }
        finishTask(key)
        uiState.flushOnMain()
    }
}
