package co.fallsoft.vipi.immersion

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.quota.ImmersionQuotaPolicy
import co.fallsoft.vipi.quota.QuotaEvaluationOutcome
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import co.fallsoft.vipi.readings.FullMessageReadings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Session-owned single-flight local translation owner for one `(source, target, mode)` triple.
 * Threading: shared maps and bounded LRU cache synchronize briefly under [lock] (never across disk
 * I/O); local model execution serializes under [modelExecution] on `Dispatchers.Default`; encrypted
 * store I/O runs on `Dispatchers.IO`; Compose snapshot state publishes exclusively on
 * [mainDispatcher]. Closing cancels all in-flight tasks without mutating authenticated records.
 */
internal class ConversationTranslation(
    context: Context?,
    val source: String,
    val target: String,
    internal val store: FullMessageTranslationStore? = null,
    internal val translator: LanguageTranslation =
        HybridLocalTranslation(requireNotNull(context).applicationContext),
    internal val language: MessageTranslationLanguage = NativeMessageTranslationLanguage(),
    internal val reading: suspend (String, String) -> FullMessageReading = { text, code ->
        FullMessageReadings.read(requireNotNull(context).applicationContext, text, code)
    },
    private val cacheByteLimit: Long = 8L * 1024 * 1024,
    val mode: ImmersionMode = ImmersionMode.NEW_WORD,
    internal val romanizedNormalizer: RomanizedNormalizer? =
        RomanizedNormalizer.shared(requireNotNull(context).applicationContext),
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    internal val quota: ImmersionQuotaController? = null,
    internal val slangLookup: SlangPackLookupProvider? =
        SlangPackStore.defaultLookupProviderOrNull(context),
) : AutoCloseable {
    internal val lock = Any()
    internal val readingPolicy = FullMessageReadings.policy(target)
    internal val vocabulary = store?.vocabulary() ?: IntroducedWords(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    internal val modelExecution = Mutex()
    internal val uiState = ConversationTranslationUiState(lock, mainDispatcher)

    private val tasks = mutableMapOf<String, Deferred<FullMessageTranslation>>()
    private val completed = linkedMapOf<String, FullMessageTranslation>()
    internal val linkTitleCache = linkedMapOf<String, String>()
    private val stagedDraftTranslations =
        linkedMapOf<Pair<String, ImmersionMode>, FullMessageTranslation>()
    private val inputLanguageOverrides = mutableMapOf<String, String?>()
    private val hydratingOverrides = mutableSetOf<String>()
    private var completedBytes = 0L
    private val visibleByMessage = mutableMapOf<String, Int>()
    private val keyToOverrideKey = mutableMapOf<String, String>()
    private val foreground = mutableMapOf<String, Int>()
    private val pausedItems = linkedMapOf<String, Pair<String, String>>()
    private val quotaDrainListener: (List<String>) -> Unit = ::onQuotaBacklogDrained
    private val visiblePausedProvider: () -> List<String> = ::visiblePausedMessageIds
    internal var closed = false

    private val queues =
        ConversationTranslationQueues(
            lock = lock,
            scope = scope,
            uiState = uiState,
            isClosed = { closed },
            hasForegroundRequests = { synchronized(lock) { foreground.isNotEmpty() } },
            resolveBackground = { id, text ->
                resolveObserved(id, text, retry = false, foregroundRequest = false)
            },
        )

    data class SavedMessage(val id: String, val text: String)

    internal val durableActive: Boolean
        get() = queues.durableActive

    internal val pendingDurableCount: Int
        get() = queues.pendingDurableCount

    internal val activeTaskCount: Int
        get() = synchronized(lock) { tasks.size }

    val cachedBytes: Long
        get() = synchronized(lock) { completedBytes }

    val replayActive: Boolean
        get() = queues.replayActive

    val states
        get() = uiState.states

    val replayFailure: String?
        get() = uiState.replayFailure

    var downloadingModels by mutableStateOf(false)
        private set

    internal fun setDownloadingModels(active: Boolean) {
        downloadingModels = active
    }

    val preparationFailed: Boolean
        get() = uiState.preparationFailed

    val modelRevision: Int
        get() = uiState.modelRevision

    val missingInputLanguages: Set<String>
        get() = uiState.missingInputLanguages

    val overrideRevision: Int
        get() = uiState.overrideRevision

    init {
        require(cacheByteLimit > 0)
        require(source != target && source in translationCodes && target in translationCodes)
        quota?.addBacklogDrainListener(quotaDrainListener)
        quota?.addVisiblePausedItemsProvider(visiblePausedProvider)
        refreshAvailability()
    }

    internal fun visiblePausedMessageIds(): List<String> =
        synchronized(lock) {
            if (closed || pausedItems.isEmpty()) return emptyList()
            pausedItems.entries
                .filter { (_, pair) ->
                    val oKey = keyToOverrideKey[pair.first]
                    (oKey != null && (visibleByMessage[oKey] ?: 0) > 0) ||
                        (foreground[pair.first] ?: 0) > 0
                }
                .map { it.key }
        }

    internal fun messageQuotaEvent(id: String): ImmersionInteractionEvent =
        if (id.startsWith("group:")) ImmersionInteractionEvent.NEW_GROUP_V2_MESSAGE_IMMERSION
        else ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION

    internal fun recordQuotaPaused(id: String, text: String, key: String) {
        val syncNow =
            synchronized(lock) {
                if (closed) return
                pausedItems.remove(id)
                pausedItems[id] = key to text
                while (pausedItems.size > ImmersionQuotaPolicy.MAX_PAUSED_BACKLOG_ITEMS) {
                    pausedItems.remove(pausedItems.keys.first())
                }
                uiState.recordStateLocked(
                    key,
                    MessageTranslationState(MessageTranslationPhase.QUOTA_PAUSED),
                )
                uiState.scheduleSyncLocked()
            }
        if (syncNow) uiState.applyPendingUiUpdates()
    }

    internal fun onQuotaBacklogDrained(drainedIds: List<String>) {
        if (drainedIds.isEmpty()) return
        val toEnqueue = mutableListOf<Pair<String, String>>()
        val syncNow =
            synchronized(lock) {
                if (closed) return
                var removedAny = false
                for (id in drainedIds) {
                    val entry = pausedItems.remove(id) ?: continue
                    val (cacheKey, text) = entry
                    if (
                        uiState.shadowStateLocked(cacheKey)?.phase ==
                            MessageTranslationPhase.QUOTA_PAUSED
                    ) {
                        uiState.removeStateLocked(cacheKey)
                        removedAny = true
                    }
                    toEnqueue += id to text
                }
                if (removedAny) {
                    uiState.bumpOverrideRevisionLocked()
                    uiState.scheduleSyncLocked()
                } else false
            }
        if (syncNow) uiState.applyPendingUiUpdates()
        if (toEnqueue.isNotEmpty()) {
            scope.launch {
                for ((id, text) in toEnqueue) {
                    if (synchronized(lock) { closed }) break
                    try {
                        resolve(id, text, retry = true)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (error !is QuotaPausedTaskException) recordQuotaTranslationFailure(id)
                    }
                }
            }
        }
    }

    internal enum class QuotaTaskGate {
        EXEMPT,
        NEEDS_COMMIT,
        PAUSED,
    }

    internal suspend fun preflightQuotaForTask(
        id: String,
        text: String,
        key: String,
        retry: Boolean,
        resident: FullMessageTranslation?,
        inputOverride: String?,
    ): QuotaTaskGate {
        val controller = quota ?: return QuotaTaskGate.EXEMPT
        if (resident != null) {
            controller.recordExemptInteraction(ImmersionInteractionEvent.RERENDER_EXISTING, id)
            return QuotaTaskGate.EXEMPT
        }
        val vaultExempt = store?.let { vaultStore ->
            withContext(Dispatchers.IO) {
                when {
                    vaultStore.isImportedMessage(id) ->
                        ImmersionInteractionEvent.HISTORY_IMPORT_OR_SCROLL
                    vaultStore.read(key, mode) != null ->
                        ImmersionInteractionEvent.RERENDER_EXISTING
                    vaultStore.hasAnyImmersionRecord(id) ->
                        ImmersionInteractionEvent.SHALLOW_DEEP_TOGGLE_EXISTING
                    else -> null
                }
            }
        }
        if (vaultExempt != null) {
            controller.recordExemptInteraction(vaultExempt, id)
            return QuotaTaskGate.EXEMPT
        }
        if (inputOverride != target && !translator.isReady(source, target)) {
            controller.recordExemptInteraction(ImmersionInteractionEvent.MISSING_OFFLINE_MODEL, id)
            return QuotaTaskGate.NEEDS_COMMIT
        }
        val decision =
            controller.preflightCountableImmersion(
                itemId = id,
                event = messageQuotaEvent(id),
                isExplicitUserIntent = false,
                allowReopenPausedItem = retry,
            )
        return when (decision.outcome) {
            QuotaEvaluationOutcome.SILENT_PAUSE,
            QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT -> {
                recordQuotaPaused(id, text, key)
                QuotaTaskGate.PAUSED
            }
            QuotaEvaluationOutcome.ALLOW_AND_COUNT -> QuotaTaskGate.NEEDS_COMMIT
            else -> QuotaTaskGate.EXEMPT
        }
    }

    internal fun commitQuotaAfterTranslation(
        id: String,
        text: String,
        key: String,
        value: FullMessageTranslation,
    ): Boolean {
        val controller = quota ?: return true
        val noCharsImmersed =
            value.practiceText == value.original &&
                value.meaningText == value.original &&
                (value.practiceReading == null || value.practiceReading == value.original)
        if (
            (value.inputLanguage == target && value.practiceText == value.original) ||
                noCharsImmersed
        ) {
            controller.recordExemptInteraction(
                ImmersionInteractionEvent.ALREADY_IN_TARGET_LANGUAGE,
                id,
            )
            return true
        }
        val decision = controller.commitCountableImmersion(id, messageQuotaEvent(id))
        if (
            decision.outcome == QuotaEvaluationOutcome.SILENT_PAUSE ||
                decision.outcome == QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT
        ) {
            recordQuotaPaused(id, text, key)
            return false
        }
        return true
    }

    internal fun recordQuotaTranslationFailure(id: String) {
        val controller = quota ?: return
        val event =
            if (preparationFailed || missingInputLanguages.isNotEmpty())
                ImmersionInteractionEvent.MISSING_OFFLINE_MODEL
            else ImmersionInteractionEvent.TRANSLATION_FAILURE
        controller.recordExemptInteraction(event, id)
    }

    private fun observedLocked(key: String): Boolean {
        val oKey = keyToOverrideKey[key]
        return (oKey != null && (visibleByMessage[oKey] ?: 0) > 0) || (foreground[key] ?: 0) > 0
    }

    private fun trimStatesLocked() {
        val removed = uiState.trimStatesLocked(tasks.keys, completed.keys, ::observedLocked)
        for (key in removed) {
            if (key !in tasks && key !in completed && key !in foreground) {
                keyToOverrideKey.remove(key)
            }
        }
    }

    internal fun publish(key: String, state: MessageTranslationState) {
        val syncNow =
            synchronized(lock) {
                if (!closed && (observedLocked(key) || uiState.hasStateLocked(key))) {
                    uiState.recordStateLocked(key, state)
                    uiState.scheduleSyncLocked()
                } else {
                    false
                }
            }
        if (syncNow) uiState.applyPendingUiUpdates()
    }

    internal suspend fun recordMissingLanguages(input: String, out: String) {
        synchronized(lock) {
            if (closed) return
            uiState.addMissingInputLanguagesLocked(
                input,
                out,
                markPreparationFailed = (input == source),
            )
        }
        uiState.flushOnMain()
    }

    private fun cacheCompletedLocked(key: String, value: FullMessageTranslation) {
        completed.remove(key)?.let { completedBytes -= retainedTranslationBytes(it) }
        completed[key] = value
        completedBytes += retainedTranslationBytes(value)
        while (completed.size > 128 || completedBytes > cacheByteLimit) {
            val evictedKey = completed.keys.first()
            completed.remove(evictedKey)?.let { completedBytes -= retainedTranslationBytes(it) }
        }
    }

    internal fun completeTaskSuccess(key: String, value: FullMessageTranslation) {
        synchronized(lock) {
            if (closed) throw CancellationException("Translation owner closed")
            cacheCompletedLocked(key, value)
            if (observedLocked(key) || uiState.hasStateLocked(key)) {
                uiState.recordStateLocked(
                    key,
                    MessageTranslationState(MessageTranslationPhase.READY, value),
                )
            }
            trimStatesLocked()
        }
    }

    /**
     * Stages a live-composer preview translation by authentic draft text immediately prior to send
     * so background durable resolution picks it up without re-running local models.
     */
    fun stagePreparedTranslation(text: String, value: FullMessageTranslation) {
        require(
            value.original == text &&
                value.practiceLanguage == target &&
                value.meaningLanguage == source &&
                value.mode == mode
        )
        synchronized(lock) {
            if (closed) return
            val stageKey = text to mode
            stagedDraftTranslations.remove(stageKey)
            stagedDraftTranslations[stageKey] = value
            while (stagedDraftTranslations.size > 4) {
                stagedDraftTranslations.remove(stagedDraftTranslations.keys.first())
            }
        }
    }

    internal fun consumeStagedTranslation(text: String): FullMessageTranslation? =
        synchronized(lock) {
            if (closed) null else stagedDraftTranslations.remove(text to mode)
        }

    /**
     * Seeds the warm translation cache for a newly committed outgoing message so the timeline
     * renders its immersed state on frame 1 with zero post-send flicker.
     */
    fun seedPreparedTranslation(id: String, text: String, value: FullMessageTranslation) {
        require(
            value.original == text &&
                value.practiceLanguage == target &&
                value.meaningLanguage == source &&
                value.mode == mode
        )
        val oKey = overrideKey(id, text)
        val override = inputLanguageOverride(id, text)
        val key = FullMessageTranslation.key(id, text, source, target, mode, override)
        if (quota != null) {
            val allowed = commitQuotaAfterTranslation(id, text, key, value)
            if (!allowed) return
        }
        val syncNow =
            synchronized(lock) {
                if (closed) return
                stagedDraftTranslations.remove(text to mode)
                keyToOverrideKey[key] = oKey
                cacheCompletedLocked(key, value)
                uiState.recordStateLocked(
                    key,
                    MessageTranslationState(MessageTranslationPhase.READY, value),
                )
                uiState.scheduleSyncLocked()
            }
        if (syncNow) uiState.applyPendingUiUpdates()
        if (store != null) {
            scope.launch(Dispatchers.IO) {
                if (!synchronized(lock) { closed }) {
                    if (value.mode == ImmersionMode.FULL_MESSAGES) {
                        suspendRunCatching { store.write(key, value, messageId = id) }
                    } else {
                        suspendRunCatching { store.recordImmersedMarker(id) }
                    }
                    if (value.inputLanguage == target) {
                        suspendRunCatching {
                            vocabulary.recordProducedText(
                                sourceId = "msg:$id",
                                targetLanguage = target,
                                text = value.practiceText,
                            )
                        }
                    }
                }
            }
        } else if (value.inputLanguage == target) {
            vocabulary.recordProducedText(
                sourceId = "msg:$id",
                targetLanguage = target,
                text = value.practiceText,
            )
        }
    }

    internal fun recordProducedOutgoing(sourceId: String, text: String) {
        if (synchronized(lock) { closed } || text.isBlank()) return
        if (store != null) {
            scope.launch(Dispatchers.IO) {
                if (!synchronized(lock) { closed }) {
                    suspendRunCatching {
                        vocabulary.recordProducedText(
                            sourceId = sourceId,
                            targetLanguage = target,
                            text = text,
                        )
                    }
                }
            }
        } else {
            vocabulary.recordProducedText(sourceId = sourceId, targetLanguage = target, text = text)
        }
    }

    internal fun recordTaskFailure(key: String, failureName: String) {
        synchronized(lock) {
            if (!closed && (observedLocked(key) || uiState.hasStateLocked(key))) {
                uiState.recordStateLocked(
                    key,
                    MessageTranslationState(MessageTranslationPhase.FAILED, failure = failureName),
                )
            }
        }
    }

    internal fun finishTask(key: String) {
        synchronized(lock) {
            tasks.remove(key)
            trimStatesLocked()
        }
    }

    fun retain(id: String, text: String) {
        val oKey = overrideKey(id, text)
        val override = inputLanguageOverride(id, text)
        val key = FullMessageTranslation.key(id, text, source, target, mode, override)
        val syncNow =
            synchronized(lock) {
                if (closed) return
                visibleByMessage[oKey] = (visibleByMessage[oKey] ?: 0) + 1
                keyToOverrideKey[key] = oKey
                completed[key]?.let {
                    uiState.recordStateLocked(
                        key,
                        MessageTranslationState(MessageTranslationPhase.READY, it),
                    )
                    uiState.scheduleSyncLocked()
                } ?: false
            }
        if (syncNow) uiState.applyPendingUiUpdates()
    }

    fun release(id: String, text: String) {
        val oKey = overrideKey(id, text)
        val syncNow =
            synchronized(lock) {
                if ((visibleByMessage[oKey] ?: 0) <= 1) visibleByMessage.remove(oKey)
                else visibleByMessage[oKey] = visibleByMessage.getValue(oKey) - 1
                trimStatesLocked()
                uiState.scheduleSyncLocked()
            }
        if (syncNow) uiState.applyPendingUiUpdates()
    }

    /**
     * Disk-backed warming: one old record in flight, no eager per-history coroutine queue.
     * Visible/live requests preempt the next old record. A restarted scan replaces its iterator
     * after the current record finishes.
     */
    fun replaySaved(source: () -> Sequence<SavedMessage>) = queues.replaySaved(source)

    /**
     * Catch-up retains opaque committed IDs and weak journal loaders, never one text-bearing
     * coroutine per inbox item. At most one durable record is loaded here; visible/manual requests
     * run before the next queued record.
     */
    fun enqueueStored(id: String, load: () -> String?) = queues.enqueueStored(id, load)

    private fun overrideKey(id: String, text: String) =
        FullMessageTranslation.overrideKey(id, text, source, target)

    /**
     * Non-blocking override lookup safe for Main/Compose composition. Never performs synchronous
     * encrypted disk I/O: on a cache miss when [store] is present, kicks off asynchronous
     * `Dispatchers.IO` hydration and returns `null` until hydrated.
     */
    fun inputLanguageOverride(id: String, text: String): String? {
        val oKey = overrideKey(id, text)
        var shouldHydrate = false
        synchronized(lock) {
            if (inputLanguageOverrides.containsKey(oKey)) return inputLanguageOverrides[oKey]
            if (store != null && !closed && hydratingOverrides.add(oKey)) {
                shouldHydrate = true
            }
        }
        if (shouldHydrate) {
            scope.launch(Dispatchers.IO) { hydrateInputLanguageOverride(id, text, oKey) }
        }
        return null
    }

    private suspend fun hydrateInputLanguageOverride(id: String, text: String, oKey: String) {
        val persisted =
            try {
                store?.inputLanguage(oKey)?.takeIf { code -> code == source || code == target }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        val changed =
            synchronized(lock) {
                hydratingOverrides.remove(oKey)
                if (closed || inputLanguageOverrides.containsKey(oKey)) {
                    false
                } else {
                    inputLanguageOverrides[oKey] = persisted
                    if (persisted != null) {
                        val key =
                            FullMessageTranslation.key(id, text, source, target, mode, persisted)
                        keyToOverrideKey[key] = oKey
                        if ((visibleByMessage[oKey] ?: 0) > 0) {
                            completed[key]?.let {
                                uiState.recordStateLocked(
                                    key,
                                    MessageTranslationState(MessageTranslationPhase.READY, it),
                                )
                            }
                        }
                        uiState.bumpOverrideRevisionLocked()
                        true
                    } else false
                }
            }
        if (changed) uiState.flushOnMain()
    }

    private suspend fun resolveInputLanguageOverride(id: String, text: String): String? {
        val oKey = overrideKey(id, text)
        synchronized(lock) {
            if (inputLanguageOverrides.containsKey(oKey)) return inputLanguageOverrides[oKey]
        }
        val persisted = store?.let { vaultStore ->
            withContext(Dispatchers.IO) {
                try {
                    vaultStore.inputLanguage(oKey)?.takeIf { code ->
                        code == source || code == target
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        }
        var shouldFlush = false
        val resolved =
            synchronized(lock) {
                hydratingOverrides.remove(oKey)
                if (!inputLanguageOverrides.containsKey(oKey)) {
                    inputLanguageOverrides[oKey] = persisted
                    if (persisted != null && !closed) {
                        uiState.bumpOverrideRevisionLocked()
                        shouldFlush = true
                    }
                }
                inputLanguageOverrides[oKey]
            }
        if (shouldFlush) uiState.flushOnMain()
        return resolved
    }

    fun key(id: String, text: String) =
        FullMessageTranslation.key(id, text, source, target, mode, inputLanguageOverride(id, text))

    fun toggleInputLanguage(id: String, text: String) {
        val currentOverride = inputLanguageOverride(id, text)
        val currentKey = FullMessageTranslation.key(id, text, source, target, mode, currentOverride)
        val next =
            synchronized(lock) {
                if (closed) return
                val existing = completed[currentKey] ?: uiState.shadowStateLocked(currentKey)?.value
                val current = currentOverride ?: existing?.inputLanguage ?: source
                if (current == source) target else source
            }
        selectInputLanguage(next, id, text)
    }

    fun selectInputLanguage(language: String?, id: String, text: String) {
        require(language == null || language == source || language == target)
        val oKey = overrideKey(id, text)
        val oldKey = key(id, text)
        val newKey = FullMessageTranslation.key(id, text, source, target, mode, language)
        val syncNow =
            synchronized(lock) {
                if (closed) return
                inputLanguageOverrides[oKey] = language
                hydratingOverrides.remove(oKey)
                keyToOverrideKey[newKey] = oKey
                tasks.remove(oldKey)?.cancel()
                uiState.bumpOverrideRevisionLocked()
                uiState.scheduleSyncLocked()
            }
        if (syncNow) uiState.applyPendingUiUpdates()
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    store?.saveInputLanguage(oKey, language, messageId = id)
                }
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
        return synchronized(lock) {
            completed[key]?.let { MessageTranslationState(MessageTranslationPhase.READY, it) }
        } ?: state
    }

    fun onModelsDownloaded() {
        val syncNow =
            synchronized(lock) {
                if (closed) return
                uiState.removeFailedStatesLocked()
                uiState.markModelsDownloadedLocked()
                uiState.scheduleSyncLocked()
            }
        if (syncNow) uiState.applyPendingUiUpdates()
    }

    fun refreshAvailability() {
        scope.launch {
            try {
                val ready = withTimeout(8_000) { translator.isReady(source, target) }
                synchronized(lock) {
                    if (closed) return@launch
                    if (ready) {
                        uiState.removeFailedStatesLocked()
                        uiState.markModelsDownloadedLocked()
                    } else {
                        uiState.setPreparationFailedLocked(true)
                    }
                }
                uiState.flushOnMain()
            } catch (_: TimeoutCancellationException) {
                synchronized(lock) { if (!closed) uiState.setPreparationFailedLocked(true) }
                uiState.flushOnMain()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                synchronized(lock) { if (!closed) uiState.setPreparationFailedLocked(true) }
                uiState.flushOnMain()
            }
        }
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

    internal suspend fun resolveObserved(
        id: String,
        text: String,
        retry: Boolean,
        foregroundRequest: Boolean,
    ): FullMessageTranslation {
        val inputOverride = resolveInputLanguageOverride(id, text)
        val oKey = overrideKey(id, text)
        val key = FullMessageTranslation.key(id, text, source, target, mode, inputOverride)
        if (foregroundRequest) {
            synchronized(lock) {
                keyToOverrideKey[key] = oKey
                foreground[key] = (foreground[key] ?: 0) + 1
            }
        }
        try {
            return resolveTask(id, text, retry, inputOverride, oKey, key)
        } finally {
            if (foregroundRequest) {
                synchronized(lock) {
                    if ((foreground[key] ?: 0) <= 1) foreground.remove(key)
                    else foreground[key] = foreground.getValue(key) - 1
                    trimStatesLocked()
                }
                uiState.flushOnMain()
            }
        }
    }

    private suspend fun resolveTask(
        id: String,
        text: String,
        retry: Boolean,
        inputOverride: String?,
        oKey: String,
        key: String,
    ): FullMessageTranslation {
        var residentHit: FullMessageTranslation? = null
        var flushResident = false
        val task =
            synchronized(lock) {
                if (closed) throw CancellationException("Translation owner closed")
                keyToOverrideKey[key] = oKey
                val resident = completed[key] ?: uiState.shadowStateLocked(key)?.value
                resident?.let {
                    if (!(retry && it.readingStatus == FullMessageReadingStatus.UNAVAILABLE)) {
                        if (observedLocked(key)) {
                            uiState.recordStateLocked(
                                key,
                                MessageTranslationState(MessageTranslationPhase.READY, it),
                            )
                            flushResident = true
                        }
                        residentHit = it
                        return@synchronized null
                    }
                }
                val staged =
                    if (resident == null && inputOverride == null) {
                        stagedDraftTranslations.remove(text to mode)?.takeIf {
                            it.original == text &&
                                it.practiceLanguage == target &&
                                it.meaningLanguage == source &&
                                it.mode == mode
                        }
                    } else null
                if (staged != null) {
                    cacheCompletedLocked(key, staged)
                    if (observedLocked(key) || uiState.hasStateLocked(key)) {
                        uiState.recordStateLocked(
                            key,
                            MessageTranslationState(MessageTranslationPhase.READY, staged),
                        )
                        flushResident = true
                    }
                    residentHit = staged
                    return@synchronized null
                }
                tasks[key]
                    ?: run {
                        val currentPhase = uiState.shadowStateLocked(key)?.phase
                        if (!retry && currentPhase == MessageTranslationPhase.FAILED) {
                            throw IllegalStateException("Explicit retry required")
                        }
                        if (!retry && currentPhase == MessageTranslationPhase.QUOTA_PAUSED) {
                            throw QuotaPausedTaskException()
                        }
                        scope
                            .async(start = CoroutineStart.LAZY) {
                                executeTranslationTask(
                                    id,
                                    text,
                                    key,
                                    retry,
                                    resident,
                                    inputOverride,
                                )
                            }
                            .also { tasks[key] = it }
                    }
            }
        residentHit?.let {
            if (flushResident) uiState.flushOnMain()
            return it
        }
        val activeTask = requireNotNull(task)
        activeTask.start()
        return activeTask.await()
    }

    fun forgetMessages(removedTexts: Map<String, String>) {
        if (removedTexts.isEmpty()) return
        val syncNow =
            synchronized(lock) {
                if (closed) return
                val candidateKeys = linkedSetOf<String>()
                queues.forgetLocked(removedTexts.keys)
                for ((id, text) in removedTexts) {
                    val oKey = overrideKey(id, text)
                    inputLanguageOverrides.remove(oKey)
                    hydratingOverrides.remove(oKey)
                    visibleByMessage.remove(oKey)
                    for (inputOverride in listOf(null, source, target)) {
                        candidateKeys +=
                            FullMessageTranslation.key(
                                id,
                                text,
                                source,
                                target,
                                mode,
                                inputOverride,
                            )
                    }
                }
                for (cacheKey in candidateKeys) {
                    tasks.remove(cacheKey)?.cancel()
                    completed.remove(cacheKey)?.let {
                        completedBytes -= retainedTranslationBytes(it)
                    }
                    uiState.removeStateLocked(cacheKey)
                    foreground.remove(cacheKey)
                    keyToOverrideKey.remove(cacheKey)
                }
                uiState.bumpOverrideRevisionLocked()
                uiState.scheduleSyncLocked()
            }
        if (syncNow) uiState.applyPendingUiUpdates()
    }

    override fun close() {
        val syncNow =
            synchronized(lock) {
                if (closed) return
                closed = true
                pausedItems.clear()
                tasks.clear()
                completed.clear()
                linkTitleCache.clear()
                stagedDraftTranslations.clear()
                inputLanguageOverrides.clear()
                hydratingOverrides.clear()
                completedBytes = 0
                uiState.clearStatesLocked()
                visibleByMessage.clear()
                keyToOverrideKey.clear()
                foreground.clear()
                queues.clearLocked()
                uiState.scheduleSyncLocked()
            }
        if (syncNow) uiState.applyPendingUiUpdates()
        quota?.removeBacklogDrainListener(quotaDrainListener)
        quota?.removeVisiblePausedItemsProvider(visiblePausedProvider)
        scope.cancel()
        translator.close()
        language.close()
        vocabulary.close()
    }
}
