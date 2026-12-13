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

/**
 * Account-scoped encrypted vocabulary encounter store under [VaultStore] (`kind =
 * "encountered-vocab"`).
 *
 * Uses the account's HMAC `"word-index"` secret so keys stay opaque inside SQLite, deduplicates
 * repeated views from the same source ID (e.g., reopening a photo), never mutates SQLite during
 * read-only lookups when the index key does not yet exist, and wipes completely on account reset or
 * deletion.
 */
internal object EncounteredVocabStore {
    const val KIND_ENCOUNTERED_VOCAB = "encountered-vocab"
    private const val KIND_WORD_INDEX = "word-index"
    private const val ID_WORD_INDEX_KEY = "key-v1"
    private const val MAX_RECENT_SOURCES = 16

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
                        parseRecord(bytes)?.let { put(key, it.first) }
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
                        parseRecord(bytes)?.let { put(entry, it.first.count) }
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
            val priorEncounter = existing?.first
            val sources = existing?.second?.toMutableList() ?: mutableListOf()
            if (sourceHash in sources) {
                continue
            }
            val nextCount = (priorEncounter?.count ?: 0) + 1
            val nextLastMs = maxOf(priorEncounter?.lastEncounteredAtMs ?: 0L, nowMs)
            sources.add(sourceHash)
            while (sources.size > MAX_RECENT_SOURCES) {
                sources.removeAt(0)
            }
            val json =
                JSONObject()
                    .put("count", nextCount)
                    .put("last_ms", nextLastMs)
                    .put("sources", JSONArray(sources))
            vault.put(KIND_ENCOUNTERED_VOCAB, id, json.toString().toByteArray(Charsets.UTF_8))
            changed = true
        }
        return changed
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

    private fun parseRecord(bytes: ByteArray): Pair<VocabEncounter, List<String>>? = runCatching {
        val json = JSONObject(bytes.toString(Charsets.UTF_8))
        val count = json.optInt("count", 0)
        val lastMs = json.optLong("last_ms", 0L)
        val arr = json.optJSONArray("sources")
        val sources =
            if (arr == null) emptyList()
            else List(arr.length()) { index -> arr.optString(index) }.filter { it.isNotEmpty() }
        if (count <= 0 || lastMs <= 0L) null
        else VocabEncounter(count = count, lastEncounteredAtMs = lastMs) to sources
    }
        .getOrNull()
}
