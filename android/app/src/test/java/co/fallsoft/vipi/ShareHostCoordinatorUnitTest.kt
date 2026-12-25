package co.fallsoft.vipi

import co.fallsoft.vipi.app.PendingShareHandoff
import co.fallsoft.vipi.app.ShareConversationGateway
import co.fallsoft.vipi.app.ShareHostCoordinator
import co.fallsoft.vipi.app.ShareHostOutcome
import co.fallsoft.vipi.app.ShareHostOverlay
import co.fallsoft.vipi.app.ShareReceiveActivity
import co.fallsoft.vipi.app.resolveShareGrammarTarget
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.etiquette.RoutineHintWindow
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.MediaCryptography
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.ShareEtiquetteMode
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.ShareItemDescriptor
import co.fallsoft.vipi.media.SharePayloadKind
import co.fallsoft.vipi.media.ShareRouteDestination
import co.fallsoft.vipi.media.ShareTargetEntry
import co.fallsoft.vipi.media.StagedShareItem
import co.fallsoft.vipi.media.StagedShareRecord
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Real-journal, real-crypto, real-filesystem JVM unit tests for [ShareHostCoordinator] and
 * [ShareReceiveActivity.loadBootstrapWithAuthState]. Exercises blank captions, multi-item batches,
 * external audio `VOICE_MESSAGE` (`consumeVoiceDraft = false`), `NEXT_OPEN_WINDOW` routine slot
 * resolution, SSRF browser & wayfind rejections, trusted-peer gates, and signed-out/guest/deletion
 * immediate erasure.
 */
class ShareHostCoordinatorUnitTest {
    private lateinit var noBackupDir: File
    private lateinit var cacheDir: File
    private lateinit var scope: CoroutineScope
    private lateinit var host: ShareHostCoordinator

    @Before
    fun setUp() {
        noBackupDir = Files.createTempDirectory("vipi-share-host-nobackup").toFile()
        cacheDir = Files.createTempDirectory("vipi-share-host-cache").toFile()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        host =
            ShareHostCoordinator(
                appContext = null,
                scope = scope,
                ioDispatcher = Dispatchers.Unconfined,
                noBackupDir = noBackupDir,
            )
    }

    @After
    fun tearDown() {
        scope.cancel()
        noBackupDir.deleteRecursively()
        cacheDir.deleteRecursively()
    }

    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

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

        private fun checkTx() = check(inTx) { "Vault requires transaction" }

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

    private class JournalBackedShareGateway(
        val vault: InMemoryVaultStore,
        private val cacheDir: File,
        private val noBackupDir: File,
        override val acceptedPeers: Set<UUID>,
        override val blockedPeers: Set<UUID> = emptySet(),
        override val pendingRequestPeers: Set<UUID> = emptySet(),
        override val peersNeedingRecovery: Set<UUID> = emptySet(),
        private val liveMessageRequests: Set<UUID> = emptySet(),
        private val activeV2Groups: Map<UUID, String> = emptyMap(),
        override var nowMs: Long = 1_700_000_000_000L,
    ) : ShareConversationGateway {
        val journal = MessageJournal(vault)
        val groupMessages = mutableListOf<Triple<UUID, String, List<AttachmentManifest>>>()
        var syncRequests = 0

        override val ready: Boolean = true
        override val accountId: UUID = vault.account

        override fun isMessageRequestLive(peerId: UUID): Boolean =
            peerId in pendingRequestPeers || peerId in liveMessageRequests

        override fun peerDisplayName(peerId: UUID): String = "Friend-$peerId"

        override fun activeV2GroupTitle(groupId: UUID): String? = activeV2Groups[groupId]

        override fun peerRoutineHint(peerId: UUID): PeerRoutineHint? =
            LocalRoutineStore.peerRoutineHint(vault, peerId)

        override fun createAttachmentRepository(account: UUID): AttachmentRepository =
            AttachmentRepository(
                account = account,
                cacheDir = cacheDir,
                noBackupFilesDir = noBackupDir,
            )

        override suspend fun requirePeerMedia(peerId: UUID) = Unit

        override suspend fun sendDirectText(
            peerId: UUID,
            text: String,
            features: ChatFeatures,
            silent: Boolean,
        ) {
            journal.saveDraft(
                id = UUID.randomUUID(),
                recipient = peerId,
                text = text,
                createdAt = nowMs,
                now = nowMs,
                features = features,
                silent = silent,
            )
            syncRequests++
        }

        override fun sendDirectMedia(
            peerId: UUID,
            text: String,
            manifest: AttachmentManifest,
            features: ChatFeatures,
            silent: Boolean,
            onCommitted: () -> Unit,
        ) {
            journal.saveDraft(
                id = UUID.randomUUID(),
                recipient = peerId,
                text = text,
                createdAt = nowMs,
                now = nowMs,
                attachments = listOf(manifest),
                consumeVoiceDraft = false,
                features = features,
                silent = silent,
            )
            onCommitted()
        }

        override fun requestSynchronize() {
            syncRequests++
        }

        override suspend fun sendGroupMessage(
            groupId: UUID,
            text: String,
            features: ChatFeatures,
            silent: Boolean,
            attachments: List<AttachmentManifest>,
            onCommitted: () -> Unit,
        ) {
            require(text.isNotBlank() || attachments.isNotEmpty())
            groupMessages += Triple(groupId, text, attachments)
            onCommitted()
        }

        fun savedDrafts(): List<DraftChat> = vault.transaction {
            vault.ids("draft").mapNotNull { id -> vault.get("draft", id)?.let(DraftChat::parse) }
        }
    }

    @Test
    fun commitConversationDraftSynthesizesBlankCaptionMultiItemBatchAndExternalVoiceAudio() =
        runBlocking {
            val ownId = UUID.randomUUID()
            val aliceId = UUID.randomUUID()
            val vault = InMemoryVaultStore(ownId)
            val gateway =
                JournalBackedShareGateway(
                    vault = vault,
                    cacheDir = cacheDir,
                    noBackupDir = noBackupDir,
                    acceptedPeers = setOf(aliceId),
                )

            // 1. Blank caption on 1:1 file share must synthesize non-blank placeholder
            // ("report.pdf")
            val pdfBytes = "%PDF-1.7\nsingle-blank-caption".toByteArray(Charsets.UTF_8)
            val singleStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = noBackupDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "report.pdf",
                    declaredMime = "application/pdf",
                )
            val singleOutcome =
                host.routeHandoffWithGateway(
                    request =
                        PendingShareHandoff(
                            shareId = singleStaged.id,
                            targetId = aliceId.toString(),
                            destination = ShareRouteDestination.ENCRYPTED_FILE,
                            etiquette = ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    gateway = gateway,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.ROUTED_CONVERSATION_DIRECT, singleOutcome)
            val singleDraft = host.activeOverlay as ShareHostOverlay.ConversationDraft
            val singleResult =
                host.commitConversationDraftWithGateway(
                    gateway = gateway,
                    draft = singleDraft,
                    caption = "   ",
                    etiquette = ShareEtiquetteMode.SEND_NOW,
                )
            assertTrue(singleResult.isSuccess)
            assertNull(host.activeOverlay)
            assertNull(ShareInboxStorage.loadStagedShare(noBackupDir, singleStaged.id))

            val firstDrafts = gateway.savedDrafts()
            assertEquals(1, firstDrafts.size)
            assertEquals("report.pdf", firstDrafts[0].text)
            assertEquals(AttachmentKind.FILE, firstDrafts[0].attachments.single().kind)

            // 2. Multi-item batch (idx == 0 with caption, idx == 1 without caption -> synthesized!)
            val jpegWithExif = buildJpegWithApp1Exif("SecretCameraGPS")
            val twoItemRecord =
                stageMultiFileRecord(
                    listOf(
                        Triple("first.pdf", "application/pdf", pdfBytes),
                        Triple("second.jpg", "image/jpeg", jpegWithExif),
                    )
                )
            host.routeHandoffWithGateway(
                request =
                    PendingShareHandoff(
                        shareId = twoItemRecord.id,
                        targetId = aliceId.toString(),
                        destination = ShareRouteDestination.ENCRYPTED_FILE,
                        etiquette = ShareEtiquetteMode.SEND_NOW,
                    ),
                isSignedIn = true,
                isGuest = false,
                deletionActive = false,
                gateway = gateway,
                onOpenDirect = {},
                onOpenGroup = {},
                onOpenBackup = {},
            )
            val batchOverlay = host.activeOverlay as ShareHostOverlay.ConversationDraft
            val batchCommit =
                host.commitConversationDraftWithGateway(
                    gateway = gateway,
                    draft = batchOverlay,
                    caption = "Two files attached",
                    etiquette = ShareEtiquetteMode.SEND_NOW,
                )
            assertTrue(batchCommit.isSuccess)
            val afterBatch = gateway.savedDrafts()
            assertEquals(3, afterBatch.size)
            val batchTexts = afterBatch.map { it.text }.toSet()
            assertTrue("Two files attached" in batchTexts)
            assertTrue("second.jpg" in batchTexts)
            // Verify the JPEG inside the multi-item ENCRYPTED_FILE batch had EXIF stripped!
            val secondManifest = afterBatch.first { it.text == "second.jpg" }.attachments.single()
            val repo = gateway.createAttachmentRepository(ownId)
            val decryptedSecond = repo.openLocal(secondManifest)
            assertFalse(
                String(decryptedSecond.readBytes(), Charsets.ISO_8859_1).contains("SecretCameraGPS")
            )

            // 3. External OS-shared VOICE attachment commits without requiring VoiceDrafts.RECORD
            val voiceManifest =
                AttachmentManifest(
                    id = UUID.randomUUID(),
                    kind = AttachmentKind.VOICE,
                    key = MediaCryptography.freshKey(),
                    original =
                        MediaPart(
                            blobId = UUID.randomUUID(),
                            role = "original",
                            plaintextBytes = 1024L,
                            ciphertextBytes = 1052L,
                            ciphertextSHA256 = "2".repeat(64),
                        ),
                    thumbnail = null,
                    filename = "voice.m4a",
                    contentType = "audio/mp4",
                    width = null,
                    height = null,
                    durationMillis = 4_000L,
                )
            assertEquals(
                "Voice message",
                ShareHostCoordinator.synthesizeAttachmentText("", 0, voiceManifest),
            )
            assertEquals(
                "Photo",
                ShareHostCoordinator.synthesizeAttachmentText(
                    "",
                    1,
                    voiceManifest.copy(kind = AttachmentKind.PHOTO, filename = "photo.jpg"),
                ),
            )
            assertEquals(
                "Video",
                ShareHostCoordinator.synthesizeAttachmentText(
                    "",
                    0,
                    voiceManifest.copy(kind = AttachmentKind.VIDEO, filename = "video.mp4"),
                ),
            )
            // Confirm consumeVoiceDraft=true WOULD throw when no recorder draft exists, whereas
            // gateway.sendDirectMedia (consumeVoiceDraft=false) succeeds cleanly!
            try {
                gateway.journal.saveDraft(
                    id = UUID.randomUUID(),
                    recipient = aliceId,
                    text = "Voice message",
                    createdAt = gateway.nowMs,
                    now = gateway.nowMs,
                    attachments = listOf(voiceManifest),
                    consumeVoiceDraft = true,
                )
                fail("Expected consumeVoiceDraft=true without VoiceDrafts.RECORD to fail")
            } catch (_: IllegalArgumentException) {
                // Expected when recorder draft is absent (requireNotNull throws
                // IllegalArgumentException)
            }
            var committed = false
            gateway.sendDirectMedia(
                peerId = aliceId,
                text = ShareHostCoordinator.synthesizeAttachmentText("", 0, voiceManifest),
                manifest = voiceManifest,
                features = ChatFeatures.EMPTY,
                silent = false,
                onCommitted = { committed = true },
            )
            assertTrue(committed)
            assertEquals(4, gateway.savedDrafts().size)
        }

    @Test
    fun nextOpenWindowResolvesDeferredRoutineSlotOrFallsBackToSilent() = runBlocking {
        val ownId = UUID.randomUUID()
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val vault = InMemoryVaultStore(ownId)
        // Mark aliceId as trusted in MessageRequests so LocalRoutineStore accepts her routine_hint.
        val nowNyNight =
            ZonedDateTime.of(2026, 6, 15, 2, 0, 0, 0, ZoneId.of("America/New_York"))
                .toInstant()
                .toEpochMilli()
        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, aliceId)
            val aliceHint =
                PeerRoutineHint(
                    revision = 10L,
                    enabled = true,
                    tz = "America/New_York",
                    windows =
                        listOf(
                            RoutineHintWindow(
                                kind = RoutineWindowKind.DOWNTIME,
                                days = WeekdayMask.ALL_DAYS,
                                startMin = 22 * 60,
                                endMin = 7 * 60,
                            )
                        ),
                )
            LocalRoutineStore.receivePeerInTransaction(
                vault = vault,
                peer = aliceId,
                raw = aliceHint.toCanonicalJson(),
                nowMs = nowNyNight,
            )
        }
        val gateway =
            JournalBackedShareGateway(
                vault = vault,
                cacheDir = cacheDir,
                noBackupDir = noBackupDir,
                acceptedPeers = setOf(aliceId, bobId),
                nowMs = nowNyNight,
            )

        // Alice has active downtime window -> resolves EtiquetteMode.DEFER + NEXT_OPEN > nowMs
        val aliceTextShare =
            stageTextRecord("Check this out tomorrow morning", createdAtMs = nowNyNight)
        host.routeHandoffWithGateway(
            request =
                PendingShareHandoff(
                    shareId = aliceTextShare.id,
                    targetId = aliceId.toString(),
                    destination = ShareRouteDestination.ENCRYPTED_FILE,
                    etiquette = ShareEtiquetteMode.NEXT_OPEN_WINDOW,
                ),
            isSignedIn = true,
            isGuest = false,
            deletionActive = false,
            gateway = gateway,
            onOpenDirect = {},
            onOpenGroup = {},
            onOpenBackup = {},
            nowMs = nowNyNight,
        )
        val aliceDraft = host.activeOverlay as ShareHostOverlay.ConversationDraft
        assertTrue(
            host
                .commitConversationDraftWithGateway(
                    gateway = gateway,
                    draft = aliceDraft,
                    caption = aliceDraft.initialText,
                    etiquette = ShareEtiquetteMode.NEXT_OPEN_WINDOW,
                    senderTz = "UTC",
                )
                .isSuccess
        )
        val savedAlice = gateway.savedDrafts().single { it.recipient == aliceId }
        assertTrue(savedAlice.silent)
        val aliceEtiquette = requireNotNull(savedAlice.features.etiquette)
        assertEquals(EtiquetteMode.DEFER, aliceEtiquette.mode)
        assertEquals(EtiquetteBucket.NEXT_OPEN, aliceEtiquette.bucket)
        assertEquals("America/New_York", aliceEtiquette.targetTz)
        assertTrue(requireNotNull(aliceEtiquette.deliverAlertAtMs) > nowNyNight)

        // Bob has no routine_hint -> NEXT_OPEN_WINDOW falls back cleanly to EtiquetteMode.SILENT
        val bobTextShare =
            stageTextRecord("Quiet message without routine hint", createdAtMs = nowNyNight)
        host.routeHandoffWithGateway(
            request =
                PendingShareHandoff(
                    shareId = bobTextShare.id,
                    targetId = bobId.toString(),
                    destination = ShareRouteDestination.ENCRYPTED_FILE,
                    etiquette = ShareEtiquetteMode.NEXT_OPEN_WINDOW,
                ),
            isSignedIn = true,
            isGuest = false,
            deletionActive = false,
            gateway = gateway,
            onOpenDirect = {},
            onOpenGroup = {},
            onOpenBackup = {},
            nowMs = nowNyNight,
        )
        val bobDraft = host.activeOverlay as ShareHostOverlay.ConversationDraft
        assertTrue(
            host
                .commitConversationDraftWithGateway(
                    gateway = gateway,
                    draft = bobDraft,
                    caption = bobDraft.initialText,
                    etiquette = ShareEtiquetteMode.NEXT_OPEN_WINDOW,
                    senderTz = "UTC",
                )
                .isSuccess
        )
        val savedBob = gateway.savedDrafts().single { it.recipient == bobId }
        assertTrue(savedBob.silent)
        assertEquals(EtiquetteMode.SILENT, savedBob.features.etiquette?.mode)
    }

    @Test
    fun immersionBrowserAndMeTransitionRejectSsrfLoopbackMetadataAndNonHttps() = runBlocking {
        val ssrfUrls =
            listOf(
                "http://127.0.0.1:8080/admin",
                "https://127.0.0.1/internal",
                "https://169.254.169.254/latest/meta-data/",
                "https://internal.localhost/secret",
                "https://[::1]/loopback",
                "http://en.wikipedia.org/wiki/Cleartext",
                "javascript:alert(1)",
            )
        for (unsafeUrl in ssrfUrls) {
            val staged = stageTextRecord(unsafeUrl, SharePayloadKind.URL)
            val outcome =
                host.routeHandoffWithGateway(
                    request =
                        PendingShareHandoff(
                            shareId = staged.id,
                            targetId = ShareReceiveActivity.TARGET_ME_ID,
                            destination = ShareRouteDestination.IMMERSION_BROWSER,
                            etiquette = ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    gateway = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(
                "Expected SSRF rejection for $unsafeUrl",
                ShareHostOutcome.REJECTED_INVALID_PAYLOAD,
                outcome,
            )
            assertNull(host.activeOverlay)
            assertNull(ShareInboxStorage.loadStagedShare(noBackupDir, staged.id))
        }

        val safeUrl = "https://en.wikipedia.org/wiki/Tokyo"
        val safeStaged = stageTextRecord(safeUrl, SharePayloadKind.URL)
        val safeOutcome =
            host.routeHandoffWithGateway(
                request =
                    PendingShareHandoff(
                        shareId = safeStaged.id,
                        targetId = ShareReceiveActivity.TARGET_ME_ID,
                        destination = ShareRouteDestination.IMMERSION_BROWSER,
                        etiquette = ShareEtiquetteMode.SEND_NOW,
                    ),
                isSignedIn = true,
                isGuest = false,
                deletionActive = false,
                gateway = null,
                onOpenDirect = {},
                onOpenGroup = {},
                onOpenBackup = {},
            )
        assertEquals(ShareHostOutcome.ROUTED_IMMERSION_BROWSER, safeOutcome)
        assertEquals(safeUrl, (host.activeOverlay as ShareHostOverlay.ImmersionBrowser).url)
        host.dismissOverlay()

        // MeCapture -> transitionMeToBrowser must also enforce ImmersionBrowserUrlPolicy
        val meStaged = stageTextRecord("https://en.wikipedia.org/wiki/Kyoto", SharePayloadKind.URL)
        host.routeHandoffWithGateway(
            request =
                PendingShareHandoff(
                    shareId = meStaged.id,
                    targetId = ShareReceiveActivity.TARGET_ME_ID,
                    destination = ShareRouteDestination.ENCRYPTED_FILE,
                    etiquette = ShareEtiquetteMode.SEND_NOW,
                ),
            isSignedIn = true,
            isGuest = false,
            deletionActive = false,
            gateway = null,
            onOpenDirect = {},
            onOpenGroup = {},
            onOpenBackup = {},
        )
        val meOverlay = host.activeOverlay as ShareHostOverlay.MeCapture
        host.transitionMeToBrowser(meOverlay, "https://127.0.0.1/ssrf")
        assertTrue(host.activeOverlay is ShareHostOverlay.MeCapture)
        host.transitionMeToBrowser(meOverlay, "https://en.wikipedia.org/wiki/Kyoto")
        assertTrue(host.activeOverlay is ShareHostOverlay.ImmersionBrowser)
    }

    @Test
    fun trustedDirectPeerGateRejectsSelfBlockedPendingRecoveryUnacceptedAndLiveMessageRequest() =
        runBlocking {
            val ownId = UUID.randomUUID()
            val trustedId = UUID.randomUUID()
            val unacceptedId = UUID.randomUUID()
            val blockedId = UUID.randomUUID()
            val pendingId = UUID.randomUUID()
            val recoveryId = UUID.randomUUID()
            val liveReqId = UUID.randomUUID()

            val gateway =
                JournalBackedShareGateway(
                    vault = InMemoryVaultStore(ownId),
                    cacheDir = cacheDir,
                    noBackupDir = noBackupDir,
                    acceptedPeers =
                        setOf(ownId, trustedId, blockedId, pendingId, recoveryId, liveReqId),
                    blockedPeers = setOf(blockedId),
                    pendingRequestPeers = setOf(pendingId),
                    peersNeedingRecovery = setOf(recoveryId),
                    liveMessageRequests = setOf(liveReqId),
                )

            assertTrue(host.isTrustedDirectPeer(gateway, trustedId))
            assertFalse(host.isTrustedDirectPeer(gateway, ownId))
            assertFalse(host.isTrustedDirectPeer(gateway, unacceptedId))
            assertFalse(host.isTrustedDirectPeer(gateway, blockedId))
            assertFalse(host.isTrustedDirectPeer(gateway, pendingId))
            assertFalse(host.isTrustedDirectPeer(gateway, recoveryId))
            assertFalse(host.isTrustedDirectPeer(gateway, liveReqId))

            val untrustedTargets =
                listOf(
                    ownId.toString(),
                    unacceptedId.toString(),
                    blockedId.toString(),
                    pendingId.toString(),
                    recoveryId.toString(),
                    liveReqId.toString(),
                    "not-a-valid-uuid",
                )
            val pdfBytes = "%PDF-1.7\ntrust-check".toByteArray(Charsets.UTF_8)
            for (targetId in untrustedTargets) {
                val staged =
                    ShareInboxStorage.stageRawStreamForTest(
                        noBackupFilesDir = noBackupDir,
                        input = ByteArrayInputStream(pdfBytes),
                        declaredFilename = "private.pdf",
                        declaredMime = "application/pdf",
                    )
                val outcome =
                    host.routeHandoffWithGateway(
                        request =
                            PendingShareHandoff(
                                shareId = staged.id,
                                targetId = targetId,
                                destination = ShareRouteDestination.ENCRYPTED_FILE,
                                etiquette = ShareEtiquetteMode.SEND_NOW,
                            ),
                        isSignedIn = true,
                        isGuest = false,
                        deletionActive = false,
                        gateway = gateway,
                        onOpenDirect = { fail("Must not open conversation for $targetId") },
                        onOpenGroup = { fail("Must not open group for $targetId") },
                        onOpenBackup = {},
                    )
                assertEquals(
                    "Expected REJECTED_UNTRUSTED_TARGET for $targetId",
                    ShareHostOutcome.REJECTED_UNTRUSTED_TARGET,
                    outcome,
                )
                assertNull(host.activeOverlay)
                assertNull(ShareInboxStorage.loadStagedShare(noBackupDir, staged.id))
            }
        }

    @Test
    fun deletionActiveSignedOutAndGuestMediaImmediatelyRejectAndEraseWithoutCopyingStreams() =
        runBlocking {
            val pdfBytes = "%PDF-1.7\nsensitive".toByteArray(Charsets.UTF_8)

            // 1. deletionActive = true -> REJECTED_DELETION_ACTIVE + immediate staged dir erase
            val delStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = noBackupDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "del.pdf",
                )
            val delOutcome =
                host.routeHandoffWithGateway(
                    request =
                        PendingShareHandoff(
                            shareId = delStaged.id,
                            targetId = ShareReceiveActivity.TARGET_ME_ID,
                            destination = ShareRouteDestination.ENCRYPTED_FILE,
                            etiquette = ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = true,
                    gateway = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.REJECTED_DELETION_ACTIVE, delOutcome)
            assertNull(ShareInboxStorage.loadStagedShare(noBackupDir, delStaged.id))

            // 2. isSignedIn = false -> REJECTED_SIGNED_OUT + immediate staged dir erase
            val signedOutStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = noBackupDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "out.pdf",
                )
            val signedOutOutcome =
                host.routeHandoffWithGateway(
                    request =
                        PendingShareHandoff(
                            shareId = signedOutStaged.id,
                            targetId = ShareReceiveActivity.TARGET_ME_ID,
                            destination = ShareRouteDestination.ENCRYPTED_FILE,
                            etiquette = ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = false,
                    isGuest = false,
                    deletionActive = false,
                    gateway = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.REJECTED_SIGNED_OUT, signedOutOutcome)
            assertNull(ShareInboxStorage.loadStagedShare(noBackupDir, signedOutStaged.id))

            // 3. isGuest = true on file/media -> REJECTED_GUEST_MEDIA + immediate staged dir erase
            val guestMediaStaged =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = noBackupDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "guest.pdf",
                )
            val guestOutcome =
                host.routeHandoffWithGateway(
                    request =
                        PendingShareHandoff(
                            shareId = guestMediaStaged.id,
                            targetId = ShareReceiveActivity.TARGET_ME_ID,
                            destination = ShareRouteDestination.ENCRYPTED_FILE,
                            etiquette = ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = true,
                    deletionActive = false,
                    gateway = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.REJECTED_GUEST_MEDIA, guestOutcome)
            assertNull(ShareInboxStorage.loadStagedShare(noBackupDir, guestMediaStaged.id))

            // 4. ShareReceiveActivity.loadBootstrapWithAuthState gates stream copying BEFORE disk
            // I/O!
            ShareInboxStorage.exportTrustedTargets(
                noBackupDir,
                listOf(
                    ShareTargetEntry("me", "Me", null, isGroup = false, isMe = true),
                    ShareTargetEntry(
                        UUID.randomUUID().toString(),
                        "Alice",
                        "@alice",
                        isGroup = false,
                        isMe = false,
                    ),
                ),
            )
            val stageInvocations = AtomicInteger(0)
            val signedOutBootstrap =
                ShareReceiveActivity.loadBootstrapWithAuthState(
                    noBackupFilesDir = noBackupDir,
                    isSignedIn = false,
                    isGuest = false,
                    hasStreamUris = true,
                    incoming = null,
                    meLabel = "Me",
                    stageStreams = {
                        stageInvocations.incrementAndGet()
                        error("Must never copy streams when signed out")
                    },
                )
            assertFalse(signedOutBootstrap.isSignedIn)
            assertEquals(0, stageInvocations.get())
            assertEquals(1, signedOutBootstrap.targets.size)
            assertTrue(signedOutBootstrap.targets.single().isMe)

            val guestStreamBootstrap =
                ShareReceiveActivity.loadBootstrapWithAuthState(
                    noBackupFilesDir = noBackupDir,
                    isSignedIn = true,
                    isGuest = true,
                    hasStreamUris = true,
                    incoming = null,
                    meLabel = "Me",
                    stageStreams = {
                        stageInvocations.incrementAndGet()
                        error("Must never copy media streams for guest sessions")
                    },
                )
            assertTrue(guestStreamBootstrap.isSignedIn)
            assertTrue(guestStreamBootstrap.isGuest)
            assertEquals(0, stageInvocations.get())
            assertEquals(1, guestStreamBootstrap.targets.size)

            // 5. Rotation restores existing staged share ID without re-copying streams
            val existingShare =
                ShareInboxStorage.stageRawStreamForTest(
                    noBackupFilesDir = noBackupDir,
                    input = ByteArrayInputStream(pdfBytes),
                    declaredFilename = "rotated.pdf",
                )
            val rotatedBootstrap =
                ShareReceiveActivity.loadBootstrapWithAuthState(
                    noBackupFilesDir = noBackupDir,
                    isSignedIn = true,
                    isGuest = false,
                    hasStreamUris = true,
                    incoming = null,
                    meLabel = "Me",
                    restoredShareId = existingShare.id,
                    stageStreams = {
                        stageInvocations.incrementAndGet()
                        error("Must reuse restoredShareId across rotation")
                    },
                )
            assertEquals(existingShare.id, rotatedBootstrap.staged.id)
            assertEquals(0, stageInvocations.get())
        }

    @Test
    fun wayfindCanonicalizesGeoAndRejectsMultilineAndNonMapSsrfHosts() = runBlocking {
        assertEquals(
            "geo:35.6762,139.6503",
            ShareHostCoordinator.safeWayfindUri("geo:35.6762,139.6503?q=Tokyo+Station"),
        )
        assertEquals(
            "https://maps.google.com/maps?q=Shibuya",
            ShareHostCoordinator.safeWayfindUri("https://maps.google.com/maps?q=Shibuya"),
        )
        val invalidLocations =
            listOf(
                "geo:0,0?q=line1\nline2",
                "geo:95.0,139.0",
                "geo:35.0,199.0",
                "geo:not,coords",
                "http://maps.google.localhost:8080/maps",
                "https://maps.google.localhost/maps",
                "https://evilgoogle.com/maps",
                "https://user:pass@maps.google.com/maps",
                "https://maps.google.com:8443/maps",
                "https://127.0.0.1/maps",
                "https://en.wikipedia.org/wiki/Tokyo",
            )
        for (bad in invalidLocations) {
            assertNull(
                "Expected safeWayfindUri null for $bad",
                ShareHostCoordinator.safeWayfindUri(bad),
            )
            val staged = stageTextRecord(bad, SharePayloadKind.LOCATION)
            val outcome =
                host.routeHandoffWithGateway(
                    request =
                        PendingShareHandoff(
                            shareId = staged.id,
                            targetId = ShareReceiveActivity.TARGET_ME_ID,
                            destination = ShareRouteDestination.WAYFIND,
                            etiquette = ShareEtiquetteMode.SEND_NOW,
                        ),
                    isSignedIn = true,
                    isGuest = false,
                    deletionActive = false,
                    gateway = null,
                    onOpenDirect = {},
                    onOpenGroup = {},
                    onOpenBackup = {},
                )
            assertEquals(ShareHostOutcome.REJECTED_INVALID_PAYLOAD, outcome)
            assertNull(ShareInboxStorage.loadStagedShare(noBackupDir, staged.id))
        }

        val goodGeo = stageTextRecord("geo:35.6762,139.6503?q=Shinjuku", SharePayloadKind.LOCATION)
        val goodOutcome =
            host.routeHandoffWithGateway(
                request =
                    PendingShareHandoff(
                        shareId = goodGeo.id,
                        targetId = ShareReceiveActivity.TARGET_ME_ID,
                        destination = ShareRouteDestination.WAYFIND,
                        etiquette = ShareEtiquetteMode.SEND_NOW,
                    ),
                isSignedIn = true,
                isGuest = false,
                deletionActive = false,
                gateway = null,
                onOpenDirect = {},
                onOpenGroup = {},
                onOpenBackup = {},
            )
        assertEquals(ShareHostOutcome.ROUTED_WAYFIND, goodOutcome)
        val wayfind = host.activeOverlay as ShareHostOverlay.Wayfind
        assertEquals("geo:35.6762,139.6503", wayfind.safeExternalUri)
    }

    @Test
    fun resolveShareGrammarTargetSelectsDistinctNonTautologicalLanguageAndText() {
        // 1. Source already in target language ("ja") -> analyze source directly in "ja"
        assertEquals(
            "東京に行きます" to "ja",
            resolveShareGrammarTarget(
                sourceText = "東京に行きます",
                translatedText = "I am going to Tokyo",
                detectedLang = "ja",
                knownLanguage = "en",
                targetLanguage = "ja",
            ),
        )
        // 2. Source detected in another flagship language ("de") while target is "ja" -> keep "de"!
        assertEquals(
            "Ich gehe nach Hause" to "de",
            resolveShareGrammarTarget(
                sourceText = "Ich gehe nach Hause",
                translatedText = "家に帰ります",
                detectedLang = "de",
                knownLanguage = "en",
                targetLanguage = "ja",
            ),
        )
        // 3. Source in known language ("en") translated into target ("ja") -> analyze translation!
        assertEquals(
            "家に帰ります" to "ja",
            resolveShareGrammarTarget(
                sourceText = "I am going home",
                translatedText = "家に帰ります",
                detectedLang = "en",
                knownLanguage = "en",
                targetLanguage = "ja",
            ),
        )
    }

    private fun stageTextRecord(
        text: String,
        kind: SharePayloadKind = SharePayloadKind.TEXT,
        createdAtMs: Long = System.currentTimeMillis(),
    ): StagedShareRecord {
        val shareId = UUID.randomUUID().toString()
        val dir = File(ShareInboxStorage.inboxDir(noBackupDir), shareId).apply { mkdirs() }
        val record =
            StagedShareRecord(
                id = shareId,
                createdAtMs = createdAtMs,
                items =
                    listOf(
                        StagedShareItem(
                            relativePath = null,
                            descriptor =
                                ShareItemDescriptor(
                                    kind = kind,
                                    mimeType = "text/plain",
                                    filename = "shared.txt",
                                    sizeBytes = text.toByteArray(Charsets.UTF_8).size.toLong(),
                                    textOrUrl = text,
                                ),
                            spoofedExtension = false,
                            rejectedReason = null,
                        )
                    ),
                truncatedCount = 0,
                rejectedCount = 0,
            )
        FileOutputStream(File(dir, "manifest.json")).use {
            it.write(record.toJson().toString().toByteArray(Charsets.UTF_8))
        }
        return record
    }

    private fun stageMultiFileRecord(
        files: List<Triple<String, String, ByteArray>>,
        createdAtMs: Long = System.currentTimeMillis(),
    ): StagedShareRecord {
        val shareId = UUID.randomUUID().toString()
        val dir = File(ShareInboxStorage.inboxDir(noBackupDir), shareId).apply { mkdirs() }
        val items = files.mapIndexed { idx, (name, mime, bytes) ->
            ShareInboxStorage.stageStreamBytes(
                shareDir = dir,
                index = idx,
                input = ByteArrayInputStream(bytes),
                declaredFilename = name,
                declaredMime = mime,
                durationMs = null,
            )
        }
        val record =
            StagedShareRecord(
                id = shareId,
                createdAtMs = createdAtMs,
                items = items,
                truncatedCount = 0,
                rejectedCount = items.count { it.rejectedReason != null },
            )
        FileOutputStream(File(dir, "manifest.json")).use {
            it.write(record.toJson().toString().toByteArray(Charsets.UTF_8))
        }
        return record
    }

    private fun buildJpegWithApp1Exif(markerPayload: String): ByteArray {
        val img = BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                img.setRGB(x, y, Color(x * 12, y * 12, 120).rgb)
            }
        }
        val clean = ByteArrayOutputStream().also { ImageIO.write(img, "jpg", it) }.toByteArray()
        val app1Body = ("Exif\u0000\u0000II*\u0000$markerPayload").toByteArray(Charsets.ISO_8859_1)
        val segLen = app1Body.size + 2
        val out = ByteArrayOutputStream()
        out.write(clean, 0, 2) // FF D8
        out.write(0xFF)
        out.write(0xE1) // APP1 EXIF
        out.write((segLen ushr 8) and 0xFF)
        out.write(segLen and 0xFF)
        out.write(app1Body)
        out.write(clean, 2, clean.size - 2)
        return out.toByteArray()
    }
}
