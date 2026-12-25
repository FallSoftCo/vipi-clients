package co.fallsoft.vipi.immersion

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.crypto.VaultStore

/** Owns language overrides, the active translator and replay eligibility for one chat session. */
internal class ConversationTranslations(
    private val context: Context,
    private val vault: () -> VaultStore?,
    private val isClosed: () -> Boolean,
    private val conversations: () -> List<ConversationRef>,
    private val savedMessages:
        (List<ConversationRef>) -> Sequence<ConversationTranslation.SavedMessage>,
    private val onLearningContextChanged: () -> Unit = {},
    private val quota: ImmersionQuotaController? = null,
) {
    var current by mutableStateOf<ConversationTranslation?>(null)
        private set

    // A push can create the first session after process death, before the UI model exists.
    private val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
    private val savedPair =
        restoredLanguagePair(
            preferences.getString("knownLanguage", null),
            preferences.getString("targetLanguage", null),
            java.util.Locale.getDefault().toLanguageTag(),
        )
    private var translationSource by mutableStateOf(savedPair.first)
    private var translationDefaultTarget by mutableStateOf(savedPair.second)
    var mode = savedImmersionMode(preferences)
        private set

    private var translationFactory: (() -> LanguageTranslation)? = null
    private val translationOwners = mutableMapOf<String, ConversationTranslation>()
    private val replayedTranslationScopes = mutableSetOf<String>()
    private val conversationLanguages = mutableStateMapOf<String, String>()
    private var activeConversation: ConversationRef? = null
    // Publish changes when the active owner changes without changing the selected language.
    private var translationGeneration by mutableIntStateOf(0)

    fun readAndSyncOverrides(store: VaultStore): Map<String, String> {
        val loaded = ConversationLanguageStore(store).all()
        PeerLearningContextStore.syncGlobalConfig(
            store,
            translationSource,
            translationDefaultTarget,
            mode,
        )
        return loaded
    }

    fun applyOverrides(loaded: Map<String, String>) {
        conversationLanguages.clear()
        conversationLanguages.putAll(loaded)
    }

    fun restoreOverrides(store: VaultStore) {
        applyOverrides(readAndSyncOverrides(store))
    }

    fun historyImported() {
        replayedTranslationScopes.clear()
        refresh()
    }

    fun close() {
        closeTranslationOwners()
        conversationLanguages.clear()
        activeConversation = null
    }

    /**
     * The source language belongs to the account. Only the target can be overridden by a direct or
     * group conversation.
     */
    fun targetLanguage(ref: ConversationRef): String {
        translationGeneration
        val candidate = conversationLanguages[ref.storageKey] ?: translationDefaultTarget
        if (candidate != translationSource) return candidate
        return translationDefaultTarget.takeIf { it != translationSource }
            ?: translationLanguages.first { it.code != translationSource }.code
    }

    fun usesDefaultLanguage(ref: ConversationRef): Boolean {
        translationGeneration
        return conversationLanguages[ref.storageKey] == null
    }

    fun defaultTargetLanguage(): String {
        translationGeneration
        return translationDefaultTarget
    }

    fun setConversationLanguage(ref: ConversationRef, target: String) {
        require(target in translationCodes && target != translationSource)
        val store = vault() ?: return
        val previous = conversationLanguages[ref.storageKey]
        ConversationLanguageStore(store).set(ref, target)
        conversationLanguages[ref.storageKey] = target
        if (previous != target) {
            PeerLearningContextStore.bumpConversationOverrideRevision(store, ref)
            onLearningContextChanged()
        }
        translationGeneration++
        if (activeConversation == ref) refresh()
    }

    fun useDefaultConversationLanguage(ref: ConversationRef) {
        val store = vault() ?: return
        val removed = conversationLanguages.containsKey(ref.storageKey)
        ConversationLanguageStore(store).clear(ref)
        conversationLanguages.remove(ref.storageKey)
        if (removed) {
            PeerLearningContextStore.bumpConversationOverrideRevision(store, ref)
            onLearningContextChanged()
        }
        translationGeneration++
        if (activeConversation == ref) refresh()
    }

    fun forgetConversation(ref: ConversationRef, removedTexts: Map<String, String>) {
        val removedLanguage = conversationLanguages.remove(ref.storageKey) != null
        val owners = synchronized(translationOwners) { translationOwners.values.toList() }
        for (owner in owners) {
            owner.forgetMessages(removedTexts)
        }
        if (removedLanguage) {
            translationGeneration++
            if (activeConversation == ref) refresh()
        }
    }

    /**
     * Language-pair owners are shared across conversations. An override is conversation state; the
     * expensive local translator and encrypted result cache depend only on source, target and
     * immersion mode.
     */
    fun translationFor(ref: ConversationRef): ConversationTranslation? {
        translationGeneration
        return translationOwner(targetLanguage(ref))
    }

    fun activateConversation(ref: ConversationRef) {
        activeConversation = ref
        refresh()
    }

    fun configure(
        source: String,
        target: String,
        factory: (() -> LanguageTranslation)?,
        mode: ImmersionMode,
    ) {
        require(source != target)
        val sourceChanged = source != translationSource
        val targetChanged = target != translationDefaultTarget
        val modeChanged = mode != this.mode
        val ownersInvalid = sourceChanged || modeChanged || factory !== translationFactory
        translationSource = source
        translationDefaultTarget = target
        translationFactory = factory
        this.mode = mode
        if (ownersInvalid) closeTranslationOwners()
        if (sourceChanged) {
            val store = vault()
            val stale = conversationLanguages.filterValues { it == source }.keys.toList()
            if (store != null) stale.forEach { ConversationLanguageStore(store).clear(it) }
            stale.forEach { conversationLanguages.remove(it) }
        }
        vault()?.let { store ->
            PeerLearningContextStore.syncGlobalConfig(store, source, target, mode)
            if (sourceChanged || targetChanged || modeChanged) {
                onLearningContextChanged()
            }
        }
        if (ownersInvalid || targetChanged || current == null) refresh()
    }

    private fun translationOwner(target: String): ConversationTranslation? {
        if (isClosed() || target == translationSource) return null
        val store = vault() ?: return null
        return synchronized(translationOwners) {
            translationOwners[target]
                ?: ConversationTranslation(
                        context,
                        translationSource,
                        target,
                        FullMessageTranslationStore(store),
                        translator = translationFactory?.invoke() ?: HybridLocalTranslation(),
                        mode = mode,
                        quota = quota,
                    )
                    .also { translationOwners[target] = it }
        }
    }

    private fun closeTranslationOwners() {
        synchronized(translationOwners) {
            translationOwners.values.forEach { it.close() }
            translationOwners.clear()
        }
        replayedTranslationScopes.clear()
        current = null
        translationGeneration++
    }

    fun refresh() {
        if (isClosed()) return
        val ref = activeConversation
        val owner =
            if (ref != null) translationOwner(targetLanguage(ref))
            else translationOwner(translationDefaultTarget)
        current = owner
        translationGeneration++
        if (owner == null) return
        val refs =
            ref?.let(::listOf) ?: conversations().filter { targetLanguage(it) == owner.target }
        if (refs.isEmpty()) return
        val scope = owner.target + ":" + refs.joinToString(",") { it.storageKey }
        if (!replayedTranslationScopes.add(scope)) return
        owner.replaySaved { savedMessages(refs) }
    }
}
