package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.SealedPeerDrainResult
import co.fallsoft.vipi.chat.SealedReceiptOutbox
import co.fallsoft.vipi.chat.SealedReceiptSendResult
import co.fallsoft.vipi.chat.formatGroupInviterLabel
import co.fallsoft.vipi.chat.shouldShowHomeGroupInvitations
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.notifications.NotificationTaxonomy
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.notifications.VipiPushKind
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FixInvitesAndSignalReceiptsUnitTest {
    private class MemoryVault(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val data = mutableMapOf<Pair<String, String>, ByteArray>()

        override fun get(kind: String, id: String): ByteArray? = data[kind to id]?.copyOf()

        override fun put(kind: String, id: String, value: ByteArray) {
            data[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            data.remove(kind to id)
        }

        override fun ids(kind: String): List<String> =
            data.keys.filter { it.first == kind }.map { it.second }.sorted()

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> =
            ids(kind)
                .filter { it.startsWith(prefix) && (before == null || it < before) }
                .take(limit)

        override fun <T> transaction(block: () -> T): T = block()
    }

    @Test
    fun sealedReceiptValidationSupportsMultiIdAndLegacyTargetId() {
        val sender = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val recipient = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val id1 = UUID.fromString("aaaaaaaa-1111-4111-8111-111111111111")
        val id2 = UUID.fromString("bbbbbbbb-2222-4222-8222-222222222222")

        val multiPayload =
            JSONObject()
                .put("version", 1)
                .put("kind", "receipt")
                .put("sender", sender.toString())
                .put("recipient", recipient.toString())
                .put("receipt_type", "delivery")
                .put("target_id", id1.toString())
                .put("message_ids", JSONArray(listOf(id1.toString(), id2.toString())))
                .put("createdAt", 1_765_670_400_000L)
        val (multiState, multiIds) =
            MessagingCore.validateSealedReceipt(multiPayload, sender, recipient)
        assertEquals("delivered", multiState)
        assertEquals(listOf(id1, id2), multiIds)

        // Legacy peer omitting message_ids, sending only target_id.
        val legacyPayload =
            JSONObject()
                .put("version", 1)
                .put("kind", "receipt")
                .put("sender", sender.toString())
                .put("recipient", recipient.toString())
                .put("receipt_type", "delivery")
                .put("target_id", id1.toString())
                .put("createdAt", 1_765_670_400_000L)
        val (legacyState, legacyIds) =
            MessagingCore.validateSealedReceipt(legacyPayload, sender, recipient)
        assertEquals("delivered", legacyState)
        assertEquals(listOf(id1), legacyIds)

        // Uppercase legacy target_id must still be rejected.
        val badLegacy =
            JSONObject()
                .put("version", 1)
                .put("kind", "receipt")
                .put("sender", sender.toString())
                .put("recipient", recipient.toString())
                .put("receipt_type", "delivery")
                .put("target_id", id1.toString().uppercase())
                .put("createdAt", 1_765_670_400_000L)
        assertThrows(IllegalArgumentException::class.java) {
            MessagingCore.validateSealedReceipt(badLegacy, sender, recipient)
        }
    }

    @Test
    fun batchAckChunksAt64AndFallsBackToSingleOn404AndPropagatesTransientFailure() = runBlocking {
        val ids = (1..70).map { UUID.randomUUID() }
        val batchSizes = mutableListOf<Int>()
        val accepted = mutableListOf<UUID>()

        val ok =
            SealedReceiptOutbox.acknowledgeBatchIds(
                pendingIds = ids,
                postBatch = { body ->
                    val arr = body.getJSONArray("message_ids")
                    batchSizes += arr.length()
                    JSONObject().put("acknowledged_ids", arr)
                },
                postSingle = { error("single fallback must not run when batch succeeds") },
                onAccepted = { accepted += it },
            )
        assertTrue(ok)
        assertEquals(listOf(64, 6), batchSizes)
        assertEquals(ids, accepted)

        // 404 fallback to single POST /v1/messages/{id}/receipt.
        val fallbackIds = listOf(UUID.randomUUID(), UUID.randomUUID())
        val singleCalls = mutableListOf<UUID>()
        val fallbackAccepted = mutableListOf<UUID>()
        val fallbackOk =
            SealedReceiptOutbox.acknowledgeBatchIds(
                pendingIds = fallbackIds,
                postBatch = { throw ServiceFailure(404, "not_found") },
                postSingle = { id ->
                    singleCalls += id
                    JSONObject().put("state", "delivered")
                },
                onAccepted = { fallbackAccepted += it },
            )
        assertTrue(fallbackOk)
        assertEquals(fallbackIds, singleCalls)
        assertEquals(fallbackIds, fallbackAccepted)

        // Transient 503 returns false so caller retries durably.
        val transientAccepted = mutableListOf<UUID>()
        val transientOk =
            SealedReceiptOutbox.acknowledgeBatchIds(
                pendingIds = fallbackIds,
                postBatch = { throw ServiceFailure(503, "unavailable") },
                postSingle = { error("single fallback must not run on 503") },
                onAccepted = { transientAccepted += it },
            )
        assertFalse(transientOk)
        assertTrue(transientAccepted.isEmpty())
    }

    @Test
    fun drainPeerDeliveryReceiptsWithOutcomePropagatesTransientAndRateLimitErrors() = runBlocking {
        val vault = MemoryVault()
        val peer = UUID.randomUUID()
        val ids = listOf(UUID.randomUUID(), UUID.randomUUID())

        val transientResult =
            SealedReceiptOutbox.drainPeerDeliveryReceiptsWithOutcome(
                vault = vault,
                peer = peer,
                ids = ids,
                isPeerBlockedOrNeedsRecovery = { false },
                sendAttempt = { _, _ -> SealedReceiptSendResult.TRANSIENT_FAILED },
                removePendingIds = {},
            )
        assertEquals(
            SealedPeerDrainResult(completed = false, rateLimited = false),
            transientResult,
        )

        val rateLimitResult =
            SealedReceiptOutbox.drainPeerDeliveryReceiptsWithOutcome(
                vault = vault,
                peer = peer,
                ids = ids,
                isPeerBlockedOrNeedsRecovery = { false },
                sendAttempt = { _, _ -> SealedReceiptSendResult.RATE_LIMITED },
                removePendingIds = {},
            )
        assertEquals(
            SealedPeerDrainResult(completed = false, rateLimited = true),
            rateLimitResult,
        )

        val sentResult =
            SealedReceiptOutbox.drainPeerDeliveryReceiptsWithOutcome(
                vault = vault,
                peer = peer,
                ids = ids,
                isPeerBlockedOrNeedsRecovery = { false },
                sendAttempt = { batch, ack ->
                    ack(batch)
                    SealedReceiptSendResult.SENT
                },
                removePendingIds = {},
            )
        assertEquals(SealedPeerDrainResult(completed = true, rateLimited = false), sentResult)
    }

    @Test
    fun typedNotificationTaxonomyCoversAllNineKindsWithoutGenericFallback() {
        val expectedKinds =
            setOf(
                "dm_message",
                "group_message",
                "group_invite",
                "group_membership",
                "message_request",
                "incoming_call",
                "missed_call",
                "callback_request",
                "broadcast_moment",
            )
        assertEquals(expectedKinds, VipiPushKind.entries.map { it.wire }.toSet())
        for (kind in VipiPushKind.entries) {
            assertTrue(
                "shouldHandlePushData must accept ${kind.wire}",
                VipiMessagingService.shouldHandlePushData(mapOf("kind" to kind.wire)),
            )
            assertTrue(
                NotificationTaxonomy.channelForKind(kind) in NotificationTaxonomy.ALL_CHANNEL_IDS
            )
            assertNotEquals(
                "Kind ${kind.wire} must NEVER use generic notification_new_message_body",
                R.string.notification_new_message_body,
                NotificationTaxonomy.fallbackStringResForKind(kind),
            )
        }
        assertNotEquals(
            R.string.notification_new_message_body,
            NotificationTaxonomy.fallbackStringResForKind(null),
        )
        assertEquals(
            NotificationTaxonomy.CHANNEL_GROUP_INVITES,
            NotificationTaxonomy.channelForKind(VipiPushKind.GROUP_INVITE),
        )
        assertEquals(
            NotificationTaxonomy.CHANNEL_MESSAGE_REQUESTS,
            NotificationTaxonomy.channelForKind(VipiPushKind.MESSAGE_REQUEST),
        )
        assertEquals(
            NotificationTaxonomy.CHANNEL_BROADCASTS,
            NotificationTaxonomy.channelForKind(VipiPushKind.BROADCAST_MOMENT),
        )
        assertEquals(VipiPushKind.DM_MESSAGE, VipiPushKind.parse("inbox_changed"))
        assertFalse(VipiPushKind.isHandledWireKind("inbox_changed"))
        assertFalse(VipiMessagingService.shouldHandlePushData(mapOf("kind" to "unknown_kind")))

        // Two-field permanent backend wire shape: kind="inbox_changed" + push_kind="<resolved>".
        for (kind in VipiPushKind.entries) {
            val twoField = mapOf("kind" to "inbox_changed", "push_kind" to kind.wire)
            assertEquals(kind, VipiPushKind.parseFromPushData(twoField))
            assertTrue(
                "shouldHandlePushData must accept two-field push_kind=${kind.wire}",
                VipiMessagingService.shouldHandlePushData(twoField),
            )
            assertEquals(kind, VipiPushKind.parseFromPushData(mapOf("kind" to kind.wire)))
        }
        assertEquals(
            VipiPushKind.DM_MESSAGE,
            VipiPushKind.parseFromPushData(
                mapOf("kind" to "inbox_changed", "push_kind" to "dm_message")
            ),
        )
        assertEquals(
            VipiPushKind.GROUP_INVITE,
            VipiPushKind.parseFromPushData(
                mapOf("kind" to "inbox_changed", "push_kind" to "group_invite")
            ),
        )
        assertEquals(
            VipiPushKind.INCOMING_CALL,
            VipiPushKind.parseFromPushData(
                mapOf("kind" to "inbox_changed", "push_kind" to "incoming_call")
            ),
        )
        assertEquals(
            VipiPushKind.BROADCAST_MOMENT,
            VipiPushKind.parseFromPushData(
                mapOf("kind" to "inbox_changed", "push_kind" to "broadcast_moment")
            ),
        )
        assertEquals(
            VipiPushKind.GROUP_INVITE,
            VipiPushKind.parseFromPushData(mapOf("kind" to "group_invite", "push_kind" to "   ")),
        )
        assertNull(VipiPushKind.parseFromPushData(mapOf("kind" to "inbox_changed")))
        assertNull(
            VipiPushKind.parseFromPushData(
                mapOf("kind" to "inbox_changed", "push_kind" to "unknown_kind")
            )
        )
        assertNull(VipiPushKind.parseFromPushData(emptyMap()))
    }

    @Test
    fun groupInviteAlertDeduplicationAndHomeSectionGatingAndInviterFormatting() {
        val vault = MemoryVault()
        val inviteId = UUID.randomUUID()
        assertTrue(NotificationTaxonomy.shouldPostGroupInviteAlert(vault, inviteId))
        NotificationTaxonomy.markGroupInviteAlertPosted(vault, inviteId)
        assertFalse(NotificationTaxonomy.shouldPostGroupInviteAlert(vault, inviteId))

        assertTrue(
            shouldShowHomeGroupInvitations(
                hasGroupsSession = true,
                invitationCount = 1,
                searchActive = false,
                isGuest = false,
            )
        )
        assertFalse(shouldShowHomeGroupInvitations(false, 1, false, false))
        assertFalse(shouldShowHomeGroupInvitations(true, 0, false, false))
        assertFalse(shouldShowHomeGroupInvitations(true, 1, true, false))
        assertFalse(shouldShowHomeGroupInvitations(true, 1, false, true))

        val alice = ChatProfile(UUID.randomUUID(), "alice", "Alice Chen")
        val handleOnly = ChatProfile(UUID.randomUUID(), "bob", "   ")
        val nameOnly = ChatProfile(UUID.randomUUID(), "", "Maya")
        assertEquals("Alice Chen (@alice)", formatGroupInviterLabel(alice))
        assertEquals("@bob", formatGroupInviterLabel(handleOnly))
        assertEquals("Maya", formatGroupInviterLabel(nameOnly))
        assertNull(formatGroupInviterLabel(null))
    }

    @Test
    fun foregroundInboxEventsSendsDeliveryStreamHeaderAndParsesHelloInviteAndDeliveryStatus() =
        runBlocking {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val seenHeader = CompletableDeferred<String?>()
            val helloRev = CompletableDeferred<Long?>()
            val inviteRev = CompletableDeferred<Long>()
            val statusEvent = CompletableDeferred<Triple<UUID, String, Long?>>()
            val capturedListener = CopyOnWriteArrayList<WebSocketListener>()
            val msgId = UUID.randomUUID()

            val fakeSocket =
                object : WebSocket {
                    override fun request() = throw UnsupportedOperationException()

                    override fun queueSize() = 0L

                    override fun send(text: String) = false

                    override fun send(bytes: okio.ByteString) = false

                    override fun close(code: Int, reason: String?) = true

                    override fun cancel() {}
                }
            val events =
                ForegroundInboxEvents(
                    scope = scope,
                    accessToken = { "tok" },
                    device = {
                        co.fallsoft.vipi.transport.DeviceCredential(UUID.randomUUID(), "secret")
                    },
                    synchronize = {},
                    sockets =
                        WebSocket.Factory { req, listener ->
                            seenHeader.complete(req.header("X-Vipi-Delivery-Stream"))
                            capturedListener.add(listener)
                            listener.onOpen(
                                fakeSocket,
                                Response.Builder()
                                    .request(req)
                                    .protocol(okhttp3.Protocol.HTTP_1_1)
                                    .code(101)
                                    .message("Switching Protocols")
                                    .build(),
                            )
                            listener.onMessage(
                                fakeSocket,
                                JSONObject()
                                    .put("event", "delivery_ready")
                                    .put("version", 1)
                                    .put("invitations_revision", 4)
                                    .toString(),
                            )
                            listener.onMessage(
                                fakeSocket,
                                JSONObject()
                                    .put("event", "group_invitations_changed")
                                    .put("invitations_revision", 5)
                                    .toString(),
                            )
                            listener.onMessage(
                                fakeSocket,
                                JSONObject()
                                    .put("event", "delivery_status")
                                    .put("message_id", msgId.toString())
                                    .put("state", "delivered")
                                    .put("accepted_at_ms", 12345L)
                                    .toString(),
                            )
                            fakeSocket
                        },
                    assertMainThread = {},
                    onHello = { helloRev.complete(it) },
                    onGroupInvitationsChanged = { inviteRev.complete(it) },
                    onDeliveryStatus = { id, state, ts ->
                        statusEvent.complete(Triple(id, state, ts))
                    },
                )
            try {
                events.start()
                withTimeout(2_000L) {
                    assertEquals("1", seenHeader.await())
                    assertEquals(4L, helloRev.await())
                    assertEquals(5L, inviteRev.await())
                    assertEquals(Triple(msgId, "delivered", 12345L), statusEvent.await())
                }
            } finally {
                events.stop()
                scope.cancel()
            }
        }

    @Test
    fun chatSynchronizerFlushesSealedDeliveryReceiptsImmediatelyAfterDrainInboxPages() {
        val source = File("src/main/java/co/fallsoft/vipi/chat/ChatSynchronizer.kt").readText()
        val drainIdx = source.indexOf("var drained = session.drainInboxPages")
        val sealedIdx = source.indexOf("if (!session.sendSealedDeliveryReceipts(activeCore))")
        val resolveIdx = source.indexOf("session.resolveUnknownSenders(")
        val groupIdx = source.indexOf("session.synchronizeGroupsAndReceipts(activeCore,")
        val postDrainAckIdx =
            source.indexOf("if (!session.acknowledgeDirectReceipts(activeCore))", sealedIdx)
        assertTrue("drainInboxPages present", drainIdx > 0)
        assertTrue(
            "sendSealedDeliveryReceipts runs right after drainInboxPages",
            sealedIdx > drainIdx,
        )
        assertTrue("sealed receipts run before resolveUnknownSenders", sealedIdx < resolveIdx)
        assertTrue("sealed receipts run before synchronizeGroupsAndReceipts", sealedIdx < groupIdx)
        assertTrue(
            "sealed receipts run before post-drain acknowledgeDirectReceipts",
            sealedIdx < postDrainAckIdx,
        )
    }
}
