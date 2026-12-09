package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.PushDelivery
import java.util.UUID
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
 * Security/failure invariants: Unaccepted peers fail closed for activity events, media loading,
 * and notification previews; local deletion preserves Signal sessions and block records.
 */
internal object MessageRequests {
    const val RECORD_ACCEPTED = "accepted-peer"

    data class DeletedConversation(
        val attachments: List<AttachmentManifest>,
        val removedMessages: Int,
    )

    fun markAcceptedInTransaction(vault: VaultStore, peer: UUID) {
        if (peer == vault.account) return
        vault.put(RECORD_ACCEPTED, peer.toString(), byteArrayOf(1))
    }

    fun accept(vault: VaultStore, peer: UUID) {
        vault.transaction { markAcceptedInTransaction(vault, peer) }
    }

    fun isBlockedInTransaction(vault: VaultStore, peer: UUID): Boolean =
        vault.get("blocked", peer.toString()) != null

    fun hasOutgoingHistoryInTransaction(vault: VaultStore, peer: UUID): Boolean {
        val key = peer.toString()
        val prefix = "$key/"
        var before: String? = null
        while (true) {
            val page = vault.pageIDs("history", prefix, before, 100)
            if (page.isEmpty()) break
            for (cursor in page) {
                val bytes = vault.get("history", cursor) ?: continue
                val ref =
                    runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
                        ?: continue
                val kind = ref.optString("kind")
                if (kind == "outgoing" || kind == "draft") return true
                if (kind == "imported") {
                    val id = ref.optString("id")
                    val imported =
                        vault.get("imported", id)?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        }
                    if (imported?.optBoolean("outgoing") == true) return true
                }
            }
            if (page.size < 100) break
            before = page.last()
        }
        // Fallback for any queued outgoing draft not yet indexed into history.
        for (id in vault.ids("draft")) {
            val draft =
                vault.get("draft", id)?.let { runCatching { DraftChat.parse(it) }.getOrNull() }
                    ?: continue
            if (draft.recipient == peer && draft.features.reaction == null) return true
        }
        return false
    }

    fun isTrustedInTransaction(vault: VaultStore, peer: UUID): Boolean {
        if (peer == vault.account) return true
        val key = peer.toString()
        if (vault.get(RECORD_ACCEPTED, key) != null) return true
        if (vault.get("invited-thread", key) != null) return true
        val thread =
            vault.get("thread", key)?.let {
                runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
            }
        if (thread != null && thread.optString("latest").isEmpty()) return true
        return hasOutgoingHistoryInTransaction(vault, peer)
    }

    fun hasHistoryInTransaction(vault: VaultStore, peer: UUID): Boolean =
        vault.pageIDs("history", "$peer/", null, 1).isNotEmpty()

    fun isMessageRequestInTransaction(vault: VaultStore, peer: UUID): Boolean {
        if (peer == vault.account) return false
        if (isBlockedInTransaction(vault, peer)) return false
        if (isTrustedInTransaction(vault, peer)) return false
        return hasHistoryInTransaction(vault, peer)
    }

    fun isMessageRequest(vault: VaultStore, peer: UUID): Boolean = vault.transaction {
        isMessageRequestInTransaction(vault, peer)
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
        val pending = linkedSetOf<UUID>()
        for (thread in threads) {
            val peer = thread.peer
            if (peer == vault.account || peer in blocked || peer in accepted) continue
            if (isTrustedInTransaction(vault, peer)) {
                accepted += peer
            } else if (thread.latest != null || hasHistoryInTransaction(vault, peer)) {
                pending += peer
            }
        }
        return accepted to pending
    }

    fun partitionThreads(
        threads: List<ChatThread>,
        blockedPeers: Set<UUID>,
        pendingRequestPeers: Set<UUID>,
    ): Pair<List<ChatThread>, List<ChatThread>> {
        val visible = threads.filter { it.peer !in blockedPeers }
        val (requests, accepted) = visible.partition { it.peer in pendingRequestPeers }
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
        return !isMessageRequest(vault, peer)
    }

    fun buildNotificationDeliveryInTransaction(
        vault: VaultStore,
        peer: UUID,
        notificationPreviews: Boolean,
        protectedStorageAvailable: Boolean,
        sanitizePreview: (String) -> String? = PushDelivery::previewLine,
    ): ChatSession.NotificationDelivery? {
        val key = peer.toString()
        val thread = vault.get("thread", key) ?: return null
        val summary = JSONObject(thread.toString(Charsets.UTF_8))
        // Old receipts predate dismissal tracking. Wait for a genuine new
        // arrival instead of reconstructing an alert on upgrade.
        if (summary.optInt("unread") <= 0 || !summary.optBoolean("notificationDeliveryTracked"))
            return null
        val id = summary.optString("notificationMessage").takeIf { it.isNotEmpty() } ?: return null
        val pending = vault.get("posted-notification", key)?.toString(Charsets.UTF_8) != id
        val messageRequest = isMessageRequestInTransaction(vault, peer)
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
        val preview =
            if (
                notificationPreviews &&
                    consent != null &&
                    consent == summary.optString("notificationConsent")
            )
                sanitizePreview(message.text)
            else null
        return ChatSession.NotificationDelivery(
            id = id,
            pending = pending,
            preview = preview,
            originalForImmersion = message.text.takeIf { preview != null && it.length <= 512 },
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
                extractAttachments(kind, payload, attachments)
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
                vault.remove("draft", id)
            }
        }
        for (id in vault.ids("outgoing")) {
            val bytes = vault.get("outgoing", id) ?: continue
            val chat = runCatching { StoredChat.parse(bytes) }.getOrNull() ?: continue
            if (chat.envelope.recipient == peer) {
                attachments += chat.attachments
                removedIds += id
                vault.remove("outgoing", id)
            }
        }
        for (id in vault.ids("incoming")) {
            val bytes = vault.get("incoming", id) ?: continue
            val chat = runCatching { StoredChat.parse(bytes) }.getOrNull() ?: continue
            if (chat.envelope.sender == peer) {
                attachments += chat.attachments
                removedIds += id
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
                vault.remove("imported", id)
            }
        }

        // 3. Remove per-message auxiliary ledger records for all removed messages.
        for (id in removedIds) {
            vault.remove("pending", id)
            vault.remove("receipt", id)
            vault.remove("sealed-delivery-receipt", id)
            vault.remove("read-pending", "q.$id")
            vault.remove("incoming-route", id)
            vault.remove("outgoing-route", id)
            vault.remove("sealed-receipt-handled", id)
            vault.remove("action-origin-device", id)
            vault.remove("action-recipient-device", id)
        }

        // 4. Sweep any remaining sealed delivery receipts or read-pending markers keyed to peer.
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

        // 5. Remove voice draft for this peer and capture its manifest for file cleanup.
        vault.get(VoiceDrafts.RECORD, key)?.let { bytes ->
            runCatching { AttachmentManifest.parse(JSONObject(bytes.toString(Charsets.UTF_8))) }
                .getOrNull()
                ?.let { attachments += it }
            vault.remove(VoiceDrafts.RECORD, key)
        }

        // 6. Remove per-peer thread, draft, trust, notification, streak, and reaction metadata.
        // Intentionally preserve Signal ratchet/identity state (session, identity, peer-device,
        // identity-verification) and block state so future messages (if unblocked) decrypt cleanly.
        vault.remove("thread", key)
        vault.remove("invited-thread", key)
        vault.remove(RECORD_ACCEPTED, key)
        vault.remove("compose", key)
        vault.remove("action-compose", directRef)
        vault.remove("posted-notification", key)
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
        }

        return DeletedConversation(attachments = attachments, removedMessages = removedIds.size)
    }

    private fun extractAttachments(
        kind: String,
        bytes: ByteArray,
        target: MutableList<AttachmentManifest>,
    ) {
        when (kind) {
            "incoming",
            "outgoing" ->
                runCatching { StoredChat.parse(bytes) }
                    .getOrNull()
                    ?.let { target += it.attachments }
            "draft" ->
                runCatching { DraftChat.parse(bytes) }.getOrNull()?.let { target += it.attachments }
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

internal val ChatSession.acceptedThreads: List<ChatThread>
    get() = MessageRequests.partitionThreads(threads, blockedPeers, pendingRequestPeers).first

internal val ChatSession.messageRequestThreads: List<ChatThread>
    get() = MessageRequests.partitionThreads(threads, blockedPeers, pendingRequestPeers).second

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

internal fun ChatSession.deleteConversation(peer: UUID) {
    val store = sessionVault ?: return
    val keepContact = isActiveGroupMember(peer)
    val deleted =
        sessionCore?.journal?.deleteConversation(peer, removeContact = !keepContact)
            ?: MessageRequests.deleteConversation(store, peer, removeContact = !keepContact)
    val repository = AttachmentRepository(appContext, store.account)
    for (manifest in deleted.attachments) {
        runCatching { repository.discardCached(manifest) }
    }
    PushDelivery.clearPeer(appContext, userID, peer)
    sessionActivity?.composer(peer, false)
    if (!keepContact) contacts = contacts - peer
    acceptedPeers = acceptedPeers - peer
    pendingRequestPeers = pendingRequestPeers - peer
    reloadSession()
}

internal suspend fun ChatSession.blockAndDeleteMessageRequest(
    peer: UUID,
    reportItem: ChatItem? = null,
    reportReason: String? = null,
) {
    if (reportItem != null && !reportReason.isNullOrBlank()) {
        report(reportItem, reportReason)
    }
    setBlocked(true, peer)
    deleteConversation(peer)
}
