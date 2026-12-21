package co.fallsoft.vipi

import co.fallsoft.vipi.chat.COMPACT_NEW_CHAT_FAB_HEIGHT_DP
import co.fallsoft.vipi.chat.nextPinnedAtTop
import co.fallsoft.vipi.chat.shouldScrollInboxToTopOnPrepend
import co.fallsoft.vipi.chat.shouldUseCompactNewChatFab
import co.fallsoft.vipi.groups.BootstrapRosterPacket
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupOutgoingPipeline
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2Coordinator
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2Member
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for Android Slice RC6-A17:
 * - Cold-launch `ChatsInbox` scroll-anchor recovery when async group summaries prepend above the
 *   initial top DM without fighting manual user scrolling.
 * - GV2 `GroupOutgoingPipeline.deliverQueuedMessageIfPending` DB re-read skipping stale `.queued`
 *   snapshots for already-accepted, deleted, or terminal messages with 0 POSTs and 0 ratchet steps.
 * - Landscape compact-FAB height policy collapsing below `500dp` and staying extended otherwise.
 */
class Rc6A17InboxAndGv2SendUnitTest {

    private class RecordingV2CryptoBackend(
        private val vault: TestVaultStore,
        override val localDeviceId: UUID,
    ) : GroupsV2CryptoBackend {
        val encryptCalls = AtomicInteger(0)
        private val localKeys = HashMap<UUID, ByteArray>()
        private val peerSessions = HashSet<UUID>()

        override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
            localKeys.containsKey(groupId)

        override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
            localKeys.remove(groupId)
        }

        override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray =
            localKeys.getOrPut(groupId) { ByteArray(32).also { SecureRandom().nextBytes(it) } }

        override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray {
            val n = encryptCalls.incrementAndGet()
            return ByteBuffer.allocate(4 + plaintext.size).putInt(n).put(plaintext).array()
        }

        override fun decryptBroadcastInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            ciphertext: ByteArray,
        ): BroadcastDecryptResult = BroadcastDecryptResult.Duplicate

        override fun processSenderKeyDistributionInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            skdmBytes: ByteArray,
        ) = Unit

        override fun containsPeerSessionInTransaction(peerId: UUID): Boolean =
            peerId in peerSessions

        override fun hasPeerSession(peerId: UUID): Boolean = peerId in peerSessions

        override fun deletePeerSessionInTransaction(peerId: UUID) {
            peerSessions.remove(peerId)
        }

        override fun establishGroupPeer(
            peer: UUID,
            requestID: UUID,
            response: JSONObject,
            autoAcceptUnverifiedChange: Boolean,
        ) {
            peerSessions.add(peer)
            vault.transaction {
                vault.put(
                    "peer-device",
                    peer.toString(),
                    response.getString("device_id").toByteArray(),
                )
            }
        }

        override fun sealPairwiseInTransaction(
            peerId: UUID,
            plaintext: ByteArray,
        ): Pair<Int, ByteArray> = 2 to plaintext

        override fun openPairwiseInTransaction(
            peerId: UUID,
            cipherType: Int,
            ciphertext: ByteArray,
        ): ByteArray = ciphertext
    }

    private data class V2Fixture(
        val groupId: UUID,
        val aliceId: UUID,
        val snap: GroupSnapshot,
        val store: GroupsStore,
        val backend: RecordingV2CryptoBackend,
        val senderKeys: GroupsV2SenderKeys,
        val coordinator: GroupsV2Coordinator,
        val broadcastPosts: AtomicInteger,
        val now: Long,
    )

    private fun newV2Fixture(): V2Fixture {
        val groupId = UUID.randomUUID()
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val aliceDev = DeviceCredential(UUID.randomUUID(), "alice-secret")
        val bobDevId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val vault = TestVaultStore(aliceId)
        val backend = RecordingV2CryptoBackend(vault, aliceDev.id)
        val store = GroupsStore(vault)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, backend)
        val snap =
            GroupSnapshot(
                id = groupId,
                title = "RC6A17 V2 Group",
                epoch = 2,
                state = "active",
                members =
                    listOf(
                        GroupMember(aliceId, "Alice", "alice", GroupRole.OWNER, 1, aliceDev.id),
                        GroupMember(bobId, "Bob", "bob", GroupRole.MEMBER, 1, bobDevId),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
                maxMembers = 250,
                memberCount = 2,
            )
        store.save(snap)
        val v2Members =
            listOf(
                    GroupsV2Member(
                        aliceId.toString().lowercase(Locale.ROOT),
                        GroupsV2Role.OWNER,
                    ),
                    GroupsV2Member(bobId.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER),
                )
                .sortedBy { it.canonicalUserId }
        val gidLower = groupId.toString().lowercase(Locale.ROOT)
        val packet =
            BootstrapRosterPacket(
                groupId = gidLower,
                epoch = snap.epoch,
                revision = 1,
                keyGeneration = 1,
                maxMembers = 250,
                rosterHash = GroupsV2RosterHash.compute(gidLower, 1, v2Members),
                members = v2Members,
                titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x17 }),
            )
        vault.transaction { membership.bootstrapFromPacketInTransaction(packet, aliceId, snap) }
        val broadcastPosts = AtomicInteger(0)
        val nextSeq = AtomicInteger(0)
        val transport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject =
                    when {
                        method == "POST" && path == "/v1/groups/$groupId/keys/claim" ->
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put(
                                    "bundles",
                                    JSONArray()
                                        .put(
                                            JSONObject()
                                                .put("user_id", bobId.toString())
                                                .put("device_id", bobDevId.toString())
                                        ),
                                )
                        method == "POST" && path == "/v1/groups/$groupId/skdm" ->
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("epoch", snap.epoch)
                                .put("delivered", JSONArray().put(bobId.toString()))
                        method == "POST" && path == "/v1/groups/$groupId/broadcast" -> {
                            val reqBody = requireNotNull(body)
                            broadcastPosts.incrementAndGet()
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("seq", nextSeq.incrementAndGet().toLong())
                                .put("epoch", snap.epoch)
                                .put("kind", reqBody.getString("kind"))
                                .put("message_id", reqBody.getString("message_id"))
                                .put("created_at", Instant.ofEpochMilli(now).toString())
                                .put(
                                    "expires_at",
                                    Instant.ofEpochMilli(now + 7 * 86_400_000L).toString(),
                                )
                                .put("admitted", true)
                        }
                        else -> JSONObject()
                    }
            }
        val coordinator =
            GroupsV2Coordinator(
                account = aliceId,
                api = GroupsAPI(transport, aliceDev),
                store = store,
                membership = membership,
                senderKeys = senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )
        return V2Fixture(
            groupId = groupId,
            aliceId = aliceId,
            snap = snap,
            store = store,
            backend = backend,
            senderKeys = senderKeys,
            coordinator = coordinator,
            broadcastPosts = broadcastPosts,
            now = now,
        )
    }

    @Test
    fun pinnedAtTopAndScrollToTopHandleRepeatedPrependsAndUnpinOnScroll() {
        // 1. Prepend shifts previous top key down to index 1 with offset 0 while not scrolling ->
        // remains pinned and scrolls to 0.
        assertTrue(
            nextPinnedAtTop(
                currentlyPinnedAtTop = true,
                scrolling = false,
                firstVisibleItemIndex = 1,
                firstVisibleItemScrollOffset = 0,
                firstVisibleKey = "direct-peer-1",
                previousTopKey = "direct-peer-1",
            )
        )
        assertTrue(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = "direct-peer-1",
                currentTopKey = "group-rc6b",
                previousTopStillPresent = true,
                pinnedAtTop = true,
                scrollInProgress = false,
                searchActive = false,
            )
        )
        // 2. Repeated prepends (initial summaries -> later syncV2Broadcasts -> live foreground)
        // keep anchoring while pinned.
        assertTrue(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = "group-rc6b",
                currentTopKey = "group-newer-sync",
                previousTopStillPresent = true,
                pinnedAtTop = true,
                scrollInProgress = false,
                searchActive = false,
            )
        )
        // empty -> non-empty has previousTopKey == null -> no redundant scroll.
        assertFalse(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = null,
                currentTopKey = "group-first",
                previousTopStillPresent = false,
                pinnedAtTop = true,
                scrollInProgress = false,
                searchActive = false,
            )
        )
        // 3. Manual drag unpins immediately, and non-zero offset stays unpinned after lift.
        assertFalse(
            nextPinnedAtTop(
                currentlyPinnedAtTop = true,
                scrolling = true,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 12,
                firstVisibleKey = "group-newer-sync",
                previousTopKey = "group-newer-sync",
            )
        )
        assertFalse(
            nextPinnedAtTop(
                currentlyPinnedAtTop = true,
                scrolling = false,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 12,
                firstVisibleKey = "group-newer-sync",
                previousTopKey = "group-newer-sync",
            )
        )
        // 4. Synchronous scrollToItem(k) / performScrollToIndex lands on a different key -> unpins.
        assertFalse(
            nextPinnedAtTop(
                currentlyPinnedAtTop = true,
                scrolling = false,
                firstVisibleItemIndex = 3,
                firstVisibleItemScrollOffset = 0,
                firstVisibleKey = "direct-peer-3",
                previousTopKey = "group-newer-sync",
            )
        )
        // Already unpinned stays unpinned when stopped off-top.
        assertFalse(
            nextPinnedAtTop(
                currentlyPinnedAtTop = false,
                scrolling = false,
                firstVisibleItemIndex = 1,
                firstVisibleItemScrollOffset = 0,
                firstVisibleKey = "group-newer-sync",
                previousTopKey = "group-newer-sync",
            )
        )
        assertFalse(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = "group-newer-sync",
                currentTopKey = "group-live",
                previousTopStillPresent = true,
                pinnedAtTop = false,
                scrollInProgress = false,
                searchActive = false,
            )
        )
        // 5. Returning to (0, 0) re-pins cleanly.
        assertTrue(
            nextPinnedAtTop(
                currentlyPinnedAtTop = false,
                scrolling = false,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                firstVisibleKey = "group-newer-sync",
                previousTopKey = "group-newer-sync",
            )
        )
        // Active drag, active search, unchanged top, or deletion never hijack scroll.
        assertFalse(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = "direct-peer-1",
                currentTopKey = "group-rc6b",
                previousTopStillPresent = true,
                pinnedAtTop = true,
                scrollInProgress = true,
                searchActive = false,
            )
        )
        assertFalse(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = "direct-peer-1",
                currentTopKey = "group-rc6b",
                previousTopStillPresent = true,
                pinnedAtTop = true,
                scrollInProgress = false,
                searchActive = true,
            )
        )
        assertFalse(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = "direct-peer-1",
                currentTopKey = "direct-peer-1",
                previousTopStillPresent = true,
                pinnedAtTop = true,
                scrollInProgress = false,
                searchActive = false,
            )
        )
        assertFalse(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = "direct-peer-1",
                currentTopKey = "group-rc6b",
                previousTopStillPresent = false,
                pinnedAtTop = true,
                scrollInProgress = false,
                searchActive = false,
            )
        )
    }

    @Test
    fun atomicV2FailureHandlerNeverOverwritesAcceptedOrReceivedAndTransitionsQueued() {
        val fx = newV2Fixture()
        val conflict409 = ServiceFailure(status = 409, code = "group_request_conflict")
        val epochChanged = ServiceFailure(status = 409, code = "group_epoch_changed")
        val nonConflictFailure = ServiceFailure(status = 422, code = "media_unavailable")

        // Stale QUEUED snapshot while DB already holds ACCEPTED -> never overwritten on 409 or
        // non-409.
        val acceptedMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = fx.groupId,
                epoch = fx.snap.epoch,
                membershipRevision = 1,
                sender = fx.aliceId,
                text = "Already accepted",
                createdAt = fx.now,
                delivery = GroupDelivery.QUEUED,
            )
        fx.store.saveMessage(acceptedMsg.copy(delivery = GroupDelivery.ACCEPTED, broadcastSeq = 9L))
        val acceptedConflict =
            GroupOutgoingPipeline.recordV2SendFailureInTransaction(
                fx.store,
                acceptedMsg,
                conflict409,
                isConflict = true,
            )
        assertTrue(acceptedConflict.alreadyAccepted)
        assertTrue(acceptedConflict.changed)
        assertEquals(GroupDelivery.ACCEPTED, fx.store.message(fx.groupId, acceptedMsg.id)?.delivery)
        assertEquals(9L, fx.store.message(fx.groupId, acceptedMsg.id)?.broadcastSeq)

        val acceptedNonConflict =
            GroupOutgoingPipeline.recordV2SendFailureInTransaction(
                fx.store,
                acceptedMsg,
                nonConflictFailure,
                isConflict = false,
            )
        assertFalse(acceptedNonConflict.alreadyAccepted)
        assertFalse(acceptedNonConflict.changed)
        assertEquals(GroupDelivery.ACCEPTED, fx.store.message(fx.groupId, acceptedMsg.id)?.delivery)
        assertEquals(9L, fx.store.message(fx.groupId, acceptedMsg.id)?.broadcastSeq)

        // RECEIVED row is also never overwritten on 409 or non-409 failure.
        val receivedMsg = acceptedMsg.copy(id = UUID.randomUUID(), delivery = GroupDelivery.QUEUED)
        fx.store.saveMessage(
            receivedMsg.copy(delivery = GroupDelivery.RECEIVED, broadcastSeq = 10L)
        )
        val receivedConflict =
            GroupOutgoingPipeline.recordV2SendFailureInTransaction(
                fx.store,
                receivedMsg,
                conflict409,
                isConflict = true,
            )
        assertTrue(receivedConflict.alreadyAccepted)
        assertTrue(receivedConflict.changed)
        assertEquals(GroupDelivery.RECEIVED, fx.store.message(fx.groupId, receivedMsg.id)?.delivery)
        assertEquals(10L, fx.store.message(fx.groupId, receivedMsg.id)?.broadcastSeq)

        val receivedNonConflict =
            GroupOutgoingPipeline.recordV2SendFailureInTransaction(
                fx.store,
                receivedMsg,
                nonConflictFailure,
                isConflict = false,
            )
        assertFalse(receivedNonConflict.alreadyAccepted)
        assertFalse(receivedNonConflict.changed)
        assertEquals(GroupDelivery.RECEIVED, fx.store.message(fx.groupId, receivedMsg.id)?.delivery)

        // Still-QUEUED row transitions cleanly to FAILED / MEMBERSHIP_CHANGED.
        val queuedConflict =
            acceptedMsg.copy(id = UUID.randomUUID(), delivery = GroupDelivery.QUEUED)
        fx.store.saveMessage(queuedConflict)
        val queuedConflictOutcome =
            GroupOutgoingPipeline.recordV2SendFailureInTransaction(
                fx.store,
                queuedConflict,
                conflict409,
                isConflict = true,
            )
        assertFalse(queuedConflictOutcome.alreadyAccepted)
        assertTrue(queuedConflictOutcome.changed)
        assertEquals(
            GroupDelivery.FAILED,
            fx.store.message(fx.groupId, queuedConflict.id)?.delivery,
        )

        val queuedEpoch = acceptedMsg.copy(id = UUID.randomUUID(), delivery = GroupDelivery.QUEUED)
        fx.store.saveMessage(queuedEpoch)
        val queuedEpochOutcome =
            GroupOutgoingPipeline.recordV2SendFailureInTransaction(
                fx.store,
                queuedEpoch,
                epochChanged,
                isConflict = false,
            )
        assertFalse(queuedEpochOutcome.alreadyAccepted)
        assertTrue(queuedEpochOutcome.changed)
        assertEquals(
            GroupDelivery.MEMBERSHIP_CHANGED,
            fx.store.message(fx.groupId, queuedEpoch.id)?.delivery,
        )
    }

    @Test
    fun deliverQueuedMessageSkipsAcceptedDeletedAndTerminalRowsWithoutPostOrRatchetStep() =
        runBlocking {
            val fx = newV2Fixture()

            // Stale QUEUED snapshot whose persisted row is already ACCEPTED -> strict no-op.
            val acceptedId = UUID.randomUUID()
            val staleQueued =
                GroupMessage(
                    id = acceptedId,
                    group = fx.groupId,
                    epoch = fx.snap.epoch,
                    membershipRevision = 1,
                    sender = fx.aliceId,
                    text = "Already admitted",
                    createdAt = fx.now,
                    delivery = GroupDelivery.QUEUED,
                )
            fx.store.saveMessage(
                staleQueued.copy(delivery = GroupDelivery.ACCEPTED, broadcastSeq = 7L)
            )
            val acceptedResult =
                GroupOutgoingPipeline.deliverQueuedMessageIfPending(
                    store = fx.store,
                    ioDispatcher = Dispatchers.Unconfined,
                    isClosed = { false },
                    message = staleQueued,
                ) { persisted ->
                    fx.coordinator.sendBroadcastMessage(fx.snap, persisted, nowMs = fx.now)
                    true
                }
            assertTrue(acceptedResult)
            assertEquals(0, fx.broadcastPosts.get())
            assertEquals(0, fx.backend.encryptCalls.get())
            assertNull(fx.senderKeys.meta(fx.groupId))

            // Deleted row (null in store) and terminal states -> strict no-op.
            val deletedQueued = staleQueued.copy(id = UUID.randomUUID())
            assertTrue(
                GroupOutgoingPipeline.deliverQueuedMessageIfPending(
                    store = fx.store,
                    ioDispatcher = Dispatchers.Unconfined,
                    isClosed = { false },
                    message = deletedQueued,
                ) { persisted ->
                    fx.coordinator.sendBroadcastMessage(fx.snap, persisted, nowMs = fx.now)
                    true
                }
            )
            for (terminal in
                listOf(
                    GroupDelivery.EXPIRED,
                    GroupDelivery.MEMBERSHIP_CHANGED,
                    GroupDelivery.IDENTITY_CHANGED,
                )) {
                val msg = staleQueued.copy(id = UUID.randomUUID())
                fx.store.saveMessage(msg.copy(delivery = terminal))
                assertTrue(
                    GroupOutgoingPipeline.deliverQueuedMessageIfPending(
                        store = fx.store,
                        ioDispatcher = Dispatchers.Unconfined,
                        isClosed = { false },
                        message = msg,
                    ) { persisted ->
                        fx.coordinator.sendBroadcastMessage(fx.snap, persisted, nowMs = fx.now)
                        true
                    }
                )
            }
            assertEquals(0, fx.broadcastPosts.get())
            assertEquals(0, fx.backend.encryptCalls.get())
            assertNull(fx.senderKeys.meta(fx.groupId))

            // Positive controls: QUEUED and FAILED rows DO deliver through sendBroadcastMessage.
            val queuedMsg = staleQueued.copy(id = UUID.randomUUID())
            fx.store.saveMessage(queuedMsg)
            assertTrue(
                GroupOutgoingPipeline.deliverQueuedMessageIfPending(
                    store = fx.store,
                    ioDispatcher = Dispatchers.Unconfined,
                    isClosed = { false },
                    message = queuedMsg,
                ) { persisted ->
                    assertEquals(GroupDelivery.QUEUED, persisted.delivery)
                    fx.coordinator.sendBroadcastMessage(fx.snap, persisted, nowMs = fx.now)
                    true
                }
            )
            val failedMsg =
                staleQueued.copy(id = UUID.randomUUID(), delivery = GroupDelivery.FAILED)
            fx.store.saveMessage(failedMsg)
            assertTrue(
                GroupOutgoingPipeline.deliverQueuedMessageIfPending(
                    store = fx.store,
                    ioDispatcher = Dispatchers.Unconfined,
                    isClosed = { false },
                    message = failedMsg.copy(delivery = GroupDelivery.QUEUED),
                ) { persisted ->
                    assertEquals(GroupDelivery.FAILED, persisted.delivery)
                    fx.coordinator.sendBroadcastMessage(fx.snap, persisted, nowMs = fx.now + 10L)
                    true
                }
            )
            assertEquals(2, fx.broadcastPosts.get())
            assertEquals(2, fx.backend.encryptCalls.get())
            assertEquals(2, fx.senderKeys.meta(fx.groupId)?.messagesSent)
            assertEquals(
                GroupDelivery.ACCEPTED,
                fx.store.message(fx.groupId, queuedMsg.id)?.delivery,
            )
            assertEquals(
                GroupDelivery.ACCEPTED,
                fx.store.message(fx.groupId, failedMsg.id)?.delivery,
            )
        }

    @Test
    fun compactNewChatFabPolicyCollapsesShortLandscapeAndKeepsExtendedPortrait() {
        assertEquals(500, COMPACT_NEW_CHAT_FAB_HEIGHT_DP)
        assertTrue(shouldUseCompactNewChatFab(412))
        assertTrue(shouldUseCompactNewChatFab(499))
        assertFalse(shouldUseCompactNewChatFab(500))
        assertFalse(shouldUseCompactNewChatFab(640))
        assertFalse(shouldUseCompactNewChatFab(915))
    }
}
