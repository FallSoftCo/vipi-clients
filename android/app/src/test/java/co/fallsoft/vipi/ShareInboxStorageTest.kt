package co.fallsoft.vipi

import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaCryptography
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.SharePayloadKind
import co.fallsoft.vipi.media.ShareTargetEntry
import co.fallsoft.vipi.media.ShareTargetPolicy
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Real-filesystem unit tests for [ShareInboxStorage] staging, magic bytes, 24h TTL, and wipe. */
class ShareInboxStorageTest {
    private lateinit var tempDir: File
    private lateinit var cacheDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("vipi-share-inbox-test").toFile()
        cacheDir = Files.createTempDirectory("vipi-share-cache-test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
        cacheDir.deleteRecursively()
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
    fun stageRawStreamAutomaticallySweepsExpiredSharesWhilePreservingTargets() {
        val t0 = 1_700_000_000_000L
        val pdfBytes = "%PDF-1.7\nauto-sweep".toByteArray(Charsets.UTF_8)
        val expectedTargets =
            listOf(
                ShareTargetEntry(
                    id = "me",
                    displayName = "Me",
                    handle = null,
                    isGroup = false,
                    isMe = true,
                )
            )
        ShareInboxStorage.exportTrustedTargets(tempDir, expectedTargets)

        val expired =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "expired.pdf",
                nowMs = t0,
            )
        assertTrue(File(ShareInboxStorage.inboxDir(tempDir), expired.id).isDirectory)

        // Stage a new share >24h later WITHOUT calling sweepExpired manually (kills M07).
        val fresh =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "fresh.pdf",
                nowMs = t0 + ShareTargetPolicy.STAGED_SHARE_TTL_MS + 5_000L,
            )
        assertNull(ShareInboxStorage.loadStagedShare(tempDir, expired.id))
        assertFalse(File(ShareInboxStorage.inboxDir(tempDir), expired.id).exists())
        assertNotNull(ShareInboxStorage.loadStagedShare(tempDir, fresh.id))
        assertEquals(expectedTargets, ShareInboxStorage.loadTrustedTargets(tempDir))
    }

    @Test
    fun stageDecryptedFileForViewCopiesToDedicatedCacheSubdirAndRejectsUnsafePayloads() {
        val pdfBytes = "%PDF-1.7\nsafe-view-content".toByteArray(Charsets.UTF_8)
        val decryptedSource = File(tempDir, "play-1234.verified").apply { writeBytes(pdfBytes) }
        val manifest =
            dummyFileManifest("quarterly/../report.pdf", "application/pdf", pdfBytes.size)

        val stagedViewFile =
            ShareInboxStorage.stageDecryptedFileForView(cacheDir, decryptedSource, manifest)
        assertTrue(stagedViewFile.isFile)
        assertFalse(stagedViewFile.canWrite())
        assertEquals("report.pdf", stagedViewFile.name)
        assertEquals(pdfBytes.toList(), stagedViewFile.readBytes().toList())
        assertTrue(
            stagedViewFile.canonicalPath.startsWith(
                File(cacheDir, ShareInboxStorage.SAFE_VIEW_DIR_NAME).canonicalPath
            )
        )
        assertFalse(stagedViewFile.canonicalPath.startsWith(tempDir.canonicalPath))

        // Verify slot pruning caps cacheDir/shared-file-view/ to MAX_SAFE_VIEW_SLOTS (8).
        repeat(10) { idx ->
            val m = dummyFileManifest("doc-$idx.pdf", "application/pdf", pdfBytes.size)
            ShareInboxStorage.stageDecryptedFileForView(cacheDir, decryptedSource, m)
        }
        val activeSlots = File(cacheDir, ShareInboxStorage.SAFE_VIEW_DIR_NAME).listFiles().orEmpty()
        assertTrue("Expected <= 8 safe view slots, got ${activeSlots.size}", activeSlots.size <= 8)

        // Reject spoofed executable & active HTML/SVG payloads before FileProvider exposure.
        val unsafePayloads =
            listOf(
                Triple(
                    "invoice.pdf",
                    "application/pdf",
                    byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00),
                ),
                Triple(
                    "note.txt",
                    "text/plain",
                    byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
                        "<html><script>alert(1)</script></html>".toByteArray(Charsets.UTF_8),
                ),
                Triple(
                    "vector.svg",
                    "image/svg+xml",
                    "<?xml version=\"1.0\"?><svg onload=\"alert(1)\"/>".toByteArray(Charsets.UTF_8),
                ),
                Triple("installer.apk", "application/octet-stream", pdfBytes),
            )
        for ((name, mime, bytes) in unsafePayloads) {
            val badFile =
                File(tempDir, "bad-${UUID.randomUUID()}.verified").apply { writeBytes(bytes) }
            try {
                ShareInboxStorage.stageDecryptedFileForView(
                    cacheDir,
                    badFile,
                    dummyFileManifest(name, mime, bytes.size),
                )
                fail("Expected stageDecryptedFileForView to reject $name ($mime)")
            } catch (_: IllegalArgumentException) {
                // Expected rejection
            }
        }
    }

    @Test
    fun audioStagingPreValidatesMalformedIsoBmffBeforeRetriever() {
        // ftypM4A header claiming 3gp4/M4A audio followed by an overflowing moov box size
        // (0x7FFF_FFFF)
        val malformedM4a =
            byteArrayOf(
                0x00,
                0x00,
                0x00,
                0x14,
                0x66,
                0x74,
                0x79,
                0x70, // ftyp
                0x4D,
                0x34,
                0x41,
                0x20, // "M4A "
                0x00,
                0x00,
                0x00,
                0x00,
                0x4D,
                0x34,
                0x41,
                0x20,
                0x7F,
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0x6D,
                0x6F,
                0x6F,
                0x76, // moov overflowing container bounds
            )
        val staged =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(malformedM4a),
                declaredFilename = "clip.m4a",
                declaredMime = "audio/mp4",
            )
        val item = staged.items.single()
        assertEquals(SharePayloadKind.AUDIO, item.descriptor.kind)
        assertEquals("audio/mp4", item.descriptor.mimeType)
        assertNull(item.descriptor.durationMs)
    }

    @Test
    fun saveTrustedTargetsHandlesEightConcurrentWriterThreadsWithoutError() {
        val threadCount = 8
        val iterationsPerThread = 50
        val barrier = CyclicBarrier(threadCount)
        val failures = ConcurrentLinkedQueue<Throwable>()

        val workers =
            (0 until threadCount).map { workerIdx ->
                thread(name = "share-targets-stress-$workerIdx") {
                    try {
                        barrier.await()
                        repeat(iterationsPerThread) { iter ->
                            val targets =
                                listOf(
                                    ShareTargetEntry(
                                        id = "me",
                                        displayName = "Me",
                                        handle = null,
                                        isGroup = false,
                                        isMe = true,
                                    ),
                                    ShareTargetEntry(
                                        id = "peer-$workerIdx-$iter",
                                        displayName = "Friend $workerIdx-$iter",
                                        handle = "@friend$workerIdx",
                                        isGroup = false,
                                        isMe = false,
                                    ),
                                )
                            ShareInboxStorage.saveTrustedTargets(tempDir, targets)
                            if (iter % 5 == 0) {
                                val loaded = ShareInboxStorage.loadTrustedTargets(tempDir)
                                assertTrue("Loaded targets unexpectedly empty", loaded.isNotEmpty())
                                assertEquals("me", loaded.first().id)
                            }
                            if (iter % 10 == 0) {
                                ShareInboxStorage.sweepExpired(tempDir)
                            }
                        }
                    } catch (error: Throwable) {
                        failures.add(error)
                    }
                }
            }

        workers.forEach { it.join() }
        assertTrue(
            "Expected zero concurrency failures, got: ${failures.joinToString()}",
            failures.isEmpty(),
        )
        val leftoverTemps =
            ShareInboxStorage.inboxDir(tempDir).listFiles().orEmpty().filter {
                it.name.endsWith(".tmp")
            }
        assertTrue(
            "Expected zero leftover .tmp files, found: ${leftoverTemps.map { it.name }}",
            leftoverTemps.isEmpty(),
        )
        val finalTargets = ShareInboxStorage.loadTrustedTargets(tempDir)
        assertEquals(2, finalTargets.size)
        assertEquals("me", finalTargets.first().id)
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

    private fun dummyFileManifest(name: String, mime: String, size: Int): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = AttachmentKind.FILE,
            key = MediaCryptography.freshKey(),
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = size.toLong(),
                    ciphertextBytes = size.toLong() + 28L,
                    ciphertextSHA256 = "1".repeat(64),
                ),
            thumbnail = null,
            filename = name,
            contentType = mime,
            width = null,
            height = null,
            durationMillis = null,
        )
}
