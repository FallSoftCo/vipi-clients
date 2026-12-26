package co.fallsoft.vipi.chat

import co.fallsoft.vipi.TestVaultStore
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.groupDeliveryToMetadataState
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.VoiceDrafts
import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real invariant tests for the unified 1:1 + Group Conversation component library. */
class UnifiedConversationParityTest {
    private fun sampleManifest(kind: AttachmentKind, id: UUID = UUID.randomUUID()) =
        AttachmentManifest(
            id = id,
            kind = kind,
            key = ByteArray(32) { 0x42 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 100L,
                    ciphertextBytes = 128L,
                    ciphertextSHA256 = "a".repeat(64),
                ),
            thumbnail = null,
            filename =
                when (kind) {
                    AttachmentKind.PHOTO -> "photo.jpg"
                    AttachmentKind.VIDEO -> "video.mp4"
                    AttachmentKind.VOICE -> "voice.m4a"
                    AttachmentKind.FILE -> "doc.pdf"
                },
            contentType =
                when (kind) {
                    AttachmentKind.PHOTO -> "image/jpeg"
                    AttachmentKind.VIDEO -> "video/mp4"
                    AttachmentKind.VOICE -> "audio/mp4"
                    AttachmentKind.FILE -> "application/pdf"
                },
            width = if (kind == AttachmentKind.PHOTO) 1024 else null,
            height = if (kind == AttachmentKind.PHOTO) 768 else null,
            durationMillis = if (kind == AttachmentKind.VOICE) 4200L else null,
        )

    @Test
    fun groupDeliveryMapsExhaustivelyToCompactMetadataStates() {
        assertEquals("queued", groupDeliveryToMetadataState(GroupDelivery.QUEUED))
        assertEquals("accepted", groupDeliveryToMetadataState(GroupDelivery.ACCEPTED))
        assertEquals("failed", groupDeliveryToMetadataState(GroupDelivery.FAILED))
        assertEquals("expired", groupDeliveryToMetadataState(GroupDelivery.EXPIRED))
        assertEquals("failed", groupDeliveryToMetadataState(GroupDelivery.MEMBERSHIP_CHANGED))
        assertEquals("failed", groupDeliveryToMetadataState(GroupDelivery.IDENTITY_CHANGED))
        assertEquals("queued", groupDeliveryToMetadataState(GroupDelivery.WITHHELD))
        assertEquals("delivered", groupDeliveryToMetadataState(GroupDelivery.RECEIVED))
        assertEquals(8, GroupDelivery.entries.size)
    }

    @Test
    fun groupAndDirectVoiceDraftsDoNotCollideOnSharedUuidAndConsumeKeepsCiphertext() {
        val tempDir = Files.createTempDirectory("vipi-parity-voice-drafts").toFile()
        try {
            val account = UUID.randomUUID()
            val sharedId = UUID.randomUUID()
            val vault = TestVaultStore(account)
            val repo =
                AttachmentRepository(
                    account = account,
                    cacheDir = File(tempDir, "cache").apply { mkdirs() },
                    noBackupFilesDir = File(tempDir, "nobackup").apply { mkdirs() },
                )
            val directManifest = sampleManifest(AttachmentKind.VOICE)
            val groupManifest = sampleManifest(AttachmentKind.VOICE)

            val groupCiphertext = repo.ciphertext(groupManifest.original)
            groupCiphertext.parentFile?.mkdirs()
            groupCiphertext.writeBytes(ByteArray(128) { 0x07 })

            vault.transaction {
                vault.put(
                    VoiceDrafts.RECORD,
                    sharedId.toString(),
                    directManifest.json().toString().toByteArray(Charsets.UTF_8),
                )
                vault.put(
                    VoiceDrafts.RECORD,
                    "group:$sharedId",
                    groupManifest.json().toString().toByteArray(Charsets.UTF_8),
                )
            }

            val directDrafts = VoiceDrafts(vault, repo)
            val groupDrafts = VoiceDrafts(vault, repo, scopePrefix = "group")
            try {
                assertEquals(directManifest.id, directDrafts.current(sharedId)?.id)
                assertEquals(groupManifest.id, groupDrafts.current(sharedId)?.id)

                // Consuming group record only clears the group pointer; ciphertext and DM draft
                // survive.
                groupDrafts.consumeRecordOnly(sharedId, groupManifest)
                assertNull(groupDrafts.current(sharedId))
                assertNotNull(directDrafts.current(sharedId))
                assertEquals(directManifest.id, directDrafts.current(sharedId)?.id)
                assertTrue(groupCiphertext.isFile)
                assertEquals(128L, groupCiphertext.length())
                assertEquals(
                    groupManifest.id,
                    AttachmentManifest.parse(JSONObject(groupManifest.json().toString())).id,
                )
            } finally {
                directDrafts.close()
                groupDrafts.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun groupMessageMediaPlaceholdersMatchSharedAttachmentKinds() {
        val groupId = UUID.randomUUID()
        val sender = UUID.randomUUID()
        fun msg(text: String, kind: AttachmentKind) =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = sender,
                text = text,
                createdAt = 1_700_000_000_000L,
                delivery = GroupDelivery.RECEIVED,
                attachments = listOf(sampleManifest(kind)),
            )

        assertTrue(msg("Photo", AttachmentKind.PHOTO).hasPhotoOnlyPlaceholder)
        assertTrue(msg("Voice message", AttachmentKind.VOICE).hasVoiceOnlyPlaceholder)
        assertTrue(msg("Video", AttachmentKind.VIDEO).hasVideoOnlyPlaceholder)
        assertTrue(msg("doc.pdf", AttachmentKind.FILE).hasFileOnlyPlaceholder)
        assertFalse(msg("Check out this sunset!", AttachmentKind.PHOTO).hasMediaOnlyPlaceholder)
    }

    @Test
    fun composerUtf8ByteBoundaryRejectsOver32KbIncludingMultibyteCharacters() {
        val exactAscii = "a".repeat(32_768)
        assertFalse(Utf8ByteBounds.exceeds(exactAscii, 32_768))
        assertTrue(Utf8ByteBounds.exceeds(exactAscii + "x", 32_768))

        // 10,922 * 3 bytes = 32,766 UTF-8 bytes (allowed); + 1 CJK char (3 bytes) = 32,769
        // (rejected).
        val cjkJustUnder = "日".repeat(10_922)
        assertFalse(Utf8ByteBounds.exceeds(cjkJustUnder, 32_768))
        assertTrue(Utf8ByteBounds.exceeds(cjkJustUnder + "語", 32_768))
    }

    @Test
    fun consumeRecordOnlyIgnoresMismatchedManifest() {
        val tempDir = Files.createTempDirectory("vipi-parity-mismatch").toFile()
        try {
            val account = UUID.randomUUID()
            val groupId = UUID.randomUUID()
            val vault = TestVaultStore(account)
            val repo =
                AttachmentRepository(
                    account = account,
                    cacheDir = File(tempDir, "cache").apply { mkdirs() },
                    noBackupFilesDir = File(tempDir, "nobackup").apply { mkdirs() },
                )
            val stored = sampleManifest(AttachmentKind.VOICE)
            val wrong = sampleManifest(AttachmentKind.VOICE)

            vault.transaction {
                vault.put(
                    VoiceDrafts.RECORD,
                    "group:$groupId",
                    stored.json().toString().toByteArray(Charsets.UTF_8),
                )
            }
            val groupDrafts = VoiceDrafts(vault, repo, scopePrefix = "group")
            try {
                groupDrafts.consumeRecordOnly(groupId, wrong)
                assertEquals(stored.id, groupDrafts.current(groupId)?.id)
            } finally {
                groupDrafts.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun groupBurstFlagsPlaceNameAboveFirstAndAvatarBottomLeftOfLast() {
        val maya = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val kenji = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val self = UUID.fromString("33333333-3333-4333-8333-333333333333")

        // Single incoming message shows both outer name and outer avatar.
        assertEquals(
            GroupBurstFlags(showSenderName = true, showSenderAvatar = true),
            computeGroupBurstFlags(
                maya,
                isOutgoing = false,
                previousSenderId = null,
                nextSenderId = null,
            ),
        )
        // Two-message consecutive run from Maya: name only on 1st, avatar only on 2nd.
        assertEquals(
            GroupBurstFlags(showSenderName = true, showSenderAvatar = false),
            computeGroupBurstFlags(
                maya,
                isOutgoing = false,
                previousSenderId = null,
                nextSenderId = maya,
            ),
        )
        assertEquals(
            GroupBurstFlags(showSenderName = false, showSenderAvatar = true),
            computeGroupBurstFlags(
                maya,
                isOutgoing = false,
                previousSenderId = maya,
                nextSenderId = kenji,
            ),
        )
        // Three-message run: middle bubble hides both outer name and outer avatar.
        assertEquals(
            GroupBurstFlags(showSenderName = false, showSenderAvatar = false),
            computeGroupBurstFlags(
                maya,
                isOutgoing = false,
                previousSenderId = maya,
                nextSenderId = maya,
            ),
        )
        // Sender switch starts a fresh burst.
        assertEquals(
            GroupBurstFlags(showSenderName = true, showSenderAvatar = true),
            computeGroupBurstFlags(
                kenji,
                isOutgoing = false,
                previousSenderId = maya,
                nextSenderId = null,
            ),
        )
        // Outgoing messages never show outer sender name or avatar even when neighbors differ.
        assertEquals(
            GroupBurstFlags(showSenderName = false, showSenderAvatar = false),
            computeGroupBurstFlags(
                self,
                isOutgoing = true,
                previousSenderId = maya,
                nextSenderId = kenji,
            ),
        )
    }
}
