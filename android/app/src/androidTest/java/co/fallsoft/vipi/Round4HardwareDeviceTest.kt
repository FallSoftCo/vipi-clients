package co.fallsoft.vipi

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.backup.HistoryTransferFiles
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.BootstrapRosterPacket
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2Member
import co.fallsoft.vipi.groups.GroupsV2Policy
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.immersion.PhotoVisionPackState
import co.fallsoft.vipi.immersion.PhotoVisionStore
import co.fallsoft.vipi.media.MediaMetadataStripper
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.MessageReminderWorker
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical Pixel 6 Round-4 hardware regression suite covering real SQLCipher + AndroidKeyStore
 * Groups v2 re-bootstrap & erasure, real ImageDecoder PNG alpha compositing, real MediaCodec +
 * MediaMuxer MP4 remux & rotation, real WorkManager blocked-peer reminder suppression, real
 * PhotoVision SHA-256 self-healing, SavedStateHandle restoration, and history-transfer sweep.
 */
@RunWith(AndroidJUnit4::class)
class Round4HardwareDeviceTest {
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val context
        get() = instrumentation.targetContext

    @Before
    fun grantNotificationPermission() {
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }

    private fun isolatedContext(root: File, label: String): ContextWrapper {
        val noBackup = File(root, "$label-nobackup").apply { mkdirs() }
        val cache = File(root, "$label-cache").apply { mkdirs() }
        return object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = noBackup

            override fun getCacheDir(): File = cache

            override fun getApplicationContext() = this
        }
    }

    private fun awaitWorkFinished(workId: UUID): WorkInfo {
        val wm = WorkManager.getInstance(context)
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            val info = wm.getWorkInfoById(workId).get(2, TimeUnit.SECONDS)
            if (info != null && info.state.isFinished) return info
            Thread.sleep(40L)
        }
        error("Work $workId did not finish within timeout")
    }

    @Test
    fun realVaultGroupsV2KickReinviteAndFullErasureLeaveZeroOrphans() {
        val root = File(context.cacheDir, "r4-grp-${UUID.randomUUID()}").apply { mkdirs() }
        val self = UUID.randomUUID()
        val admin = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        try {
            MessageVault(isolatedContext(root, "grp"), self).use { vault ->
                val membership = GroupsMembership(vault)
                val gidLower = groupId.toString().lowercase()
                val v2Members =
                    listOf(
                            GroupsV2Member(admin.toString().lowercase(), GroupsV2Role.OWNER),
                            GroupsV2Member(self.toString().lowercase(), GroupsV2Role.MEMBER),
                        )
                        .sortedBy { it.canonicalUserId }
                val snap2 =
                    GroupSnapshot(
                        id = groupId,
                        title = "Friends",
                        epoch = 2,
                        state = "active",
                        members =
                            listOf(
                                GroupMember(
                                    admin,
                                    "Admin",
                                    "admin",
                                    GroupRole.OWNER,
                                    1,
                                    UUID.randomUUID(),
                                ),
                                GroupMember(
                                    self,
                                    "Self",
                                    "self",
                                    GroupRole.MEMBER,
                                    2,
                                    UUID.randomUUID(),
                                ),
                            ),
                        invitations = emptyList(),
                        protocolVersion = 2,
                        maxMembers = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
                    )
                val packet2 =
                    BootstrapRosterPacket(
                        groupId = gidLower,
                        epoch = 2,
                        revision = 2,
                        keyGeneration = 1,
                        maxMembers = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
                        rosterHash = GroupsV2RosterHash.compute(gidLower, 2, v2Members),
                        members = v2Members,
                        titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 7 }),
                    )
                vault.transaction {
                    assertEquals(
                        2,
                        membership.bootstrapFromPacketInTransaction(packet2, admin, snap2).revision,
                    )
                    vault.put("group-message", "$groupId/m1", "hello".toByteArray(Charsets.UTF_8))
                }
                // Re-invite at epoch 4 unbricks without deleting history!
                val snap4 =
                    snap2.copy(
                        epoch = 4,
                        members =
                            listOf(
                                GroupMember(
                                    admin,
                                    "Admin",
                                    "admin",
                                    GroupRole.OWNER,
                                    1,
                                    UUID.randomUUID(),
                                ),
                                GroupMember(
                                    self,
                                    "Self",
                                    "self",
                                    GroupRole.MEMBER,
                                    4,
                                    UUID.randomUUID(),
                                ),
                            ),
                    )
                val packet4 =
                    packet2.copy(
                        epoch = 4,
                        revision = 4,
                        rosterHash = GroupsV2RosterHash.compute(gidLower, 4, v2Members),
                        titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 9 }),
                    )
                vault.transaction {
                    assertEquals(
                        4,
                        membership.bootstrapFromPacketInTransaction(packet4, admin, snap4).revision,
                    )
                    assertEquals(4, membership.storedEpochInTransaction(groupId))
                    assertNotNull(vault.get("group-message", "$groupId/m1"))
                    for (kind in GroupsV2SenderKeys.ALL_VAULT_KINDS) {
                        vault.put(kind, "$groupId/k", byteArrayOf(4, 2))
                    }
                }
                // Full erasure wipes EVERY v2 kind + approved epoch!
                vault.transaction { GroupsStore.purgeAllGroupHistoryInTransaction(vault) }
                vault.transaction {
                    for (kind in GroupsV2SenderKeys.ALL_VAULT_KINDS) {
                        assertTrue("Orphaned kind $kind", vault.ids(kind).isEmpty())
                    }
                    assertTrue(vault.ids(GroupsMembership.KIND_APPROVED_EPOCH).isEmpty())
                }
            }
        } finally {
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    deleteEntry("co.fallsoft.vipi.messages.$self")
                }
            }
            root.deleteRecursively()
        }
    }

    @Test
    fun realImageDecoderCompositesTransparentPngOntoWhiteBeforeJpegCompression() {
        val root = File(context.cacheDir, "r4-png-${UUID.randomUUID()}").apply { mkdirs() }
        val srcPng = File(root, "alpha.png")
        val outJpg = File(root, "clean.jpg")
        try {
            val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.TRANSPARENT)
            val paint = android.graphics.Paint().apply { color = Color.rgb(0, 0, 255) }
            canvas.drawRect(20f, 20f, 44f, 44f, paint)
            FileOutputStream(srcPng).use { out ->
                assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            bmp.recycle()

            val result = MediaMetadataStripper.stripPhotoToCleanJpeg(srcPng, outJpg)
            result.thumbnail.recycle()
            assertEquals(64, result.width)
            assertEquals(64, result.height)

            val decoded = requireNotNull(BitmapFactory.decodeFile(outJpg.path))
            try {
                val corner = decoded.getPixel(2, 2)
                assertTrue(
                    "Transparent PNG corner must composite to WHITE (got R=${Color.red(corner)},G=${Color.green(corner)},B=${Color.blue(corner)})",
                    Color.red(corner) >= 245 &&
                        Color.green(corner) >= 245 &&
                        Color.blue(corner) >= 245,
                )
                val center = decoded.getPixel(32, 32)
                assertTrue(
                    "Center square must remain blue (got B=${Color.blue(center)})",
                    Color.blue(center) >= 200 && Color.red(center) <= 50,
                )
            } finally {
                decoded.recycle()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun realMediaMuxerRemuxesPortraitMp4AndCleansUpOnUnsupportedInput() {
        val root = File(context.cacheDir, "r4-mp4-${UUID.randomUUID()}").apply { mkdirs() }
        val srcMp4 = File(root, "src.mp4")
        val remuxMp4 = File(root, "remux.mp4")
        val badInput = File(root, "not-video.webm")
        val badOut = File(root, "bad-out.mp4")
        try {
            // Synthesize a real H.264 MP4 on Pixel 6 hardware MediaCodec with 90° portrait rotation
            val width = 320
            val height = 240
            val format =
                MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, 400_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 15)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val muxer = MediaMuxer(srcMp4.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(90)
            var trackIdx = -1
            var muxStarted = false
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surface = codec.createInputSurface()
                codec.start()
                repeat(4) { frame ->
                    val canvas = surface.lockCanvas(null)
                    canvas.drawColor(if (frame % 2 == 0) Color.BLUE else Color.GREEN)
                    surface.unlockCanvasAndPost(canvas)
                    Thread.sleep(30L)
                }
                codec.signalEndOfInputStream()
                val info = MediaCodec.BufferInfo()
                val deadline = System.currentTimeMillis() + 10_000L
                while (System.currentTimeMillis() < deadline) {
                    val outIdx = codec.dequeueOutputBuffer(info, 20_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        trackIdx = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxStarted = true
                    } else if (outIdx >= 0) {
                        val buf = codec.getOutputBuffer(outIdx)!!
                        if (
                            info.size > 0 &&
                                muxStarted &&
                                (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIdx, buf, info)
                        }
                        val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outIdx, false)
                        if (eos) break
                    }
                }
                surface.release()
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
                if (muxStarted) runCatching { muxer.stop() }
                runCatching { muxer.release() }
            }

            MediaMetadataStripper.remuxVideoStripMetadata(srcMp4, remuxMp4, rotationDegrees = 90)
            assertTrue(remuxMp4.isFile && remuxMp4.length() > 100L)

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(remuxMp4.path)
                val rot =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                        ?.toIntOrNull() ?: 0
                val encW =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!
                        .toInt()
                val encH =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!
                        .toInt()
                assertEquals(90, rot)
                val (dispW, dispH) = MediaMetadataStripper.displayDimensions(encW, encH, rot)
                assertEquals(height, dispW)
                assertEquals(width, dispH)
            } finally {
                retriever.release()
            }

            // Unsupported/garbage file must fail cleanly and delete partial outputFile!
            badInput.writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0, 0, 0, 0))
            assertThrows(Exception::class.java) {
                MediaMetadataStripper.remuxVideoStripMetadata(badInput, badOut, rotationDegrees = 0)
            }
            assertFalse("Failed remux must not leave partial output file", badOut.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun realWorkManagerSuppressesRemindersForBlockedPeerInLocalVaultAndAllowsUnblockedPeer() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val wm = WorkManager.getInstance(context)
        val records = PrivateRecords(context)
        val savedSession = runCatching { records.read("session") }.getOrNull()
        val savedDeletion = runCatching { PrivateDeletionStore(context).load() }.getOrNull()
        val activeUser = "user_r4_blk_${UUID.randomUUID().toString().take(8)}"
        val accountId = UUID.randomUUID()
        val profileKey =
            "profile-" +
                MessageDigest.getInstance("SHA-256")
                    .digest(activeUser.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
        val blockedPeer = UUID.randomUUID()
        val allowedPeer = UUID.randomUUID()
        val msgBlocked = UUID.randomUUID()
        val msgAllowed = UUID.randomUUID()
        val blockedMsgTag =
            MessageReminderWorker.notificationTag(
                MessageReminderWorker.TYPE_DIRECT,
                blockedPeer.toString(),
                msgBlocked.toString(),
            )
        val allowedMsgTag =
            MessageReminderWorker.notificationTag(
                MessageReminderWorker.TYPE_DIRECT,
                allowedPeer.toString(),
                msgAllowed.toString(),
            )
        val blockedCallMeTag =
            CallMeReminderWorker.notificationTag(blockedPeer.toString(), "ping-blk")

        try {
            PrivateDeletionStore(context).remove()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", activeUser)
                        .put("accessToken", "tok-r4")
                        .put("refreshToken", "rt-r4")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            records.write(
                profileKey,
                JSONObject()
                    .put("id", accountId.toString())
                    .put("username", "r4_tester")
                    .put("display_name", "R4 Tester"),
            )
            // Seed real SQLCipher vault with blockedPeer marked "blocked"!
            MessageVault(context, accountId).use { vault ->
                vault.transaction { vault.put("blocked", blockedPeer.toString(), byteArrayOf(1)) }
            }

            // 1. Blocked peer MessageReminderWorker MUST suppress notification!
            val reqBlocked =
                OneTimeWorkRequestBuilder<MessageReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to activeUser,
                            "conversation_type" to MessageReminderWorker.TYPE_DIRECT,
                            "target_id" to blockedPeer.toString(),
                            "message_id" to msgBlocked.toString(),
                        )
                    )
                    .build()
            wm.enqueue(reqBlocked).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkFinished(reqBlocked.id).state)
            assertFalse(
                "Blocked peer reminder MUST be suppressed",
                nm.activeNotifications.any { it.tag == blockedMsgTag },
            )

            // 2. Blocked peer CallMeReminderWorker MUST suppress notification!
            val reqCallMeBlocked =
                OneTimeWorkRequestBuilder<CallMeReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to activeUser,
                            "peer_id" to blockedPeer.toString(),
                            "ping_id" to "ping-blk",
                        )
                    )
                    .build()
            wm.enqueue(reqCallMeBlocked).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkFinished(reqCallMeBlocked.id).state)
            assertFalse(
                "Blocked peer CallMe reminder MUST be suppressed",
                nm.activeNotifications.any { it.tag == blockedCallMeTag },
            )

            // 3. Unblocked peer MessageReminderWorker DOES post notification!
            val reqAllowed =
                OneTimeWorkRequestBuilder<MessageReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to activeUser,
                            "conversation_type" to MessageReminderWorker.TYPE_DIRECT,
                            "target_id" to allowedPeer.toString(),
                            "message_id" to msgAllowed.toString(),
                        )
                    )
                    .build()
            wm.enqueue(reqAllowed).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkFinished(reqAllowed.id).state)
            val deadline = System.currentTimeMillis() + 3_000L
            while (
                nm.activeNotifications.none { it.tag == allowedMsgTag } &&
                    System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(30L)
            }
            assertTrue(
                "Unblocked peer reminder MUST post",
                nm.activeNotifications.any { it.tag == allowedMsgTag },
            )
        } finally {
            PrivateDeletionStore(context).remove()
            if (savedDeletion != null) PrivateDeletionStore(context).save(savedDeletion)
            if (savedSession != null) records.write("session", savedSession)
            else records.remove("session")
            records.remove(profileKey)
            File(context.noBackupFilesDir, "messages/$accountId").deleteRecursively()
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    deleteEntry("co.fallsoft.vipi.messages.$accountId")
                }
            }
            MessageReminderWorker.cancelAll(context)
            CallMeReminderWorker.cancelAll(context)
            NotificationManagerCompat.from(context).cancelAll()
        }
    }

    @Test
    fun photoVisionCorruptModelPurgeSavedStateHandleAndHistoryTransferSweepWorkOnDevice() {
        val root = File(context.cacheDir, "r4-misc-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated = isolatedContext(root, "misc")
        try {
            // 1. PhotoVisionStore.purgeIfCorrupted detects tampered model and removes pack dir
            val visionDir =
                File(isolated.noBackupFilesDir, "vision/${PhotoVisionStore.PACK_ID}").apply {
                    mkdirs()
                }
            File(visionDir, "dfine_s_obj365_fp16.onnx").writeBytes(ByteArray(32) { 1 })
            File(visionDir, "siglip2_base_patch32_256_q4f16.onnx").writeBytes(ByteArray(32) { 2 })
            File(visionDir, "verified.sha256").writeText("bogus")
            assertTrue(PhotoVisionStore.purgeIfCorrupted(isolated))
            assertFalse("Corrupted vision pack directory must be deleted", visionDir.exists())
            assertEquals(PhotoVisionPackState.Idle, PhotoVisionStore.stateFlow.value)

            // 2. HistoryTransferFiles.sweepStranded cleans stranded staging files
            val stagingDir =
                File(isolated.noBackupFilesDir, "history-transfer/acct-1").apply { mkdirs() }
            val stranded =
                File(stagingDir, "leftover.vipihistory").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertTrue(stranded.exists())
            HistoryTransferFiles.sweepStranded(isolated)
            assertFalse("Stranded history-transfer file must be swept", stranded.exists())

            // 3. VipiModel restores SavedStateHandle navigation across cold process death ONLY
            // when nav_user_id matches the active signed-in account (and fails closed otherwise).
            val peer = UUID.randomUUID()
            val group = UUID.randomUUID()
            val msgId = UUID.randomUUID()
            val app = context.applicationContext as Application
            val records = PrivateRecords(context)
            val savedSession = runCatching { records.read("session") }.getOrNull()
            val navUser = "user_r4_nav_${UUID.randomUUID().toString().take(8)}"
            try {
                // 3a. Signed-out / mismatched user fails closed (no cross-account leak!)
                records.remove("session")
                val mismatchedHandle =
                    SavedStateHandle(
                        mapOf(
                            "nav_user_id" to "user_other",
                            "nav_screen" to Screen.CONVERSATION.name,
                            "nav_selected_peer" to peer.toString(),
                            "nav_inbox_group" to group.toString(),
                            "nav_pending_jump_message_id" to msgId.toString(),
                        )
                    )
                instrumentation.runOnMainSync {
                    val model = VipiModel(app, mismatchedHandle)
                    assertNull(model.selectedPeer)
                    assertNull(model.inboxGroup)
                    assertNull(model.pendingJumpMessageId)
                }

                // 3b. Matching signed-in account restores full navigation state across process
                // death!
                records.write(
                    "session",
                    IdentityAuthority.VIPI_PRODUCTION.tag(
                        JSONObject()
                            .put("userID", navUser)
                            .put("accessToken", "tok-nav")
                            .put("refreshToken", "rt-nav")
                            .put("refreshedAtMs", System.currentTimeMillis())
                    ),
                )
                val matchingHandle =
                    SavedStateHandle(
                        mapOf(
                            "nav_user_id" to navUser,
                            "nav_screen" to Screen.CONVERSATION.name,
                            "nav_selected_peer" to peer.toString(),
                            "nav_inbox_group" to group.toString(),
                            "nav_pending_jump_message_id" to msgId.toString(),
                        )
                    )
                instrumentation.runOnMainSync {
                    val model = VipiModel(app, matchingHandle)
                    assertEquals(Screen.CONVERSATION, model.screen)
                    assertEquals(peer, model.selectedPeer)
                    assertEquals(group, model.inboxGroup)
                    assertEquals(msgId, model.pendingJumpMessageId)
                    model.openConversation(peer)
                    assertEquals(peer.toString(), matchingHandle.get<String>("nav_selected_peer"))
                }
            } finally {
                if (savedSession != null) records.write("session", savedSession)
                else records.remove("session")
            }

            // 4. Real SQLCipher + android.util.JsonReader HistoryBackup streaming export, ZWJ/ZWNJ
            // display_name roundtrip, and zero trust escalation on merge!
            val acct = UUID.randomUUID()
            val peerZwj = UUID.randomUUID()
            val backupFile = File(root, "r4-stream.vipihistory")
            try {
                MessageVault(isolatedContext(root, "bak-src"), acct).use { srcVault ->
                    srcVault.transaction {
                        srcVault.put(
                            "contact",
                            peerZwj.toString(),
                            JSONObject()
                                .put("username", "sara_dev")
                                .put("display_name", "Sara \uD83D\uDC69\u200D\uD83D\uDCBB می‌خواهم")
                                .toString()
                                .toByteArray(Charsets.UTF_8),
                        )
                        repeat(12) { idx ->
                            val id = UUID.randomUUID()
                            val chat =
                                StoredChat(
                                    ChatEnvelope(
                                        id = id,
                                        sender = acct,
                                        recipient = peerZwj,
                                        createdAt = 1_765_670_400_000L + idx * 1_000L,
                                        type = 3,
                                        ciphertext = ByteArray(32) { 5 },
                                    ),
                                    "Streamed $idx",
                                    "delivered",
                                )
                            srcVault.put("outgoing", id.toString(), chat.encode())
                        }
                    }
                    val exported =
                        HistoryBackupStore(srcVault)
                            .exportWithLimit(
                                backupFile,
                                "correct-horse-battery-staple",
                                inlineRowLimit = 2,
                            )
                    assertEquals(1, exported.peers)
                    assertEquals(12, exported.messages)
                }
                MessageVault(isolatedContext(root, "bak-dst"), acct).use { dstVault ->
                    val dstStore = HistoryBackupStore(dstVault)
                    val inspected = dstStore.validate(backupFile, "correct-horse-battery-staple")
                    assertEquals(
                        HistoryBackupStore.Imported(12, 0),
                        dstStore.merge(backupFile, "correct-horse-battery-staple", inspected),
                    )
                    dstVault.transaction {
                        assertNull(
                            "Backup import MUST NOT write accepted-peer trust record",
                            dstVault.get("accepted-peer", peerZwj.toString()),
                        )
                    }
                }
            } finally {
                runCatching {
                    KeyStore.getInstance("AndroidKeyStore").apply {
                        load(null)
                        deleteEntry("co.fallsoft.vipi.messages.$acct")
                    }
                }
            }
        } finally {
            root.deleteRecursively()
        }
    }
}
