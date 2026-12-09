package co.fallsoft.vipi

import androidx.compose.ui.test.*
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.chat.avatar
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Test

class RegularMediaPairDeviceTest : RegularMediaPairBase() {
    @Test
    fun register() =
        stage("register") { f ->
            val username = config.getString("username")
            check(username.matches(Regex("vma[a-z0-9]+")))
            runBlocking {
                val api =
                    SignedLoopbackPairTransport(
                        config.getString("endpoint"),
                        config.getString("access_token"),
                    )
                val profile =
                    api.request(
                        "PUT",
                        "/v1/me",
                        JSONObject().put("username", username).put("display_name", "Maya Android"),
                    )
                withContext(Dispatchers.Main) { f.model.activateChats() }
                val chat = requireNotNull(f.model.chat)
                check(chat.ready && chat.profile!!.id.toString() == profile.getString("id"))
                val own = requireNotNull(chat.eventDevice())
                var observed = JSONObject()
                withTimeout(8000) {
                    while (observed.optInt("version") != 1) {
                        observed =
                            api.request(
                                "GET",
                                "/v1/media/capability/" + profile.getString("id"),
                                device = own,
                            )
                        if (observed.optInt("version") != 1) delay(200)
                    }
                }
                check(observed.getString("device_id") == own.id.toString())
                stateFile.writeText(
                    JSONObject()
                        .put("run", config.getString("run"))
                        .put("account", profile.getString("id"))
                        .put("device", own.id)
                        .put("media_version", 1)
                        .toString()
                )
            }
        }

    @Test
    fun profileAndCameraControls() =
        stage("controls") { f ->
            val peer = UUID.fromString(readState().getString("peer"))
            val uri =
                requireNotNull(
                    app.contentResolver.insert(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        android.content.ContentValues().apply {
                            put(
                                android.provider.MediaStore.Images.Media.DISPLAY_NAME,
                                "Vipi-review-profile.jpg",
                            )
                            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                        },
                    )
                )
            try {
                val art =
                    android.graphics.Bitmap.createBitmap(
                        192,
                        120,
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                art.eraseColor(0xff4b675b.toInt())
                val canvas = android.graphics.Canvas(art)
                val paint =
                    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xffe7b381.toInt()
                    }
                canvas.drawCircle(96f, 50f, 32f, paint)
                canvas.drawRoundRect(48f, 78f, 144f, 144f, 14f, 14f, paint)
                requireNotNull(app.contentResolver.openOutputStream(uri)).use {
                    check(art.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it))
                }
                art.recycle()
                app.contentResolver.update(
                    uri,
                    android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                    },
                    null,
                    null,
                )
                f.launch()
                compose.waitUntil(20_000) {
                    f.model.screen == Screen.HOME && f.model.chat?.ready == true
                }
                val chat = requireNotNull(f.model.chat)
                val existing = chat.messages(peer).filter { it.outgoing }.map { it.id }.toSet()
                val me = requireNotNull(chat.profile).id
                compose
                    .onNodeWithContentDescription(app.getString(R.string.nav_settings))
                    .performClick()
                fun choose(label: String) {
                    compose.onNodeWithText(label).performScrollTo().performClick()
                    val tile =
                        requireNotNull(
                            f.device.wait(
                                Until.findObject(
                                    By.res(
                                        java.util.regex.Pattern.compile(
                                            ".*:id/(icon_thumbnail|thumbnail|item_thumbnail|image_thumbnail)"
                                        )
                                    )
                                ),
                                12_000,
                            )
                        )
                    tile.click()
                    compose.waitUntil(8000) {
                        compose
                            .onAllNodesWithText("Use this photo")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                    }
                    compose.onNodeWithText("Use this photo").performClick()
                    compose.waitUntil(5000) {
                        compose.onAllNodesWithText("Use this photo").fetchSemanticsNodes().isEmpty()
                    }
                }
                if (chat.avatar(me)?.jpeg == null) choose("Set profile photo")
                else choose("Change profile photo")
                val first = requireNotNull(chat.avatar(me))
                check(first.jpeg != null)
                capture(f, "05-settings-avatar")
                choose("Change profile photo")
                val changed = requireNotNull(chat.avatar(me))
                check(changed.revision > first.revision)
                compose.onNodeWithText("Remove profile photo").performClick()
                compose.onAllNodesWithText("Remove profile photo").onLast().performClick()
                compose.waitUntil(5000) { chat.avatar(me)?.jpeg == null }
                val removed = requireNotNull(chat.avatar(me))
                check(removed.revision > changed.revision)
                choose("Set profile photo")
                val finalAvatar = requireNotNull(chat.avatar(me))
                check(finalAvatar.revision > removed.revision)
                compose
                    .onNodeWithContentDescription(app.getString(R.string.nav_back))
                    .performClick()
                compose.waitUntil(5000) {
                    compose.onAllNodesWithTag("inbox-row-$peer").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("inbox-row-$peer").performClick()
                compose.onNodeWithContentDescription("Attach media").performClick()
                capture(f, "06-camera-and-gallery")
                compose.onNodeWithText("Take a photo").performClick()
                compose.waitUntil(8000) { f.device.currentPackageName != app.packageName }
                val cameraPackage = f.device.currentPackageName
                f.device.pressBack()
                compose.waitUntil(8000) { f.device.currentPackageName == app.packageName }
                val values =
                    readState()
                        .put("camera_launch_package", cameraPackage)
                        .put("camera_cancel", true)
                        .put("android_avatar_revision", finalAvatar.revision)
                check(chat.messages(peer).filter { it.outgoing }.map { it.id }.toSet() == existing)
                stateFile.writeText(values.toString())
            } finally {
                app.contentResolver.delete(uri, null, null)
            }
        }

    @Test
    fun receivePhotoAndAvatar() =
        stage("receive") { f ->
            f.launch()
            compose.waitUntil(35_000) { f.model.chat?.threads?.isNotEmpty() == true }
            val chat = requireNotNull(f.model.chat)
            val peer = chat.threads.single().peer
            if (
                compose
                    .onAllNodesWithTag("message-requests-banner")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            ) {
                compose.onNodeWithTag("message-requests-banner").performClick()
                compose.onNodeWithTag("message-request-row-$peer").performClick()
                compose.onNodeWithTag("message-request-accept").performClick()
            } else {
                compose.onNodeWithTag("inbox-row-$peer").performClick()
            }
            val row =
                chat.messages(peer).single {
                    !it.outgoing && it.attachments.singleOrNull()?.kind == AttachmentKind.PHOTO
                }
            val item = row.attachments.single()
            val avatar = requireNotNull(chat.avatar(peer))
            val jpeg = requireNotNull(avatar.jpeg)
            check(
                jpeg.size in 1..4096 &&
                    android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).width == 96
            )
            compose.onNodeWithText("Open photo").performClick()
            compose.waitUntil(15_000) {
                compose
                    .onAllNodesWithContentDescription("Opened photo")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            capture(f, "01-swift-photo")
            compose.onNodeWithText("Close").performClick()
            val store = AttachmentRepository(app, requireNotNull(chat.profile).id)
            val clear = runBlocking { store.openLocal(item) }
            fun digest(bytes: ByteArray) =
                java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                    "%02x".format(it)
                }
            val hash =
                try {
                    digest(clear.readBytes())
                } finally {
                    clear.delete()
                }
            stateFile.writeText(
                readState()
                    .put("received", row.id)
                    .put("peer", peer)
                    .put("photo_original", hash)
                    .put("photo_width", item.width)
                    .put("photo_height", item.height)
                    .put("avatar_sha256", digest(jpeg))
                    .put("avatar_revision", avatar.revision)
                    .put("avatar_bytes", jpeg.size)
                    .toString()
            )
            capture(f, "02-avatar-and-photo-in-chat")
        }

    @Test
    fun sendVideoFromGallery() =
        stage("sendvideo") { f ->
            val state = readState()
            val peer = UUID.fromString(state.getString("peer"))
            val source = File(app.filesDir, "regular-media-fixture.mp4")
            check(source.length() in 500..1_000_000)
            val uri =
                requireNotNull(
                    app.contentResolver.insert(
                        android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        android.content.ContentValues().apply {
                            put(
                                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                                "Vipi-pair-video.mp4",
                            )
                            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                        },
                    )
                )
            try {
                requireNotNull(app.contentResolver.openOutputStream(uri)).use { out ->
                    source.inputStream().use { it.copyTo(out) }
                }
                app.contentResolver.update(
                    uri,
                    android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                    },
                    null,
                    null,
                )
                f.launch()
                compose.waitUntil(20_000) {
                    f.model.screen == Screen.HOME && f.model.chat?.ready == true
                }
                val chat = requireNotNull(f.model.chat)
                check(
                    chat.messages(peer).none { row ->
                        row.outgoing && row.attachments.any { it.kind == AttachmentKind.VIDEO }
                    }
                )
                compose.onNodeWithTag("inbox-row-$peer").performClick()
                compose.onNodeWithContentDescription("Attach media").performClick()
                compose.onNodeWithText("Photos and videos").performClick()
                val tile =
                    requireNotNull(
                        f.device.wait(
                            Until.findObject(
                                By.res(
                                    java.util.regex.Pattern.compile(
                                        ".*:id/(icon_thumbnail|thumbnail|item_thumbnail|image_thumbnail)"
                                    )
                                )
                            ),
                            12_000,
                        )
                    )
                tile.click()
                compose.waitUntil(12_000) {
                    compose.onAllNodesWithText("Open video").fetchSemanticsNodes().isNotEmpty()
                }
                capture(f, "09-video-picker-review")
                compose.onNodeWithText("Send").performClick()
                compose.waitUntil(30_000) {
                    chat.messages(peer).any { row ->
                        row.outgoing &&
                            row.attachments.any { it.kind == AttachmentKind.VIDEO } &&
                            row.state in setOf("accepted", "delivered", "read")
                    }
                }
                val row =
                    chat.messages(peer).single {
                        it.outgoing && it.attachments.any { a -> a.kind == AttachmentKind.VIDEO }
                    }
                val item = row.attachments.single()
                val hash =
                    java.security.MessageDigest.getInstance("SHA-256")
                        .digest(source.readBytes())
                        .joinToString("") { "%02x".format(it) }
                stateFile.writeText(
                    state
                        .put("sent_video", row.id)
                        .put("sent_video_sha256", hash)
                        .put("sent_video_width", item.width)
                        .put("sent_video_height", item.height)
                        .put("sent_video_duration_ms", item.durationMillis)
                        .toString()
                )
            } finally {
                app.contentResolver.delete(uri, null, null)
            }
        }

    @Test
    fun receiveVideoAndRemovedAvatar() =
        stage("video") { f ->
            val state = readState()
            val peer = UUID.fromString(state.getString("peer"))
            f.launch()
            compose.waitUntil(30_000) {
                f.model.chat?.messages(peer)?.any { row ->
                    !row.outgoing && row.attachments.any { it.kind == AttachmentKind.VIDEO }
                } == true
            }
            val chat = requireNotNull(f.model.chat)
            val avatar = requireNotNull(chat.avatar(peer))
            check(avatar.jpeg == null && avatar.revision > state.getLong("avatar_revision"))
            val row =
                chat.messages(peer).single {
                    !it.outgoing && it.attachments.any { item -> item.kind == AttachmentKind.VIDEO }
                }
            val item = row.attachments.single()
            compose.onNodeWithTag("inbox-row-$peer").performClick()
            compose
                .onNode(
                    hasText("Open video") and hasAnyAncestor(hasTestTag("message-row-${row.id}"))
                )
                .performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("Pause").fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty()
            }
            capture(f, "07-swift-video-player")
            compose.onNodeWithText("Close").performClick()
            val clear = runBlocking {
                AttachmentRepository(app, requireNotNull(chat.profile).id).openLocal(item)
            }
            try {
                val media = android.media.MediaMetadataRetriever()
                try {
                    media.setDataSource(clear.path)
                    val frame =
                        requireNotNull(
                            media.getFrameAtTime(
                                0,
                                android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            )
                        )
                    check(frame.width > 0 && frame.height > 0)
                    val digest =
                        java.security.MessageDigest.getInstance("SHA-256")
                            .digest(clear.readBytes())
                            .joinToString("") { "%02x".format(it) }
                    stateFile.writeText(
                        state
                            .put("video_id", row.id)
                            .put("video_sha256", digest)
                            .put("video_frame_width", frame.width)
                            .put("video_frame_height", frame.height)
                            .put("video_duration_ms", item.durationMillis)
                            .put("removed_avatar_revision", avatar.revision)
                            .toString()
                    )
                    frame.recycle()
                } finally {
                    media.release()
                }
            } finally {
                clear.delete()
            }
            capture(f, "08-initials-after-removal")
        }
}
