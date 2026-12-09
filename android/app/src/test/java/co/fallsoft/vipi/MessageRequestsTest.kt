package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatThread
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.VoiceDrafts
import java.util.Locale
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageRequestsTest {
    /**
     * In-memory atomic VaultStore matching MessageVault's exact transaction/keyset semantics for
     * deterministic JVM unit testing without AndroidKeyStore or SQLite JNI.
     */
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested message transaction" }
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
            check(inTx) { "Message records require an atomic transaction" }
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
            require(limit in 1..100)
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

    private fun seedIncoming(
        vault: VaultStore,
        peer: UUID,
        text: String,
        createdAt: Long = 1_700_000_000_000L,
        unread: Int = 1,
        consent: String? = "consent-token-1",
        attachments: List<AttachmentManifest> = emptyList(),
    ): UUID {
        val msgId = UUID.randomUUID()
        val envelope = ChatEnvelope(msgId, peer, vault.account, createdAt, 3, ByteArray(48) { 7 })
        val stored =
            StoredChat(envelope, text, "delivered", seen = false, attachments = attachments)
        val cursor = "$peer/" + String.format(Locale.ROOT, "%019d", createdAt) + "/$msgId"
        vault.transaction {
            vault.put("incoming", msgId.toString(), stored.encode())
            vault.put("receipt", msgId.toString(), byteArrayOf(1))
            vault.put(
                "sealed-delivery-receipt",
                msgId.toString(),
                peer.toString().toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "incoming-route",
                msgId.toString(),
                UUID.randomUUID().toString().toByteArray(),
            )
            vault.put(
                "history",
                cursor,
                JSONObject()
                    .put("kind", "incoming")
                    .put("id", msgId.toString())
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            val summary =
                JSONObject()
                    .put("peer", peer.toString())
                    .put("latest", cursor)
                    .put("unread", unread)
                    .put("notificationMessage", msgId.toString())
                    .put("notificationDeliveryTracked", true)
            if (consent != null) summary.put("notificationConsent", consent)
            vault.put("thread", peer.toString(), summary.toString().toByteArray(Charsets.UTF_8))
        }
        return msgId
    }

    private fun seedOutgoing(
        vault: VaultStore,
        peer: UUID,
        text: String,
        createdAt: Long = 1_700_000_001_000L,
        markAccepted: Boolean = false,
        asDraft: Boolean = false,
        attachments: List<AttachmentManifest> = emptyList(),
    ): UUID {
        val msgId = UUID.randomUUID()
        val cursor = "$peer/" + String.format(Locale.ROOT, "%019d", createdAt) + "/$msgId"
        vault.transaction {
            if (asDraft) {
                val draft = DraftChat(msgId, peer, text, createdAt, attachments = attachments)
                vault.put("draft", msgId.toString(), draft.encode())
            } else {
                val envelope =
                    ChatEnvelope(msgId, vault.account, peer, createdAt, 3, ByteArray(48) { 9 })
                val stored = StoredChat(envelope, text, "delivered", attachments = attachments)
                vault.put("outgoing", msgId.toString(), stored.encode())
                vault.put("pending", msgId.toString(), byteArrayOf(1))
            }
            val kind = if (asDraft) "draft" else "outgoing"
            vault.put(
                "history",
                cursor,
                JSONObject()
                    .put("kind", kind)
                    .put("id", msgId.toString())
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            val summary =
                JSONObject().put("peer", peer.toString()).put("latest", cursor).put("unread", 0)
            vault.put("thread", peer.toString(), summary.toString().toByteArray(Charsets.UTF_8))
            if (markAccepted) MessageRequests.markAcceptedInTransaction(vault, peer)
        }
        return msgId
    }

    private fun threadFor(
        peer: UUID,
        latestText: String = "Hi",
        outgoing: Boolean = false,
    ): ChatThread =
        ChatThread(
            peer = peer,
            latest =
                ChatItem(
                    id = UUID.randomUUID(),
                    peer = peer,
                    text = latestText,
                    createdAt = 1_700_000_000_000L,
                    outgoing = outgoing,
                    state = "delivered",
                    cursor = "$peer/0000001700000000000/1",
                ),
            unread = if (outgoing) 0 else 1,
        )

    private fun fakeAttachment(kind: AttachmentKind = AttachmentKind.PHOTO): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = kind,
            key = ByteArray(32) { 3 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 1024,
                    ciphertextBytes = 1052,
                    ciphertextSHA256 = "a".repeat(64),
                ),
            thumbnail =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "thumbnail",
                    plaintextBytes = 256,
                    ciphertextBytes = 284,
                    ciphertextSHA256 = "b".repeat(64),
                ),
            filename = "photo.jpg",
            contentType = "image/jpeg",
            width = 800,
            height = 600,
            durationMillis = null,
        )

    @Test
    fun unknownIncomingSenderLandsInPendingMessageRequestsNotMainInbox() {
        val vault = InMemoryVaultStore()
        val stranger = UUID.randomUUID()
        val friend = UUID.randomUUID()

        seedIncoming(vault, stranger, "Hey, do you want to buy crypto?")
        seedIncoming(vault, friend, "See you for coffee!")
        MessageRequests.accept(vault, friend)

        assertTrue(MessageRequests.isMessageRequest(vault, stranger))
        assertFalse(MessageRequests.isMessageRequest(vault, friend))
        assertFalse(MessageRequests.isMessageRequest(vault, vault.account))

        val threads = listOf(threadFor(stranger), threadFor(friend))
        val (acceptedSet, pendingSet) =
            vault.transaction {
                MessageRequests.classifyPeersInTransaction(vault, threads, emptySet())
            }
        assertTrue(friend in acceptedSet)
        assertTrue(stranger in pendingSet)

        val (acceptedThreads, requestThreads) =
            MessageRequests.partitionThreads(threads, emptySet(), pendingSet)
        assertEquals(listOf(friend), acceptedThreads.map { it.peer })
        assertEquals(listOf(stranger), requestThreads.map { it.peer })
    }

    @Test
    fun existingOutgoingInvitedAndLookedUpPeersAreAutoTrustedUpgradeSafe() {
        val vault = InMemoryVaultStore()
        val legacyTwoWay = UUID.randomUUID()
        val legacyDraftOnly = UUID.randomUUID()
        val invitedFriend = UUID.randomUUID()
        val lookedUpFriend = UUID.randomUUID()
        val restoredTwoWay = UUID.randomUUID()
        val unknownPeerWithNoMessages = UUID.randomUUID()

        // 1. Existing two-way conversation upgraded without an explicit accepted-peer marker.
        seedIncoming(vault, legacyTwoWay, "Hey!", createdAt = 1_700_000_000_000L)
        seedOutgoing(
            vault,
            legacyTwoWay,
            "Hi back!",
            createdAt = 1_700_000_001_000L,
            markAccepted = false,
        )

        // 2. Queued outgoing draft without accepted-peer marker.
        seedOutgoing(vault, legacyDraftOnly, "Hello!", markAccepted = false, asDraft = true)

        // 3. Invited thread (claimed invite link).
        vault.transaction { vault.put("invited-thread", invitedFriend.toString(), byteArrayOf(1)) }
        seedIncoming(vault, invitedFriend, "Glad you joined!")

        // 4. Looked up via NewChatView (lookupPerson marks accepted-peer).
        vault.transaction { MessageRequests.markAcceptedInTransaction(vault, lookedUpFriend) }
        seedIncoming(vault, lookedUpFriend, "Hi, thanks for adding me!")

        // 5. Restored backup with an outgoing imported message.
        val importedId = UUID.randomUUID()
        val importedCursor = "$restoredTwoWay/0000001700000000000/$importedId"
        vault.transaction {
            vault.put(
                "imported",
                importedId.toString(),
                JSONObject()
                    .put("id", importedId.toString())
                    .put("peer", restoredTwoWay.toString())
                    .put("outgoing", true)
                    .put("sent_at_ms", 1_700_000_000_000L)
                    .put("text", "Old reply")
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "history",
                importedCursor,
                JSONObject()
                    .put("kind", "imported")
                    .put("id", importedId.toString())
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
        }

        assertFalse(MessageRequests.isMessageRequest(vault, legacyTwoWay))
        assertFalse(MessageRequests.isMessageRequest(vault, legacyDraftOnly))
        assertFalse(MessageRequests.isMessageRequest(vault, invitedFriend))
        assertFalse(MessageRequests.isMessageRequest(vault, lookedUpFriend))
        assertFalse(MessageRequests.isMessageRequest(vault, restoredTwoWay))
        assertFalse(MessageRequests.isMessageRequest(vault, unknownPeerWithNoMessages))

        val threads =
            listOf(
                threadFor(legacyTwoWay),
                threadFor(legacyDraftOnly, outgoing = true),
                threadFor(invitedFriend),
                threadFor(lookedUpFriend),
                threadFor(restoredTwoWay),
            )
        val (_, pending) =
            vault.transaction {
                MessageRequests.classifyPeersInTransaction(vault, threads, emptySet())
            }
        assertTrue(pending.isEmpty())
    }

    @Test
    fun messageRequestSuppressesActivityEligibilityAndNotificationPreviewText() {
        val vault = InMemoryVaultStore()
        val stranger = UUID.randomUUID()
        val consent = "consent-xyz"
        vault.transaction {
            vault.put("local", "notification-previews", consent.toByteArray(Charsets.UTF_8))
        }
        val msgId =
            seedIncoming(
                vault,
                stranger,
                "Sensitive unsolicited text from stranger",
                unread = 1,
                consent = consent,
            )

        // Activity eligibility MUST be false while unaccepted (no read receipts, no typing).
        assertFalse(
            MessageRequests.isActivityEligible(
                vault = vault,
                peer = stranger,
                ready = true,
                closed = false,
                needsReauthentication = false,
                blockedPeers = emptySet(),
                peersNeedingRecovery = emptySet(),
            )
        )

        // Notification delivery MUST suppress stranger preview text even when previews are ON!
        val pendingDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = stranger,
                notificationPreviews = true,
                protectedStorageAvailable = true,
                sanitizePreview = { it.trim() },
            )
        }
        assertNotNull(pendingDelivery)
        assertEquals(msgId.toString(), pendingDelivery!!.id)
        assertTrue(pendingDelivery.pending)
        assertTrue(pendingDelivery.isMessageRequest)
        assertNull(pendingDelivery.preview)
        assertNull(pendingDelivery.originalForImmersion)
    }

    @Test
    fun acceptingMessageRequestPromotesToMainInboxAndEnablesActivityAndPreviews() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val consent = "consent-accept"
        vault.transaction {
            vault.put("local", "notification-previews", consent.toByteArray(Charsets.UTF_8))
        }
        seedIncoming(vault, peer, "Hello old friend!", unread = 1, consent = consent)

        assertTrue(MessageRequests.isMessageRequest(vault, peer))
        assertFalse(
            MessageRequests.isActivityEligible(
                vault,
                peer,
                ready = true,
                closed = false,
                needsReauthentication = false,
                blockedPeers = emptySet(),
                peersNeedingRecovery = emptySet(),
            )
        )

        // Accept the message request.
        MessageRequests.accept(vault, peer)

        assertFalse(MessageRequests.isMessageRequest(vault, peer))
        assertTrue(
            MessageRequests.isActivityEligible(
                vault,
                peer,
                ready = true,
                closed = false,
                needsReauthentication = false,
                blockedPeers = emptySet(),
                peersNeedingRecovery = emptySet(),
            )
        )

        val threads = listOf(threadFor(peer))
        val (acceptedSet, pendingSet) =
            vault.transaction {
                MessageRequests.classifyPeersInTransaction(vault, threads, emptySet())
            }
        assertTrue(peer in acceptedSet)
        assertTrue(pendingSet.isEmpty())

        val (acceptedThreads, requestThreads) =
            MessageRequests.partitionThreads(threads, emptySet(), pendingSet)
        assertEquals(listOf(peer), acceptedThreads.map { it.peer })
        assertTrue(requestThreads.isEmpty())

        // After acceptance, notification preview is permitted when consent matches.
        val delivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = peer,
                notificationPreviews = true,
                protectedStorageAvailable = true,
                sanitizePreview = { it.trim() },
            )
        }
        assertNotNull(delivery)
        assertFalse(delivery!!.isMessageRequest)
        assertEquals("Hello old friend!", delivery.preview)
    }

    @Test
    fun deleteConversationRemovesAllThreadRecordsWithoutCorruptingSignalSessionOrOtherPeers() {
        val vault = InMemoryVaultStore()
        val targetPeer = UUID.randomUUID()
        val otherPeer = UUID.randomUUID()
        val photo = fakeAttachment(AttachmentKind.PHOTO)
        val voice = fakeAttachment(AttachmentKind.VOICE)

        val inMsgId = seedIncoming(vault, targetPeer, "Incoming photo", attachments = listOf(photo))
        val outMsgId = seedOutgoing(vault, targetPeer, "Outgoing reply", markAccepted = true)
        val draftMsgId = seedOutgoing(vault, targetPeer, "Unsent draft", asDraft = true)
        val otherMsgId = seedIncoming(vault, otherPeer, "Keep me intact!")

        // Seed auxiliary per-peer records + Signal protocol records that MUST survive deletion.
        val directRef = ConversationRef.Direct(targetPeer).storageKey
        vault.transaction {
            vault.put("invited-thread", targetPeer.toString(), byteArrayOf(1))
            vault.put("compose", targetPeer.toString(), "half-typed".toByteArray())
            vault.put("action-compose", directRef, "{}".toByteArray())
            vault.put(
                "posted-notification",
                targetPeer.toString(),
                inMsgId.toString().toByteArray(),
            )
            vault.put(
                VoiceDrafts.RECORD,
                targetPeer.toString(),
                voice.json().toString().toByteArray(),
            )
            vault.put("read-pending", "q.$inMsgId", targetPeer.toString().toByteArray())
            vault.put("streak-direct", "$targetPeer/600", "{}".toByteArray())
            vault.put("reaction", "$directRef/$inMsgId/$targetPeer/$targetPeer", "{}".toByteArray())
            vault.put(
                "contact",
                targetPeer.toString(),
                ChatProfile(targetPeer, "target_user", "Target").json().toString().toByteArray(),
            )
            // Signal ratchet & identity state — MUST NOT be deleted!
            vault.put("session", "$targetPeer/1", byteArrayOf(1, 2, 3, 4))
            vault.put("identity", "$targetPeer/1", byteArrayOf(5, 6, 7, 8))
            vault.put(
                "peer-device",
                targetPeer.toString(),
                UUID.randomUUID().toString().toByteArray(),
            )
            vault.put("identity-verification", targetPeer.toString(), "verified".toByteArray())
        }

        val deleted = MessageRequests.deleteConversation(vault, targetPeer, removeContact = true)
        assertEquals(3, deleted.removedMessages)
        assertEquals(setOf(photo.id, voice.id), deleted.attachments.map { it.id }.toSet())

        vault.transaction {
            // All conversation data for targetPeer MUST be removed.
            assertNull(vault.get("thread", targetPeer.toString()))
            assertNull(vault.get("invited-thread", targetPeer.toString()))
            assertNull(vault.get(MessageRequests.RECORD_ACCEPTED, targetPeer.toString()))
            assertNull(vault.get("compose", targetPeer.toString()))
            assertNull(vault.get("action-compose", directRef))
            assertNull(vault.get("posted-notification", targetPeer.toString()))
            assertNull(vault.get(VoiceDrafts.RECORD, targetPeer.toString()))
            assertNull(vault.get("contact", targetPeer.toString()))
            assertTrue(vault.pageIDs("history", "$targetPeer/", null, 100).isEmpty())
            assertNull(vault.get("incoming", inMsgId.toString()))
            assertNull(vault.get("outgoing", outMsgId.toString()))
            assertNull(vault.get("draft", draftMsgId.toString()))
            assertNull(vault.get("pending", outMsgId.toString()))
            assertNull(vault.get("receipt", inMsgId.toString()))
            assertNull(vault.get("sealed-delivery-receipt", inMsgId.toString()))
            assertNull(vault.get("read-pending", "q.$inMsgId"))
            assertTrue(vault.pageIDs("streak-direct", "$targetPeer/", null, 100).isEmpty())
            assertTrue(vault.pageIDs("reaction", "$directRef/", null, 100).isEmpty())

            // Signal ratchet/identity state MUST be preserved so future messages decrypt cleanly!
            assertNotNull(vault.get("session", "$targetPeer/1"))
            assertNotNull(vault.get("identity", "$targetPeer/1"))
            assertNotNull(vault.get("peer-device", targetPeer.toString()))
            assertNotNull(vault.get("identity-verification", targetPeer.toString()))

            // Other peer's records MUST be completely untouched.
            assertNotNull(vault.get("thread", otherPeer.toString()))
            assertNotNull(vault.get("incoming", otherMsgId.toString()))
        }

        // If targetPeer (unblocked) later messages again, they cleanly enter Message Requests.
        seedIncoming(
            vault,
            targetPeer,
            "New message after deletion",
            createdAt = 1_700_000_010_000L,
        )
        assertTrue(MessageRequests.isMessageRequest(vault, targetPeer))
    }

    @Test
    fun blockingMessageRequestHidesPeerFromInboxAndRequestsAndPreservesBlockOnDelete() {
        val vault = InMemoryVaultStore()
        val spammer = UUID.randomUUID()
        val friend = UUID.randomUUID()

        seedIncoming(vault, spammer, "Spam link!")
        seedIncoming(vault, friend, "Dinner tonight?")
        MessageRequests.accept(vault, friend)

        assertTrue(MessageRequests.isMessageRequest(vault, spammer))

        // Block the spammer (matching PUT /v1/blocks/{peer} -> setBlocked(true, peer)).
        vault.transaction { vault.put("blocked", spammer.toString(), byteArrayOf(1)) }
        val blockedSet = setOf(spammer)

        // Blocked peer MUST NOT be classified as a message request or shown in inbox.
        assertFalse(MessageRequests.isMessageRequest(vault, spammer))
        assertFalse(
            MessageRequests.isActivityEligible(
                vault,
                spammer,
                ready = true,
                closed = false,
                needsReauthentication = false,
                blockedPeers = blockedSet,
                peersNeedingRecovery = emptySet(),
            )
        )

        val threadsBeforeDelete = listOf(threadFor(spammer), threadFor(friend))
        val (_, pendingBeforeDelete) =
            vault.transaction {
                MessageRequests.classifyPeersInTransaction(vault, threadsBeforeDelete, blockedSet)
            }
        val (acceptedBefore, requestsBefore) =
            MessageRequests.partitionThreads(threadsBeforeDelete, blockedSet, pendingBeforeDelete)
        assertEquals(listOf(friend), acceptedBefore.map { it.peer })
        assertTrue(requestsBefore.isEmpty())

        // Delete the spammer's thread after blocking — block state MUST remain intact!
        MessageRequests.deleteConversation(vault, spammer, removeContact = true)
        vault.transaction {
            assertNotNull(vault.get("blocked", spammer.toString()))
            assertNull(vault.get("thread", spammer.toString()))
            assertTrue(vault.pageIDs("history", "$spammer/", null, 100).isEmpty())
        }
        assertFalse(MessageRequests.isMessageRequest(vault, spammer))
    }

    @Test
    fun deleteConversationCanPreserveContactForActiveGroupMember() {
        val vault = InMemoryVaultStore()
        val groupMember = UUID.randomUUID()
        seedIncoming(vault, groupMember, "Direct ping")
        vault.transaction {
            vault.put(
                "contact",
                groupMember.toString(),
                ChatProfile(groupMember, "member_one", "Member One")
                    .json()
                    .toString()
                    .toByteArray(),
            )
        }

        MessageRequests.deleteConversation(vault, groupMember, removeContact = false)
        vault.transaction {
            assertNull(vault.get("thread", groupMember.toString()))
            assertNotNull(vault.get("contact", groupMember.toString()))
        }
    }
}
