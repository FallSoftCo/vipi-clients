package co.fallsoft.vipi.immersion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.crypto.VaultStore
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

internal data class ReadyToProduceWord(
    val language: String,
    val lemma: String,
    val encounter: VocabEncounter,
)

/**
 * Account-scoped encrypted vocabulary encounter store under [VaultStore] (`kind =
 * "encountered-vocab"`).
 *
 * Uses the account's HMAC `"word-index"` secret so keys stay opaque inside SQLite, deduplicates
 * repeated views from the same source ID (e.g., reopening a photo), tracks active learner
 * production counts alongside passive exposure without breaking legacy records, never mutates
 * SQLite during read-only lookups when the index key does not yet exist, and wipes completely on
 * account reset or deletion.
 */
internal object EncounteredVocabStore {
    const val KIND_ENCOUNTERED_VOCAB = "encountered-vocab"
    private const val KIND_WORD_INDEX = "word-index"
    private const val ID_WORD_INDEX_KEY = "key-v1"
    private const val MAX_RECENT_SOURCES = 16

    private data class StoredRecord(
        val encounter: VocabEncounter,
        val sources: List<String>,
        val producedSources: List<String>,
        val language: String?,
        val lemma: String?,
    )

    var revision by mutableIntStateOf(0)
        private set

    fun bumpRevision() {
        revision++
    }

    fun readEncounters(
        vault: VaultStore,
        language: String,
        lemmaKeys: Collection<String>,
    ): Map<String, VocabEncounter> {
        if (lemmaKeys.isEmpty()) return emptyMap()
        return vault.transaction {
            val secret = getExistingIndexKeyInTransaction(vault) ?: return@transaction emptyMap()
            buildMap {
                for (key in lemmaKeys.distinct()) {
                    if (key.isBlank()) continue
                    val id = opaqueId(secret, "encountered-vocab-v1", language, key)
                    vault.get(KIND_ENCOUNTERED_VOCAB, id)?.let { bytes ->
                        parseRecord(bytes)?.let { put(key, it.encounter) }
                    }
                }
            }
        }
    }

    fun readEncounterCounts(
        vault: VaultStore,
        entries: Collection<Pair<String, String>>,
    ): Map<Pair<String, String>, Int> {
        if (entries.isEmpty()) return emptyMap()
        return vault.transaction {
            val secret = getExistingIndexKeyInTransaction(vault) ?: return@transaction emptyMap()
            buildMap {
                for (entry in entries.distinct()) {
                    val (language, key) = entry
                    if (key.isBlank()) continue
                    val id = opaqueId(secret, "encountered-vocab-v1", language, key)
                    vault.get(KIND_ENCOUNTERED_VOCAB, id)?.let { bytes ->
                        parseRecord(bytes)?.let { put(entry, it.encounter.count) }
                    }
                }
            }
        }
    }

    fun recordEncountersInTransaction(
        vault: VaultStore,
        sourceId: String,
        entries: Collection<Pair<String, String>>,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val cleanEntries =
            entries.filter { (lang, key) -> lang.isNotBlank() && key.isNotBlank() }.distinct()
        if (cleanEntries.isEmpty()) return false
        val secret = getOrCreateIndexKeyInTransaction(vault)
        val sourceHash = opaqueId(secret, "encountered-source-v1", sourceId)
        var changed = false
        for ((language, lemmaKey) in cleanEntries) {
            val id = opaqueId(secret, "encountered-vocab-v1", language, lemmaKey)
            val existing = vault.get(KIND_ENCOUNTERED_VOCAB, id)?.let(::parseRecord)
            val priorEncounter = existing?.encounter
            val sources = existing?.sources?.toMutableList() ?: mutableListOf()
            if (sourceHash in sources) {
                continue
            }
            val nextCount = (priorEncounter?.count ?: 0) + 1
            val nextLastMs = maxOf(priorEncounter?.lastEncounteredAtMs ?: 0L, nowMs)
            sources.add(sourceHash)
            while (sources.size > MAX_RECENT_SOURCES) {
                sources.removeAt(0)
            }
            writeRecordInTransaction(
                vault = vault,
                id = id,
                encounter =
                    VocabEncounter(
                        count = nextCount,
                        lastEncounteredAtMs = nextLastMs,
                        producedCount = priorEncounter?.producedCount ?: 0,
                        lastProducedAtMs = priorEncounter?.lastProducedAtMs,
                    ),
                sources = sources,
                producedSources = existing?.producedSources.orEmpty(),
                language = existing?.language ?: canonicalLanguageTag(language),
                lemma = existing?.lemma ?: lemmaKey,
            )
            changed = true
        }
        return changed
    }

    /**
     * Records active learner production (sent target-language message, voice teleprompter,
     * shadowing practice, or `"Me"` reflection) inside an active vault transaction.
     */
    fun recordProducedTextInTransaction(
        vault: VaultStore,
        sourceId: String,
        targetLanguage: String,
        text: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val cleanLang = canonicalLanguageTag(targetLanguage)
        val cleanText = text.trim()
        if (cleanLang.isEmpty() || cleanText.isEmpty() || sourceId.isBlank()) return false
        val lemmaKeys =
            IncrementalWords.tokens(cleanText, cleanLang)
                .map { it.key }
                .filter { it.isNotBlank() }
                .distinct()
        if (lemmaKeys.isEmpty()) return false

        val secret = getOrCreateIndexKeyInTransaction(vault)
        val sourceHash = opaqueId(secret, "produced-source-v1", sourceId)
        var changed = false
        for (lemmaKey in lemmaKeys) {
            val id = opaqueId(secret, "encountered-vocab-v1", cleanLang, lemmaKey)
            val existing = vault.get(KIND_ENCOUNTERED_VOCAB, id)?.let(::parseRecord)
            val prior = existing?.encounter
            val producedSources = existing?.producedSources?.toMutableList() ?: mutableListOf()
            if (sourceHash in producedSources) continue

            producedSources.add(sourceHash)
            while (producedSources.size > MAX_RECENT_SOURCES) {
                producedSources.removeAt(0)
            }
            val nextEncounter =
                VocabEncounter(
                    count = maxOf(1, prior?.count ?: 0),
                    lastEncounteredAtMs = maxOf(prior?.lastEncounteredAtMs ?: 0L, nowMs),
                    producedCount = (prior?.producedCount ?: 0) + 1,
                    lastProducedAtMs = maxOf(prior?.lastProducedAtMs ?: 0L, nowMs),
                )
            writeRecordInTransaction(
                vault = vault,
                id = id,
                encounter = nextEncounter,
                sources = existing?.sources.orEmpty(),
                producedSources = producedSources,
                language = cleanLang,
                lemma = lemmaKey,
            )
            changed = true
        }
        return changed
    }

    fun recordProducedText(
        vault: VaultStore,
        sourceId: String,
        targetLanguage: String,
        text: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val changed = vault.transaction {
            recordProducedTextInTransaction(vault, sourceId, targetLanguage, text, nowMs)
        }
        if (changed) bumpRevision()
        return changed
    }

    fun readReadyToProduce(
        vault: VaultStore,
        targetLanguage: String,
        limit: Int = 8,
    ): List<ReadyToProduceWord> {
        val cleanLang = canonicalLanguageTag(targetLanguage)
        if (cleanLang.isEmpty() || limit <= 0) return emptyList()
        return vault.readTransaction {
            val results = mutableListOf<ReadyToProduceWord>()
            for (id in vault.ids(KIND_ENCOUNTERED_VOCAB)) {
                val bytes = vault.get(KIND_ENCOUNTERED_VOCAB, id) ?: continue
                val parsed = parseRecord(bytes) ?: continue
                val lang = parsed.language ?: continue
                val lemma = parsed.lemma ?: continue
                if (
                    lang == cleanLang &&
                        SpacedExposureScorer.needsProductionNudge(
                            parsed.encounter.count,
                            parsed.encounter.producedCount,
                        )
                ) {
                    results += ReadyToProduceWord(lang, lemma, parsed.encounter)
                }
            }
            results
                .sortedWith(
                    compareByDescending<ReadyToProduceWord> { it.encounter.count }
                        .thenByDescending { it.encounter.lastEncounteredAtMs }
                        .thenBy { it.lemma }
                )
                .take(limit)
        }
    }

    fun recordPhotoTags(
        vault: VaultStore,
        attachmentId: String,
        knownLanguage: String,
        targetLanguage: String,
        tags: List<ResolvedPhotoTag>,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (tags.isEmpty()) return false
        val entries = linkedSetOf<Pair<String, String>>()
        for (tag in tags) {
            collectTagLemmas(entries, tag.sourceLanguage, tag.tag.label)
            if (tag.knownTranslated || tag.sourceLanguage == knownLanguage) {
                collectTagLemmas(entries, knownLanguage, tag.knownText)
            }
            if (tag.targetTranslated || tag.sourceLanguage == targetLanguage) {
                collectTagLemmas(entries, targetLanguage, tag.targetText)
            }
        }
        if (entries.isEmpty()) return false
        val changed = vault.transaction {
            recordEncountersInTransaction(vault, "photo:$attachmentId", entries, nowMs)
        }
        if (changed) bumpRevision()
        return changed
    }

    fun recordCommittedWordsInTransaction(
        vault: VaultStore,
        planKey: String,
        value: FullMessageTranslation,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val entries = wordEntriesForMessage(value)
        if (entries.isEmpty()) return false
        return recordEncountersInTransaction(vault, "plan:$planKey", entries, nowMs)
    }

    fun wordEntriesForMessage(value: FullMessageTranslation): List<Pair<String, String>> {
        val words = value.words.orEmpty()
        if (words.isEmpty()) return emptyList()
        val entries = linkedSetOf<Pair<String, String>>()
        for (word in words) {
            val sourceKey =
                word.vocabularyKey ?: IncrementalWords.normalized(word.source, value.inputLanguage)
            if (sourceKey.isNotBlank()) {
                entries += value.inputLanguage to sourceKey
            }
            val targetKey = IncrementalWords.normalized(word.target, value.practiceLanguage)
            if (targetKey.isNotBlank()) {
                entries += value.practiceLanguage to targetKey
            }
        }
        return entries.toList()
    }

    fun wipeAllInTransaction(vault: VaultStore) {
        for (id in vault.ids(KIND_ENCOUNTERED_VOCAB)) {
            vault.remove(KIND_ENCOUNTERED_VOCAB, id)
        }
    }

    fun wipeAll(vault: VaultStore) {
        vault.transaction { wipeAllInTransaction(vault) }
        bumpRevision()
    }

    private fun collectTagLemmas(
        out: MutableSet<Pair<String, String>>,
        language: String,
        text: String,
    ) {
        val clean = text.trim()
        if (clean.isEmpty() || language.isBlank()) return
        val tokens = IncrementalWords.tokens(clean, language)
        if (tokens.size <= 3) {
            val whole = IncrementalWords.normalized(clean, language)
            if (whole.isNotBlank()) out += language to whole
        }
        for (token in tokens) {
            if (token.key.isNotBlank()) out += language to token.key
        }
    }

    private fun getExistingIndexKeyInTransaction(vault: VaultStore): ByteArray? =
        vault.get(KIND_WORD_INDEX, ID_WORD_INDEX_KEY)

    private fun getOrCreateIndexKeyInTransaction(vault: VaultStore): ByteArray =
        vault.get(KIND_WORD_INDEX, ID_WORD_INDEX_KEY)
            ?: ByteArray(32).also {
                SecureRandom().nextBytes(it)
                vault.put(KIND_WORD_INDEX, ID_WORD_INDEX_KEY, it)
            }

    private fun opaqueId(secret: ByteArray, vararg parts: String): String {
        val plain = parts.joinToString("\u0000")
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(secret, "HmacSHA256"))
            doFinal(plain.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }
    }

    private fun writeRecordInTransaction(
        vault: VaultStore,
        id: String,
        encounter: VocabEncounter,
        sources: List<String>,
        producedSources: List<String>,
        language: String?,
        lemma: String?,
    ) {
        val json =
            JSONObject()
                .put("count", encounter.count)
                .put("last_ms", encounter.lastEncounteredAtMs)
                .put("sources", JSONArray(sources))
        if (encounter.producedCount > 0) {
            json.put("produced_count", encounter.producedCount)
        }
        val lastProduced = encounter.lastProducedAtMs
        if (lastProduced != null && lastProduced > 0L) {
            json.put("last_produced_ms", lastProduced)
        }
        if (producedSources.isNotEmpty()) {
            json.put("produced_sources", JSONArray(producedSources))
        }
        if (!language.isNullOrBlank()) json.put("lang", language)
        if (!lemma.isNullOrBlank()) json.put("lemma", lemma)
        vault.put(KIND_ENCOUNTERED_VOCAB, id, json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun parseRecord(bytes: ByteArray): StoredRecord? = runCatching {
        val json = JSONObject(bytes.toString(Charsets.UTF_8))
        val count = json.optInt("count", 0)
        val lastMs = json.optLong("last_ms", 0L)
        val producedCount = json.optInt("produced_count", 0).coerceAtLeast(0)
        val rawLastProduced = json.optLong("last_produced_ms", 0L)
        val lastProducedMs = rawLastProduced.takeIf { it > 0L }
        val sources = parseStringArray(json.optJSONArray("sources"))
        val producedSources = parseStringArray(json.optJSONArray("produced_sources"))
        val language = json.optString("lang", "").takeIf { it.isNotBlank() }
        val lemma = json.optString("lemma", "").takeIf { it.isNotBlank() }
        if (count <= 0 || lastMs <= 0L) null
        else
            StoredRecord(
                encounter =
                    VocabEncounter(
                        count = count,
                        lastEncounteredAtMs = lastMs,
                        producedCount = producedCount,
                        lastProducedAtMs = lastProducedMs,
                    ),
                sources = sources,
                producedSources = producedSources,
                language = language,
                lemma = lemma,
            )
    }
        .getOrNull()

    private fun parseStringArray(arr: JSONArray?): List<String> =
        if (arr == null) emptyList()
        else List(arr.length()) { index -> arr.optString(index) }.filter { it.isNotEmpty() }
}
