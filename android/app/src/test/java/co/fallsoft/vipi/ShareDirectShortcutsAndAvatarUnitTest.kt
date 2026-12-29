package co.fallsoft.vipi

import co.fallsoft.vipi.app.ShareDirectShortcuts
import co.fallsoft.vipi.app.ShareReceiveActivity
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.notifications.NotificationAvatarIcons
import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pure-JVM unit tests for Android Wave 2C: recency-sorted Direct Share target projection across
 * DMs + Groups v2 + "Me", deterministic warm monogram rendering inputs, strict conversation
 * notification privacy gating, path-safe offline avatar thumbnail caching, and full erasure wipe.
 */
class ShareDirectShortcutsAndAvatarUnitTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("vipi-wave2c-avatar-test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun recencySortingInterleavesDirectContactsAndGroupsV2WhileKeepingMePinnedAndFilteringUntrusted() {
        val ownId = UUID.fromString("00000000-0000-4000-8000-000000000001")
        val aliceId = UUID.fromString("00000000-0000-4000-8000-000000000002")
        val bobId = UUID.fromString("00000000-0000-4000-8000-000000000003")
        val quietDmId = UUID.fromString("00000000-0000-4000-8000-000000000004")
        val blockedId = UUID.fromString("00000000-0000-4000-8000-000000000005")
        val requestId = UUID.fromString("00000000-0000-4000-8000-000000000006")
        val newestGroupId = UUID.fromString("10000000-0000-4000-8000-000000000001")
        val midGroupId = UUID.fromString("10000000-0000-4000-8000-000000000002")
        val quietGroupId = UUID.fromString("10000000-0000-4000-8000-000000000003")
        val v1GroupId = UUID.fromString("10000000-0000-4000-8000-000000000004")

        val selfMember = GroupMember(ownId, "Self", "self", GroupRole.OWNER, 1, null)
        val contacts =
            mapOf(
                ownId to ChatProfile(ownId, "self", "Self"),
                aliceId to ChatProfile(aliceId, "alice", "Alice"),
                bobId to ChatProfile(bobId, "bob", "Bob"),
                quietDmId to ChatProfile(quietDmId, "dana", "Dana"),
                blockedId to ChatProfile(blockedId, "mallory", "Mallory"),
                requestId to ChatProfile(requestId, "stranger", "Stranger"),
            )
        val groups =
            listOf(
                GroupSnapshot(
                    id = newestGroupId,
                    title = "Family",
                    epoch = 2,
                    state = "active",
                    members = listOf(selfMember),
                    invitations = emptyList(),
                    protocolVersion = 2,
                ),
                GroupSnapshot(
                    id = midGroupId,
                    title = "Kyoto Trip",
                    epoch = 2,
                    state = "active",
                    members = listOf(selfMember),
                    invitations = emptyList(),
                    protocolVersion = 2,
                ),
                GroupSnapshot(
                    id = quietGroupId,
                    title = "Archive Club",
                    epoch = 2,
                    state = "active",
                    members = listOf(selfMember),
                    invitations = emptyList(),
                    protocolVersion = 2,
                ),
                GroupSnapshot(
                    id = v1GroupId,
                    title = "Legacy V1",
                    epoch = 1,
                    state = "active",
                    members = listOf(selfMember),
                    invitations = emptyList(),
                    protocolVersion = 1,
                ),
            )

        // Expected order: Me (pinned), Family (5000), Alice (4000), Kyoto Trip (3000),
        // Bob (2000), Dana (0, DM before group), Archive Club (0, group).
        // Blocked, request, and V1 group excluded despite huge timestamps!
        val unsorted =
            ShareDirectShortcuts.buildTrustedTargets(
                meLabel = "Me",
                ownId = ownId,
                contacts = contacts,
                acceptedThreadPeerIds = listOf(bobId, aliceId),
                acceptedPeers = setOf(ownId, aliceId, bobId, quietDmId, blockedId, requestId),
                blockedPeers = setOf(blockedId),
                pendingRequestPeers = setOf(requestId),
                activeGroups = groups,
            )
        val targets =
            ShareDirectShortcuts.sortTargetsByRecency(
                targets = unsorted,
                lastActivityByTargetMs =
                    mapOf(
                        newestGroupId.toString() to 5_000L,
                        aliceId.toString() to 4_000L,
                        midGroupId.toString() to 3_000L,
                        bobId.toString() to 2_000L,
                        quietDmId.toString() to -100L,
                        blockedId.toString() to 99_999L,
                        requestId.toString() to 88_888L,
                        v1GroupId.toString() to 77_777L,
                    ),
                threadOrderByPeer = mapOf(bobId.toString() to 0, aliceId.toString() to 1),
            )

        assertEquals(
            listOf(
                ShareReceiveActivity.TARGET_ME_ID,
                newestGroupId.toString(),
                aliceId.toString(),
                midGroupId.toString(),
                bobId.toString(),
                quietDmId.toString(),
                quietGroupId.toString(),
            ),
            targets.map { it.id },
        )
        assertTrue(targets[0].isMe)
        assertTrue(targets[1].isGroup)
        assertFalse(targets[2].isGroup)
        assertTrue(targets[3].isGroup)
    }

    @Test
    fun monogramColorIsDeterministicCaseInsensitiveAndUsesWarmPaletteSpread() {
        val sampleId = "550e8400-e29b-41d4-a716-446655440000"
        val colorLower = NotificationAvatarIcons.monogramColorArgb(sampleId.lowercase())
        val colorUpper = NotificationAvatarIcons.monogramColorArgb(sampleId.uppercase())
        assertEquals(colorLower, colorUpper)
        assertEquals(
            NotificationAvatarIcons.monogramPaletteSlot(sampleId),
            NotificationAvatarIcons.monogramPaletteSlot("  $sampleId  "),
        )
        assertTrue(NotificationAvatarIcons.WARM_MONOGRAM_PALETTE_ARGB.contains(colorLower))

        val distinctColors =
            (1..32)
                .map { idx ->
                    NotificationAvatarIcons.monogramColorArgb(
                        String.format("00000000-0000-4000-8000-%012x", idx)
                    )
                }
                .toSet()
        assertTrue(
            "Expected warm monogram palette to distribute across >= 3 distinct colors, got $distinctColors",
            distinctColors.size >= 3,
        )
    }

    @Test
    fun monogramInitialsHandleLatinMultiWordCjkEmojiBidiAndEmptyStrings() {
        assertEquals("A", NotificationAvatarIcons.monogramInitials("alice"))
        assertEquals("AL", NotificationAvatarIcons.monogramInitials("Ada Lovelace"))
        assertEquals("JP", NotificationAvatarIcons.monogramInitials("Jean Luc Picard"))
        assertEquals("V", NotificationAvatarIcons.monogramInitials(""))
        assertEquals("V", NotificationAvatarIcons.monogramInitials("   \t\n  "))
        assertEquals("V", NotificationAvatarIcons.monogramInitials("\u202E\u200F\u2066"))
        assertEquals("田太", NotificationAvatarIcons.monogramInitials("田中 太郎"))
        assertEquals("M", NotificationAvatarIcons.monogramInitials("\u202E  maya \u200E"))
        assertEquals("😀", NotificationAvatarIcons.monogramInitials("😀"))
    }

    @Test
    fun conversationIdentityPrivacyGateBlocksMessageRequestsHiddenPreviewsAndLockedStates() {
        val peer = UUID.randomUUID()
        val group = UUID.randomUUID()

        assertEquals(
            peer.toString(),
            NotificationAvatarIcons.resolveShortcutTargetId(
                peer = peer,
                groupId = null,
                allowReply = true,
                isMessageRequest = false,
                previewsVisible = true,
            ),
        )
        assertEquals(
            group.toString(),
            NotificationAvatarIcons.resolveShortcutTargetId(
                peer = null,
                groupId = group,
                allowReply = true,
                isMessageRequest = false,
                previewsVisible = true,
            ),
        )
        // Message requests NEVER attach avatar, sender key, or shortcutId.
        assertNull(
            NotificationAvatarIcons.resolveShortcutTargetId(
                peer = peer,
                groupId = null,
                allowReply = true,
                isMessageRequest = true,
                previewsVisible = true,
            )
        )
        // Hidden previews NEVER attach avatar, sender key, or shortcutId.
        assertNull(
            NotificationAvatarIcons.resolveShortcutTargetId(
                peer = peer,
                groupId = null,
                allowReply = true,
                isMessageRequest = false,
                previewsVisible = false,
            )
        )
        // Locked / direct-boot / fallback alerts (allowReply = false) NEVER attach identity.
        assertNull(
            NotificationAvatarIcons.resolveShortcutTargetId(
                peer = peer,
                groupId = null,
                allowReply = false,
                isMessageRequest = false,
                previewsVisible = true,
            )
        )
        // Missing peer and groupId NEVER attaches identity.
        assertNull(
            NotificationAvatarIcons.resolveShortcutTargetId(
                peer = null,
                groupId = null,
                allowReply = true,
                isMessageRequest = false,
                previewsVisible = true,
            )
        )
        assertFalse(
            NotificationAvatarIcons.shouldAttachConversationIdentity(
                allowReply = true,
                isMessageRequest = true,
                conversationKey = peer.toString(),
            )
        )
    }

    @Test
    fun offlineAvatarCacheSupportsAtomicWriteTraversalGuardsSymlinkRejectionPruneAndFullErase() {
        val aliceId = UUID.randomUUID().toString()
        val bobId = UUID.randomUUID().toString()
        val groupId = UUID.randomUUID().toString()
        val aliceBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3, 4)
        val bobBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 5, 6, 7, 8)
        val outsideSecret = File(tempDir, "outside.jpg").apply { writeBytes(byteArrayOf(9, 9, 9)) }

        // Atomic write & read
        NotificationAvatarIcons.persistAvatarBytesInDir(tempDir, aliceId, aliceBytes)
        NotificationAvatarIcons.persistAvatarBytesInDir(tempDir, bobId, bobBytes)
        assertArrayEquals(
            aliceBytes,
            NotificationAvatarIcons.readAvatarBytesInDir(tempDir, aliceId),
        )
        assertArrayEquals(
            bobBytes,
            NotificationAvatarIcons.readAvatarBytesInDir(tempDir, bobId),
        )

        // Path traversal and invalid keys rejected
        assertFalse(NotificationAvatarIcons.isSafeAvatarKey("../outside"))
        assertFalse(NotificationAvatarIcons.isSafeAvatarKey("sub/file"))
        assertFalse(NotificationAvatarIcons.isSafeAvatarKey(".hidden"))
        assertFalse(NotificationAvatarIcons.isSafeAvatarKey(""))
        assertNull(NotificationAvatarIcons.resolveSafeCacheFile(tempDir, "../outside"))

        // Real symlink inside cache dir rejected
        val symlinkKey = UUID.randomUUID().toString()
        val symlinkFile = File(NotificationAvatarIcons.cacheDir(tempDir), "$symlinkKey.jpg")
        Files.createSymbolicLink(symlinkFile.toPath(), outsideSecret.toPath())
        assertTrue(Files.isSymbolicLink(symlinkFile.toPath()))
        assertNull(NotificationAvatarIcons.resolveSafeCacheFile(tempDir, symlinkKey))
        assertNull(NotificationAvatarIcons.readAvatarBytesInDir(tempDir, symlinkKey))

        // Symlinked cache directory itself is rejected
        val symlinkBase = Files.createTempDirectory("vipi-wave2c-symlink-dir").toFile()
        try {
            val externalTarget = File(symlinkBase, "external-target").apply { mkdirs() }
            val linkedCacheDir = NotificationAvatarIcons.cacheDir(symlinkBase)
            Files.createSymbolicLink(linkedCacheDir.toPath(), externalTarget.toPath())
            assertNull(NotificationAvatarIcons.resolveSafeCacheFile(symlinkBase, aliceId))
        } finally {
            symlinkBase.deleteRecursively()
        }

        // Oversized payload removes existing entry rather than retaining stale photo
        NotificationAvatarIcons.persistAvatarBytesInDir(
            tempDir,
            bobId,
            ByteArray(16 * 1024 + 1) { 1 },
        )
        assertNull(NotificationAvatarIcons.readAvatarBytesInDir(tempDir, bobId))

        // Sync retains alice + group (no photo bytes) and deletes stale/removed files + symlinks
        val updatedAliceBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 42, 43)
        NotificationAvatarIcons.syncAvatarCacheInDir(
            noBackupFilesDir = tempDir,
            avatarsByKey = mapOf(aliceId to updatedAliceBytes),
            retainKeys = setOf(aliceId, groupId),
        )
        assertArrayEquals(
            updatedAliceBytes,
            NotificationAvatarIcons.readAvatarBytesInDir(tempDir, aliceId),
        )
        assertFalse(symlinkFile.exists())
        assertTrue(outsideSecret.exists())

        // Full erasure wipe on sign-out / account deletion
        NotificationAvatarIcons.clearCacheInDir(tempDir)
        assertFalse(NotificationAvatarIcons.cacheDir(tempDir).exists())
        assertNull(NotificationAvatarIcons.readAvatarBytesInDir(tempDir, aliceId))
    }

    @Test
    fun shortcutIdHelpersShareSingleSourceOfTruthBetweenAppAndNotifications() {
        val id = UUID.randomUUID().toString()
        val shortcutId = ShareDirectShortcuts.shortcutIdFor(id)
        assertNotNull(shortcutId)
        assertEquals(NotificationAvatarIcons.shortcutIdFor(id), shortcutId)
        assertEquals(id, ShareDirectShortcuts.targetIdFromShortcutId(shortcutId))
        assertEquals(id, NotificationAvatarIcons.targetIdFromShortcutId(shortcutId))
        assertNull(NotificationAvatarIcons.targetIdFromShortcutId("   "))
    }

    @Test
    fun androidManifestAttachesShareShortcutsMetadataToLauncherMainActivity() {
        val manifestFile =
            listOf(
                    File("src/main/AndroidManifest.xml"),
                    File("app/src/main/AndroidManifest.xml"),
                )
                .first { it.isFile }
        val shortcutsFile =
            listOf(
                    File("src/main/res/xml/shortcuts.xml"),
                    File("app/src/main/res/xml/shortcuts.xml"),
                )
                .first { it.isFile }
        val manifestXml = manifestFile.readText(Charsets.UTF_8)
        val mainBlock =
            Regex("""<activity\s+android:name="\.MainActivity"[\s\S]*?</activity>""")
                .find(manifestXml)
                ?.value
        val shareBlock =
            Regex("""<activity\s+android:name="\.app\.ShareReceiveActivity"[\s\S]*?</activity>""")
                .find(manifestXml)
                ?.value
        assertNotNull("Expected .MainActivity block in AndroidManifest.xml", mainBlock)
        assertNotNull("Expected .app.ShareReceiveActivity block in AndroidManifest.xml", shareBlock)
        assertTrue(
            "Direct Share android.app.shortcuts metadata must live on launcher .MainActivity",
            mainBlock!!.contains("""android:name="android.app.shortcuts"""") &&
                mainBlock.contains("""android:resource="@xml/shortcuts""""),
        )
        assertFalse(
            "android.app.shortcuts metadata must not remain on .app.ShareReceiveActivity",
            shareBlock!!.contains("""android:name="android.app.shortcuts""""),
        )
        val shortcutsXml = shortcutsFile.readText(Charsets.UTF_8)
        assertTrue(
            shortcutsXml.contains(
                """android:targetClass="co.fallsoft.vipi.app.ShareReceiveActivity""""
            )
        )
        assertTrue(
            shortcutsXml.contains(
                """<category android:name="co.fallsoft.vipi.category.SHARE_TARGET" />"""
            )
        )
    }
}
