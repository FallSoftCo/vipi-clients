package co.fallsoft.vipi.immersion

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import co.fallsoft.vipi.readings.FullMessageReadings
import com.google.mlkit.nl.translate.TranslateLanguage
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

/**
 * Session-owned single-flight local translation owner for one `(source, target, mode)` triple.
 * Threading: shared maps and bounded LRU cache synchronize under [lock]; local ML Kit execution
 * serializes under [modelExecution] on `Dispatchers.Default`, and encrypted store I/O runs on
 * `Dispatchers.IO`. Closing cancels all in-flight tasks without mutating authenticated message
 * records.
 */
internal class ConversationTranslation(
    context: Context,
    val source: String,
    val target: String,
    internal val store: FullMessageTranslationStore? = null,
    internal val translator: LanguageTranslation =
        HybridLocalTranslation(context.applicationContext),
    internal val language: MessageTranslationLanguage = NativeMessageTranslationLanguage(),
    internal val reading: suspend (String, String) -> FullMessageReading = { text, code ->
        FullMessageReadings.read(context.applicationContext, text, code)
    },
    private val cacheByteLimit: Long = 8L * 1024 * 1024,
    val mode: ImmersionMode = ImmersionMode.NEW_WORD,
    internal val romanizedNormalizer: RomanizedNormalizer? =
        RomanizedNormalizer.shared(context.applicationContext),
) : AutoCloseable {
    internal val lock = Any()
    internal val readingPolicy = FullMessageReadings.policy(target)
    internal val vocabulary = store?.vocabulary() ?: IntroducedWords(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    internal val modelExecution = Mutex()
    private val durablePending = linkedMapOf<String, () -> String?>()
    private var durableJob: Job? = null
    private var durableGeneration = 0L
    private var durableInFlight: String? = null
    internal val durableActive: Boolean
        get() =
            synchronized(lock) { durableJob?.let { !it.isCompleted && !it.isCancelled } == true }

    internal val pendingDurableCount: Int
        get() = synchronized(lock) { durablePending.size }

    internal val activeTaskCount: Int
        get() = synchronized(lock) { tasks.size }

    private val tasks = mutableMapOf<String, Deferred<FullMessageTranslation>>()
    private val completed = linkedMapOf<String, FullMessageTranslation>()
    private val inputLanguageOverrides = mutableMapOf<String, String?>()
    private var completedBytes = 0L

    private fun retainedBytes(value: FullMessageTranslation): Long =
        256L +
            2L *
                (value.original.length.toLong() +
                    value.practiceText.length +
                    value.meaningText.length +
                    (value.practiceReading?.length ?: 0) +
                    (value.readingPolicy?.length ?: 0) +
                    (value.readingStatus?.name?.length ?: 0) +
                    (value.readingFailure?.name?.length ?: 0) +
                    value.inputLanguage.length +
                    value.practiceLanguage.length +
                    value.meaningLanguage.length) +
            (value.words?.sumOf {
                96L + 2L * (it.source.length + it.target.length + (it.reading?.length ?: 0))
            } ?: 0L)

    val cachedBytes: Long
        get() = synchronized(lock) { completedBytes }

    val states = mutableStateMapOf<String, MessageTranslationState>()
    internal var closed = false
    private val stateOrder = linkedSetOf<String>()
    private val visible = mutableMapOf<String, Int>()
    private val foreground = mutableMapOf<String, Int>()
    private var replayJob: Job? = null
    private var replayRevision = 0L
    private var replayGeneration = 0L
    private var replaySource: (() -> Sequence<SavedMessage>)? = null

    data class SavedMessage(val id: String, val text: String)

    val replayActive: Boolean
        get() = synchronized(lock) { replayJob?.let { !it.isCompleted && !it.isCancelled } == true }

    var replayFailure by mutableStateOf<String?>(null)
        private set

    private fun observed(key: String) = (visible[key] ?: 0) > 0 || (foreground[key] ?: 0) > 0

    private fun trimStates() {
        // READY values outside the128-entry cache survive only while actually
        // observed. Failure metadata stays bounded separately and contains no
        // translated paragraph; a visible failed row keeps its retry state.
        for (key in
            stateOrder.filter {
                !observed(it) && it !in tasks && it !in completed && states[it]?.value != null
            }) {
            states.remove(key)
            stateOrder.remove(key)
        }
        val failures = stateOrder.filter {
            !observed(it) && it !in tasks && states[it]?.phase == MessageTranslationPhase.FAILED
        }
        for (key in failures.take((failures.size - 128).coerceAtLeast(0))) {
            states.remove(key)
            stateOrder.remove(key)
        }
    }

    private fun recordState(key: String, state: MessageTranslationState) {
        states[key] = state
        stateOrder.remove(key)
        stateOrder.add(key)
    }

    internal fun publish(key: String, state: MessageTranslationState) =
        synchronized(lock) {
            if (!closed && (observed(key) || states.containsKey(key))) recordState(key, state)
        }

    fun retain(id: String, text: String) =
        synchronized(lock) {
            val key = key(id, text)
            if (closed) return@synchronized
            visible[key] = (visible[key] ?: 0) + 1
            completed[key]?.let {
                recordState(key, MessageTranslationState(MessageTranslationPhase.READY, it))
            }
        }

    fun release(id: String, text: String) =
        synchronized(lock) {
            val key = key(id, text)
            if ((visible[key] ?: 0) <= 1) visible.remove(key)
            else visible[key] = visible.getValue(key) - 1
            trimStates()
        }

    /**
     * Disk-backed warming: one old record in flight, no eager per-history coroutine queue.
     * Visible/live requests preempt the next old record. A restarted scan replaces its iterator
     * after the current record finishes.
     */
    fun replaySaved(source: () -> Sequence<SavedMessage>) {
        val job =
            synchronized(lock) {
                if (closed) return
                replaySource = source
                replayRevision++
                replayFailure = null
                if (replayJob?.let { !it.isCompleted && !it.isCancelled } == true) return
                val generation = ++replayGeneration
                scope
                    .launch(start = CoroutineStart.LAZY) {
                        try {
                            while (true) {
                                val (revision, input) =
                                    synchronized(lock) {
                                        replayRevision to requireNotNull(replaySource)
                                    }
                                val iterator = input().iterator()
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    if (synchronized(lock) { revision != replayRevision }) break
                                    if (!iterator.hasNext()) break
                                    val message = iterator.next()
                                    while (synchronized(lock) { foreground.isNotEmpty() }) delay(10)
                                    try {
                                        resolveObserved(
                                            message.id,
                                            message.text,
                                            retry = false,
                                            foregroundRequest = false,
                                        )
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        /* A visible request exposes its own failure/retry state. */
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
                                if (finished) return@launch
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            synchronized(lock) {
                                if (!closed) replayFailure = failure.javaClass.simpleName
                            }
                        } finally {
                            synchronized(lock) {
                                if (generation == replayGeneration) replayJob = null
                            }
                        }
                    }
                    .also { replayJob = it }
            }
        job.start()
    }

    var preparationFailed by mutableStateOf(false)
        internal set

    var modelRevision by mutableStateOf(0)
        private set

    var missingInputLanguages by mutableStateOf<Set<String>>(emptySet())
        internal set

    var overrideRevision by mutableStateOf(0)
        private set

    init {
        require(cacheByteLimit > 0)
        require(
            source != target &&
                source in TranslateLanguage.getAllLanguages() &&
                target in TranslateLanguage.getAllLanguages()
        )
        refreshAvailability()
    }

    private fun overrideKey(id: String, text: String) =
        FullMessageTranslation.overrideKey(id, text, source, target)

    fun inputLanguageOverride(id: String, text: String): String? {
        val oKey = overrideKey(id, text)
        synchronized(lock) {
            if (inputLanguageOverrides.containsKey(oKey)) return inputLanguageOverrides[oKey]
        }
        val persisted = store?.let {
            try {
                it.inputLanguage(oKey)?.takeIf { code -> code == source || code == target }
            } catch (_: Exception) {
                null
            }
        }
        synchronized(lock) {
            if (!inputLanguageOverrides.containsKey(oKey)) {
                inputLanguageOverrides[oKey] = persisted
            }
            return inputLanguageOverrides[oKey]
        }
    }

    fun key(id: String, text: String) =
        FullMessageTranslation.key(id, text, source, target, mode, inputLanguageOverride(id, text))

    fun toggleInputLanguage(id: String, text: String) {
        val currentOverride = inputLanguageOverride(id, text)
        val currentKey = key(id, text)
        val next =
            synchronized(lock) {
                if (closed) return
                val existing = completed[currentKey] ?: states[currentKey]?.value
                val current = currentOverride ?: existing?.inputLanguage ?: source
                if (current == source) target else source
            }
        selectInputLanguage(next, id, text)
    }

    fun selectInputLanguage(language: String?, id: String, text: String) {
        require(language == null || language == source || language == target)
        val oKey = overrideKey(id, text)
        val oldKey = key(id, text)
        synchronized(lock) {
            if (closed) return
            inputLanguageOverrides[oKey] = language
            tasks.remove(oldKey)?.cancel()
            overrideRevision++
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store?.saveInputLanguage(oKey, language) }
                resolve(id, text)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                /* State records the visible failure. */
            }
        }
    }

    fun state(id: String, text: String): MessageTranslationState? {
        @Suppress("UNUSED_VARIABLE") val revision = overrideRevision
        val key = key(id, text)
        val state = states[key]
        if (state?.value != null) return state
        // A canceled/disposed observer does not cancel the account-owned model
        // task. Its genuine cached completion remains observable without adding
        // every replayed paragraph to Compose state.
        return synchronized(lock) {
            completed[key]?.let { MessageTranslationState(MessageTranslationPhase.READY, it) }
        } ?: state
    }

    fun onModelsDownloaded() {
        synchronized(lock) {
            if (closed) return
            val staleFailures =
                states.entries
                    .filter { it.value.phase == MessageTranslationPhase.FAILED }
                    .map { it.key }
            staleFailures.forEach { states.remove(it) }
        }
        preparationFailed = false
        missingInputLanguages = emptySet()
        modelRevision++
    }

    fun refreshAvailability() {
        scope.launch {
            try {
                val ready = withTimeout(8_000) { translator.isReady(source, target) }
                if (ready) {
                    onModelsDownloaded()
                } else {
                    preparationFailed = true
                }
            } catch (_: TimeoutCancellationException) {
                preparationFailed = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                preparationFailed = true
            }
        }
    }

    /**
     * Catch-up retains opaque committed IDs and weak journal loaders, never one text-bearing
     * coroutine per inbox item. At most one durable record is loaded here; visible/manual requests
     * run before the next queued record.
     */
    fun enqueueStored(id: String, load: () -> String?) {
        val job =
            synchronized(lock) {
                if (closed || id == durableInFlight || id in durablePending) return
                durablePending[id] = load
                if (durableJob?.let { !it.isCompleted && !it.isCancelled } == true) return
                val generation = ++durableGeneration
                scope
                    .launch(start = CoroutineStart.LAZY) {
                        try {
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                while (synchronized(lock) { foreground.isNotEmpty() }) delay(10)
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
                                    if (text != null)
                                        resolveObserved(
                                            next.first,
                                            text,
                                            retry = false,
                                            foregroundRequest = false,
                                        )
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
                    .also { durableJob = it }
            }
        job.start()
    }

    fun enqueue(id: String, text: String, retry: Boolean = false) {
        scope.launch {
            try {
                resolve(id, text, retry)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                /* State records the visible failure. */
            }
        }
    }

    suspend fun resolve(id: String, text: String, retry: Boolean = false): FullMessageTranslation =
        resolveObserved(id, text, retry, foregroundRequest = true)

    private suspend fun resolveObserved(
        id: String,
        text: String,
        retry: Boolean,
        foregroundRequest: Boolean,
    ): FullMessageTranslation {
        val key = key(id, text)
        if (foregroundRequest) synchronized(lock) { foreground[key] = (foreground[key] ?: 0) + 1 }
        try {
            return resolveTask(id, text, retry)
        } finally {
            if (foregroundRequest)
                synchronized(lock) {
                    if ((foreground[key] ?: 0) <= 1) foreground.remove(key)
                    else foreground[key] = foreground.getValue(key) - 1
                    trimStates()
                }
        }
    }

    private suspend fun resolveTask(
        id: String,
        text: String,
        retry: Boolean,
    ): FullMessageTranslation {
        val inputOverride = inputLanguageOverride(id, text)
        val key = FullMessageTranslation.key(id, text, source, target, mode, inputOverride)
        val planKey = vocabulary.planKey(id, text, source, target, inputOverride)
        val task =
            synchronized(lock) {
                if (closed) throw CancellationException("Translation owner closed")
                val resident = completed[key] ?: states[key]?.value
                resident?.let {
                    if (!(retry && it.readingStatus == FullMessageReadingStatus.UNAVAILABLE)) {
                        if (observed(key))
                            recordState(
                                key,
                                MessageTranslationState(MessageTranslationPhase.READY, it),
                            )
                        return it
                    }
                }
                tasks[key]
                    ?: run {
                        if (!retry && states[key]?.phase == MessageTranslationPhase.FAILED)
                            throw IllegalStateException("Explicit retry required")
                        scope
                            .async(start = CoroutineStart.LAZY) {
                                try {
                                    if (resident == null)
                                        publish(
                                            key,
                                            MessageTranslationState(
                                                MessageTranslationPhase.PREPARING
                                            ),
                                        )
                                    // This is derived cache, never authenticated source.
                                    // A damaged/old entry is replaced by fresh model output;
                                    // retry must not loop forever on the same bad cache row.
                                    val translated =
                                        if (mode == ImmersionMode.FULL_MESSAGES)
                                            resolveFullMessage(text, key, resident, inputOverride)
                                        else
                                            resolveIncrementalMessage(
                                                id,
                                                text,
                                                key,
                                                planKey,
                                                resident,
                                                inputOverride,
                                            )
                                    // Old translation output remains valid when a reading
                                    // producer changes. Regenerate only this derived face,
                                    // never the authenticated source or model translation.
                                    val retryReading =
                                        retry &&
                                            translated.readingStatus ==
                                                FullMessageReadingStatus.UNAVAILABLE
                                    val value =
                                        if (
                                            translated.readingPolicy == readingPolicy &&
                                                translated.readingStatus != null &&
                                                !retryReading
                                        )
                                            translated
                                        else {
                                            if (translated.words != null)
                                                refreshWordReading(translated)
                                            else {
                                                val current = safeReading(translated.practiceText)
                                                translated.copy(
                                                    practiceReading = current.text,
                                                    readingPolicy = readingPolicy,
                                                    readingStatus = current.status,
                                                    readingFailure = current.failure,
                                                )
                                            }
                                        }
                                    currentCoroutineContext().ensureActive()
                                    withContext(Dispatchers.IO) {
                                        synchronized(lock) {
                                            if (closed)
                                                throw CancellationException(
                                                    "Translation owner closed"
                                                )
                                            if (resident == null || resident != value)
                                                store?.write(key, value)
                                            completed.remove(key)?.let {
                                                completedBytes -= retainedBytes(it)
                                            }
                                            completed[key] = value
                                            completedBytes += retainedBytes(value)
                                            while (
                                                completed.size > 128 ||
                                                    completedBytes > cacheByteLimit
                                            ) {
                                                completed.remove(completed.keys.first())?.let {
                                                    completedBytes -= retainedBytes(it)
                                                }
                                            }
                                            if (observed(key) || states.containsKey(key))
                                                recordState(
                                                    key,
                                                    MessageTranslationState(
                                                        MessageTranslationPhase.READY,
                                                        value,
                                                    ),
                                                )
                                            trimStates()
                                        }
                                    }
                                    value
                                } catch (timeout: TimeoutCancellationException) {
                                    val failure =
                                        IOException("Local translation timed out", timeout)
                                    publish(
                                        key,
                                        MessageTranslationState(
                                            MessageTranslationPhase.FAILED,
                                            failure = failure.javaClass.simpleName,
                                        ),
                                    )
                                    throw failure
                                } catch (error: Exception) {
                                    if (error !is CancellationException)
                                        synchronized(lock) {
                                            publish(
                                                key,
                                                MessageTranslationState(
                                                    MessageTranslationPhase.FAILED,
                                                    failure = error.javaClass.simpleName,
                                                ),
                                            )
                                        }
                                    throw error
                                } finally {
                                    synchronized(lock) {
                                        tasks.remove(key)
                                        trimStates()
                                    }
                                }
                            }
                            .also { tasks[key] = it }
                    }
            }
        task.start()
        return task.await()
    }

    fun forgetMessages(removedTexts: Map<String, String>) {
        if (removedTexts.isEmpty()) return
        synchronized(lock) {
            if (closed) return
            val candidateKeys = linkedSetOf<String>()
            for ((id, text) in removedTexts) {
                durablePending.remove(id)
                inputLanguageOverrides.remove(overrideKey(id, text))
                for (inputOverride in listOf(null, source, target)) {
                    candidateKeys +=
                        FullMessageTranslation.key(id, text, source, target, mode, inputOverride)
                }
            }
            for (cacheKey in candidateKeys) {
                tasks.remove(cacheKey)?.cancel()
                completed.remove(cacheKey)?.let { completedBytes -= retainedBytes(it) }
                states.remove(cacheKey)
                stateOrder.remove(cacheKey)
                visible.remove(cacheKey)
                foreground.remove(cacheKey)
            }
            if (durableInFlight in removedTexts.keys) durableGeneration++
            overrideRevision++
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            tasks.clear()
            completed.clear()
            inputLanguageOverrides.clear()
            completedBytes = 0
            states.clear()
            stateOrder.clear()
            visible.clear()
            foreground.clear()
            replaySource = null
            durablePending.clear()
            durableInFlight = null
            durableGeneration++
        }
        scope.cancel()
        translator.close()
        language.close()
        vocabulary.close()
    }
}
