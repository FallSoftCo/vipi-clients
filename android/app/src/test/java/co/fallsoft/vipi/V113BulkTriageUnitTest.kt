package co.fallsoft.vipi

import co.fallsoft.vipi.chat.BulkTriageRules
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatListPrefs
import co.fallsoft.vipi.chat.ChatListPrefsStore
import co.fallsoft.vipi.chat.ChatListRules
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatThread
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequestSelectionPersistence
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PinDecision
import co.fallsoft.vipi.chat.RequestFilterMode
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.hasMainInboxGuestPeers
import co.fallsoft.vipi.chat.shouldStackBulkRequestActions
import co.fallsoft.vipi.chat.shouldUseCompactDmChrome
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class V113BulkTriageUnitTest {

    private class CountingVault(private val delegate: TestVaultStore) : VaultStore {
        override val account: UUID
            get() = delegate.account

        var txCount = 0
            private set

        fun reset() {
            txCount = 0
            delegate.resetCounters()
        }

        override fun <T> transaction(block: () -> T): T {
            txCount++
            return delegate.transaction(block)
        }

        override fun get(kind: String, id: String): ByteArray? = delegate.get(kind, id)

        override fun put(kind: String, id: String, value: ByteArray) = delegate.put(kind, id, value)

        override fun remove(kind: String, id: String) = delegate.remove(kind, id)

        override fun ids(kind: String): List<String> = delegate.ids(kind)

        override fun pageIDs(kind: String, prefix: String, before: String?, limit: Int) =
            delegate.pageIDs(kind, prefix, before, limit)
    }

    private fun loadContract(): JSONObject {
        val candidates =
            listOf(
                File("../qa/protocol/bulk-triage-v1.json"),
                File("qa/protocol/bulk-triage-v1.json"),
                File("../../qa/protocol/bulk-triage-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error(
                    "Could not locate qa/protocol/bulk-triage-v1.json from ${File(".").absolutePath}"
                )
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun bulkTriageWireContractMatchesSharedFixtureAndIsGuestSerialization() {
        val contract = loadContract()
        assertEquals(1, contract.getInt("version"))
        val batch = contract.getJSONObject("batch_block")
        assertEquals("POST", batch.getString("method"))
        assertEquals(BulkTriageRules.BATCH_BLOCK_PATH, batch.getString("path"))
        assertEquals(200, batch.getInt("status"))
        assertEquals(BulkTriageRules.MAX_BATCH_BLOCK_USER_IDS, batch.getInt("max_user_ids"))
        assertEquals(listOf("user_ids"), jsonList(batch.getJSONArray("request_fields")))
        assertEquals(
            listOf("blocked", "unavailable", "skipped_self"),
            jsonList(batch.getJSONArray("response_fields")),
        )

        val guestFlag = contract.getJSONObject("peer_profile_guest_flag")
        assertEquals("is_guest", guestFlag.getString("field"))
        assertTrue(guestFlag.getBoolean("omit_when_false_or_unauthorized"))
        assertEquals(
            listOf("signal_session_and_identity", "server_dequeue_receipt_rows", "blocked_markers"),
            jsonList(contract.getJSONArray("bulk_delete_preserve_invariants")),
        )
        assertEquals("single_item_only_with_evidence", contract.getString("report_policy"))

        val peerId = UUID.randomUUID()
        val omitted =
            ChatProfile.parse(
                JSONObject()
                    .put("id", peerId.toString())
                    .put("username", "alice")
                    .put("display_name", "Alice")
            )
        assertFalse(omitted.isGuest)
        assertFalse(omitted.json().has("is_guest"))

        val guest =
            ChatProfile.parse(
                JSONObject()
                    .put("id", peerId.toString())
                    .put("username", "bob")
                    .put("display_name", "Bob")
                    .put("is_guest", true)
            )
        assertTrue(guest.isGuest)
        assertTrue(guest.json().getBoolean("is_guest"))

        val parsedExplicitFalse =
            ChatProfile.parse(
                JSONObject()
                    .put("id", peerId.toString())
                    .put("username", "carol")
                    .put("display_name", "Carol")
                    .put("is_guest", false)
            )
        assertFalse(parsedExplicitFalse.isGuest)
        assertFalse(parsedExplicitFalse.json().has("is_guest"))
    }

    @Test
    fun hundredRequestStressTestSinglePassBulkDeletePreservesCryptoReceiptsAndBlocks() {
        val account = UUID.fromString("10000000-0000-4000-8000-000000000001")
        val backing = TestVaultStore(account)
        val vault = CountingVault(backing)
        val targetPeers =
            (1..100).map { i -> UUID.nameUUIDFromBytes("req-$i".toByteArray()) }.toSet()
        val bystander = UUID.nameUUIDFromBytes("bystander".toByteArray())
        val allPeers = targetPeers + bystander
        val receiptIds = mutableListOf<UUID>()

        vault.transaction {
            for (peer in allPeers) {
                val msgId = UUID.randomUUID()
                val draftId = UUID.randomUUID()
                val outId = UUID.randomUUID()
                val importedId = UUID.randomUUID()
                val receiptId = msgId
                receiptIds += receiptId
                val key = peer.toString()
                val directRef = ConversationRef.Direct(peer).storageKey
                val env = ChatEnvelope(msgId, peer, account, 1_000L, 1, byteArrayOf(1))
                val outEnv = ChatEnvelope(outId, account, peer, 1_001L, 1, byteArrayOf(2))
                backing.put(
                    "incoming",
                    msgId.toString(),
                    StoredChat(env, "hi $key", "delivered").encode(),
                )
                backing.put(
                    "outgoing",
                    outId.toString(),
                    StoredChat(outEnv, "yo $key", "accepted").encode(),
                )
                backing.put(
                    "draft",
                    draftId.toString(),
                    DraftChat(draftId, peer, "draft $key", 1_002L, "queued").encode(),
                )
                backing.put(
                    "imported",
                    importedId.toString(),
                    JSONObject().put("peer", key).put("text", "imp").toString().toByteArray(),
                )
                ConversationHistory.record(backing, "incoming", msgId, peer, 1_000L, unread = true)
                backing.put(
                    "contact",
                    key,
                    ChatProfile(peer, "u${key.take(6)}", "User", isGuest = peer.hashCode() % 2 == 0)
                        .json()
                        .toString()
                        .toByteArray(),
                )
                backing.put("compose", key, "wip".toByteArray())
                ChatListPrefsStore.putDirectInTransaction(
                    backing,
                    peer,
                    ChatListPrefs(pinnedAtMs = 500L),
                )
                backing.put("sealed-delivery-receipt", "sr-$key", key.toByteArray())
                backing.put("read-pending", "q.rp-$key", key.toByteArray())
                backing.put("peer-learning-sent", "delivered:$directRef:1", byteArrayOf(1))
                backing.put("peer-tz-sent", "delivered:$directRef:1", byteArrayOf(1))
                backing.put("peer-pay-sent", "delivered:$directRef:1", byteArrayOf(1))
                // Preserved invariants: Signal session/identity, opaque receipt rows, blocked
                // markers.
                backing.put("session", key, byteArrayOf(9, 9))
                backing.put("identity", key, byteArrayOf(8, 8))
                backing.put("peer-device", key, byteArrayOf(7, 7))
                backing.put("identity-verification", key, byteArrayOf(6, 6))
                backing.put("receipt", receiptId.toString(), byteArrayOf(1))
                backing.put("blocked", key, byteArrayOf(1))
            }
            // Also seed one unmigrated legacy translation entry to confirm single scan.
            backing.put(
                "incremental-message",
                "legacy-1",
                JSONObject()
                    .put("original", "hello")
                    .put("meaning_language", "en")
                    .put("practice_language", "es")
                    .toString()
                    .toByteArray(),
            )
        }

        vault.reset()
        val deleted = vault.transaction {
            MessageRequests.deleteConversationsInTransaction(vault, targetPeers)
        }

        assertEquals("must run in exactly 1 transaction", 1, vault.txCount)
        assertEquals(400, deleted.removedMessages)
        // Single-pass O(1) global table scans across all 100 peers: well under 25 total ids() calls
        // (naive per-peer loop would invoke ids() > 1,000 times!).
        assertTrue(
            "Expected single-pass O(1) ids() scans, got ${backing.idsCalls}",
            backing.idsCalls <= 25,
        )

        for (peer in targetPeers) {
            val key = peer.toString()
            assertNull(backing.rawValue("thread", key))
            assertNull(backing.rawValue("contact", key))
            assertNull(backing.rawValue("compose", key))
            assertNull(backing.rawValue("sealed-delivery-receipt", "sr-$key"))
            assertNull(backing.rawValue("read-pending", "q.rp-$key"))
            assertNull(
                backing.rawValue(ChatListRules.DM_VAULT_KIND, ChatListPrefsStore.storageKey(peer))
            )
            assertNotNull(
                "Signal session must survive bulk delete",
                backing.rawValue("session", key),
            )
            assertNotNull(
                "Signal identity must survive bulk delete",
                backing.rawValue("identity", key),
            )
            assertNotNull(
                "peer-device must survive bulk delete",
                backing.rawValue("peer-device", key),
            )
            assertNotNull(
                "identity-verification must survive bulk delete",
                backing.rawValue("identity-verification", key),
            )
            assertNotNull(
                "blocked marker must survive bulk delete",
                backing.rawValue("blocked", key),
            )
        }
        assertEquals(101, backing.rawKeys("receipt").size)
        for (receiptId in receiptIds) {
            assertNotNull(
                "opaque server-dequeue receipt must survive bulk delete",
                backing.rawValue("receipt", receiptId.toString()),
            )
        }
        // Bystander peer untouched.
        assertNotNull(backing.rawValue("thread", bystander.toString()))
        assertNotNull(backing.rawValue("contact", bystander.toString()))
        assertNotNull(backing.rawValue("compose", bystander.toString()))
        assertNotNull(
            backing.rawValue(ChatListRules.DM_VAULT_KIND, ChatListPrefsStore.storageKey(bystander))
        )
        assertEquals(1, backing.rawKeys("incoming").size)
        assertEquals(1, backing.rawKeys("outgoing").size)
        assertEquals(1, backing.rawKeys("draft").size)
        assertEquals(1, backing.rawKeys("imported").size)
    }

    @Test
    fun bulkAcceptAndBulkMarkReadDirectAndGroupsExecuteInSingleTransactionAndPreserveWatermark() {
        val account = UUID.fromString("20000000-0000-4000-8000-000000000001")
        val backing = TestVaultStore(account)
        val vault = CountingVault(backing)
        val history = ConversationHistory(vault)
        val peers = (1..20).map { i -> UUID.nameUUIDFromBytes("dm-$i".toByteArray()) }
        val racingPeer = UUID.nameUUIDFromBytes("racing".toByteArray())
        val manualOnlyPeer = UUID.nameUUIDFromBytes("manual".toByteArray())

        vault.transaction {
            for (peer in peers + racingPeer) {
                ConversationHistory.record(
                    backing,
                    "incoming",
                    UUID.randomUUID(),
                    peer,
                    1_000L,
                    unread = true,
                )
            }
            ConversationHistory.record(
                backing,
                "incoming",
                UUID.randomUUID(),
                racingPeer,
                2_000L,
                unread = true,
            )
            ChatListPrefsStore.putDirectInTransaction(
                backing,
                manualOnlyPeer,
                ChatListPrefs(manualUnread = true),
            )
        }

        // Bulk Accept in 1 transaction.
        vault.reset()
        vault.transaction { MessageRequests.acceptBatchInTransaction(vault, peers) }
        assertEquals(1, vault.txCount)
        for (peer in peers) {
            assertNotNull(backing.rawValue(MessageRequests.RECORD_ACCEPTED, peer.toString()))
        }

        // Bulk Mark Read in 1 transaction with expectedUnread guard protecting racing arrival.
        val requests =
            peers.map { ConversationHistory.DirectMarkReadRequest(it, expectedUnread = 1) } +
                ConversationHistory.DirectMarkReadRequest(manualOnlyPeer, expectedUnread = 0) +
                ConversationHistory.DirectMarkReadRequest(racingPeer, expectedUnread = 1)
        vault.reset()
        val updatedPeers = history.markReadBatch(requests)
        assertEquals(1, vault.txCount)
        assertEquals(21, updatedPeers.size)
        assertFalse(racingPeer in updatedPeers)
        assertEquals(
            0,
            JSONObject(
                    backing.rawValue("thread", peers.first().toString())!!.toString(Charsets.UTF_8)
                )
                .getInt("unread"),
        )
        assertEquals(
            2,
            JSONObject(backing.rawValue("thread", racingPeer.toString())!!.toString(Charsets.UTF_8))
                .getInt("unread"),
        )
        assertNull(
            backing.rawValue(
                ChatListRules.DM_VAULT_KIND,
                ChatListPrefsStore.storageKey(manualOnlyPeer),
            )
        )

        // Groups bulk mark-read preserves R4-P0-5 readWatermarkMs monotonically in 1 transaction.
        val groupsStore = GroupsStore(vault)
        val groupIds = (1..15).map { i -> UUID.nameUUIDFromBytes("grp-$i".toByteArray()) }
        val sender = UUID.nameUUIDFromBytes("sender".toByteArray())
        for (gid in groupIds) {
            groupsStore.saveMessage(
                GroupMessage(
                    UUID.randomUUID(),
                    gid,
                    1,
                    1,
                    sender,
                    "m",
                    5_000L,
                    GroupDelivery.RECEIVED,
                )
            )
            groupsStore.preferences(gid) {
                it.copy(
                    readWatermarkMs = if (gid == groupIds.first()) 9_000L else 1_000L,
                    manualUnread = true,
                )
            }
            vault.transaction {
                backing.put(
                    GroupNotificationSupport.POSTED_GROUP_NOTIFICATION_KIND,
                    gid.toString(),
                    "x".toByteArray(),
                )
            }
        }
        vault.reset()
        val updatedGroups = groupsStore.markAllCurrentReadBatch(groupIds, account)
        assertEquals(1, vault.txCount)
        assertEquals(15, updatedGroups.size)
        assertEquals(
            "watermark must never regress",
            9_000L,
            updatedGroups.getValue(groupIds.first()).readWatermarkMs,
        )
        assertEquals(
            "watermark advances to newest incoming",
            5_000L,
            updatedGroups.getValue(groupIds.last()).readWatermarkMs,
        )
        for (gid in groupIds) {
            val prefs = updatedGroups.getValue(gid)
            assertFalse(prefs.manualUnread)
            assertTrue(prefs.explicitUnread.isEmpty())
            assertNull(
                backing.rawValue(
                    GroupNotificationSupport.POSTED_GROUP_NOTIFICATION_KIND,
                    gid.toString(),
                )
            )
        }
    }

    @Test
    fun bulkUnpinFreesMaxPinnedSlotsAndRespectsCap() {
        var pinnedCount = ChatListRules.MAX_PINNED
        val (_, blockedDecision) =
            ChatListRules.applyPinToggle(
                ChatListPrefs(),
                existingPinned = pinnedCount,
                nowMs = 100L,
            )
        assertEquals(PinDecision.PIN_LIMIT_REACHED, blockedDecision)

        // Bulk unpinning 2 pinned chats brings count to 3 so a new pin succeeds.
        val unpinned1 = ChatListPrefs(pinnedAtMs = 10L).copy(pinnedAtMs = null)
        val unpinned2 = ChatListPrefs(pinnedAtMs = 20L).copy(pinnedAtMs = null)
        assertFalse(unpinned1.isPinned)
        assertFalse(unpinned2.isPinned)
        pinnedCount -= 2
        val (newlyPinned, okDecision) =
            ChatListRules.applyPinToggle(
                ChatListPrefs(),
                existingPinned = pinnedCount,
                nowMs = 200L,
            )
        assertEquals(PinDecision.OK, okDecision)
        assertEquals(200L, newlyPinned.pinnedAtMs)
    }

    @Test
    fun batchBlockChunksDedupesSkipsSelfHandlesUnavailableAndFallback() = runBlocking {
        val selfId = UUID.nameUUIDFromBytes("self".toByteArray())
        val peers = (1..205).map { i -> UUID.nameUUIDFromBytes("blk-$i".toByteArray()) }
        val inputWithDupesAndSelf = peers + peers.take(5) + listOf(selfId)
        val receivedChunks = mutableListOf<List<UUID>>()
        val confirmedChunks = AtomicInteger(0)

        val result =
            BulkTriageRules.blockPeersBatchWithTransport(
                rawPeers = inputWithDupesAndSelf,
                selfId = selfId,
                requestBatch = { chunk ->
                    receivedChunks += chunk
                    val blockedArr = JSONArray()
                    val unavailArr = JSONArray()
                    chunk.forEachIndexed { idx, uuid ->
                        if (idx == 0) unavailArr.put(uuid.toString())
                        else blockedArr.put(uuid.toString())
                    }
                    JSONObject()
                        .put("blocked", blockedArr)
                        .put("unavailable", unavailArr)
                        .put("skipped_self", JSONArray().put(selfId.toString()))
                },
                requestSingleFallback = {
                    fail("Fallback must not fire on 200")
                    false
                },
                onChunkConfirmed = { confirmedChunks.incrementAndGet() },
            )

        assertEquals(listOf(100, 100, 5), receivedChunks.map { it.size })
        assertEquals(3, confirmedChunks.get())
        assertEquals(3, result.unavailable.size)
        assertEquals(202, result.blocked.size)
        assertEquals(setOf(selfId), result.skippedSelf)
        assertEquals(205, result.localBlockTargets.size)
        assertFalse(selfId in result.localBlockTargets)

        // 404/405 falls back cleanly to single PUT; single 404 treated as unavailable.
        val fallbackPeers = listOf(peers[0], peers[1], peers[2])
        val fallbackResult =
            BulkTriageRules.blockPeersBatchWithTransport(
                rawPeers = fallbackPeers,
                selfId = selfId,
                requestBatch = { throw ServiceFailure(404, "not_found") },
                requestSingleFallback = { it != peers[1] },
            )
        assertEquals(setOf(peers[0], peers[2]), fallbackResult.blocked)
        assertEquals(setOf(peers[1]), fallbackResult.unavailable)

        // Non-404/405 errors MUST propagate.
        try {
            BulkTriageRules.blockPeersBatchWithTransport(
                rawPeers = listOf(peers[0]),
                selfId = selfId,
                requestBatch = { throw ServiceFailure(429, "rate_limited") },
                requestSingleFallback = { true },
            )
            fail("429 must not be swallowed")
        } catch (expected: ServiceFailure) {
            assertEquals(429, expected.status)
        }

        // CancellationException MUST always be rethrown.
        try {
            BulkTriageRules.blockPeersBatchWithTransport(
                rawPeers = listOf(peers[0]),
                selfId = selfId,
                requestBatch = { throw CancellationException("cancelled") },
                requestSingleFallback = { true },
            )
            fail("CancellationException must be rethrown")
        } catch (_: CancellationException) {
            // Expected
        }
    }

    @Test
    fun setBlockedBatchRunsSingleScanAndPreservesSignalsAndReceipts() {
        val account = UUID.fromString("30000000-0000-4000-8000-000000000001")
        val backing = TestVaultStore(account)
        val peers = (1..50).map { i -> UUID.nameUUIDFromBytes("sb-$i".toByteArray()) }.toSet()
        backing.transaction {
            for (peer in peers) {
                val dId = UUID.randomUUID()
                val oId = UUID.randomUUID()
                backing.put(
                    "draft",
                    dId.toString(),
                    DraftChat(dId, peer, "q", 1_000L, "queued").encode(),
                )
                val env = ChatEnvelope(oId, account, peer, 1_000L, 1, byteArrayOf(1))
                backing.put("outgoing", oId.toString(), StoredChat(env, "out", "queued").encode())
                backing.put("pending", oId.toString(), byteArrayOf(1))
                backing.put("receipt", UUID.randomUUID().toString(), byteArrayOf(1))
                backing.put("session", peer.toString(), byteArrayOf(9))
            }
        }
        backing.resetCounters()
        backing.transaction { MessageJournal.setBlockedBatchInTransaction(backing, true, peers) }
        assertTrue(
            "Expected O(1) scans in setBlockedBatch, got ${backing.idsCalls}",
            backing.idsCalls <= 10,
        )
        assertEquals(50, backing.rawKeys("blocked").size)
        assertEquals(0, backing.rawKeys("pending").size)
        assertEquals(50, backing.rawKeys("receipt").size)
        assertEquals(50, backing.rawKeys("session").size)
        for (id in backing.rawKeys("draft")) {
            assertEquals("cancelled", DraftChat.parse(backing.rawValue("draft", id)!!).state)
        }
    }

    @Test
    fun guestFilterSearchHistoryBusyAndLandscapeChromeHelpersWorkCleanly() {
        val p1 = UUID.randomUUID()
        val p2 = UUID.randomUUID()
        val contacts =
            mapOf(
                p1 to ChatProfile(p1, "maya_v", "Maya", isGuest = true),
                p2 to ChatProfile(p2, "leo_k", "Leo", isGuest = false),
            )
        assertFalse(BulkTriageRules.hasGuestPeers(listOf(p2), contacts))
        assertTrue(BulkTriageRules.hasGuestPeers(listOf(p1, p2), contacts))

        val threads = listOf(ChatThread(p1, null, 1), ChatThread(p2, null, 0))
        assertEquals(
            listOf(p1),
            BulkTriageRules.filterRequestThreads(
                    threads,
                    "",
                    RequestFilterMode.NO_ACCOUNT,
                    contacts,
                ) {
                    contacts[it]!!.displayName
                }
                .map { it.peer },
        )
        assertEquals(
            listOf(p2),
            BulkTriageRules.filterRequestThreads(
                    threads,
                    "leo_k",
                    RequestFilterMode.ALL,
                    contacts,
                ) {
                    contacts[it]!!.displayName
                }
                .map { it.peer },
        )
        assertTrue(
            BulkTriageRules.isHistoryBusyError(
                IllegalStateException(BulkTriageRules.HISTORY_BUSY_MESSAGE)
            )
        )
        assertFalse(BulkTriageRules.isHistoryBusyError(IllegalStateException("other")))

        // Landscape phone (915x412) uses compact DM chrome; portrait (412x915) does not.
        assertTrue(shouldUseCompactDmChrome(915f, 412f, 16f, 88f, 108f, 56f, 0f))
        assertFalse(shouldUseCompactDmChrome(412f, 915f, 24f, 88f, 108f, 56f, 0f))
        // Cramped IME portrait still activates compact mode.
        assertTrue(shouldUseCompactDmChrome(412f, 400f, 260f, 88f, 108f, 56f, 0f))
    }

    @Test
    fun all14LocalesContainNewBulkTriageStringsWithZeroGuestCopy() {
        val candidates =
            listOf(File("app/src/main/res"), File("src/main/res"), File("android/app/src/main/res"))
        val resDir =
            candidates.firstOrNull { it.isDirectory }
                ?: error("res dir not found from ${File(".").absolutePath}")
        val expectedKeys =
            listOf(
                "inbox_deselect_all",
                "inbox_filter_no_account",
                "inbox_filter_no_account_empty",
                "no_account_yet_badge",
                "inbox_bulk_block_title",
                "inbox_bulk_block_detail",
                "inbox_action_block_count",
                "message_requests_search_hint",
                "message_requests_filter_empty",
                "message_requests_accept_count",
                "message_requests_block_and_delete_count",
                "message_requests_bulk_delete_title",
                "message_requests_bulk_delete_detail",
                "message_requests_bulk_block_title",
                "message_requests_bulk_block_detail",
                "inbox_action_failed",
                "inbox_backup_in_progress",
            )
        val dirs =
            resDir
                .listFiles { f -> f.isDirectory && f.name.startsWith("values") }!!
                .sortedBy { it.name }
        assertEquals(14, dirs.size)
        for (dir in dirs) {
            val xml = File(dir, "strings.xml").readText(Charsets.UTF_8)
            for (key in expectedKeys) {
                assertTrue("${dir.name}/strings.xml missing $key", "name=\"$key\"" in xml)
                if (dir.name == "values") {
                    val line = xml.lineSequence().first { "name=\"$key\"" in it }
                    assertFalse(
                        "No 'Guest' copy allowed in $line",
                        line.contains("guest", ignoreCase = true),
                    )
                }
            }
        }
    }

    @Test
    fun followUpsSplitBlocksBatchCooldownExcludeArchivedGuestChipAndConfirmFallbackPartial() =
        runBlocking {
            // 1. Cooldown scope isolates /v1/blocks/batch (10/60s) from /v1/blocks/{id} (30/60s).
            assertEquals("blocks-batch", ServiceClient.cooldownScope("/v1/blocks/batch"))
            assertEquals("blocks", ServiceClient.cooldownScope("/v1/blocks/1234"))

            // 2. Main Inbox guest chip ignores archived-only no-account peers.
            val archivedGuest = UUID.nameUUIDFromBytes("arch-guest".toByteArray())
            val mainRegular = UUID.nameUUIDFromBytes("main-reg".toByteArray())
            val mainGuest = UUID.nameUUIDFromBytes("main-guest".toByteArray())
            val contacts =
                mapOf(
                    archivedGuest to ChatProfile(archivedGuest, "ag_u", "Arch", isGuest = true),
                    mainRegular to ChatProfile(mainRegular, "mr_u", "Reg", isGuest = false),
                    mainGuest to ChatProfile(mainGuest, "mg_u", "Main", isGuest = true),
                )
            val mainOnlyRegular =
                listOf(co.fallsoft.vipi.chat.InboxEntry.Direct(ChatThread(mainRegular, null, 0)))
            val mainWithGuest =
                mainOnlyRegular +
                    co.fallsoft.vipi.chat.InboxEntry.Direct(ChatThread(mainGuest, null, 0))
            assertFalse(hasMainInboxGuestPeers(mainOnlyRegular, contacts))
            assertTrue(hasMainInboxGuestPeers(mainWithGuest, contacts))

            // 3. Fallback partial failure confirms peers 1..k before propagating peer k+1 error.
            val p1 = UUID.nameUUIDFromBytes("fb-1".toByteArray())
            val p2 = UUID.nameUUIDFromBytes("fb-2".toByteArray())
            val p3 = UUID.nameUUIDFromBytes("fb-3".toByteArray())
            val confirmed = mutableListOf<UUID>()
            try {
                BulkTriageRules.blockPeersBatchWithTransport(
                    rawPeers = listOf(p1, p2, p3),
                    selfId = null,
                    requestBatch = { throw ServiceFailure(404, "not_found") },
                    requestSingleFallback = { peer ->
                        when (peer) {
                            p1 -> true
                            p2 -> false // expired guest (unavailable)
                            else -> throw ServiceFailure(503, "server_down")
                        }
                    },
                    onChunkConfirmed = { chunk -> confirmed += chunk.localBlockTargets },
                )
                fail("503 from fallback peer 3 must propagate")
            } catch (expected: ServiceFailure) {
                assertEquals(503, expected.status)
            }
            assertEquals(setOf(p1, p2), confirmed.toSet())

            // Fallback cancellation also confirms peers 1..k before rethrowing
            // CancellationException.
            val cancelConfirmed = mutableListOf<UUID>()
            try {
                BulkTriageRules.blockPeersBatchWithTransport(
                    rawPeers = listOf(p1, p2),
                    selfId = null,
                    requestBatch = { throw ServiceFailure(405, "method_not_allowed") },
                    requestSingleFallback = { peer ->
                        if (peer == p1) true else throw CancellationException("abort")
                    },
                    onChunkConfirmed = { chunk -> cancelConfirmed += chunk.localBlockTargets },
                )
                fail("CancellationException must be rethrown")
            } catch (_: CancellationException) {
                // Expected
            }
            assertEquals(setOf(p1), cancelConfirmed.toSet())
        }

    @Test
    fun bulkRequestActionStackThresholdSelectionPersistenceAndDialogPluralsWorkAcross14Locales() {
        // 1. Bulk action bar stacks on 360-411dp portrait phones (even at font_scale=1.0) so
        // "Block & delete (N)" never ellipsizes the count, and stays single-row on wider sheets.
        assertTrue(shouldStackBulkRequestActions(maxWidthDp = 336f, fontScale = 1.0f))
        assertTrue(shouldStackBulkRequestActions(maxWidthDp = 387f, fontScale = 1.0f))
        assertTrue(shouldStackBulkRequestActions(maxWidthDp = 411f, fontScale = 1.0f))
        assertTrue(shouldStackBulkRequestActions(maxWidthDp = 559f, fontScale = 1.0f))
        assertFalse(shouldStackBulkRequestActions(maxWidthDp = 576f, fontScale = 1.0f))
        assertFalse(shouldStackBulkRequestActions(maxWidthDp = 616f, fontScale = 1.0f))
        assertTrue(shouldStackBulkRequestActions(maxWidthDp = 616f, fontScale = 1.2f))
        assertTrue(shouldStackBulkRequestActions(maxWidthDp = 891f, fontScale = 1.3f))
        assertFalse(shouldStackBulkRequestActions(maxWidthDp = 891f, fontScale = 1.0f))

        // 2. Saveable selection helpers round-trip UUIDs, skip malformed entries, decode filter
        // mode safely, and prune stale peers against currently visible requests.
        val p1 = UUID.nameUUIDFromBytes("persist-1".toByteArray())
        val p2 = UUID.nameUUIDFromBytes("persist-2".toByteArray())
        val p3 = UUID.nameUUIDFromBytes("persist-3".toByteArray())
        val encoded = MessageRequestSelectionPersistence.encode(listOf(p1, p2, p1))
        assertEquals(listOf(p1.toString(), p2.toString()), encoded)
        assertEquals(
            setOf(p1, p2),
            MessageRequestSelectionPersistence.decode(encoded + listOf("not-a-uuid", "")),
        )
        assertEquals(
            listOf(p2),
            MessageRequestSelectionPersistence.prunePeers(listOf(p1, p2, p2, p3), setOf(p2)),
        )
        assertEquals(
            RequestFilterMode.NO_ACCOUNT,
            MessageRequestSelectionPersistence.decodeFilterMode(RequestFilterMode.NO_ACCOUNT.name),
        )
        assertEquals(
            RequestFilterMode.ALL,
            MessageRequestSelectionPersistence.decodeFilterMode("UNKNOWN_LEGACY_MODE"),
        )

        // 3. All 14 locales define bulk request confirmation titles as <plurals> and details as
        // singular/plural <string> pairs (avoids Android ImpliedQuantity lint errors in fr/pt)
        // with proper singular/plural grammar and zero "Guest" wording.
        val candidates =
            listOf(File("app/src/main/res"), File("src/main/res"), File("android/app/src/main/res"))
        val resDir =
            candidates.firstOrNull { it.isDirectory }
                ?: error("res dir not found from ${File(".").absolutePath}")
        val pluralTitleKeys =
            listOf("message_requests_bulk_delete_title", "message_requests_bulk_block_title")
        val detailPairs =
            listOf(
                "message_requests_bulk_delete_detail_one" to "message_requests_bulk_delete_detail",
                "message_requests_bulk_block_detail_one" to "message_requests_bulk_block_detail",
            )
        val cjkLocales = setOf("values-ja", "values-ko", "values-zh", "values-zh-rTW")
        val arQuantities = setOf("zero", "one", "two", "few", "many", "other")
        val dirs =
            resDir
                .listFiles { f -> f.isDirectory && f.name.startsWith("values") }!!
                .sortedBy { it.name }
        assertEquals(14, dirs.size)
        val dbf = DocumentBuilderFactory.newInstance()
        for (dir in dirs) {
            val doc = dbf.newDocumentBuilder().parse(File(dir, "strings.xml"))
            val pluralsByName = mutableMapOf<String, Map<String, String>>()
            val pluralNodes = doc.getElementsByTagName("plurals")
            for (i in 0 until pluralNodes.length) {
                val elem = pluralNodes.item(i) as org.w3c.dom.Element
                val name = elem.getAttribute("name")
                val items = mutableMapOf<String, String>()
                val children = elem.getElementsByTagName("item")
                for (j in 0 until children.length) {
                    val item = children.item(j) as org.w3c.dom.Element
                    items[item.getAttribute("quantity")] = item.textContent
                }
                pluralsByName[name] = items
            }
            val stringsByName = mutableMapOf<String, String>()
            val stringNodes = doc.getElementsByTagName("string")
            for (i in 0 until stringNodes.length) {
                val elem = stringNodes.item(i) as org.w3c.dom.Element
                stringsByName[elem.getAttribute("name")] = elem.textContent
            }
            val expectedQuantities =
                when (dir.name) {
                    "values-ar" -> arQuantities
                    in cjkLocales -> setOf("other")
                    else -> setOf("one", "other")
                }
            for (key in pluralTitleKeys) {
                val items =
                    pluralsByName[key]
                        ?: error("${dir.name}/strings.xml missing <plurals name=\"$key\">")
                assertEquals("${dir.name}/$key quantities", expectedQuantities, items.keys)
                for ((qty, text) in items) {
                    assertTrue("${dir.name}/$key[$qty] blank", text.isNotBlank())
                    assertFalse(
                        "No 'Guest' copy allowed in ${dir.name}/$key[$qty]: $text",
                        text.contains("guest", ignoreCase = true),
                    )
                }
                if (dir.name == "values") {
                    assertFalse(
                        "English singular title leaked 'requests': ${items.getValue("one")}",
                        "requests" in items.getValue("one"),
                    )
                    assertTrue(
                        "English plural title missing 'requests': ${items.getValue("other")}",
                        "requests" in items.getValue("other"),
                    )
                }
            }
            for ((oneKey, pluralKey) in detailPairs) {
                val one =
                    stringsByName[oneKey]
                        ?: error("${dir.name}/strings.xml missing <string name=\"$oneKey\">")
                val many =
                    stringsByName[pluralKey]
                        ?: error("${dir.name}/strings.xml missing <string name=\"$pluralKey\">")
                assertTrue("${dir.name}/$oneKey blank", one.isNotBlank())
                assertTrue("${dir.name}/$pluralKey blank", many.isNotBlank())
                assertFalse("No 'Guest' copy in $oneKey", one.contains("guest", ignoreCase = true))
                assertFalse(
                    "No 'Guest' copy in $pluralKey",
                    many.contains("guest", ignoreCase = true),
                )
                if (dir.name == "values") {
                    assertFalse("English singular leaked 'requests': $one", "requests" in one)
                    assertFalse("English singular leaked 'senders': $one", "senders" in one)
                    assertTrue(
                        "English plural missing expected noun: $many",
                        "requests" in many || "senders" in many,
                    )
                }
            }
        }
    }

    private fun jsonList(arr: JSONArray): List<String> =
        (0 until arr.length()).map { arr.getString(it) }
}
