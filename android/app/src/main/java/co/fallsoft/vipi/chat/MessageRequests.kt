package co.fallsoft.vipi.chat

import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import co.fallsoft.vipi.media.VoiceTranscriptCache
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
                message.state != "delivered" ||
                message.envelope.sender != peer ||
                message.envelope.recipient != vault.account ||
                message.envelope.id.toString() != id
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
        val rawPreview =
            message.text.takeIf { it.isNotBlank() }
                ?: message.attachments.firstOrNull()?.kind?.let(attachmentLabel)
        val preview = if (previewsAllowed) rawPreview?.let(sanitizePreview) else null
        return ChatSession.NotificationDelivery(
            id = id,
            pending = pending,
            preview = preview,
            originalForImmersion =
                message.text.takeIf { preview != null && it.isNotBlank() && it.length <= 512 },
            isMessageRequest = false,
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
    ): DeletedConversation {
        val key = peer.toString()
        val directRef = ConversationRef.Direct(peer).storageKey
        val attachments = mutableListOf<AttachmentManifest>()
        val removedIds = linkedSetOf<String>()
        val removedTexts = linkedMapOf<String, String>()

        // 1. Delete all history index rows for this peer and their referenced message records.
        val historyPrefix = "$key/"
        val historyKeys = collectPrefixedKeys(vault, "history", historyPrefix)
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

        // 2. Clean up non-history records (such as reactions or unindexed drafts) for this peer.
        for (id in vault.ids("draft")) {
            val bytes = vault.get("draft", id) ?: continue
            val draft = runCatching { DraftChat.parse(bytes) }.getOrNull() ?: continue
            if (draft.recipient == peer) {
                attachments += draft.attachments
                removedIds += id
                removedTexts.putIfAbsent(id, draft.text)
                vault.remove("draft", id)
            }
        }
        for (id in vault.ids("outgoing")) {
            val bytes = vault.get("outgoing", id) ?: continue
            val chat = runCatching { StoredChat.parse(bytes) }.getOrNull() ?: continue
            if (chat.envelope.recipient == peer) {
                attachments += chat.attachments
                removedIds += id
                removedTexts.putIfAbsent(id, chat.text)
                vault.remove("outgoing", id)
            }
        }
        for (id in vault.ids("incoming")) {
            val bytes = vault.get("incoming", id) ?: continue
            val chat = runCatching { StoredChat.parse(bytes) }.getOrNull() ?: continue
            if (chat.envelope.sender == peer) {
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
            if (importedPeer.equals(key, ignoreCase = true)) {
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

        // 3. Remove per-message auxiliary ledger records for all removed messages.
        // Intentionally preserve opaque server-dequeue "receipt" rows (UUID -> [1], zero
        // plaintext/peer metadata) so synchronize() can still acknowledge already-ratcheted
        // server envelopes instead of causing a 72-hour decryption retry loop.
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

        // 4. Sweep any remaining sealed delivery receipts or read-pending markers keyed to peer.
        purgePeerReceiptMarkersInTransaction(vault, peer, key)

        // 5. Purge derivative plaintext translation caches and word plans for removed messages.
        FullMessageTranslationStore.purgeMessagesInTransaction(vault, removedTexts)

        // 6. Remove voice draft for this peer and capture its manifest for file cleanup.
        vault.get(VoiceDrafts.RECORD, key)?.let { bytes ->
            runCatching { AttachmentManifest.parse(JSONObject(bytes.toString(Charsets.UTF_8))) }
                .getOrNull()
                ?.let { attachments += it }
            vault.remove(VoiceDrafts.RECORD, key)
        }

        // 6b. Purge per-attachment on-device photo vision, voice transcript, resume memory,
        // saved bookmarks, and media drawer rows.
        val attachmentIds = attachments.map { it.id.toString() }
        val directConversation = ConversationRef.Direct(peer)
        PhotoVisionCache.purgeAttachmentsInTransaction(vault, attachmentIds)
        VoiceTranscriptCache.purgeAttachmentsInTransaction(vault, attachmentIds)
        VoicePlaybackResumeStore.purgeAttachmentsInTransaction(vault, attachmentIds)
        SavedMessageStore.purgeConversationInTransaction(vault, directConversation)
        ChatMediaDrawerStore.purgeConversationInTransaction(vault, directConversation)

        // 7. Remove per-peer thread, draft, trust, language, notification, streak, and reaction
        // metadata. Intentionally preserve Signal ratchet/identity state (session, identity,
        // peer-device, identity-verification) and block state so future messages decrypt cleanly.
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
        PeerLearningContextStore.wipeDirectInTransaction(vault, peer)
        PeerTimezoneStore.wipeDirectInTransaction(vault, peer)
        Wave6BChatHooks.onDirectConversationDeleteInTransaction(vault, peer)
        for (streakKey in collectPrefixedKeys(vault, "streak-direct", "$key/")) {
            vault.remove("streak-direct", streakKey)
        }
        val reactionPrefix = "$directRef/"
        for (kind in listOf("reaction", "reaction-waiting", "reaction-sequence")) {
            for (reactionKey in collectPrefixedKeys(vault, kind, reactionPrefix)) {
                vault.remove(kind, reactionKey)
            }
        }
        if (removeContact) {
            vault.remove("contact", key)
            vault.remove("imported-peer", key)
            vault.remove("profile-avatar", key)
        }

        return DeletedConversation(
            attachments = attachments,
            removedMessages = removedIds.size,
            removedTexts = removedTexts,
        )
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

    private fun purgePeerReceiptMarkersInTransaction(vault: VaultStore, peer: UUID, key: String) {
        SealedReceiptOutbox.purgePeerInTransaction(vault, peer)
        for (id in vault.ids("sealed-delivery-receipt")) {
            val owner = vault.get("sealed-delivery-receipt", id)?.toString(Charsets.UTF_8)
            if (owner != null && owner.equals(key, ignoreCase = true)) {
                vault.remove("sealed-delivery-receipt", id)
            }
        }
        for (readKey in collectPrefixedKeys(vault, "read-pending", "q.")) {
            val owner = vault.get("read-pending", readKey)?.toString(Charsets.UTF_8)
            if (owner != null && owner.equals(key, ignoreCase = true)) {
                vault.remove("read-pending", readKey)
            }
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
    PushDelivery.clearPeer(appContext, userID, peer)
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
