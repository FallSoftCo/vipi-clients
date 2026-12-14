package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID

/*
 * SavedMessageStore — encrypted local-only bookmarks ("Save for Later") and reminder timestamps
 * persisted in MessageVault under `kind = "saved-message"`.
 *
 * Ownership: Stores compact SavedMessageRecord rows keyed by `"<conversationKey>/<messageId>"`.
 * Security/failure invariants: Zero server state; atomically purged on conversation deletion,
 * group leave, and account deletion; blocked senders are filtered out on group queries.
 */
internal object SavedMessageStore {
    const val VAULT_KIND = "saved-message"

    fun read(vault: VaultStore, ref: ConversationRef, messageId: UUID): SavedMessageRecord? =
        vault.transaction {
            readInTransaction(vault, ref, messageId)
        }

    fun readInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        messageId: UUID,
    ): SavedMessageRecord? {
        val key = SavedMessageRecord.keyFor(ref.storageKey, messageId.toString())
        val bytes = vault.get(VAULT_KIND, key) ?: return null
        return SavedMessageRecord.parseJson(bytes.toString(Charsets.UTF_8))
    }

    fun isSaved(vault: VaultStore, ref: ConversationRef, messageId: UUID): Boolean =
        read(vault, ref, messageId)?.bookmarked == true

    fun save(
        vault: VaultStore,
        ref: ConversationRef,
        messageId: UUID,
        senderId: UUID?,
        excerpt: String,
        messageTimestampMs: Long,
        savedAtMs: Long = System.currentTimeMillis(),
    ): SavedMessageRecord = vault.transaction {
        val existing = readInTransaction(vault, ref, messageId)
        val record =
            SavedMessageRecord(
                conversationKey = ref.storageKey,
                messageId = messageId.toString(),
                senderId = senderId?.toString() ?: existing?.senderId,
                excerpt = SavedMessageRecord.truncateExcerpt(excerpt),
                messageTimestampMs = messageTimestampMs.coerceAtLeast(0L),
                savedAtMs = savedAtMs.coerceAtLeast(0L),
                bookmarked = true,
                reminderAtMs = existing?.reminderAtMs,
            )
        vault.put(VAULT_KIND, record.storageKey, record.encodeJson().toByteArray(Charsets.UTF_8))
        record
    }

    fun unsave(vault: VaultStore, ref: ConversationRef, messageId: UUID) = vault.transaction {
        val existing = readInTransaction(vault, ref, messageId) ?: return@transaction
        if (existing.reminderAtMs != null) {
            val updated = existing.copy(bookmarked = false)
            vault.put(
                VAULT_KIND,
                updated.storageKey,
                updated.encodeJson().toByteArray(Charsets.UTF_8),
            )
        } else {
            vault.remove(VAULT_KIND, existing.storageKey)
        }
    }

    /** Toggles bookmark state and returns `true` when the message is now saved. */
    fun toggleSave(
        vault: VaultStore,
        ref: ConversationRef,
        messageId: UUID,
        senderId: UUID?,
        excerpt: String,
        messageTimestampMs: Long,
        savedAtMs: Long = System.currentTimeMillis(),
    ): Boolean = vault.transaction {
        val existing = readInTransaction(vault, ref, messageId)
        if (existing?.bookmarked == true) {
            if (existing.reminderAtMs != null) {
                val updated = existing.copy(bookmarked = false)
                vault.put(
                    VAULT_KIND,
                    updated.storageKey,
                    updated.encodeJson().toByteArray(Charsets.UTF_8),
                )
            } else {
                vault.remove(VAULT_KIND, existing.storageKey)
            }
            false
        } else {
            val record =
                SavedMessageRecord(
                    conversationKey = ref.storageKey,
                    messageId = messageId.toString(),
                    senderId = senderId?.toString() ?: existing?.senderId,
                    excerpt = SavedMessageRecord.truncateExcerpt(excerpt),
                    messageTimestampMs = messageTimestampMs.coerceAtLeast(0L),
                    savedAtMs = savedAtMs.coerceAtLeast(0L),
                    bookmarked = true,
                    reminderAtMs = existing?.reminderAtMs,
                )
            vault.put(
                VAULT_KIND,
                record.storageKey,
                record.encodeJson().toByteArray(Charsets.UTF_8),
            )
            true
        }
    }

    /** Records a local reminder trigger timestamp without forcing bookmark state on. */
    fun setReminder(
        vault: VaultStore,
        ref: ConversationRef,
        messageId: UUID,
        senderId: UUID?,
        excerpt: String,
        messageTimestampMs: Long,
        reminderAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): SavedMessageRecord = vault.transaction {
        val existing = readInTransaction(vault, ref, messageId)
        val record =
            SavedMessageRecord(
                conversationKey = ref.storageKey,
                messageId = messageId.toString(),
                senderId = senderId?.toString() ?: existing?.senderId,
                excerpt =
                    existing?.excerpt?.takeIf { it.isNotBlank() }
                        ?: SavedMessageRecord.truncateExcerpt(excerpt),
                messageTimestampMs =
                    existing?.messageTimestampMs ?: messageTimestampMs.coerceAtLeast(0L),
                savedAtMs = existing?.savedAtMs ?: nowMs.coerceAtLeast(0L),
                bookmarked = existing?.bookmarked ?: false,
                reminderAtMs = reminderAtMs.coerceAtLeast(1L),
            )
        vault.put(VAULT_KIND, record.storageKey, record.encodeJson().toByteArray(Charsets.UTF_8))
        record
    }

    fun clearReminder(vault: VaultStore, ref: ConversationRef, messageId: UUID) =
        vault.transaction {
            val existing = readInTransaction(vault, ref, messageId) ?: return@transaction
            if (existing.bookmarked) {
                val updated = existing.copy(reminderAtMs = null)
                vault.put(
                    VAULT_KIND,
                    updated.storageKey,
                    updated.encodeJson().toByteArray(Charsets.UTF_8),
                )
            } else {
                vault.remove(VAULT_KIND, existing.storageKey)
            }
        }

    fun listSaved(
        vault: VaultStore,
        ref: ConversationRef,
        blockedSenders: Set<UUID> = emptySet(),
    ): List<SavedMessageRecord> = vault.transaction {
        val blockedStrings = blockedSenders.mapTo(HashSet()) { it.toString() }
        collectConversationKeysInTransaction(vault, ref)
            .mapNotNull { key ->
                vault.get(VAULT_KIND, key)?.let {
                    SavedMessageRecord.parseJson(it.toString(Charsets.UTF_8))
                }
            }
            .filter { record ->
                record.bookmarked && (record.senderId == null || record.senderId !in blockedStrings)
            }
            .sortedWith(
                compareByDescending<SavedMessageRecord> { it.savedAtMs }
                    .thenByDescending { it.messageTimestampMs }
            )
    }

    fun savedCount(
        vault: VaultStore,
        ref: ConversationRef,
        blockedSenders: Set<UUID> = emptySet(),
    ): Int = listSaved(vault, ref, blockedSenders).size

    fun savedMessageIds(vault: VaultStore, ref: ConversationRef): Set<UUID> = vault.transaction {
        collectConversationKeysInTransaction(vault, ref)
            .mapNotNull { key ->
                val record =
                    vault.get(VAULT_KIND, key)?.let {
                        SavedMessageRecord.parseJson(it.toString(Charsets.UTF_8))
                    }
                if (record?.bookmarked == true)
                    runCatching { UUID.fromString(record.messageId) }.getOrNull()
                else null
            }
            .toSet()
    }

    fun purgeConversationInTransaction(vault: VaultStore, ref: ConversationRef): Int {
        val keys = collectConversationKeysInTransaction(vault, ref)
        for (key in keys) vault.remove(VAULT_KIND, key)
        return keys.size
    }

    fun purgeAllInTransaction(vault: VaultStore): Int {
        val ids = vault.ids(VAULT_KIND)
        for (id in ids) vault.remove(VAULT_KIND, id)
        return ids.size
    }

    private fun collectConversationKeysInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
    ): List<String> {
        val prefix = "${ref.storageKey}/"
        val keys = mutableListOf<String>()
        var before: String? = null
        while (true) {
            val page = vault.pageIDs(VAULT_KIND, prefix, before, 100)
            if (page.isEmpty()) break
            keys += page
            if (page.size < 100) break
            before = page.last()
        }
        return keys
    }
}
