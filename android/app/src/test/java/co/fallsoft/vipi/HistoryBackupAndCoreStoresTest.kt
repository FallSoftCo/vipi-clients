package co.fallsoft.vipi

import co.fallsoft.vipi.app.FeedbackPrompt
import co.fallsoft.vipi.app.FundingChoice
import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.auth.DeviceRecovery
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatActivityEvents
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.ConversationStreaks
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.ProfileAvatar
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.avatar
import co.fallsoft.vipi.chat.storeAvatar
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryBackupAndCoreStoresTest {

    private fun sampleEnvelope(
        id: UUID = UUID.randomUUID(),
        sender: UUID,
        recipient: UUID,
        createdAt: Long,
        type: Int = 3,
        seed: Byte = 7,
    ) = ChatEnvelope(id, sender, recipient, createdAt, type, ByteArray(48) { seed })

    private fun incomingPayload(
        id: UUID,
        sender: UUID,
        recipient: UUID,
        createdAt: Long,
        text: String,
        features: ChatFeatures = ChatFeatures.EMPTY,
        avatar: ProfileAvatar? = null,
    ): ByteArray =
        JSONObject()
            .put("version", 1)
            .put("id", id.toString())
            .put("sender", sender.toString())
            .put("recipient", recipient.toString())
            .put("createdAt", createdAt)
            .put("text", text)
            .also {
                features.writeWire(it)
                if (avatar != null) it.put("profile_avatar", avatar.json())
            }
            .toString()
            .toByteArray(Charsets.UTF_8)

    @Test
    fun historyBackupExportsReadAndAcceptedOutgoingInSinglePassAndRoundTrips() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val baseTime = 1_700_000_000_000L

        val exportedStates =
            listOf("accepted", "delivered", "read", "failed", "expired", "cancelled")
        val exportedIds = linkedMapOf<String, UUID>()
        val queuedId = UUID.randomUUID()
        val reactionId = UUID.randomUUID()
        val callSignalId = UUID.randomUUID()
        val incomingId = UUID.randomUUID()

        vault.transaction {
            vault.put(
                "contact",
                peer.toString(),
                JSONObject()
                    .put("username", "amina")
                    .put("display_name", "Amina")
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            exportedStates.forEachIndexed { idx, state ->
                val id = UUID.randomUUID()
                exportedIds[state] = id
                val chat =
                    StoredChat(
                        sampleEnvelope(id, account, peer, baseTime + idx * 1000L),
                        "outgoing-$state",
                        state,
                    )
                vault.put("outgoing", id.toString(), chat.encode())
            }
            // Still-queued outgoing message must NOT be exported.
            vault.put(
                "outgoing",
                queuedId.toString(),
                StoredChat(
                        sampleEnvelope(queuedId, account, peer, baseTime + 20_000L),
                        "still-queued",
                        "queued",
                    )
                    .encode(),
            )
            // Non-timeline events (reaction + call signal) must NOT be exported.
            vault.put(
                "outgoing",
                reactionId.toString(),
                StoredChat(
                        sampleEnvelope(reactionId, account, peer, baseTime + 21_000L),
                        ChatFeatures.EVENT_BODY,
                        "read",
                        features =
                            ChatFeatures(
                                reaction = MessageReaction(exportedIds["read"]!!, account, 1, null)
                            ),
                    )
                    .encode(),
            )
            vault.put(
                "outgoing",
                callSignalId.toString(),
                StoredChat(
                        sampleEnvelope(callSignalId, account, peer, baseTime + 22_000L),
                        "call",
                        "delivered",
                        features =
                            ChatFeatures(
                                callSignal =
                                    CallSignalPayload(
                                        callId = UUID.randomUUID().toString(),
                                        type = CallSignalType.RINGING,
                                        sentAtMs = baseTime + 22_000L,
                                    )
                            ),
                    )
                    .encode(),
            )
            // Delivered incoming message MUST be exported.
            vault.put(
                "incoming",
                incomingId.toString(),
                StoredChat(
                        sampleEnvelope(incomingId, peer, account, baseTime + 30_000L),
                        "Habari yako!",
                        "delivered",
                    )
                    .encode(),
            )
        }

        val dir = Files.createTempDirectory("vipi-backup-unit").toFile()
        val backupFile = File(dir, "export.vipihistory")
        try {
            val store = HistoryBackupStore(vault)
            vault.resetCounters()
            val summary = store.export(backupFile, "Correct-Horse-Battery-42!")

            // 6 outgoing states (including "read" and "accepted"!) + 1 incoming = 7 messages, 1
            // peer
            assertEquals(7, summary.messages)
            assertEquals(1, summary.peers)
            // Single-pass export: 10 rows read once + 1 contact lookup = 11 gets (NOT 20+!).
            assertEquals(11, vault.getCalls)
            assertTrue(backupFile.isFile && backupFile.length() > 64)

            // Verify portable() directly for every outgoing state (including "read" & "accepted"),
            // queued exclusion, non-timeline exclusion, and incoming delivery.
            for (state in exportedStates) {
                val id = exportedIds[state]!!
                val raw = requireNotNull(vault.rawValue("outgoing", id.toString()))
                val row = requireNotNull(store.portable("outgoing", raw))
                assertEquals(id.toString(), row.getString("id"))
                assertEquals("outgoing", row.getString("direction"))
                assertEquals("outgoing-$state", row.getString("text"))
            }
            assertNull(
                store.portable(
                    "outgoing",
                    requireNotNull(vault.rawValue("outgoing", queuedId.toString())),
                )
            )
            assertNull(
                store.portable(
                    "outgoing",
                    requireNotNull(vault.rawValue("outgoing", reactionId.toString())),
                )
            )
            assertNull(
                store.portable(
                    "outgoing",
                    requireNotNull(vault.rawValue("outgoing", callSignalId.toString())),
                )
            )
            val inRow =
                requireNotNull(
                    store.portable(
                        "incoming",
                        requireNotNull(vault.rawValue("incoming", incomingId.toString())),
                    )
                )
            assertEquals("Habari yako!", inRow.getString("text"))
            assertEquals("incoming", inRow.getString("direction"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun messageJournalLifecycleDraftsQueueReceiveReceiptsBlockingAndStatusGuards() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val peerDevice = UUID.randomUUID()
        val myDevice = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)
        val now = 1_700_000_000_000L

        vault.transaction {
            vault.put("peer-device", peer.toString(), peerDevice.toString().toByteArray())
            vault.put(
                "local",
                "service-device",
                JSONObject()
                    .put("id", myDevice.toString())
                    .put("secret", "s")
                    .toString()
                    .toByteArray(),
            )
            // Attach own null-jpeg avatar (removal revision) to test avatar piggybacking.
            vault.storeAvatar(account, ProfileAvatar(revision = 5L, jpeg = null))
        }

        // Save compose draft, then saveDraft consumes compose draft when matching.
        history.saveComposeDraft("Jambo rafiki!", peer)
        assertEquals("Jambo rafiki!", history.composeDraft(peer))
        val msgId = UUID.randomUUID()
        journal.saveDraft(msgId, peer, "Jambo rafiki!", now, now, consumeCompose = true)
        assertEquals("", history.composeDraft(peer))
        assertNotNull(journal.draft(msgId))
        // Idempotent repeat succeeds; conflict throws.
        journal.saveDraft(msgId, peer, "Jambo rafiki!", now, now)
        assertThrows(IllegalArgumentException::class.java) {
            journal.saveDraft(msgId, peer, "Mutated text", now, now)
        }
        assertEquals(1, journal.pendingDrafts(now).size)

        // Queue encrypts once, removes draft, records history, and retry returns exact ciphertext.
        var encryptCalls = 0
        val envelope =
            journal.queue(msgId, peer, "Jambo rafiki!", now, now, senderDevice = myDevice) { clear
                ->
                encryptCalls++
                val obj = JSONObject(clear.toString(Charsets.UTF_8))
                assertEquals(myDevice.toString(), obj.getString("sender_device_id"))
                assertTrue(obj.has("profile_avatar"))
                3 to ByteArray(48) { 42 }
            }
        assertEquals(1, encryptCalls)
        assertNull(journal.draft(msgId))
        val retried =
            journal.queue(msgId, peer, "Jambo rafiki!", now, now, senderDevice = myDevice) {
                encryptCalls++
                3 to ByteArray(48) { 99 }
            }
        assertEquals(1, encryptCalls)
        assertTrue(envelope.fingerprint().contentEquals(retried.fingerprint()))
        assertEquals(1, journal.pending(now).size)

        // Sealed-sender (type 4) leaves pending queue immediately on "accepted".
        val sealedId = UUID.randomUUID()
        journal.queue(sealedId, peer, "Sealed hello", now + 1000L, now + 1000L) {
            4 to ByteArray(48) { 11 }
        }
        journal.applyStatus(sealedId, "accepted")
        assertFalse(journal.pending(now + 1000L).any { it.id == sealedId })

        // Status transitions cannot regress once delivered/read.
        journal.applyStatus(msgId, "accepted")
        assertEquals("accepted", journal.outgoing(msgId)?.state)
        journal.applyStatus(msgId, "delivered")
        assertEquals("delivered", journal.outgoing(msgId)?.state)
        journal.applyStatus(msgId, "accepted") // ignored regression
        assertEquals("delivered", journal.outgoing(msgId)?.state)
        journal.applyStatus(msgId, "read")
        assertEquals("read", journal.outgoing(msgId)?.state)
        journal.applyStatus(msgId, "delivered") // ignored regression
        assertEquals("read", journal.outgoing(msgId)?.state)
        // Own avatar delivery receipt advanced on delivered/read.
        vault.transaction {
            assertEquals(
                "5",
                vault.get("avatar-delivered", "$peer/$peerDevice")?.toString(Charsets.UTF_8),
            )
        }

        // Receive incoming message with piggybacked avatar & verify deduplication + fingerprint
        // guard.
        val incomingId = UUID.randomUUID()
        val incomingEnv = sampleEnvelope(incomingId, peer, account, now + 2000L, seed = 9)
        val received =
            journal.receive(incomingEnv, now + 2000L) { _, _ ->
                incomingPayload(
                    incomingId,
                    peer,
                    account,
                    now + 2000L,
                    "Poa sana!",
                    avatar = ProfileAvatar(3L, null),
                )
            }
        assertEquals("Poa sana!", received.text)
        assertEquals(listOf(incomingId), journal.pendingReceipts())
        vault.transaction { assertEquals(3L, vault.avatar(peer)?.revision) }
        // Idempotent duplicate returns same message; mutated ciphertext throws.
        val dup =
            journal.receive(incomingEnv, now + 2500L) { _, _ -> error("must not decrypt dup") }
        assertEquals(received.text, dup.text)
        val mutatedEnv = incomingEnv.copy(ciphertext = ByteArray(48) { 10 })
        assertThrows(IllegalArgumentException::class.java) {
            journal.receive(mutatedEnv, now + 2500L) { _, _ -> ByteArray(0) }
        }
        journal.receiptAccepted(incomingId)
        assertTrue(journal.pendingReceipts().isEmpty())

        // Receive reaction event + check ConversationReactions resolution.
        val reactId = UUID.randomUUID()
        val reactEnv = sampleEnvelope(reactId, peer, account, now + 3000L, seed = 12)
        vault.transaction {
            vault.put("incoming-route", reactId.toString(), peerDevice.toString().toByteArray())
        }
        val reaction = MessageReaction(msgId, account, 1, null)
        journal.receive(reactEnv, now + 3000L) { _, _ ->
            incomingPayload(
                reactId,
                peer,
                account,
                now + 3000L,
                ChatFeatures.EVENT_BODY,
                features = ChatFeatures(reaction = reaction),
            )
        }
        val reactions = ConversationReactions(vault)
        assertEquals(
            emptyMap<UUID, String>(),
            reactions.visible(ConversationRef.Direct(peer), msgId, account),
        )
        assertEquals(
            1 to null,
            reactions.observed(ConversationRef.Direct(peer), msgId, account, peer),
        )

        // Sealed delivery receipts queue/read/remove.
        vault.transaction { journal.queueSealedDeliveryReceiptInTransaction(incomingId, peer) }
        assertEquals(mapOf(peer to listOf(incomingId)), journal.pendingSealedDeliveryReceipts())
        journal.removeSealedDeliveryReceipts(listOf(incomingId))
        assertTrue(journal.pendingSealedDeliveryReceipts().isEmpty())

        // Pending TTL expiration marks drafts & outgoing expired.
        val expiringDraft = UUID.randomUUID()
        val expiringOut = UUID.randomUUID()
        journal.saveDraft(expiringDraft, peer, "expiring draft", now, now)
        journal.queue(expiringOut, peer, "expiring out", now, now) { 3 to ByteArray(48) { 1 } }
        assertTrue(journal.pendingDrafts(now + MessageJournal.TTL + 1L).isEmpty())
        assertEquals("expired", journal.draft(expiringDraft)?.state)
        assertTrue(journal.pending(now + MessageJournal.TTL + 1L).isEmpty())
        assertEquals("expired", journal.outgoing(expiringOut)?.state)

        // Blocking peer cancels queued drafts & pending outgoing, and unblocking removes block
        // flag.
        val blockDraft = UUID.randomUUID()
        val blockOut = UUID.randomUUID()
        journal.saveDraft(blockDraft, peer, "before block", now + 5000L, now + 5000L)
        journal.queue(blockOut, peer, "before block out", now + 5000L, now + 5000L) {
            3 to ByteArray(48) { 2 }
        }
        journal.setBlocked(true, peer)
        assertEquals("cancelled", journal.draft(blockDraft)?.state)
        assertEquals("cancelled", journal.outgoing(blockOut)?.state)
        assertTrue(journal.pending(now + 5000L).isEmpty())
        journal.setBlocked(false, peer)
        vault.transaction { assertNull(vault.get("blocked", peer.toString())) }
    }

    @Test
    fun conversationHistoryMigrationPaginationThreadsAndDeletion() {
        val account = UUID.randomUUID()
        val peerA = UUID.randomUUID()
        val peerB = UUID.randomUUID()
        val invitedPeer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val t0 = 1_700_000_000_000L

        // Seed legacy unindexed rows before constructing ConversationHistory to test init
        // migration!
        val outId = UUID.randomUUID()
        val inId = UUID.randomUUID()
        val reactionId = UUID.randomUUID()
        vault.transaction {
            vault.put(
                "outgoing",
                outId.toString(),
                StoredChat(sampleEnvelope(outId, account, peerA, t0), "hello A", "delivered")
                    .encode(),
            )
            vault.put(
                "incoming",
                inId.toString(),
                StoredChat(sampleEnvelope(inId, peerB, account, t0 + 5000L), "hello B", "delivered")
                    .encode(),
            )
            vault.put(
                "outgoing",
                reactionId.toString(),
                StoredChat(
                        sampleEnvelope(reactionId, account, peerA, t0 + 6000L),
                        ChatFeatures.EVENT_BODY,
                        "delivered",
                        features =
                            ChatFeatures(reaction = MessageReaction(outId, account, 1, null)),
                    )
                    .encode(),
            )
            vault.put("invited-thread", invitedPeer.toString(), byteArrayOf(1))
        }

        val history = ConversationHistory(vault)
        assertEquals("hello A", history.find(peerA, outId)?.text)
        assertNull(history.find(peerA, reactionId))
        val threads = history.threads()
        assertEquals(3, threads.size)
        assertEquals(peerB, threads[0].peer)
        assertEquals(peerA, threads[1].peer)
        assertEquals(invitedPeer, threads[2].peer)
        assertNull(threads[2].latest)

        // Unread tracking + markRead + notificationPosted.
        val unreadId = UUID.randomUUID()
        vault.transaction {
            vault.put(
                "incoming",
                unreadId.toString(),
                StoredChat(
                        sampleEnvelope(unreadId, peerA, account, t0 + 9000L),
                        "unread!",
                        "delivered",
                    )
                    .encode(),
            )
            ConversationHistory.record(
                vault,
                "incoming",
                unreadId,
                peerA,
                t0 + 9000L,
                unread = true,
            )
        }
        assertEquals(1, history.threads().first { it.peer == peerA }.unread)
        history.markRead(peerA)
        assertEquals(0, history.threads().first { it.peer == peerA }.unread)
        history.notificationPosted(mapOf(peerA to unreadId.toString()))
        vault.transaction {
            assertEquals(
                unreadId.toString(),
                vault.get("posted-notification", peerA.toString())?.toString(Charsets.UTF_8),
            )
        }

        // Pagination cursor across multiple messages.
        val page = history.messages(peerA, limit = 1)
        assertEquals(1, page.size)
        assertEquals(unreadId, page.first().id)
        val page2 = history.messages(peerA, before = page.first().cursor, limit = 10)
        assertEquals(listOf(outId), page2.map { it.id })

        // Compose draft 128 KiB limit enforcement.
        assertThrows(IllegalArgumentException::class.java) {
            history.saveComposeDraft("a".repeat(ConversationHistory.MAX_DRAFT_BYTES + 1), peerA)
        }

        // Delete conversation removes peerA records.
        history.deleteConversation(peerA)
        assertTrue(history.messages(peerA).isEmpty())
        assertFalse(history.threads().any { it.peer == peerA })
    }

    @Test
    fun conversationStreaksFiltersNonTimelineEventsAndRepairsCorruptBuckets() = runBlocking {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val group = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val day10 = 10L
        val day11 = 11L

        // Seed 2 consecutive days with bidirectional direct messages + a non-timeline call signal
        // on day 12 (which must NOT qualify day 12!).
        vault.transaction {
            for (day in listOf(day10, day11)) {
                val ts = day * ConversationStreaks.DAY_MS + 1000L
                val outId = UUID.randomUUID()
                val inId = UUID.randomUUID()
                vault.put(
                    "outgoing",
                    outId.toString(),
                    StoredChat(sampleEnvelope(outId, account, peer, ts), "hi $day", "read")
                        .encode(),
                )
                vault.put(
                    "incoming",
                    inId.toString(),
                    StoredChat(
                            sampleEnvelope(inId, peer, account, ts + 500L),
                            "hey $day",
                            "delivered",
                        )
                        .encode(),
                )
            }
            val day12Ts = 12L * ConversationStreaks.DAY_MS + 1000L
            val callOut = UUID.randomUUID()
            val callIn = UUID.randomUUID()
            val sig =
                CallSignalPayload(
                    callId = UUID.randomUUID().toString(),
                    type = CallSignalType.RINGING,
                    sentAtMs = day12Ts,
                )
            vault.put(
                "outgoing",
                callOut.toString(),
                StoredChat(
                        sampleEnvelope(callOut, account, peer, day12Ts),
                        "call",
                        "delivered",
                        features = ChatFeatures(callSignal = sig),
                    )
                    .encode(),
            )
            vault.put(
                "incoming",
                callIn.toString(),
                StoredChat(
                        sampleEnvelope(callIn, peer, account, day12Ts + 100L),
                        "call",
                        "delivered",
                        features = ChatFeatures(callSignal = sig),
                    )
                    .encode(),
            )
            // Group day 11 qualified by 2 distinct authors.
            val g1 =
                GroupMessage(
                    id = UUID.randomUUID(),
                    group = group,
                    epoch = 1,
                    membershipRevision = 1,
                    sender = account,
                    text = "gm",
                    createdAt = day11 * ConversationStreaks.DAY_MS + 100L,
                    delivery = GroupDelivery.ACCEPTED,
                )
            val g2 =
                GroupMessage(
                    id = UUID.randomUUID(),
                    group = group,
                    epoch = 1,
                    membershipRevision = 1,
                    sender = peer,
                    text = "morning!",
                    createdAt = day11 * ConversationStreaks.DAY_MS + 200L,
                    delivery = GroupDelivery.RECEIVED,
                )
            vault.put("group-message", "$group/${g1.id}", g1.json().toString().toByteArray())
            vault.put("group-message", "$group/${g2.id}", g2.json().toString().toByteArray())
        }

        val directCounts = ConversationStreaks.counts(vault, group = false, listOf(peer), day = 12L)
        // Day 12 was NOT qualified (only call signals!), so streak falls back to day 11 + day 10 =
        // 2!
        assertEquals(2, directCounts[peer])

        val groupCounts = ConversationStreaks.counts(vault, group = true, listOf(group), day = 11L)
        assertEquals(1, groupCounts[group])

        // Corrupt the derived streak bucket and verify auto-repair rebuilds the exact streak!
        vault.transaction {
            vault.put("streak-direct", "$peer/0", "{corrupt-json".toByteArray())
        }
        val repaired = ConversationStreaks.counts(vault, group = false, listOf(peer), day = 11L)
        assertEquals(2, repaired[peer])
    }

    @Test
    fun chatActivityEventsTypingVisibleFlushAndNonTimelineExclusion() = runBlocking {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val clock = AtomicLong(1_000L)
        val nowWall = 1_700_000_000_000L

        val incomingMsgId = UUID.randomUUID()
        val incomingReactionId = UUID.randomUUID()
        val outgoingMsgId = UUID.randomUUID()
        vault.transaction {
            vault.put(
                "incoming",
                incomingMsgId.toString(),
                StoredChat(sampleEnvelope(incomingMsgId, peer, account, nowWall), "hi", "delivered")
                    .encode(),
            )
            vault.put(
                "incoming",
                incomingReactionId.toString(),
                StoredChat(
                        sampleEnvelope(incomingReactionId, peer, account, nowWall + 10L),
                        ChatFeatures.EVENT_BODY,
                        "delivered",
                        features =
                            ChatFeatures(
                                reaction = MessageReaction(outgoingMsgId, account, 1, null)
                            ),
                    )
                    .encode(),
            )
            vault.put(
                "outgoing",
                outgoingMsgId.toString(),
                StoredChat(sampleEnvelope(outgoingMsgId, account, peer, nowWall), "yo", "delivered")
                    .encode(),
            )
        }

        val posted = java.util.concurrent.CopyOnWriteArrayList<Pair<String, JSONObject>>()
        val changedCount = AtomicInteger(0)
        val events =
            ChatActivityEvents(
                store = vault,
                journal = journal,
                eligible = { it == peer },
                post = { _, kind, payload ->
                    posted += kind to payload
                    if (kind == "receipts") {
                        JSONObject()
                            .put("acknowledged", payload.getJSONArray("seen"))
                            .put("read", payload.getJSONArray("check"))
                    } else JSONObject()
                },
                changed = { changedCount.incrementAndGet() },
                mainDispatcher = Dispatchers.Default.limitedParallelism(1),
                ioDispatcher = Dispatchers.IO,
                elapsedRealtimeMs = clock::get,
            )

        // Visible marks real incoming message seen + queues read-pending, ignores reaction event,
        // flushes receipts off-Main, removes read-pending, advances outgoing to "read".
        events.visible(
            peer,
            seen = listOf(incomingMsgId, incomingReactionId),
            check = listOf(outgoingMsgId),
        )
        val deadline = System.currentTimeMillis() + 3_000L
        while (changedCount.get() < 1 && System.currentTimeMillis() < deadline) {
            delay(20L)
        }

        val receiptPost = posted.firstOrNull { it.first == "receipts" }
        assertNotNull(receiptPost)
        val sentSeen = receiptPost!!.second.getJSONArray("seen")
        assertEquals(1, sentSeen.length())
        assertEquals(incomingMsgId.toString(), sentSeen.getString(0))
        assertEquals("read", journal.outgoing(outgoingMsgId)?.state)
        assertEquals(1, changedCount.get())
        vault.transaction {
            assertTrue(vault.ids("read-pending").isEmpty())
            assertTrue(
                StoredChat.parse(requireNotNull(vault.get("incoming", incomingMsgId.toString())))
                    .seen
            )
        }

        // Remote typing turns on and turns off explicitly.
        events.remoteTyping(peer, true)
        assertTrue(events.isTyping(peer))
        events.remoteTyping(peer, false)
        assertFalse(events.isTyping(peer))

        // Composer typing throttles within 4s, sends again after 4s, and stops on active = false.
        events.composer(peer, true)
        val deadline2 = System.currentTimeMillis() + 2_000L
        while (
            posted.count { it.first == "typing" } < 1 && System.currentTimeMillis() < deadline2
        ) {
            delay(10L)
        }
        clock.addAndGet(1_000L)
        events.composer(peer, true) // throttled
        delay(50L)
        assertEquals(1, posted.count { it.first == "typing" && it.second.getBoolean("active") })
        clock.addAndGet(4_100L)
        events.composer(peer, true) // passes 4s throttle
        val deadline3 = System.currentTimeMillis() + 2_000L
        while (
            posted.count { it.first == "typing" && it.second.getBoolean("active") } < 2 &&
                System.currentTimeMillis() < deadline3
        ) {
            delay(10L)
        }
        assertEquals(2, posted.count { it.first == "typing" && it.second.getBoolean("active") })
        events.composer(peer, false)
        val deadline4 = System.currentTimeMillis() + 2_000L
        while (
            posted.count { it.first == "typing" && !it.second.getBoolean("active") } < 1 &&
                System.currentTimeMillis() < deadline4
        ) {
            delay(10L)
        }
        assertEquals(1, posted.count { it.first == "typing" && !it.second.getBoolean("active") })

        events.receiptsChanged(peer)
        events.outgoingAccepted(outgoingMsgId, peer)
        events.reconnected()
        events.close()
    }

    @Test
    fun launchFeedbackDeviceCredentialAndDeviceRecoveryInvariants() = runBlocking {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val feedback = LaunchFeedback(vault)
        val dayMs = 86_400_000L

        // Seed 20 outgoing direct messages across 7 distinct days + verify
        // includeEarlierMessages().
        vault.transaction {
            for (i in 0 until 20) {
                val id = UUID.randomUUID()
                val ts = (100L + (i % 7)) * dayMs + i * 1000L
                vault.put(
                    "outgoing",
                    id.toString(),
                    StoredChat(sampleEnvelope(id, account, peer, ts), "msg $i", "delivered")
                        .encode(),
                )
            }
        }
        feedback.includeEarlierMessages()
        assertFalse(LaunchFeedback.SURVEY_ENABLED)
        assertFalse(feedback.eligible(FeedbackPrompt.SURVEY, "session-1", 200L * dayMs))
        assertFalse(feedback.claim(FeedbackPrompt.SURVEY, "session-1", 200L * dayMs))
        feedback.queue(FundingChoice.YES)
        assertNull(feedback.pending())
        assertFalse(feedback.eligible(FeedbackPrompt.REVIEW, "session-1", 200L * dayMs))

        // Reach 40 distinct messages across 14 distinct days -> SURVEY stays disabled while
        // REVIEW becomes eligible.
        vault.transaction {
            for (i in 20 until 45) {
                LaunchFeedback.groupAccepted(vault, "g-$i", (100L + (i % 14)) * dayMs + i)
            }
        }
        assertFalse(feedback.eligible(FeedbackPrompt.SURVEY, "session-2", 208L * dayMs))
        assertFalse(feedback.claim(FeedbackPrompt.SURVEY, "session-2", 208L * dayMs))
        assertTrue(feedback.eligible(FeedbackPrompt.REVIEW, "session-2", 200L * dayMs))
        assertTrue(feedback.claim(FeedbackPrompt.REVIEW, "session-2", 200L * dayMs))
        assertFalse(feedback.eligible(FeedbackPrompt.REVIEW, "session-3", 210L * dayMs))

        // Guard against invalid vault kinds (e.g. digits like the retired "group-v2-pending")
        // entering DeviceRecovery or GroupsV2SenderKeys.
        assertEquals(
            "group-broadcast-pending",
            GroupsV2SenderKeys.KIND_V2_PENDING_BROADCAST,
        )
        assertThrows(IllegalArgumentException::class.java) {
            MessageVault.validateAddressParts("group-v2-pending", "enumerate")
        }
        for (kind in GroupsV2SenderKeys.ALL_VAULT_KINDS) {
            MessageVault.validateAddressParts(kind, "enumerate")
        }

        // DeviceCredential load is idempotent; DeviceRecovery candidate + commit rotates device &
        // fails pending sends while preserving remote peer-device pins.
        val firstDevice = DeviceCredential.load(vault)
        assertEquals(firstDevice, DeviceCredential.load(vault))
        val pendingOut = UUID.randomUUID()
        val queuedDraft = UUID.randomUUID()
        val pendingBroadcastKey = "${UUID.randomUUID()}/${UUID.randomUUID()}"
        val previewConsent = UUID.randomUUID().toString().toByteArray(Charsets.UTF_8)
        val preservedFixtures =
            linkedMapOf(
                "notification-previews" to previewConsent,
                "auto-link-preview" to byteArrayOf(1),
                "timezone-hint-global" to "1".toByteArray(Charsets.UTF_8),
                "chat-usage-complete" to byteArrayOf(1),
                "group-protocol-version" to "2".toByteArray(Charsets.UTF_8),
            )
        vault.transaction {
            for ((key, value) in preservedFixtures) {
                vault.put("local", key, value)
            }
            vault.put("local", "stale-session-secret", "must-be-wiped".toByteArray(Charsets.UTF_8))
            vault.put("peer-device", peer.toString(), UUID.randomUUID().toString().toByteArray())
            vault.put(
                GroupsV2SenderKeys.KIND_V2_PENDING_BROADCAST,
                pendingBroadcastKey,
                "{}".toByteArray(),
            )
            vault.put(
                "outgoing",
                pendingOut.toString(),
                StoredChat(
                        sampleEnvelope(pendingOut, account, peer, 1_700_000_000_000L),
                        "x",
                        "queued",
                    )
                    .encode(),
            )
            vault.put("pending", pendingOut.toString(), byteArrayOf(1))
            vault.put(
                "draft",
                queuedDraft.toString(),
                co.fallsoft.vipi.chat
                    .DraftChat(queuedDraft, peer, "d", 1_700_000_000_000L)
                    .encode(),
            )
        }
        val candidate = DeviceRecovery.candidate(vault, firstDevice)
        assertNotEquals(firstDevice.id, candidate.id)
        assertEquals(candidate, DeviceRecovery.candidate(vault, firstDevice))
        DeviceRecovery.commit(vault, firstDevice, candidate)

        assertEquals(candidate, DeviceCredential.load(vault))
        vault.transaction {
            assertEquals(
                "failed",
                StoredChat.parse(requireNotNull(vault.get("outgoing", pendingOut.toString())))
                    .state,
            )
            assertTrue(vault.ids("pending").isEmpty())
            assertTrue(vault.ids(GroupsV2SenderKeys.KIND_V2_PENDING_BROADCAST).isEmpty())
            assertNotNull(vault.get("peer-device", peer.toString()))
            assertNotNull(vault.get("local", "identity"))
            assertNull(vault.get("local", "replacement-device"))
            assertNull(vault.get("local", "stale-session-secret"))
            for ((key, expected) in preservedFixtures) {
                assertTrue(
                    "DeviceRecovery.commit must preserve local UX pref '$key'",
                    expected.contentEquals(vault.get("local", key)),
                )
            }
        }
    }
}
