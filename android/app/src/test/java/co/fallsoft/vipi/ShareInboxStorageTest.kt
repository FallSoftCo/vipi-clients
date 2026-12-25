package co.fallsoft.vipi

import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.SharePayloadKind
import co.fallsoft.vipi.media.ShareTargetPolicy
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Real-filesystem unit tests for [ShareInboxStorage] staging, magic bytes, 24h TTL, and wipe. */
class ShareInboxStorageTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("vipi-share-inbox-test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun stagesValidPdfAndRoundTripsManifest() {
        val pdfBytes = "%PDF-1.7\n1 0 obj<<>>endobj\n".toByteArray(Charsets.UTF_8)
        val record =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "../../report\u0000.pdf",
                declaredMime = "application/pdf",
                nowMs = 1_700_000_000_000L,
            )
        assertEquals(0, record.rejectedCount)
        assertEquals(1, record.items.size)
        val item = record.items.single()
        assertEquals("report.pdf", item.descriptor.filename)
        assertEquals("application/pdf", item.descriptor.mimeType)
        assertEquals(SharePayloadKind.FILE, item.descriptor.kind)
        assertNotNull(item.relativePath)

        val loaded = ShareInboxStorage.loadStagedShare(tempDir, record.id)
        assertNotNull(loaded)
        assertEquals(record.id, loaded?.id)
        assertEquals("report.pdf", loaded?.items?.single()?.descriptor?.filename)
    }

    @Test
    fun rejectsSpoofedExecutableAndRemovesStagedBytes() {
        val mzPayload = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00, 0x03, 0x00, 0x00, 0x00)
        val record =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(mzPayload),
                declaredFilename = "invoice.pdf",
                declaredMime = "application/pdf",
                nowMs = 1_700_000_000_000L,
            )
        assertEquals(1, record.rejectedCount)
        val item = record.items.single()
        assertNull(item.relativePath)
        assertTrue(item.spoofedExtension)
        assertEquals("unsafe_file_type", item.rejectedReason)
        assertEquals("application/octet-stream", item.descriptor.mimeType)

        val shareDir = File(ShareInboxStorage.inboxDir(tempDir), record.id)
        assertEquals(listOf("manifest.json"), shareDir.list()?.toList().orEmpty())
    }

    @Test
    fun ttlSweepRemovesExpiredSharesAndKeepsFreshOnes() {
        val t0 = 1_700_000_000_000L
        val pdfBytes = "%PDF-1.7\nhello".toByteArray(Charsets.UTF_8)
        val oldShare =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "old.pdf",
                nowMs = t0,
            )
        val freshShare =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "fresh.pdf",
                nowMs = t0 + ShareTargetPolicy.STAGED_SHARE_TTL_MS,
            )

        val removed =
            ShareInboxStorage.sweepExpired(
                noBackupFilesDir = tempDir,
                nowMs = t0 + ShareTargetPolicy.STAGED_SHARE_TTL_MS + 1L,
            )
        assertEquals(1, removed)
        assertNull(ShareInboxStorage.loadStagedShare(tempDir, oldShare.id))
        assertNotNull(ShareInboxStorage.loadStagedShare(tempDir, freshShare.id))
    }

    @Test
    fun wipeAllDeletesEntireShareInbox() {
        val pdfBytes = "%PDF-1.7\nwipe".toByteArray(Charsets.UTF_8)
        val record =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "secret.pdf",
                nowMs = 1_700_000_000_000L,
            )
        assertTrue(ShareInboxStorage.inboxDir(tempDir).exists())
        ShareInboxStorage.wipeAll(tempDir)
        assertNull(ShareInboxStorage.loadStagedShare(tempDir, record.id))
        assertEquals(false, ShareInboxStorage.inboxDir(tempDir).exists())
    }
}
