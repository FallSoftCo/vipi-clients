package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ConversationSearch
import co.fallsoft.vipi.chat.DigestCategory
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.chat.PeerTimezoneStore
import co.fallsoft.vipi.chat.SavedMessageStore
import co.fallsoft.vipi.chat.SearchMatchSource
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.TimelineDayEntry
import co.fallsoft.vipi.chat.buildDirectUnreadDigest
import co.fallsoft.vipi.chat.buildGroupUnreadDigest
import co.fallsoft.vipi.chat.buildTimelineEntries
import co.fallsoft.vipi.chat.filterSavedBookmarks
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.PhotoVisionAnchor
import co.fallsoft.vipi.immersion.PhotoVisionBox
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.immersion.PhotoVisionKind
import co.fallsoft.vipi.immersion.PhotoVisionMetadata
import co.fallsoft.vipi.immersion.PhotoVisionTag
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import co.fallsoft.vipi.media.VoiceTranscriptCache
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSegment
import java.util.Locale
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6A2AppTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        fun rawKeys(kind: String): List<String> =
            records.keys.filter { it.first == kind }.map { it.second }.sorted()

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
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            require(kind.matches(Regex("[a-z-]{1,48}")) && id.length in 1..512 && '\u0000' !in id)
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

    private fun fakeAttachment(kind: AttachmentKind, durationMs: Long? = null): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = kind,
            key = ByteArray(32) { 7 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 1024L,
                    ciphertextBytes = 1052L,
                    ciphertextSHA256 = "a".repeat(64),
                ),
            thumbnail =
                if (kind == AttachmentKind.VOICE) null
                else
                    MediaPart(
                        blobId = UUID.randomUUID(),
                        role = "thumbnail",
                        plaintextBytes = 256L,
                        ciphertextBytes = 284L,
                        ciphertextSHA256 = "b".repeat(64),
                    ),
            filename = if (kind == AttachmentKind.VOICE) "note.m4a" else "photo.jpg",
            contentType = if (kind == AttachmentKind.VOICE) "audio/mp4" else "image/jpeg",
            width = if (kind == AttachmentKind.VOICE) null else 800,
            height = if (kind == AttachmentKind.VOICE) null else 600,
            durationMillis = durationMs,
        )

    private fun seedDirectMessage(
        vault: InMemoryVaultStore,
        peer: UUID,
        id: UUID,
        ts: Long,
        outgoing: Boolean,
        text: String,
        attachments: List<AttachmentManifest> = emptyList(),
    ) {
        val kind = if (outgoing) "outgoing" else "incoming"
        val sender = if (outgoing) vault.account else peer
        val recipient = if (outgoing) peer else vault.account
        val stored =
            StoredChat(
                envelope = ChatEnvelope(id, sender, recipient, ts, 3, ByteArray(32) { 1 }),
                text = text,
                state = "delivered",
                attachments = attachments,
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
    fun peerTimezoneStoreEnforcesTrustGateDeduplicationTombstonesAndAtomicWipe() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val neverContactedPeer = UUID.randomUUID()
        val device = "dev-ios-1"

        // Default ON
        assertTrue(PeerTimezoneStore.isSharingEnabled(vault))

        // Untrusted message request: NEVER attaches outgoing hint AND NEVER reveals incoming hint
        val untrustedPayload = JSONObject().put("text", "hi")
        vault.transaction {
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                untrustedPayload,
                peer,
                device,
                UUID.randomUUID(),
                currentZoneId = "America/New_York",
                now = 10_000L,
            )
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 500L).put("tz", "Asia/Tokyo"),
                now = 10_000L,
            )
        }
        assertFalse(untrustedPayload.has(PeerTimezoneHint.FIELD_NAME))
        assertNull(PeerTimezoneStore.peerTimezone(vault, peer))

        // Accepting the message request does NOT retroactively surface an untrusted ingest
        // (untrusted Message Requests never persist peer timezone at ingest time);
        // receiving a hint after trust is established persists and reveals it.
        MessageRequests.accept(vault, peer)
        MessageRequests.accept(vault, neverContactedPeer)
        assertNull(PeerTimezoneStore.peerTimezone(vault, peer))
        vault.transaction {
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 500L).put("tz", "Asia/Tokyo"),
                now = 15_000L,
            )
        }
        assertEquals(
            PeerTimezoneHint(1, 500L, "Asia/Tokyo"),
            PeerTimezoneStore.peerTimezone(vault, peer),
        )

        val msg1 = UUID.randomUUID()
        val p1 = JSONObject().put("text", "hello")
        vault.transaction {
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                p1,
                peer,
                device,
                msg1,
                currentZoneId = "America/New_York",
                now = 20_000L,
            )
        }
        val hint1 = p1.optJSONObject(PeerTimezoneHint.FIELD_NAME)
        assertNotNull(hint1)
        assertEquals(1, hint1!!.getInt("version"))
        assertEquals("America/New_York", hint1.getString("tz"))
        val rev1 = hint1.getLong("revision")
        assertTrue(rev1 >= 20_000L)

        // Confirm delivery -> next message in same timezone deduplicates (does not re-attach)
        vault.transaction {
            PeerTimezoneStore.recordOutgoingStatusInTransaction(vault, msg1, "delivered")
        }
        val p2 = JSONObject().put("text", "second")
        vault.transaction {
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                p2,
                peer,
                device,
                UUID.randomUUID(),
                currentZoneId = "America/New_York",
                now = 25_000L,
            )
        }
        assertFalse(p2.has(PeerTimezoneHint.FIELD_NAME))

        // Opting out bumps revision, emits tombstone {"version":1,"revision":...,"tz":null}
        // to peer who received active hint, and does NOT emit tombstone to neverContactedPeer
        PeerTimezoneStore.setSharingEnabled(vault, enabled = false, now = 30_000L)
        assertFalse(PeerTimezoneStore.isSharingEnabled(vault))

        val untouchedPayload = JSONObject().put("text", "first to new friend")
        val msgTombstone = UUID.randomUUID()
        val tombstonePayload = JSONObject().put("text", "bye tz")
        vault.transaction {
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                untouchedPayload,
                neverContactedPeer,
                "dev-2",
                UUID.randomUUID(),
                currentZoneId = "America/New_York",
                now = 31_000L,
            )
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                tombstonePayload,
                peer,
                device,
                msgTombstone,
                currentZoneId = "America/New_York",
                now = 31_000L,
            )
        }
        assertFalse(untouchedPayload.has(PeerTimezoneHint.FIELD_NAME))
        val tombstoneJson = tombstonePayload.optJSONObject(PeerTimezoneHint.FIELD_NAME)
        assertNotNull(tombstoneJson)
        assertEquals(1, tombstoneJson!!.getInt("version"))
        assertTrue(tombstoneJson.getLong("revision") > rev1)
        assertTrue(tombstoneJson.isNull("tz"))

        // Delivery confirmation of tombstone purges the sent tracking row cleanly
        vault.transaction {
            PeerTimezoneStore.recordOutgoingStatusInTransaction(vault, msgTombstone, "read")
        }
        assertTrue(vault.rawKeys(PeerTimezoneStore.KIND_SENT).isEmpty())

        // Incoming peer tombstone clears peer timezone and blocks stale older revisions
        vault.transaction {
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 600L).put("tz", JSONObject.NULL),
                now = 40_000L,
            )
            // Stale older revision (550 < 600) must be ignored
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 550L).put("tz", "Europe/London"),
                now = 41_000L,
            )
        }
        assertNull(PeerTimezoneStore.peerTimezone(vault, peer))

        // Expired tombstone purges cleanly after retention window
        val purged = vault.transaction {
            PeerTimezoneStore.purgeExpiredTombstonesInTransaction(
                vault,
                now = 40_000L + PeerTimezoneStore.TOMBSTONE_RETENTION_MS + 1L,
            )
        }
        assertEquals(1, purged)
        assertTrue(vault.rawKeys(PeerTimezoneStore.KIND_PEER).isEmpty())

        // Re-populate peer timezone and verify atomic wipe on conversation delete
        vault.transaction {
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 700L).put("tz", "Europe/Paris"),
                now = 50_000L,
            )
        }
        assertEquals("Europe/Paris", PeerTimezoneStore.peerTimezone(vault, peer)?.tz)
        MessageRequests.deleteConversation(vault, peer)
        assertTrue(vault.rawKeys(PeerTimezoneStore.KIND_PEER).isEmpty())
        assertTrue(vault.rawKeys(PeerTimezoneStore.KIND_SENT).isEmpty())
    }

    @Test
    fun silentFlagRoundTripsThroughDraftStoredChatAndRoutedMessageWireJson() {
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val env =
            ChatEnvelope(msgId, UUID.randomUUID(), peer, 1_760_000_000_000L, 3, ByteArray(16) { 9 })

        val silentDraft = DraftChat(msgId, peer, "Quiet hello", 1_760_000_000_000L, silent = true)
        assertTrue(DraftChat.parse(silentDraft.encode()).silent)

        val normalDraft = DraftChat(msgId, peer, "Normal hello", 1_760_000_000_000L, silent = false)
        assertFalse(DraftChat.parse(normalDraft.encode()).silent)

        val silentStored = StoredChat(env, "Quiet hello", "sent", silent = true)
        assertTrue(StoredChat.parse(silentStored.encode()).silent)

        val silentRouted = RoutedMessage(env, UUID.randomUUID(), UUID.randomUUID(), silent = true)
        val silentJson = silentRouted.sendJSON()
        assertTrue(silentJson.getBoolean("silent"))

        val normalRouted = RoutedMessage(env, UUID.randomUUID(), UUID.randomUUID(), silent = false)
        assertFalse(normalRouted.sendJSON().has("silent"))
    }

    @Test
    fun savedMessageStoreSupportsBookmarksRemindersBlockedFilteringAndAtomicPurge() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val directRef = ConversationRef.Direct(peer)
        val groupId = UUID.randomUUID()
        val groupRef = ConversationRef.Group(groupId)
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val blockedSender = UUID.randomUUID()
        val goodSender = UUID.randomUUID()

        // Toggle save ON and verify persistence
        assertTrue(
            SavedMessageStore.toggleSave(
                vault,
                directRef,
                m1,
                peer,
                "Café meeting notes",
                1_000L,
                5_000L,
            )
        )
        assertTrue(SavedMessageStore.isSaved(vault, directRef, m1))
        assertEquals(setOf(m1), SavedMessageStore.savedMessageIds(vault, directRef))

        // Reminder on non-bookmarked message m2 does NOT pollute saved bookmarks
        SavedMessageStore.setReminder(
            vault,
            directRef,
            m2,
            peer,
            "Reply later",
            2_000L,
            reminderAtMs = 99_000L,
            nowMs = 6_000L,
        )
        assertFalse(SavedMessageStore.isSaved(vault, directRef, m2))
        assertEquals(1, SavedMessageStore.savedCount(vault, directRef))
        assertEquals(99_000L, SavedMessageStore.read(vault, directRef, m2)?.reminderAtMs)

        // Filter bookmarks offline with diacritic folding
        val filtered =
            filterSavedBookmarks(SavedMessageStore.listSaved(vault, directRef), "cafe") { "Maya" }
        assertEquals(1, filtered.size)
        assertEquals(m1.toString(), filtered.first().messageId)

        // Clearing reminder on non-bookmarked message deletes row cleanly
        SavedMessageStore.clearReminder(vault, directRef, m2)
        assertNull(SavedMessageStore.read(vault, directRef, m2))

        // Group bookmarks filter blocked senders and purge atomically on group leave
        val gm1 = UUID.randomUUID()
        val gm2 = UUID.randomUUID()
        SavedMessageStore.save(
            vault,
            groupRef,
            gm1,
            goodSender,
            "Airport gate B12",
            1_000L,
            10_000L,
        )
        SavedMessageStore.save(vault, groupRef, gm2, blockedSender, "Spam message", 2_000L, 11_000L)
        val visibleGroup = SavedMessageStore.listSaved(vault, groupRef, setOf(blockedSender))
        assertEquals(1, visibleGroup.size)
        assertEquals(gm1.toString(), visibleGroup.first().messageId)

        // Atomic purge on 1:1 delete removes direct saved messages but preserves group saved
        // messages
        MessageRequests.deleteConversation(vault, peer)
        assertTrue(SavedMessageStore.listSaved(vault, directRef).isEmpty())
        assertEquals(2, SavedMessageStore.listSaved(vault, groupRef).size)

        // Atomic purge on group leave removes group saved messages
        vault.transaction { GroupsStore.purgeGroupDerivedIndexesInTransaction(vault, groupId) }
        assertTrue(SavedMessageStore.listSaved(vault, groupRef).isEmpty())
        assertTrue(vault.rawKeys(SavedMessageStore.VAULT_KIND).isEmpty())
    }

    @Test
    fun conversationSearchMatchesPhotoLabelsOcrLinksServicesTranscriptsAndTranslationsOffline() {
        val vault = InMemoryVaultStore()
        val self = vault.account
        val peer = UUID.randomUUID()

        val photoAtt = fakeAttachment(AttachmentKind.PHOTO)
        val voiceAtt = fakeAttachment(AttachmentKind.VOICE, durationMs = 24_000L)

        // Populate encrypted offline caches
        PhotoVisionCache.write(
            vault,
            photoAtt.id.toString(),
            PhotoVisionMetadata(
                engine = PhotoVisionMetadata.ENGINE_OCR_ONLY,
                generatedAtEpochMs = 1_000L,
                tags =
                    listOf(
                        PhotoVisionTag(
                            id = "obj-1",
                            kind = PhotoVisionKind.OBJECT,
                            label = "espresso",
                            score = 92,
                            bbox = PhotoVisionBox(10, 10, 200, 200),
                            anchor = PhotoVisionAnchor(100, 100),
                        ),
                        PhotoVisionTag(
                            id = "txt-1",
                            kind = PhotoVisionKind.TEXT,
                            label = "Shibuya Station Exit 8",
                            score = 96,
                            bbox = PhotoVisionBox(20, 20, 400, 120),
                            anchor = PhotoVisionAnchor(200, 70),
                            script = "Latn",
                        ),
                    ),
            ),
        )
        VoiceTranscriptCache.write(
            vault,
            voiceAtt.id.toString(),
            VoiceTranscriptMetadata(
                engine = "android-ondevice",
                languageCode = "en",
                localeIdentifier = "en-US",
                audioDurationMs = 24_000L,
                fullText = "Bring the umbrella to the museum tonight",
                segments =
                    listOf(
                        VoiceTranscriptSegment(
                            index = 0,
                            text = "Bring the umbrella to the museum tonight",
                            startMs = 0L,
                            durationMs = 4_000L,
                        )
                    ),
                generatedAtEpochMs = 1_000L,
            ),
        )
        vault.transaction {
            val cachedTranslation =
                FullMessageTranslation(
                    original = "Nos vemos mañana",
                    inputLanguage = "es",
                    practiceLanguage = "es",
                    meaningLanguage = "en",
                    practiceText = "Nos vemos mañana",
                    meaningText = "See you tomorrow at the bakery",
                )
            vault.put(
                "incremental-message",
                "k-1",
                cachedTranslation.json().toString().toByteArray(Charsets.UTF_8),
            )
        }

        val mPhoto = UUID.randomUUID()
        val mLinkPreview = UUID.randomUUID()
        val mSpotify = UUID.randomUUID()
        val mMaps = UUID.randomUUID()
        val mVoice = UUID.randomUUID()
        val mTrans = UUID.randomUUID()

        val directMessages =
            listOf(
                ChatItem(
                    id = mPhoto,
                    peer = peer,
                    text = "Photo",
                    createdAt = 1_000L,
                    outgoing = false,
                    state = "delivered",
                    cursor = "c1",
                    attachments = listOf(photoAtt),
                ),
                ChatItem(
                    id = mLinkPreview,
                    peer = peer,
                    text = "Check this out https://example.org/ramen",
                    createdAt = 2_000L,
                    outgoing = false,
                    state = "delivered",
                    cursor = "c2",
                    features =
                        ChatFeatures(
                            preview =
                                LinkSnapshot(
                                    url = "https://example.org/ramen",
                                    title = "Best Ramen Guide",
                                )
                        ),
                ),
                ChatItem(
                    id = mSpotify,
                    peer = peer,
                    text = "https://open.spotify.com/track/7GhIk7Il098yCjg4BQjzvb",
                    createdAt = 3_000L,
                    outgoing = true,
                    state = "sent",
                    cursor = "c3",
                ),
                ChatItem(
                    id = mMaps,
                    peer = peer,
                    text = "Here is the pin https://maps.google.com/?q=35.6595,139.7004",
                    createdAt = 4_000L,
                    outgoing = false,
                    state = "delivered",
                    cursor = "c4",
                ),
                ChatItem(
                    id = mVoice,
                    peer = peer,
                    text = "Voice message",
                    createdAt = 5_000L,
                    outgoing = false,
                    state = "delivered",
                    cursor = "c5",
                    attachments = listOf(voiceAtt),
                ),
                ChatItem(
                    id = mTrans,
                    peer = peer,
                    text = "Nos vemos mañana",
                    createdAt = 6_000L,
                    outgoing = false,
                    state = "delivered",
                    cursor = "c6",
                ),
            )

        // Photo OBJECT label match
        val objHits =
            ConversationSearch.searchDirectMessages(vault, "espresso", directMessages, self, peer)
        assertEquals(listOf(mPhoto), objHits.map { it.messageId })
        assertEquals(SearchMatchSource.PHOTO_LABEL, objHits.first().source)

        // Photo OCR text match
        val ocrHits =
            ConversationSearch.searchDirectMessages(vault, "shibuya", directMessages, self, peer)
        assertEquals(listOf(mPhoto), ocrHits.map { it.messageId })
        assertEquals(SearchMatchSource.PHOTO_OCR, ocrHits.first().source)

        // LinkSnapshot title & host match
        val previewHits =
            ConversationSearch.searchDirectMessages(
                vault,
                "ramen guide",
                directMessages,
                self,
                peer,
            )
        assertEquals(listOf(mLinkPreview), previewHits.map { it.messageId })
        assertEquals(SearchMatchSource.LINK_PREVIEW, previewHits.first().source)

        // SmartLinkClassifier service names ("spotify", "maps", "music")
        val musicHits =
            ConversationSearch.searchDirectMessages(vault, "music", directMessages, self, peer)
        assertEquals(listOf(mSpotify), musicHits.map { it.messageId })
        assertEquals(SearchMatchSource.LINK_SERVICE, musicHits.first().source)

        val placeHits =
            ConversationSearch.searchDirectMessages(vault, "places", directMessages, self, peer)
        assertEquals(listOf(mMaps), placeHits.map { it.messageId })
        assertEquals(SearchMatchSource.LINK_SERVICE, placeHits.first().source)

        // VoiceTranscriptCache match
        val voiceHits =
            ConversationSearch.searchDirectMessages(vault, "umbrella", directMessages, self, peer)
        assertEquals(listOf(mVoice), voiceHits.map { it.messageId })
        assertEquals(SearchMatchSource.VOICE_TRANSCRIPT, voiceHits.first().source)

        // Cached bilingual translation match
        val transHits =
            ConversationSearch.searchDirectMessages(vault, "bakery", directMessages, self, peer)
        assertEquals(listOf(mTrans), transHits.map { it.messageId })
        assertEquals(SearchMatchSource.TRANSLATION, transHits.first().source)

        // Group search matches SmartLinkClassifier YouTube & skips withheld + reaction messages
        val g1 = UUID.randomUUID()
        val gWithheld = UUID.randomUUID()
        val gReaction = UUID.randomUUID()
        val groupMessages =
            listOf(
                GroupMessage(
                    id = g1,
                    group = UUID.randomUUID(),
                    epoch = 1,
                    membershipRevision = 1,
                    sender = peer,
                    text = "Watch https://youtu.be/abc123",
                    createdAt = 1_000L,
                    delivery = GroupDelivery.RECEIVED,
                ),
                GroupMessage(
                    id = gWithheld,
                    group = UUID.randomUUID(),
                    epoch = 1,
                    membershipRevision = 1,
                    sender = peer,
                    text = "Watch https://youtu.be/secret",
                    createdAt = 2_000L,
                    delivery = GroupDelivery.WITHHELD,
                ),
                GroupMessage(
                    id = gReaction,
                    group = UUID.randomUUID(),
                    epoch = 1,
                    membershipRevision = 1,
                    sender = peer,
                    text = "youtube",
                    createdAt = 3_000L,
                    delivery = GroupDelivery.RECEIVED,
                    features = ChatFeatures(reaction = MessageReaction(g1, peer, 1, "👍")),
                ),
            )
        val ytHits = ConversationSearch.searchGroupMessages(vault, "youtube", groupMessages)
        assertEquals(listOf(g1), ytHits.map { it.messageId })
        assertEquals(SearchMatchSource.LINK_SERVICE, ytHits.first().source)
    }

    @Test
    fun voicePlaybackResumeStoreEnforcesDurationCapPurgeAndDeletionEpoch() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val shortAtt = fakeAttachment(AttachmentKind.VOICE, durationMs = 12_000L)
        val longAtt = fakeAttachment(AttachmentKind.VOICE, durationMs = 45_000L)

        // Short voice notes (< 15s) are never persisted
        assertFalse(
            VoicePlaybackResumeStore.savePosition(vault, shortAtt.id.toString(), 6_000L, 12_000L)
        )
        assertEquals(
            0L,
            VoicePlaybackResumeStore.readPosition(vault, shortAtt.id.toString(), 12_000L),
        )

        // Long voice notes (>= 15s) persist and restore mid-note positions
        val tokenBeforeDelete = VoicePlaybackResumeStore.currentDeletionToken()
        assertTrue(
            VoicePlaybackResumeStore.savePosition(
                vault,
                longAtt.id.toString(),
                18_500L,
                45_000L,
                nowMs = 1_000L,
            )
        )
        assertEquals(
            18_500L,
            VoicePlaybackResumeStore.readPosition(vault, longAtt.id.toString(), 45_000L),
        )

        // Seed message with longAtt, then atomically delete conversation -> resume entry wiped
        seedDirectMessage(
            vault,
            peer,
            UUID.randomUUID(),
            1_000L,
            outgoing = false,
            text = "Voice",
            attachments = listOf(longAtt),
        )
        MessageRequests.deleteConversation(vault, peer)
        assertEquals(
            0L,
            VoicePlaybackResumeStore.readPosition(vault, longAtt.id.toString(), 45_000L),
        )

        // Stale pause callback using token captured before delete MUST NOT resurrect entry
        assertFalse(
            VoicePlaybackResumeStore.savePosition(
                vault,
                longAtt.id.toString(),
                22_000L,
                45_000L,
                nowMs = 2_000L,
                startedAtToken = tokenBeforeDelete,
            )
        )
        assertEquals(
            0L,
            VoicePlaybackResumeStore.readPosition(vault, longAtt.id.toString(), 45_000L),
        )

        // Bounded eviction keeps at most MAX_ENTRIES (200)
        for (i in 1..(VoicePlaybackResumeStore.MAX_ENTRIES + 5)) {
            assertTrue(
                VoicePlaybackResumeStore.savePosition(
                    vault,
                    "voice-$i",
                    10_000L,
                    30_000L,
                    nowMs = i.toLong(),
                )
            )
        }
        assertEquals(
            VoicePlaybackResumeStore.MAX_ENTRIES,
            vault.rawKeys(VoicePlaybackResumeStore.VAULT_KIND).size,
        )
        // Oldest entries (1..5) evicted, newest kept
        assertEquals(0L, VoicePlaybackResumeStore.readPosition(vault, "voice-1", 30_000L))
        assertEquals(10_000L, VoicePlaybackResumeStore.readPosition(vault, "voice-205", 30_000L))
    }

    @Test
    fun unreadDigestProjectionIntegratesWithTimelineDividerInDirectAndGroupChats() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val photoAtt = fakeAttachment(AttachmentKind.PHOTO)
        val voiceAtt = fakeAttachment(AttachmentKind.VOICE, durationMs = 20_000L)

        val directMessages =
            (1..20).map { i ->
                val id = UUID.randomUUID()
                val isReply = i == 6
                val text = if (i == 7) "Check https://open.spotify.com/track/xyz" else "Msg $i"
                ChatItem(
                    id = id,
                    peer = peer,
                    text = text,
                    createdAt = 1_760_000_000_000L + i * 1_000L,
                    outgoing = i <= 3,
                    state = "delivered",
                    cursor = "c-$i",
                    attachments =
                        when (i) {
                            8 -> listOf(photoAtt)
                            9 -> listOf(voiceAtt)
                            else -> emptyList()
                        },
                    features =
                        if (isReply)
                            ChatFeatures(
                                reply = MessageQuote(UUID.randomUUID(), self, "text", "Earlier")
                            )
                        else ChatFeatures.EMPTY,
                )
            }

        val digest = buildDirectUnreadDigest(directMessages, unreadCount = 16, selfAccountId = self)
        assertNotNull(digest)
        assertEquals(16, digest!!.totalUnread)
        // Incoming messages are indices 4..20 (17 total); trailing 16 unread starts at index 5
        // (directMessages[4])
        assertEquals(directMessages[4].id.toString(), digest.firstUnreadMessageId)
        assertEquals(
            setOf(
                DigestCategory.REPLIES_TO_YOU,
                DigestCategory.LINKS_AND_PLACES,
                DigestCategory.PHOTOS,
                DigestCategory.VOICE_NOTES,
            ),
            digest.rows.map { it.category }.toSet(),
        )

        // Verify TimelineDayEntries places UnreadDigestEntry immediately before first unread
        // message
        val entries =
            buildTimelineEntries(directMessages, { it.createdAt }, { it.id }, unreadDigest = digest)
        val digestIdx = entries.indexOfFirst { it is TimelineDayEntry.UnreadDigestEntry }
        assertTrue(digestIdx >= 0)
        val nextEntry = entries[digestIdx + 1] as TimelineDayEntry.Message<ChatItem>
        assertEquals(directMessages[4].id, nextEntry.item.id)

        // Group projection respects readMessageIds
        val groupId = UUID.randomUUID()
        val groupMsgs =
            (1..16).map { i ->
                GroupMessage(
                    id = UUID.randomUUID(),
                    group = groupId,
                    epoch = 1,
                    membershipRevision = 1,
                    sender = peer,
                    text = if (i == 2) "Look https://maps.google.com/?q=Tokyo" else "Group msg $i",
                    createdAt = 1_760_000_000_000L + i * 1_000L,
                    delivery = GroupDelivery.RECEIVED,
                )
            }
        assertNull(
            buildGroupUnreadDigest(
                groupMsgs,
                readMessageIds = setOf(groupMsgs[0].id, groupMsgs[1].id),
                self,
            )
        )
        val groupDigest =
            buildGroupUnreadDigest(groupMsgs, readMessageIds = setOf(groupMsgs[0].id), self)
        assertNotNull(groupDigest)
        assertEquals(15, groupDigest!!.totalUnread)
        assertEquals(groupMsgs[1].id.toString(), groupDigest.firstUnreadMessageId)
    }
}
