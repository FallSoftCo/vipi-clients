package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ChatThread
import co.fallsoft.vipi.chat.HumanReportStore
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupSafetyFilter
import co.fallsoft.vipi.groups.GroupsStore
import java.util.Base64
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupSafetyTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (error: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw error
            } finally {
                inTx = false
            }
        }

        private fun checkTx() {
            check(inTx) { "Transaction required" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            checkTx()
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> {
            checkTx()
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    private fun saveGroupMessage(vault: VaultStore, message: GroupMessage) {
        vault.transaction {
            vault.put(
                "group-message",
                "${message.group}/${message.id}",
                GroupsStore.bytes(message.json()),
            )
        }
    }

    private fun incomingHeld(groupId: UUID, sender: UUID, recipient: UUID): GroupIncoming {
        val raw =
            JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("sender_id", sender.toString())
                .put("sender_device_id", UUID.randomUUID().toString())
                .put("recipient_device_id", UUID.randomUUID().toString())
                .put("created_at", "2026-12-01T10:00:00.000Z")
                .put("cipher_type", 2)
                .put("ciphertext", Base64.getEncoder().encodeToString(ByteArray(32) { 5 }))
                .put("group_id", groupId.toString())
                .put("group_epoch", 1)
                .put("group_message_id", UUID.randomUUID().toString())
                .put("group_kind", "message")
        return GroupIncoming.parse(raw, recipient)
    }

    @Test
    fun groupMessageReportUsesAuthoritativeStoredTextAndIsIdempotent() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val messageId = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)

        val stored =
            GroupMessage(
                id = messageId,
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = "Original group message text ☕",
                createdAt = 1_700_000_000_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        saveGroupMessage(vault, stored)

        assertNull(HumanReportStore.savedGroupReason(vault, stored))
        val first = HumanReportStore.prepareGroupMessage(vault, peer, stored, "harmful")
        val retry = HumanReportStore.prepareGroupMessage(vault, peer, stored, "harmful")
        assertEquals(first.reportId, retry.reportId)
        assertEquals("harmful", HumanReportStore.savedGroupReason(vault, stored))
        assertEquals(peer.toString(), first.request.getString("reported_user_id"))
        assertEquals(messageId.toString(), first.request.getString("message_id"))
        assertEquals(stored.text, first.request.getString("selected_text"))
        assertEquals("report-v1", first.request.getString("consent_version"))
        assertFalse(retry.isReported)

        // Mismatched reason on retry must be rejected.
        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.prepareGroupMessage(vault, peer, stored, "spam")
        }

        // Completing persists reported state.
        HumanReportStore.complete(vault, first)
        assertTrue(HumanReportStore.prepareGroupMessage(vault, peer, stored, "harmful").isReported)

        // Tampered/translated text must be rejected.
        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.prepareGroupMessage(
                vault,
                peer,
                stored.copy(text = "Translated text"),
                "spam",
            )
        }

        // Own message must be rejected.
        val own =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = account,
                text = "My message",
                createdAt = 1_700_000_001_000L,
                delivery = GroupDelivery.ACCEPTED,
            )
        saveGroupMessage(vault, own)
        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.prepareGroupMessage(vault, account, own, "spam")
        }

        // Withheld message must be rejected.
        val withheld =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = "Held message",
                createdAt = 1_700_000_002_000L,
                delivery = GroupDelivery.WITHHELD,
            )
        saveGroupMessage(vault, withheld)
        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.prepareGroupMessage(vault, peer, withheld, "spam")
        }

        // Reaction event must be rejected.
        val reaction =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = ChatFeatures.EVENT_BODY,
                createdAt = 1_700_000_003_000L,
                delivery = GroupDelivery.RECEIVED,
                features =
                    ChatFeatures(
                        reaction =
                            MessageReaction(
                                message = messageId,
                                sender = peer,
                                sequence = 1,
                                emoji = "👍",
                            )
                    ),
            )
        saveGroupMessage(vault, reaction)
        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.prepareGroupMessage(vault, peer, reaction, "spam")
        }
    }

    @Test
    fun personReportUsesNullMessageFieldsAndRejectsSelfReport() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)

        val first = HumanReportStore.preparePerson(vault, peer, "harassment")
        val retry = HumanReportStore.preparePerson(vault, peer, "harassment")
        assertEquals(first.reportId, retry.reportId)
        assertEquals(peer.toString(), first.request.getString("reported_user_id"))
        assertTrue(first.request.isNull("message_id"))
        assertTrue(first.request.isNull("selected_text"))
        assertEquals("report-v1", first.request.getString("consent_version"))

        HumanReportStore.complete(vault, first)
        assertTrue(HumanReportStore.preparePerson(vault, peer, "harassment").isReported)

        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.preparePerson(vault, account, "other")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.preparePerson(vault, peer, "invalid-reason")
        }
    }

    @Test
    fun directMessageReportPreservesAuthoritativeOriginalCheck() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)
        val original = "Direct original text"
        vault.transaction {
            vault.put(
                "incoming",
                msgId.toString(),
                StoredChat(
                        ChatEnvelope(msgId, peer, account, 1_700_000_000_000L, 2, ByteArray(16)),
                        original,
                        "delivered",
                    )
                    .encode(),
            )
        }
        val item = ChatItem(msgId, peer, original, 1_700_000_000_000L, false, "delivered", "")
        val saved = HumanReportStore.prepareDirectMessage(vault, item, "spam")
        assertEquals(msgId.toString(), saved.key)
        assertEquals(original, saved.request.getString("selected_text"))
        assertEquals("spam", HumanReportStore.savedDirectReason(vault, item))
        assertThrows(IllegalArgumentException::class.java) {
            HumanReportStore.prepareDirectMessage(vault, item.copy(text = "Modified"), "spam")
        }
    }

    @Test
    fun groupSafetyFilterHidesBlockedMessagesHeldEnvelopesAndBlocksAutoplay() {
        val account = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val otherGroupId = UUID.randomUUID()
        val friendly = UUID.randomUUID()
        val blocked = UUID.randomUUID()
        val blockedPeers = setOf(blocked)

        val ownMsg =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                account,
                "Hello everyone",
                1000L,
                GroupDelivery.ACCEPTED,
            )
        val friendlyMsg =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                friendly,
                "Hi back!",
                1001L,
                GroupDelivery.RECEIVED,
            )
        val blockedMsg =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                blocked,
                "Blocked spam",
                1002L,
                GroupDelivery.RECEIVED,
            )
        val withheldMsg =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                friendly,
                "Held",
                1003L,
                GroupDelivery.WITHHELD,
            )
        val blankMsg =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                friendly,
                "   ",
                1004L,
                GroupDelivery.RECEIVED,
            )

        val all = listOf(ownMsg, friendlyMsg, blockedMsg, withheldMsg, blankMsg)
        val visible = GroupSafetyFilter.visibleMessages(all, blockedPeers)
        assertEquals(listOf(ownMsg, friendlyMsg, withheldMsg, blankMsg), visible)

        val reportable = GroupSafetyFilter.reportableMessages(all, account, blockedPeers)
        assertEquals(listOf(friendlyMsg), reportable)

        val heldFriendly = incomingHeld(groupId, friendly, account)
        val heldBlocked = incomingHeld(groupId, blocked, account)
        val visibleHeld =
            GroupSafetyFilter.visibleHeldMessages(listOf(heldFriendly, heldBlocked), blockedPeers)
        assertEquals(listOf(heldFriendly), visibleHeld)

        assertTrue(GroupSafetyFilter.shouldAutoplay(friendlyMsg, groupId, blockedPeers))
        assertFalse(GroupSafetyFilter.shouldAutoplay(blockedMsg, groupId, blockedPeers))
        assertFalse(GroupSafetyFilter.shouldAutoplay(friendlyMsg, otherGroupId, blockedPeers))
    }

    @Test
    fun blockedPeopleSortingAndUnblockRecoverabilityForNonAcceptedPeer() {
        val peerZ = UUID.fromString("00000000-0000-0000-0000-000000000001")
        val peerA = UUID.fromString("00000000-0000-0000-0000-000000000002")
        val peerSame1 = UUID.fromString("00000000-0000-0000-0000-000000000003")
        val peerSame2 = UUID.fromString("00000000-0000-0000-0000-000000000004")

        val names =
            mapOf(
                peerZ to "Zuri",
                peerA to "amina",
                peerSame1 to "Blocked person",
                peerSame2 to "Blocked person",
            )
        val sorted =
            HumanReportStore.sortBlockedPeers(setOf(peerZ, peerSame2, peerA, peerSame1)) {
                names.getValue(it)
            }
        assertEquals(listOf(peerA, peerSame1, peerSame2, peerZ), sorted)

        // Verify a non-accepted blocked peer is absent from inbox & message requests until
        // unblocked.
        val stranger = UUID.randomUUID()
        val latest =
            ChatItem(
                id = UUID.randomUUID(),
                peer = stranger,
                text = "hi",
                createdAt = 1000L,
                outgoing = false,
                state = "delivered",
                cursor = "c1",
            )
        val thread = ChatThread(peer = stranger, latest = latest, unread = 1)
        val (acceptedWhileBlocked, requestsWhileBlocked) =
            MessageRequests.partitionThreads(
                threads = listOf(thread),
                blockedPeers = setOf(stranger),
                acceptedPeers = emptySet(),
                pendingRequestPeers = emptySet(),
            )
        assertTrue(acceptedWhileBlocked.isEmpty())
        assertTrue(requestsWhileBlocked.isEmpty())

        // After unblocking from Settings, stranger is no longer in blockedPeers and becomes
        // reachable again.
        val unblockedPeers = setOf(stranger) - stranger
        assertFalse(stranger in unblockedPeers)
        val (_, requestsAfterUnblock) =
            MessageRequests.partitionThreads(
                threads = listOf(thread),
                blockedPeers = unblockedPeers,
                acceptedPeers = emptySet(),
                pendingRequestPeers = setOf(stranger),
            )
        assertEquals(listOf(thread), requestsAfterUnblock)
    }
}
