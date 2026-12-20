package co.fallsoft.vipi

import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.handoffPreparedResource
import co.fallsoft.vipi.crypto.DraftPersistenceDebouncer
import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.crypto.VaultWorkRunner
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupOutboxDispatcher
import co.fallsoft.vipi.groups.GroupRefreshProcessor
import co.fallsoft.vipi.groups.GroupRefreshRequest
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2Coordinator
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class A5a1MainThreadUnblockUnitTest {

    @Test
    fun utf8ByteBoundsMatchesExactEncodingAcrossUnicodeAndSurrogates() {
        val samples =
            listOf(
                "",
                "a".repeat(32768),
                "a".repeat(32769),
                "é".repeat(16384),
                "é".repeat(16385),
                "界".repeat(10922),
                "界".repeat(10923),
                "😀".repeat(8192),
                "😀".repeat(8193),
                "a".repeat(ConversationHistory.MAX_DRAFT_BYTES),
                "a".repeat(ConversationHistory.MAX_DRAFT_BYTES + 1),
                "界".repeat(43690) + "é",
                "界".repeat(43690) + "界",
                "\uD800".repeat(10922),
                "\uD800".repeat(10923),
            )
        for (limit in listOf(32768, ConversationHistory.MAX_DRAFT_BYTES)) {
            for (sample in samples) {
                val expected = sample.toByteArray(Charsets.UTF_8).size > limit
                assertEquals(
                    "Mismatch for len=${sample.length}, limit=$limit",
                    expected,
                    Utf8ByteBounds.exceeds(sample, limit),
                )
            }
        }
    }

    @Test
    fun draftDebouncerCoalescesFlushesRunsOffMainAndRejectsStaleGeneration() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-main-test") }
        val ioExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-io-test") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
        try {
            val writes = CopyOnWriteArrayList<Triple<UUID, String, String>>()
            val peerA = UUID.randomUUID()
            val peerB = UUID.randomUUID()
            val debouncer =
                DraftPersistenceDebouncer(
                    scope = scope,
                    ioDispatcher = ioDispatcher,
                    debounceMs = 120L,
                    persist = { key, text ->
                        writes.add(Triple(key, text, Thread.currentThread().name))
                    },
                    clearOnDiscard = { key ->
                        writes.add(Triple(key, "<CLEARED>", Thread.currentThread().name))
                    },
                )

            debouncer.schedule(peerA, "h")
            debouncer.schedule(peerA, "he")
            debouncer.schedule(peerA, "hello")
            assertEquals("hello", debouncer.pendingText(peerA))
            assertTrue(writes.isEmpty())

            delay(250L)
            assertEquals(1, writes.size)
            assertEquals(peerA, writes[0].first)
            assertEquals("hello", writes[0].second)
            assertTrue(
                "Expected a5a1-io-test thread, got ${writes[0].third}",
                writes[0].third.startsWith("a5a1-io-test"),
            )
            assertNull(debouncer.pendingText(peerA))

            // Immediate flush bypasses debounce window.
            debouncer.schedule(peerA, "urgent-flush")
            debouncer.flushAndJoin(peerA)
            assertEquals(2, writes.size)
            assertEquals("urgent-flush", writes[1].second)
            assertTrue(
                "Expected a5a1-io-test thread, got ${writes[1].third}",
                writes[1].third.startsWith("a5a1-io-test"),
            )

            // Generation guard: close() cancels delayed write before Account B sees it.
            debouncer.schedule(peerB, "account-a-secret")
            debouncer.close()
            delay(220L)
            assertEquals(2, writes.size)
            assertNull(debouncer.pendingText(peerB))
        } finally {
            scope.cancel()
            mainDispatcher.close()
            ioDispatcher.close()
        }
    }

    @Test
    fun draftDebouncerDiscardSerializesBehindInFlightWriteAndPreservesNewerDraft() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-main-discard") }
        val ioExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-io-discard") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
        try {
            val peer = UUID.randomUUID()
            val firstWriteStarted = CompletableDeferred<Unit>()
            val allowFirstWriteFinish = CompletableDeferred<Unit>()
            val log = CopyOnWriteArrayList<String>()
            val firstFlag = AtomicBoolean(true)

            val debouncer =
                DraftPersistenceDebouncer(
                    scope = scope,
                    ioDispatcher = ioDispatcher,
                    debounceMs = 0L,
                    persist = { _, text ->
                        if (firstFlag.compareAndSet(true, false)) {
                            firstWriteStarted.complete(Unit)
                            runBlocking { allowFirstWriteFinish.await() }
                        }
                        log.add("write:$text")
                    },
                    clearOnDiscard = { log.add("clear") },
                )

            debouncer.schedule(peer, "first")
            withTimeout(2_000L) { firstWriteStarted.await() }
            // User hits Send while "first" is still executing on IO.
            val discardJob = debouncer.discard(peer)
            allowFirstWriteFinish.complete(Unit)
            discardJob?.join()
            assertEquals(listOf("write:first", "clear"), log)

            // Rapidly discarding and immediately typing a new draft must NOT wipe the new draft.
            debouncer.discard(peer)
            debouncer.schedule(peer, "second")
            debouncer.flushAndJoin(peer)
            assertEquals("write:second", log.last())
            assertFalse(log.takeLast(1).contains("clear"))
            debouncer.close()
        } finally {
            scope.cancel()
            mainDispatcher.close()
            ioDispatcher.close()
        }
    }

    @Test
    fun groupOutboxDispatcherPreservesFifoAndDeduplicatesWithoutGlobalBusy() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val outbox = GroupOutboxDispatcher(scope)
        try {
            val gate1 = CompletableDeferred<Unit>()
            val started1 = CompletableDeferred<Unit>()
            val order = CopyOnWriteArrayList<String>()
            val id1 = UUID.randomUUID()
            val id2 = UUID.randomUUID()
            val id3 = UUID.randomUUID()

            val job1 =
                outbox.enqueue(id1) {
                    started1.complete(Unit)
                    gate1.await()
                    order.add("msg1")
                }
            withTimeout(2_000L) { started1.await() }

            // Duplicate enqueue for id1 must be dropped while id1 is in flight.
            val duplicate = outbox.enqueue(id1) { order.add("msg1-dup") }
            assertNull(duplicate)

            // Subsequent distinct messages enqueue immediately without awaiting gate1.
            val job2 = outbox.enqueue(id2) { order.add("msg2") }
            val job3 = outbox.enqueue(id3) { order.add("msg3") }

            gate1.complete(Unit)
            job1?.join()
            job2?.join()
            job3?.join()
            assertEquals(listOf("msg1", "msg2", "msg3"), order)

            // runExclusive deduplicates concurrent retries on the same ID.
            val retryStarted = CompletableDeferred<Unit>()
            val retryGate = CompletableDeferred<Unit>()
            val retryId = UUID.randomUUID()
            val retryCount = AtomicInteger(0)
            val firstRetry = launch {
                outbox.runExclusive(retryId) {
                    retryCount.incrementAndGet()
                    retryStarted.complete(Unit)
                    retryGate.await()
                }
            }
            withTimeout(2_000L) { retryStarted.await() }
            val dupResult = outbox.runExclusive(retryId) { retryCount.incrementAndGet() }
            assertNull(dupResult)
            retryGate.complete(Unit)
            firstRetry.join()
            assertEquals(1, retryCount.get())
        } finally {
            outbox.close()
            scope.cancel()
        }
    }

    @Test
    fun vaultWorkRunnerAndGroupRefreshProcessorExecuteVaultWorkOffMain() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-refresh-main") }
        val ioExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-refresh-io") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val runner = VaultWorkRunner(ioDispatcher)
            val workerThread = runner.run { Thread.currentThread().name }
            assertTrue(
                "Expected a5a1-refresh-io thread, got $workerThread",
                workerThread.startsWith("a5a1-refresh-io"),
            )
            assertFalse(workerThread.startsWith("a5a1-refresh-main"))

            val account = UUID.randomUUID()
            val groupId = UUID.randomUUID()
            val txThreads = CopyOnWriteArrayList<String>()
            val innerStore = TestVaultStore(account)
            val trackingStore =
                object : VaultStore by innerStore {
                    override fun <T> transaction(block: () -> T): T {
                        txThreads.add(Thread.currentThread().name)
                        return innerStore.transaction(block)
                    }
                }
            val device = DeviceCredential(UUID.randomUUID(), "secret")
            val signalStore = DurableSignalStore(trackingStore)
            val backend =
                object : GroupsV2CryptoBackend {
                    override val localDeviceId: UUID = device.id

                    override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
                        signalStore.loadSenderKey(
                            GroupsV2SenderKeys.senderAddress(account),
                            groupId,
                        ) != null

                    override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
                        signalStore.deleteSenderKey(
                            GroupsV2SenderKeys.senderAddress(account),
                            groupId,
                        )
                    }

                    override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray =
                        error("Unused in refresh test")

                    override fun encryptBroadcastInTransaction(
                        groupId: UUID,
                        plaintext: ByteArray,
                    ): ByteArray = error("Unused in refresh test")

                    override fun decryptBroadcastInTransaction(
                        groupId: UUID,
                        senderUserId: UUID,
                        ciphertext: ByteArray,
                    ): BroadcastDecryptResult = error("Unused in refresh test")

                    override fun processSenderKeyDistributionInTransaction(
                        groupId: UUID,
                        senderUserId: UUID,
                        skdmBytes: ByteArray,
                    ) = error("Unused in refresh test")

                    override fun containsPeerSessionInTransaction(peerId: UUID): Boolean = false

                    override fun hasPeerSession(peerId: UUID): Boolean = false

                    override fun deletePeerSessionInTransaction(peerId: UUID) {}

                    override fun establishGroupPeer(
                        peer: UUID,
                        requestID: UUID,
                        response: JSONObject,
                        autoAcceptUnverifiedChange: Boolean,
                    ) = error("Unused in refresh test")

                    override fun sealPairwiseInTransaction(
                        peerId: UUID,
                        plaintext: ByteArray,
                    ): Pair<Int, ByteArray> = error("Unused in refresh test")

                    override fun openPairwiseInTransaction(
                        peerId: UUID,
                        cipherType: Int,
                        ciphertext: ByteArray,
                    ): ByteArray = error("Unused in refresh test")
                }
            val groupsStore = GroupsStore(trackingStore)
            val membership = GroupsMembership(trackingStore)
            val senderKeys = GroupsV2SenderKeys(trackingStore, backend)
            val noopTransport =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject = JSONObject()
                }
            val api = GroupsAPI(noopTransport, device)
            val v2 =
                GroupsV2Coordinator(
                    account = account,
                    api = api,
                    store = groupsStore,
                    membership = membership,
                    senderKeys = senderKeys,
                    workDispatcher = ioDispatcher,
                )
            val snapshot =
                GroupSnapshot(
                    id = groupId,
                    title = "OffMain Room",
                    epoch = 1,
                    state = "active",
                    members =
                        listOf(
                            GroupMember(
                                id = account,
                                name = "Alice",
                                username = "alice",
                                role = GroupRole.OWNER,
                                joinedEpoch = 1,
                                device = device.id,
                            )
                        ),
                    invitations = emptyList(),
                    protocolVersion = 2,
                    maxMembers = 10,
                )
            txThreads.clear()
            val result =
                GroupRefreshProcessor.process(
                    GroupRefreshRequest(
                        account = account,
                        listing = GroupsAPI.Listing(listOf(snapshot), emptyList()),
                        previousActiveIds = emptySet(),
                        previousDepartedIds = emptySet(),
                        previousById = emptyMap(),
                        serverProtocolVersion = 2,
                        nowMs = 1_700_000_000_000L,
                        certNowMs = 1_700_000_000_000L,
                        store = groupsStore,
                        membership = membership,
                        v2 = v2,
                        ioDispatcher = ioDispatcher,
                        clearActiveAuthorizationInTransaction = {},
                        decryptSealedTitle = { _, _, _, _ -> error("No encrypted invitation") },
                        isClosed = { false },
                    )
                )
            assertEquals(1, result?.active?.size)
            assertEquals("OffMain Room", result?.active?.single()?.title)
            assertTrue("Expected vault transactions on IO", txThreads.isNotEmpty())
            assertTrue(
                "All GroupRefreshProcessor vault transactions must run off Main: $txThreads",
                txThreads.all { it.startsWith("a5a1-refresh-io") },
            )
        } finally {
            mainDispatcher.close()
            ioDispatcher.close()
        }
    }

    @Test
    fun messageJournalSaveDraftSkipsRedundantWriteWhenAlreadySaved() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val store = TestVaultStore(account)
        ConversationHistory(store)
        val journal = MessageJournal(store)
        val msgId = UUID.randomUUID()
        val now = 1_700_000_000_000L
        journal.saveDraft(msgId, peer, "hello world", now, now, features = ChatFeatures.EMPTY)
        store.resetCounters()
        // Re-entry path used by MessageJournal.queue() must skip redundant put/index/hook writes.
        journal.saveDraft(msgId, peer, "hello world", now, now, features = ChatFeatures.EMPTY)
        assertEquals(0, store.putCalls)
    }

    @Test
    fun historyBackupStoreChunksExportAndKeepsMergeAtomicOutsideWriteLock() {
        val dir = Files.createTempDirectory("vipi-a5a1-backup-").toFile()
        try {
            val account = UUID.randomUUID()
            val peer = UUID.randomUUID()
            val password = "Correct horse battery staple 2026!"
            val sourceInner = TestVaultStore(account)
            val sourceHistory = ConversationHistory(sourceInner)
            val readTxCount = AtomicInteger(0)
            val inReadTx = AtomicBoolean(false)
            val sourceVault =
                object : VaultStore by sourceInner {
                    override fun <T> readTransaction(block: () -> T): T {
                        readTxCount.incrementAndGet()
                        inReadTx.set(true)
                        return try {
                            sourceInner.readTransaction(block)
                        } finally {
                            inReadTx.set(false)
                        }
                    }
                }
            sourceInner.transaction {
                for (i in 0 until 150) {
                    val id = UUID(0L, i.toLong() + 1L)
                    val row =
                        JSONObject()
                            .put("type", "message")
                            .put("id", id.toString())
                            .put("peer_id", peer.toString())
                            .put("direction", "incoming")
                            .put("sent_at_ms", 1_700_000_000_000L + i)
                            .put("text", "Chunked message #$i")
                    sourceInner.put("imported", id.toString(), row.toString().toByteArray())
                    ConversationHistory.record(
                        sourceInner,
                        "imported",
                        id,
                        peer,
                        1_700_000_000_000L + i,
                    )
                }
            }
            val backupFile = File(dir, "chunked.vipihistory")
            val exporter = HistoryBackupStore(sourceVault)
            val summary = exporter.exportWithLimit(backupFile, password, inlineRowLimit = 50)
            assertEquals(HistoryBackupCodec.Summary(1, 150), summary)
            // 150 rows streamed in 100-row pages across 2 passes => >= 4 short read transactions.
            assertTrue(
                "Expected chunked readTransactions >= 4, got ${readTxCount.get()}",
                readTxCount.get() >= 4,
            )
            assertFalse(inReadTx.get())

            // Verify cooperative cancellation leaves no partial or clobbered target file.
            val cancelFile = File(dir, "cancel.vipihistory")
            val sentinel = "preserve-me".toByteArray()
            cancelFile.writeBytes(sentinel)
            val checks = AtomicInteger(0)
            var cancelled = false
            try {
                exporter.exportWithLimit(cancelFile, password, inlineRowLimit = 0) {
                    if (checks.incrementAndGet() >= 25)
                        throw CancellationException("User cancelled")
                }
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
            assertEquals("preserve-me", cancelFile.readBytes().toString(Charsets.UTF_8))

            // Verify small buffered merge validates strictly outside write transaction and rolls
            // back atomically on cooperative cancellation (0 rows committed).
            val destInner = TestVaultStore(account)
            ConversationHistory(destInner)
            val writeTxCount = AtomicInteger(0)
            val inWriteTx = AtomicBoolean(false)
            val destVault =
                object : VaultStore by destInner {
                    override fun <T> transaction(block: () -> T): T {
                        writeTxCount.incrementAndGet()
                        inWriteTx.set(true)
                        return try {
                            destInner.transaction(block)
                        } finally {
                            inWriteTx.set(false)
                        }
                    }
                }
            val destStore = HistoryBackupStore(destVault)
            val inspected = destStore.validate(backupFile, password)
            assertEquals(0, writeTxCount.get())

            val mergeChecks = AtomicInteger(0)
            var sawOutsideWriteTxBeforeCommit = false
            var mergeCancelled = false
            try {
                destStore.merge(backupFile, password, inspected) {
                    val count = mergeChecks.incrementAndGet()
                    if (!inWriteTx.get()) sawOutsideWriteTxBeforeCommit = true
                    if (inWriteTx.get() && count > 180) {
                        throw CancellationException("Cancel mid-commit")
                    }
                }
            } catch (_: CancellationException) {
                mergeCancelled = true
            }
            assertTrue(mergeCancelled)
            assertTrue(
                "Buffered merge must validate outside the SQLite write lock",
                sawOutsideWriteTxBeforeCommit,
            )
            assertEquals(1, writeTxCount.get())
            assertTrue(
                "Cancelled merge must roll back atomically (zero imported rows)",
                destInner.rawKeys("imported").isEmpty(),
            )

            // Clean merge commits all 150 rows in a single atomic write transaction.
            writeTxCount.set(0)
            val imported = destStore.merge(backupFile, password, inspected)
            assertEquals(HistoryBackupStore.Imported(150, 0), imported)
            assertEquals(1, writeTxCount.get())
            assertEquals(150, destInner.rawKeys("imported").size)
            val destHistory = ConversationHistory(destInner)
            val page1 = destHistory.messages(peer, limit = 100)
            val page2 = destHistory.messages(peer, before = page1.minOf { it.cursor }, limit = 100)
            assertEquals(150, page1.size + page2.size)
            assertEquals(100, sourceHistory.messages(peer, limit = 100).size)

            // Verify large streaming merge (> MERGE_INLINE_ROW_LIMIT = 500) rolls back atomically
            // on cancellation and never commits half a backup.
            val largeFile = File(dir, "large-merge.vipihistory")
            HistoryBackupCodec.write(largeFile, password, account) { emit ->
                emit(
                    JSONObject()
                        .put("type", "peer")
                        .put("id", peer.toString())
                        .put("username", JSONObject.NULL)
                        .put("display_name", JSONObject.NULL)
                )
                for (i in 0 until 510) {
                    emit(
                        JSONObject()
                            .put("type", "message")
                            .put("id", UUID(1L, i.toLong() + 1L).toString())
                            .put("peer_id", peer.toString())
                            .put("direction", "incoming")
                            .put("sent_at_ms", 1_700_000_000_000L + i)
                            .put("text", "Large backup row #$i")
                    )
                }
            }
            val largeDestInner = TestVaultStore(account)
            ConversationHistory(largeDestInner)
            val largeDest = HistoryBackupStore(largeDestInner)
            val largeInspected = largeDest.validate(largeFile, password)
            assertEquals(HistoryBackupCodec.Summary(1, 510), largeInspected.summary)
            val largeChecks = AtomicInteger(0)
            var largeCancelled = false
            try {
                largeDest.merge(largeFile, password, largeInspected) {
                    if (largeChecks.incrementAndGet() > 300) {
                        throw CancellationException("Cancel large streaming merge")
                    }
                }
            } catch (_: CancellationException) {
                largeCancelled = true
            }
            assertTrue(largeCancelled)
            assertTrue(
                "Cancelled large streaming merge must commit zero rows",
                largeDestInner.rawKeys("imported").isEmpty(),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun utf8ByteBoundsCoversCodepointBoundariesAndOverflowGuards() {
        assertTrue(Utf8ByteBounds.exceeds("", -1))
        assertTrue(Utf8ByteBounds.exceeds("a", -1))
        assertFalse(Utf8ByteBounds.exceeds("", 0))
        assertTrue(Utf8ByteBounds.exceeds("a", 0))
        assertFalse(Utf8ByteBounds.exceeds("a", Int.MAX_VALUE))
        assertFalse(Utf8ByteBounds.exceeds("\uD83D\uDE00".repeat(16), Int.MAX_VALUE))

        val boundaryChars =
            listOf(
                "\u007F",
                "\u0080",
                "\u07FF",
                "\u0800",
                "\uFFFF",
                "\uD800",
                "\uDC00",
                "\uD83D\uDE00",
                "\uD83D\u0041",
            )
        for (sample in boundaryChars) {
            val size = sample.toByteArray(Charsets.UTF_8).size
            assertFalse("exact limit $size for $sample", Utf8ByteBounds.exceeds(sample, size))
            assertTrue(
                "below limit ${size - 1} for $sample",
                Utf8ByteBounds.exceeds(sample, size - 1),
            )
        }
    }

    @Test
    fun draftDebouncerZeroDebounceDoesNotReinsertStalePendingAndSerializesSyncWrites() =
        runBlocking {
            val key = UUID.randomUUID()
            val writes = CopyOnWriteArrayList<String>()
            val unconfinedScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val immediate =
                    DraftPersistenceDebouncer(
                        scope = unconfinedScope,
                        ioDispatcher = Dispatchers.Unconfined,
                        debounceMs = 0L,
                        persist = { _, text -> writes.add(text) },
                    )
                immediate.schedule(key, "done")
                assertEquals(listOf("done"), writes)
                assertNull(
                    "debounceMs == 0L under immediate dispatch must not leave stale pendingText",
                    immediate.pendingText(key),
                )
            } finally {
                unconfinedScope.cancel()
            }

            // Failed serialized write preserves draft overlay; newer edit is not wiped; sync write
            // cannot be overwritten by a stale debounced write waiting to acquire sqliteWriteLock.
            val ioExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-draft-race-io") }
            val ioDispatcher = ioExecutor.asCoroutineDispatcher()
            val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
            try {
                val store = java.util.concurrent.ConcurrentHashMap<UUID, String>()
                val staleGate = CompletableDeferred<Unit>()
                val staleEntered = CompletableDeferred<Unit>()
                val blockStaleOnce = AtomicBoolean(false)
                val debouncer =
                    DraftPersistenceDebouncer(
                        scope = scope,
                        ioDispatcher = ioDispatcher,
                        debounceMs = 5_000L,
                        persist = { id, text ->
                            if (text == "stale" && blockStaleOnce.compareAndSet(true, false)) {
                                staleEntered.complete(Unit)
                                runBlocking { staleGate.await() }
                            }
                            store[id] = text
                        },
                    )
                debouncer.schedule(key, "keep-me")
                var threw = false
                try {
                    debouncer.runSerializedWriteAndClearIfUnchanged(key, expectedText = "keep-me") {
                        throw IllegalStateException("simulated vault full")
                    }
                } catch (_: IllegalStateException) {
                    threw = true
                }
                assertTrue(threw)
                assertEquals("keep-me", debouncer.pendingText(key))

                val clearedOnEdit =
                    debouncer.runSerializedWriteAndClearIfUnchanged(
                        key,
                        expectedText = "older-send-snapshot",
                    ) { clearDraft ->
                        assertFalse(clearDraft)
                    }
                assertFalse(clearedOnEdit)
                assertEquals("keep-me", debouncer.pendingText(key))

                // Race: stale write is already inside persist() (after isCurrent), fresh sync write
                // runs after waiting on sqliteWriteLock, then final stored value must be "fresh".
                blockStaleOnce.set(true)
                debouncer.schedule(key, "stale")
                debouncer.flush(key)
                withTimeout(2_000L) { staleEntered.await() }
                val syncWriteDone = CompletableDeferred<Boolean>()
                val syncThread = Thread {
                    val ran = debouncer.writeSynchronously(key) { store[key] = "fresh" }
                    syncWriteDone.complete(ran)
                }
                syncThread.start()
                delay(50L)
                assertFalse(syncWriteDone.isCompleted)
                staleGate.complete(Unit)
                assertTrue(withTimeout(2_000L) { syncWriteDone.await() })
                syncThread.join(2_000L)
                assertEquals("fresh", store[key])
                assertNull(debouncer.pendingText(key))
            } finally {
                scope.cancel()
                ioExecutor.shutdownNow()
            }

            // Action-compose removal preserves newer reply/preview metadata when sentFeatures
            // differ.
            val vault = TestVaultStore(UUID.randomUUID())
            val ref = ConversationRef.Direct(UUID.randomUUID())
            val newerQuote = MessageQuote(UUID.randomUUID(), UUID.randomUUID(), "text", "newer")
            val olderQuote = MessageQuote(UUID.randomUUID(), UUID.randomUUID(), "text", "older")
            val draft = MessageActionDraft(vault, ref, loadImmediately = false)
            draft.quote(newerQuote)
            vault.transaction {
                MessageActionDraft.removeIfMatchingInTransaction(
                    vault,
                    ref,
                    ChatFeatures(reply = olderQuote),
                )
            }
            assertTrue(vault.transaction { vault.get("action-compose", ref.storageKey) } != null)
            val preview = LinkSnapshot("https://example.com", "Example", null)
            draft.preview(preview)
            vault.transaction {
                MessageActionDraft.removeIfMatchingInTransaction(
                    vault,
                    ref,
                    ChatFeatures(reply = newerQuote, preview = preview),
                )
            }
            assertNull(vault.transaction { vault.get("action-compose", ref.storageKey) })
        }

    @Test
    fun groupOutboxDispatcherClearsInFlightOnExceptionAndCancellation() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val outbox = GroupOutboxDispatcher(scope)
        try {
            val failingId = UUID.randomUUID()
            val failJob = outbox.enqueue(failingId) { error("boom") }
            failJob?.join()
            val retryAfterFailure = AtomicBoolean(false)
            val retryJob = outbox.enqueue(failingId) { retryAfterFailure.set(true) }
            retryJob?.join()
            assertTrue(retryAfterFailure.get())

            val cancelId = UUID.randomUUID()
            val started = CompletableDeferred<Unit>()
            val never = CompletableDeferred<Unit>()
            val cancelJob =
                outbox.enqueue(cancelId) {
                    started.complete(Unit)
                    never.await()
                }
            withTimeout(2_000L) { started.await() }
            cancelJob?.cancel()
            cancelJob?.join()
            val retryAfterCancel = AtomicBoolean(false)
            val afterCancel =
                outbox.runExclusive(cancelId) {
                    retryAfterCancel.set(true)
                    true
                }
            assertEquals(true, afterCancel)
            assertTrue(retryAfterCancel.get())
        } finally {
            outbox.close()
            scope.cancel()
        }
    }

    @Test
    fun handoffPreparedResourceClosesOnPreAttachCancellationAndRespectsOwnership() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor { Thread(it, "a5a1-handoff-main") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        try {
            // Block mainDispatcher thread physically, launch handoff, cancel before attach runs.
            val blockerEntered = CompletableDeferred<Unit>()
            val releaseMain = java.util.concurrent.CountDownLatch(1)
            val blocker =
                launch(mainDispatcher) {
                    blockerEntered.complete(Unit)
                    releaseMain.await()
                }
            withTimeout(2_000L) { blockerEntered.await() }

            val closedCount = AtomicInteger(0)
            val attachedCount = AtomicInteger(0)
            val job = launch {
                handoffPreparedResource(
                    prepared = "vault-resource",
                    mainDispatcher = mainDispatcher,
                    attach = { _, onTransferred ->
                        attachedCount.incrementAndGet()
                        onTransferred()
                    },
                    close = { closedCount.incrementAndGet() },
                )
            }
            delay(50L)
            job.cancel()
            releaseMain.countDown()
            blocker.join()
            job.join()
            assertEquals(0, attachedCount.get())
            assertEquals(1, closedCount.get())

            // Attach throws before transferring ownership -> closed once.
            val closedOnThrow = AtomicInteger(0)
            var threw = false
            try {
                handoffPreparedResource(
                    prepared = "vault-throw",
                    mainDispatcher = mainDispatcher,
                    attach = { _, _ -> throw CancellationException("Session closed") },
                    close = { closedOnThrow.incrementAndGet() },
                )
            } catch (_: CancellationException) {
                threw = true
            }
            assertTrue(threw)
            assertEquals(1, closedOnThrow.get())

            // Ownership transferred -> even if post-attach hook throws, resource is NOT closed.
            val closedAfterTransfer = AtomicInteger(0)
            var postThrow = false
            try {
                handoffPreparedResource(
                    prepared = "vault-owned",
                    mainDispatcher = mainDispatcher,
                    attach = { _, onTransferred ->
                        onTransferred()
                        throw IllegalStateException("post-attach failure")
                    },
                    close = { closedAfterTransfer.incrementAndGet() },
                )
            } catch (_: IllegalStateException) {
                postThrow = true
            }
            assertTrue(postThrow)
            assertEquals(0, closedAfterTransfer.get())
        } finally {
            mainExecutor.shutdownNow()
        }
    }

    @Test
    fun conversationHistoryMarkReadGuardsAgainstConcurrentIncomingUnread() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val history = ConversationHistory(vault)

        val msg1 = UUID.randomUUID()
        val msg2 = UUID.randomUUID()
        val backdated = UUID.randomUUID()
        fun recordIncoming(id: UUID, sentAtMs: Long) {
            val row =
                JSONObject()
                    .put("type", "message")
                    .put("id", id.toString())
                    .put("peer_id", peer.toString())
                    .put("direction", "incoming")
                    .put("sent_at_ms", sentAtMs)
                    .put("text", "msg-$sentAtMs")
            vault.transaction {
                vault.put("imported", id.toString(), row.toString().toByteArray(Charsets.UTF_8))
                ConversationHistory.record(vault, "imported", id, peer, sentAtMs, unread = true)
            }
        }
        recordIncoming(msg1, 2_000L)
        val initial = history.threads().single()
        val initialCursor = initial.latest!!.cursor
        assertEquals(1, initial.unread)

        // Newer incoming arrives after UI snapshot -> guarded markRead must refuse to zero unread.
        recordIncoming(msg2, 3_000L)
        assertFalse(
            history.markRead(peer, expectedLatestCursor = initialCursor, expectedUnread = 1)
        )
        assertEquals(2, history.threads().single().unread)

        // Backdated incoming arrives (same latestDisplay cursor, higher unread) -> still guarded!
        val afterMsg2 = history.threads().single()
        val msg2Cursor = afterMsg2.latest!!.cursor
        recordIncoming(backdated, 1_000L)
        assertEquals(msg2Cursor, history.threads().single().latest!!.cursor)
        assertFalse(history.markRead(peer, expectedLatestCursor = msg2Cursor, expectedUnread = 2))
        assertEquals(3, history.threads().single().unread)

        // Matching cursor and unread clears cleanly.
        assertTrue(history.markRead(peer, expectedLatestCursor = msg2Cursor, expectedUnread = 3))
        assertEquals(0, history.threads().single().unread)
    }

    @Test
    fun historyBackupMergeRoutesOverFourMiBToStreamingAndAbortsInPlaceTamper() {
        val dir = Files.createTempDirectory("a5a1-backup-edge-").toFile()
        try {
            val account = UUID.randomUUID()
            val peer = UUID.randomUUID()
            val password = "edge-backup-password"

            // Over 4 MiB with <= 500 records must route through the streaming single-tx path.
            val over4MiBFile = File(dir, "over-4mib.vipihistory")
            val chunkText = "x".repeat(30_000)
            HistoryBackupCodec.write(over4MiBFile, password, account) { emit ->
                emit(
                    JSONObject()
                        .put("type", "peer")
                        .put("id", peer.toString())
                        .put("username", JSONObject.NULL)
                        .put("display_name", JSONObject.NULL)
                )
                for (i in 0 until 200) {
                    emit(
                        JSONObject()
                            .put("type", "message")
                            .put("id", UUID(2L, i.toLong() + 1L).toString())
                            .put("peer_id", peer.toString())
                            .put("direction", "incoming")
                            .put("sent_at_ms", 1_700_000_000_000L + i)
                            .put("text", chunkText)
                    )
                }
            }
            assertTrue(
                "Expected > 4 MiB archive, got ${over4MiBFile.length()}",
                over4MiBFile.length() > 4L * 1024L * 1024L,
            )
            val streamInner = TestVaultStore(account)
            ConversationHistory(streamInner)
            val inWriteTx = AtomicBoolean(false)
            val sawCheckInsideTx = AtomicBoolean(false)
            val streamVault =
                object : VaultStore by streamInner {
                    override fun <T> transaction(block: () -> T): T {
                        inWriteTx.set(true)
                        return try {
                            streamInner.transaction(block)
                        } finally {
                            inWriteTx.set(false)
                        }
                    }
                }
            val streamStore = HistoryBackupStore(streamVault)
            val streamInspected = streamStore.validate(over4MiBFile, password)
            val streamImported =
                streamStore.merge(over4MiBFile, password, streamInspected) {
                    if (inWriteTx.get()) sawCheckInsideTx.set(true)
                }
            assertTrue(
                "> 4 MiB merge must stream inside a single atomic write transaction",
                sawCheckInsideTx.get(),
            )
            assertEquals(HistoryBackupStore.Imported(200, 0), streamImported)

            // In-place tamper of pinned file during buffered merge must abort with 0 rows
            // committed.
            val smallFile = File(dir, "tamper-target.vipihistory")
            HistoryBackupCodec.write(smallFile, password, account) { emit ->
                emit(
                    JSONObject()
                        .put("type", "peer")
                        .put("id", peer.toString())
                        .put("username", JSONObject.NULL)
                        .put("display_name", JSONObject.NULL)
                )
                emit(
                    JSONObject()
                        .put("type", "message")
                        .put("id", UUID.randomUUID().toString())
                        .put("peer_id", peer.toString())
                        .put("direction", "incoming")
                        .put("sent_at_ms", 1_700_000_001_000L)
                        .put("text", "tamper-me")
                )
            }
            val tamperInner = TestVaultStore(account)
            ConversationHistory(tamperInner)
            val tamperedOnce = AtomicBoolean(false)
            val tamperVault =
                object : VaultStore by tamperInner {
                    override fun <T> transaction(block: () -> T): T {
                        if (tamperedOnce.compareAndSet(false, true)) {
                            RandomAccessFile(smallFile, "rw").use { raf ->
                                val lastOffset = raf.length() - 1L
                                raf.seek(lastOffset)
                                val b = raf.readByte().toInt()
                                raf.seek(lastOffset)
                                raf.writeByte(b xor 0x01)
                            }
                        }
                        return tamperInner.transaction(block)
                    }
                }
            val tamperStore = HistoryBackupStore(tamperVault)
            val tamperInspected = tamperStore.validate(smallFile, password)
            var integrityAborted = false
            try {
                tamperStore.merge(smallFile, password, tamperInspected)
            } catch (_: HistoryBackupCodec.BackupIntegrityChangedException) {
                integrityAborted = true
            }
            assertTrue(
                "In-place tamper before verifyPinnedChannelUnchanged must throw BackupIntegrityChangedException",
                integrityAborted,
            )
            assertTrue(tamperInner.rawKeys("imported").isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
