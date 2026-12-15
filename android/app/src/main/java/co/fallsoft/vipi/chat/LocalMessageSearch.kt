package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.BilingualSearchMatcher
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslation
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** Encrypted message candidate along with its owning conversation key and original text. */
internal data class SearchableMessage(
    val conversationKey: String,
    val messageId: String,
    val originalText: String,
    val title: String = "",
)

/**
 * Bilingual local search over encrypted vault messages AND cached local translations/immersion
 * texts (`"incremental-message"` & `"full-message-review"`). Plaintext indexes never touch
 * unencrypted preferences or public storage.
 */
internal object LocalMessageSearch {
    private val cachedNamespaces = listOf("incremental-message", "full-message-review")
    internal const val MAX_CACHED_TRANSLATION_SCAN = 400
    internal const val INBOX_MESSAGES_PER_CONVERSATION = 50

    fun readCachedTranslationsByOriginal(
        vault: VaultStore?,
        maxEntries: Int = MAX_CACHED_TRANSLATION_SCAN,
        checkCancelled: () -> Unit = {},
    ): Map<String, List<FullMessageTranslation>> {
        if (vault == null) return emptyMap()
        return vault.transaction {
            readCachedTranslationsInTransaction(vault, maxEntries, checkCancelled)
        }
    }

    fun readCachedTranslationsInTransaction(
        vault: VaultStore,
        maxEntries: Int = MAX_CACHED_TRANSLATION_SCAN,
        checkCancelled: () -> Unit = {},
    ): Map<String, List<FullMessageTranslation>> {
        val grouped = LinkedHashMap<String, MutableList<FullMessageTranslation>>()
        var scanned = 0
        for (namespace in cachedNamespaces) {
            var before: String? = null
            while (scanned < maxEntries) {
                checkCancelled()
                val pageLimit = minOf(100, maxEntries - scanned).coerceAtLeast(1)
                val page = vault.pageIDs(namespace, "", before, pageLimit)
                if (page.isEmpty()) break
                for (cacheKey in page) {
                    checkCancelled()
                    val bytes = vault.get(namespace, cacheKey) ?: continue
                    val parsed = parseTranslation(bytes) ?: continue
                    grouped.getOrPut(parsed.original) { mutableListOf() } += parsed
                    scanned++
                    if (scanned >= maxEntries) break
                }
                if (page.size < pageLimit) break
                before = page.last()
            }
        }
        return grouped
    }

    private fun parseTranslation(bytes: ByteArray): FullMessageTranslation? =
        try {
            FullMessageTranslation.parse(JSONObject(bytes.toString(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }

    fun candidatesFor(
        originalText: String,
        cachedByOriginal: Map<String, List<FullMessageTranslation>>,
        title: String = "",
        live: FullMessageTranslation? = null,
    ): List<String?> = buildList {
        if (title.isNotBlank()) add(title)
        add(originalText)
        val cached = cachedByOriginal[originalText].orEmpty()
        for (entry in cached) {
            appendTranslationCandidates(this, entry)
        }
        if (live != null) appendTranslationCandidates(this, live)
    }

    fun searchMessages(
        vault: VaultStore?,
        query: String,
        messages: List<SearchableMessage>,
        liveTranslation: ((String, String) -> FullMessageTranslation?)? = null,
    ): List<SearchableMessage> {
        if (BilingualSearchMatcher.normalize(query).isEmpty()) return messages
        val cached = readCachedTranslationsByOriginal(vault)
        return messages.filter { item ->
            val candidates =
                candidatesFor(
                    originalText = item.originalText,
                    cachedByOriginal = cached,
                    title = item.title,
                    live = liveTranslation?.invoke(item.messageId, item.originalText),
                )
            BilingualSearchMatcher.matches(query, candidates)
        }
    }

    fun matchingConversationKeys(
        vault: VaultStore?,
        query: String,
        conversationTitles: Map<String, String>,
        directMessagesByPeer: Map<UUID, List<ChatItem>>,
        groupMessagesById: Map<UUID, List<GroupMessage>>,
        liveTranslation: ((ConversationRef, String, String) -> FullMessageTranslation?)? = null,
        checkCancelled: () -> Unit = {},
    ): Set<String> {
        if (BilingualSearchMatcher.normalize(query).isEmpty()) return conversationTitles.keys
        checkCancelled()
        val matched = linkedSetOf<String>()
        for ((key, title) in conversationTitles) {
            checkCancelled()
            if (BilingualSearchMatcher.matches(query, title)) {
                matched += key
            }
        }
        val remainingDirect = directMessagesByPeer.filterKeys { it.toString() !in matched }
        val remainingGroups = groupMessagesById.filterKeys { "group-$it" !in matched }
        if (remainingDirect.isEmpty() && remainingGroups.isEmpty()) return matched
        val cached = readCachedTranslationsByOriginal(vault, checkCancelled = checkCancelled)
        for ((peer, items) in remainingDirect) {
            checkCancelled()
            val convKey = peer.toString()
            val ref = ConversationRef.Direct(peer)
            val title = conversationTitles[convKey].orEmpty()
            val hits = items.any { msg ->
                checkCancelled()
                val live = liveTranslation?.invoke(ref, msg.id.toString(), msg.text)
                val attachmentSignals =
                    if (msg.attachments.isNotEmpty())
                        ConversationSearch.readAttachmentSignals(vault, msg.attachments)
                    else ConversationSearch.AttachmentSignals()
                val signals =
                    ConversationSearch.collectSignals(
                        text = msg.text,
                        preview = msg.features.preview,
                        cachedByOriginal = cached,
                        liveTranslation = live,
                        attachmentSignals = attachmentSignals,
                    )
                val candidates = buildList {
                    if (title.isNotBlank()) add(title)
                    addAll(signals.allCandidates())
                }
                BilingualSearchMatcher.matches(query, candidates)
            }
            if (hits) matched += convKey
        }
        for ((groupId, items) in remainingGroups) {
            checkCancelled()
            val convKey = "group-$groupId"
            val ref = ConversationRef.Group(groupId)
            val title = conversationTitles[convKey].orEmpty()
            val hits = items.any { msg ->
                checkCancelled()
                val live = liveTranslation?.invoke(ref, msg.renderID, msg.text)
                val signals =
                    ConversationSearch.collectSignals(
                        text = msg.text,
                        preview = msg.features.preview,
                        cachedByOriginal = cached,
                        liveTranslation = live,
                        attachmentSignals = ConversationSearch.AttachmentSignals(),
                    )
                val candidates = buildList {
                    if (title.isNotBlank()) add(title)
                    addAll(signals.allCandidates())
                }
                BilingualSearchMatcher.matches(query, candidates)
            }
            if (hits) matched += convKey
        }
        return matched
    }

    suspend fun filterInboxEntriesSuspend(
        chat: ChatSession,
        groups: GroupsSession?,
        query: String,
        rows: List<InboxEntry>,
        acceptedThreads: List<ChatThread>,
        activeGroups: List<GroupSnapshot>,
        summaries: Map<UUID, Pair<GroupMessage?, Int>>,
    ): Set<String>? {
        val context = currentCoroutineContext()
        return filterInboxEntries(
            chat = chat,
            groups = groups,
            query = query,
            rows = rows,
            acceptedThreads = acceptedThreads,
            activeGroups = activeGroups,
            summaries = summaries,
            checkCancelled = { context.ensureActive() },
        )
    }

    fun filterInboxEntries(
        chat: ChatSession,
        groups: GroupsSession?,
        query: String,
        rows: List<InboxEntry>,
        acceptedThreads: List<ChatThread>,
        activeGroups: List<GroupSnapshot>,
        summaries: Map<UUID, Pair<GroupMessage?, Int>>,
        checkCancelled: () -> Unit = {},
    ): Set<String>? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        checkCancelled()
        val titles = rows.associate { row ->
            when (row) {
                is InboxEntry.Direct -> row.key to chat.name(row.thread.peer)
                is InboxGroup -> row.key to row.group.title
            }
        }
        val ownersByRef = rows.associate { row ->
            val ref =
                when (row) {
                    is InboxEntry.Direct -> ConversationRef.Direct(row.thread.peer)
                    is InboxGroup -> ConversationRef.Group(row.group.id)
                }
            ref to chat.sessionTranslations.translationFor(ref)
        }
        val directMessages = acceptedThreads.associate { thread ->
            checkCancelled()
            val msgs =
                chat.sessionHistory?.messages(thread.peer, limit = INBOX_MESSAGES_PER_CONVERSATION)
                    ?: listOfNotNull(thread.latest)
            thread.peer to msgs
        }
        val groupMessages = activeGroups.associate { group ->
            checkCancelled()
            val msgs =
                groups
                    ?.store
                    ?.pageMessages(group.id, before = null, limit = INBOX_MESSAGES_PER_CONVERSATION)
                    ?.map { it.second } ?: listOfNotNull(summaries[group.id]?.first)
            group.id to msgs
        }
        return matchingConversationKeys(
            vault = chat.streakVault,
            query = trimmed,
            conversationTitles = titles,
            directMessagesByPeer = directMessages,
            groupMessagesById = groupMessages,
            liveTranslation = { ref, id, text -> ownersByRef[ref]?.state(id, text)?.value },
            checkCancelled = checkCancelled,
        )
    }

    private fun appendTranslationCandidates(
        out: MutableList<String?>,
        entry: FullMessageTranslation,
    ) {
        out += entry.practiceText
        out += entry.meaningText
        out += entry.practiceReading
        for (word in entry.words.orEmpty()) {
            out += word.source
            out += word.target
            out += word.reading
        }
    }
}
