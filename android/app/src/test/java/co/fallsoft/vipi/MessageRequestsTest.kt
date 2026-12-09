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
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.WordMessagePlan
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.PushDelivery
import java.util.Locale
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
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
            MessageRequests.partitionThreads(threads, emptySet(), acceptedSet, pendingSet)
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
        val restoredIncomingOnly = UUID.randomUUID()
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

        // 5. Restored backup using real HistoryBackupStore schema ("direction" + "peer_id").
        val importedOutId = UUID.randomUUID()
        val importedOutCursor = "$restoredTwoWay/0000001700000000000/$importedOutId"
        val importedInId = UUID.randomUUID()
        val importedInCursor = "$restoredIncomingOnly/0000001700000000000/$importedInId"
        vault.transaction {
            vault.put(
                "imported",
                importedOutId.toString(),
                JSONObject()
                    .put("id", importedOutId.toString())
                    .put("peer_id", restoredTwoWay.toString())
                    .put("direction", "outgoing")
                    .put("sent_at_ms", 1_700_000_000_000L)
                    .put("text", "Old reply")
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "history",
                importedOutCursor,
                JSONObject()
                    .put("kind", "imported")
                    .put("id", importedOutId.toString())
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "imported",
                importedInId.toString(),
                JSONObject()
                    .put("id", importedInId.toString())
                    .put("peer_id", restoredIncomingOnly.toString())
                    .put("direction", "incoming")
                    .put("sent_at_ms", 1_700_000_000_000L)
                    .put("text", "Incoming backup only")
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "history",
                importedInCursor,
                JSONObject()
                    .put("kind", "imported")
                    .put("id", importedInId.toString())
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
        }

        assertFalse(MessageRequests.isMessageRequest(vault, legacyTwoWay))
        assertFalse(MessageRequests.isMessageRequest(vault, legacyDraftOnly))
        assertFalse(MessageRequests.isMessageRequest(vault, invitedFriend))
        assertFalse(MessageRequests.isMessageRequest(vault, lookedUpFriend))
        assertFalse(MessageRequests.isMessageRequest(vault, restoredTwoWay))
        assertTrue(MessageRequests.isMessageRequest(vault, restoredIncomingOnly))
        assertFalse(MessageRequests.isMessageRequest(vault, unknownPeerWithNoMessages))

        val threads =
            listOf(
                threadFor(legacyTwoWay),
                threadFor(legacyDraftOnly, outgoing = true),
                threadFor(invitedFriend),
                threadFor(lookedUpFriend),
                threadFor(restoredTwoWay),
                threadFor(restoredIncomingOnly),
            )
        val (accepted, pending) =
            vault.transaction {
                MessageRequests.classifyPeersInTransaction(vault, threads, emptySet())
            }
        assertEquals(setOf(restoredIncomingOnly), pending)
        assertTrue(legacyTwoWay in accepted)
        assertTrue(restoredTwoWay in accepted)
        // Legacy two-way and backup-restored outgoing peers are memoized as accepted-peer.
        vault.transaction {
            assertNotNull(vault.get(MessageRequests.RECORD_ACCEPTED, legacyTwoWay.toString()))
            assertNotNull(vault.get(MessageRequests.RECORD_ACCEPTED, restoredTwoWay.toString()))
            assertNull(vault.get(MessageRequests.RECORD_ACCEPTED, restoredIncomingOnly.toString()))
        }
    }

    @Test
    fun untrustedZeroHistoryStrangerFailsClosedForActivityAndTrustGates() {
        val vault = InMemoryVaultStore()
        val reactionOnlyStranger = UUID.randomUUID()

        // Stranger sent a reaction-only packet (no history row): not shown as a UI message request,
        // yet MUST fail closed for trust/activity/receipt/avatar/media gates.
        assertFalse(MessageRequests.isMessageRequest(vault, reactionOnlyStranger))
        assertFalse(MessageRequests.isTrusted(vault, reactionOnlyStranger))
        assertFalse(
            MessageRequests.isActivityEligible(
                vault = vault,
                peer = reactionOnlyStranger,
                ready = true,
                closed = false,
                needsReauthentication = false,
                blockedPeers = emptySet(),
                peersNeedingRecovery = emptySet(),
            )
        )
        // Self is always trusted.
        assertTrue(MessageRequests.isTrusted(vault, vault.account))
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

        // When previews are OFF or storage is locked, message requests route to hidden generic
        // alert.
        assertFalse(
            PushDelivery.shouldPostMessageRequestAlert(
                notificationPreviews = false,
                protectedStorageAvailable = true,
            )
        )
        assertFalse(
            PushDelivery.shouldPostMessageRequestAlert(
                notificationPreviews = true,
                protectedStorageAvailable = false,
            )
        )
        assertTrue(
            PushDelivery.shouldPostMessageRequestAlert(
                notificationPreviews = true,
                protectedStorageAvailable = true,
            )
        )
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
            MessageRequests.partitionThreads(threads, emptySet(), acceptedSet, pendingSet)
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
        val otherMsgId = seedIncoming(vault, otherPeer, "Incoming photo")

        // Seed auxiliary per-peer records, plaintext translation caches, avatars, language
        // override,
        // and Signal protocol records that MUST survive deletion.
        val directRef = ConversationRef.Direct(targetPeer).storageKey
        val indexSecret = ByteArray(32) { 11 }
        val targetIncKey =
            FullMessageTranslation.key(
                inMsgId.toString(),
                "Incoming photo",
                "en",
                "es",
                ImmersionMode.NEW_WORD,
            )
        val otherIncKey =
            FullMessageTranslation.key(
                otherMsgId.toString(),
                "Incoming photo",
                "en",
                "es",
                ImmersionMode.NEW_WORD,
            )
        val targetFullKey =
            FullMessageTranslation.key(
                inMsgId.toString(),
                "Incoming photo",
                "en",
                "es",
                ImmersionMode.FULL_MESSAGES,
            )
        val targetOverrideKey =
            FullMessageTranslation.overrideKey(inMsgId.toString(), "Incoming photo", "en", "es")
        val otherOverrideKey =
            FullMessageTranslation.overrideKey(otherMsgId.toString(), "Incoming photo", "en", "es")
        fun hmacPlanKey(msgId: String, text: String): String {
            val plain =
                listOf("word-message-plan-v1", msgId, WordMessagePlan.hash(text), "en", "es")
                    .joinToString("\u0000")
            return Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(indexSecret, "HmacSHA256"))
                doFinal(plain.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            }
        }
        val targetPlanKey = hmacPlanKey(inMsgId.toString(), "Incoming photo")
        val otherPlanKey = hmacPlanKey(otherMsgId.toString(), "Incoming photo")
        vault.transaction {
            vault.put("invited-thread", targetPeer.toString(), byteArrayOf(1))
            vault.put("compose", targetPeer.toString(), "half-typed".toByteArray())
            vault.put("action-compose", directRef, "{}".toByteArray())
            vault.put("conversation-language", directRef, "fr".toByteArray())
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
            vault.put("profile-avatar", targetPeer.toString(), "{}".toByteArray())
            vault.put("avatar-outgoing", outMsgId.toString(), "{}".toByteArray())
            vault.put("word-index", "key-v1", indexSecret)
            val incJson =
                FullMessageTranslation(
                        "Incoming photo",
                        "Foto entrante",
                        "Incoming photo",
                        "en",
                        "es",
                        "en",
                    )
                    .json()
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            val fullJson =
                FullMessageTranslation(
                        "Incoming photo",
                        "Foto entrante",
                        "Incoming photo",
                        "en",
                        "es",
                        "en",
                        mode = ImmersionMode.FULL_MESSAGES,
                    )
                    .json()
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            val planJson =
                WordMessagePlan(
                        WordMessagePlan.hash("Incoming photo"),
                        "en",
                        "es",
                        "en",
                        null,
                        null,
                    )
                    .json()
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            vault.put("incremental-message", targetIncKey, incJson)
            vault.put("incremental-message", otherIncKey, incJson)
            vault.put("full-message-review", targetFullKey, fullJson)
            vault.put("word-message-plan", targetPlanKey, planJson)
            vault.put("word-message-plan", otherPlanKey, planJson)
            vault.put("message-input-language", targetOverrideKey, "en".toByteArray())
            vault.put("message-input-language", otherOverrideKey, "en".toByteArray())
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
            // All conversation data & plaintext caches for targetPeer MUST be removed.
            assertNull(vault.get("thread", targetPeer.toString()))
            assertNull(vault.get("invited-thread", targetPeer.toString()))
            assertNull(vault.get(MessageRequests.RECORD_ACCEPTED, targetPeer.toString()))
            assertNull(vault.get("compose", targetPeer.toString()))
            assertNull(vault.get("action-compose", directRef))
            assertNull(vault.get("conversation-language", directRef))
            assertNull(vault.get("posted-notification", targetPeer.toString()))
            assertNull(vault.get(VoiceDrafts.RECORD, targetPeer.toString()))
            assertNull(vault.get("contact", targetPeer.toString()))
            assertNull(vault.get("profile-avatar", targetPeer.toString()))
            assertNull(vault.get("avatar-outgoing", outMsgId.toString()))
            assertTrue(vault.pageIDs("history", "$targetPeer/", null, 100).isEmpty())
            assertNull(vault.get("incoming", inMsgId.toString()))
            assertNull(vault.get("outgoing", outMsgId.toString()))
            assertNull(vault.get("draft", draftMsgId.toString()))
            assertNull(vault.get("pending", outMsgId.toString()))
            assertNull(vault.get("sealed-delivery-receipt", inMsgId.toString()))
            assertNull(vault.get("read-pending", "q.$inMsgId"))
            assertNull(vault.get("incremental-message", targetIncKey))
            assertNull(vault.get("full-message-review", targetFullKey))
            assertNull(vault.get("word-message-plan", targetPlanKey))
            assertNull(vault.get("message-input-language", targetOverrideKey))
            assertTrue(vault.pageIDs("streak-direct", "$targetPeer/", null, 100).isEmpty())
            assertTrue(vault.pageIDs("reaction", "$directRef/", null, 100).isEmpty())

            // Opaque server-dequeue "receipt" MUST survive deletion to prevent a 72h retry loop!
            assertNotNull(vault.get("receipt", inMsgId.toString()))

            // Signal ratchet/identity state MUST be preserved so future messages decrypt cleanly!
            assertNotNull(vault.get("session", "$targetPeer/1"))
            assertNotNull(vault.get("identity", "$targetPeer/1"))
            assertNotNull(vault.get("peer-device", targetPeer.toString()))
            assertNotNull(vault.get("identity-verification", targetPeer.toString()))

            // Other peer's records and identical-text translation caches MUST stay untouched!
            assertNotNull(vault.get("thread", otherPeer.toString()))
            assertNotNull(vault.get("incoming", otherMsgId.toString()))
            assertNotNull(vault.get("incremental-message", otherIncKey))
            assertNotNull(vault.get("word-message-plan", otherPlanKey))
            assertNotNull(vault.get("message-input-language", otherOverrideKey))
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
        val (acceptedBeforeSet, pendingBeforeDelete) =
            vault.transaction {
                MessageRequests.classifyPeersInTransaction(vault, threadsBeforeDelete, blockedSet)
            }
        val (acceptedBefore, requestsBefore) =
            MessageRequests.partitionThreads(
                threadsBeforeDelete,
                blockedSet,
                acceptedBeforeSet,
                pendingBeforeDelete,
            )
        assertEquals(listOf(friend), acceptedBefore.map { it.peer })
        assertTrue(requestsBefore.isEmpty())

        // Blocking an ACCEPTED friend keeps their thread in acceptedThreads so it can be unblocked!
        vault.transaction { vault.put("blocked", friend.toString(), byteArrayOf(1)) }
        val bothBlocked = setOf(spammer, friend)
        val (acceptedWithBlockedFriend, pendingWithBlockedFriend) =
            vault.transaction {
                MessageRequests.classifyPeersInTransaction(vault, threadsBeforeDelete, bothBlocked)
            }
        val (visibleAccepted, visibleRequests) =
            MessageRequests.partitionThreads(
                threadsBeforeDelete,
                bothBlocked,
                acceptedWithBlockedFriend,
                pendingWithBlockedFriend,
            )
        assertEquals(listOf(friend), visibleAccepted.map { it.peer })
        assertTrue(visibleRequests.isEmpty())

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
