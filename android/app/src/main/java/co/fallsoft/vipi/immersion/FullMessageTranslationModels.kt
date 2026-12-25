package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.readings.FullMessageReadingFailure
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

/**
 * Immutable mixed-message snapshot. Raw original is never rewritten by the display or persisted in
 * place of the authenticated message. Word snapshots record only complete native equivalents at
 * exact source ranges.
 */
enum class ImmersionMode {
    NEW_WORD,
    FULL_MESSAGES,
}

internal data class FullMessageTranslation(
    val original: String,
    val practiceText: String,
    val meaningText: String,
    val inputLanguage: String,
    val practiceLanguage: String,
    val meaningLanguage: String,
    val practiceReading: String? = null,
    val readingPolicy: String? = null,
    val readingStatus: FullMessageReadingStatus? = null,
    val readingFailure: FullMessageReadingFailure? = null,
    val words: List<WordReplacement>? = null,
    val mode: ImmersionMode = ImmersionMode.NEW_WORD,
) {
    fun json() =
        JSONObject()
            .put("original", original)
            .put("practice", practiceText)
            .put("meaning", meaningText)
            .put("input_language", inputLanguage)
            .put("practice_language", practiceLanguage)
            .put("meaning_language", meaningLanguage)
            .put("reading", practiceReading ?: JSONObject.NULL)
            .put("reading_policy", readingPolicy ?: JSONObject.NULL)
            .put(
                "words",
                words?.let { list -> JSONArray().apply { list.forEach { put(it.json()) } } }
                    ?: JSONObject.NULL,
            )
            .put("reading_status", readingStatus?.name ?: JSONObject.NULL)
            .put("reading_failure", readingFailure?.name ?: JSONObject.NULL)
            .put("mode", mode.name)
            .put("policy", if (mode == ImmersionMode.FULL_MESSAGES) FULL_POLICY else POLICY)

    companion object {
        const val POLICY = "incremental-word-growth-1"
        const val FULL_POLICY = "full-message-original-hold-1"

        fun parse(value: JSONObject): FullMessageTranslation {
            val mode = ImmersionMode.valueOf(value.optString("mode", ImmersionMode.NEW_WORD.name))
            require(
                value.getString("policy") ==
                    if (mode == ImmersionMode.FULL_MESSAGES) FULL_POLICY else POLICY
            )
            val guide = value.opt("reading") as? String
            val failure =
                FullMessageReadingFailure.entries.firstOrNull {
                    it.name == value.optString("reading_failure")
                }
            val status =
                FullMessageReadingStatus.entries
                    .firstOrNull { it.name == value.optString("reading_status") }
                    ?.takeIf {
                        when (it) {
                            FullMessageReadingStatus.NOT_NEEDED -> guide == null && failure == null
                            FullMessageReadingStatus.AVAILABLE ->
                                !guide.isNullOrBlank() &&
                                    guide != value.getString("practice") &&
                                    failure == null
                            FullMessageReadingStatus.UNAVAILABLE -> guide == null && failure != null
                        }
                    }
            // Unknown/invalid reading metadata needs a reading-only migration;
            // it must not invalidate an otherwise complete model translation.
            return FullMessageTranslation(
                    value.getString("original"),
                    value.getString("practice"),
                    value.getString("meaning"),
                    value.getString("input_language"),
                    value.getString("practice_language"),
                    value.getString("meaning_language"),
                    guide,
                    value.opt("reading_policy") as? String,
                    status,
                    failure.takeIf { status != null },
                    (value.opt("words") as? JSONArray)?.let { WordReplacement.parse(it) },
                    mode,
                )
                .also {
                    require(it.practiceText.isNotBlank() && it.meaningText.isNotBlank())
                    require(it.mode != ImmersionMode.FULL_MESSAGES || it.words == null)
                    if (it.words != null)
                        require(
                            WordReplacement.compose(it.original, it.words, reading = false) ==
                                it.practiceText
                        )
                    else
                        require(
                            it.mode == ImmersionMode.FULL_MESSAGES ||
                                (it.inputLanguage == it.practiceLanguage &&
                                    (it.practiceText == it.original ||
                                        (!MessageSegmentation.containsNonLatinLetters(
                                            it.original
                                        ) &&
                                            MessageSegmentation.containsLetters(
                                                it.practiceText,
                                                it.practiceLanguage,
                                            ))))
                        )
                }
        }

        fun key(
            id: String,
            original: String,
            source: String,
            target: String,
            mode: ImmersionMode = ImmersionMode.NEW_WORD,
            inputLanguage: String? = null,
        ): String =
            MessageDigest.getInstance("SHA-256")
                .digest(
                    buildList {
                            add(if (mode == ImmersionMode.FULL_MESSAGES) FULL_POLICY else POLICY)
                            add(id)
                            add(original)
                            add(source)
                            add(target)
                            if (inputLanguage != null) add(inputLanguage)
                        }
                        .joinToString("\u0000")
                        .toByteArray(Charsets.UTF_8)
                )
                .joinToString("") { "%02x".format(it) }

        fun overrideKey(
            id: String,
            original: String,
            source: String,
            target: String,
        ): String =
            MessageDigest.getInstance("SHA-256")
                .digest(
                    listOf(id, original, source, target)
                        .joinToString("\u0000")
                        .toByteArray(Charsets.UTF_8)
                )
                .joinToString("") { "%02x".format(it) }
    }
}

/**
 * Derived text uses the same encrypted, account-owned store as its message. No source text or model
 * output is placed in preferences/public caches.
 */
internal class FullMessageTranslationStore(private val vault: VaultStore) {
    fun vocabulary() = IntroducedWords(vault)

    /**
     * History backups carry originals, not vocabulary/index keys. Imported history can reuse words
     * already learned here but never manufacture new progress. A collision/corrupt import must fail
     * before model selection.
     */
    fun mayIntroduce(id: String, text: String): Boolean {
        val uuid = runCatching { UUID.fromString(id) }.getOrNull() ?: return true
        require(uuid.toString() == id)
        return vault.transaction {
            val bytes = vault.get("imported", id) ?: return@transaction true
            val row = JSONObject(bytes.toString(Charsets.UTF_8))
            require(row.getString("id") == id && row.getString("text") == text) {
                "Imported history identity conflicts with message"
            }
            false
        }
    }

    /** Returns `true` when [id] belongs to an imported `.vipihistory` archive (quota-exempt). */
    fun isImportedMessage(id: String): Boolean = vault.readTransaction {
        vault.get("imported", id) != null
    }

    /**
     * Returns `true` when [id] already has any persisted immersion record (Shallow or Deep), so
     * Shallow↔Deep mode toggles on already-immersed messages never double-count quota.
     */
    fun hasAnyImmersionRecord(id: String): Boolean = vault.readTransaction {
        vault.pageIDs(KIND_MSG_INDEX, "$id/", null, 1).isNotEmpty()
    }

    /**
     * Records that [messageId] was already immersed (e.g., via `LiveComposerLens` outgoing seed).
     */
    fun recordImmersedMarker(messageId: String) = vault.transaction {
        updateIndexMigrationStateBeforeWriteInTransaction(vault, hasMessageId = true)
        vault.put(KIND_MSG_INDEX, "$messageId/immersed-marker/v1", byteArrayOf(1))
    }

    fun plan(key: String): WordMessagePlan? = vault.transaction {
        vault.get("word-message-plan", key)?.let {
            WordMessagePlan.parse(JSONObject(it.toString(Charsets.UTF_8)))
        }
    }

    fun removeEmptyPlan(key: String, planKey: String) = vault.transaction {
        val existing =
            vault.get("word-message-plan", planKey)?.let {
                WordMessagePlan.parse(JSONObject(it.toString(Charsets.UTF_8)))
            }
        if (existing != null && existing.words != null && existing.words.isEmpty()) {
            vault.remove("word-message-plan", planKey)
            vault.remove("incremental-message", key)
        }
    }

    fun commit(
        key: String,
        planKey: String,
        value: FullMessageTranslation,
        marker: WordMessagePlan,
        addition: IntroducedWord?,
        words: IntroducedWords,
        messageId: String? = null,
    ) {
        val encounteredChanged = vault.transaction {
            check(vault.get("word-message-plan", planKey) == null) {
                "Immutable progression plan already committed"
            }
            updateIndexMigrationStateBeforeWriteInTransaction(
                vault,
                hasMessageId = messageId != null,
            )
            if (addition != null) words.commit(addition)
            vault.put(
                "word-message-plan",
                planKey,
                marker.json().toString().toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "incremental-message",
                key,
                value.json().toString().toByteArray(Charsets.UTF_8),
            )
            if (messageId != null) {
                vault.put(KIND_MSG_INDEX, "$messageId/word-message-plan/$planKey", byteArrayOf(1))
                vault.put(KIND_MSG_INDEX, "$messageId/incremental-message/$key", byteArrayOf(1))
            }
            words.recordCommittedWordsInTransaction(planKey, value)
        }
        if (encounteredChanged) EncounteredVocabStore.bumpRevision()
    }

    fun read(key: String, mode: ImmersionMode = ImmersionMode.NEW_WORD): FullMessageTranslation? =
        vault.transaction {
            vault
                .get(
                    if (mode == ImmersionMode.FULL_MESSAGES) "full-message-review"
                    else "incremental-message",
                    key,
                )
                ?.let { FullMessageTranslation.parse(JSONObject(it.toString(Charsets.UTF_8))) }
        }

    fun write(key: String, value: FullMessageTranslation, messageId: String? = null) =
        vault.transaction {
            updateIndexMigrationStateBeforeWriteInTransaction(
                vault,
                hasMessageId = messageId != null,
            )
            val namespace =
                if (value.mode == ImmersionMode.FULL_MESSAGES) "full-message-review"
                else "incremental-message"
            vault.put(namespace, key, value.json().toString().toByteArray(Charsets.UTF_8))
            if (messageId != null) {
                vault.put(KIND_MSG_INDEX, "$messageId/$namespace/$key", byteArrayOf(1))
            }
        }

    fun inputLanguage(key: String): String? = vault.transaction {
        vault.get("message-input-language", key)?.toString(Charsets.UTF_8)
    }

    fun saveInputLanguage(key: String, language: String?, messageId: String? = null) =
        vault.transaction {
            if (language == null) {
                vault.remove("message-input-language", key)
                if (messageId != null) vault.remove(KIND_OVERRIDE_INDEX, "$messageId/$key")
            } else {
                updateIndexMigrationStateBeforeWriteInTransaction(
                    vault,
                    hasMessageId = messageId != null,
                )
                vault.put("message-input-language", key, language.toByteArray(Charsets.UTF_8))
                if (messageId != null) {
                    vault.put(KIND_OVERRIDE_INDEX, "$messageId/$key", byteArrayOf(1))
                }
            }
        }

    companion object {
        const val KIND_MSG_INDEX = "translation-msg-index"
        const val KIND_OVERRIDE_INDEX = "translation-override-index"
        private const val KIND_META = "translation-meta"
        private const val META_INDEX_MIGRATED = "index-v2-clean"

        private fun hasAnyLegacyTranslationEntriesInTransaction(vault: VaultStore): Boolean =
            vault.ids("incremental-message").isNotEmpty() ||
                vault.ids("full-message-review").isNotEmpty() ||
                vault.ids("word-message-plan").isNotEmpty() ||
                vault.ids("message-input-language").isNotEmpty()

        private fun updateIndexMigrationStateBeforeWriteInTransaction(
            vault: VaultStore,
            hasMessageId: Boolean,
        ) {
            if (!hasMessageId) {
                vault.remove(KIND_META, META_INDEX_MIGRATED)
                return
            }
            if (
                vault.get(KIND_META, META_INDEX_MIGRATED) == null &&
                    !hasAnyLegacyTranslationEntriesInTransaction(vault)
            ) {
                vault.put(KIND_META, META_INDEX_MIGRATED, byteArrayOf(1))
            }
        }

        private fun collectPrefixedKeys(
            vault: VaultStore,
            kind: String,
            prefix: String,
        ): List<String> {
            val out = mutableListOf<String>()
            var before: String? = null
            while (true) {
                val page = vault.pageIDs(kind, prefix, before, 100)
                if (page.isEmpty()) break
                out += page
                if (page.size < 100) break
                before = page.last()
            }
            return out
        }

        fun purgeMessagesInTransaction(vault: VaultStore, removedTexts: Map<String, String>) {
            if (removedTexts.isEmpty()) return
            val indexedHandledIds = HashSet<String>()
            for (id in removedTexts.keys) {
                val msgIndexKeys = collectPrefixedKeys(vault, KIND_MSG_INDEX, "$id/")
                if (msgIndexKeys.isNotEmpty()) {
                    indexedHandledIds += id
                    for (idxKey in msgIndexKeys) {
                        val rest = idxKey.removePrefix("$id/")
                        val sep = rest.indexOf('/')
                        if (sep > 0 && sep + 1 < rest.length) {
                            vault.remove(rest.substring(0, sep), rest.substring(sep + 1))
                        }
                        vault.remove(KIND_MSG_INDEX, idxKey)
                    }
                }
                val overrideKeys = collectPrefixedKeys(vault, KIND_OVERRIDE_INDEX, "$id/")
                for (idxKey in overrideKeys) {
                    val oKey = idxKey.removePrefix("$id/")
                    if (oKey.isNotEmpty()) vault.remove("message-input-language", oKey)
                    vault.remove(KIND_OVERRIDE_INDEX, idxKey)
                }
            }
            // Pre-migration vaults may hold unindexed legacy translation/plan/override rows for
            // messages that also have newly indexed rows; keep running legacy cleanup across all
            // removed IDs until migration completes (zero unindexed rows remain).
            val indexMigrated = vault.get(KIND_META, META_INDEX_MIGRATED) != null
            val legacyRemoved =
                if (!indexMigrated || indexedHandledIds.isEmpty()) removedTexts
                else removedTexts.filterKeys { it !in indexedHandledIds }
            if (legacyRemoved.isEmpty()) return

            val idsByText = mutableMapOf<String, MutableList<String>>()
            val idsByHash = mutableMapOf<String, MutableList<String>>()
            for ((id, text) in legacyRemoved) {
                idsByText.getOrPut(text) { mutableListOf() } += id
                idsByHash.getOrPut(WordMessagePlan.hash(text)) { mutableListOf() } += id
            }
            val observedPairs = linkedSetOf<Pair<String, String>>()
            for (namespace in listOf("incremental-message", "full-message-review")) {
                val mode =
                    if (namespace == "full-message-review") ImmersionMode.FULL_MESSAGES
                    else ImmersionMode.NEW_WORD
                for (cacheKey in vault.ids(namespace)) {
                    val json =
                        vault.get(namespace, cacheKey)?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        } ?: continue
                    val original = json.optString("original")
                    val candidateIds = idsByText[original] ?: continue
                    val source = json.optString("meaning_language")
                    val target = json.optString("practice_language")
                    val input = json.optString("input_language").takeIf { it.isNotEmpty() }
                    if (source.isEmpty() || target.isEmpty()) continue
                    val matches = candidateIds.any { id ->
                        cacheKey ==
                            FullMessageTranslation.key(id, original, source, target, mode) ||
                            (input != null &&
                                cacheKey ==
                                    FullMessageTranslation.key(
                                        id,
                                        original,
                                        source,
                                        target,
                                        mode,
                                        input,
                                    )) ||
                            cacheKey ==
                                FullMessageTranslation.key(
                                    id,
                                    original,
                                    source,
                                    target,
                                    mode,
                                    source,
                                ) ||
                            cacheKey ==
                                FullMessageTranslation.key(
                                    id,
                                    original,
                                    source,
                                    target,
                                    mode,
                                    target,
                                )
                    }
                    if (matches) {
                        vault.remove(namespace, cacheKey)
                        observedPairs += source to target
                    }
                }
            }
            val indexSecret = vault.get("word-index", "key-v1")
            for (planKey in vault.ids("word-message-plan")) {
                val json =
                    vault.get("word-message-plan", planKey)?.let {
                        runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                    } ?: continue
                val hash = json.optString("original_hash")
                val candidateIds = idsByHash[hash] ?: continue
                val source = json.optString("meaning_language")
                val target = json.optString("target")
                val input = json.optString("input").takeIf { it.isNotEmpty() }
                if (source.isEmpty() || target.isEmpty()) continue
                val matches = candidateIds.any { id ->
                    planKey == computePlanKey(indexSecret, id, hash, source, target, null) ||
                        (input != null &&
                            planKey ==
                                computePlanKey(indexSecret, id, hash, source, target, input)) ||
                        planKey == computePlanKey(indexSecret, id, hash, source, target, source) ||
                        planKey == computePlanKey(indexSecret, id, hash, source, target, target)
                }
                if (matches) {
                    vault.remove("word-message-plan", planKey)
                    observedPairs += source to target
                }
            }
            val existingOverrides = vault.ids("message-input-language").toSet()
            if (existingOverrides.isNotEmpty()) {
                val activeLanguages = linkedSetOf<String>()
                activeLanguages += "en"
                for (convKey in vault.ids("conversation-language")) {
                    vault
                        .get("conversation-language", convKey)
                        ?.toString(Charsets.UTF_8)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { activeLanguages += it }
                }
                val pairs = buildSet {
                    addAll(observedPairs)
                    val bounded = activeLanguages.take(8)
                    for (src in bounded) {
                        for (dst in bounded) {
                            if (src != dst) add(src to dst)
                        }
                    }
                }
                for ((id, text) in legacyRemoved) {
                    for ((src, dst) in pairs) {
                        val oKey = FullMessageTranslation.overrideKey(id, text, src, dst)
                        if (oKey in existingOverrides) vault.remove("message-input-language", oKey)
                    }
                }
            }
            if (!indexMigrated && !hasAnyLegacyTranslationEntriesInTransaction(vault)) {
                vault.put(KIND_META, META_INDEX_MIGRATED, byteArrayOf(1))
            }
        }

        private fun computePlanKey(
            secret: ByteArray?,
            id: String,
            textHash: String,
            source: String,
            target: String,
            inputLanguage: String?,
        ): String {
            val value = buildList {
                add(id)
                add(textHash)
                add(source)
                add(target)
                if (inputLanguage != null) add(inputLanguage)
            }
                .joinToString("\u0000")
            val plain = "word-message-plan-v1\u0000$value"
            if (secret == null) return plain
            return Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(secret, "HmacSHA256"))
                doFinal(plain.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            }
        }
    }
}

internal enum class MessageTranslationPhase {
    PREPARING,
    TRANSLATING,
    READY,
    FAILED,
    QUOTA_PAUSED,
}

internal data class MessageTranslationState(
    val phase: MessageTranslationPhase,
    val value: FullMessageTranslation? = null,
    val failure: String? = null,
)

/**
 * Identity/direction are advisory; every message reaches the translator even when language
 * identification is uncertain, short, or unsupported.
 */
internal interface MessageTranslationLanguage : AutoCloseable {
    suspend fun identify(text: String): String?

    suspend fun identifyPossible(text: String): List<Pair<String, Float>> =
        listOfNotNull(identify(text)?.let { it to 1.0f })

    /**
     * Preserves raw BCP-47 tags (including `-Latn` Romanized tags such as `hi-Latn`, `ru-Latn`,
     * `ar-Latn`) BEFORE canonical base-code stripping so the Romanized script shield can act.
     */
    suspend fun identifyPossibleRaw(text: String): List<Pair<String, Float>> =
        identifyPossible(text)
}

internal class NativeMessageTranslationLanguage : MessageTranslationLanguage {
    private val client =
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.01f).build()
        )

    override suspend fun identify(text: String): String? {
        val code = client.identifyPossibleLanguages(text).await().firstOrNull() ?: return null
        if (RomanizedScriptShield.parseExplicitLatnBase(code.languageTag) != null) return null
        return if (code.confidence >= 0.8f) translationCode(code.languageTag) else null
    }

    override suspend fun identifyPossibleRaw(text: String): List<Pair<String, Float>> {
        return client
            .identifyPossibleLanguages(text)
            .await()
            .filter { it.languageTag != "und" }
            .sortedByDescending { it.confidence }
            .map { it.languageTag to it.confidence }
    }

    override suspend fun identifyPossible(text: String): List<Pair<String, Float>> {
        return client
            .identifyPossibleLanguages(text)
            .await()
            .mapNotNull { candidate ->
                if (RomanizedScriptShield.parseExplicitLatnBase(candidate.languageTag) != null)
                    return@mapNotNull null
                translationCode(candidate.languageTag)?.let { it to candidate.confidence }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, scores) -> scores.max() }
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    override fun close() = client.close()
}
