package co.fallsoft.vipi.backup

import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.ConversationStreaks
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.DeferredThreadStateMachine
import co.fallsoft.vipi.quota.ImmersionQuotaCore
import co.fallsoft.vipi.sounds.CustomSoundsCore
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** All imported rows live outside the transport journal and confer no peer trust. */
internal class HistoryBackupStore(private val vault: VaultStore) {
    data class Imported(val added: Int, val unchanged: Int)

    internal fun portable(kind: String, bytes: ByteArray, recordKey: String = ""): JSONObject? {
        if (
            DeferredThreadStateMachine.shouldStripVaultKindFromBackup(kind) ||
                CustomSoundsCore.shouldStripVaultKindFromBackup(kind) ||
                ImmersionQuotaCore.shouldExcludeFromHistoryBackup(kind, recordKey)
        ) {
            return null
        }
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

    private inline fun forEachPortableRecord(
        kinds: List<String>,
        crossinline check: () -> Unit,
        crossinline onRecord: (JSONObject) -> Unit,
    ) {
        for (kind in kinds) {
            var before: String? = null
            while (true) {
                check()
                // Read at most EXPORT_PAGE_SIZE rows per short readTransaction and release SQLite
                // before invoking onRecord() so AES-GCM encryption and disk I/O never pin a WAL
                // snapshot or hold vault locks across a 200k-message export.
                val (pageSize, pageRows, lastId) =
                    vault.readTransaction {
                        val page = vault.pageIDs(kind, "", before, EXPORT_PAGE_SIZE)
                        if (page.isEmpty())
                            return@readTransaction Triple<Int, List<JSONObject>, String?>(
                                0,
                                emptyList(),
                                null,
                            )
                        val rows = ArrayList<JSONObject>(page.size)
                        for (id in page) {
                            check()
                            val bytes = vault.get(kind, id) ?: continue
                            val row = portable(kind, bytes, recordKey = id) ?: continue
                            rows.add(row)
                        }
                        Triple<Int, List<JSONObject>, String?>(page.size, rows, page.last())
                    }
                if (pageSize == 0) break
                for (row in pageRows) {
                    check()
                    onRecord(row)
                }
                if (pageSize < EXPORT_PAGE_SIZE) break
                before = lastId
            }
        }
    }

    private fun readPeerBatchInTransaction(
        peerBatch: List<UUID>,
        check: () -> Unit,
    ): List<JSONObject> {
        val out = ArrayList<JSONObject>(peerBatch.size)
        for (peer in peerBatch) {
            check()
            val contact =
                vault.get("contact", peer.toString())?.let {
                    JSONObject(it.toString(Charsets.UTF_8))
                }
                    ?: vault.get("imported-peer", peer.toString())?.let {
                        JSONObject(it.toString(Charsets.UTF_8))
                    }
            val username = (contact?.opt("username") as? String)?.trim()?.takeIf { it.isNotEmpty() }
            val displayName =
                (contact?.opt("display_name") as? String)?.trim()?.takeIf { it.isNotEmpty() }
            out.add(
                JSONObject()
                    .put("type", "peer")
                    .put("id", peer.toString())
                    .put("username", username ?: JSONObject.NULL)
                    .put("display_name", displayName ?: JSONObject.NULL)
            )
        }
        return out
    }

    private fun readPeerBatch(peerBatch: List<UUID>, check: () -> Unit): List<JSONObject> =
        vault.readTransaction {
            readPeerBatchInTransaction(peerBatch, check)
        }

    private fun tryReadInlineExport(
        kinds: List<String>,
        inlineRowLimit: Int,
        check: () -> Unit,
    ): Pair<List<JSONObject>, List<JSONObject>>? {
        if (inlineRowLimit <= 0) return null
        return vault.readTransaction {
            val peers = linkedSetOf<UUID>()
            val ids = HashSet<UUID>()
            val rows = ArrayList<JSONObject>(minOf(inlineRowLimit, 64))
            for (kind in kinds) {
                var before: String? = null
                while (true) {
                    check()
                    val page = vault.pageIDs(kind, "", before, EXPORT_PAGE_SIZE)
                    if (page.isEmpty()) break
                    for (id in page) {
                        check()
                        val bytes = vault.get(kind, id) ?: continue
                        val row = portable(kind, bytes, recordKey = id) ?: continue
                        if (rows.size >= inlineRowLimit) return@readTransaction null
                        val msgId = UUID.fromString(row.getString("id"))
                        require(ids.add(msgId)) { "Conflicting history IDs" }
                        peers.add(UUID.fromString(row.getString("peer_id")))
                        rows.add(row)
                    }
                    if (page.size < EXPORT_PAGE_SIZE) break
                    before = page.last()
                }
            }
            readPeerBatchInTransaction(peers.toList(), check) to rows
        }
    }

    internal fun exportWithLimit(
        file: File,
        password: String,
        inlineRowLimit: Int = DEFAULT_INLINE_ROW_LIMIT,
        check: () -> Unit = {},
    ): HistoryBackupCodec.Summary =
        HistoryBackupCodec.write(file, password, vault.account, check) { emit ->
            val kinds = exportableKinds(listOf("incoming", "outgoing", "imported"))
            // Small histories (<= inlineRowLimit) complete in a single short readTransaction and
            // release SQLite completely before AES-GCM encryption and disk writes begin.
            val inlineExport = tryReadInlineExport(kinds, inlineRowLimit, check)
            if (inlineExport != null) {
                for (peerRow in inlineExport.first) {
                    check()
                    emit(peerRow)
                }
                for (row in inlineExport.second) {
                    check()
                    emit(row)
                }
                return@write
            }
            // Large histories: scan and stream strictly in bounded 100-row read-transaction pages,
            // releasing SQLite between every chunk so WAL snapshots stay short and memory bounded.
            val peers = linkedSetOf<UUID>()
            val ids = HashSet<UUID>()
            forEachPortableRecord(kinds, check) { row ->
                val msgId = UUID.fromString(row.getString("id"))
                require(ids.add(msgId)) { "Conflicting history IDs" }
                peers.add(UUID.fromString(row.getString("peer_id")))
                require(ids.size + peers.size + 2 <= 200_000)
            }
            for (peerBatch in peers.chunked(EXPORT_PAGE_SIZE)) {
                check()
                val encodedPeers = readPeerBatch(peerBatch, check)
                for (peerRow in encodedPeers) {
                    check()
                    emit(peerRow)
                }
            }
            // Skip records added after Pass 1 so no message references an un-emitted peer.
            forEachPortableRecord(kinds, check) { row ->
                val msgId = UUID.fromString(row.getString("id"))
                if (msgId in ids) emit(row)
            }
        }

    fun validate(file: File, password: String, check: () -> Unit = {}) =
        HistoryBackupCodec.inspect(file, password, vault.account, check)

    fun merge(
        file: File,
        password: String,
        confirmed: HistoryBackupCodec.Inspection,
        check: () -> Unit = {},
    ): Imported {
        // Verify SHA-256 pre-check and run 600k-iteration PBKDF2 strictly outside the vault write
        // transaction so readers/writers are never stalled and lock order stays clean.
        val prepared =
            HistoryBackupCodec.prepareRead(
                file = file,
                password = password,
                expectedSha256 = confirmed.sha256,
                check = check,
            )
        val expectedRecords =
            confirmed.summary.peers.toLong() + confirmed.summary.messages.toLong() + 2L
        if (
            expectedRecords <= MERGE_INLINE_ROW_LIMIT &&
                prepared.fileLength <= MERGE_MAX_BUFFERED_BYTES
        ) {
            return mergeBufferedAtomically(file, prepared, confirmed, check)
        }
        return prepared.use {
            vault.transaction {
                var added = 0
                var unchanged = 0
                // Large archive: stream from the exact pinned FileChannel inside a single atomic
                // transaction so memory stays bounded, TOCTOU swaps are impossible, and any error
                // or cooperative cancellation rolls back the entire merge cleanly.
                val actual =
                    HistoryBackupCodec.inspectWithPrepared(file, prepared, vault.account, check) {
                        row ->
                        when (mergeRowInTransaction(row)) {
                            MergeOutcome.ADDED -> added++
                            MergeOutcome.UNCHANGED -> unchanged++
                            MergeOutcome.IGNORED -> Unit
                        }
                    }
                if (actual != confirmed) {
                    throw HistoryBackupCodec.BackupIntegrityChangedException()
                }
                Imported(added, unchanged)
            }
        }
    }

    private fun mergeBufferedAtomically(
        file: File,
        prepared: HistoryBackupCodec.PreparedRead,
        confirmed: HistoryBackupCodec.Inspection,
        check: () -> Unit,
    ): Imported = prepared.use {
        // Decrypt, StrictFlatJsonParser-validate, and SHA-256-verify the pinned FileChannel
        // completely outside the SQLite write lock before committing rows atomically. The
        // derived key is zeroed inside inspectWithPrepared before entering vault.transaction.
        val stagedRows = ArrayList<JSONObject>()
        val actual =
            HistoryBackupCodec.inspectWithPrepared(
                file = file,
                prepared = prepared,
                account = vault.account,
                closeChannel = false,
                check = check,
            ) { row ->
                if (stagedRows.size >= MERGE_INLINE_ROW_LIMIT) {
                    throw HistoryBackupCodec.BackupIntegrityChangedException()
                }
                stagedRows.add(row)
            }
        if (actual != confirmed) {
            throw HistoryBackupCodec.BackupIntegrityChangedException()
        }
        vault.transaction {
            // Re-verify the pinned inode digest matches confirmed.sha256 right before commit
            // so even an in-place overwrite between decryption and commit aborts atomically.
            HistoryBackupCodec.verifyPinnedChannelUnchanged(prepared, check)
            var added = 0
            var unchanged = 0
            for (chunk in stagedRows.chunked(MERGE_CHUNK_SIZE)) {
                check()
                for (row in chunk) {
                    check()
                    when (mergeRowInTransaction(row)) {
                        MergeOutcome.ADDED -> added++
                        MergeOutcome.UNCHANGED -> unchanged++
                        MergeOutcome.IGNORED -> Unit
                    }
                }
            }
            Imported(added, unchanged)
        }
    }

    private enum class MergeOutcome {
        ADDED,
        UNCHANGED,
        IGNORED,
    }

    private fun mergeRowInTransaction(row: JSONObject): MergeOutcome {
        val type = row.getString("type")
        val id = row.optString("id", "")
        if (ImmersionQuotaCore.shouldExcludeFromHistoryBackup(type, id)) {
            return MergeOutcome.IGNORED
        }
        return when (type) {
            "peer" -> {
                if (vault.get("contact", id) == null && vault.get("imported-peer", id) == null) {
                    vault.put("imported-peer", id, row.toString().toByteArray(Charsets.UTF_8))
                }
                MergeOutcome.IGNORED
            }
            "message" -> mergeMessageRowInTransaction(row)
            else -> MergeOutcome.IGNORED
        }
    }

    private fun mergeMessageRowInTransaction(row: JSONObject): MergeOutcome {
        val id = row.getString("id")
        val existing = loadExistingMessageRowsInTransaction(id)
        require(vault.get("draft", id) == null) { "Conflicting history ID" }
        require(existing.size <= 1)
        val outcome =
            if (existing.isNotEmpty()) {
                val previous = existing.single()
                require(
                    listOf("peer_id", "direction", "text").all {
                        previous.getString(it) == row.getString(it)
                    } && previous.getLong("sent_at_ms") == row.getLong("sent_at_ms")
                ) {
                    "Conflicting history ID"
                }
                MergeOutcome.UNCHANGED
            } else {
                insertImportedMessageInTransaction(id, row)
                MergeOutcome.ADDED
            }
        ConversationStreaks.imported(vault, row)
        return outcome
    }

    private fun loadExistingMessageRowsInTransaction(id: String): List<JSONObject> =
        listOf("incoming", "outgoing", "imported").mapNotNull { kind ->
            vault.get(kind, id)?.let { bytes ->
                if (kind == "imported") JSONObject(bytes.toString(Charsets.UTF_8))
                else
                    StoredChat.parse(bytes).let { saved ->
                        JSONObject()
                            .put(
                                "peer_id",
                                (if (kind == "outgoing") saved.envelope.recipient
                                    else saved.envelope.sender)
                                    .toString(),
                            )
                            .put("direction", if (kind == "outgoing") "outgoing" else "incoming")
                            .put("sent_at_ms", saved.envelope.createdAt)
                            .put("text", saved.text)
                    }
            }
        }

    private fun insertImportedMessageInTransaction(id: String, row: JSONObject) {
        vault.put("imported", id, row.toString().toByteArray(Charsets.UTF_8))
        val importedId = UUID.fromString(id)
        val importedPeer = UUID.fromString(row.getString("peer_id"))
        val importedTs = row.getLong("sent_at_ms")
        val importedOutgoing = row.getString("direction") == "outgoing"
        ConversationHistory.record(vault, "imported", importedId, importedPeer, importedTs)
        ChatMediaDrawerStore.indexDirectMessageInTransaction(
            vault = vault,
            peer = importedPeer,
            messageId = importedId,
            timestampMs = importedTs,
            outgoing = importedOutgoing,
            senderId = if (importedOutgoing) vault.account else importedPeer,
            text = row.getString("text"),
        )
    }

    companion object {
        private const val EXPORT_PAGE_SIZE = 100
        private const val MERGE_CHUNK_SIZE = 100
        internal const val MERGE_INLINE_ROW_LIMIT = 500
        private const val MERGE_MAX_BUFFERED_BYTES = 4L * 1024L * 1024L
        internal const val DEFAULT_INLINE_ROW_LIMIT = 250

        /**
         * Filters out local alarm/hold/routine-hint and immersion quota/trend vault kinds that must
         * never leak in `.vipihistory` backups.
         */
        internal fun exportableKinds(candidates: List<String>): List<String> =
            candidates.filterNot { kind ->
                DeferredThreadStateMachine.shouldStripVaultKindFromBackup(kind) ||
                    CustomSoundsCore.shouldStripVaultKindFromBackup(kind) ||
                    ImmersionQuotaCore.shouldExcludeFromHistoryBackup(kind, "")
            }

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
