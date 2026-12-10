package co.fallsoft.vipi.immersion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Thread-safe bridge between background translation workers (synchronized on [lock]) and Compose
 * snapshot state (mutated exclusively on [mainDispatcher]).
 *
 * Workers mutate shadow state under [lock] without touching Compose snapshot objects, then either
 * schedule an asynchronous flush onto [mainDispatcher] or flush synchronously when already on Main.
 */
internal class ConversationTranslationUiState(
    private val lock: Any,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    val states = mutableStateMapOf<String, MessageTranslationState>()

    var replayFailure by mutableStateOf<String?>(null)
        private set

    var preparationFailed by mutableStateOf(false)
        private set

    var modelRevision by mutableStateOf(0)
        private set

    var missingInputLanguages by mutableStateOf<Set<String>>(emptySet())
        private set

    var overrideRevision by mutableStateOf(0)
        private set

    private val stateShadow = mutableMapOf<String, MessageTranslationState>()
    private val stateOrder = linkedSetOf<String>()
    private val dirtyKeys = linkedSetOf<String>()
    private var clearPending = false
    private var syncScheduled = false

    private var replayFailureShadow: String? = null
    private var preparationFailedShadow = false
    private var modelRevisionShadow = 0
    private var missingInputLanguagesShadow = emptySet<String>()
    private var overrideRevisionShadow = 0

    fun shadowStateLocked(key: String): MessageTranslationState? = stateShadow[key]

    fun hasStateLocked(key: String): Boolean = stateShadow.containsKey(key)

    fun recordStateLocked(key: String, state: MessageTranslationState) {
        stateShadow[key] = state
        stateOrder.remove(key)
        stateOrder.add(key)
        dirtyKeys.add(key)
    }

    fun removeStateLocked(key: String) {
        if (stateShadow.remove(key) != null) {
            dirtyKeys.add(key)
        }
        stateOrder.remove(key)
    }

    /**
     * Prunes unobserved uncached READY states, stale/cancelled PREPARING or TRANSLATING entries
     * with no active task, and excess unobserved FAILED entries beyond the 128-entry cap.
     *
     * Returns all keys removed from state tracking so the owner can clean auxiliary key mappings.
     */
    fun trimStatesLocked(
        activeTasks: Set<String>,
        completedKeys: Set<String>,
        isObserved: (String) -> Boolean,
    ): List<String> {
        val removed = mutableListOf<String>()
        for (key in
            stateOrder.filter { key ->
                val state = stateShadow[key]
                key !in activeTasks &&
                    (state?.phase == MessageTranslationPhase.PREPARING ||
                        state?.phase == MessageTranslationPhase.TRANSLATING ||
                        (!isObserved(key) && key !in completedKeys && state?.value != null))
            }) {
            stateShadow.remove(key)
            stateOrder.remove(key)
            dirtyKeys.add(key)
            removed += key
        }
        val failures = stateOrder.filter { key ->
            !isObserved(key) &&
                key !in activeTasks &&
                stateShadow[key]?.phase == MessageTranslationPhase.FAILED
        }
        for (key in failures.take((failures.size - 128).coerceAtLeast(0))) {
            stateShadow.remove(key)
            stateOrder.remove(key)
            dirtyKeys.add(key)
            removed += key
        }
        return removed
    }

    fun removeFailedStatesLocked(): List<String> {
        val staleFailures =
            stateShadow.entries
                .filter { it.value.phase == MessageTranslationPhase.FAILED }
                .map { it.key }
        for (key in staleFailures) {
            stateShadow.remove(key)
            stateOrder.remove(key)
            dirtyKeys.add(key)
        }
        return staleFailures
    }

    fun clearStatesLocked() {
        stateShadow.clear()
        stateOrder.clear()
        dirtyKeys.clear()
        clearPending = true
    }

    fun setReplayFailureLocked(value: String?) {
        replayFailureShadow = value
    }

    fun setPreparationFailedLocked(value: Boolean) {
        preparationFailedShadow = value
    }

    fun markModelsDownloadedLocked() {
        preparationFailedShadow = false
        missingInputLanguagesShadow = emptySet()
        modelRevisionShadow++
    }

    fun addMissingInputLanguagesLocked(
        input: String,
        out: String,
        markPreparationFailed: Boolean,
    ) {
        missingInputLanguagesShadow = missingInputLanguagesShadow + input + out
        if (markPreparationFailed) preparationFailedShadow = true
    }

    fun bumpOverrideRevisionLocked() {
        overrideRevisionShadow++
    }

    /**
     * Schedules a Main-thread sync of all shadow mutations. Returns `true` when already running on
     * [mainDispatcher], in which case the caller should invoke [applyPendingUiUpdates] immediately
     * after releasing [lock].
     */
    fun scheduleSyncLocked(): Boolean {
        if (!mainDispatcher.isDispatchNeeded(EmptyCoroutineContext)) {
            syncScheduled = false
            return true
        }
        if (!syncScheduled) {
            syncScheduled = true
            mainDispatcher.dispatch(EmptyCoroutineContext, Runnable { applyPendingUiUpdates() })
        }
        return false
    }

    suspend fun flushOnMain() {
        withContext(NonCancellable + mainDispatcher) { applyPendingUiUpdates() }
    }

    fun applyPendingUiUpdates() {
        val snapshot =
            synchronized(lock) {
                val clear = clearPending
                clearPending = false
                val updates =
                    if (dirtyKeys.isEmpty()) emptyList()
                    else dirtyKeys.map { it to stateShadow[it] }.also { dirtyKeys.clear() }
                syncScheduled = false
                UiSnapshot(
                    clearStates = clear,
                    stateUpdates = updates,
                    replayFailure = replayFailureShadow,
                    preparationFailed = preparationFailedShadow,
                    modelRevision = modelRevisionShadow,
                    missingInputLanguages = missingInputLanguagesShadow,
                    overrideRevision = overrideRevisionShadow,
                )
            }
        if (snapshot.clearStates) {
            states.clear()
        }
        for ((key, value) in snapshot.stateUpdates) {
            if (value == null) states.remove(key) else states[key] = value
        }
        if (replayFailure != snapshot.replayFailure) replayFailure = snapshot.replayFailure
        if (preparationFailed != snapshot.preparationFailed) {
            preparationFailed = snapshot.preparationFailed
        }
        if (modelRevision != snapshot.modelRevision) modelRevision = snapshot.modelRevision
        if (missingInputLanguages != snapshot.missingInputLanguages) {
            missingInputLanguages = snapshot.missingInputLanguages
        }
        if (overrideRevision != snapshot.overrideRevision) {
            overrideRevision = snapshot.overrideRevision
        }
    }

    private data class UiSnapshot(
        val clearStates: Boolean,
        val stateUpdates: List<Pair<String, MessageTranslationState?>>,
        val replayFailure: String?,
        val preparationFailed: Boolean,
        val modelRevision: Int,
        val missingInputLanguages: Set<String>,
        val overrideRevision: Int,
    )
}

internal fun retainedTranslationBytes(value: FullMessageTranslation): Long =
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
