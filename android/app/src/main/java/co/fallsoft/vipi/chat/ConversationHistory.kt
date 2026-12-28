package co.fallsoft.vipi.chat

import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

internal data class ChatItem(
    val id: UUID,
    val peer: UUID,
    val text: String,
    val createdAt: Long,
    val outgoing: Boolean,
    val state: String,
    val cursor: String,
    val attachments: List<AttachmentManifest> = emptyList(),
    val features: ChatFeatures = ChatFeatures.EMPTY,
    val silent: Boolean = false,
    val serverAcceptedAtMs: Long? = null,
) {
    val displayTimeMs: Long
        get() = serverAcceptedAtMs ?: createdAt

    companion object {
        val ascendingComparator: Comparator<ChatItem> =
            compareBy<ChatItem>(
                { it.displayTimeMs },
                { it.createdAt },
                { it.id.toString().lowercase(Locale.ROOT) },
            )

        val descendingComparator: Comparator<ChatItem> = ascendingComparator.reversed()
    }
}

// Historical wire values inserted by either client when a voice recording had no caption.
internal val generatedVoiceTitles =
    setOf(
        "Voice message",
        "Voice walkie",
        "Mensaje de voz",
        "Message vocal",
        "Sprachnachricht",
        "Messaggio vocale",
        "Mensagem de voz",
        "音声メッセージ",
        "ボイスメッセージ",
        "음성 메시지",
        "语音消息",
        "語音訊息",
        "رسالة صوتية",
        "Ujumbe wa sauti",
    )
internal val generatedPhotoTitles =
    setOf(
        "Photo",
        "Foto",
        "Fotografia",
        "Bild",
        "写真",
        "사진",
        "照片",
        "相片",
        "صورة",
        "Picha",
    )

internal val generatedVideoTitles =
    setOf(
        "Video",
        "Vídeo",
        "Vidéo",
        "動画",
        "ビデオ",
        "동영상",
        "视频",
        "影片",
        "فيديو",
    )

internal fun isVoiceOnlyPlaceholder(text: String, attachments: List<AttachmentManifest>): Boolean =
    attachments.singleOrNull()?.kind == AttachmentKind.VOICE &&
        (text.isBlank() || text in generatedVoiceTitles)

internal fun isPhotoOnlyPlaceholder(text: String, attachments: List<AttachmentManifest>): Boolean =
    attachments.isNotEmpty() &&
        attachments.all { it.kind == AttachmentKind.PHOTO } &&
        text in generatedPhotoTitles

internal fun isVideoOnlyPlaceholder(text: String, attachments: List<AttachmentManifest>): Boolean =
    attachments.isNotEmpty() &&
        attachments.all { it.kind == AttachmentKind.VIDEO } &&
        text in generatedVideoTitles

internal fun isFileOnlyPlaceholder(text: String, attachments: List<AttachmentManifest>): Boolean =
    attachments.isNotEmpty() &&
        attachments.all { it.kind == AttachmentKind.FILE } &&
        (text == "File" ||
            attachments.any {
                it.filename == text ||
                    co.fallsoft.vipi.media.ShareTargetCore.sanitizeFilename(it.filename) == text
            })

internal fun isMediaOnlyPlaceholder(text: String, attachments: List<AttachmentManifest>): Boolean =
    isVoiceOnlyPlaceholder(text, attachments) ||
        isPhotoOnlyPlaceholder(text, attachments) ||
        isVideoOnlyPlaceholder(text, attachments) ||
        isFileOnlyPlaceholder(text, attachments)

internal val ChatItem.hasVoiceOnlyPlaceholder: Boolean
    get() = isVoiceOnlyPlaceholder(text, attachments)

internal val ChatItem.hasPhotoOnlyPlaceholder: Boolean
    get() = isPhotoOnlyPlaceholder(text, attachments)

internal val ChatItem.hasVideoOnlyPlaceholder: Boolean
    get() = isVideoOnlyPlaceholder(text, attachments)

internal val ChatItem.hasFileOnlyPlaceholder: Boolean
    get() = isFileOnlyPlaceholder(text, attachments)

internal val ChatItem.hasMediaOnlyPlaceholder: Boolean
    get() = isMediaOnlyPlaceholder(text, attachments)

internal data class ChatThread(val peer: UUID, val latest: ChatItem?, val unread: Int)

/**
 * Keyset-paged opaque message references. All text, input drafts, contacts and unread counts stay
 * encrypted. Journal mutations update this index atomically.
 */
internal class ConversationHistory(private val vault: VaultStore) {
    init {
        vault.transaction {
            val version = vault.get("metadata", "history-index")
            if (version == null) {
                for (kind in listOf("draft", "outgoing", "incoming", "imported")) {
                    for (id in vault.ids(kind)) {
                        val data = requireNotNull(vault.get(kind, id))
                        if (kind == "imported") {
                            val item =
                                HistoryBackupStore.item(
                                    JSONObject(data.toString(Charsets.UTF_8)),
                                    "",
                                )
                            record(vault, kind, item.id, item.peer, item.createdAt)
                        } else if (kind == "draft") {
                            val item = DraftChat.parse(data)
                            if (item.features.isNonTimelineEvent) continue
                            record(vault, kind, item.id, item.recipient, item.createdAt)
                        } else {
                            val saved = StoredChat.parse(data)
                            if (saved.features.isNonTimelineEvent) continue
                            val item = saved.envelope
                            record(
                                vault,
                                kind,
                                item.id,
                                if (kind == "incoming") item.sender else item.recipient,
                                item.createdAt,
                                serverAcceptedAtMs = saved.serverAcceptedAtMs,
                            )
                        }
                    }
                }
                vault.put("metadata", "history-index", byteArrayOf(1))
            } else check(version.contentEquals(byteArrayOf(1))) { "Unsupported history index" }
        }
    }

    private fun item(cursor: String): ChatItem {
        val ref = JSONObject(requireNotNull(vault.get("history", cursor)).toString(Charsets.UTF_8))
        val kind = ref.getString("kind")
        val bytes = requireNotNull(vault.get(kind, ref.getString("id")))
        if (kind == "imported")
            return HistoryBackupStore.item(JSONObject(bytes.toString(Charsets.UTF_8)), cursor)
        if (kind == "draft") {
            val value = DraftChat.parse(bytes)
            return ChatItem(
                value.id,
                value.recipient,
                value.text,
                value.createdAt,
                true,
                value.state,
                cursor,
                value.attachments,
                value.features,
                silent = value.silent,
            )
        }
        val value = StoredChat.parse(bytes)
        val outgoing = kind == "outgoing"
        return ChatItem(
            value.envelope.id,
            if (outgoing) value.envelope.recipient else value.envelope.sender,
            value.text,
            value.envelope.createdAt,
            outgoing,
            value.state,
            cursor,
            value.attachments,
            value.features,
            silent = value.silent,
            serverAcceptedAtMs = value.serverAcceptedAtMs,
        )
    }

    fun find(peer: UUID, id: UUID): ChatItem? = vault.transaction {
        val key = id.toString()
        for (kind in listOf("incoming", "outgoing", "imported", "draft")) {
            val bytes = vault.get(kind, key) ?: continue
            val time =
                when (kind) {
                    "imported" -> GroupsStore.json(bytes).getLong("sent_at_ms")
                    "draft" -> DraftChat.parse(bytes).createdAt
                    else -> StoredChat.parse(bytes).envelope.createdAt
                }
            val cursor = "$peer/" + String.format(Locale.ROOT, "%019d", time) + "/$id"
            if (vault.get("history", cursor) != null) return@transaction item(cursor)
        }
        null
    }

    fun messages(peer: UUID, before: String? = null, limit: Int = 50): List<ChatItem> =
        vault.transaction {
            vault
                .pageIDs("history", "$peer/", before, limit)
                .map(::item)
                .sortedWith(ChatItem.descendingComparator)
        }

    fun threads(): List<ChatThread> = vault.transaction {
        val withMessages = vault.ids("thread").toSet()
        val conversations = withMessages.map { key ->
            val value =
                JSONObject(requireNotNull(vault.get("thread", key)).toString(Charsets.UTF_8))
            val displayPointer =
                optNonBlankString(value, "latestDisplay") ?: value.getString("latest")
            ChatThread(
                UUID.fromString(key),
                item(displayPointer),
                value.getInt("unread"),
            )
        }
        // Older clients continue to see only genuine message summaries.
        val empty =
            (vault.ids("invited-thread") - withMessages).map {
                ChatThread(UUID.fromString(it), null, 0)
            }
        (conversations + empty).sortedWith(
            compareByDescending<ChatThread> { it.latest?.displayTimeMs ?: Long.MIN_VALUE }
                .thenByDescending { it.latest?.createdAt ?: Long.MIN_VALUE }
                .thenByDescending {
                    (it.latest?.id ?: it.peer).toString().lowercase(Locale.ROOT)
                }
        )
    }

    data class DirectMarkReadRequest(
        val peer: UUID,
        val expectedLatestCursor: String? = null,
        val expectedUnread: Int? = null,
    )

    fun markRead(
        peer: UUID,
        expectedLatestCursor: String? = null,
        expectedUnread: Int? = null,
    ): Boolean = vault.transaction {
        markReadInTransaction(peer, expectedLatestCursor, expectedUnread)
    }

    fun markReadBatch(requests: Collection<DirectMarkReadRequest>): Set<UUID> {
        if (requests.isEmpty()) return emptySet()
        return vault.transaction {
            val updated = LinkedHashSet<UUID>()
            for (req in requests) {
                if (
                    markReadInTransaction(
                        req.peer,
                        req.expectedLatestCursor,
                        req.expectedUnread,
                    )
                ) {
                    updated += req.peer
                }
            }
            updated
        }
    }

    private fun markReadInTransaction(
        peer: UUID,
        expectedLatestCursor: String?,
        expectedUnread: Int?,
    ): Boolean {
        val cancelledHeld =
            EtiquetteHoldStore.cancelConversationInTransaction(vault, peer, isGroup = false) > 0
        val data = vault.get("thread", peer.toString())
        if (data == null) {
            return ChatListPrefsStore.clearManualUnreadInTransaction(vault, peer) || cancelledHeld
        }
        val value = JSONObject(data.toString(Charsets.UTF_8))
        val unread = value.getInt("unread")
        if (expectedUnread != null && unread != expectedUnread && !cancelledHeld) return false
        if (unread <= 0) {
            return ChatListPrefsStore.clearManualUnreadInTransaction(vault, peer) || cancelledHeld
        }
        val currentLatest =
            optNonBlankString(value, "latestDisplay") ?: optNonBlankString(value, "latest")
        if (expectedLatestCursor != null && currentLatest != expectedLatestCursor) {
            return false
        }
        value.put("unread", 0).apply {
            remove("notificationMessage")
            remove("notificationConsent")
        }
        vault.put("thread", peer.toString(), value.toString().toByteArray(Charsets.UTF_8))
        ChatListPrefsStore.clearManualUnreadInTransaction(vault, peer)
        return true
    }

    fun composeDraft(peer: UUID): String = vault.transaction {
        vault.get("compose", peer.toString())?.toString(Charsets.UTF_8) ?: ""
    }

    fun saveComposeDraft(text: String, peer: UUID) {
        require(!co.fallsoft.vipi.crypto.Utf8ByteBounds.exceeds(text, MAX_DRAFT_BYTES))
        val encoded = text.toByteArray(Charsets.UTF_8)
        vault.transaction {
            if (encoded.isEmpty()) vault.remove("compose", peer.toString())
            else vault.put("compose", peer.toString(), encoded)
        }
    }

    fun clearComposeDraft(peer: UUID) {
        vault.transaction { vault.remove("compose", peer.toString()) }
    }

    fun notificationPosted(deliveries: Map<UUID, String>) = vault.transaction {
        for ((peer, id) in deliveries) vault.put(
            "posted-notification",
            peer.toString(),
            id.toByteArray(),
        )
    }

    fun deleteConversation(
        peer: UUID,
        removeContact: Boolean = true,
    ): MessageRequests.DeletedConversation =
        MessageRequests.deleteConversation(vault, peer, removeContact)

    companion object {
        // Editable drafts may exceed the 32 KiB send limit. Bound them at
        // 128 KiB (well within the vault’s 2 MiB record limit); never truncate.
        const val MAX_DRAFT_BYTES = 128 * 1024

        private fun optNonBlankString(obj: JSONObject, key: String): String? =
            if (!obj.has(key) || obj.isNull(key)) null
            else (obj.opt(key) as? String)?.takeIf { it.isNotBlank() }

        private fun cursorIndex(peer: UUID, createdAt: Long, id: UUID): String =
            "$peer/" + String.format(Locale.ROOT, "%019d", createdAt) + "/$id"

        /**
         * Removes [oldCursor] from `"history"` and repairs `thread` `latest` / `latestDisplay`
         * pointers atomically if either pointed at [oldCursor], never regressing `latest` behind
         * remaining newer history rows (e.g. under backward NTP clock step).
         */
        fun removeCursorAndRepairThreadInTransaction(
            vault: VaultStore,
            peer: UUID,
            oldCursor: String,
            replacementCursor: String,
            replacementCreatedAt: Long,
            replacementId: UUID,
        ) {
            vault.remove("history", oldCursor)
            val rawSummary = vault.get("thread", peer.toString()) ?: return
            val summary = JSONObject(rawSummary.toString(Charsets.UTF_8))
            val priorLatest = summary.optString("latest")
            val priorDisplay = optNonBlankString(summary, "latestDisplay") ?: priorLatest
            if (priorLatest != oldCursor && priorDisplay != oldCursor) return
            val remaining = vault.pageIDs("history", "$peer/", null, 50)
            var changed = false
            if (priorLatest == oldCursor) {
                val maxRemaining = remaining.firstOrNull()
                val repairedLatest =
                    if (maxRemaining != null && maxRemaining > replacementCursor) maxRemaining
                    else replacementCursor
                summary.put("latest", repairedLatest)
                changed = true
            }
            if (priorDisplay == oldCursor) {
                var bestCursor = replacementCursor
                var bestTuple =
                    Triple(
                        replacementCreatedAt,
                        replacementCreatedAt,
                        replacementId.toString().lowercase(Locale.ROOT),
                    )
                for (cursor in remaining) {
                    val tuple = sortTuple(vault, cursor) ?: continue
                    if (compareSortTuples(tuple, bestTuple) > 0) {
                        bestTuple = tuple
                        bestCursor = cursor
                    }
                }
                summary.put("latestDisplay", bestCursor)
                changed = true
            }
            if (changed) {
                vault.put(
                    "thread",
                    peer.toString(),
                    summary.toString().toByteArray(Charsets.UTF_8),
                )
            }
        }

        private fun compareSortTuples(
            a: Triple<Long, Long, String>,
            b: Triple<Long, Long, String>,
        ): Int {
            val c1 = a.first.compareTo(b.first)
            if (c1 != 0) return c1
            val c2 = a.second.compareTo(b.second)
            if (c2 != 0) return c2
            return a.third.compareTo(b.third)
        }

        private fun sortTuple(vault: VaultStore, cursor: String): Triple<Long, Long, String>? {
            val refRaw = vault.get("history", cursor) ?: return null
            val ref =
                runCatching { JSONObject(refRaw.toString(Charsets.UTF_8)) }.getOrNull()
                    ?: return null
            val kind = ref.optString("kind").takeIf { it.isNotEmpty() } ?: return null
            val id = ref.optString("id").takeIf { it.isNotEmpty() } ?: return null
            val bytes = vault.get(kind, id) ?: return null
            return runCatching {
                when (kind) {
                    "imported" -> {
                        val row = JSONObject(bytes.toString(Charsets.UTF_8))
                        val ts = row.getLong("sent_at_ms")
                        Triple(ts, ts, row.getString("id").lowercase(Locale.ROOT))
                    }
                    "draft" -> {
                        val draft = DraftChat.parse(bytes)
                        Triple(
                            draft.createdAt,
                            draft.createdAt,
                            draft.id.toString().lowercase(Locale.ROOT),
                        )
                    }
                    else -> {
                        val stored = StoredChat.parse(bytes)
                        Triple(
                            stored.serverAcceptedAtMs ?: stored.envelope.createdAt,
                            stored.envelope.createdAt,
                            stored.envelope.id.toString().lowercase(Locale.ROOT),
                        )
                    }
                }
            }
                .getOrNull()
        }

        fun refreshDisplayLatest(
            vault: VaultStore,
            peer: UUID,
            id: UUID,
            createdAt: Long,
            serverAcceptedAtMs: Long,
        ) {
            val validAccepted = serverAcceptedAtMs.takeIf { it > 0L } ?: return
            val index = cursorIndex(peer, createdAt, id)
            if (vault.get("history", index) == null) return
            val summaryRaw = vault.get("thread", peer.toString()) ?: return
            val summary = JSONObject(summaryRaw.toString(Charsets.UTF_8))
            val incomingTuple =
                Triple(validAccepted, createdAt, id.toString().lowercase(Locale.ROOT))
            val displayPointer =
                optNonBlankString(summary, "latestDisplay") ?: summary.getString("latest")
            val currentTuple = sortTuple(vault, displayPointer)
            if (currentTuple == null || compareSortTuples(incomingTuple, currentTuple) > 0) {
                summary.put("latestDisplay", index)
                vault.put(
                    "thread",
                    peer.toString(),
                    summary.toString().toByteArray(Charsets.UTF_8),
                )
            }
        }

        fun record(
            vault: VaultStore,
            kind: String,
            id: UUID,
            peer: UUID,
            createdAt: Long,
            unread: Boolean = false,
            serverAcceptedAtMs: Long? = null,
            silent: Boolean = false,
        ) {
            val index = cursorIndex(peer, createdAt, id)
            val exists = vault.get("history", index) != null
            val ref = JSONObject().put("kind", kind).put("id", id.toString())
            vault.put("history", index, ref.toString().toByteArray(Charsets.UTF_8))
            if (kind == "outgoing" || kind == "draft") {
                MessageRequests.markHasOutgoingInTransaction(vault, peer)
            } else if (kind == "imported") {
                val imported =
                    vault.get("imported", id.toString())?.let {
                        runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                    }
                if (
                    imported?.optString("direction") == "outgoing" ||
                        imported?.optBoolean("outgoing") == true
                ) {
                    MessageRequests.markHasOutgoingInTransaction(vault, peer)
                }
            }
            val summary =
                vault.get("thread", peer.toString())?.let {
                    JSONObject(it.toString(Charsets.UTF_8))
                }
                    ?: JSONObject()
                        .put("peer", peer.toString())
                        .put("latest", index)
                        .put("latestDisplay", index)
                        .put("unread", 0)
            // Capture prior pointers BEFORE advancing `latest`, so legacy summaries lacking
            // `latestDisplay` compare against the previous `latest` instead of the new `index`.
            val priorLatest = summary.getString("latest")
            val existingDisplay = optNonBlankString(summary, "latestDisplay")
            val displayPointer = existingDisplay ?: priorLatest
            // Keep `latest` strictly cursor-monotonic (`createdAt`-ordered) for backup safety.
            if (index > priorLatest) summary.put("latest", index)
            val validAccepted = serverAcceptedAtMs?.takeIf { it > 0L }
            val incomingTuple =
                Triple(validAccepted ?: createdAt, createdAt, id.toString().lowercase(Locale.ROOT))
            val currentTuple = sortTuple(vault, displayPointer)
            if (currentTuple != null && compareSortTuples(incomingTuple, currentTuple) > 0) {
                summary.put("latestDisplay", index)
            } else if (existingDisplay == null) {
                summary.put("latestDisplay", if (currentTuple == null) index else displayPointer)
            }
            if (!exists && unread) {
                summary.put("unread", Math.addExact(summary.getInt("unread"), 1))
                if (kind == "incoming") {
                    val consent =
                        vault.get("local", "notification-previews")?.toString(Charsets.UTF_8)
                    summary
                        .put("notificationMessage", id.toString())
                        .put("notificationConsent", consent)
                        .put("notificationDeliveryTracked", true)
                    val listPrefs = ChatListPrefsStore.getDirectInTransaction(vault, peer)
                    if (
                        ChatListRules.shouldAutoUnarchive(
                            archived = listPrefs.archived,
                            isIncoming = true,
                            isNewMessage = true,
                            isSilent = silent,
                            isMuted = listPrefs.muted,
                        )
                    ) {
                        ChatListPrefsStore.putDirectInTransaction(
                            vault,
                            peer,
                            listPrefs.copy(archived = false),
                        )
                    }
                }
            }
            vault.put("thread", peer.toString(), summary.toString().toByteArray(Charsets.UTF_8))
        }
    }
}
