package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.DrawerBucket
import co.fallsoft.vipi.chat.DrawerEntry
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.groups.GroupCreationDraft
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupFanout
import co.fallsoft.vipi.groups.GroupInviteTitlePackage
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupOperationResolution
import co.fallsoft.vipi.groups.GroupPreferences
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupTitleCrypto
import co.fallsoft.vipi.groups.GroupsHoldBudget
import co.fallsoft.vipi.groups.GroupsRecoveryJournal
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.PreparedGroupOperation
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.MessageAttachments
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsStoreAndRecoveryTest {

    private fun sampleSnapshot(
        group: UUID,
        account: UUID,
        peer: UUID,
        epoch: Int = 1,
    ): GroupSnapshot =
        GroupSnapshot(
            id = group,
            title = "Study Crew",
            epoch = epoch,
            state = "active",
            members =
                listOf(
                    GroupMember(account, "Me", "me", GroupRole.OWNER, 1, UUID.randomUUID()),
                    GroupMember(peer, "Amina", "amina", GroupRole.MEMBER, 1, UUID.randomUUID()),
                ),
            invitations = emptyList(),
        )

    private fun samplePhotoAttachment(): AttachmentManifest {
        val blob = UUID.randomUUID()
        return AttachmentManifest(
            id = UUID.randomUUID(),
            kind = AttachmentKind.PHOTO,
            key = ByteArray(32) { 3 },
            original = MediaPart(blob, "original", 1024, 1052, "a".repeat(64)),
            thumbnail = null,
            filename = "photo.jpg",
            contentType = "image/jpeg",
            width = 640,
            height = 480,
        )
    }

    private fun groupMsg(
        id: UUID = UUID.randomUUID(),
        group: UUID,
        sender: UUID,
        epoch: Int = 2,
        createdAt: Long,
        text: String,
        delivery: GroupDelivery,
        features: ChatFeatures = ChatFeatures.EMPTY,
    ) =
        GroupMessage(
            id = id,
            group = group,
            epoch = epoch,
            membershipRevision = 1,
            sender = sender,
            text = text,
            createdAt = createdAt,
            delivery = delivery,
            features = features,
        )

    @Test
    fun groupsStoreO1LookupSecondaryIndexesDraftSeparationAndBoundedReadWatermark() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val group = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val store = GroupsStore(vault)

        // Creation drafts & snapshot epoch monotonicity.
        val draft = GroupCreationDraft("Swahili Club", setOf(peer))
        store.saveCreationDraft(draft)
        assertEquals(draft, store.creationDraft())
        store.clearCreationDraft()
        assertNull(store.creationDraft())

        val snap2 = sampleSnapshot(group, account, peer, epoch = 2)
        store.save(snap2)
        assertEquals("Amina", store.cachedName(group, peer))
        assertThrows(IllegalArgumentException::class.java) {
            store.save(sampleSnapshot(group, account, peer, epoch = 1))
        }
        store.saveActiveIDs(setOf(group))
        assertEquals(setOf(group), store.activeIDs())

        // Seed 350 received messages + 2 queued outgoing + 1 withheld message.
        val baseTs = 1_700_000_000_000L
        val receivedIds = mutableListOf<UUID>()
        val queuedIds = mutableListOf<UUID>()
        val withheldId = UUID.randomUUID()
        vault.transaction {
            for (i in 0 until 350) {
                val id = UUID.randomUUID()
                receivedIds += id
                store.saveMessageInTransaction(
                    groupMsg(
                        id,
                        group,
                        peer,
                        2,
                        baseTs + i * 1000L,
                        "msg-$i",
                        GroupDelivery.RECEIVED,
                    )
                )
            }
            repeat(2) { idx ->
                val id = UUID.randomUUID()
                queuedIds += id
                store.saveMessageInTransaction(
                    groupMsg(
                        id,
                        group,
                        account,
                        2,
                        baseTs + 400_000L + idx,
                        "queued-$idx",
                        GroupDelivery.QUEUED,
                    )
                )
            }
            store.saveMessageInTransaction(
                groupMsg(
                    withheldId,
                    group,
                    peer,
                    2,
                    baseTs + 500_000L,
                    "held",
                    GroupDelivery.WITHHELD,
                )
            )
        }

        // O(1) single-message lookup touches exactly 1 key and ZERO ids() scans!
        vault.resetCounters()
        val targetId = receivedIds[175]
        val found = store.message(group, targetId)
        assertEquals("msg-175", found?.text)
        assertEquals(1, vault.getCalls)
        assertEquals(0, vault.idsCalls)

        // Secondary indexes find queued & quarantined messages in O(K) without scanning 350 rows!
        vault.resetCounters()
        val queued = store.queuedMessages(group)
        assertEquals(queuedIds.toSet(), queued.map { it.id }.toSet())
        assertTrue("Expected O(K) gets, saw ${vault.getCalls}", vault.getCalls <= 5)
        assertEquals(0, vault.idsCalls)

        vault.resetCounters()
        val quarantined = vault.transaction { store.quarantinedMessagesInTransaction(group) }
        assertEquals(listOf(withheldId), quarantined.map { it.id })
        assertTrue("Expected O(Q) gets, saw ${vault.getCalls}", vault.getCalls <= 4)

        // Separate group-draft key with legacy group-preferences fallback.
        vault.transaction {
            vault.put(
                "group-preferences",
                group.toString(),
                JSONObject()
                    .put("muted", false)
                    .put("draft", "legacy draft")
                    .put("read", JSONArray())
                    .toString()
                    .toByteArray(),
            )
        }
        assertEquals("legacy draft", store.draft(group))
        store.saveDraft(group, "fresh draft")
        assertEquals("fresh draft", store.draft(group))
        assertNotNull(vault.rawValue(GroupsStore.GROUP_DRAFT_KIND, group.toString()))
        store.saveDraft(group, "")
        assertNull(vault.rawValue(GroupsStore.GROUP_DRAFT_KIND, group.toString()))

        // Mark first 300 messages read -> read set compacts to <= 128 via readWatermarkMs!
        assertTrue(store.markMessagesRead(group, receivedIds.take(300).toSet(), account))
        val prefs = store.preferences(group)
        assertTrue(
            "Read set exceeded cap: ${prefs.read.size}",
            prefs.read.size <= GroupPreferences.MAX_OUT_OF_ORDER_READ_IDS,
        )
        assertTrue(prefs.readWatermarkMs > Long.MIN_VALUE)
        for (id in receivedIds.take(300)) {
            assertTrue(prefs.isRead(store.message(group, id)!!))
        }
        for (id in receivedIds.drop(300)) {
            assertFalse(prefs.isRead(store.message(group, id)!!))
        }

        // inboxSummary cache-miss walks group-history descending and stops at readWatermarkMs
        // (181 messages above watermark * 2 gets = ~368 vs >700 for full 353-message scan!).
        vault.resetCounters()
        val (latest, unread) = store.inboxSummary(group)
        assertEquals(receivedIds.last(), latest?.id)
        assertEquals(50, unread)
        assertTrue(
            "Expected watermark-bounded scan, saw ${vault.getCalls} gets",
            vault.getCalls < 400,
        )

        // Second unread() call hits cached group-inbox in O(1)!
        vault.resetCounters()
        assertEquals(50, store.unread(group, account))
        assertTrue("Expected cached O(1) unread, saw ${vault.getCalls} gets", vault.getCalls <= 3)

        // Purge clears all group derived indexes cleanly.
        vault.transaction { GroupsStore.purgeGroupDerivedIndexesInTransaction(vault, group) }
        assertTrue(vault.rawKeys(GroupsStore.GROUP_HISTORY_KIND).isEmpty())
        assertTrue(vault.rawKeys(GroupsStore.GROUP_QUEUED_KIND).isEmpty())
        assertTrue(vault.rawKeys(GroupsStore.GROUP_QUARANTINE_KIND).isEmpty())
    }

    @Test
    fun chunkedGroupHistoryBackfillAndDrawerGroupAttachmentResolution() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val group = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val photo = samplePhotoAttachment()
        val linkMsgId = UUID.randomUUID()
        val callSignalMsgId = UUID.randomUUID()
        val baseTs = 1_700_000_000_000L

        // Seed 225 legacy group-message records directly (without group-history or drawer index).
        vault.transaction {
            for (i in 0 until 223) {
                val id = UUID.randomUUID()
                val msg =
                    groupMsg(
                        id,
                        group,
                        peer,
                        1,
                        baseTs + i * 100L,
                        "legacy-$i",
                        GroupDelivery.RECEIVED,
                    )
                vault.put("group-message", "$group/$id", GroupsStore.bytes(msg.json()))
            }
            val linkMsg =
                groupMsg(
                    linkMsgId,
                    group,
                    peer,
                    1,
                    baseTs + 99_000L,
                    "Check this guide https://example.com/guide",
                    GroupDelivery.RECEIVED,
                )
            val linkJson = linkMsg.json().put("attachments", MessageAttachments.json(listOf(photo)))
            vault.put("group-message", "$group/$linkMsgId", GroupsStore.bytes(linkJson))
            // Non-timeline event must NOT be indexed into group-history or drawer!
            val nonTimeline =
                groupMsg(
                    callSignalMsgId,
                    group,
                    peer,
                    1,
                    baseTs + 100_000L,
                    "call",
                    GroupDelivery.RECEIVED,
                    features =
                        ChatFeatures(
                            callSignal =
                                CallSignalPayload(
                                    callId = UUID.randomUUID().toString(),
                                    type = CallSignalType.RINGING,
                                    sentAtMs = baseTs + 100_000L,
                                )
                        ),
                )
            vault.put(
                "group-message",
                "$group/$callSignalMsgId",
                GroupsStore.bytes(nonTimeline.json()),
            )
        }

        // Chunked backfill steps 100 + 100 + 25 = 3 steps!
        var steps = 0
        while (true) {
            steps++
            val done = vault.transaction {
                GroupsStore.ensureGroupHistoryBackfilledStepInTransaction(
                    vault,
                    group,
                    chunkSize = 100,
                )
            }
            if (done) break
        }
        assertEquals(3, steps)
        assertEquals(224, vault.rawKeys(GroupsStore.GROUP_HISTORY_KIND).size)

        // Drawer backfill for group indexes the link, skips non-timeline event, and
        // resolveAttachmentManifests resolves attachments from "group-message"!
        val ref = ConversationRef.Group(group)
        var backfillDone = false
        while (!backfillDone) {
            backfillDone =
                ChatMediaDrawerStore.backfillNextChunk(vault, ref, chunkSize = 100).complete
        }
        val allPage = ChatMediaDrawerStore.pageEntries(vault, ref, bucket = null, limit = 20)
        assertTrue(allPage.entries.any { it.messageId == linkMsgId })
        assertFalse(allPage.entries.any { it.messageId == callSignalMsgId })

        val syntheticPhotoEntry =
            DrawerEntry(
                key = "${ref.storageKey}/tok/${baseTs + 99_000L}/$linkMsgId/0",
                bucket = DrawerBucket.PHOTOS,
                messageId = linkMsgId,
                itemIndex = 0,
                timestampMs = baseTs + 99_000L,
                outgoing = false,
                senderId = peer,
                attachmentId = photo.id,
                attachmentKind = "photo",
            )
        val resolved =
            ChatMediaDrawerStore.resolveAttachmentManifests(vault, listOf(syntheticPhotoEntry), ref)
        assertEquals(photo, resolved[photo.id])
    }

    @Test
    fun groupsRecoveryJournalHoldBudgetAndTitleCrypto() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val group = UUID.randomUUID()
        val request = UUID.randomUUID()
        val device = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = GroupsRecoveryJournal(vault)
        val budget = GroupsHoldBudget(vault)

        // GroupTitleCrypto round-trip + tamper rejection + epoch monotonicity + package parse.
        val key1 = GroupTitleCrypto.newKey()
        val key2 = GroupTitleCrypto.newKey()
        val enc = GroupTitleCrypto.encrypt("Bongo Study", key1)
        assertEquals("Bongo Study", GroupTitleCrypto.decrypt(enc, key1))
        assertNull(GroupTitleCrypto.decrypt(enc, key2))
        assertNull(
            GroupTitleCrypto.decrypt(
                enc.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() },
                key1,
            )
        )
        assertNull(GroupTitleCrypto.decrypt(ByteArray(10), key1))

        GroupTitleCrypto.saveKey(key2, epoch = 3, group = group, vault = vault)
        GroupTitleCrypto.saveKey(
            key1,
            epoch = 2,
            group = group,
            vault = vault,
        ) // older epoch ignored
        assertEquals(3, GroupTitleCrypto.loadRecord(group, vault)?.epoch)
        val pkg = GroupInviteTitlePackage(group, 3, "Bongo Study", key2)
        assertEquals("Bongo Study", GroupInviteTitlePackage.parse(pkg.encode()).title)
        val snapWithEnc =
            sampleSnapshot(group, account, peer, epoch = 3)
                .copy(
                    title = "Group",
                    encryptedTitle = GroupTitleCrypto.encrypt("Bongo Study", key2),
                )
        assertEquals("Bongo Study", GroupTitleCrypto.resolve(snapWithEnc, vault).title)

        // GroupsHoldBudget reserve/idempotent/cap/release.
        vault.transaction {
            budget.reserveInTransaction("control", "1", group, 1024)
            budget.reserveInTransaction("control", "1", group, 1024) // idempotent
            assertThrows(IllegalArgumentException::class.java) {
                budget.reserveInTransaction("control", "huge", group, 9 * 1024 * 1024)
            }
            budget.releaseInTransaction("control", "1")
        }

        // GroupsRecoveryJournal remember -> record cancelled receipt -> archiveCancelled.
        val fanoutMsg = UUID.randomUUID()
        val fanoutWire = JSONObject().put("id", fanoutMsg.toString()).put("epoch", 2).toString()
        val fanout = GroupFanout(group, fanoutMsg, 2, fanoutWire)
        val op =
            PreparedGroupOperation.capture(
                group = group,
                request = request,
                action = "rename",
                expectedEpoch = 2,
                originalDevice = device,
                fields = mapOf("title" to "New Name"),
                originalControl = fanout,
            )
        vault.transaction {
            vault.put("group-mutation", "$group/$request", """{"plan":1}""".toByteArray())
            vault.put("group-control-outgoing", "$group/$fanoutMsg", fanoutWire.toByteArray())
            vault.put(
                "group-control-outgoing-change",
                "$group/$fanoutMsg",
                """{"chg":1}""".toByteArray(),
            )
        }
        journal.remember(op, "group-mutation", "$group/$request", fanout)
        journal.remember(op, "group-mutation", "$group/$request", fanout) // idempotent
        val entries = journal.entries(group)
        assertEquals(1, entries.size)
        assertFalse(entries.single().cancelled)

        val cancelledReceipt =
            JSONObject()
                .put("status", "cancelled")
                .put("request_id", request.toString())
                .put("group_id", group.toString())
                .put("expected_epoch", 2)
        val resolution = op.resolution(cancelledReceipt)
        assertTrue(resolution is GroupOperationResolution.Cancelled)
        journal.record(entries.single(), resolution)
        val resolvedEntry = journal.entries(group).single()
        assertTrue(resolvedEntry.cancelled)

        val reviewedSnap = sampleSnapshot(group, account, peer, epoch = 3)
        var committed = false
        journal.archiveCancelled(resolvedEntry, reviewedSnap) { committed = true }
        assertTrue(committed)
        assertTrue(journal.entries(group).isEmpty())
        assertNull(vault.rawValue("group-mutation", "$group/$request"))
        assertNotNull(vault.rawValue("group-recovery-archive", "$group/$request"))

        // Cannot re-remember an archived operation.
        vault.transaction {
            vault.put("group-mutation", "$group/$request", """{"plan":1}""".toByteArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            journal.remember(op, "group-mutation", "$group/$request", null)
        }
    }

    @Test
    fun fullMessageTranslationReverseIndexPurges1000MessagesFastAndMemoizesMessageRequests() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val store = FullMessageTranslationStore(vault)

        // Seed 1,000 indexed translations + input-language overrides.
        val removed = LinkedHashMap<String, String>(1000)
        for (i in 0 until 1000) {
            val id = UUID.randomUUID().toString()
            val text = "Habari namba $i"
            removed[id] = text
            val key = FullMessageTranslation.key(id, text, "en", "sw", ImmersionMode.FULL_MESSAGES)
            store.write(
                key,
                FullMessageTranslation(
                    original = text,
                    practiceText = text,
                    meaningText = "Hello number $i",
                    inputLanguage = "sw",
                    practiceLanguage = "sw",
                    meaningLanguage = "en",
                    mode = ImmersionMode.FULL_MESSAGES,
                ),
                messageId = id,
            )
            store.saveInputLanguage(key, "sw", messageId = id)
        }
        assertEquals(1000, vault.rawKeys("full-message-review").size)
        assertEquals(1000, vault.rawKeys("message-input-language").size)

        val startNs = System.nanoTime()
        vault.transaction { FullMessageTranslationStore.purgeMessagesInTransaction(vault, removed) }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue(
            "Purging 1,000 messages took ${elapsedMs}ms (expected fast O(N))",
            elapsedMs < 500L,
        )
        assertTrue(vault.rawKeys("full-message-review").isEmpty())
        assertTrue(vault.rawKeys("message-input-language").isEmpty())
        assertTrue(vault.rawKeys(FullMessageTranslationStore.KIND_MSG_INDEX).isEmpty())
        assertTrue(vault.rawKeys(FullMessageTranslationStore.KIND_OVERRIDE_INDEX).isEmpty())

        // Verify MessageRequests memoizes peer-no-outgoing cursor so repeat reloadSession() checks
        // are O(1) without rescanning 200 incoming messages!
        val t0 = 1_700_000_000_000L
        vault.transaction {
            for (i in 0 until 200) {
                val id = UUID.randomUUID()
                val chat =
                    StoredChat(
                        ChatEnvelope(id, peer, account, t0 + i * 100L, 3, ByteArray(48) { 1 }),
                        "stranger-$i",
                        "delivered",
                    )
                vault.put("incoming", id.toString(), chat.encode())
                ConversationHistory.record(
                    vault,
                    "incoming",
                    id,
                    peer,
                    t0 + i * 100L,
                    unread = true,
                )
            }
        }
        assertTrue(MessageRequests.isMessageRequest(vault, peer))
        vault.resetCounters()
        assertTrue(MessageRequests.isMessageRequest(vault, peer))
        assertTrue(
            "Expected memoized O(1) MessageRequest check, saw ${vault.getCalls} gets",
            vault.getCalls <= 10,
        )

        // Marking peer-has-outgoing immediately flips isMessageRequest to false in O(1).
        vault.transaction { MessageRequests.markHasOutgoingInTransaction(vault, peer) }
        vault.resetCounters()
        assertFalse(MessageRequests.isMessageRequest(vault, peer))
        assertTrue(
            "Expected O(1) peer-has-outgoing hit, saw ${vault.getCalls} gets",
            vault.getCalls <= 3,
        )
    }
}
