package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.DrawerBucket
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.VoiceTranscriptCache
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSegment
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMediaDrawerStoreTest {
    private class CountingVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        var getCalls = 0
        var pageCalls = 0
        var idsCalls = 0
        val getKeys = mutableListOf<Pair<String, String>>()

        fun resetCounters() {
            getCalls = 0
            pageCalls = 0
            idsCalls = 0
            getKeys.clear()
        }

        fun rawKeys(kind: String): List<String> =
            records.keys.filter { it.first == kind }.map { it.second }.sorted()

        fun rawValue(kind: String, id: String): ByteArray? = records[kind to id]?.copyOf()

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
            check(inTx) { "Vault requires an atomic transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            getCalls++
            getKeys += kind to id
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
            idsCalls++
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            pageCalls++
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

    private fun fakePart(role: String, plaintextBytes: Long = 1024L): MediaPart =
        MediaPart(
            blobId = UUID.randomUUID(),
            role = role,
            plaintextBytes = plaintextBytes,
            ciphertextBytes = plaintextBytes + 28L,
            ciphertextSHA256 = "a".repeat(64),
        )

    private fun fakeAttachment(
        kind: AttachmentKind,
        durationMs: Long? = if (kind != AttachmentKind.PHOTO) 42_000L else null,
    ): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = kind,
            key = ByteArray(32) { (it + 7).toByte() },
            original = fakePart("original"),
            thumbnail = if (kind == AttachmentKind.VOICE) null else fakePart("thumbnail", 256L),
            filename =
                when (kind) {
                    AttachmentKind.PHOTO -> "photo.jpg"
                    AttachmentKind.VIDEO -> "clip.mp4"
                    AttachmentKind.VOICE -> "note.m4a"
                    AttachmentKind.FILE -> "doc.bin"
                },
            contentType =
                when (kind) {
                    AttachmentKind.PHOTO -> "image/jpeg"
                    AttachmentKind.VIDEO -> "video/mp4"
                    AttachmentKind.VOICE -> "audio/mp4"
                    AttachmentKind.FILE -> "application/octet-stream"
                },
            width = if (kind == AttachmentKind.VOICE) null else 800,
            height = if (kind == AttachmentKind.VOICE) null else 600,
            durationMillis = durationMs,
        )

    private fun seedLegacyDirectMessage(
        vault: CountingVaultStore,
        peer: UUID,
        id: UUID,
        ts: Long,
        outgoing: Boolean,
        text: String,
        attachments: List<AttachmentManifest> = emptyList(),
        preview: LinkSnapshot? = null,
    ) {
        val kind = if (outgoing) "outgoing" else "incoming"
        val sender = if (outgoing) vault.account else peer
        val recipient = if (outgoing) peer else vault.account
        val stored =
            StoredChat(
                envelope = ChatEnvelope(id, sender, recipient, ts, 3, ByteArray(48) { 1 }),
                text = text,
                state = "delivered",
                attachments = attachments,
                features = ChatFeatures(preview = preview),
            )
        vault.transaction {
            vault.put(kind, id.toString(), stored.encode())
            val cursor = "$peer/" + String.format(Locale.ROOT, "%019d", ts) + "/$id"
            vault.put(
                "history",
                cursor,
                JSONObject().put("kind", kind).put("id", id.toString()).toString().toByteArray(),
            )
        }
    }

    @Test
    fun hmacBlindedBucketKeysNeverLeakCategoryNamesAndDifferAcrossVaults() {
        val vaultA = CountingVaultStore()
        val vaultB = CountingVaultStore()
        val peer = UUID.randomUUID()

        fun seedAllBuckets(vault: CountingVaultStore) {
            vault.transaction {
                ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault = vault,
                    peer = peer,
                    messageId = UUID.randomUUID(),
                    timestampMs = 1_700_000_001_000L,
                    outgoing = true,
                    senderId = vault.account,
                    text =
                        "https://open.spotify.com/track/1 " +
                            "https://youtube.com/watch?v=2 " +
                            "https://reddit.com/r/kotlin/comments/3 " +
                            "https://maps.apple.com/?q=Blue+Bottle " +
                            "https://example.com/articles/coffee-guide",
                    attachments =
                        listOf(
                            fakeAttachment(AttachmentKind.PHOTO),
                            fakeAttachment(AttachmentKind.VOICE),
                        ),
                )
            }
        }

        seedAllBuckets(vaultA)
        seedAllBuckets(vaultB)

        val keysA = vaultA.rawKeys(ChatMediaDrawerStore.KIND_INDEX)
        val keysB = vaultB.rawKeys(ChatMediaDrawerStore.KIND_INDEX)
        assertEquals(7, keysA.size)
        assertEquals(7, keysB.size)

        val forbiddenNames =
            listOf("music", "video", "social", "places", "articles", "photos", "voice")
        val hexTokenRegex = Regex("^[0-9a-f]{8}$")
        val tokensA = mutableSetOf<String>()
        val tokensB = mutableSetOf<String>()

        for (key in keysA) {
            val lower = key.lowercase(Locale.ROOT)
            for (name in forbiddenNames) {
                assertFalse("Key must never leak bucket '$name': $key", name in lower)
            }
            val token = key.split('/')[1]
            assertTrue("Expected 8-hex HMAC token, got '$token'", hexTokenRegex.matches(token))
            tokensA += token
        }
        for (key in keysB) {
            tokensB += key.split('/')[1]
        }

        assertEquals(7, tokensA.size)
        assertNotEquals(
            "Independent vaults must derive different HMAC bucket tokens",
            tokensA,
            tokensB,
        )
        assertEquals(32, vaultA.rawValue(ChatMediaDrawerStore.KIND_HMAC_KEY, "v1")?.size)
    }

    @Test
    fun pointerOnlyPayloadExcludesRawThumbnailsMediaKeysAndLargeBodies() {
        val vault = CountingVaultStore()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val photo = fakeAttachment(AttachmentKind.PHOTO)
        val mediaKeyBase64 = Base64.getEncoder().encodeToString(photo.key)
        val fakeThumbBase64 = "A".repeat(4000)
        val hugeBody = "https://example.com/news/story " + "lorem ipsum dolor sit amet ".repeat(800)

        vault.transaction {
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = msgId,
                timestampMs = 1_700_000_002_000L,
                outgoing = false,
                senderId = peer,
                text = hugeBody,
                preview =
                    LinkSnapshot(
                        "https://example.com/news/story",
                        "Breaking Story",
                        fakeThumbBase64,
                    ),
                attachments = listOf(photo),
            )
        }

        val keys = vault.rawKeys(ChatMediaDrawerStore.KIND_INDEX)
        assertEquals(2, keys.size)
        for (key in keys) {
            val bytes = vault.rawValue(ChatMediaDrawerStore.KIND_INDEX, key)!!
            val raw = bytes.toString(Charsets.UTF_8)
            assertTrue(
                "Expected compact pointer JSON <= 600B, got ${bytes.size}B",
                bytes.size <= 600,
            )
            assertFalse("Payload must never embed raw thumbnail bytes", fakeThumbBase64 in raw)
            assertFalse("Payload must never embed media encryption keys", mediaKeyBase64 in raw)
            assertFalse(
                "Payload must never store full 32 KiB bodies",
                "lorem ipsum".repeat(20) in raw,
            )
        }
    }

    @Test
    fun liveIndexingIsIdempotentAcrossDraftToOutgoingAndCountsReadInOneVaultGet() {
        val vault = CountingVaultStore()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)
        val msgId = UUID.randomUUID()
        val photo = fakeAttachment(AttachmentKind.PHOTO)
        val voice = fakeAttachment(AttachmentKind.VOICE, durationMs = 18_000L)

        vault.transaction {
            // Draft write
            val addedDraft =
                ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault = vault,
                    peer = peer,
                    messageId = msgId,
                    timestampMs = 10_000L,
                    outgoing = true,
                    senderId = vault.account,
                    text = "Photo https://open.spotify.com/track/xyz",
                    attachments = listOf(photo, voice),
                )
            assertEquals(3, addedDraft)

            // Transitioning same message from draft -> outgoing must be 100% idempotent
            val addedOutgoing =
                ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault = vault,
                    peer = peer,
                    messageId = msgId,
                    timestampMs = 10_000L,
                    outgoing = true,
                    senderId = vault.account,
                    text = "Photo https://open.spotify.com/track/xyz",
                    attachments = listOf(photo, voice),
                )
            assertEquals(0, addedOutgoing)
        }

        // Verify opening drawer paints counts in STRICTLY 1 vault read!
        vault.resetCounters()
        val counts = ChatMediaDrawerStore.readCounts(vault, ref)
        assertEquals(1, vault.getCalls)
        assertEquals(0, vault.pageCalls)
        assertEquals(0, vault.idsCalls)
        assertEquals(listOf(ChatMediaDrawerStore.KIND_COUNTS to ref.storageKey), vault.getKeys)
        assertEquals(3, counts.totalCount)
        assertEquals(1, counts.count(DrawerBucket.MUSIC))
        assertEquals(1, counts.count(DrawerBucket.PHOTOS))
        assertEquals(1, counts.count(DrawerBucket.VOICE))
    }

    @Test
    fun lazyNewestFirstBackfillProcesses40MessageChunksWithoutDoubleCountingLiveMessages() {
        val vault = CountingVaultStore()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)

        // Seed 95 legacy messages (40 + 40 + 15) without touching drawer-index.
        for (i in 1..95) {
            val url =
                when (i % 3) {
                    0 -> "https://open.spotify.com/track/song$i"
                    1 -> "https://maps.google.com/?q=Place+$i"
                    else -> "https://example.com/article-$i"
                }
            seedLegacyDirectMessage(
                vault = vault,
                peer = peer,
                id = UUID.randomUUID(),
                ts = i * 1_000L,
                outgoing = i % 2 == 0,
                text = "Legacy msg $i $url",
            )
        }

        // Also live-index message #96 so live + legacy overlap is verified idempotent.
        val liveId = UUID.randomUUID()
        seedLegacyDirectMessage(
            vault = vault,
            peer = peer,
            id = liveId,
            ts = 96_000L,
            outgoing = true,
            text = "Newest https://open.spotify.com/track/live96",
        )
        vault.transaction {
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = liveId,
                timestampMs = 96_000L,
                outgoing = true,
                senderId = vault.account,
                text = "Newest https://open.spotify.com/track/live96",
            )
        }

        val initialCounts = ChatMediaDrawerStore.readCounts(vault, ref)
        assertEquals(1, initialCounts.totalCount)
        assertFalse(initialCounts.backfillComplete)

        // Chunk 1: scans 40 newest (96..57); #96 was already indexed so addedEntries == 39.
        val chunk1 = ChatMediaDrawerStore.backfillNextChunk(vault, ref, chunkSize = 40)
        assertEquals(40, chunk1.scannedMessages)
        assertEquals(39, chunk1.addedEntries)
        assertFalse(chunk1.complete)
        assertEquals(40, chunk1.state.totalCount)

        // Chunk 2: scans next 40 (56..17).
        val chunk2 = ChatMediaDrawerStore.backfillNextChunk(vault, ref, chunkSize = 40)
        assertEquals(40, chunk2.scannedMessages)
        assertEquals(40, chunk2.addedEntries)
        assertFalse(chunk2.complete)
        assertEquals(80, chunk2.state.totalCount)

        // Chunk 3: scans final 16 (16..1) and marks backfillComplete = true.
        val chunk3 = ChatMediaDrawerStore.backfillNextChunk(vault, ref, chunkSize = 40)
        assertEquals(16, chunk3.scannedMessages)
        assertEquals(16, chunk3.addedEntries)
        assertTrue(chunk3.complete)
        assertTrue(chunk3.state.backfillComplete)
        assertNull(chunk3.state.backfillCursor)
        assertEquals(96, chunk3.state.totalCount)

        // Subsequent call is a zero-work no-op.
        val chunk4 = ChatMediaDrawerStore.backfillNextChunk(vault, ref, chunkSize = 40)
        assertEquals(0, chunk4.scannedMessages)
        assertTrue(chunk4.complete)

        // Verify constant-time k-way "All" pagination traverses all 96 entries newest-first with
        // zero dupes.
        val collected = mutableListOf<Long>()
        var cursors = emptyMap<DrawerBucket, String?>()
        var pages = 0
        while (true) {
            pages++
            val page =
                ChatMediaDrawerStore.pageEntries(
                    vault,
                    ref,
                    bucket = null,
                    cursors = cursors,
                    limit = 15,
                )
            collected += page.entries.map { it.timestampMs }
            if (!page.hasMore) break
            cursors = page.nextCursors
            assertTrue("Pagination loop safety", pages < 20)
        }
        assertEquals(96, collected.size)
        assertEquals((96L downTo 1L).map { it * 1_000L }, collected)
    }

    @Test
    fun searchMatchesVoiceTranscriptsAndLinkMetadata() {
        val vault = CountingVaultStore()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)
        val voice = fakeAttachment(AttachmentKind.VOICE, durationMs = 24_000L)
        val voiceMsgId = UUID.randomUUID()
        val mapMsgId = UUID.randomUUID()

        vault.transaction {
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = voiceMsgId,
                timestampMs = 20_000L,
                outgoing = false,
                senderId = peer,
                text = "Voice message",
                attachments = listOf(voice),
            )
            VoiceTranscriptCache.writeInTransaction(
                vault = vault,
                attachmentId = voice.id.toString(),
                metadata =
                    VoiceTranscriptMetadata(
                        engine = "test",
                        languageCode = "en",
                        localeIdentifier = "en-US",
                        audioDurationMs = 24_000L,
                        segments = listOf(VoiceTranscriptSegment(0, "Blue Bottle", 0L, 1_000L)),
                        fullText = "Let's grab coffee at Blue Bottle tomorrow",
                        generatedAtEpochMs = 20_500L,
                    ),
            )
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = mapMsgId,
                timestampMs = 15_000L,
                outgoing = true,
                senderId = vault.account,
                text = "https://maps.apple.com/?q=Blue+Bottle+Ferry",
            )
        }

        val hits = ChatMediaDrawerStore.searchEntries(vault, ref, query = "blue bottle")
        assertEquals(2, hits.size)
        assertEquals(listOf(voiceMsgId, mapMsgId), hits.map { it.messageId })
    }

    @Test
    fun groupHistoryIndexOrdersByTimestampBackfillsAndRespectsWithheldAndBlockedSenders() {
        val vault = CountingVaultStore()
        val group = UUID.randomUUID()
        val alice = UUID.randomUUID()
        val bobBlocked = UUID.randomUUID()
        val ref = ConversationRef.Group(group)

        val msg1 =
            GroupMessage(
                id = UUID.randomUUID(),
                group = group,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "First https://open.spotify.com/track/g1",
                createdAt = 1_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        val msg3 =
            GroupMessage(
                id = UUID.randomUUID(),
                group = group,
                epoch = 1,
                membershipRevision = 1,
                sender = bobBlocked,
                text = "Third https://youtube.com/watch?v=g3",
                createdAt = 3_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        val msg2 =
            GroupMessage(
                id = UUID.randomUUID(),
                group = group,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Second https://reddit.com/r/androiddev/comments/g2",
                createdAt = 2_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        val withheldMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = group,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Held https://example.com/secret-draft",
                createdAt = 4_000L,
                delivery = GroupDelivery.WITHHELD,
            )
        val reactionMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = group,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = ChatFeatures.EVENT_BODY,
                createdAt = 5_000L,
                delivery = GroupDelivery.RECEIVED,
                features = ChatFeatures(reaction = MessageReaction(msg1.id, alice, 1, "👍")),
            )

        // Seed legacy group-message rows out of timestamp order (without group-history).
        vault.transaction {
            for (m in listOf(msg3, msg1, withheldMsg, msg2, reactionMsg)) {
                vault.put("group-message", "${m.group}/${m.id}", GroupsStore.bytes(m.json()))
            }
        }

        // Lazy group-history pagination returns strictly newest-first (excluding reaction).
        val pagedHistory = vault.transaction {
            GroupsStore.pageGroupHistoryInTransaction(vault, group, limit = 10)
        }
        assertEquals(
            listOf(withheldMsg.id, msg3.id, msg2.id, msg1.id),
            pagedHistory.map { it.second.id },
        )

        // Drawer backfill skips WITHHELD message and indexes msg3, msg2, msg1.
        val backfill = ChatMediaDrawerStore.backfillNextChunk(vault, ref)
        assertTrue(backfill.complete)
        assertEquals(3, backfill.state.totalCount)

        // Releasing WITHHELD -> RECEIVED indexes it cleanly.
        val released = withheldMsg.copy(delivery = GroupDelivery.RECEIVED)
        vault.transaction {
            vault.put(
                "group-message",
                "${released.group}/${released.id}",
                GroupsStore.bytes(released.json()),
            )
            ChatMediaDrawerStore.indexGroupMessageInTransaction(vault, released)
        }
        assertEquals(4, ChatMediaDrawerStore.readCounts(vault, ref).totalCount)

        // Blocked sender filtering hides bobBlocked's link in drawer reads.
        val visible =
            ChatMediaDrawerStore.pageEntries(vault, ref, blockedSenders = setOf(bobBlocked)).entries
        assertEquals(listOf(released.id, msg2.id, msg1.id), visible.map { it.messageId })
    }

    @Test
    fun atomicDeletionPurgesDirectGroupAndBlocksStaleBackfillResurrection() {
        val vault = CountingVaultStore()
        val peerA = UUID.randomUUID()
        val peerB = UUID.randomUUID()
        val groupA = UUID.randomUUID()
        val groupB = UUID.randomUUID()

        seedLegacyDirectMessage(
            vault,
            peerA,
            UUID.randomUUID(),
            10_000L,
            outgoing = false,
            text = "Peer A https://open.spotify.com/track/a1",
        )
        seedLegacyDirectMessage(
            vault,
            peerB,
            UUID.randomUUID(),
            11_000L,
            outgoing = false,
            text = "Peer B https://open.spotify.com/track/b1",
        )
        ChatMediaDrawerStore.backfillNextChunk(vault, ConversationRef.Direct(peerA))
        ChatMediaDrawerStore.backfillNextChunk(vault, ConversationRef.Direct(peerB))

        // 1:1 deleteConversationInTransaction purges peerA drawer rows atomically, preserving
        // peerB.
        vault.transaction { MessageRequests.deleteConversationInTransaction(vault, peerA) }
        val remainingDirectKeys = vault.rawKeys(ChatMediaDrawerStore.KIND_INDEX)
        assertTrue(
            remainingDirectKeys.none {
                it.startsWith("${ConversationRef.Direct(peerA).storageKey}/")
            }
        )
        assertTrue(
            remainingDirectKeys.any {
                it.startsWith("${ConversationRef.Direct(peerB).storageKey}/")
            }
        )
        assertNull(
            vault.rawValue(
                ChatMediaDrawerStore.KIND_COUNTS,
                ConversationRef.Direct(peerA).storageKey,
            )
        )
        assertEquals(
            1,
            ChatMediaDrawerStore.readCounts(vault, ConversationRef.Direct(peerB)).totalCount,
        )

        // Group derived index purge removes group-history + group-history-meta + drawer rows for
        // groupA only.
        vault.transaction {
            val mA =
                GroupMessage(
                    UUID.randomUUID(),
                    groupA,
                    1,
                    1,
                    vault.account,
                    "https://maps.google.com/?q=Cafe+A",
                    20_000L,
                    GroupDelivery.ACCEPTED,
                )
            val mB =
                GroupMessage(
                    UUID.randomUUID(),
                    groupB,
                    1,
                    1,
                    vault.account,
                    "https://maps.google.com/?q=Cafe+B",
                    21_000L,
                    GroupDelivery.ACCEPTED,
                )
            vault.put("group-message", "$groupA/${mA.id}", GroupsStore.bytes(mA.json()))
            vault.put("group-message", "$groupB/${mB.id}", GroupsStore.bytes(mB.json()))
            GroupsStore.recordGroupHistoryInTransaction(vault, groupA, mA.id, mA.createdAt)
            GroupsStore.recordGroupHistoryInTransaction(vault, groupB, mB.id, mB.createdAt)
            vault.put(GroupsStore.GROUP_HISTORY_META_KIND, groupA.toString(), byteArrayOf(1))
            vault.put(GroupsStore.GROUP_HISTORY_META_KIND, groupB.toString(), byteArrayOf(1))
            ChatMediaDrawerStore.indexGroupMessageInTransaction(vault, mA)
            ChatMediaDrawerStore.indexGroupMessageInTransaction(vault, mB)

            GroupsStore.purgeGroupDerivedIndexesInTransaction(vault, groupA)
        }
        assertTrue(vault.rawKeys(GroupsStore.GROUP_HISTORY_KIND).none { it.startsWith("$groupA/") })
        assertNull(vault.rawValue(GroupsStore.GROUP_HISTORY_META_KIND, groupA.toString()))
        assertNull(
            vault.rawValue(
                ChatMediaDrawerStore.KIND_COUNTS,
                ConversationRef.Group(groupA).storageKey,
            )
        )
        assertTrue(vault.rawKeys(GroupsStore.GROUP_HISTORY_KIND).any { it.startsWith("$groupB/") })
        assertEquals(
            1,
            ChatMediaDrawerStore.readCounts(vault, ConversationRef.Group(groupB)).totalCount,
        )

        // Stale backfill token captured before purgeAll refuses to resurrect deleted drawer rows!
        val staleToken = ChatMediaDrawerStore.currentPurgeToken()
        ChatMediaDrawerStore.purgeAll(vault)
        assertTrue(vault.rawKeys(ChatMediaDrawerStore.KIND_INDEX).isEmpty())
        assertTrue(vault.rawKeys(ChatMediaDrawerStore.KIND_COUNTS).isEmpty())
        assertTrue(vault.rawKeys(ChatMediaDrawerStore.KIND_HMAC_KEY).isEmpty())

        val staleResult =
            ChatMediaDrawerStore.backfillNextChunk(
                vault = vault,
                ref = ConversationRef.Direct(peerB),
                startedAtToken = staleToken,
            )
        assertTrue(staleResult.abortedByPurge)
        assertTrue(vault.rawKeys(ChatMediaDrawerStore.KIND_INDEX).isEmpty())
        assertTrue(vault.rawKeys(ChatMediaDrawerStore.KIND_COUNTS).isEmpty())
    }
}
