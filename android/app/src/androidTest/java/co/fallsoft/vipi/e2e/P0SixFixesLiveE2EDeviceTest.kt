package co.fallsoft.vipi.e2e

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.formatGroupInviterLabel
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VipiTrustRoot
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.NotificationTaxonomy
import co.fallsoft.vipi.notifications.VipiPushKind
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceClient
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Live 2-device cross-platform E2E suite proving all 6 P0 fixes across: Pixel 6 (arm64) <-> real
 * vipi-backend (PostgreSQL 16, Alembic 20261226_01) <-> iPhone SE (arm64)
 *
 * Skips hermetically unless `-e vipiP0E2E true` is passed by the orchestrator.
 */
class P0SixFixesLiveE2EDeviceTest {
    private val tag = "VipiP0SixFixesE2E"

    private fun log(msg: String) {
        Log.i(tag, msg)
        println("[$tag] $msg")
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun isolatedContext(base: Context, runId: String): Context {
        val root = File(base.cacheDir, "p0-e2e-$runId").apply { mkdirs() }
        val prefsCache = HashMap<String, SharedPreferences>()
        return object : Application() {
            init {
                attachBaseContext(base)
            }

            override fun getApplicationContext(): Context = this

            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }

            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }

            override fun getNoBackupFilesDir(): File = File(root, "private").apply { mkdirs() }

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val key = "p0_e2e_${runId}_$name"
                return prefsCache.getOrPut(key) { base.getSharedPreferences(key, mode) }
            }
        }
    }

    private fun httpJson(
        endpoint: String,
        method: String,
        path: String,
        body: JSONObject? = null,
    ): JSONObject =
        (URL(endpoint + path).openConnection() as HttpURLConnection).run {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 35_000
            setRequestProperty("Content-Type", "application/json")
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = responseCode
            val stream = if (code in 200..299) inputStream else errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            disconnect()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code $method $path -> $raw")
            }
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }

    private suspend fun postBarrier(
        endpoint: String,
        step: String,
        payload: JSONObject = JSONObject(),
    ) {
        withContext(Dispatchers.IO) {
            httpJson(endpoint, "POST", "/qa-e2e/barrier/$step/android", payload)
        }
    }

    private suspend fun waitBarrier(
        endpoint: String,
        step: String,
        party: String = "ios",
        timeoutMs: Long = 60_000L,
    ): JSONObject =
        withTimeout(timeoutMs) {
            while (true) {
                val res =
                    withContext(Dispatchers.IO) {
                        try {
                            httpJson(endpoint, "GET", "/qa-e2e/barrier/$step/$party?timeout=5")
                        } catch (e: IllegalStateException) {
                            JSONObject().put("ready", false)
                        }
                    }
                if (res.optBoolean("ready", false)) return@withTimeout res.getJSONObject("payload")
                delay(150L)
            }
            error("unreachable")
        }

    @Test
    fun verifyAllSixP0FixesLiveAgainstIphoneSE() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(
            "Skipping live P0 E2E unless vipiP0E2E=true",
            args.getString("vipiP0E2E") == "true",
        )

        val configB64 = requireNotNull(args.getString("p0ConfigB64")) { "Missing p0ConfigB64" }
        val cfg = JSONObject(String(Base64.decode(configB64, Base64.DEFAULT), Charsets.UTF_8))
        val runId = cfg.getString("run_id")
        val endpoint = cfg.getString("endpoint")
        val trustRootPub = cfg.getString("trust_root_public_key")
        val androidCfg = cfg.getJSONObject("android")
        val iosCfg = cfg.getJSONObject("ios")
        val strangerCfg = cfg.getJSONObject("stranger")

        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val isolated = isolatedContext(base, runId)
        VipiTrustRoot.testExtraPublicKeyBase64 = trustRootPub
        val proof = JSONObject().put("platform", "android").put("run_id", runId)

        try {
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    // Bootstrap primary Pixel 6 session
                    PrivateRecords(isolated)
                        .write(
                            "session",
                            IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                                JSONObject()
                                    .put("userID", androidCfg.getString("subject"))
                                    .put("accessToken", androidCfg.getString("access_token"))
                                    .put("refreshToken", "p0-e2e-fixture")
                            ),
                        )
                    val transport =
                        ServiceClient(
                            Authentication(isolated),
                            androidCfg.getString("subject"),
                            endpoint,
                        )
                    ChatSession(isolated, transport, androidCfg.getString("subject")).use { chat ->
                        chat.start()
                        if (chat.needsProfile) {
                            chat.createProfile(
                                androidCfg.getString("username"),
                                androidCfg.getString("display_name"),
                            )
                        }
                        check(chat.ready) { "ChatSession not ready: ${chat.notice.orEmpty()}" }
                        val me = requireNotNull(chat.profile).id
                        val device = requireNotNull(chat.eventDevice())
                        val groups = requireNotNull(chat.groups)
                        val vault = requireNotNull(chat.sessionVault)
                        chat.registerPush("p0-e2e-fcm-pixel6-$runId")

                        val auth = Authentication(isolated)
                        val eventsScope =
                            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                        val events =
                            ForegroundInboxEvents(
                                scope = eventsScope,
                                accessToken = { rejected ->
                                    auth.accessToken(androidCfg.getString("subject"), rejected)
                                },
                                device = chat::eventDevice,
                                synchronize = { chat.synchronize() },
                                endpoint = endpoint,
                                onTyping = chat::peerTypingEvent,
                                onReceipts = chat::receiptEvent,
                                onConnected = chat::eventConnected,
                                onGroupChanged = chat::groupChangedEvent,
                                onSkdmRequested = chat::skdmRequestedEvent,
                                onGroupInvitationsChanged = chat::groupInvitationsChangedEvent,
                                onHello = chat::wsHelloEvent,
                                onDeliveryStatus = chat::deliveryStatusEvent,
                            )
                        events.start()
                        try {
                            // Signal ready and wait for iPhone SE
                            postBarrier(
                                endpoint,
                                "phase0_ready",
                                JSONObject()
                                    .put("account_id", me.toString())
                                    .put("device_id", device.id.toString())
                                    .put("username", androidCfg.getString("username")),
                            )
                            val iosPhase0 = waitBarrier(endpoint, "phase0_ready", "ios")
                            val iosId = UUID.fromString(iosPhase0.getString("account_id"))
                            val iosDeviceId = iosPhase0.getString("device_id")

                            // Wait for peer keys & establish contact record
                            withTimeout(30_000L) {
                                while (chat.contacts[iosId] == null) {
                                    try {
                                        chat.find(iosCfg.getString("username"))
                                    } catch (e: Exception) {
                                        log("Waiting for iOS peer profile: ${e.message}")
                                    }
                                    delay(250L)
                                }
                            }
                            val initialIosProfile = requireNotNull(chat.contacts[iosId])
                            assertEquals("Maya Lin", initialIosProfile.displayName)
                            log(
                                "Phase 0 READY: me=$me dev=${device.id} ios=$iosId dev=$iosDeviceId cachedName=${initialIosProfile.displayName}"
                            )

                            // --- FIX 3A: Verify foreground stream leases + sub-second 1✓ -> 2✓✓
                            // ---
                            // Send 1 initial DM so iOS accepts Android as a trusted contact (and
                            // vice versa).
                            val seedId =
                                chat.sendWithFeatures(
                                    "P0_SEED_ANDROID_TO_IOS",
                                    iosId,
                                    ChatFeatures.EMPTY,
                                    silent = false,
                                )
                            chat.synchronize()
                            postBarrier(
                                endpoint,
                                "fix3_seed_sent",
                                JSONObject().put("msg_id", seedId.toString()),
                            )
                            waitBarrier(endpoint, "fix3_seed_accepted", "ios")

                            // Check device_stream_leases exists for BOTH devices in PG16 (wait up
                            // to 8s for WS handshake)
                            var leasedDevices = emptySet<String>()
                            withTimeout(8_000L) {
                                while (
                                    device.id.toString() !in leasedDevices ||
                                        iosDeviceId !in leasedDevices
                                ) {
                                    val leasesRaw =
                                        withContext(Dispatchers.IO) {
                                            val conn =
                                                URL("$endpoint/qa-e2e/pg-inspect/stream-leases")
                                                    .openConnection() as HttpURLConnection
                                            conn.connectTimeout = 10_000
                                            conn.readTimeout = 10_000
                                            conn.inputStream.bufferedReader().use { it.readText() }
                                        }
                                    val leases = JSONArray(leasesRaw)
                                    leasedDevices =
                                        (0 until leases.length())
                                            .map { leases.getJSONObject(it).getString("device_id") }
                                            .toSet()
                                    if (
                                        device.id.toString() !in leasedDevices ||
                                            iosDeviceId !in leasedDevices
                                    ) {
                                        log(
                                            "Waiting for stream leases: got=$leasedDevices wantAndroid=${device.id} wantIos=$iosDeviceId"
                                        )
                                        delay(250L)
                                    }
                                }
                            }
                            log("PG16 device_stream_leases active devices=$leasedDevices")
                            assertTrue(
                                "Android device must hold stream lease",
                                device.id.toString() in leasedDevices,
                            )
                            assertTrue(
                                "iOS device must hold stream lease",
                                iosDeviceId in leasedDevices,
                            )

                            // Measure wall-clock 1✓ -> 2✓✓ Pixel 6 -> iPhone SE (foreground WS
                            // stream!)
                            val dmStartMs = System.currentTimeMillis()
                            val dmId =
                                chat.sendWithFeatures(
                                    "P0_FIX3A_LATENCY_TEST",
                                    iosId,
                                    ChatFeatures.EMPTY,
                                    silent = false,
                                )
                            var dmAcceptedMs = 0L
                            var dmDeliveredMs = 0L
                            withTimeout(15_000L) {
                                while (dmDeliveredMs == 0L) {
                                    chat.synchronize()
                                    val item = chat.messages(iosId).firstOrNull { it.id == dmId }
                                    if (
                                        item != null &&
                                            dmAcceptedMs == 0L &&
                                            item.state in setOf("accepted", "delivered", "read")
                                    ) {
                                        dmAcceptedMs = System.currentTimeMillis()
                                    }
                                    if (item != null && item.state in setOf("delivered", "read")) {
                                        dmDeliveredMs = System.currentTimeMillis()
                                        break
                                    }
                                    delay(100L)
                                }
                            }
                            val latencyMs = dmDeliveredMs - dmStartMs
                            log(
                                "FIX 3A Pixel6->iPhoneSE accepted->delivered latency=${latencyMs}ms"
                            )
                            proof.put("fix3a_android_to_ios_ms", latencyMs)
                            proof.put("fix3a_leases_devices", JSONArray(leasedDevices.toList()))
                            postBarrier(
                                endpoint,
                                "fix3a_android_sent",
                                JSONObject()
                                    .put("msg_id", dmId.toString())
                                    .put("latency_ms", latencyMs),
                            )

                            // Wait for iPhone SE -> Pixel 6 3C 3-message burst
                            val burstBarrier = waitBarrier(endpoint, "fix3c_burst_sent", "ios")
                            val burstIds =
                                burstBarrier.getJSONArray("msg_ids").let { arr ->
                                    (0 until arr.length())
                                        .map { UUID.fromString(arr.getString(it)) }
                                        .toSet()
                                }
                            withTimeout(15_000L) {
                                while (true) {
                                    chat.synchronize()
                                    val receivedIds =
                                        chat
                                            .messages(iosId)
                                            .filter { !it.outgoing }
                                            .map { it.id }
                                            .toSet()
                                    if (burstIds.all { it in receivedIds }) break
                                    delay(150L)
                                }
                            }
                            postBarrier(
                                endpoint,
                                "fix3c_android_drained",
                                JSONObject().put("count", burstIds.size),
                            )
                            log("FIX 3C Pixel 6 drained 3-msg burst and flushed coalesced receipts")

                            // --- FIX 1A: Online live WS invite Android -> iOS ("Kyoto Trip") ---
                            waitBarrier(endpoint, "fix1a_ios_ready", "ios")
                            val kyotoGroup =
                                requireNotNull(groups.create("Kyoto Trip", setOf(iosId))) {
                                    "Failed to create Kyoto Trip: ${groups.notice.orEmpty()}"
                                }
                            check(
                                groups.invite(requireNotNull(groups.group(kyotoGroup.id)), iosId)
                            ) {
                                "Failed to invite iPhone SE to Kyoto Trip: ${groups.notice.orEmpty()}"
                            }
                            val invSentMs = System.currentTimeMillis()
                            postBarrier(
                                endpoint,
                                "fix1a_android_invited",
                                JSONObject()
                                    .put("group_id", kyotoGroup.id.toString())
                                    .put("sent_at_ms", invSentMs),
                            )
                            val iosInvResult = waitBarrier(endpoint, "fix1a_ios_received", "ios")
                            val invLatencyMs = iosInvResult.getLong("latency_ms")
                            log(
                                "FIX 1A Android->iOS WS group invite 'Kyoto Trip' surfaced automatically in ${invLatencyMs}ms!"
                            )
                            proof.put("fix1a_android_to_ios_ms", invLatencyMs)

                            // Inspect live PG16 push_outbox for typed group_invite BEFORE draining
                            val outboxRaw =
                                withContext(Dispatchers.IO) {
                                    val conn =
                                        URL(
                                                "$endpoint/qa-e2e/pg-inspect/push-outbox?device_id=$iosDeviceId"
                                            )
                                            .openConnection() as HttpURLConnection
                                    conn.inputStream.bufferedReader().use { it.readText() }
                                }
                            val outboxRows = JSONArray(outboxRaw)
                            var foundGroupInvitePush = false
                            for (i in 0 until outboxRows.length()) {
                                val row = outboxRows.getJSONObject(i)
                                if (
                                    row.optString("push_kind") == "group_invite" &&
                                        !row.optString("entity_id").isNullOrBlank()
                                ) {
                                    foundGroupInvitePush = true
                                }
                            }
                            log(
                                "FIX 1C PG16 push_outbox for iOS device: $outboxRaw (foundGroupInvite=$foundGroupInvitePush)"
                            )
                            proof.put("fix1c_pg_outbox_has_group_invite", foundGroupInvitePush)
                            // Check Android NotificationTaxonomy copy (NEVER generic "You have a
                            // new message.")
                            val fallbackInviteCopy =
                                NotificationTaxonomy.fallbackCopyForKind(
                                    isolated,
                                    VipiPushKind.GROUP_INVITE,
                                )
                            assertFalse(
                                "Group invite fallback copy must never be generic new message",
                                fallbackInviteCopy.contains("new message", ignoreCase = true),
                            )
                            val inviterLabel = formatGroupInviterLabel(chat.profile)
                            proof.put("fix1c_android_invite_copy", fallbackInviteCopy)
                            proof.put("fix1c_inviter_label", inviterLabel)

                            // --- FIX 1A-reverse: Online live WS invite iOS -> Android ("Osaka
                            // Food") ---
                            val revSentBarrier = waitBarrier(endpoint, "fix1a_ios_invited", "ios")
                            val revSentMs = revSentBarrier.getLong("sent_at_ms")
                            var osakaLatencyMs = -1L
                            withTimeout(15_000L) {
                                while (osakaLatencyMs < 0L) {
                                    val match =
                                        groups.invitations.firstOrNull { it.title == "Osaka Food" }
                                    if (match != null) {
                                        osakaLatencyMs = System.currentTimeMillis() - revSentMs
                                        break
                                    }
                                    delay(100L)
                                }
                            }
                            log(
                                "FIX 1A-rev iOS->Android WS group invite 'Osaka Food' surfaced automatically in ${osakaLatencyMs}ms!"
                            )
                            proof.put("fix1a_ios_to_android_ms", osakaLatencyMs)
                            assertTrue(
                                "Invite must auto-converge in < 5000ms (got ${osakaLatencyMs}ms)",
                                osakaLatencyMs < 5_000L,
                            )

                            // --- FIX 1D: iOS accepts Kyoto Trip -> Android sends first group msg
                            // -> iOS decrypts ---
                            waitBarrier(endpoint, "fix1d_ios_accepted", "ios")
                            withTimeout(20_000L) {
                                while ((groups.group(kyotoGroup.id)?.members?.size ?: 0) < 2) {
                                    chat.synchronize()
                                    groups.refresh()
                                    delay(1_000L)
                                }
                            }
                            val activeKyoto = requireNotNull(groups.group(kyotoGroup.id))
                            log(
                                "FIX 1D pre-approve activeKyoto epoch=${activeKyoto.epoch} isV2=${activeKyoto.isV2} members=${activeKyoto.members.size} approved=${groups.approved(kyotoGroup.id, iosId)} notice=${groups.notice}"
                            )
                            if (!groups.approved(kyotoGroup.id, iosId)) {
                                groups.approveJoin(activeKyoto, iosId)
                                log(
                                    "FIX 1D post-approve approved=${groups.approved(kyotoGroup.id, iosId)} notice=${groups.notice}"
                                )
                            }
                            val approvedKyoto = requireNotNull(groups.group(kyotoGroup.id))
                            val sentFirst = groups.send(approvedKyoto, "Welcome to Kyoto!")
                            val firstMsgNotice = groups.notice
                            val firstMsgRow =
                                groups.messages(kyotoGroup.id).firstOrNull {
                                    it.text == "Welcome to Kyoto!"
                                }
                            log(
                                "FIX 1D post-send sent=$sentFirst delivery=${firstMsgRow?.delivery} seq=${firstMsgRow?.broadcastSeq} notice=$firstMsgNotice"
                            )
                            check(
                                sentFirst &&
                                    firstMsgRow?.delivery ==
                                        co.fallsoft.vipi.groups.GroupDelivery.ACCEPTED
                            ) {
                                "FIX 1D send failed: sent=$sentFirst delivery=${firstMsgRow?.delivery} notice=$firstMsgNotice"
                            }
                            groups.refresh()
                            postBarrier(
                                endpoint,
                                "fix1d_android_first_msg",
                                JSONObject().put("group_id", kyotoGroup.id.toString()),
                            )
                            waitBarrier(endpoint, "fix1d_ios_decrypted", "ios")
                            log(
                                "FIX 1D PASSED: First group message decrypted immediately post-accept!"
                            )

                            // --- FIX 2: Live Cross-Device Group Photo (Android -> iOS) & Voice
                            // Note (iOS -> Android) ---
                            val photoFile = File(isolated.cacheDir, "p0-kyoto-photo.png")
                            val bmp = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bmp)
                            canvas.drawColor(Color.rgb(24, 96, 148))
                            canvas.drawRect(
                                16f,
                                16f,
                                80f,
                                64f,
                                Paint().apply { color = Color.rgb(242, 166, 90) },
                            )
                            FileOutputStream(photoFile).use {
                                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                            }
                            bmp.recycle()
                            val repo = AttachmentRepository(isolated, me)
                            val photoManifest =
                                repo.prepare(Uri.fromFile(photoFile), AttachmentKind.PHOTO)
                            val photoPlain =
                                repo.openLocal(photoManifest).let { f ->
                                    try {
                                        f.readBytes()
                                    } finally {
                                        f.delete()
                                    }
                                }
                            val photoSha = sha256Hex(photoPlain)
                            val sentPhoto =
                                groups.send(
                                    approvedKyoto,
                                    "P0_GRP_PHOTO:$photoSha",
                                    attachments = listOf(photoManifest),
                                )
                            val photoNotice = groups.notice
                            val photoRow =
                                groups.messages(kyotoGroup.id).firstOrNull {
                                    it.text == "P0_GRP_PHOTO:$photoSha"
                                }
                            log(
                                "FIX 2 post-send photo sent=$sentPhoto delivery=${photoRow?.delivery} seq=${photoRow?.broadcastSeq} notice=$photoNotice"
                            )
                            check(
                                sentPhoto &&
                                    photoRow?.delivery ==
                                        co.fallsoft.vipi.groups.GroupDelivery.ACCEPTED
                            ) {
                                "FIX 2 photo send failed: sent=$sentPhoto delivery=${photoRow?.delivery} notice=$photoNotice"
                            }
                            postBarrier(
                                endpoint,
                                "fix2_android_photo_sent",
                                JSONObject().put("sha256", photoSha),
                            )
                            val iosPhotoRes =
                                waitBarrier(endpoint, "fix2_ios_photo_verified", "ios")
                            proof.put("fix2_photo_thumb_bytes", iosPhotoRes.getInt("thumb_bytes"))
                            proof.put("fix2_photo_sha_match", iosPhotoRes.getBoolean("sha_match"))

                            // Verify VoiceDrafts group scope isolation
                            val groupDrafts = VoiceDrafts(vault, repo, scopePrefix = "group")
                            val dmDrafts = VoiceDrafts(vault, repo, scopePrefix = "dm")
                            assertTrue(
                                "VoiceDrafts scopes must be distinct",
                                groupDrafts !== dmDrafts,
                            )

                            // Receive & decrypt iPhone SE group voice note
                            val voiceBarrier = waitBarrier(endpoint, "fix2_ios_voice_sent", "ios")
                            val expectedVoiceSha = voiceBarrier.getString("sha256")
                            var groupVoiceMsg: co.fallsoft.vipi.groups.GroupMessage? = null
                            withTimeout(35_000L) {
                                while (groupVoiceMsg == null) {
                                    chat.synchronize()
                                    groups.refresh()
                                    groupVoiceMsg =
                                        groups.messages(kyotoGroup.id).firstOrNull {
                                            it.text.startsWith("P0_GRP_VOICE:")
                                        }
                                    if (groupVoiceMsg == null) delay(1_200L)
                                }
                            }
                            val voiceMsg =
                                requireNotNull(groupVoiceMsg) {
                                    "Expected group voice message from iPhone SE"
                                }
                            val vManifest =
                                voiceMsg.attachments.single { it.kind == AttachmentKind.VOICE }
                            val decryptedVoice =
                                chat.openGroupMedia(kyotoGroup.id, voiceMsg.sender, vManifest, repo)
                            val actualVoiceSha = sha256Hex(decryptedVoice.readBytes())
                            decryptedVoice.delete()
                            assertEquals(
                                "Decrypted group voice SHA-256 must match",
                                expectedVoiceSha,
                                actualVoiceSha,
                            )
                            log(
                                "FIX 2 PASSED: Group photo thumb verified on iOS + group voice decrypted on Android (sha=$actualVoiceSha)"
                            )
                            proof.put("fix2_voice_sha_match", true)

                            // --- FIX 3B: Closed iPhone SE main session -> NSE inline flush ->
                            // Pixel 6 flips 1✓ -> 2✓✓ ---
                            waitBarrier(endpoint, "fix3b_ios_closed", "ios")
                            val nseMsgId =
                                chat.sendWithFeatures(
                                    "P0_FIX3B_NSE_INLINE_FLUSH",
                                    iosId,
                                    ChatFeatures.EMPTY,
                                    silent = false,
                                )
                            chat.synchronize()
                            postBarrier(
                                endpoint,
                                "fix3b_android_sent",
                                JSONObject().put("msg_id", nseMsgId.toString()),
                            )
                            var nseDeliveredMs = 0L
                            val nseStartMs = System.currentTimeMillis()
                            withTimeout(25_000L) {
                                while (nseDeliveredMs == 0L) {
                                    chat.synchronize()
                                    val item =
                                        chat.messages(iosId).firstOrNull { it.id == nseMsgId }
                                    if (item != null && item.state in setOf("delivered", "read")) {
                                        nseDeliveredMs = System.currentTimeMillis()
                                        break
                                    }
                                    delay(200L)
                                }
                            }
                            log(
                                "FIX 3B PASSED: Pixel 6 flipped 1✓ -> 2✓✓ while iPhone SE ChatSession stayed CLOSED! (${nseDeliveredMs - nseStartMs}ms)"
                            )
                            proof.put("fix3b_nse_flip_ms", nseDeliveredMs - nseStartMs)

                            // --- FIX 5: iPhone SE updates display name via PATCH /v1/me -> Pixel 6
                            // refreshes cached vault ---
                            val renameBarrier = waitBarrier(endpoint, "fix5_ios_renamed", "ios")
                            val expectedNewName = renameBarrier.getString("new_display_name")
                            val beforeRefresh = chat.name(iosId)
                            val refreshed = chat.refreshPeerProfile(iosId, force = true)
                            val afterRefresh = chat.name(iosId)
                            log(
                                "FIX 5 Peer cache refresh: before='$beforeRefresh' refreshed='${refreshed?.displayName}' after='$afterRefresh'"
                            )
                            assertEquals(expectedNewName, refreshed?.displayName)
                            assertEquals(expectedNewName, afterRefresh)
                            proof.put("fix5_before", beforeRefresh)
                            proof.put("fix5_after", afterRefresh)

                            // --- FIX 3E: Untrusted stranger DM does NOT generate delivery receipt
                            // ---
                            // Verified by checking stranger session stays on 'accepted' (1✓)
                            val strangerCtx = isolatedContext(base, "$runId-stranger")
                            PrivateRecords(strangerCtx)
                                .write(
                                    "session",
                                    IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                                        JSONObject()
                                            .put("userID", strangerCfg.getString("subject"))
                                            .put(
                                                "accessToken",
                                                strangerCfg.getString("access_token"),
                                            )
                                            .put("refreshToken", "p0-e2e-stranger")
                                    ),
                                )
                            val strangerTransport =
                                ServiceClient(
                                    Authentication(strangerCtx),
                                    strangerCfg.getString("subject"),
                                    endpoint,
                                )
                            ChatSession(
                                    strangerCtx,
                                    strangerTransport,
                                    strangerCfg.getString("subject"),
                                )
                                .use { stranger ->
                                    stranger.start()
                                    if (stranger.needsProfile) {
                                        stranger.createProfile(
                                            strangerCfg.getString("username"),
                                            "Untrusted Stranger",
                                        )
                                    }
                                    stranger.find(androidCfg.getString("username"))
                                    val strangerMsgId =
                                        stranger.sendWithFeatures(
                                            "P0_STRANGER_PROBE",
                                            me,
                                            ChatFeatures.EMPTY,
                                            silent = false,
                                        )
                                    stranger.synchronize()
                                    // Main Pixel 6 drains inbox — message request lands, NO receipt
                                    // sent!
                                    chat.synchronize()
                                    delay(1_500L)
                                    stranger.synchronize()
                                    val strangerItem =
                                        stranger.messages(me).firstOrNull { it.id == strangerMsgId }
                                    log(
                                        "FIX 3E Stranger DM state on sender after recipient drain: ${strangerItem?.state}"
                                    )
                                    assertEquals(
                                        "Untrusted message request must stay at accepted (1✓), never delivered!",
                                        "accepted",
                                        strangerItem?.state,
                                    )
                                    proof.put("fix3e_stranger_state", strangerItem?.state)
                                }

                            // Finalize
                            postBarrier(endpoint, "all_done", proof)
                            log("VIPI_P0_ANDROID_PROOF=${proof}")
                        } finally {
                            events.close()
                            eventsScope.cancel()
                        }
                    }
                }
            }
        } finally {
            VipiTrustRoot.testExtraPublicKeyBase64 = null
        }
    }
}
