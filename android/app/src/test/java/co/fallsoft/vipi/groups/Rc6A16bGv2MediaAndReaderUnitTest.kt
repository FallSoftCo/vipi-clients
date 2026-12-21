package co.fallsoft.vipi.groups

import co.fallsoft.vipi.TestVaultStore
import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.hasMediaOnlyPlaceholder
import co.fallsoft.vipi.chat.hasPhotoOnlyPlaceholder
import co.fallsoft.vipi.chat.hasVideoOnlyPlaceholder
import co.fallsoft.vipi.chat.hasVoiceOnlyPlaceholder
import co.fallsoft.vipi.chat.isMediaOnlyPlaceholder
import co.fallsoft.vipi.immersion.ImmersionBrowserSpeechExtractor
import co.fallsoft.vipi.immersion.ImmersionBrowserTranslator
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.ReaderArticle
import co.fallsoft.vipi.immersion.ReaderParagraph
import co.fallsoft.vipi.immersion.ReaderParagraphKind
import co.fallsoft.vipi.immersion.ReaderParagraphStatus
import co.fallsoft.vipi.immersion.ReaderTranslationUpdate
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused regression tests for RC6-A16b:
 * 1. GV2 `handleSkdmRequested` returns `false` on blocked (provider or vault), self, non-V2, and
 *    undelivered responses, and returns `true` only when an SKDM is genuinely delivered.
 * 2. Media-only placeholder guards match uncaptioned voice/photo/video (including `pt-PT`
 *    `"Fotografia"` and Android/iOS Japanese `"動画"`/`"ビデオ"`), reject plain text with no attachment,
 *    and block `GroupSafetyFilter.shouldAutoplay` and `isMediaOnlyPlaceholder` warm / replay
 *    entries.
 * 3. Reader Mode per-paragraph language detection keeps French/Russian/Arabic intact when only
 *    `en->es` is ready, preserves Spanish when `target == es`, translates English and short
 *    uncertain strings cleanly, translates French when `fr->es` is ready, and keys cache entries on
 *    the effective source language.
 */
class Rc6A16bGv2MediaAndReaderUnitTest {

    private class SimpleGcmBackend(
        private val vault: TestVaultStore,
        private val hasSession: Boolean = true,
    ) : GroupsV2CryptoBackend {
        override val localDeviceId: UUID = UUID.randomUUID()
        private val rng = SecureRandom()
        private val chainCounter = AtomicInteger(0)
        private val localKeys = HashMap<UUID, Pair<Int, ByteArray>>()

        private fun uuidBytes(id: UUID): ByteArray =
            ByteBuffer.allocate(16)
                .putLong(id.mostSignificantBits)
                .putLong(id.leastSignificantBits)
                .array()

        override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
            localKeys.containsKey(groupId)

        override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
            localKeys.remove(groupId)
        }

        override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray {
            val state =
                localKeys.getOrPut(groupId) {
                    val key = ByteArray(32).also(rng::nextBytes)
                    chainCounter.incrementAndGet() to key
                }
            return ByteBuffer.allocate(52)
                .put(uuidBytes(groupId))
                .putInt(state.first)
                .put(state.second)
                .array()
        }

        override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray {
            val (chainId, key) = requireNotNull(localKeys[groupId])
            val iv = ByteArray(12).also(rng::nextBytes)
            val aad = uuidBytes(groupId)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plaintext)
            return ByteBuffer.allocate(20 + iv.size + ct.size)
                .put(aad)
                .putInt(chainId)
                .put(iv)
                .put(ct)
                .array()
        }

        override fun decryptBroadcastInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            ciphertext: ByteArray,
        ): BroadcastDecryptResult = BroadcastDecryptResult.Invalid("unused")

        override fun processSenderKeyDistributionInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            skdmBytes: ByteArray,
        ) = Unit

        override fun containsPeerSessionInTransaction(peerId: UUID): Boolean = hasSession

        override fun hasPeerSession(peerId: UUID): Boolean = hasSession

        override fun deletePeerSessionInTransaction(peerId: UUID) = Unit

        override fun establishGroupPeer(
            peer: UUID,
            requestID: UUID,
            response: JSONObject,
            autoAcceptUnverifiedChange: Boolean,
        ) = Unit

        override fun sealPairwiseInTransaction(
            peerId: UUID,
            plaintext: ByteArray,
        ): Pair<Int, ByteArray> = 3 to Base64.getEncoder().encode(plaintext)

        override fun openPairwiseInTransaction(
            peerId: UUID,
            cipherType: Int,
            ciphertext: ByteArray,
        ): ByteArray = ciphertext
    }

    private fun attachment(kind: AttachmentKind): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = kind,
            key = ByteArray(32) { 7 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 100L,
                    ciphertextBytes = 128L,
                    ciphertextSHA256 = "b".repeat(64),
                ),
            thumbnail = null,
            filename =
                when (kind) {
                    AttachmentKind.PHOTO -> "photo.jpg"
                    AttachmentKind.VIDEO -> "clip.mp4"
                    AttachmentKind.VOICE -> "note.m4a"
                    else -> "file.bin"
                },
            contentType =
                when (kind) {
                    AttachmentKind.PHOTO -> "image/jpeg"
                    AttachmentKind.VIDEO -> "video/mp4"
                    AttachmentKind.VOICE -> "audio/mp4"
                    else -> "application/octet-stream"
                },
        )

    @Test
    fun handleSkdmRequestedReturnsFalseOnBlockedSelfNonV2AndSkippedDelivery() = runBlocking {
        val groupId = UUID.randomUUID()
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val charlieId = UUID.randomUUID()
        val aliceDevice = DeviceCredential(UUID.randomUUID(), "s".repeat(43))
        val bobDeviceId = UUID.randomUUID()
        val charlieDeviceId = UUID.randomUUID()
        val vault = TestVaultStore(aliceId)
        val store = GroupsStore(vault)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, SimpleGcmBackend(vault))

        val v2Group =
            GroupSnapshot(
                id = groupId,
                title = "Trip",
                epoch = 2,
                state = "active",
                members =
                    listOf(
                        GroupMember(aliceId, "Alice", "alice", GroupRole.OWNER, 1, aliceDevice.id),
                        GroupMember(bobId, "Bob", "bob", GroupRole.MEMBER, 1, bobDeviceId),
                        GroupMember(
                            charlieId,
                            "Charlie",
                            "charlie",
                            GroupRole.MEMBER,
                            1,
                            charlieDeviceId,
                        ),
                    ),
                invitations = emptyList(),
                protocolVersion = GroupProtocolNegotiation.PROTOCOL_V2,
            )
        val v1Group = v2Group.copy(protocolVersion = 1)
        store.save(v2Group)
        vault.transaction {
            vault.put("peer-device", bobId.toString(), bobDeviceId.toString().toByteArray())
            vault.put("peer-device", charlieId.toString(), charlieDeviceId.toString().toByteArray())
        }

        val detailCalls = AtomicInteger(0)
        val skdmCalls = AtomicInteger(0)
        var deliverTarget: UUID? = null
        val transport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "GET" && path == "/v1/groups/$groupId") {
                        detailCalls.incrementAndGet()
                        return JSONObject()
                            .put("unchanged", true)
                            .put("id", groupId.toString())
                            .put("epoch", v2Group.epoch)
                            .put("protocol_version", v2Group.protocolVersion)
                            .put("member_count", 3)
                    }
                    if (method == "POST" && path == "/v1/groups/$groupId/skdm") {
                        skdmCalls.incrementAndGet()
                        val target = deliverTarget
                        return JSONObject()
                            .put("group_id", groupId.toString())
                            .put("epoch", v2Group.epoch)
                            .put(
                                "delivered",
                                JSONArray().apply { if (target != null) put(target.toString()) },
                            )
                            .put(
                                "skipped_blocked",
                                JSONArray().apply { if (target == null) put(bobId.toString()) },
                            )
                            .put("skipped_stale_device", JSONArray())
                    }
                    throw AssertionError("Unexpected request: $method $path")
                }
            }

        val coordinator =
            GroupsV2Coordinator(
                account = aliceId,
                api = GroupsAPI(transport, aliceDevice),
                store = store,
                membership = membership,
                senderKeys = senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )

        // Self target and non-V2 groups must fail fast with zero network traffic.
        assertFalse(coordinator.handleSkdmRequested(v2Group, aliceId))
        assertFalse(coordinator.handleSkdmRequested(v1Group, bobId))
        assertEquals(0, detailCalls.get())
        assertEquals(0, skdmCalls.get())

        // In-memory blockedPeers must fail fast with zero network traffic.
        assertFalse(coordinator.handleSkdmRequested(v2Group, bobId, blockedPeers = setOf(bobId)))
        assertEquals(0, detailCalls.get())
        assertEquals(0, skdmCalls.get())

        // Vault-persisted block must fail fast with zero network traffic.
        vault.transaction { vault.put("blocked", bobId.toString(), byteArrayOf(1)) }
        assertFalse(coordinator.handleSkdmRequested(v2Group, bobId, blockedPeers = emptySet()))
        assertEquals(0, detailCalls.get())
        assertEquals(0, skdmCalls.get())

        // Unblocked, but relay skipped delivery -> returns false (must NOT claim resync succeeded).
        vault.transaction { vault.remove("blocked", bobId.toString()) }
        deliverTarget = null
        assertFalse(coordinator.handleSkdmRequested(v2Group, bobId))
        assertEquals(1, skdmCalls.get())

        // Relay actually delivers SKDM -> returns true.
        deliverTarget = charlieId
        assertTrue(coordinator.handleSkdmRequested(v2Group, charlieId))
        assertEquals(2, skdmCalls.get())
    }

    @Test
    fun mediaOnlyPlaceholderGuardsVoicePhotoVideoAndBlocksAutoplayAndWarm() {
        val photo = attachment(AttachmentKind.PHOTO)
        val photo2 = attachment(AttachmentKind.PHOTO)
        val video = attachment(AttachmentKind.VIDEO)
        val voice = attachment(AttachmentKind.VOICE)
        val groupId = UUID.randomUUID()
        val peerId = UUID.randomUUID()

        fun chatItem(text: String, attachments: List<AttachmentManifest>) =
            ChatItem(
                id = UUID.randomUUID(),
                peer = peerId,
                text = text,
                createdAt = 1L,
                outgoing = false,
                state = "received",
                cursor = "1",
                attachments = attachments,
            )

        fun groupMsg(text: String, attachments: List<AttachmentManifest>) =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peerId,
                text = text,
                createdAt = 1L,
                delivery = GroupDelivery.RECEIVED,
                attachments = attachments,
            )

        assertTrue(chatItem("Voice message", listOf(voice)).hasVoiceOnlyPlaceholder)
        assertTrue(chatItem("Voice message", listOf(voice)).hasMediaOnlyPlaceholder)
        assertTrue(chatItem("Photo", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertTrue(chatItem("Foto", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertTrue(chatItem("Fotografia", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertTrue(chatItem("Photo", listOf(photo, photo2)).hasPhotoOnlyPlaceholder)
        assertTrue(chatItem("Video", listOf(video)).hasVideoOnlyPlaceholder)
        assertTrue(chatItem("Vídeo", listOf(video)).hasVideoOnlyPlaceholder)
        assertTrue(chatItem("動画", listOf(video)).hasVideoOnlyPlaceholder)
        assertTrue(chatItem("ビデオ", listOf(video)).hasVideoOnlyPlaceholder)
        assertTrue(chatItem("Video", listOf(video)).hasMediaOnlyPlaceholder)

        // Plain text literally saying "Photo"/"Video"/"Voice message" with no attachment must stay.
        assertFalse(chatItem("Photo", emptyList()).hasMediaOnlyPlaceholder)
        assertFalse(chatItem("Video", emptyList()).hasMediaOnlyPlaceholder)
        assertFalse(chatItem("Voice message", emptyList()).hasMediaOnlyPlaceholder)
        assertFalse(chatItem("Fotografia", emptyList()).hasMediaOnlyPlaceholder)
        // Mixed attachments or real captions must NOT be skipped.
        assertFalse(chatItem("Photo", listOf(photo, video)).hasMediaOnlyPlaceholder)
        assertFalse(chatItem("Sunset from the ferry!", listOf(photo)).hasMediaOnlyPlaceholder)
        assertFalse(isMediaOnlyPlaceholder("Photo", listOf(video)))
        assertTrue(isMediaOnlyPlaceholder("Fotografia", listOf(photo)))

        // GroupMessage parity + GroupSafetyFilter.shouldAutoplay guard.
        val groupVoice = groupMsg("Voice message", listOf(voice))
        val groupPhotoPt = groupMsg("Fotografia", listOf(photo))
        val groupVideo = groupMsg("Vídeo", listOf(video))
        val groupTextPhoto = groupMsg("Photo", emptyList())
        val groupCaption = groupMsg("Sunset from the ferry!", listOf(photo))

        assertTrue(groupVoice.hasMediaOnlyPlaceholder)
        assertTrue(groupPhotoPt.hasMediaOnlyPlaceholder)
        assertTrue(groupVideo.hasMediaOnlyPlaceholder)
        assertFalse(groupTextPhoto.hasMediaOnlyPlaceholder)
        assertFalse(groupCaption.hasMediaOnlyPlaceholder)

        assertFalse(GroupSafetyFilter.shouldAutoplay(groupVoice, groupId, emptySet()))
        assertFalse(GroupSafetyFilter.shouldAutoplay(groupPhotoPt, groupId, emptySet()))
        assertFalse(GroupSafetyFilter.shouldAutoplay(groupVideo, groupId, emptySet()))
        assertTrue(GroupSafetyFilter.shouldAutoplay(groupTextPhoto, groupId, emptySet()))
        assertTrue(GroupSafetyFilter.shouldAutoplay(groupCaption, groupId, emptySet()))
    }

    @Test
    fun readerModeRoutesPerParagraphByDetectedLanguageAndKeysCacheByEffectiveSource() =
        runBlocking {
            val readyPairs = mutableSetOf("en" to "es")
            val translateCalls = mutableListOf<Triple<String, String, String>>()
            val translator =
                object : LanguageTranslation {
                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override suspend fun isReady(source: String, target: String): Boolean =
                        (source to target) in readyPairs

                    override suspend fun translate(
                        text: String,
                        source: String,
                        target: String,
                    ): String {
                        translateCalls += Triple(text, source, target)
                        return "[$source->$target] $text"
                    }

                    override suspend fun translateWordInContext(
                        word: String,
                        sentence: String,
                        source: String,
                        target: String,
                    ): String = word

                    override fun close() = Unit
                }

            val french = "Bonjour tout le monde"
            val russian = "Привет всем друзьям"
            val arabic = "مرحبا بالجميع"
            val spanish = "Hola amigos de Madrid"
            val english = "Good morning everyone"
            val shortUncertain = "Learn more"

            val identifier =
                object : MessageTranslationLanguage {
                    override suspend fun identify(text: String): String? =
                        when (text) {
                            french -> "fr"
                            russian -> "ru"
                            arabic -> "ar"
                            spanish -> "es"
                            english -> "en"
                            shortUncertain -> null
                            else -> "en"
                        }

                    override fun close() = Unit
                }

            val article =
                ReaderArticle(
                    title = english,
                    byline = "",
                    siteName = "example.com",
                    url = "https://example.com/mixed",
                    isReaderable = true,
                    paragraphs =
                        listOf(
                            ReaderParagraph("p1", ReaderParagraphKind.PARAGRAPH, french),
                            ReaderParagraph("p2", ReaderParagraphKind.PARAGRAPH, russian),
                            ReaderParagraph("p3", ReaderParagraphKind.PARAGRAPH, arabic),
                            ReaderParagraph("p4", ReaderParagraphKind.PARAGRAPH, spanish),
                            ReaderParagraph("p5", ReaderParagraphKind.PARAGRAPH, shortUncertain),
                        ),
                )

            val browser =
                ImmersionBrowserTranslator(
                    sourceLanguage = "en",
                    targetLanguage = "es",
                    translator = translator,
                    vocabulary = null,
                    languageIdentifier = identifier,
                )

            val updates = browser.translateReaderArticle(article).toList()
            val translatedTitle = (updates[0] as ReaderTranslationUpdate.TitleReady).translatedTitle
            assertEquals("[en->es] $english", translatedTitle)
            val paragraphStates =
                (1..5).map { (updates[it] as ReaderTranslationUpdate.ParagraphReady).paragraph }

            // Unready French/Russian/Arabic stay visibly intact via displayText, but report
            // translatedText = null and FAILED so target-language TTS never speaks foreign text.
            listOf(french, russian, arabic).forEachIndexed { idx, original ->
                val state = paragraphStates[idx]
                assertNull(state.translatedText)
                assertEquals(ReaderParagraphStatus.FAILED, state.status)
                assertEquals(original, state.displayText(revealed = false))
            }
            // Spanish stays TRANSLATED and intact (valid for target-language TTS).
            assertEquals(ReaderParagraphStatus.TRANSLATED, paragraphStates[3].status)
            assertEquals(spanish, paragraphStates[3].translatedText)
            // Short uncertain string falls back to default source ("en").
            assertEquals(ReaderParagraphStatus.TRANSLATED, paragraphStates[4].status)
            assertEquals("[en->es] $shortUncertain", paragraphStates[4].translatedText)

            val readerSpeech =
                ImmersionBrowserSpeechExtractor.extractDeepReaderSpeech(
                    title = english,
                    translatedTitle = translatedTitle,
                    paragraphs = paragraphStates,
                    startParagraphIndex = 0,
                    includeTitle = true,
                    sourceLanguage = "en",
                    targetLanguage = "es",
                )
            assertFalse(readerSpeech.contains(french))
            assertFalse(readerSpeech.contains(russian))
            assertFalse(readerSpeech.contains(arabic))
            assertTrue(readerSpeech.contains(spanish))
            assertTrue(readerSpeech.contains("[en->es] $shortUncertain"))
            assertTrue(readerSpeech.contains("[en->es] $english"))

            assertEquals(
                listOf(
                    Triple(english, "en", "es"),
                    Triple(shortUncertain, "en", "es"),
                ),
                translateCalls,
            )

            // When fr->es becomes ready, French translates with source="fr" and caches under "fr".
            readyPairs += "fr" to "es"
            translateCalls.clear()
            val frArticle =
                ReaderArticle(
                    title = "",
                    byline = "",
                    siteName = "example.com",
                    url = "https://example.com/fr",
                    isReaderable = true,
                    paragraphs =
                        listOf(ReaderParagraph("f1", ReaderParagraphKind.PARAGRAPH, french)),
                )
            val frUpdates = browser.translateReaderArticle(frArticle).toList()
            val frParagraph =
                (frUpdates.single() as ReaderTranslationUpdate.ParagraphReady).paragraph
            assertEquals("[fr->es] $french", frParagraph.translatedText)
            assertEquals(listOf(Triple(french, "fr", "es")), translateCalls)
            assertEquals(
                "[fr->es] $french",
                browser.cachedReaderTranslation(french, effectiveSource = "fr"),
            )
            assertNull(browser.cachedReaderTranslation(french, effectiveSource = "en"))

            // Repeating the French article serves from cache without calling translate again.
            translateCalls.clear()
            val frCached = browser.translateReaderArticle(frArticle).toList()
            assertEquals(frUpdates, frCached)
            assertTrue(translateCalls.isEmpty())
        }
}
