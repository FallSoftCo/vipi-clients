package co.fallsoft.vipi

import co.fallsoft.vipi.app.ShareDirectShortcuts
import co.fallsoft.vipi.app.ShareHostCoordinator
import co.fallsoft.vipi.app.ShareReceiveActivity
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.ShareEtiquetteMode
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.SharePayloadKind
import co.fallsoft.vipi.media.ShareRouteDestination
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pure-JVM unit tests for Universal Share live roster projection, Direct Share shortcut ID
 * resolution, wire-name parsing, staged path containment, and attachment kind mapping.
 */
class ShareLiveRoutingUnitTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("vipi-share-live-routing-test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun trustedRosterFiltersOutBlockedPendingRecoveryUnacceptedLiveReqSelfAndV1GroupsWhilePinningMeFirst() {
        val ownId = UUID.randomUUID()
        val recentTrustedId = UUID.randomUUID()
        val alphaTrustedId = UUID.randomUUID()
        val unacceptedContactId = UUID.randomUUID()
        val blockedId = UUID.randomUUID()
        val pendingId = UUID.randomUUID()
        val recoveryId = UUID.randomUUID()
        val liveRequestId = UUID.randomUUID()
        val v2GroupId = UUID.randomUUID()
        val v1GroupId = UUID.randomUUID()
        val departedV2GroupId = UUID.randomUUID()

        val contacts =
            mapOf(
                ownId to ChatProfile(ownId, "self", "Self"),
                recentTrustedId to ChatProfile(recentTrustedId, "zoe", "Zoe"),
                alphaTrustedId to ChatProfile(alphaTrustedId, "alice", "Alice"),
                unacceptedContactId to ChatProfile(unacceptedContactId, " directory", "Unaccepted"),
                blockedId to ChatProfile(blockedId, "mallory", "Mallory"),
                pendingId to ChatProfile(pendingId, "stranger", "Stranger"),
                recoveryId to ChatProfile(recoveryId, "rotated", "RotatedKey"),
                liveRequestId to ChatProfile(liveRequestId, "requester", "LiveRequester"),
            )
        val selfMember = GroupMember(ownId, "Self", "self", GroupRole.OWNER, 1, null)
        val activeGroups =
            listOf(
                GroupSnapshot(
                    id = v2GroupId,
                    title = "Tokyo Study Group",
                    epoch = 2,
                    state = "active",
                    members = listOf(selfMember),
                    invitations = emptyList(),
                    protocolVersion = 2,
                ),
                GroupSnapshot(
                    id = v1GroupId,
                    title = "Legacy V1 Group",
                    epoch = 1,
                    state = "active",
                    members = listOf(selfMember),
                    invitations = emptyList(),
                    protocolVersion = 1,
                ),
                GroupSnapshot(
                    id = departedV2GroupId,
                    title = "No Role Group",
                    epoch = 3,
                    state = "active",
                    members = emptyList(),
                    invitations = emptyList(),
                    protocolVersion = 2,
                ),
            )

        val acceptedPeers =
            setOf(
                ownId,
                recentTrustedId,
                alphaTrustedId,
                blockedId,
                pendingId,
                recoveryId,
                liveRequestId,
            )
        val targets =
            ShareDirectShortcuts.buildTrustedTargets(
                meLabel = "Me",
                ownId = ownId,
                contacts = contacts,
                acceptedThreadPeerIds = listOf(recentTrustedId, unacceptedContactId),
                acceptedPeers = acceptedPeers,
                blockedPeers = setOf(blockedId),
                pendingRequestPeers = setOf(pendingId),
                activeGroups = activeGroups,
                peersNeedingRecovery = setOf(recoveryId),
                isMessageRequestLive = { it == pendingId || it == liveRequestId },
            )

        assertEquals(4, targets.size)
        assertTrue(targets[0].isMe)
        assertEquals(ShareReceiveActivity.TARGET_ME_ID, targets[0].id)
        assertEquals(recentTrustedId.toString(), targets[1].id)
        assertEquals("Zoe", targets[1].displayName)
        assertEquals("@zoe", targets[1].handle)
        assertFalse(targets[1].isGroup)
        assertEquals(alphaTrustedId.toString(), targets[2].id)
        assertEquals(v2GroupId.toString(), targets[3].id)
        assertTrue(targets[3].isGroup)
        assertEquals("Tokyo Study Group", targets[3].displayName)

        val exportedIds = targets.map { it.id }.toSet()
        assertFalse(ownId.toString() in exportedIds)
        assertFalse(unacceptedContactId.toString() in exportedIds)
        assertFalse(blockedId.toString() in exportedIds)
        assertFalse(pendingId.toString() in exportedIds)
        assertFalse(recoveryId.toString() in exportedIds)
        assertFalse(liveRequestId.toString() in exportedIds)
        assertFalse(v1GroupId.toString() in exportedIds)
        assertFalse(departedV2GroupId.toString() in exportedIds)

        ShareInboxStorage.exportTrustedTargets(tempDir, targets)
        val persisted = ShareInboxStorage.loadTrustedTargets(tempDir)
        assertEquals(targets, persisted)

        ShareInboxStorage.clearTrustedTargets(tempDir)
        assertTrue(ShareInboxStorage.loadTrustedTargets(tempDir).isEmpty())
    }

    @Test
    fun directShareShortcutIdRoundTripsAndPreselectsMatchingTrustedTargetOnly() {
        val aliceUuid = UUID.randomUUID()
        val aliceId = aliceUuid.toString()
        val blockedId = UUID.randomUUID().toString()
        val shortcut = ShareDirectShortcuts.shortcutIdFor(aliceId)
        assertEquals("share-target-$aliceId", shortcut)
        assertEquals(aliceId, ShareDirectShortcuts.targetIdFromShortcutId(shortcut))
        assertEquals(
            ShareReceiveActivity.TARGET_ME_ID,
            ShareDirectShortcuts.targetIdFromShortcutId(
                ShareDirectShortcuts.shortcutIdFor(ShareReceiveActivity.TARGET_ME_ID)
            ),
        )
        assertNull(ShareDirectShortcuts.targetIdFromShortcutId("   "))

        val targets =
            ShareDirectShortcuts.buildTrustedTargets(
                meLabel = "Me",
                ownId = UUID.randomUUID(),
                contacts = mapOf(aliceUuid to ChatProfile(aliceUuid, "alice", "Alice")),
                acceptedThreadPeerIds = emptyList(),
                acceptedPeers = setOf(aliceUuid),
                blockedPeers = emptySet(),
                pendingRequestPeers = emptySet(),
                activeGroups = emptyList(),
            )
        val matched =
            ShareReceiveActivity.resolvePreselectedTarget(
                targets = targets,
                incoming = null,
                stagedShortcutId = shortcut,
            )
        assertNotNull(matched)
        assertEquals(aliceId, matched?.id)

        val rejectedUntrusted =
            ShareReceiveActivity.resolvePreselectedTarget(
                targets = targets,
                incoming = null,
                stagedShortcutId = ShareDirectShortcuts.shortcutIdFor(blockedId),
            )
        assertNull(rejectedUntrusted)
    }

    @Test
    fun wireNamesAttachmentKindMappingAndStagedPathContainment() {
        ShareRouteDestination.entries.forEach { dest ->
            assertEquals(dest, ShareRouteDestination.fromWireName(dest.wireName))
            assertEquals(dest, ShareRouteDestination.fromWireName(dest.wireName.uppercase()))
        }
        assertNull(ShareRouteDestination.fromWireName("nonexistent"))
        ShareEtiquetteMode.entries.forEach { mode ->
            assertEquals(mode, ShareEtiquetteMode.fromWireName(mode.wireName))
        }
        assertEquals(ShareEtiquetteMode.SEND_NOW, ShareEtiquetteMode.fromWireName("unknown"))

        assertEquals(
            AttachmentKind.FILE,
            ShareHostCoordinator.mapAttachmentKind(
                SharePayloadKind.IMAGE,
                ShareRouteDestination.ENCRYPTED_FILE,
            ),
        )
        assertEquals(
            AttachmentKind.PHOTO,
            ShareHostCoordinator.mapAttachmentKind(
                SharePayloadKind.IMAGE,
                ShareRouteDestination.CHAT_MEDIA,
            ),
        )
        assertEquals(
            AttachmentKind.VOICE,
            ShareHostCoordinator.mapAttachmentKind(
                SharePayloadKind.AUDIO,
                ShareRouteDestination.VOICE_MESSAGE,
            ),
        )

        val pdfBytes = "%PDF-1.7\nhello".toByteArray(Charsets.UTF_8)
        val staged =
            ShareInboxStorage.stageRawStreamForTest(
                noBackupFilesDir = tempDir,
                input = ByteArrayInputStream(pdfBytes),
                declaredFilename = "doc.pdf",
                declaredMime = "application/pdf",
            )
        // Create real existing target files outside <shareId>/ AND a real symlink + nested file
        // inside <shareId>/ so path-containment assertions are strictly non-tautological (M08).
        ShareInboxStorage.exportTrustedTargets(
            tempDir,
            listOf(
                co.fallsoft.vipi.media.ShareTargetEntry(
                    id = ShareReceiveActivity.TARGET_ME_ID,
                    displayName = "Me",
                    handle = null,
                    isGroup = false,
                    isMe = true,
                )
            ),
        )
        val targetsFile = File(ShareInboxStorage.inboxDir(tempDir), "share-targets.json")
        assertTrue(targetsFile.isFile)
        val outsideSecret = File(tempDir, "outside-secret.txt").apply { writeText("secret") }
        assertTrue(outsideSecret.isFile)

        val stagedDir = File(ShareInboxStorage.inboxDir(tempDir), staged.id)
        val symlinkInsideShare = File(stagedDir, "evil-symlink.bin")
        Files.createSymbolicLink(symlinkInsideShare.toPath(), targetsFile.toPath())
        assertTrue(Files.isSymbolicLink(symlinkInsideShare.toPath()))
        assertTrue(symlinkInsideShare.isFile)

        val nestedInsideShare =
            File(stagedDir, "sub/nested.bin").apply {
                parentFile?.mkdirs()
                writeText("nested")
            }
        assertTrue(nestedInsideShare.isFile)

        val itemPath = requireNotNull(staged.items.single().relativePath)
        assertNotNull(ShareInboxStorage.resolveStagedFile(tempDir, staged.id, itemPath))
        assertNull(ShareInboxStorage.resolveStagedFile(tempDir, staged.id, "../share-targets.json"))
        assertNull(
            ShareInboxStorage.resolveStagedFile(tempDir, staged.id, "../../outside-secret.txt")
        )
        assertNull(ShareInboxStorage.resolveStagedFile(tempDir, staged.id, "evil-symlink.bin"))
        assertNull(ShareInboxStorage.resolveStagedFile(tempDir, staged.id, "sub/nested.bin"))
        assertNull(ShareInboxStorage.resolveStagedFile(tempDir, "../evil", itemPath))
    }
}
