package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.hasPhotoOnlyPlaceholder
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.chatPhotoAspectRatio
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPresentationTest {
    @Test
    fun chatPhotoAspectRatioClampsExtremesAndDefaultsSafely() {
        assertEquals(4f / 3f, chatPhotoAspectRatio(null, null), 0.001f)
        assertEquals(4f / 3f, chatPhotoAspectRatio(0, 400), 0.001f)
        assertEquals(4f / 3f, chatPhotoAspectRatio(640, -1), 0.001f)
        assertEquals(1.6f, chatPhotoAspectRatio(640, 400), 0.001f)
        assertEquals(0.75f, chatPhotoAspectRatio(900, 1200), 0.001f)
        assertEquals(0.62f, chatPhotoAspectRatio(400, 2000), 0.001f)
        assertEquals(1.65f, chatPhotoAspectRatio(3000, 800), 0.001f)
    }

    @Test
    fun photoOnlyPlaceholderDetectsGeneratedTitlesButPreservesRealCaptions() {
        val part =
            MediaPart(
                blobId = UUID.randomUUID(),
                role = "original",
                plaintextBytes = 100L,
                ciphertextBytes = 128L,
                ciphertextSHA256 = "a".repeat(64),
            )
        val photo =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.PHOTO,
                key = ByteArray(32) { 1 },
                original = part,
                thumbnail = null,
                filename = "photo.jpg",
                contentType = "image/jpeg",
                width = 800,
                height = 600,
            )
        val video =
            photo.copy(
                kind = AttachmentKind.VIDEO,
                filename = "clip.mp4",
                contentType = "video/mp4",
            )

        fun item(text: String, attachments: List<AttachmentManifest>) =
            ChatItem(
                id = UUID.randomUUID(),
                peer = UUID.randomUUID(),
                text = text,
                createdAt = 1L,
                outgoing = true,
                state = "delivered",
                cursor = "1",
                attachments = attachments,
            )

        assertTrue(item("Photo", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertTrue(item("Foto", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertTrue(item("Picha", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertTrue(item("写真", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertFalse(item("Sunset from the ferry!", listOf(photo)).hasPhotoOnlyPlaceholder)
        assertFalse(item("Photo", listOf(video)).hasPhotoOnlyPlaceholder)
        assertFalse(item("Photo", emptyList()).hasPhotoOnlyPlaceholder)
    }
}
