package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.crypto.VaultStore
import java.lang.ref.WeakReference
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.sync.Mutex
import org.json.JSONObject

/**
 * Indexed encrypted vocabulary, never a bundled dictionary or a count quota. The index secret is
 * itself encrypted in the account vault, so metadata IDs cannot be guessed by hashing ordinary
 * words. The preview has transient state.
 */
internal class IntroducedWords(private val vault: VaultStore?) : AutoCloseable {
    private val transient = mutableMapOf<String, IntroducedWord>()
    private val transientPlans = mutableMapOf<String, WordMessagePlan>()
    private val transientEncounters = mutableMapOf<Pair<String, String>, VocabEncounter>()
    private val transientEncounterSources = mutableMapOf<Pair<String, String>, MutableSet<String>>()
    private val transientProducedSources = mutableMapOf<Pair<String, String>, MutableSet<String>>()

    fun transientPlan(key: String) = transientPlans[key]

    fun commitTransientPlan(key: String, value: WordMessagePlan) {
        transientPlans.putIfAbsent(key, value)
    }

    fun removeEmptyTransientPlan(key: String) {
        val existing = transientPlans[key]
        if (existing != null && existing.words != null && existing.words.isEmpty()) {
            transientPlans.remove(key)
        }
    }

    private val indexKeyLazy = lazy {
        vault?.transaction {
            vault.get("word-index", "key-v1")
                ?: ByteArray(32).also {
                    SecureRandom().nextBytes(it)
                    vault.put("word-index", "key-v1", it)
                }
        }
    }
    private val indexKey: ByteArray?
        get() = indexKeyLazy.value

    val progression: Mutex = if (vault == null) Mutex() else accountMutex(vault.account.toString())

    fun reference(source: String, target: String, key: String): String =
        opaque("introduced-word-v1", listOf(source, target, key).joinToString("\u0000"))

    fun planKey(
        id: String,
        text: String,
        source: String,
        target: String,
        inputLanguage: String? = null,
    ): String =
        opaque(
            "word-message-plan-v1",
            buildList {
                    add(id)
                    add(WordMessagePlan.hash(text))
                    add(source)
                    add(target)
                    if (inputLanguage != null) add(inputLanguage)
                }
                .joinToString("\u0000"),
        )

    private fun opaque(scope: String, value: String): String {
        val plain = scope + "\u0000" + value
        val secret = indexKey ?: return plain
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(secret, "HmacSHA256"))
            doFinal(plain.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }
    }

    private fun hasPersistedIndexKey(): Boolean =
        vault == null ||
            indexKeyLazy.isInitialized() ||
            vault.transaction { vault.get("word-index", "key-v1") != null }

    fun word(source: String, target: String, key: String): IntroducedWord? {
        if (!hasPersistedIndexKey()) return null
        val id = reference(source, target, key)
        val result =
            if (vault == null) transient[id]
            else
                vault.transaction {
                    vault.get("introduced-word", id)?.let {
                        IntroducedWord.parse(JSONObject(it.toString(Charsets.UTF_8)))
                    }
                }
        return result?.also { require(it.source == source && it.target == target && it.key == key) }
    }

    fun referenced(id: String, source: String, target: String): IntroducedWord {
        val result =
            if (vault == null) transient[id]
            else
                vault.transaction {
                    vault.get("introduced-word", id)?.let {
                        IntroducedWord.parse(JSONObject(it.toString(Charsets.UTF_8)))
                    }
                }
        return requireNotNull(result) { "Progression reference is missing" }
            .also {
                require(
                    it.source == source &&
                        it.target == target &&
                        reference(source, target, it.key) == id
                )
            }
    }

    /**
     * Called inside the SAME vault transaction as the immutable message plan. Selection is
     * serialized for this account, even across pair owners.
     */
    fun commit(word: IntroducedWord) {
        val id = reference(word.source, word.target, word.key)
        if (vault == null) {
            check(id !in transient)
            transient[id] = word
        } else {
            check(vault.get("introduced-word", id) == null) { "Introduced vocabulary is immutable" }
            vault.put("introduced-word", id, word.json().toString().toByteArray(Charsets.UTF_8))
        }
    }

    fun encounters(language: String, keys: Collection<String>): Map<String, VocabEncounter> {
        if (keys.isEmpty()) return emptyMap()
        return if (vault == null) {
            buildMap {
                for (key in keys) {
                    transientEncounters[language to key]?.let { put(key, it) }
                }
            }
        } else {
            EncounteredVocabStore.readEncounters(vault, language, keys)
        }
    }

    fun encounterCounts(entries: Collection<Pair<String, String>>): Map<Pair<String, String>, Int> {
        if (entries.isEmpty()) return emptyMap()
        return if (vault == null) {
            buildMap {
                for (entry in entries) {
                    transientEncounters[entry]?.let { put(entry, it.count) }
                }
            }
        } else {
            EncounteredVocabStore.readEncounterCounts(vault, entries)
        }
    }

    fun recordCommittedWordsInTransaction(
        planKey: String,
        value: FullMessageTranslation,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (vault != null) {
            return EncounteredVocabStore.recordCommittedWordsInTransaction(
                vault,
                planKey,
                value,
                nowMs,
            )
        }
        var changed = false
        for (entry in EncounteredVocabStore.wordEntriesForMessage(value)) {
            val sources = transientEncounterSources.getOrPut(entry) { mutableSetOf() }
            if (sources.add("plan:$planKey")) {
                val prior = transientEncounters[entry]
                transientEncounters[entry] =
                    VocabEncounter(
                        count = (prior?.count ?: 0) + 1,
                        lastEncounteredAtMs = maxOf(prior?.lastEncounteredAtMs ?: 0L, nowMs),
                        producedCount = prior?.producedCount ?: 0,
                        lastProducedAtMs = prior?.lastProducedAtMs,
                    )
                changed = true
            }
        }
        return changed
    }

    fun recordProducedText(
        sourceId: String,
        targetLanguage: String,
        text: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (vault != null) {
            return EncounteredVocabStore.recordProducedText(
                vault,
                sourceId,
                targetLanguage,
                text,
                nowMs,
            )
        }
        val cleanLang = canonicalLanguageTag(targetLanguage)
        if (cleanLang.isEmpty() || text.isBlank() || sourceId.isBlank()) return false
        var changed = false
        for (token in IncrementalWords.tokens(text.trim(), cleanLang)) {
            if (token.key.isBlank()) continue
            val entry = cleanLang to token.key
            val sources = transientProducedSources.getOrPut(entry) { mutableSetOf() }
            if (sources.add(sourceId)) {
                val prior = transientEncounters[entry]
                transientEncounters[entry] =
                    VocabEncounter(
                        count = maxOf(1, prior?.count ?: 0),
                        lastEncounteredAtMs = maxOf(prior?.lastEncounteredAtMs ?: 0L, nowMs),
                        producedCount = (prior?.producedCount ?: 0) + 1,
                        lastProducedAtMs = maxOf(prior?.lastProducedAtMs ?: 0L, nowMs),
                    )
                changed = true
            }
        }
        return changed
    }

    fun wordsReadyToProduce(targetLanguage: String, limit: Int = 8): List<ReadyToProduceWord> {
        if (vault != null) {
            return EncounteredVocabStore.readReadyToProduce(vault, targetLanguage, limit)
        }
        val cleanLang = canonicalLanguageTag(targetLanguage)
        if (cleanLang.isEmpty() || limit <= 0) return emptyList()
        return transientEncounters.entries
            .asSequence()
            .filter { (key, enc) ->
                key.first == cleanLang &&
                    SpacedExposureScorer.needsProductionNudge(enc.count, enc.producedCount)
            }
            .map { (key, enc) -> ReadyToProduceWord(key.first, key.second, enc) }
            .sortedWith(
                compareByDescending<ReadyToProduceWord> { it.encounter.count }
                    .thenByDescending { it.encounter.lastEncounteredAtMs }
                    .thenBy { it.lemma }
            )
            .take(limit)
            .toList()
    }

    override fun close() {
        transient.clear()
        transientPlans.clear()
        transientEncounters.clear()
        transientEncounterSources.clear()
        transientProducedSources.clear()
        if (indexKeyLazy.isInitialized()) indexKeyLazy.value?.fill(0)
    }

    companion object {
        private val mutexes = mutableMapOf<String, WeakReference<Mutex>>()

        @Synchronized
        private fun accountMutex(account: String): Mutex {
            mutexes.entries.removeAll { it.value.get() == null }
            return mutexes[account]?.get() ?: Mutex().also { mutexes[account] = WeakReference(it) }
        }
    }
}
