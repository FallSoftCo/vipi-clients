package co.fallsoft.vipi.media

import android.content.Intent
import android.graphics.Bitmap
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.PendingShareHandoff
import co.fallsoft.vipi.app.ShareDirectShortcuts
import co.fallsoft.vipi.app.ShareHostCoordinator
import co.fallsoft.vipi.app.ShareHostOutcome
import co.fallsoft.vipi.app.ShareHostOverlay
import co.fallsoft.vipi.app.ShareReceiveActivity
import co.fallsoft.vipi.app.ShareRecipientTarget
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end physical hardware tests on Pixel 6 for Universal Share live routing:
 * 1. Live trusted roster export filtering pending requests, blocked peers, self, and v1 groups
 *    while publishing `"Me"` rank 0 + trusted friends + Groups v2 into real `ShortcutManagerCompat`
 * 2. Direct Share pre-selection via `Intent.EXTRA_SHORTCUT_ID` in `ShareReceiveActivity`
 * 3. Real EXIF GPS/Make/Model metadata stripping on a JPEG written to disk + real AES-GCM
 *    `MediaKind.file` encryption/decryption round-trip for a PDF
 * 4. Real `ShareHostCoordinator` live routing for `IMMERSION_BROWSER` (with SSRF guard),
 *    `TRANSLATE_GRAMMAR`, `OCR_PHOTO`, `IMPORT_HISTORY`, `ENCRYPTED_FILE`, `CHAT_MEDIA`, Groups v2,
 *    `"Me"`, `WAYFIND`, `IMPORT_AVATAR_PACK`, and `CUSTOM_SOUND_CANDIDATE`
 * 5. Guest rejection, signed-out rejection, sign-out wipe, and `AccountDeletion.eraseLocal` cleanup
 */
@RunWith(AndroidJUnit4::class)
class ShareTargetEndToEndHardwareDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val cleanupDirs = mutableListOf<File>()
    private val cleanupAccounts = mutableListOf<UUID>()

    @After
    fun tearDown() {
        ShareInboxStorage.wipeAll(context.noBackupFilesDir)
        ShareDirectShortcuts.clearAllShortcuts(context)
        cleanupDirs.forEach { it.deleteRecursively() }
        cleanupDirs.clear()
        cleanupAccounts.forEach { account ->
            File(context.noBackupFilesDir, "messages/$account").deleteRecursively()
            File(context.noBackupFilesDir, "attachments/$account").deleteRecursively()
            File(context.noBackupFilesDir, "history-transfer/$account").deleteRecursively()
            File(context.cacheDir, "attachments/$account").deleteRecursively()
            File(context.cacheDir, "attachment-previews/$account").deleteRecursively()
        }
        cleanupAccounts.clear()
    }

    private fun createRealJpegWithExifGps(name: String): File {
        val dir =
            File(context.cacheDir, "share-hw-${UUID.randomUUID()}").also { check(it.mkdirs()) }
        cleanupDirs += dir
        val jpeg = File(dir, name)
        val bmp = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF336699.toInt())
        FileOutputStream(jpeg).use { out ->
            check(bmp.compress(Bitmap.CompressFormat.JPEG, 92, out))
            out.fd.sync()
        }
        bmp.recycle()
        ExifInterface(jpeg.absolutePath).apply {
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,46/1,2964/100")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "122/1,25/1,984/100")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
            setAttribute(ExifInterface.TAG_MAKE, "PixelShareTestMake")
            setAttribute(ExifInterface.TAG_MODEL, "PixelShareTestModel")
            setAttribute(ExifInterface.TAG_DATETIME, "2026:12:25 01:02:03")
            saveAttributes()
        }
        return jpeg
    }

    private fun createLocalChatWithGroup(
        account: UUID,
        trustedPeer: UUID,
        blockedPeer: UUID,
        pendingPeer: UUID,
        groupId: UUID,
    ): Pair<ChatSession, MessageVault> {
        cleanupAccounts += account
        val noopTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject = JSONObject()
            }
        val session = ChatSession(context, noopTransport, "hw-user-$account", deferVaultOpen = true)
        val vault = MessageVault(context, account)
        val core = MessagingCore(vault)
        val groupStore = GroupsStore(vault)
        val groupsSession =
            GroupsSession(
                account = account,
                api = GroupsAPI(noopTransport, core.device),
                store = groupStore,
                crypto = GroupsCrypto(vault, core, groupStore),
                preparePeer = {},
                needsIdentityReview = { false },
                appContext = context,
            )
        val selfProfile = ChatProfile(account, "owner_hw", "Owner")
        val trustedProfile = ChatProfile(trustedPeer, "alice_hw", "Alice")
        val blockedProfile = ChatProfile(blockedPeer, "mallory_hw", "Mallory")
        val pendingProfile = ChatProfile(pendingPeer, "stranger_hw", "Stranger")
        val v2Group =
            GroupSnapshot(
                id = groupId,
                title = "Kyoto Crew",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(account, "Owner", "owner_hw", GroupRole.OWNER, 1, null),
                        GroupMember(trustedPeer, "Alice", "alice_hw", GroupRole.MEMBER, 1, null),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        groupsSession.groups = listOf(v2Group)
        session.profile = selfProfile
        session.sessionVault = vault
        session.sessionCore = core
        session.groups = groupsSession
        session.contacts =
            mapOf(
                trustedPeer to trustedProfile,
                blockedPeer to blockedProfile,
                pendingPeer to pendingProfile,
            )
        session.acceptedPeers = setOf(trustedPeer)
        session.blockedPeers = setOf(blockedPeer)
        session.pendingRequestPeers = setOf(pendingPeer)
        session.ready = true
        return session to vault
    }

    @Test
    fun trustedRosterExportFiltersPendingAndBlockedAndPublishesRealDirectShareShortcuts() {
        val account = UUID.randomUUID()
        val trustedPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val pendingPeer = UUID.randomUUID()
        val v2Group = UUID.randomUUID()
        val v1Group = UUID.randomUUID()

        val (session, vault) =
            createLocalChatWithGroup(account, trustedPeer, blockedPeer, pendingPeer, v2Group)
        try {
            val existingGroups = requireNotNull(session.groups).groups
            requireNotNull(session.groups).groups =
                existingGroups +
                    GroupSnapshot(
                        id = v1Group,
                        title = "Old V1",
                        epoch = 1,
                        state = "active",
                        members =
                            listOf(
                                GroupMember(account, "Owner", "owner_hw", GroupRole.OWNER, 1, null)
                            ),
                        invitations = emptyList(),
                        protocolVersion = 1,
                    )
            val exported =
                ShareDirectShortcuts.syncTrustedTargets(
                    context = context,
                    session = session,
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                )
            assertEquals(3, exported.size)
            assertTrue(exported[0].isMe)
            assertEquals(trustedPeer.toString(), exported[1].id)
            assertEquals(v2Group.toString(), exported[2].id)
            assertTrue(exported[2].isGroup)

            val saved = ShareInboxStorage.loadTrustedTargets(context.noBackupFilesDir)
            assertEquals(exported, saved)

            val shortcuts = ShortcutManagerCompat.getDynamicShortcuts(context).sortedBy { it.rank }
            assertEquals(3, shortcuts.size)
            assertEquals("share-target-me", shortcuts[0].id)
            assertEquals(0, shortcuts[0].rank)
            assertEquals("share-target-$trustedPeer", shortcuts[1].id)
            assertEquals("share-target-$v2Group", shortcuts[2].id)
            assertFalse(shortcuts.any { it.id.contains(blockedPeer.toString()) })
            assertFalse(shortcuts.any { it.id.contains(pendingPeer.toString()) })
            assertFalse(shortcuts.any { it.id.contains(v1Group.toString()) })

            // Guest-only mode clears both targets and Direct Share shortcuts atomically.
            ShareDirectShortcuts.syncTrustedTargets(
                context = context,
                session = session,
                isSignedIn = true,
                isGuest = true,
                deletionActive = false,
            )
            assertTrue(ShareInboxStorage.loadTrustedTargets(context.noBackupFilesDir).isEmpty())
            assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isEmpty())
        } finally {
            session.close()
            vault.close()
        }
    }

    @Test
    fun directShareShortcutExtraPreselectsPeerInShareReceiveActivity() {
        val records = PrivateRecords(context)
        val priorSession = records.read("session")
        val aliceId = UUID.randomUUID().toString()
        val bobId = UUID.randomUUID().toString()
        try {
            records.write("session", JSONObject().put("userID", "hw-share-preselect"))
            ShareInboxStorage.exportTrustedTargets(
                context.noBackupFilesDir,
                listOf(
                    ShareTargetEntry("me", "Me", null, isGroup = false, isMe = true),
                    ShareTargetEntry(aliceId, "Alice", "@alice", isGroup = false, isMe = false),
                    ShareTargetEntry(bobId, "Bob", "@bob", isGroup = false, isMe = false),
                ),
            )
            val sendIntent =
                Intent(context, ShareReceiveActivity::class.java).apply {
                    action = Intent.ACTION_SEND
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Bonjour tout le monde")
                    putExtra(Intent.EXTRA_SHORTCUT_ID, ShareDirectShortcuts.shortcutIdFor(aliceId))
                }
            val bootstrap = ShareReceiveActivity.loadBootstrap(context, sendIntent, "Me")
            assertTrue(bootstrap.isSignedIn)
            assertFalse(bootstrap.isGuest)
            assertNotNull(bootstrap.preselectedTarget)
            assertEquals(aliceId, bootstrap.preselectedTarget?.id)
            assertEquals("Alice", bootstrap.preselectedTarget?.displayName)
            ShareInboxStorage.deleteStagedShare(context.noBackupFilesDir, bootstrap.staged.id)

            // Also verify live ShareReceiveActivity launches cleanly on Pixel 6 with the shortcut.
            ActivityScenario.launch<ShareReceiveActivity>(sendIntent).use { scenario ->
                scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
            }
        } finally {
            if (priorSession != null) records.write("session", priorSession)
            else records.remove("session")
        }
    }

    @Test
    fun realExifGpsStrippingAndMediaKindFileAesGcmRoundTripOnPixelHardware() = runBlocking {
        val account = UUID.randomUUID()
        cleanupAccounts += account
        val repo = AttachmentRepository(context, account)

        // 1. Real JPEG with GPS EXIF written to disk -> verify EXIF is present before prepare().
        val rawJpeg = createRealJpegWithExifGps("gps-test.jpg")
        val beforeExif = ExifInterface(rawJpeg.absolutePath)
        assertNotNull(beforeExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertEquals("PixelShareTestMake", beforeExif.getAttribute(ExifInterface.TAG_MAKE))

        val photoManifest = repo.prepare(Uri.fromFile(rawJpeg), AttachmentKind.PHOTO)
        assertEquals(AttachmentKind.PHOTO, photoManifest.kind)
        assertEquals("image/jpeg", photoManifest.contentType)
        val decryptedPhoto = repo.openLocal(photoManifest)
        val afterExif = ExifInterface(decryptedPhoto.absolutePath)
        assertNull(
            "GPS latitude must be stripped",
            afterExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE),
        )
        assertNull(
            "GPS longitude must be stripped",
            afterExif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE),
        )
        assertNull("Camera Make must be stripped", afterExif.getAttribute(ExifInterface.TAG_MAKE))
        assertNull("Camera Model must be stripped", afterExif.getAttribute(ExifInterface.TAG_MODEL))
        assertNull("DateTime must be stripped", afterExif.getAttribute(ExifInterface.TAG_DATETIME))

        // 2. Real PDF staged via ShareInboxStorage -> sealed as MediaKind.file
        // (AttachmentKind.FILE).
        val pdfBytes =
            "%PDF-1.7\n1 0 obj<< /Type /Catalog >>endobj\n%%EOF\n".toByteArray(Charsets.UTF_8)
        val stagedPdf =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = context.noBackupFilesDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "../../quarterly-report\u0000.pdf",
                declaredMime = "application/pdf",
            )
        val stagedFile =
            requireNotNull(
                ShareInboxStorage.resolveStagedFile(
                    context.noBackupFilesDir,
                    stagedPdf.id,
                    stagedPdf.items.single().relativePath,
                )
            )
        val fileManifest =
            repo.prepare(
                uri = Uri.fromFile(stagedFile),
                kind = AttachmentKind.FILE,
                displayFilename = stagedPdf.items.single().descriptor.filename,
                declaredMime = stagedPdf.items.single().descriptor.mimeType,
            )
        assertEquals(AttachmentKind.FILE, fileManifest.kind)
        assertEquals("quarterly-report.pdf", fileManifest.filename)
        assertEquals("application/pdf", fileManifest.contentType)
        val ciphertextBytes = repo.ciphertext(fileManifest.original).readBytes()
        assertFalse(ciphertextBytes.contentEquals(pdfBytes))
        val decryptedPdf = repo.openLocal(fileManifest)
        assertArrayEquals(pdfBytes, decryptedPdf.readBytes())
    }

    @Test
    fun shareHostCoordinatorRoutesAllDestinationsAndEnforcesGuardsAndCleanup() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val account = UUID.randomUUID()
        val trustedPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val pendingPeer = UUID.randomUUID()
        val v2Group = UUID.randomUUID()
        val (session, vault) =
            createLocalChatWithGroup(account, trustedPeer, blockedPeer, pendingPeer, v2Group)
        val host = ShareHostCoordinator(context, scope)
        try {
            // 1. IMMERSION_BROWSER valid HTTPS + SSRF rejection
            val urlIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "https://example.com/japanese-lesson")
                }
            val urlStaged = ShareInboxStorage.stageIntentStreams(context, urlIntent)
            val browserOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            urlStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.IMMERSION_BROWSER,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.ROUTED_IMMERSION_BROWSER, browserOutcome)
            val browserOverlay = host.activeOverlay as ShareHostOverlay.ImmersionBrowser
            assertEquals("https://example.com/japanese-lesson", browserOverlay.url)
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, urlStaged.id))
            host.dismissOverlay()

            val ssrfIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "http://127.0.0.1:8080/internal")
                }
            val ssrfStaged = ShareInboxStorage.stageIntentStreams(context, ssrfIntent)
            val ssrfOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            ssrfStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.IMMERSION_BROWSER,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.REJECTED_INVALID_PAYLOAD, ssrfOutcome)
            assertNull(host.activeOverlay)
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, ssrfStaged.id))

            // 2. TRANSLATE_GRAMMAR
            val textIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Buenos días, ¿cómo estás?")
                }
            val textStaged = ShareInboxStorage.stageIntentStreams(context, textIntent)
            val translateOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            textStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.TRANSLATE_GRAMMAR,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.ROUTED_TRANSLATE_GRAMMAR, translateOutcome)
            assertEquals(
                "Buenos días, ¿cómo estás?",
                (host.activeOverlay as ShareHostOverlay.TranslateGrammar).text,
            )
            host.dismissOverlay()

            // 3. OCR_PHOTO keeps staged file alive while open and deletes on dismiss
            val rawJpeg = createRealJpegWithExifGps("sign.jpg")
            val ocrStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = rawJpeg.inputStream(),
                    declaredFilename = "sign.jpg",
                    declaredMime = "image/jpeg",
                )
            val ocrOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            ocrStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.OCR_PHOTO,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.ROUTED_OCR_PHOTO, ocrOutcome)
            val ocrOverlay = host.activeOverlay as ShareHostOverlay.OcrPhoto
            assertTrue(ocrOverlay.imageFile.isFile)
            host.dismissOverlay()
            assertNull(host.activeOverlay)

            // 4. IMPORT_HISTORY stages read-only transfer file and opens Screen.BACKUP
            val backupPayload = "VIPI-HIST-TEST-PAYLOAD".toByteArray(Charsets.UTF_8)
            val histStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = ByteArrayInputStream(backupPayload),
                    declaredFilename = "my-backup.vipihistory",
                    declaredMime = "application/x-vipi-history",
                )
            var openedBackup = false
            val histOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            histStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.IMPORT_HISTORY,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = { openedBackup = true },
                )
            assertEquals(ShareHostOutcome.ROUTED_IMPORT_HISTORY, histOutcome)
            assertTrue(openedBackup)
            val preselectedBackup = requireNotNull(host.pendingBackupFile)
            assertTrue(preselectedBackup.isFile)
            assertFalse(preselectedBackup.canWrite())
            assertArrayEquals(backupPayload, preselectedBackup.readBytes())
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, histStaged.id))
            host.consumePendingBackupFile()
            preselectedBackup.delete()

            // 5. ENCRYPTED_FILE to trusted 1:1 peer, Groups v2, and "Me" (plus untrusted rejection)
            val pdfBytes = "%PDF-1.7\n1 0 obj<<>>endobj\n".toByteArray(Charsets.UTF_8)
            val directPdf =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "syllabus.pdf",
                    declaredMime = "application/pdf",
                )
            var openedPeer: UUID? = null
            val directOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            directPdf.id,
                            trustedPeer.toString(),
                            ShareRouteDestination.ENCRYPTED_FILE,
                            ShareEtiquetteMode.SEND_QUIETLY,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = { openedPeer = it },
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.ROUTED_CONVERSATION_DIRECT, directOutcome)
            assertEquals(trustedPeer, openedPeer)
            val directOverlay = host.activeOverlay as ShareHostOverlay.ConversationDraft
            assertEquals(ShareEtiquetteMode.SEND_QUIETLY, directOverlay.etiquette)
            assertEquals(
                trustedPeer,
                (directOverlay.recipient as ShareRecipientTarget.DirectPeer).peerId,
            )
            assertEquals(1, directOverlay.stagedFiles.size)
            host.dismissOverlay()

            val groupPhoto =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = rawJpeg.inputStream(),
                    declaredFilename = "kyoto.jpg",
                    declaredMime = "image/jpeg",
                )
            var openedGroup: UUID? = null
            val groupOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            groupPhoto.id,
                            v2Group.toString(),
                            ShareRouteDestination.CHAT_MEDIA,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = { openedGroup = it },
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.ROUTED_CONVERSATION_GROUP, groupOutcome)
            assertEquals(v2Group, openedGroup)
            assertEquals(
                v2Group,
                ((host.activeOverlay as ShareHostOverlay.ConversationDraft).recipient
                        as ShareRecipientTarget.Group)
                    .groupId,
            )
            host.dismissOverlay()

            // Blocked & pending peers are strictly rejected!
            for (untrustedPeer in listOf(blockedPeer, pendingPeer)) {
                val blockedStage =
                    ShareInboxStorage.stageRawStreamForTest(
                        noBackupFilesDir = context.noBackupFilesDir,
                        input = ByteArrayInputStream(pdfBytes),
                        declaredFilename = "secret.pdf",
                        declaredMime = "application/pdf",
                    )
                val rejected =
                    host.routeHandoff(
                        request =
                            PendingShareHandoff(
                                blockedStage.id,
                                untrustedPeer.toString(),
                                ShareRouteDestination.ENCRYPTED_FILE,
                                ShareEtiquetteMode.SEND_NOW,
                            ),
                        isSignedIn = true,
                        isGuest = false,
                        deletionActive = false,
                        chat = session,
                        onOpenDirect = {},
                        onOpenGroup = {},
                        onOpenBackup = {},
                    )
                assertEquals(ShareHostOutcome.REJECTED_UNTRUSTED_TARGET, rejected)
                assertNull(
                    ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, blockedStage.id)
                )
            }

            // "Me" target opens MeCapture overlay instead of dropping silently
            val mePdf =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "me-note.pdf",
                    declaredMime = "application/pdf",
                )
            val meOutcome =
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            mePdf.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.ENCRYPTED_FILE,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.ROUTED_ME_CAPTURE, meOutcome)
            assertTrue(host.activeOverlay is ShareHostOverlay.MeCapture)
            host.dismissOverlay()

            // 6. Guest media rejection & signed-out rejection
            val guestPdf =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "guest.pdf",
                    declaredMime = "application/pdf",
                )
            assertEquals(
                ShareHostOutcome.REJECTED_GUEST_MEDIA,
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            guestPdf.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.ENCRYPTED_FILE,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = true,
                    deletionActive = false,
                    chat = session,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                ),
            )
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, guestPdf.id))

            val signedOutText = ShareInboxStorage.stageIntentStreams(context, textIntent)
            assertEquals(
                ShareHostOutcome.REJECTED_SIGNED_OUT,
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            signedOutText.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.TRANSLATE_GRAMMAR,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = false,
                    isGuest = false,
                    deletionActive = false,
                    chat = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                ),
            )
            assertNull(
                ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, signedOutText.id)
            )
        } finally {
            session.close()
            vault.close()
            scope.cancel()
        }
    }

    @Test
    fun accountDeletionEraseLocalWipesShareInboxTargetsAndDirectShareShortcutsAtomically() {
        val account = UUID.randomUUID()
        cleanupAccounts += account
        val pdfBytes = "%PDF-1.7\ndelete-me".toByteArray(Charsets.UTF_8)
        val staged =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = context.noBackupFilesDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "private.pdf",
                declaredMime = "application/pdf",
            )
        val targets =
            listOf(
                ShareTargetEntry("me", "Me", null, isGroup = false, isMe = true),
                ShareTargetEntry(
                    UUID.randomUUID().toString(),
                    "Bob",
                    "@bob",
                    isGroup = false,
                    isMe = false,
                ),
            )
        ShareInboxStorage.exportTrustedTargets(context.noBackupFilesDir, targets)
        ShareDirectShortcuts.updateTrustedShortcuts(context, targets)
        assertTrue(ShareInboxStorage.inboxDir(context.noBackupFilesDir).exists())
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isNotEmpty())

        AccountDeletion.eraseLocal(
            context,
            DeletionRecord(
                account = account,
                userID = "hw-delete-$account",
                secret = "secret-token",
                createdAt = System.currentTimeMillis(),
                phase = DeletionRecord.Phase.COMPLETED,
            ),
        )
        assertFalse(ShareInboxStorage.inboxDir(context.noBackupFilesDir).exists())
        assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, staged.id))
        assertTrue(ShareInboxStorage.loadTrustedTargets(context.noBackupFilesDir).isEmpty())
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isEmpty())
    }

    @Test
    fun wayfindAvatarPackCustomSoundMeTransitionsAndSignOutWipeOnHardware() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val host = ShareHostCoordinator(context, scope, ioDispatcher = Dispatchers.Unconfined)
        try {
            // 1. WAYFIND with geo: URI
            val geoIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "geo:35.6762,139.6503?q=Tokyo")
                }
            val geoStaged = ShareInboxStorage.stageIntentStreams(context, geoIntent)
            assertEquals(
                ShareHostOutcome.ROUTED_WAYFIND,
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            geoStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.WAYFIND,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                ),
            )
            assertEquals(
                "geo:35.6762,139.6503?q=Tokyo",
                (host.activeOverlay as ShareHostOverlay.Wayfind).locationUri,
            )
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, geoStaged.id))
            host.dismissOverlay()

            // 2. IMPORT_AVATAR_PACK with real ZIP header
            val zipBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
            val avatarStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = ByteArrayInputStream(zipBytes),
                    declaredFilename = "starter.vipiavatarpack",
                    declaredMime = "application/x-vipi-avatar-pack",
                )
            assertEquals(
                ShareHostOutcome.ROUTED_IMPORT_AVATAR_PACK,
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            avatarStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.IMPORT_AVATAR_PACK,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                ),
            )
            val avatarPreview = host.activeOverlay as ShareHostOverlay.StagedItemPreview
            assertEquals("starter.vipiavatarpack", avatarPreview.filename)
            assertTrue(avatarPreview.file.isFile)
            host.dismissOverlay()
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, avatarStaged.id))

            // 3. CUSTOM_SOUND_CANDIDATE (<= 5s WAV header)
            val wavHeader = "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.ISO_8859_1)
            val soundStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = ByteArrayInputStream(wavHeader),
                    declaredFilename = "chime.wav",
                    declaredMime = "audio/wav",
                    durationMs = 2_400L,
                )
            assertEquals(
                ShareHostOutcome.ROUTED_CUSTOM_SOUND,
                host.routeHandoff(
                    request =
                        PendingShareHandoff(
                            soundStaged.id,
                            ShareReceiveActivity.TARGET_ME_ID,
                            ShareRouteDestination.CUSTOM_SOUND_CANDIDATE,
                            ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    chat = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                ),
            )
            val soundPreview = host.activeOverlay as ShareHostOverlay.StagedItemPreview
            assertEquals(2_400L, soundPreview.durationMs)
            assertTrue(soundPreview.file.isFile)
            host.dismissOverlay()
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, soundStaged.id))

            // 4. Sign-out atomic wipe via ShareHostCoordinator.clearOnAccountSignOut()
            val targets = listOf(ShareTargetEntry("me", "Me", null, isGroup = false, isMe = true))
            ShareInboxStorage.exportTrustedTargets(context.noBackupFilesDir, targets)
            ShareDirectShortcuts.updateTrustedShortcuts(context, targets)
            val lingering =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = context.noBackupFilesDir,
                    input = ByteArrayInputStream("%PDF-1.7\nsignout".toByteArray(Charsets.UTF_8)),
                    declaredFilename = "signout.pdf",
                    declaredMime = "application/pdf",
                )
            host.clearOnAccountSignOut()
            assertFalse(ShareInboxStorage.inboxDir(context.noBackupFilesDir).exists())
            assertNull(ShareInboxStorage.loadStagedShare(context.noBackupFilesDir, lingering.id))
            assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isEmpty())
        } finally {
            scope.cancel()
        }
    }
}
