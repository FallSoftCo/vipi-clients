package co.fallsoft.vipi

import co.fallsoft.vipi.chat.COMPACT_FAB_CLEARANCE_END_DP
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatThread
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.INBOX_CARD_DEFAULT_END_DP
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.UNKNOWN_SENDER_BATCH_LIMIT
import co.fallsoft.vipi.chat.UNKNOWN_SENDER_NOT_FOUND_COOLDOWN_MS
import co.fallsoft.vipi.chat.UNKNOWN_SENDER_RETRY_COOLDOWN_MS
import co.fallsoft.vipi.chat.UnknownSenderBackfillRequest
import co.fallsoft.vipi.chat.detectNewSessionForReceive
import co.fallsoft.vipi.chat.drainUnknownSenderBatches
import co.fallsoft.vipi.chat.inboxInviteCardEndPaddingDp
import co.fallsoft.vipi.chat.resolveUnknownSenderBatch
import co.fallsoft.vipi.chat.selectUnknownSenderCandidates
import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.state.SessionRecord

/**
 * Unit tests for Android Slice RC6-A18:
 * - O(1) new-session detection via [DurableSignalStore.trackNewSessionCreated] (0 `ids("session")`
 *   table scans) and [detectNewSessionForReceive].
 * - Linear O(N_requests + N_drafts) [MessageRequests.classifyPeersInTransaction] hoisting draft
 *   scans once per reload (0 scans when all peers are accepted, 1 scan with 300 unaccepted peers).
 * - Unknown-sender profile backfill beyond the initial 20-peer cap, with 404 (1h), 429/5xx (5m +
 *   immediate stop), and profile-ID mismatch handling.
 * - Compact landscape `InboxInviteCard` trailing FAB clearance policy keeping portrait unchanged.
 */
class Rc6A18ViralInboxAndFabUnitTest {

    private class KindCountingVaultStore(private val delegate: TestVaultStore) : VaultStore {
        override val account: UUID
            get() = delegate.account

        private val idsByKind = mutableMapOf<String, Int>()
        private val getsByKind = mutableMapOf<String, Int>()

        fun reset() {
            delegate.resetCounters()
            idsByKind.clear()
            getsByKind.clear()
        }

        fun idsCallsFor(kind: String): Int = idsByKind[kind] ?: 0

        fun getCallsFor(kind: String): Int = getsByKind[kind] ?: 0

        override fun <T> transaction(block: () -> T): T = delegate.transaction(block)

        override fun get(kind: String, id: String): ByteArray? {
            getsByKind[kind] = (getsByKind[kind] ?: 0) + 1
            return delegate.get(kind, id)
        }

        override fun put(kind: String, id: String, value: ByteArray) = delegate.put(kind, id, value)

        override fun remove(kind: String, id: String) = delegate.remove(kind, id)

        override fun ids(kind: String): List<String> {
            idsByKind[kind] = (idsByKind[kind] ?: 0) + 1
            return delegate.ids(kind)
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> = delegate.pageIDs(kind, prefix, before, limit)
    }

    private fun seedIncomingThread(
        vault: VaultStore,
        peer: UUID,
        createdAt: Long = 1_765_700_000_000L,
    ): ChatThread {
        val msgId = UUID.randomUUID()
        val env = ChatEnvelope(msgId, peer, vault.account, createdAt, 4, ByteArray(48) { 5 })
        val stored = StoredChat(env, "Hello from $peer", "delivered", seen = false)
        val cursor = "$peer/" + String.format(Locale.ROOT, "%019d", createdAt) + "/$msgId"
        vault.transaction {
            vault.put("incoming", msgId.toString(), stored.encode())
            vault.put(
                "history",
                cursor,
                JSONObject()
                    .put("kind", "incoming")
                    .put("id", msgId.toString())
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "thread",
                peer.toString(),
                JSONObject()
                    .put("peer", peer.toString())
                    .put("latest", cursor)
                    .put("unread", 1)
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
        }
        return ChatThread(
            peer = peer,
            latest =
                ChatItem(
                    id = msgId,
                    peer = peer,
                    text = "Hello from $peer",
                    createdAt = createdAt,
                    outgoing = false,
                    state = "delivered",
                    cursor = cursor,
                ),
            unread = 1,
        )
    }

    @Test
    fun durableSignalStoreDetectsNewSessionInO1WithoutScanningSessionIds() {
        val rawVault = TestVaultStore()
        val vault = KindCountingVaultStore(rawVault)
        val store = DurableSignalStore(vault)
        val existingPeer = UUID.randomUUID()
        val newPeer = UUID.randomUUID()
        val untrackedPeer = UUID.randomUUID()
        val throwingPeer = UUID.randomUUID()

        // Seed 250 existing session rows to expose any O(N) `ids("session")` scan.
        vault.transaction {
            repeat(250) {
                store.storeSession(
                    SignalProtocolAddress(UUID.randomUUID().toString(), 1),
                    SessionRecord(),
                )
            }
            store.storeSession(SignalProtocolAddress(existingPeer.toString(), 1), SessionRecord())
        }
        vault.reset()

        // 1. Existing session update -> false, 0 `ids("session")` calls, 1 O(1) `get("session")`.
        var createdExisting = false
        vault.transaction {
            store.trackNewSessionCreated({ createdExisting = true }) {
                store.storeSession(
                    SignalProtocolAddress(existingPeer.toString(), 1),
                    SessionRecord(),
                )
            }
        }
        assertFalse(createdExisting)
        assertEquals(0, vault.idsCallsFor("session"))
        assertEquals(1, vault.getCallsFor("session"))

        // 2. Brand-new session insert -> true, 0 `ids("session")` calls, 1 O(1) `get("session")`.
        vault.reset()
        var createdNew = false
        vault.transaction {
            store.trackNewSessionCreated({ createdNew = true }) {
                store.storeSession(SignalProtocolAddress(newPeer.toString(), 1), SessionRecord())
            }
        }
        assertTrue(createdNew)
        assertEquals(0, vault.idsCallsFor("session"))
        assertEquals(1, vault.getCallsFor("session"))

        // 3. Untracked write performs 0 extra session `get` lookups.
        vault.reset()
        vault.transaction {
            store.storeSession(SignalProtocolAddress(untrackedPeer.toString(), 1), SessionRecord())
        }
        assertEquals(0, vault.idsCallsFor("session"))
        assertEquals(0, vault.getCallsFor("session"))

        // 4. Exception clears ThreadLocal listener cleanly so subsequent writes never invoke it.
        var staleCallbacks = 0
        try {
            store.trackNewSessionCreated({ staleCallbacks++ }) {
                throw IllegalStateException("boom")
            }
            fail("Expected exception")
        } catch (_: IllegalStateException) {}
        vault.reset()
        vault.transaction {
            store.storeSession(SignalProtocolAddress(throwingPeer.toString(), 1), SessionRecord())
        }
        assertEquals(0, staleCallbacks)
        assertEquals(0, vault.getCallsFor("session"))

        // 5. Nested tracking restores the outer listener cleanly.
        var outerHits = 0
        var innerHits = 0
        vault.transaction {
            store.trackNewSessionCreated({ outerHits++ }) {
                store.trackNewSessionCreated({ innerHits++ }) {
                    store.storeSession(
                        SignalProtocolAddress(UUID.randomUUID().toString(), 1),
                        SessionRecord(),
                    )
                }
                store.storeSession(
                    SignalProtocolAddress(UUID.randomUUID().toString(), 1),
                    SessionRecord(),
                )
            }
        }
        assertEquals(1, innerHits)
        assertEquals(1, outerHits)

        // 6. Helper truth table matches legacy cipher-type behavior.
        assertFalse(
            detectNewSessionForReceive(dup = true, cipherType = 3, establishedNewSession = true)
        )
        assertFalse(
            detectNewSessionForReceive(dup = true, cipherType = 4, establishedNewSession = true)
        )
        assertTrue(
            detectNewSessionForReceive(dup = false, cipherType = 3, establishedNewSession = false)
        )
        assertFalse(
            detectNewSessionForReceive(dup = false, cipherType = 4, establishedNewSession = false)
        )
        assertTrue(
            detectNewSessionForReceive(dup = false, cipherType = 4, establishedNewSession = true)
        )
        assertFalse(
            detectNewSessionForReceive(dup = false, cipherType = 2, establishedNewSession = true)
        )
    }

    @Test
    fun classifyPeersWith300RequestsAnd100DraftsScansDraftsOnce() {
        val vault = KindCountingVaultStore(TestVaultStore())
        val threads =
            (0 until 300).map { idx ->
                seedIncomingThread(vault, UUID.randomUUID(), 1_765_700_000_000L + idx)
            }
        val timelineDraftPeer = threads[42].peer
        val reactionDraftPeer = threads[99].peer
        val acceptedPeer = threads[0].peer
        val blockedPeer = threads[15].peer

        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, acceptedPeer)
            // 98 unrelated drafts + 1 unindexed timeline draft for peer #42 + 1 non-timeline
            // reaction draft for peer #99.
            repeat(98) { idx ->
                val id = UUID.randomUUID()
                val draft = DraftChat(id, UUID.randomUUID(), "Draft $idx", 1_765_700_100_000L + idx)
                vault.put("draft", id.toString(), draft.encode())
            }
            val timelineId = UUID.randomUUID()
            vault.put(
                "draft",
                timelineId.toString(),
                DraftChat(timelineId, timelineDraftPeer, "Hey back!", 1_765_700_200_000L).encode(),
            )
            val reactionId = UUID.randomUUID()
            vault.put(
                "draft",
                reactionId.toString(),
                DraftChat(
                        reactionId,
                        reactionDraftPeer,
                        ChatFeatures.EVENT_BODY,
                        1_765_700_200_001L,
                        features =
                            ChatFeatures(
                                reaction =
                                    MessageReaction(
                                        message = threads[99].latest!!.id,
                                        sender = reactionDraftPeer,
                                        sequence = 1,
                                        emoji = null,
                                    )
                            ),
                    )
                    .encode(),
            )
        }

        // First reload (cold): scans `draft` exactly once (100 gets, NOT 30,000!).
        vault.reset()
        val first = vault.transaction {
            MessageRequests.classifyPeersInTransaction(vault, threads, blocked = setOf(blockedPeer))
        }
        assertEquals(1, vault.idsCallsFor("draft"))
        assertEquals(100, vault.getCallsFor("draft"))
        assertTrue(acceptedPeer in first.first)
        assertTrue(timelineDraftPeer in first.first)
        assertFalse(timelineDraftPeer in first.second)
        assertFalse(reactionDraftPeer in first.first)
        assertTrue(reactionDraftPeer in first.second)
        assertFalse(blockedPeer in first.second)
        assertEquals(297, first.second.size)

        // Second reload (warm no-outgoing cursors): still 1 `ids("draft")` and 100 `get("draft")`.
        vault.reset()
        val second = vault.transaction {
            MessageRequests.classifyPeersInTransaction(vault, threads, blocked = setOf(blockedPeer))
        }
        assertEquals(1, vault.idsCallsFor("draft"))
        assertEquals(100, vault.getCallsFor("draft"))
        assertEquals(first, second)

        // All-accepted fast path performs 0 draft scans.
        vault.reset()
        val acceptedOnly = vault.transaction {
            MessageRequests.classifyPeersInTransaction(
                vault,
                listOf(threads[0]),
                blocked = emptySet(),
            )
        }
        assertEquals(0, vault.idsCallsFor("draft"))
        assertEquals(0, vault.getCallsFor("draft"))
        assertEquals(setOf(acceptedPeer, timelineDraftPeer), acceptedOnly.first)
        assertTrue(acceptedOnly.second.isEmpty())
    }

    @Test
    fun unknownSenderBackfillResolvesBeyond20RespectsCap404And429Cooldowns() = runBlocking {
        val ownId = UUID.randomUUID()
        val blockedId = UUID.randomUUID()
        val existingContactId = UUID.randomUUID()
        val existingProfile = ChatProfile(existingContactId, "known_user", "Known User")
        val threadPeers = (0 until 55).map { UUID.randomUUID() }
        val groupPeers = (0 until 3).map { UUID.randomUUID() }
        val contacts = mutableMapOf(existingContactId to existingProfile)
        val cooldowns = mutableMapOf<UUID, Long>()
        val requested = mutableListOf<UUID>()

        fun profileFor(peer: UUID) =
            ChatProfile(peer, "user_${peer.toString().take(6)}", "User $peer")

        // Pass 1: 25 direct inbox arrivals -> capped strictly at 20; excludes own/blocked/known.
        val pass1Candidates =
            selectUnknownSenderCandidates(
                directInboxSenders =
                    linkedSetOf(ownId, blockedId, existingContactId).apply {
                        addAll(threadPeers.take(25))
                    },
                threadPeers = threadPeers,
                knownGroupPeers = groupPeers,
                ownAccountId = ownId,
                contacts = contacts,
                blockedPeers = setOf(blockedId),
                lookupAfterMs = cooldowns,
                nowMs = 1_000L,
                includeBackfill = true,
            )
        assertEquals(UNKNOWN_SENDER_BATCH_LIMIT, pass1Candidates.size)
        assertEquals(threadPeers.take(20), pass1Candidates)
        resolveUnknownSenderBatch(
            candidates = pass1Candidates,
            ownAccountId = ownId,
            lookupAfterMs = cooldowns,
            nowMs = 1_000L,
            fetchProfile = { peer ->
                requested += peer
                profileFor(peer)
            },
            saveContact = { peer, value -> contacts[peer] = value },
        )
        assertEquals(20, requested.size)
        assertTrue(cooldowns.isEmpty())

        // Pass 2: empty inbox, backfill enabled -> resolves senders #21..#40.
        val pass2Candidates =
            selectUnknownSenderCandidates(
                directInboxSenders = emptySet(),
                threadPeers = threadPeers,
                knownGroupPeers = groupPeers,
                ownAccountId = ownId,
                contacts = contacts,
                blockedPeers = setOf(blockedId),
                lookupAfterMs = cooldowns,
                nowMs = 2_000L,
                includeBackfill = true,
            )
        assertEquals(threadPeers.subList(20, 40), pass2Candidates)
        resolveUnknownSenderBatch(
            candidates = pass2Candidates,
            ownAccountId = ownId,
            lookupAfterMs = cooldowns,
            nowMs = 2_000L,
            fetchProfile = { peer ->
                requested += peer
                profileFor(peer)
            },
            saveContact = { peer, value -> contacts[peer] = value },
        )

        // Pass 3: resolves remaining #41..#55 plus 3 group members.
        val pass3Candidates =
            selectUnknownSenderCandidates(
                directInboxSenders = emptySet(),
                threadPeers = threadPeers,
                knownGroupPeers = groupPeers,
                ownAccountId = ownId,
                contacts = contacts,
                blockedPeers = setOf(blockedId),
                lookupAfterMs = cooldowns,
                nowMs = 3_000L,
                includeBackfill = true,
            )
        assertEquals(threadPeers.subList(40, 55) + groupPeers, pass3Candidates)
        resolveUnknownSenderBatch(
            candidates = pass3Candidates,
            ownAccountId = ownId,
            lookupAfterMs = cooldowns,
            nowMs = 3_000L,
            fetchProfile = { peer ->
                requested += peer
                profileFor(peer)
            },
            saveContact = { peer, value -> contacts[peer] = value },
        )
        assertTrue(threadPeers.all { it in contacts })
        assertTrue(groupPeers.all { it in contacts })
        assertEquals(58, requested.size)

        // Background push / call-cancel (`includeBackfill = false`) never scans old thread/group
        // peers.
        assertTrue(
            selectUnknownSenderCandidates(
                    directInboxSenders = emptySet(),
                    threadPeers = listOf(UUID.randomUUID()),
                    knownGroupPeers = listOf(UUID.randomUUID()),
                    ownAccountId = ownId,
                    contacts = emptyMap(),
                    blockedPeers = emptySet(),
                    lookupAfterMs = emptyMap(),
                    nowMs = 4_000L,
                    includeBackfill = false,
                )
                .isEmpty()
        )

        // 429 stops immediately, cools down only the failing peer for 300s, leaves tail eligible.
        val rlPeers = (0 until 5).map { UUID.randomUUID() }
        val rlContacts = mutableMapOf<UUID, ChatProfile>()
        val rlCooldowns = mutableMapOf<UUID, Long>()
        val rlCalls = mutableListOf<UUID>()
        resolveUnknownSenderBatch(
            candidates = rlPeers,
            ownAccountId = ownId,
            lookupAfterMs = rlCooldowns,
            nowMs = 10_000L,
            fetchProfile = { peer ->
                rlCalls += peer
                if (peer == rlPeers[2]) throw ServiceFailure(429, "rate_limited")
                profileFor(peer)
            },
            saveContact = { peer, value -> rlContacts[peer] = value },
        )
        assertEquals(rlPeers.take(3), rlCalls)
        assertEquals(setOf(rlPeers[0], rlPeers[1]), rlContacts.keys)
        assertEquals(10_000L + UNKNOWN_SENDER_RETRY_COOLDOWN_MS, rlCooldowns[rlPeers[2]])
        assertNull(rlCooldowns[rlPeers[3]])
        assertNull(rlCooldowns[rlPeers[4]])
        val after429 =
            selectUnknownSenderCandidates(
                directInboxSenders = emptySet(),
                threadPeers = rlPeers,
                knownGroupPeers = emptyList(),
                ownAccountId = ownId,
                contacts = rlContacts,
                blockedPeers = emptySet(),
                lookupAfterMs = rlCooldowns,
                nowMs = 10_000L + 1_000L,
                includeBackfill = true,
            )
        assertEquals(listOf(rlPeers[3], rlPeers[4]), after429)

        // 404 cools down for 1h without halting subsequent peers; 5xx cools down 5m and halts.
        val errPeers = (0 until 4).map { UUID.randomUUID() }
        val errContacts = mutableMapOf<UUID, ChatProfile>()
        val errCooldowns = mutableMapOf<UUID, Long>()
        resolveUnknownSenderBatch(
            candidates = errPeers,
            ownAccountId = ownId,
            lookupAfterMs = errCooldowns,
            nowMs = 50_000L,
            fetchProfile = { peer ->
                when (peer) {
                    errPeers[0] -> throw ServiceFailure(404, "not_found")
                    errPeers[1] -> ChatProfile(UUID.randomUUID(), "wrong", "Wrong ID")
                    errPeers[2] -> profileFor(peer)
                    else -> throw ServiceFailure(503, "unavailable")
                }
            },
            saveContact = { peer, value -> errContacts[peer] = value },
        )
        assertEquals(setOf(errPeers[2]), errContacts.keys)
        assertEquals(50_000L + UNKNOWN_SENDER_NOT_FOUND_COOLDOWN_MS, errCooldowns[errPeers[0]])
        assertEquals(50_000L + UNKNOWN_SENDER_RETRY_COOLDOWN_MS, errCooldowns[errPeers[1]])
        assertEquals(50_000L + UNKNOWN_SENDER_RETRY_COOLDOWN_MS, errCooldowns[errPeers[3]])

        // Verify 404 still skipped after 5m, eligible at 1h; 503 eligible at 5m.
        val at5m =
            selectUnknownSenderCandidates(
                directInboxSenders = emptySet(),
                threadPeers = errPeers,
                knownGroupPeers = emptyList(),
                ownAccountId = ownId,
                contacts = errContacts,
                blockedPeers = emptySet(),
                lookupAfterMs = errCooldowns,
                nowMs = 50_000L + UNKNOWN_SENDER_RETRY_COOLDOWN_MS,
                includeBackfill = true,
            )
        assertEquals(listOf(errPeers[1], errPeers[3]), at5m)
        val at1h =
            selectUnknownSenderCandidates(
                directInboxSenders = emptySet(),
                threadPeers = errPeers,
                knownGroupPeers = emptyList(),
                ownAccountId = ownId,
                contacts = errContacts,
                blockedPeers = emptySet(),
                lookupAfterMs = errCooldowns,
                nowMs = 50_000L + UNKNOWN_SENDER_NOT_FOUND_COOLDOWN_MS,
                includeBackfill = true,
            )
        assertEquals(listOf(errPeers[0], errPeers[1], errPeers[3]), at1h)
    }

    @Test
    fun cancellationMidProfileFetchLeavesCooldownCleanForImmediateRetry() = runBlocking {
        val ownId = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val cooldowns = mutableMapOf<UUID, Long>()
        var cancelled = false
        try {
            resolveUnknownSenderBatch(
                candidates = listOf(peer),
                ownAccountId = ownId,
                lookupAfterMs = cooldowns,
                nowMs = 100_000L,
                fetchProfile = { throw CancellationException("sync cancelled") },
                saveContact = { _, _ -> fail("Should not save contact on cancellation") },
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertNull(cooldowns[peer])
        assertEquals(
            listOf(peer),
            selectUnknownSenderCandidates(
                directInboxSenders = emptySet(),
                threadPeers = listOf(peer),
                knownGroupPeers = emptyList(),
                ownAccountId = ownId,
                contacts = emptyMap(),
                blockedPeers = emptySet(),
                lookupAfterMs = cooldowns,
                nowMs = 100_001L,
                includeBackfill = true,
            ),
        )
    }

    @Test
    fun foregroundBackfillDrains55ViralPeersAndNewGroupMembersIn20PeerChunksAndHaltsOnErrors() =
        runBlocking {
            val ownId = UUID.randomUUID()
            val threadPeers = (0 until 55).map { UUID.randomUUID() }
            val gv2Members = (0 until 4).map { UUID.randomUUID() }
            val contacts = mutableMapOf<UUID, ChatProfile>()
            val cooldowns = mutableMapOf<UUID, Long>()
            val requested = mutableListOf<UUID>()

            fun profileFor(peer: UUID) =
                ChatProfile(peer, "user_${peer.toString().take(6)}", "User $peer")

            // 1. First foreground open drains all 55 thread peers + 4 GV2 members in bounded
            // 20-peer
            // chunks.
            drainUnknownSenderBatches(
                request =
                    UnknownSenderBackfillRequest(
                        directInboxSenders = threadPeers.take(20).toCollection(linkedSetOf()),
                        threadPeers = threadPeers,
                        knownGroupPeers = gv2Members,
                        ownAccountId = ownId,
                        blockedPeers = emptySet(),
                        includeBackfill = true,
                    ),
                contactsProvider = { contacts },
                lookupAfterMs = cooldowns,
                nowMsProvider = { 10_000L },
                shouldAbort = { false },
                fetchProfile = { peer ->
                    requested += peer
                    profileFor(peer)
                },
                saveContact = { peer, value -> contacts[peer] = value },
            )
            assertEquals(59, requested.size)
            assertTrue(threadPeers.all { it in contacts })
            assertTrue(gv2Members.all { it in contacts })
            assertTrue(cooldowns.isEmpty())

            // 2. Stops immediately on 429, 5xx, and IOException without looping into remaining
            // chunks.
            for (failure in
                listOf(
                    ServiceFailure(429, "rate_limited"),
                    ServiceFailure(503, "unavailable"),
                    IOException("offline"),
                )) {
                val burst = (0 until 45).map { UUID.randomUUID() }
                val burstContacts = mutableMapOf<UUID, ChatProfile>()
                val burstCooldowns = mutableMapOf<UUID, Long>()
                val burstCalls = mutableListOf<UUID>()
                drainUnknownSenderBatches(
                    request =
                        UnknownSenderBackfillRequest(
                            directInboxSenders = emptySet(),
                            threadPeers = burst,
                            knownGroupPeers = emptyList(),
                            ownAccountId = ownId,
                            blockedPeers = emptySet(),
                            includeBackfill = true,
                        ),
                    contactsProvider = { burstContacts },
                    lookupAfterMs = burstCooldowns,
                    nowMsProvider = { 20_000L },
                    shouldAbort = { false },
                    fetchProfile = { peer ->
                        burstCalls += peer
                        if (burstCalls.size == 23) throw failure
                        profileFor(peer)
                    },
                    saveContact = { peer, value -> burstContacts[peer] = value },
                )
                assertEquals("Failure $failure should halt immediately", 23, burstCalls.size)
                assertEquals(22, burstContacts.size)
                assertEquals(1, burstCooldowns.size)
            }
        }

    @Test
    fun inboxInviteCardEndPaddingClearsCompactLandscapeFabAndPreservesPortrait() {
        assertEquals(16, INBOX_CARD_DEFAULT_END_DP)
        assertTrue(COMPACT_FAB_CLEARANCE_END_DP >= 56 + 16)
        assertEquals(
            COMPACT_FAB_CLEARANCE_END_DP,
            inboxInviteCardEndPaddingDp(screenHeightDp = 412, fabVisible = true),
        )
        assertEquals(
            COMPACT_FAB_CLEARANCE_END_DP,
            inboxInviteCardEndPaddingDp(screenHeightDp = 499, fabVisible = true),
        )
        assertEquals(
            INBOX_CARD_DEFAULT_END_DP,
            inboxInviteCardEndPaddingDp(screenHeightDp = 412, fabVisible = false),
        )
        assertEquals(
            INBOX_CARD_DEFAULT_END_DP,
            inboxInviteCardEndPaddingDp(screenHeightDp = 500, fabVisible = true),
        )
        assertEquals(
            INBOX_CARD_DEFAULT_END_DP,
            inboxInviteCardEndPaddingDp(screenHeightDp = 915, fabVisible = true),
        )
    }
}
