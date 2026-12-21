package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MessageAttachments
import co.fallsoft.vipi.media.VoiceTranscriptCache
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.json.JSONObject

/*
 * ChatMediaDrawerStore — constant-time encrypted secondary index for Vipi's per-chat Smart Media
 * & Link Drawer (1:1 and Groups).
 *
 * Ownership: Maintains HMAC-blinded category keys (`kind = "drawer-index"`), single-read per-chat
 * counts/watermarks (`kind = "drawer-counts"`), and a per-vault 32-byte HMAC secret
 * (`kind = "drawer-hmac-key"`) inside MessageVault.
 * Threading/persistence: All vault mutations run inside single atomic VaultStore transactions;
 * legacy backfill runs lazily newest-first in 40-message chunks yielding between transactions.
 * Security/failure invariants: SQLite keys never leak link categories in plaintext; entries store
 * compact pointer-only metadata (~200-450 B, zero raw image/audio bytes or full 32 KiB bodies);
 * deletion/leave/wipe purges atomically and invalidates in-flight backfill via a purge epoch.
 */
internal object ChatMediaDrawerStore {
    const val KIND_INDEX = "drawer-index"
    const val KIND_COUNTS = "drawer-counts"
    const val KIND_HMAC_KEY = "drawer-hmac-key"
    const val BACKFILL_CHUNK_SIZE = 40
    const val DEFAULT_PAGE_SIZE = 40

    private const val HMAC_KEY_ID = "v1"
    private const val MAX_TRACKED_PURGES = 512

    private val secureRandom = SecureRandom()
    private val purgeEpoch = AtomicLong(0L)
    private val globalPurgeEpoch = AtomicLong(0L)
    private val purgeLock = Any()
    private val purgedConversations =
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Long>?
            ): Boolean = size > MAX_TRACKED_PURGES
        }

    fun currentPurgeToken(): Long = purgeEpoch.get()

    fun bumpGlobalPurgeEpoch() {
        val token = purgeEpoch.incrementAndGet()
        globalPurgeEpoch.set(token)
        synchronized(purgeLock) { purgedConversations.clear() }
    }

    private fun isPurgedSince(scopeConv: String, startedAtToken: Long): Boolean {
        if (globalPurgeEpoch.get() > startedAtToken) return true
        val convToken = synchronized(purgeLock) { purgedConversations[scopeConv] } ?: return false
        return convToken > startedAtToken
    }

    /** Single-read counts & watermark lookup (`O(1)` — 1 vault read). */
    fun readCounts(vault: VaultStore, ref: ConversationRef): DrawerCountsState = vault.transaction {
        readCountsInTransaction(vault, ref)
    }

    fun readCountsInTransaction(vault: VaultStore, ref: ConversationRef): DrawerCountsState =
        vault.get(KIND_COUNTS, ref.storageKey)?.let(DrawerCountsState::parse)
            ?: DrawerCountsState.EMPTY

    fun bucketTokenInTransaction(vault: VaultStore, bucket: DrawerBucket): String =
        computeBucketToken(getOrCreateHmacKeyInTransaction(vault), bucket)

    internal fun computeBucketToken(hmacKey: ByteArray, bucket: DrawerBucket): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(hmacKey, "HmacSHA256")) }
        val digest =
            mac.doFinal("vipi.drawer.bucket.v1\u0000${bucket.wire}".toByteArray(Charsets.UTF_8))
        return buildString(8) {
            for (i in 0 until 4) append(
                String.format(Locale.ROOT, "%02x", digest[i].toInt() and 0xFF)
            )
        }
    }

    private fun getOrCreateHmacKeyInTransaction(vault: VaultStore): ByteArray {
        vault
            .get(KIND_HMAC_KEY, HMAC_KEY_ID)
            ?.takeIf { it.size == 32 }
            ?.let {
                return it
            }
        val fresh = ByteArray(32).also(secureRandom::nextBytes)
        vault.put(KIND_HMAC_KEY, HMAC_KEY_ID, fresh)
        return fresh
    }

    internal fun entryKey(
        scopeConv: String,
        bucketToken: String,
        timestampMs: Long,
        messageId: UUID,
        itemIndex: Int,
    ): String =
        "$scopeConv/$bucketToken/" +
            String.format(Locale.ROOT, "%019d", timestampMs.coerceAtLeast(0L)) +
            "/$messageId/" +
            String.format(Locale.ROOT, "%02d", itemIndex.coerceIn(0, 99))

    /** Live incremental indexing for 1:1 messages inside an existing vault transaction. */
    fun indexDirectMessageInTransaction(
        vault: VaultStore,
        peer: UUID,
        messageId: UUID,
        timestampMs: Long,
        outgoing: Boolean,
        senderId: UUID?,
        text: String,
        preview: LinkSnapshot? = null,
        attachments: List<AttachmentManifest> = emptyList(),
    ): Int {
        val candidates =
            DrawerEntryExtractor.extractDirectCandidates(
                messageId,
                timestampMs,
                outgoing,
                senderId,
                text,
                preview,
                attachments,
            )
        return writeCandidatesInTransaction(
            vault,
            ConversationRef.Direct(peer),
            candidates,
            historyKind = "history",
            historyPrefix = "$peer/",
        )
    }

    /**
     * Atomically removes drawer index rows for a replaced/deleted 1:1 message and decrements
     * `drawer-counts` so retrying a failed media/link message never leaves ghost rows or inflated
     * counts.
     */
    fun removeDirectMessageInTransaction(
        vault: VaultStore,
        peer: UUID,
        messageId: UUID,
        timestampMs: Long,
        outgoing: Boolean,
        senderId: UUID?,
        text: String,
        preview: LinkSnapshot? = null,
        attachments: List<AttachmentManifest> = emptyList(),
    ): Int {
        val candidates =
            DrawerEntryExtractor.extractDirectCandidates(
                messageId,
                timestampMs,
                outgoing,
                senderId,
                text,
                preview,
                attachments,
            )
        if (candidates.isEmpty()) return 0
        val hmacKey = vault.get(KIND_HMAC_KEY, HMAC_KEY_ID)?.takeIf { it.size == 32 } ?: return 0
        val ref = ConversationRef.Direct(peer)
        val existingCountsBytes = vault.get(KIND_COUNTS, ref.storageKey)
        val currentState = existingCountsBytes?.let(DrawerCountsState::parse)
        val updatedCounts = currentState?.let { LinkedHashMap(it.counts) }
        var removed = 0
        for (candidate in candidates) {
            val key =
                entryKey(
                    ref.storageKey,
                    computeBucketToken(hmacKey, candidate.bucket),
                    candidate.timestampMs,
                    candidate.messageId,
                    candidate.itemIndex,
                )
            if (vault.get(KIND_INDEX, key) != null) {
                vault.remove(KIND_INDEX, key)
                removed++
                if (updatedCounts != null) {
                    val nextCount = ((updatedCounts[candidate.bucket] ?: 0) - 1).coerceAtLeast(0)
                    if (nextCount == 0) updatedCounts.remove(candidate.bucket)
                    else updatedCounts[candidate.bucket] = nextCount
                }
            }
        }
        if (removed > 0 && currentState != null && updatedCounts != null) {
            vault.put(
                KIND_COUNTS,
                ref.storageKey,
                currentState.copy(counts = updatedCounts).encode(),
            )
        }
        return removed
    }

    /** Live incremental indexing for group messages inside an existing vault transaction. */
    fun indexGroupMessageInTransaction(vault: VaultStore, message: GroupMessage): Int {
        if (message.features.isNonTimelineEvent || message.delivery == GroupDelivery.WITHHELD)
            return 0
        val candidates = DrawerEntryExtractor.extractGroupCandidates(vault.account, message)
        return writeCandidatesInTransaction(
            vault,
            ConversationRef.Group(message.group),
            candidates,
            historyKind = GroupsStore.GROUP_HISTORY_KIND,
            historyPrefix = "${message.group}/",
        )
    }

    private fun writeCandidatesInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        candidates: List<DrawerEntry>,
        historyKind: String,
        historyPrefix: String,
    ): Int {
        val existingCountsBytes = vault.get(KIND_COUNTS, ref.storageKey)
        if (candidates.isEmpty()) {
            if (
                existingCountsBytes == null &&
                    vault.pageIDs(historyKind, historyPrefix, null, 2).size <= 1
            ) {
                vault.put(
                    KIND_COUNTS,
                    ref.storageKey,
                    DrawerCountsState(backfillComplete = true).encode(),
                )
            }
            return 0
        }
        val currentState =
            existingCountsBytes?.let(DrawerCountsState::parse)
                ?: DrawerCountsState(
                    backfillComplete = vault.pageIDs(historyKind, historyPrefix, null, 2).size <= 1
                )
        val hmacKey = getOrCreateHmacKeyInTransaction(vault)
        val updatedCounts = LinkedHashMap(currentState.counts)
        var added = 0
        for (candidate in candidates) {
            val key =
                entryKey(
                    ref.storageKey,
                    computeBucketToken(hmacKey, candidate.bucket),
                    candidate.timestampMs,
                    candidate.messageId,
                    candidate.itemIndex,
                )
            val existed = vault.get(KIND_INDEX, key) != null
            vault.put(KIND_INDEX, key, candidate.copy(key = key).encode())
            if (!existed) {
                updatedCounts[candidate.bucket] = (updatedCounts[candidate.bucket] ?: 0) + 1
                added++
            }
        }
        if (added > 0 || existingCountsBytes == null) {
            vault.put(
                KIND_COUNTS,
                ref.storageKey,
                currentState.copy(counts = updatedCounts).encode(),
            )
        }
        return added
    }

    /**
     * Lazily backfills up to [chunkSize] (default 40) older messages newest-first in one atomic
     * transaction, aborting cleanly if [startedAtToken] was invalidated by deletion or wipe.
     */
    fun backfillNextChunk(
        vault: VaultStore,
        ref: ConversationRef,
        chunkSize: Int = BACKFILL_CHUNK_SIZE,
        startedAtToken: Long = currentPurgeToken(),
    ): DrawerBackfillChunkResult {
        require(chunkSize in 1..100)
        return vault.transaction {
            if (isPurgedSince(ref.storageKey, startedAtToken)) {
                return@transaction DrawerBackfillChunkResult(
                    DrawerCountsState.EMPTY,
                    scannedMessages = 0,
                    addedEntries = 0,
                    complete = true,
                    abortedByPurge = true,
                )
            }
            val current = readCountsInTransaction(vault, ref)
            if (current.backfillComplete) {
                return@transaction DrawerBackfillChunkResult(current, 0, 0, complete = true)
            }

            val hmacKey = getOrCreateHmacKeyInTransaction(vault)
            val updatedCounts = LinkedHashMap(current.counts)
            var added = 0
            val pageKeys: List<String>

            when (ref) {
                is ConversationRef.Direct -> {
                    pageKeys =
                        vault.pageIDs("history", "${ref.peer}/", current.backfillCursor, chunkSize)
                    for (cursor in pageKeys) {
                        val candidates = readDirectCandidatesFromHistory(vault, ref.peer, cursor)
                        added +=
                            persistChunkCandidates(
                                vault,
                                ref.storageKey,
                                hmacKey,
                                candidates,
                                updatedCounts,
                            )
                    }
                }
                is ConversationRef.Group -> {
                    if (
                        !GroupsStore.ensureGroupHistoryBackfilledStepInTransaction(
                            vault,
                            ref.groupID,
                            chunkSize,
                        )
                    ) {
                        return@transaction DrawerBackfillChunkResult(
                            current,
                            scannedMessages = 0,
                            addedEntries = 0,
                            complete = false,
                        )
                    }
                    pageKeys =
                        vault.pageIDs(
                            GroupsStore.GROUP_HISTORY_KIND,
                            "${ref.groupID}/",
                            current.backfillCursor,
                            chunkSize,
                        )
                    for (cursor in pageKeys) {
                        val msg =
                            GroupsStore.readGroupHistoryMessageInTransaction(
                                vault,
                                ref.groupID,
                                cursor,
                            ) ?: continue
                        if (
                            msg.features.isNonTimelineEvent ||
                                msg.delivery == GroupDelivery.WITHHELD
                        )
                            continue
                        val candidates =
                            DrawerEntryExtractor.extractGroupCandidates(vault.account, msg)
                        added +=
                            persistChunkCandidates(
                                vault,
                                ref.storageKey,
                                hmacKey,
                                candidates,
                                updatedCounts,
                            )
                    }
                }
            }

            val complete = pageKeys.size < chunkSize
            val nextState =
                DrawerCountsState(
                    counts = updatedCounts,
                    backfillCursor =
                        if (complete) null else (pageKeys.lastOrNull() ?: current.backfillCursor),
                    backfillComplete = complete,
                )
            vault.put(KIND_COUNTS, ref.storageKey, nextState.encode())
            DrawerBackfillChunkResult(nextState, pageKeys.size, added, complete)
        }
    }

    /** Runs chunked newest-first backfill off-main, yielding between every 40-message chunk. */
    suspend fun backfillAll(
        vault: VaultStore,
        ref: ConversationRef,
        chunkSize: Int = BACKFILL_CHUNK_SIZE,
        onChunk: (DrawerCountsState) -> Unit = {},
    ): DrawerCountsState {
        val token = currentPurgeToken()
        var latest = withContext(Dispatchers.IO) { readCounts(vault, ref) }
        if (latest.backfillComplete) return latest
        while (!latest.backfillComplete) {
            currentCoroutineContext().ensureActive()
            val result =
                withContext(Dispatchers.IO) { backfillNextChunk(vault, ref, chunkSize, token) }
            if (result.abortedByPurge) return DrawerCountsState.EMPTY
            latest = result.state
            onChunk(latest)
            if (result.complete) break
            yield()
        }
        return latest
    }

    /**
     * Constant-time `O(limit)` pagination for one [bucket] or merged `"All"` (`bucket == null`).
     */
    fun pageEntries(
        vault: VaultStore,
        ref: ConversationRef,
        bucket: DrawerBucket? = null,
        cursors: Map<DrawerBucket, String?> = emptyMap(),
        limit: Int = DEFAULT_PAGE_SIZE,
        blockedSenders: Set<UUID> = emptySet(),
    ): DrawerPage {
        require(limit in 1..100)
        return vault.transaction {
            if (vault.get(KIND_HMAC_KEY, HMAC_KEY_ID) == null) {
                return@transaction DrawerPage(emptyList(), cursors, false)
            }
            val hmacKey = getOrCreateHmacKeyInTransaction(vault)
            if (bucket != null) {
                pageSingleBucket(
                    vault,
                    ref,
                    hmacKey,
                    bucket,
                    cursors[bucket],
                    limit,
                    blockedSenders,
                )
            } else {
                pageAllBuckets(vault, ref, hmacKey, cursors, limit, blockedSenders)
            }
        }
    }

    /** Local search across drawer entries and cached offline voice transcripts. */
    fun searchEntries(
        vault: VaultStore,
        ref: ConversationRef,
        query: String,
        bucket: DrawerBucket? = null,
        blockedSenders: Set<UUID> = emptySet(),
        senderName: (DrawerEntry) -> String? = { null },
        limit: Int = DEFAULT_PAGE_SIZE,
        maxScanned: Int = 600,
    ): List<DrawerEntry> {
        val matches = mutableListOf<DrawerEntry>()
        var cursors = emptyMap<DrawerBucket, String?>()
        var scanned = 0
        while (matches.size < limit && scanned < maxScanned) {
            val page = pageEntries(vault, ref, bucket, cursors, DEFAULT_PAGE_SIZE, blockedSenders)
            if (page.entries.isEmpty()) break
            scanned += page.entries.size
            val transcripts = readCachedVoiceTranscripts(vault, page.entries)
            for (entry in page.entries) {
                if (
                    SmartLinkClassifier.matchesQuery(
                        query = query,
                        title = entry.title,
                        host = entry.host,
                        serviceLabel = entry.serviceLabel,
                        subtype = entry.subtype,
                        snippet = entry.snippet,
                        senderName = senderName(entry),
                        transcript = entry.attachmentId?.let { transcripts[it] },
                    )
                ) {
                    matches += entry
                    if (matches.size >= limit) break
                }
            }
            if (!page.hasMore) break
            cursors = page.nextCursors
        }
        return matches
    }

    /** Point-lookup resolution of [AttachmentManifest]s for a page of media drawer entries. */
    fun resolveAttachmentManifests(
        vault: VaultStore,
        entries: List<DrawerEntry>,
        ref: ConversationRef? = null,
    ): Map<UUID, AttachmentManifest> {
        val neededByMessage =
            entries
                .mapNotNull { entry ->
                    entry.attachmentId?.let { Triple(entry.messageId, it, entry.key) }
                }
                .groupBy({ it.first }, { it.second to it.third })
        if (neededByMessage.isEmpty()) return emptyMap()
        return vault.transaction {
            val resolved = LinkedHashMap<UUID, AttachmentManifest>()
            for ((msgId, items) in neededByMessage) {
                val idSet = items.mapTo(HashSet()) { it.first }
                val groupId =
                    (ref as? ConversationRef.Group)?.groupID
                        ?: items
                            .firstOrNull { it.second.startsWith("group:") }
                            ?.second
                            ?.removePrefix("group:")
                            ?.substringBefore('/')
                            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                for (manifest in readMessageAttachments(vault, msgId, groupId)) {
                    if (manifest.id in idSet) resolved[manifest.id] = manifest
                }
            }
            resolved
        }
    }

    /** Point-lookup resolution of cached offline voice note transcripts for Voice drawer cards. */
    fun readCachedVoiceTranscripts(
        vault: VaultStore,
        entries: List<DrawerEntry>,
    ): Map<UUID, String> {
        val ids =
            entries
                .filter { it.bucket == DrawerBucket.VOICE }
                .mapNotNull { it.attachmentId }
                .distinct()
        if (ids.isEmpty()) return emptyMap()
        return vault.transaction {
            val transcripts = LinkedHashMap<UUID, String>()
            for (id in ids) {
                VoiceTranscriptCache.readInTransaction(vault, id.toString())
                    ?.fullText
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { transcripts[id] = it }
            }
            transcripts
        }
    }

    /** Atomically removes all drawer index rows and counts for [ref] inside an open transaction. */
    fun purgeConversationInTransaction(vault: VaultStore, ref: ConversationRef) {
        for (key in collectPrefixedKeys(vault, KIND_INDEX, "${ref.storageKey}/")) {
            vault.remove(KIND_INDEX, key)
        }
        vault.remove(KIND_COUNTS, ref.storageKey)
        val token = purgeEpoch.incrementAndGet()
        synchronized(purgeLock) { purgedConversations[ref.storageKey] = token }
    }

    fun purgeAll(vault: VaultStore) = vault.transaction { purgeAllInTransaction(vault) }

    fun purgeAllInTransaction(vault: VaultStore) {
        for (kind in listOf(KIND_INDEX, KIND_COUNTS, KIND_HMAC_KEY)) {
            for (id in vault.ids(kind)) vault.remove(kind, id)
        }
        bumpGlobalPurgeEpoch()
    }

    private fun pageSingleBucket(
        vault: VaultStore,
        ref: ConversationRef,
        hmacKey: ByteArray,
        bucket: DrawerBucket,
        before: String?,
        limit: Int,
        blockedSenders: Set<UUID>,
    ): DrawerPage {
        val prefix = "${ref.storageKey}/${computeBucketToken(hmacKey, bucket)}/"
        val collected = mutableListOf<DrawerEntry>()
        var cursor = before
        var moreAvailable = false
        var rounds = 0
        while (collected.size < limit && rounds < 4) {
            rounds++
            val fetchLimit = (limit - collected.size).coerceIn(1, 100)
            val keys = vault.pageIDs(KIND_INDEX, prefix, cursor, fetchLimit)
            if (keys.isEmpty()) {
                moreAvailable = false
                break
            }
            for (key in keys) {
                cursor = key
                val entry =
                    vault.get(KIND_INDEX, key)?.let { DrawerEntry.parse(key, it) } ?: continue
                if (entry.bucket != bucket) continue
                if (entry.senderId != null && entry.senderId in blockedSenders) continue
                collected += entry
                if (collected.size >= limit) break
            }
            moreAvailable = keys.size == fetchLimit
            if (!moreAvailable) break
        }
        return DrawerPage(
            collected,
            if (cursor != null) mapOf(bucket to cursor) else emptyMap(),
            moreAvailable,
        )
    }

    private data class CandidateKey(
        val bucket: DrawerBucket,
        val key: String,
        val sortSuffix: String,
    )

    private fun pageAllBuckets(
        vault: VaultStore,
        ref: ConversationRef,
        hmacKey: ByteArray,
        cursors: Map<DrawerBucket, String?>,
        limit: Int,
        blockedSenders: Set<UUID>,
    ): DrawerPage {
        val counts = readCountsInTransaction(vault, ref)
        val bucketsToQuery = counts.populatedBuckets.ifEmpty { DrawerBucket.displayOrder }
        val fetchedPerBucket = LinkedHashMap<DrawerBucket, List<String>>()
        val bucketMightHaveMore = HashSet<DrawerBucket>()
        val candidates = mutableListOf<CandidateKey>()

        for (bucket in bucketsToQuery) {
            val prefix = "${ref.storageKey}/${computeBucketToken(hmacKey, bucket)}/"
            val keys = vault.pageIDs(KIND_INDEX, prefix, cursors[bucket], limit)
            fetchedPerBucket[bucket] = keys
            if (keys.size == limit) bucketMightHaveMore += bucket
            for (key in keys) candidates += CandidateKey(bucket, key, key.removePrefix(prefix))
        }
        candidates.sortWith(compareByDescending { it.sortSuffix })

        val nextCursors = LinkedHashMap(cursors)
        val consumedByBucket = HashMap<DrawerBucket, Int>()
        val results = mutableListOf<DrawerEntry>()
        for (c in candidates) {
            if (results.size >= limit) break
            nextCursors[c.bucket] = c.key
            consumedByBucket[c.bucket] = (consumedByBucket[c.bucket] ?: 0) + 1
            val entry =
                vault.get(KIND_INDEX, c.key)?.let { DrawerEntry.parse(c.key, it) } ?: continue
            if (entry.bucket != c.bucket) continue
            if (entry.senderId != null && entry.senderId in blockedSenders) continue
            results += entry
        }
        val hasMore = fetchedPerBucket.any { (bucket, keys) ->
            val consumed = consumedByBucket[bucket] ?: 0
            consumed < keys.size || (consumed == keys.size && bucket in bucketMightHaveMore)
        }
        return DrawerPage(results, nextCursors, hasMore)
    }

    private fun persistChunkCandidates(
        vault: VaultStore,
        scopeConv: String,
        hmacKey: ByteArray,
        candidates: List<DrawerEntry>,
        updatedCounts: MutableMap<DrawerBucket, Int>,
    ): Int {
        var added = 0
        for (c in candidates) {
            val key =
                entryKey(
                    scopeConv,
                    computeBucketToken(hmacKey, c.bucket),
                    c.timestampMs,
                    c.messageId,
                    c.itemIndex,
                )
            if (vault.get(KIND_INDEX, key) == null) {
                vault.put(KIND_INDEX, key, c.copy(key = key).encode())
                updatedCounts[c.bucket] = (updatedCounts[c.bucket] ?: 0) + 1
                added++
            }
        }
        return added
    }

    private fun readDirectCandidatesFromHistory(
        vault: VaultStore,
        peer: UUID,
        cursor: String,
    ): List<DrawerEntry> {
        val refJson =
            vault.get("history", cursor)?.let {
                runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
            } ?: return emptyList()
        val kind = refJson.optString("kind")
        val idStr = refJson.optString("id")
        val msgBytes = if (kind.isNotEmpty() && idStr.isNotEmpty()) vault.get(kind, idStr) else null
        if (msgBytes == null) return emptyList()
        return when (kind) {
            "incoming",
            "outgoing" -> {
                val saved =
                    runCatching { StoredChat.parse(msgBytes) }.getOrNull() ?: return emptyList()
                if (saved.features.isNonTimelineEvent) return emptyList()
                val outgoing = kind == "outgoing"
                DrawerEntryExtractor.extractDirectCandidates(
                    saved.envelope.id,
                    saved.envelope.createdAt,
                    outgoing,
                    if (outgoing) vault.account else peer,
                    saved.text,
                    saved.features.preview,
                    saved.attachments,
                )
            }
            "draft" -> {
                val draft =
                    runCatching { DraftChat.parse(msgBytes) }.getOrNull() ?: return emptyList()
                if (draft.features.isNonTimelineEvent) return emptyList()
                DrawerEntryExtractor.extractDirectCandidates(
                    draft.id,
                    draft.createdAt,
                    true,
                    vault.account,
                    draft.text,
                    draft.features.preview,
                    draft.attachments,
                )
            }
            "imported" -> {
                val row =
                    runCatching { JSONObject(msgBytes.toString(Charsets.UTF_8)) }.getOrNull()
                        ?: return emptyList()
                val msgId =
                    runCatching { UUID.fromString(row.getString("id")) }.getOrNull()
                        ?: return emptyList()
                val outgoing = row.optString("direction") == "outgoing"
                DrawerEntryExtractor.extractDirectCandidates(
                    msgId,
                    row.optLong("sent_at_ms", 0L),
                    outgoing,
                    if (outgoing) vault.account else peer,
                    row.optString("text"),
                    null,
                    emptyList(),
                )
            }
            else -> emptyList()
        }
    }

    private fun readMessageAttachments(
        vault: VaultStore,
        messageId: UUID,
        groupId: UUID? = null,
    ): List<AttachmentManifest> {
        val id = messageId.toString()
        if (groupId != null) {
            vault.get("group-message", "$groupId/$id")?.let { bytes ->
                return runCatching {
                        MessageAttachments.parse(JSONObject(bytes.toString(Charsets.UTF_8)))
                    }
                    .getOrDefault(emptyList())
            }
        }
        vault.get("incoming", id)?.let {
            return runCatching { StoredChat.parse(it).attachments }.getOrDefault(emptyList())
        }
        vault.get("outgoing", id)?.let {
            return runCatching { StoredChat.parse(it).attachments }.getOrDefault(emptyList())
        }
        vault.get("draft", id)?.let {
            return runCatching { DraftChat.parse(it).attachments }.getOrDefault(emptyList())
        }
        return emptyList()
    }

    private fun collectPrefixedKeys(vault: VaultStore, kind: String, prefix: String): List<String> {
        val keys = mutableListOf<String>()
        var before: String? = null
        while (true) {
            val page = vault.pageIDs(kind, prefix, before, 100)
            if (page.isEmpty()) break
            keys += page
            if (page.size < 100) break
            before = page.last()
        }
        return keys
    }
}
