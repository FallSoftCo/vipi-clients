package co.fallsoft.vipi.backup

import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.ConversationStreaks
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** All imported rows live outside the transport journal and confer no peer trust. */
internal class HistoryBackupStore(private val vault: VaultStore) {
    data class Imported(val added: Int, val unchanged: Int)

    internal fun portable(kind: String, bytes: ByteArray): JSONObject? {
        if (kind == "imported") return JSONObject(bytes.toString(Charsets.UTF_8))
        val saved = StoredChat.parse(bytes)
        if (saved.features.isNonTimelineEvent) return null
        if (
            kind == "outgoing" &&
                saved.state !in
                    setOf("accepted", "delivered", "read", "failed", "expired", "cancelled")
        )
            return null
        if (kind == "incoming" && saved.state != "delivered") return null
        val envelope = saved.envelope
        return JSONObject()
            .put("type", "message")
            .put("id", envelope.id.toString())
            .put(
                "peer_id",
                (if (kind == "outgoing") envelope.recipient else envelope.sender).toString(),
            )
            .put("direction", if (kind == "outgoing") "outgoing" else "incoming")
            .put("sent_at_ms", envelope.createdAt)
            .put("text", saved.text)
    }

    fun export(
        file: File,
        password: String,
        check: () -> Unit = {},
    ): HistoryBackupCodec.Summary = exportWithLimit(file, password, DEFAULT_INLINE_ROW_LIMIT, check)

    internal fun exportWithLimit(
        file: File,
        password: String,
        inlineRowLimit: Int = DEFAULT_INLINE_ROW_LIMIT,
        check: () -> Unit = {},
    ): HistoryBackupCodec.Summary =
        HistoryBackupCodec.write(file, password, vault.account, check) { emit ->
            vault.transaction {
                val peers = linkedSetOf<UUID>()
                val ids = HashSet<UUID>()
                val kinds = listOf("incoming", "outgoing", "imported")
                // Retain at most inlineRowLimit rows in memory so small histories stay single-pass,
                // while large histories (up to 200k messages) immediately drop the buffer and
                // stream in bounded 100-row pages without JVM OOM.
                var inlineRows: ArrayList<JSONObject>? =
                    if (inlineRowLimit > 0) ArrayList(minOf(inlineRowLimit, 64)) else null
                for (kind in kinds) {
                    var before: String? = null
                    while (true) {
                        val page = vault.pageIDs(kind, "", before, EXPORT_PAGE_SIZE)
                        if (page.isEmpty()) break
                        for (id in page) {
                            check()
                            val bytes = vault.get(kind, id) ?: continue
                            val row = portable(kind, bytes) ?: continue
                            val msgId = UUID.fromString(row.getString("id"))
                            require(ids.add(msgId)) { "Conflicting history IDs" }
                            peers.add(UUID.fromString(row.getString("peer_id")))
                            require(ids.size + peers.size + 2 <= 200_000)
                            val buf = inlineRows
                            if (buf != null) {
                                if (buf.size < inlineRowLimit) {
                                    buf.add(row)
                                } else {
                                    inlineRows = null
                                }
                            }
                        }
                        if (page.size < EXPORT_PAGE_SIZE) break
                        before = page.last()
                    }
                }
                for (peer in peers) {
                    check()
                    val contact =
                        vault.get("contact", peer.toString())?.let {
                            JSONObject(it.toString(Charsets.UTF_8))
                        }
                            ?: vault.get("imported-peer", peer.toString())?.let {
                                JSONObject(it.toString(Charsets.UTF_8))
                            }
                    val username =
                        (contact?.opt("username") as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    val displayName =
                        (contact?.opt("display_name") as? String)?.trim()?.takeIf {
                            it.isNotEmpty()
                        }
                    emit(
                        JSONObject()
                            .put("type", "peer")
                            .put("id", peer.toString())
                            .put("username", username ?: JSONObject.NULL)
                            .put("display_name", displayName ?: JSONObject.NULL)
                    )
                }
                val buffered = inlineRows
                if (buffered != null) {
                    for (row in buffered) {
                        check()
                        emit(row)
                    }
                } else {
                    // Large history: stream directly in bounded 100-row pages into the archive.
                    for (kind in kinds) {
                        var before: String? = null
                        while (true) {
                            val page = vault.pageIDs(kind, "", before, EXPORT_PAGE_SIZE)
                            if (page.isEmpty()) break
                            for (id in page) {
                                check()
                                val bytes = vault.get(kind, id) ?: continue
                                val row = portable(kind, bytes) ?: continue
                                emit(row)
                            }
                            if (page.size < EXPORT_PAGE_SIZE) break
                            before = page.last()
                        }
                    }
                }
            }
        }

    fun validate(file: File, password: String, check: () -> Unit = {}) =
        HistoryBackupCodec.inspect(file, password, vault.account, check)

    fun merge(
        file: File,
        password: String,
        confirmed: HistoryBackupCodec.Inspection,
        check: () -> Unit = {},
    ): Imported = vault.transaction {
        var added = 0
        var unchanged = 0
        // Reauthenticate the same owned encrypted staging file inside the atomic transaction.
        val actual =
            HistoryBackupCodec.inspect(file, password, vault.account, check) { row ->
                when (row.getString("type")) {
                    "peer" -> {
                        val id = row.getString("id")
                        if (
                            vault.get("contact", id) == null &&
                                vault.get("imported-peer", id) == null
                        )
                            vault.put(
                                "imported-peer",
                                id,
                                row.toString().toByteArray(Charsets.UTF_8),
                            )
                    }
                    "message" -> {
                        val id = row.getString("id")
                        val existing =
                            listOf("incoming", "outgoing", "imported").mapNotNull { kind ->
                                vault.get(kind, id)?.let { bytes ->
                                    if (kind == "imported")
                                        JSONObject(bytes.toString(Charsets.UTF_8))
                                    else
                                        StoredChat.parse(bytes).let { saved ->
                                            JSONObject()
                                                .put(
                                                    "peer_id",
                                                    (if (kind == "outgoing")
                                                            saved.envelope.recipient
                                                        else saved.envelope.sender)
                                                        .toString(),
                                                )
                                                .put(
                                                    "direction",
                                                    if (kind == "outgoing") "outgoing"
                                                    else "incoming",
                                                )
                                                .put("sent_at_ms", saved.envelope.createdAt)
                                                .put("text", saved.text)
                                        }
                                }
                            }
                        require(vault.get("draft", id) == null) { "Conflicting history ID" }
                        require(existing.size <= 1)
                        if (existing.isNotEmpty()) {
                            val previous = existing.single()
                            require(
                                listOf("peer_id", "direction", "text").all {
                                    previous.getString(it) == row.getString(it)
                                } && previous.getLong("sent_at_ms") == row.getLong("sent_at_ms")
                            ) {
                                "Conflicting history ID"
                            }
                            unchanged++
                        } else {
                            vault.put("imported", id, row.toString().toByteArray(Charsets.UTF_8))
                            val importedId = UUID.fromString(id)
                            val importedPeer = UUID.fromString(row.getString("peer_id"))
                            val importedTs = row.getLong("sent_at_ms")
                            val importedOutgoing = row.getString("direction") == "outgoing"
                            ConversationHistory.record(
                                vault,
                                "imported",
                                importedId,
                                importedPeer,
                                importedTs,
                            )
                            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                                vault = vault,
                                peer = importedPeer,
                                messageId = importedId,
                                timestampMs = importedTs,
                                outgoing = importedOutgoing,
                                senderId = if (importedOutgoing) vault.account else importedPeer,
                                text = row.getString("text"),
                            )
                            added++
                        }
                        ConversationStreaks.imported(vault, row)
                    }
                }
            }
        require(actual == confirmed) { "Backup changed after confirmation" }
        Imported(added, unchanged)
    }

    companion object {
        private const val EXPORT_PAGE_SIZE = 100
        internal const val DEFAULT_INLINE_ROW_LIMIT = 250

        fun item(row: JSONObject, cursor: String) =
            ChatItem(
                UUID.fromString(row.getString("id")),
                UUID.fromString(row.getString("peer_id")),
                row.getString("text"),
                row.getLong("sent_at_ms"),
                row.getString("direction") == "outgoing",
                "imported",
                cursor,
            )
    }
}
