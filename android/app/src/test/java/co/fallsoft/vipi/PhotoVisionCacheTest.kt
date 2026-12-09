package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.PhotoTagImmersion
import co.fallsoft.vipi.immersion.PhotoVisionAnchor
import co.fallsoft.vipi.immersion.PhotoVisionBox
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.immersion.PhotoVisionKind
import co.fallsoft.vipi.immersion.PhotoVisionMetadata
import co.fallsoft.vipi.immersion.PhotoVisionTag
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.readings.FullMessageReading
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoVisionCacheTest {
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

    private fun fakePhotoAttachment(): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = AttachmentKind.PHOTO,
            key = ByteArray(32) { 5 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 2048,
                    ciphertextBytes = 2076,
                    ciphertextSHA256 = "b".repeat(64),
                ),
            thumbnail =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "thumbnail",
                    plaintextBytes = 256,
                    ciphertextBytes = 284,
                    ciphertextSHA256 = "c".repeat(64),
                ),
            filename = "cafe.jpg",
            contentType = "image/jpeg",
            width = 1200,
            height = 900,
        )

    private fun sampleOcrMetadata(): PhotoVisionMetadata =
        PhotoVisionMetadata(
            engine = PhotoVisionMetadata.ENGINE_OCR_ONLY,
            tags =
                listOf(
                    PhotoVisionTag(
                        id = "txt-0",
                        kind = PhotoVisionKind.TEXT,
                        label = "Café de Flore",
                        score = 94,
                        bbox = PhotoVisionBox(100, 80, 620, 170),
                        anchor = PhotoVisionAnchor(360, 125),
                        script = "Latn",
                    )
                ),
            generatedAtEpochMs = 1_765_400_000_000L,
        )

    private fun sampleFullMetadata(): PhotoVisionMetadata =
        PhotoVisionMetadata(
            engine = PhotoVisionMetadata.ENGINE_FULL_VISION,
            tags =
                listOf(
                    PhotoVisionTag(
                        id = "obj-0",
                        kind = PhotoVisionKind.OBJECT,
                        label = "croissant",
                        score = 91,
                        bbox = PhotoVisionBox(220, 410, 560, 740),
                        anchor = PhotoVisionAnchor(390, 575),
                        pack = "food",
                    ),
                    PhotoVisionTag(
                        id = "txt-0",
                        kind = PhotoVisionKind.TEXT,
                        label = "Café de Flore",
                        score = 94,
                        bbox = PhotoVisionBox(100, 80, 620, 170),
                        anchor = PhotoVisionAnchor(360, 125),
                        script = "Latn",
                    ),
                ),
            generatedAtEpochMs = 1_765_400_050_000L,
        )

    @Test
    fun vaultCacheRoundTripAndCorruptResilience() {
        val vault = InMemoryVaultStore()
        val attachmentId = UUID.randomUUID().toString()
        val expected = sampleFullMetadata()

        assertNull(PhotoVisionCache.read(vault, attachmentId))
        PhotoVisionCache.write(vault, attachmentId, expected)
        assertEquals(expected, PhotoVisionCache.read(vault, attachmentId))

        // Corrupt bytes stored under photo-vision must fail safely to null rather than crashing.
        vault.transaction {
            vault.put(PhotoVisionCache.VAULT_KIND, attachmentId, "not-json{".toByteArray())
        }
        assertNull(PhotoVisionCache.read(vault, attachmentId))
    }

    @Test
    fun ocrOnlyCacheUpgradesOnceFullVisionPackInstalled() {
        val vault = InMemoryVaultStore()
        val attachmentId = UUID.randomUUID().toString()
        val ocrOnly = sampleOcrMetadata()

        assertTrue(PhotoVisionCache.needsUpgrade(null, fullVisionInstalled = false))
        assertTrue(PhotoVisionCache.needsUpgrade(null, fullVisionInstalled = true))

        PhotoVisionCache.write(vault, attachmentId, ocrOnly)
        val cachedOcr = PhotoVisionCache.read(vault, attachmentId)
        assertNotNull(cachedOcr)
        assertFalse(PhotoVisionCache.needsUpgrade(cachedOcr, fullVisionInstalled = false))
        assertTrue(PhotoVisionCache.needsUpgrade(cachedOcr, fullVisionInstalled = true))

        // After full vision pack is installed, upgraded record replaces OCR-only entry.
        val full = sampleFullMetadata()
        PhotoVisionCache.write(vault, attachmentId, full)
        val cachedFull = PhotoVisionCache.read(vault, attachmentId)
        assertEquals(full, cachedFull)
        assertFalse(PhotoVisionCache.needsUpgrade(cachedFull, fullVisionInstalled = true))
        assertFalse(PhotoVisionCache.needsUpgrade(cachedFull, fullVisionInstalled = false))
    }

    @Test
    fun deleteConversationPurgesPhotoVisionRecordsForDeletedThreadOnly() {
        val vault = InMemoryVaultStore()
        val deletedPeer = UUID.randomUUID()
        val keptPeer = UUID.randomUUID()

        val incomingPhoto = fakePhotoAttachment()
        val outgoingPhoto = fakePhotoAttachment()
        val draftPhoto = fakePhotoAttachment()
        val otherPeerPhoto = fakePhotoAttachment()

        // Seed incoming, outgoing, and draft photo messages in deletedPeer conversation.
        val inId = UUID.randomUUID()
        val outId = UUID.randomUUID()
        val draftId = UUID.randomUUID()
        val otherId = UUID.randomUUID()
        val ts = 1_765_000_000_000L

        vault.transaction {
            val inStored =
                StoredChat(
                    ChatEnvelope(inId, deletedPeer, vault.account, ts, 3, ByteArray(48) { 1 }),
                    "Photo",
                    "delivered",
                    attachments = listOf(incomingPhoto),
                )
            vault.put("incoming", inId.toString(), inStored.encode())
            val inCursor = "$deletedPeer/${String.format(Locale.ROOT, "%019d", ts)}/$inId"
            vault.put(
                "history",
                inCursor,
                JSONObject()
                    .put("kind", "incoming")
                    .put("id", inId.toString())
                    .toString()
                    .toByteArray(),
            )

            val outStored =
                StoredChat(
                    ChatEnvelope(
                        outId,
                        vault.account,
                        deletedPeer,
                        ts + 10,
                        3,
                        ByteArray(48) { 2 },
                    ),
                    "Coffee!",
                    "delivered",
                    attachments = listOf(outgoingPhoto),
                )
            vault.put("outgoing", outId.toString(), outStored.encode())
            val outCursor = "$deletedPeer/${String.format(Locale.ROOT, "%019d", ts + 10)}/$outId"
            vault.put(
                "history",
                outCursor,
                JSONObject()
                    .put("kind", "outgoing")
                    .put("id", outId.toString())
                    .toString()
                    .toByteArray(),
            )

            val draft =
                DraftChat(
                    draftId,
                    deletedPeer,
                    "Draft photo",
                    ts + 20,
                    attachments = listOf(draftPhoto),
                )
            vault.put("draft", draftId.toString(), draft.encode())

            val otherStored =
                StoredChat(
                    ChatEnvelope(otherId, keptPeer, vault.account, ts + 30, 3, ByteArray(48) { 3 }),
                    "Kept photo",
                    "delivered",
                    attachments = listOf(otherPeerPhoto),
                )
            vault.put("incoming", otherId.toString(), otherStored.encode())
            val otherCursor = "$keptPeer/${String.format(Locale.ROOT, "%019d", ts + 30)}/$otherId"
            vault.put(
                "history",
                otherCursor,
                JSONObject()
                    .put("kind", "incoming")
                    .put("id", otherId.toString())
                    .toString()
                    .toByteArray(),
            )

            // Seed cached photo-vision tags for all four attachments.
            PhotoVisionCache.writeInTransaction(
                vault,
                incomingPhoto.id.toString(),
                sampleFullMetadata(),
            )
            PhotoVisionCache.writeInTransaction(
                vault,
                outgoingPhoto.id.toString(),
                sampleFullMetadata(),
            )
            PhotoVisionCache.writeInTransaction(
                vault,
                draftPhoto.id.toString(),
                sampleOcrMetadata(),
            )
            PhotoVisionCache.writeInTransaction(
                vault,
                otherPeerPhoto.id.toString(),
                sampleFullMetadata(),
            )
        }

        // Delete deletedPeer's conversation.
        val deleted = MessageRequests.deleteConversation(vault, deletedPeer, removeContact = true)
        assertEquals(3, deleted.attachments.size)

        // All photo-vision records for deletedPeer are atomically purged; keptPeer survives intact.
        assertNull(PhotoVisionCache.read(vault, incomingPhoto.id.toString()))
        assertNull(PhotoVisionCache.read(vault, outgoingPhoto.id.toString()))
        assertNull(PhotoVisionCache.read(vault, draftPhoto.id.toString()))
        assertEquals(
            sampleFullMetadata(),
            PhotoVisionCache.read(vault, otherPeerPhoto.id.toString()),
        )
    }

    @Test
    fun tagImmersionNeverTranslatesWhenModelNotReadyAndComputesReadingWhenReady() = runBlocking {
        var translateCalls = 0
        val unreadyTranslator =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = throw AssertionError("Must never trigger translation download")

                override suspend fun isReady(source: String, target: String): Boolean = false

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String {
                    translateCalls++
                    return "unexpected"
                }

                override fun close() = Unit
            }

        val tag =
            PhotoVisionTag(
                id = "obj-0",
                kind = PhotoVisionKind.OBJECT,
                label = "coffee",
                score = 92,
                bbox = PhotoVisionBox(100, 100, 300, 300),
                anchor = PhotoVisionAnchor(200, 200),
                pack = "core",
            )
        val unready =
            PhotoTagImmersion.resolveInternal(
                tags = listOf(tag),
                targetLanguage = "ja",
                knownLanguage = "en",
                translator = unreadyTranslator,
                readingProvider = { _, _ -> FullMessageReading.notNeeded() },
            )
        assertEquals(0, translateCalls)
        assertEquals("coffee", unready.single().targetText)
        assertFalse(unready.single().targetTranslated)

        val readyTranslator =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                override suspend fun isReady(source: String, target: String): Boolean = true

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String =
                    when (Triple(text, source, target)) {
                        Triple("coffee", "en", "ja") -> "コーヒー"
                        Triple("coffee", "en", "es") -> "café"
                        Triple("珈琲", "ja", "es") -> "café"
                        else -> text
                    }

                override fun close() = Unit
            }
        val fakeDetector =
            object : MessageTranslationLanguage {
                override suspend fun identify(text: String): String? =
                    if (text == "珈琲") "ja" else null

                override fun close() = Unit
            }
        val ocrTag =
            PhotoVisionTag(
                id = "txt-0",
                kind = PhotoVisionKind.TEXT,
                label = "珈琲",
                score = 95,
                bbox = PhotoVisionBox(400, 100, 700, 200),
                anchor = PhotoVisionAnchor(550, 150),
                script = "Jpan",
            )

        val ready =
            PhotoTagImmersion.resolveInternal(
                tags = listOf(tag, ocrTag),
                targetLanguage = "ja",
                knownLanguage = "es",
                translator = readyTranslator,
                languageDetector = fakeDetector,
                readingProvider = { text, lang ->
                    if (lang == "ja" && text == "コーヒー") FullMessageReading.available("kōhī")
                    else if (lang == "ja" && text == "珈琲") FullMessageReading.available("kōhī")
                    else FullMessageReading.notNeeded()
                },
            )
        assertEquals(2, ready.size)
        assertEquals("en", ready[0].sourceLanguage)
        assertEquals("コーヒー", ready[0].targetText)
        assertEquals("café", ready[0].knownText)
        assertEquals("kōhī", ready[0].readingText)
        assertTrue(ready[0].hasAlternateReading)
        assertEquals("ja", ready[1].sourceLanguage)
        assertEquals("珈琲", ready[1].targetText)
        assertEquals("café", ready[1].knownText)
        assertEquals("kōhī", ready[1].readingText)
    }

    @Test
    fun inFlightCacheWriteCannotResurrectDeletedConversationTags() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val photo = fakePhotoAttachment()
        val msgId = UUID.randomUUID()
        val ts = 1_765_000_000_000L

        vault.transaction {
            val stored =
                StoredChat(
                    ChatEnvelope(msgId, peer, vault.account, ts, 3, ByteArray(48) { 7 }),
                    "Photo",
                    "delivered",
                    attachments = listOf(photo),
                )
            vault.put("incoming", msgId.toString(), stored.encode())
            val cursor = "$peer/${String.format(Locale.ROOT, "%019d", ts)}/$msgId"
            vault.put(
                "history",
                cursor,
                JSONObject()
                    .put("kind", "incoming")
                    .put("id", msgId.toString())
                    .toString()
                    .toByteArray(),
            )
        }

        // Capture deletion token before async vision inference starts.
        val startedToken = PhotoVisionCache.currentDeletionToken()

        // User deletes the conversation while vision inference is still running.
        MessageRequests.deleteConversation(vault, peer, removeContact = true)

        // Late completion attempts to persist full vision tags — MUST be rejected!
        val wrote =
            PhotoVisionCache.writeIfNotDeleted(
                vault = vault,
                attachmentId = photo.id.toString(),
                metadata = sampleFullMetadata(),
                startedAtToken = startedToken,
            )
        assertFalse(wrote)
        assertNull(PhotoVisionCache.read(vault, photo.id.toString()))

        // A fresh write for an unrelated attachment still succeeds normally.
        val otherId = UUID.randomUUID().toString()
        val wroteOther =
            PhotoVisionCache.writeIfNotDeleted(
                vault = vault,
                attachmentId = otherId,
                metadata = sampleFullMetadata(),
                startedAtToken = startedToken,
            )
        assertTrue(wroteOther)
        assertEquals(sampleFullMetadata(), PhotoVisionCache.read(vault, otherId))
    }
}
