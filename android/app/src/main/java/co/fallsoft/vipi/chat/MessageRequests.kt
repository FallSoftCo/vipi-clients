package co.fallsoft.vipi.chat

import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.SenderKeyRotationReason
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import co.fallsoft.vipi.media.VoiceTranscriptCache
import co.fallsoft.vipi.media.VoiceWaveformCache
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.sounds.CustomSoundGcTrigger
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * MessageRequests — client-side message-request trust state machine, privacy guards, and atomic
 * local thread deletion.
 *
 * Ownership: Classifies direct peers into accepted vs pending message requests solely from local
 * encrypted MessageVault state, enforces zero-knowledge privacy gates (no read receipts, typing,
 * auto-downloaded media, or lock-screen previews while pending), and performs atomic conversation
 * erasure without disturbing Signal ratchet sessions.
 * Threading/persistence: All vault reads/mutations execute inside atomic VaultStore transactions.
 * Security/failure invariants: Untrusted peers fail closed for activity events, sealed delivery
 * receipts, media loading, avatars, and notification previews; local deletion preserves Signal
 * sessions, server-dequeue receipts, and block records.
 */
internal enum class RequestFilterMode {
    ALL,
    NO_ACCOUNT,
}

internal object BulkTriageRules {
    const val MAX_BATCH_BLOCK_USER_IDS = 100
    const val BATCH_BLOCK_PATH = "/v1/blocks/batch"
    const val HISTORY_BUSY_MESSAGE = "Conversation backup in progress"

    data class BatchBlockResult(
        val blocked: Set<UUID> = emptySet(),
        val unavailable: Set<UUID> = emptySet(),
        val skippedSelf: Set<UUID> = emptySet(),
    ) {
        val localBlockTargets: Set<UUID>
            get() = blocked + unavailable
    }

    fun isHistoryBusyError(error: Throwable): Boolean =
        error is IllegalStateException && error.message == HISTORY_BUSY_MESSAGE

    fun chunkBatchBlockUserIds(
        userIds: Collection<UUID>,
        selfId: UUID? = null,
        maxChunkSize: Int = MAX_BATCH_BLOCK_USER_IDS,
    ): List<List<UUID>> {
        require(maxChunkSize in 1..MAX_BATCH_BLOCK_USER_IDS)
        val deduped = LinkedHashSet<UUID>()
        for (id in userIds) {
            if (id != selfId) deduped += id
        }
        return if (deduped.isEmpty()) emptyList() else deduped.chunked(maxChunkSize)
    }

    fun parseBatchBlockResponse(json: JSONObject): BatchBlockResult =
        BatchBlockResult(
            blocked = parseUuidArray(json.optJSONArray("blocked")),
            unavailable = parseUuidArray(json.optJSONArray("unavailable")),
            skippedSelf = parseUuidArray(json.optJSONArray("skipped_self")),
        )

    private fun parseUuidArray(array: JSONArray?): Set<UUID> {
        if (array == null) return emptySet()
        val out = LinkedHashSet<UUID>()
        for (i in 0 until array.length()) {
            val raw = array.optString(i).takeIf { it.isNotBlank() } ?: continue
            runCatching { UUID.fromString(raw) }.getOrNull()?.let { out += it }
        }
        return out
    }

    fun hasGuestPeers(peers: Iterable<UUID>, contacts: Map<UUID, ChatProfile>): Boolean =
        peers.any {
            contacts[it]?.isGuest == true
        }

    fun filterRequestThreads(
        requests: List<ChatThread>,
        query: String,
        filter: RequestFilterMode,
        contacts: Map<UUID, ChatProfile>,
        nameProvider: (UUID) -> String,
    ): List<ChatThread> {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        return requests.filter { thread ->
            if (filter == RequestFilterMode.NO_ACCOUNT && contacts[thread.peer]?.isGuest != true) {
                return@filter false
            }
            if (trimmed.isEmpty()) return@filter true
            val name = nameProvider(thread.peer).lowercase(Locale.ROOT)
            val handle = contacts[thread.peer]?.username?.lowercase(Locale.ROOT).orEmpty()
            val preview = thread.latest?.text?.lowercase(Locale.ROOT).orEmpty()
            trimmed in name || trimmed in handle || trimmed in preview
        }
    }

    suspend fun blockPeersBatchWithTransport(
        rawPeers: Collection<UUID>,
        selfId: UUID?,
        maxChunkSize: Int = MAX_BATCH_BLOCK_USER_IDS,
        requestBatch: suspend (List<UUID>) -> JSONObject,
        requestSingleFallback: suspend (UUID) -> Boolean,
        onChunkConfirmed: suspend (BatchBlockResult) -> Unit = {},
    ): BatchBlockResult {
        val chunks = chunkBatchBlockUserIds(rawPeers, selfId, maxChunkSize)
        if (chunks.isEmpty()) return BatchBlockResult()
        val blocked = LinkedHashSet<UUID>()
        val unavailable = LinkedHashSet<UUID>()
        val skippedSelf = LinkedHashSet<UUID>()
        for (chunk in chunks) {
            val chunkResult =
                executeBlockChunk(chunk, requestBatch, requestSingleFallback, onChunkConfirmed)
            blocked += chunkResult.blocked
            unavailable += chunkResult.unavailable
            skippedSelf += chunkResult.skippedSelf
        }
        return BatchBlockResult(blocked, unavailable, skippedSelf)
    }

    private suspend fun executeBlockChunk(
        chunk: List<UUID>,
        requestBatch: suspend (List<UUID>) -> JSONObject,
        requestSingleFallback: suspend (UUID) -> Boolean,
        onChunkConfirmed: suspend (BatchBlockResult) -> Unit,
    ): BatchBlockResult =
        try {
            val parsed = parseBatchBlockResponse(requestBatch(chunk))
            onChunkConfirmed(parsed)
            parsed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ServiceFailure) {
            if (failure.status != 404 && failure.status != 405) throw failure
            executeSingleBlockFallback(chunk, requestSingleFallback, onChunkConfirmed)
        }

    private suspend fun executeSingleBlockFallback(
        chunk: List<UUID>,
        requestSingleFallback: suspend (UUID) -> Boolean,
        onChunkConfirmed: suspend (BatchBlockResult) -> Unit,
    ): BatchBlockResult {
        val blocked = LinkedHashSet<UUID>()
        val unavailable = LinkedHashSet<UUID>()
        try {
            for (peer in chunk) {
                if (requestSingleFallback(peer)) blocked += peer else unavailable += peer
            }
            return BatchBlockResult(blocked = blocked, unavailable = unavailable)
        } finally {
            if (blocked.isNotEmpty() || unavailable.isNotEmpty()) {
                withContext(NonCancellable) {
                    onChunkConfirmed(BatchBlockResult(blocked = blocked, unavailable = unavailable))
                }
            }
        }
    }
}

internal object MessageRequests {
    const val RECORD_ACCEPTED = "accepted-peer"
    const val RECORD_HAS_OUTGOING = "peer-has-outgoing"
    private const val RECORD_NO_OUTGOING_CURSOR = "peer-no-outgoing"

    data class DeletedConversation(
        val attachments: List<AttachmentManifest>,
        val removedMessages: Int,
        val removedTexts: Map<String, String> = emptyMap(),
    )

    fun markAcceptedInTransaction(vault: VaultStore, peer: UUID) {
        if (peer == vault.account) return
        vault.put(RECORD_ACCEPTED, peer.toString(), byteArrayOf(1))
        vault.remove(RECORD_NO_OUTGOING_CURSOR, peer.toString())
    }

    fun markHasOutgoingInTransaction(vault: VaultStore, peer: UUID) {
        if (peer == vault.account) return
        val key = peer.toString()
        if (vault.get(RECORD_HAS_OUTGOING, key) == null) {
            vault.put(RECORD_HAS_OUTGOING, key, byteArrayOf(1))
        }
        vault.remove(RECORD_NO_OUTGOING_CURSOR, key)
    }

    fun accept(vault: VaultStore, peer: UUID) {
        vault.transaction { markAcceptedInTransaction(vault, peer) }
    }

    fun acceptBatchInTransaction(vault: VaultStore, peers: Collection<UUID>) {
        for (peer in peers) markAcceptedInTransaction(vault, peer)
    }

    fun isBlockedInTransaction(vault: VaultStore, peer: UUID): Boolean =
        vault.get("blocked", peer.toString()) != null

    private fun collectDraftRecipientsInTransaction(vault: VaultStore): Set<UUID> {
        val recipients = HashSet<UUID>()
        for (id in vault.ids("draft")) {
            val draft =
                vault.get("draft", id)?.let { runCatching { DraftChat.parse(it) }.getOrNull() }
                    ?: continue
            if (!draft.features.isNonTimelineEvent) {
                recipients += draft.recipient
            }
        }
        return recipients
    }

    private fun hasTimelineDraftInTransaction(vault: VaultStore, peer: UUID): Boolean {
        for (id in vault.ids("draft")) {
            val draft =
                vault.get("draft", id)?.let { runCatching { DraftChat.parse(it) }.getOrNull() }
                    ?: continue
            if (draft.recipient == peer && !draft.features.isNonTimelineEvent) return true
        }
        return false
    }

    fun hasOutgoingHistoryInTransaction(
        vault: VaultStore,
        peer: UUID,
        memoize: Boolean = false,
        preloadedDraftRecipients: (() -> Set<UUID>)? = null,
    ): Boolean {
        val key = peer.toString()
        if (vault.get(RECORD_HAS_OUTGOING, key) != null) return true
        val scannedUpTo = vault.get(RECORD_NO_OUTGOING_CURSOR, key)?.toString(Charsets.UTF_8)
        val prefix = "$key/"
        var before: String? = null
        var newestCursor: String? = null
        var reachedWatermark = false
        while (!reachedWatermark) {
            val page = vault.pageIDs("history", prefix, before, 100)
            if (page.isEmpty()) break
            if (newestCursor == null) newestCursor = page.first()
            for (cursor in page) {
                if (scannedUpTo != null && cursor <= scannedUpTo) {
                    reachedWatermark = true
                    break
                }
                val bytes = vault.get("history", cursor) ?: continue
                val ref =
                    runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
                        ?: continue
                val kind = ref.optString("kind")
                if (kind == "outgoing" || kind == "draft") {
                    if (memoize) markHasOutgoingInTransaction(vault, peer)
                    return true
                }
                if (kind == "imported") {
                    val id = ref.optString("id")
                    val imported =
                        vault.get("imported", id)?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        }
                    if (
                        imported?.optString("direction") == "outgoing" ||
                            imported?.optBoolean("outgoing") == true
                    ) {
                        if (memoize) markHasOutgoingInTransaction(vault, peer)
                        return true
                    }
                }
            }
            if (page.size < 100) break
            before = page.last()
        }
        // Fallback for any queued outgoing draft not yet indexed into history.
        val hasTimelineDraft =
            if (preloadedDraftRecipients != null) {
                peer in preloadedDraftRecipients()
            } else {
                hasTimelineDraftInTransaction(vault, peer)
            }
        if (hasTimelineDraft) {
            if (memoize) markHasOutgoingInTransaction(vault, peer)
            return true
        }
        if (memoize && newestCursor != null && newestCursor != scannedUpTo) {
            vault.put(
                RECORD_NO_OUTGOING_CURSOR,
                key,
                newestCursor.toByteArray(Charsets.UTF_8),
            )
        }
        return false
    }

    fun isTrustedInTransaction(
        vault: VaultStore,
        peer: UUID,
        memoize: Boolean = false,
        preloadedDraftRecipients: (() -> Set<UUID>)? = null,
    ): Boolean {
        if (peer == vault.account) return true
        val key = peer.toString()
        if (vault.get(RECORD_ACCEPTED, key) != null) return true
        if (vault.get(RECORD_HAS_OUTGOING, key) != null) {
            if (memoize) markAcceptedInTransaction(vault, peer)
            return true
        }
        if (vault.get("invited-thread", key) != null) return true
        val thread =
            vault.get("thread", key)?.let {
                runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
            }
        if (thread != null && thread.optString("latest").isEmpty()) return true
        if (
            hasOutgoingHistoryInTransaction(
                vault,
                peer,
                memoize = memoize,
                preloadedDraftRecipients = preloadedDraftRecipients,
            )
        ) {
            if (memoize) markAcceptedInTransaction(vault, peer)
            return true
        }
        return false
    }

    fun isTrusted(vault: VaultStore, peer: UUID, memoize: Boolean = false): Boolean =
        vault.transaction {
            isTrustedInTransaction(vault, peer, memoize = memoize)
        }

    fun hasHistoryInTransaction(vault: VaultStore, peer: UUID): Boolean =
        vault.pageIDs("history", "$peer/", null, 1).isNotEmpty()

    fun isMessageRequestInTransaction(
        vault: VaultStore,
        peer: UUID,
        memoize: Boolean = false,
    ): Boolean {
        if (peer == vault.account) return false
        if (isBlockedInTransaction(vault, peer)) return false
        if (isTrustedInTransaction(vault, peer, memoize = memoize)) return false
        return hasHistoryInTransaction(vault, peer)
    }

    fun isMessageRequest(vault: VaultStore, peer: UUID): Boolean = vault.transaction {
        isMessageRequestInTransaction(vault, peer, memoize = true)
    }

    fun classifyPeersInTransaction(
        vault: VaultStore,
        threads: List<ChatThread>,
        blocked: Set<UUID>,
    ): Pair<Set<UUID>, Set<UUID>> {
        val accepted = linkedSetOf<UUID>()
        for (id in vault.ids(RECORD_ACCEPTED)) {
            runCatching { UUID.fromString(id) }.getOrNull()?.let { accepted += it }
        }
        for (id in vault.ids("invited-thread")) {
            runCatching { UUID.fromString(id) }.getOrNull()?.let { accepted += it }
        }
        var cachedDraftRecipients: Set<UUID>? = null
        val draftRecipients: () -> Set<UUID> = {
            cachedDraftRecipients
                ?: collectDraftRecipientsInTransaction(vault).also { cachedDraftRecipients = it }
        }
        val pending = linkedSetOf<UUID>()
        for (thread in threads) {
            val peer = thread.peer
            if (peer == vault.account || peer in accepted) continue
            if (
                isTrustedInTransaction(
                    vault,
                    peer,
                    memoize = true,
                    preloadedDraftRecipients = draftRecipients,
                )
            ) {
                accepted += peer
            } else if (
                peer !in blocked && (thread.latest != null || hasHistoryInTransaction(vault, peer))
            ) {
                pending += peer
            }
        }
        return accepted to pending
    }

    fun partitionThreads(
        threads: List<ChatThread>,
        blockedPeers: Set<UUID>,
        acceptedPeers: Set<UUID>,
        pendingRequestPeers: Set<UUID>,
    ): Pair<List<ChatThread>, List<ChatThread>> {
        val accepted = mutableListOf<ChatThread>()
        val requests = mutableListOf<ChatThread>()
        for (thread in threads) {
            val peer = thread.peer
            when {
                peer in blockedPeers -> if (peer in acceptedPeers) accepted += thread
                peer in pendingRequestPeers -> requests += thread
                else -> accepted += thread
            }
        }
        return accepted to requests
    }

    fun isActivityEligible(
        vault: VaultStore,
        peer: UUID,
        ready: Boolean,
        closed: Boolean,
        needsReauthentication: Boolean,
        blockedPeers: Set<UUID>,
        peersNeedingRecovery: Set<UUID>,
    ): Boolean {
        if (
            !ready ||
                closed ||
                needsReauthentication ||
                peer in blockedPeers ||
                peer in peersNeedingRecovery
        )
            return false
        return isTrusted(vault, peer, memoize = true)
    }

    fun buildNotificationDeliveryInTransaction(
        vault: VaultStore,
        peer: UUID,
        notificationPreviews: Boolean,
        protectedStorageAvailable: Boolean,
        sanitizePreview: (String) -> String? = PushDelivery::previewLine,
        attachmentLabel: (AttachmentKind) -> String? = { null },
    ): ChatSession.NotificationDelivery? {
        val key = peer.toString()
        if (ChatListPrefsStore.isMutedInTransaction(vault, peer)) return null
        val thread = vault.get("thread", key) ?: return null
        val summary = JSONObject(thread.toString(Charsets.UTF_8))
        // Old receipts predate dismissal tracking. Wait for a genuine new
        // arrival instead of reconstructing an alert on upgrade.
        if (summary.optInt("unread") <= 0 || !summary.optBoolean("notificationDeliveryTracked"))
            return null
        val id = summary.optString("notificationMessage").takeIf { it.isNotEmpty() } ?: return null
        val pending = vault.get("posted-notification", key)?.toString(Charsets.UTF_8) != id
        val trusted = isTrustedInTransaction(vault, peer, memoize = true)
        val messageRequest = !trusted && !isBlockedInTransaction(vault, peer)
        if (!protectedStorageAvailable) {
            return ChatSession.NotificationDelivery(
                id = id,
                pending = pending,
                preview = null,
                isMessageRequest = messageRequest,
            )
        }
        val message = vault.get("incoming", id)?.let(StoredChat::parse) ?: return null
        if (
            message.seen ||
                message.silent ||
                message.state != "delivered" ||
                message.envelope.sender != peer ||
                message.envelope.recipient != vault.account ||
                message.envelope.id.toString() != id ||
                EtiquetteHoldStore.isMessageHeldInTransaction(
                    vault,
                    peer,
                    isGroup = false,
                    messageId = message.envelope.id,
                )
        )
            return null
        if (messageRequest) {
            // Never expose an unaccepted sender's message text preview on alerts/lock screen.
            return ChatSession.NotificationDelivery(
                id = id,
                pending = pending,
                preview = null,
                originalForImmersion = null,
                isMessageRequest = true,
            )
        }
        val consent = vault.get("local", "notification-previews")?.toString(Charsets.UTF_8)
        val previewsAllowed =
            notificationPreviews &&
                consent != null &&
                consent == summary.optString("notificationConsent")
        val (preview, originalForImmersion) =
            if (previewsAllowed) {
                resolveNotificationPreview(
                    text = message.text,
                    attachments = message.attachments,
                    attachmentLabel = attachmentLabel,
                    sanitizePreview = sanitizePreview,
                )
            } else null to null
        return ChatSession.NotificationDelivery(
            id = id,
            pending = pending,
            preview = preview,
            originalForImmersion = originalForImmersion,
            isMessageRequest = false,
            isCallMe = message.features.callMe?.action == CallMeAction.REQUEST,
            isReply = message.features.reply != null,
        )
    }

    fun deleteConversation(
        vault: VaultStore,
        peer: UUID,
        removeContact: Boolean = true,
    ): DeletedConversation = vault.transaction {
        deleteConversationInTransaction(vault, peer, removeContact)
    }

    fun deleteConversationInTransaction(
        vault: VaultStore,
        peer: UUID,
        removeContact: Boolean = true,
    ): DeletedConversation =
        deleteConversationsInTransaction(
            vault = vault,
            peers = setOf(peer),
            keepContactsFor = if (removeContact) emptySet() else setOf(peer),
        )

    /**
     * Single-pass O(M) batch erasure for [peers] inside an open transaction. Scans each global
     * vault table (`draft`, `outgoing`, `incoming`, `imported`, `sealed-delivery-receipt`,
     * `read-pending`, translation caches, and peer-context sent ledgers) at most once regardless of
     * peer count. Intentionally preserves Signal ratchet/identity state, opaque `receipt` rows, and
     * `blocked` markers.
     */
    fun deleteConversationsInTransaction(
        vault: VaultStore,
        peers: Set<UUID>,
        keepContactsFor: Set<UUID> = emptySet(),
        skipAlreadyBlockedWipe: Set<UUID> = emptySet(),
    ): DeletedConversation {
        if (peers.isEmpty()) return DeletedConversation(emptyList(), 0)
        val peerKeysLower = peers.mapTo(HashSet()) { it.toString().lowercase(Locale.ROOT) }
        val attachments = mutableListOf<AttachmentManifest>()
        val removedIds = linkedSetOf<String>()
        val removedTexts = linkedMapOf<String, String>()

        // 1. Remove history rows per peer (prefix scan) and collect message metadata.
        for (peer in peers) {
            removePeerHistoryInTransaction(vault, peer, attachments, removedIds, removedTexts)
        }
        // 2. Scan each global message table once across all target peers.
        sweepGlobalMessagesForPeers(
            vault = vault,
            peers = peers,
            peerKeysLower = peerKeysLower,
            attachments = attachments,
            removedIds = removedIds,
            removedTexts = removedTexts,
        )
        // 3. Remove per-message auxiliary ledger records (preserving opaque "receipt" rows).
        removeAuxiliaryMessageRecords(vault, removedIds)
        // 4. Sweep sealed receipts & read-pending markers once across all target peers.
        purgePeersReceiptMarkersInTransaction(vault, peers, peerKeysLower)
        // 5. Purge derivative plaintext translation caches and word plans once.
        FullMessageTranslationStore.purgeMessagesInTransaction(vault, removedTexts)
        // 6. Remove voice drafts and purge attachment caches once.
        for (peer in peers) {
            vault.get(VoiceDrafts.RECORD, peer.toString())?.let { bytes ->
                runCatching { AttachmentManifest.parse(JSONObject(bytes.toString(Charsets.UTF_8))) }
                    .getOrNull()
                    ?.let { attachments += it }
                vault.remove(VoiceDrafts.RECORD, peer.toString())
            }
        }
        val attachmentIds = attachments.map { it.id.toString() }
        PhotoVisionCache.purgeAttachmentsInTransaction(vault, attachmentIds)
        VoiceTranscriptCache.purgeAttachmentsInTransaction(vault, attachmentIds)
        VoicePlaybackResumeStore.purgeAttachmentsInTransaction(vault, attachmentIds)
        VoiceWaveformCache.purgeAttachmentsInTransaction(vault, attachmentIds)
        // 7. Remove per-peer metadata (preserving Signal sessions/identity and "blocked" markers).
        removePerPeerMetadataInTransaction(vault, peers, keepContactsFor, skipAlreadyBlockedWipe)
        return DeletedConversation(
            attachments = attachments,
            removedMessages = removedIds.size,
            removedTexts = removedTexts,
        )
    }

    private fun removePeerHistoryInTransaction(
        vault: VaultStore,
        peer: UUID,
        attachments: MutableList<AttachmentManifest>,
        removedIds: MutableSet<String>,
        removedTexts: MutableMap<String, String>,
    ) {
        val historyKeys = collectPrefixedKeys(vault, "history", "$peer/")
        for (cursor in historyKeys) {
            val raw = vault.get("history", cursor)
            vault.remove("history", cursor)
            val ref =
                raw?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull() }
                    ?: continue
            val kind = ref.optString("kind")
            val msgId = ref.optString("id")
            if (msgId.isEmpty()) continue
            removedIds += msgId
            val payload = vault.get(kind, msgId)
            if (payload != null) {
                extractMessageMetadata(kind, msgId, payload, attachments, removedTexts)
                vault.remove(kind, msgId)
            }
        }
    }

    private fun sweepGlobalMessagesForPeers(
        vault: VaultStore,
        peers: Set<UUID>,
        peerKeysLower: Set<String>,
        attachments: MutableList<AttachmentManifest>,
        removedIds: MutableSet<String>,
        removedTexts: MutableMap<String, String>,
    ) {
        for (id in vault.ids("draft")) {
            val bytes = vault.get("draft", id) ?: continue
            val draft = runCatching { DraftChat.parse(bytes) }.getOrNull() ?: continue
            if (draft.recipient in peers) {
                attachments += draft.attachments
                removedIds += id
                removedTexts.putIfAbsent(id, draft.text)
                vault.remove("draft", id)
            }
        }
        for (id in vault.ids("outgoing")) {
            val bytes = vault.get("outgoing", id) ?: continue
            val chat = runCatching { StoredChat.parse(bytes) }.getOrNull() ?: continue
            if (chat.envelope.recipient in peers) {
                attachments += chat.attachments
                removedIds += id
                removedTexts.putIfAbsent(id, chat.text)
                vault.remove("outgoing", id)
            }
        }
        for (id in vault.ids("incoming")) {
            val bytes = vault.get("incoming", id) ?: continue
            val chat = runCatching { StoredChat.parse(bytes) }.getOrNull() ?: continue
            if (chat.envelope.sender in peers) {
                attachments += chat.attachments
                removedIds += id
                removedTexts.putIfAbsent(id, chat.text)
                vault.remove("incoming", id)
            }
        }
        for (id in vault.ids("imported")) {
            val bytes = vault.get("imported", id) ?: continue
            val json =
                runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: continue
            val importedPeer = json.optString("peer").ifEmpty { json.optString("peer_id") }
            if (importedPeer.lowercase(Locale.ROOT) in peerKeysLower) {
                removedIds += id
                json
                    .optString("text")
                    .takeIf { it.isNotEmpty() }
                    ?.let {
                        removedTexts.putIfAbsent(id, it)
                    }
                vault.remove("imported", id)
            }
        }
    }

    private fun removeAuxiliaryMessageRecords(vault: VaultStore, removedIds: Set<String>) {
        // Intentionally preserve opaque server-dequeue "receipt" rows (UUID -> [1]).
        for (id in removedIds) {
            vault.remove("pending", id)
            vault.remove("sealed-delivery-receipt", id)
            vault.remove("read-pending", "q.$id")
            vault.remove("incoming-route", id)
            vault.remove("outgoing-route", id)
            vault.remove("sealed-receipt-handled", id)
            vault.remove("action-origin-device", id)
            vault.remove("action-recipient-device", id)
            vault.remove("avatar-outgoing", id)
        }
    }

    private fun removePerPeerMetadataInTransaction(
        vault: VaultStore,
        peers: Set<UUID>,
        keepContactsFor: Set<UUID>,
        skipAlreadyBlockedWipe: Set<UUID>,
    ) {
        val wipeTargets =
            if (skipAlreadyBlockedWipe.isEmpty()) peers else peers - skipAlreadyBlockedWipe
        if (wipeTargets.isNotEmpty()) {
            PeerLearningContextStore.wipeDirectBatchInTransaction(vault, wipeTargets)
            PeerTimezoneStore.wipeDirectBatchInTransaction(vault, wipeTargets)
            LocalRoutineStore.wipeDirectBatchInTransaction(vault, wipeTargets)
            PeerPaymentProfileStore.wipeDirectBatchInTransaction(vault, wipeTargets)
            CustomSoundStore.wipeDirectBatchInTransaction(vault, wipeTargets)
        }
        EtiquetteHoldStore.cancelDirectBatchInTransaction(vault, peers)
        for (peer in peers) {
            val key = peer.toString()
            val directConversation = ConversationRef.Direct(peer)
            val directRef = directConversation.storageKey
            SavedMessageStore.purgeConversationInTransaction(vault, directConversation)
            ChatMediaDrawerStore.purgeConversationInTransaction(vault, directConversation)
            VipiCollabStore.purgeConversationInTransaction(vault, directConversation)
            if (peer !in skipAlreadyBlockedWipe) CallMeStore.wipeDirectInTransaction(vault, peer)
            vault.remove("thread", key)
            vault.remove("invited-thread", key)
            vault.remove(RECORD_ACCEPTED, key)
            vault.remove(RECORD_HAS_OUTGOING, key)
            vault.remove(RECORD_NO_OUTGOING_CURSOR, key)
            vault.remove("compose", key)
            vault.remove("action-compose", directRef)
            vault.remove("posted-notification", key)
            vault.remove("conversation-language", directRef)
            ChatListPrefsStore.removeDirectInTransaction(vault, peer)
            for (streakKey in collectPrefixedKeys(vault, "streak-direct", "$key/")) {
                vault.remove("streak-direct", streakKey)
            }
            val reactionPrefix = "$directRef/"
            for (kind in listOf("reaction", "reaction-waiting", "reaction-sequence")) {
                for (reactionKey in collectPrefixedKeys(vault, kind, reactionPrefix)) {
                    vault.remove(kind, reactionKey)
                }
            }
            if (peer !in keepContactsFor) {
                vault.remove("contact", key)
                vault.remove("imported-peer", key)
                vault.remove("profile-avatar", key)
            }
        }
    }

    private fun extractMessageMetadata(
        kind: String,
        id: String,
        bytes: ByteArray,
        attachments: MutableList<AttachmentManifest>,
        texts: MutableMap<String, String>,
    ) {
        when (kind) {
            "incoming",
            "outgoing" ->
                runCatching { StoredChat.parse(bytes) }
                    .getOrNull()
                    ?.let {
                        attachments += it.attachments
                        texts.putIfAbsent(id, it.text)
                    }
            "draft" ->
                runCatching { DraftChat.parse(bytes) }
                    .getOrNull()
                    ?.let {
                        attachments += it.attachments
                        texts.putIfAbsent(id, it.text)
                    }
            "imported" ->
                runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }
                    .getOrNull()
                    ?.optString("text")
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { texts.putIfAbsent(id, it) }
        }
    }

    private fun purgePeersReceiptMarkersInTransaction(
        vault: VaultStore,
        peers: Set<UUID>,
        peerKeysLower: Set<String>,
    ) {
        for (peer in peers) SealedReceiptOutbox.purgePeerInTransaction(vault, peer)
        for (id in vault.ids("sealed-delivery-receipt")) {
            val owner = vault.get("sealed-delivery-receipt", id)?.toString(Charsets.UTF_8)
            if (owner != null && owner.lowercase(Locale.ROOT) in peerKeysLower) {
                vault.remove("sealed-delivery-receipt", id)
            }
        }
        for (readKey in collectPrefixedKeys(vault, "read-pending", "q.")) {
            val owner = vault.get("read-pending", readKey)?.toString(Charsets.UTF_8)
            if (owner != null && owner.lowercase(Locale.ROOT) in peerKeysLower) {
                vault.remove("read-pending", readKey)
            }
        }
    }

    suspend fun acceptBatchAsync(chat: ChatSession, peers: Collection<UUID>) {
        val store = chat.sessionVault ?: return
        val unique = peers.filterTo(LinkedHashSet()) { it != store.account }
        if (unique.isEmpty()) return
        val history = chat.sessionHistory
        val blocked = chat.blockedPeers
        val snapshot =
            chat.vaultWork.run {
                store.transaction { acceptBatchInTransaction(store, unique) }
                chat.readSessionSnapshot(history, store, blocked)
            }
        withContext(Dispatchers.Main.immediate) {
            if (!chat.isSessionClosed && chat.sessionVault === store) {
                chat.applySessionSnapshot(snapshot)
            }
        }
    }

    suspend fun deleteConversationsAsync(
        chat: ChatSession,
        peers: Collection<UUID>,
        alsoBlock: Set<UUID> = emptySet(),
    ) {
        val store = chat.sessionVault ?: return
        check(!chat.historyBusy) { BulkTriageRules.HISTORY_BUSY_MESSAGE }
        val peerSet = peers.filterTo(LinkedHashSet()) { it != store.account }
        if (peerSet.isEmpty()) return
        val blockTargets = alsoBlock.intersect(peerSet)
        val keepContactsFor = peerSet.filterTo(HashSet()) { chat.isActiveGroupMember(it) }
        val history = chat.sessionHistory
        val nextBlocked =
            if (blockTargets.isEmpty()) chat.blockedPeers else chat.blockedPeers + blockTargets
        val (deleted, snapshot) =
            chat.vaultWork.run {
                val removed = store.transaction {
                    if (blockTargets.isNotEmpty()) {
                        MessageJournal.setBlockedBatchInTransaction(store, true, blockTargets)
                    }
                    deleteConversationsInTransaction(
                        vault = store,
                        peers = peerSet,
                        keepContactsFor = keepContactsFor,
                        skipAlreadyBlockedWipe = blockTargets,
                    )
                }
                val repository = AttachmentRepository(chat.appContext, store.account)
                for (manifest in removed.attachments) {
                    suspendRunCatching { repository.discardCached(manifest) }
                }
                removed to chat.readSessionSnapshot(history, store, nextBlocked)
            }
        withContext(Dispatchers.Main.immediate) {
            if (!chat.isSessionClosed && chat.sessionVault === store) {
                finishBulkDeleteOnMain(
                    chat,
                    peerSet,
                    blockTargets,
                    keepContactsFor,
                    deleted,
                    snapshot,
                )
            }
        }
    }

    private fun finishBulkDeleteOnMain(
        chat: ChatSession,
        peerSet: Set<UUID>,
        blockTargets: Set<UUID>,
        keepContactsFor: Set<UUID>,
        deleted: DeletedConversation,
        snapshot: ChatSession.ReloadedSessionSnapshot,
    ) {
        for (peer in peerSet) {
            val ref = ConversationRef.Direct(peer)
            chat.sessionTranslations.forgetConversation(ref, deleted.removedTexts)
            MessageReminderWorker.cancelConversation(chat.appContext, ref)
            CallMeReminderWorker.cancelPeer(chat.appContext, peer)
            co.fallsoft.vipi.notifications.DeferredAlertScheduler.cancelForConversation(
                chat.appContext,
                peer,
                isGroup = false,
                accountUserId = chat.userID,
            )
            PushDelivery.clearPeer(chat.appContext, chat.userID, peer)
            CustomSoundChannelManager.onPeerRemovedOrBlocked(
                chat.appContext,
                chat.sessionVault,
                peer,
                if (peer in blockTargets) CustomSoundGcTrigger.PEER_BLOCKED
                else CustomSoundGcTrigger.PEER_DELETED,
            )
            chat.sessionActivity?.composer(peer, false)
        }
        if (blockTargets.isNotEmpty()) {
            markGroupsRotationRequiredForBlockedPeers(chat, blockTargets)
            chat.blockedPeers = chat.blockedPeers + blockTargets
        }
        val removedContacts = peerSet - keepContactsFor
        if (removedContacts.isNotEmpty()) chat.contacts = chat.contacts - removedContacts
        chat.applySessionSnapshot(snapshot)
    }

    suspend fun blockPeersBatch(
        chat: ChatSession,
        rawPeers: Collection<UUID>,
    ): BulkTriageRules.BatchBlockResult {
        val activeCore = chat.sessionCore
        val store = chat.sessionVault
        if (!chat.ready || activeCore == null || store == null) {
            throw ServiceFailure(0, "device_not_ready")
        }
        val targets = rawPeers.filterTo(LinkedHashSet()) { it != chat.profile?.id }
        if (targets.isEmpty()) return BulkTriageRules.BatchBlockResult()
        val locked = lockChangingBlocks(chat, targets)
        val confirmedLocal = LinkedHashSet<UUID>()
        return try {
            val result =
                dispatchBlockBatch(chat, activeCore, targets) { chunk ->
                    confirmedLocal += chunk.localBlockTargets
                }
            if (confirmedLocal.isNotEmpty()) {
                applyLocalBlocksBatch(chat, store, confirmedLocal)
                suspendRunCatching { chat.groups?.refresh() }
            }
            result
        } catch (cancelled: CancellationException) {
            if (confirmedLocal.isNotEmpty()) {
                withContext(NonCancellable) {
                    applyLocalBlocksBatch(chat, store, confirmedLocal)
                    suspendRunCatching { chat.groups?.refresh() }
                }
            }
            throw cancelled
        } catch (error: Exception) {
            if (confirmedLocal.isNotEmpty()) {
                applyLocalBlocksBatch(chat, store, confirmedLocal)
                suspendRunCatching { chat.groups?.refresh() }
            }
            throw error
        } finally {
            chat.changingBlocks.removeAll(locked)
        }
    }

    suspend fun blockAndDeleteBatch(
        chat: ChatSession,
        rawPeers: Collection<UUID>,
    ): BulkTriageRules.BatchBlockResult {
        check(!chat.historyBusy) { BulkTriageRules.HISTORY_BUSY_MESSAGE }
        val activeCore = chat.sessionCore
        val store = chat.sessionVault
        if (!chat.ready || activeCore == null || store == null) {
            throw ServiceFailure(0, "device_not_ready")
        }
        val targets = rawPeers.filterTo(LinkedHashSet()) { it != chat.profile?.id }
        if (targets.isEmpty()) return BulkTriageRules.BatchBlockResult()
        val locked = lockChangingBlocks(chat, targets)
        val confirmedLocal = LinkedHashSet<UUID>()
        return try {
            val result =
                dispatchBlockBatch(chat, activeCore, targets) { chunk ->
                    confirmedLocal += chunk.localBlockTargets
                }
            if (confirmedLocal.isNotEmpty()) {
                deleteConversationsAsync(chat, confirmedLocal, alsoBlock = confirmedLocal)
                suspendRunCatching { chat.groups?.refresh() }
            }
            result
        } catch (cancelled: CancellationException) {
            if (confirmedLocal.isNotEmpty()) {
                withContext(NonCancellable) {
                    applyLocalBlocksBatch(chat, store, confirmedLocal)
                    suspendRunCatching { chat.groups?.refresh() }
                }
            }
            throw cancelled
        } catch (error: Exception) {
            if (confirmedLocal.isNotEmpty()) {
                applyLocalBlocksBatch(chat, store, confirmedLocal)
                suspendRunCatching { chat.groups?.refresh() }
            }
            throw error
        } finally {
            chat.changingBlocks.removeAll(locked)
        }
    }

    private fun lockChangingBlocks(chat: ChatSession, targets: Set<UUID>): Set<UUID> {
        val added = LinkedHashSet<UUID>()
        for (peer in targets) {
            if (!chat.changingBlocks.add(peer)) {
                chat.changingBlocks.removeAll(added)
                throw ServiceFailure(0, "block_in_progress")
            }
            added += peer
            chat.blockVersions[peer] = (chat.blockVersions[peer] ?: 0) + 1
        }
        return added
    }

    private suspend fun dispatchBlockBatch(
        chat: ChatSession,
        activeCore: co.fallsoft.vipi.crypto.MessagingCore,
        targets: Set<UUID>,
        onChunkConfirmed: suspend (BulkTriageRules.BatchBlockResult) -> Unit,
    ): BulkTriageRules.BatchBlockResult =
        BulkTriageRules.blockPeersBatchWithTransport(
            rawPeers = targets,
            selfId = chat.profile?.id,
            requestBatch = { chunk ->
                chat.sessionRequest(
                    method = "POST",
                    path = BulkTriageRules.BATCH_BLOCK_PATH,
                    body = JSONObject().put("user_ids", JSONArray(chunk.map { it.toString() })),
                    device = activeCore.device,
                )
            },
            requestSingleFallback = { peer ->
                try {
                    val value =
                        chat.sessionRequest(
                            method = "PUT",
                            path = "/v1/blocks/$peer",
                            body = JSONObject().put("blocked", true),
                            device = activeCore.device,
                        )
                    check(value.getBoolean("blocked"))
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: ServiceFailure) {
                    if (failure.status == 404) false else throw failure
                }
            },
            onChunkConfirmed = onChunkConfirmed,
        )

    private suspend fun applyLocalBlocksBatch(
        chat: ChatSession,
        store: co.fallsoft.vipi.crypto.MessageVault,
        peers: Set<UUID>,
    ) {
        val history = chat.sessionHistory
        val nextBlocked = chat.blockedPeers + peers
        val snapshot =
            chat.vaultWork.run {
                store.transaction {
                    MessageJournal.setBlockedBatchInTransaction(store, true, peers)
                }
                chat.readSessionSnapshot(history, store, nextBlocked)
            }
        withContext(Dispatchers.Main.immediate) {
            if (!chat.isSessionClosed && chat.sessionVault === store) {
                for (peer in peers) {
                    PushDelivery.clearPeer(chat.appContext, chat.userID, peer)
                    MessageReminderWorker.cancelConversation(
                        chat.appContext,
                        ConversationRef.Direct(peer),
                    )
                    CallMeReminderWorker.cancelPeer(chat.appContext, peer)
                    co.fallsoft.vipi.notifications.DeferredAlertScheduler.cancelForConversation(
                        chat.appContext,
                        peer,
                        isGroup = false,
                        accountUserId = chat.userID,
                    )
                    CustomSoundChannelManager.onPeerRemovedOrBlocked(
                        chat.appContext,
                        store,
                        peer,
                        CustomSoundGcTrigger.PEER_BLOCKED,
                    )
                }
                markGroupsRotationRequiredForBlockedPeers(chat, peers)
                chat.blockedPeers = chat.blockedPeers + peers
                chat.applySessionSnapshot(snapshot)
            }
        }
    }

    private fun markGroupsRotationRequiredForBlockedPeers(chat: ChatSession, peers: Set<UUID>) {
        val activeGroups = chat.groups ?: return
        activeGroups.groups
            .filter { it.isV2 && it.members.any { m -> m.id in peers } }
            .forEach { snap ->
                activeGroups.v2.senderKeys.markRotationRequired(
                    snap.id,
                    SenderKeyRotationReason.MEMBER_REMOVED.wire,
                )
            }
    }

    private fun collectPrefixedKeys(vault: VaultStore, kind: String, prefix: String): List<String> {
        val result = mutableListOf<String>()
        var before: String? = null
        while (true) {
            val page = vault.pageIDs(kind, prefix, before, 100)
            if (page.isEmpty()) break
            result += page
            if (page.size < 100) break
            before = page.last()
        }
        return result
    }
}

internal fun ChatSession.isMessageRequest(peer: UUID): Boolean =
    peer !in blockedPeers && peer in pendingRequestPeers

internal fun ChatSession.isMessageRequestLive(peer: UUID): Boolean {
    if (peer in blockedPeers) return false
    if (peer in acceptedPeers) return false
    if (peer in pendingRequestPeers) return true
    return sessionVault?.let { MessageRequests.isMessageRequest(it, peer) } == true
}

internal fun ChatSession.isTrustedLive(peer: UUID): Boolean {
    if (peer == profile?.id) return true
    if (peer in acceptedPeers) return true
    if (peer in pendingRequestPeers) return false
    return sessionVault?.let { MessageRequests.isTrusted(it, peer, memoize = true) } == true
}

internal val ChatSession.acceptedThreads: List<ChatThread>
    get() =
        MessageRequests.partitionThreads(threads, blockedPeers, acceptedPeers, pendingRequestPeers)
            .first

internal val ChatSession.messageRequestThreads: List<ChatThread>
    get() =
        MessageRequests.partitionThreads(threads, blockedPeers, acceptedPeers, pendingRequestPeers)
            .second

internal fun ChatSession.acceptMessageRequest(peer: UUID) {
    val store = sessionVault ?: return
    MessageRequests.accept(store, peer)
    acceptedPeers = acceptedPeers + peer
    pendingRequestPeers = pendingRequestPeers - peer
    reloadSession()
}

internal fun ChatSession.isActiveGroupMember(peer: UUID): Boolean {
    val currentGroups = groups ?: return false
    return currentGroups.groups.any { group ->
        group.role(currentGroups.account) != null && group.members.any { it.id == peer }
    }
}

internal fun ChatSession.sharedGroupTitles(peer: UUID): List<String> {
    val currentGroups = groups ?: return emptyList()
    return currentGroups.groups
        .filter { group ->
            group.role(currentGroups.account) != null && group.members.any { it.id == peer }
        }
        .mapNotNull { it.title.trim().takeIf(String::isNotEmpty) }
}

internal fun ChatSession.deleteConversation(peer: UUID) {
    val store = sessionVault ?: return
    check(!historyBusy) { "Conversation backup in progress" }
    val keepContact = isActiveGroupMember(peer)
    val deleted =
        sessionCore?.journal?.deleteConversation(peer, removeContact = !keepContact)
            ?: MessageRequests.deleteConversation(store, peer, removeContact = !keepContact)
    val repository = AttachmentRepository(appContext, store.account)
    for (manifest in deleted.attachments) {
        runCatching { repository.discardCached(manifest) }
    }
    finishDeleteConversationOnMain(peer, keepContact, deleted)
}

internal suspend fun ChatSession.deleteConversationAsync(peer: UUID) {
    val store = sessionVault ?: return
    check(!historyBusy) { "Conversation backup in progress" }
    val keepContact = isActiveGroupMember(peer)
    val journal = sessionCore?.journal
    val deleted =
        withContext(Dispatchers.IO) {
            val removed =
                journal?.deleteConversation(peer, removeContact = !keepContact)
                    ?: MessageRequests.deleteConversation(store, peer, removeContact = !keepContact)
            val repository = AttachmentRepository(appContext, store.account)
            for (manifest in removed.attachments) {
                suspendRunCatching { repository.discardCached(manifest) }
            }
            removed
        }
    withContext(Dispatchers.Main.immediate) {
        if (!isSessionClosed) {
            finishDeleteConversationOnMain(peer, keepContact, deleted)
        }
    }
}

private fun ChatSession.finishDeleteConversationOnMain(
    peer: UUID,
    keepContact: Boolean,
    deleted: MessageRequests.DeletedConversation,
) {
    sessionTranslations.forgetConversation(ConversationRef.Direct(peer), deleted.removedTexts)
    MessageReminderWorker.cancelConversation(appContext, ConversationRef.Direct(peer))
    CallMeReminderWorker.cancelPeer(appContext, peer)
    co.fallsoft.vipi.notifications.DeferredAlertScheduler.cancelForConversation(
        appContext,
        peer,
        isGroup = false,
        accountUserId = userID,
    )
    PushDelivery.clearPeer(appContext, userID, peer)
    CustomSoundChannelManager.onPeerRemovedOrBlocked(
        appContext,
        sessionVault,
        peer,
        CustomSoundGcTrigger.PEER_DELETED,
    )
    sessionActivity?.composer(peer, false)
    if (!keepContact) contacts = contacts - peer
    acceptedPeers = acceptedPeers - peer
    pendingRequestPeers = pendingRequestPeers - peer
    directListPrefs = directListPrefs - peer
    reloadSession()
}

internal suspend fun ChatSession.blockAndDeleteMessageRequest(
    peer: UUID,
    reportItem: ChatItem? = null,
    reportReason: String? = null,
) {
    // Always enforce the block first so a report error (e.g. 429 report_limit_reached or a
    // captionless media message) can never leave a spammer unblocked.
    setBlocked(true, peer)
    var reportError: Exception? = null
    if (!reportReason.isNullOrBlank()) {
        try {
            if (reportItem != null && reportItem.text.isNotBlank()) {
                try {
                    report(reportItem, reportReason)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: IllegalArgumentException) {
                    reportPerson(peer, reportReason)
                }
            } else {
                reportPerson(peer, reportReason)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            // Best-effort report; never abort deletion after the peer is blocked.
            reportError = error
        }
    }
    deleteConversationAsync(peer)
    if (reportError != null && notice == null) {
        notice = ChatSession.explanation(appContext, reportError)
    }
}
