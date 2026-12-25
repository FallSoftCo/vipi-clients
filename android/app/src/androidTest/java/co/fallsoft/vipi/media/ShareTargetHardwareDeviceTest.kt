package co.fallsoft.vipi.media

import android.content.Intent
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.ShareDirectShortcuts
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical Android hardware test suite for Phase 1B Universal OS Share Target & MediaKind.file:
 * - Real PackageManager intent-filter resolution for `ACTION_SEND` & `ACTION_SEND_MULTIPLE`
 * - Real `noBackupFilesDir/share-inbox/` staging, filename traversal sanitization, magic-byte spoof
 *   rejection, 24h TTL sweep, and atomic erasure
 * - Real `ShortcutManagerCompat` Direct Share publishing & `clearAllShortcuts` erasure
 * - Guest-mode media rejection & 32 MiB size ceiling invariants
 */
@RunWith(AndroidJUnit4::class)
class ShareTargetHardwareDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun tearDown() {
        ShareInboxStorage.wipeAll(context.noBackupFilesDir)
        ShareDirectShortcuts.clearAllShortcuts(context)
    }

    @Test
    fun packageManagerResolvesShareReceiveActivityForSingleAndMultiplePayloads() {
        val pm = context.packageManager
        val expectedComponent = "co.fallsoft.vipi.app.ShareReceiveActivity"
        val sendCases =
            listOf(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    `package` = context.packageName
                },
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    `package` = context.packageName
                },
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    `package` = context.packageName
                },
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    `package` = context.packageName
                },
            )
        for (intent in sendCases) {
            val matches = pm.queryIntentActivities(intent, 0)
            assertTrue(
                "Expected $expectedComponent to resolve ${intent.action} (${intent.type}); got ${matches.map { it.activityInfo.name }}",
                matches.any { it.activityInfo.name == expectedComponent },
            )
        }
    }

    @Test
    fun realNoBackupStagingMagicByteRejectionTtlSweepAndWipeOnHardware() {
        val root = context.noBackupFilesDir
        ShareInboxStorage.wipeAll(root)

        val pdfBytes = "%PDF-1.7\n1 0 obj<<>>endobj\n".toByteArray(Charsets.UTF_8)
        val t0 = 1_750_000_000_000L
        val stagedPdf =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = root,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "../../../secret\u0000\u202E.pdf",
                declaredMime = "application/pdf",
                nowMs = t0,
            )
        assertEquals(0, stagedPdf.rejectedCount)
        val pdfItem = stagedPdf.items.single()
        assertEquals("secret.pdf", pdfItem.descriptor.filename)
        assertEquals("application/pdf", pdfItem.descriptor.mimeType)
        assertEquals(SharePayloadKind.FILE, pdfItem.descriptor.kind)
        assertNotNull(pdfItem.relativePath)
        assertTrue(
            File(ShareInboxStorage.inboxDir(root), "${stagedPdf.id}/${pdfItem.relativePath}")
                .exists()
        )

        val peBytes = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00, 0x03, 0x00, 0x00, 0x00)
        val spoofed =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = root,
                input = ByteArrayInputStream(peBytes),
                declaredFilename = "invoice.pdf",
                declaredMime = "application/pdf",
                nowMs = t0,
            )
        assertEquals(1, spoofed.rejectedCount)
        assertNull(spoofed.items.single().relativePath)
        assertTrue(spoofed.items.single().spoofedExtension)

        val removed =
            ShareInboxStorage.sweepExpired(
                noBackupFilesDir = root,
                nowMs = t0 + ShareTargetPolicy.STAGED_SHARE_TTL_MS + 1L,
            )
        assertEquals(2, removed)
        assertNull(ShareInboxStorage.loadStagedShare(root, stagedPdf.id))

        ShareInboxStorage.stageRawStreamForTest(
            noBackupFilesDir = root,
            input = ByteArrayInputStream(pdfBytes),
            declaredFilename = "after-wipe.pdf",
            nowMs = t0,
        )
        assertTrue(ShareInboxStorage.inboxDir(root).exists())
        ShareInboxStorage.wipeAll(root)
        assertFalse(ShareInboxStorage.inboxDir(root).exists())
    }

    @Test
    fun realDirectShareShortcutsPublishTrustedTargetsAndWipeAtomically() {
        ShareDirectShortcuts.clearAllShortcuts(context)
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isEmpty())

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
                    id = "peer-alice",
                    displayName = "Alice",
                    handle = "@alice",
                    isGroup = false,
                    isMe = false,
                ),
            )
        ShareDirectShortcuts.updateTrustedShortcuts(context, targets)
        val published = ShortcutManagerCompat.getDynamicShortcuts(context).sortedBy { it.rank }
        assertEquals(2, published.size)
        assertEquals("share-target-me", published.first().id)
        assertEquals(0, published.first().rank)
        assertEquals("share-target-peer-alice", published.last().id)
        assertEquals(1, published.last().rank)

        ShareDirectShortcuts.clearAllShortcuts(context)
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isEmpty())
    }

    @Test
    fun guestModeRejectsMediaAndFileSharesAndEnforcesSizeCap() {
        val pdfDesc =
            ShareItemDescriptor(
                kind = SharePayloadKind.FILE,
                filename = "notes.pdf",
                mimeType = "application/pdf",
                sizeBytes = 1_024L,
            )
        val guestDecision =
            ShareTargetCore.routeShare(
                items = listOf(pdfDesc),
                isSignedIn = true,
                isGuest = true,
            )
        assertFalse(guestDecision.guestAllowed)
        assertTrue(guestDecision.acceptedItems.isEmpty())
        assertEquals("guest_media_not_allowed", guestDecision.rejectedReason)

        val oversized = pdfDesc.copy(sizeBytes = ShareTargetPolicy.MAX_FILE_BYTES + 1L)
        val oversizedDecision =
            ShareTargetCore.routeShare(
                items = listOf(oversized),
                isSignedIn = true,
                isGuest = false,
            )
        assertTrue(oversizedDecision.acceptedItems.isEmpty())
        assertEquals("file_too_large", oversizedDecision.rejectedReason)
    }
}
