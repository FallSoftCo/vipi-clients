package co.fallsoft.vipi.e2e

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabPlansCodec
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.PaymentProfileScope
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.PeerTimezoneStore
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.TripStopCategory
import co.fallsoft.vipi.chat.TripStopDraft
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.enqueueCallSignal
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VipiTrustRoot
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.SdpAudioPolicy
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.WebRtcVoiceEngine
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.TurnCredentialsClient
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Live two-phone cross-platform end-to-end suite executed simultaneously on physical Pixel 6 and
 * physical iPhone SE through real PostgreSQL 16 `vipi-backend`.
 *
 * Skips hermetically unless `-e vipiCrossPlatformE2E true` is passed by
 * `qa/e2e/run-cross-platform-e2e.py`.
 */
class CrossPlatformLiveE2EDeviceTest {
    private val tag = "VipiCrossPlatformE2E"

    internal data class E2EConfig(
        val runId: String,
        val endpoint: String,
        val trustRootPublicKey: String,
        val androidSubject: String,
        val androidUsername: String,
        val androidDisplayName: String,
        val androidAccessToken: String,
        val iosUsername: String,
        val splitId: String,
        val tripId: String,
        val checklistId: String,
        val callMeId: String,
        val groupChecklistId: String,
        val callId: String,
        val clipIdA: String,
        val clipIdB: String,
        val pronunciation: PronunciationE2EConfig,
    )

    @Test
    fun liveTwoPhoneAllFiveScenariosWithPhysicalIosPeer() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(
            "Pass -e vipiCrossPlatformE2E true via qa/e2e/run-cross-platform-e2e.py",
            args.getString("vipiCrossPlatformE2E") == "true",
        )

        val base = inst.targetContext
        val pkg = base.packageName
        inst.uiAutomation.grantRuntimePermission(pkg, Manifest.permission.RECORD_AUDIO)
        inst.uiAutomation.grantRuntimePermission(pkg, Manifest.permission.POST_NOTIFICATIONS)

        val config = loadConfig(args, base)
        require(
            URI(config.endpoint).let {
                it.scheme == "http" && it.host == "127.0.0.1" && it.port > 0
            }
        ) {
            "Expected adb-reversed loopback relay endpoint, got ${config.endpoint}"
        }

        val root = File(base.cacheDir, "xplat-e2e-${UUID.randomUUID()}").apply { check(mkdirs()) }
        val prefsPrefix = "xplat-e2e-${UUID.randomUUID()}-"
        val touchedPrefs = mutableSetOf<String>()
        val isolated =
            object : Application() {
                init {
                    attachBaseContext(base)
                }

                override fun getApplicationContext(): Context = this

                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }

                override fun getFilesDir() = File(root, "files").apply { mkdirs() }

                override fun getCacheDir() = File(root, "cache").apply { mkdirs() }

                override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                    val key = prefsPrefix + name
                    touchedPrefs += key
                    return base.getSharedPreferences(key, mode)
                }
            }

        val originalTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        VipiTrustRoot.testExtraPublicKeyBase64 = config.trustRootPublicKey

        val proof = JSONObject().put("platform", "android").put("run_id", config.runId)

        try {
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    PrivateRecords(isolated)
                        .write(
                            "session",
                            IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                                JSONObject()
                                    .put("userID", config.androidSubject)
                                    .put("accessToken", config.androidAccessToken)
                                    .put("refreshToken", "cross-platform-e2e-fixture")
                            ),
                        )
                    val transport =
                        ServiceClient(
                            Authentication(isolated),
                            config.androidSubject,
                            config.endpoint,
                        )
                    ChatSession(isolated, transport, config.androidSubject).use { chat ->
                        // Phase 0: Account, Device, LibSignal Keys, Sender Cert, Push Token & Peer
                        log("Phase 0: Starting ChatSession and registering Pixel 6")
                        chat.start()
                        if (chat.needsProfile) {
                            chat.createProfile(config.androidUsername, config.androidDisplayName)
                        }
                        check(chat.ready) { "ChatSession not ready: ${chat.notice.orEmpty()}" }
                        val me = requireNotNull(chat.profile).id
                        val device = requireNotNull(chat.eventDevice())
                        val vault = requireNotNull(chat.sessionVault)
                        val groups = requireNotNull(chat.groups)
                        check(groups.remoteAvailable) { "Groups remote must be available" }

                        waitForCapabilities(transport, me, device)
                        val keys = transport.request("GET", "/v1/keys", device = device)
                        val keyRevision = keys.getInt("revision")
                        val remainingKeys = keys.getInt("remaining")
                        check(keyRevision > 0 && remainingKeys > 0) {
                            "Keys not published (revision=$keyRevision, remaining=$remainingKeys)"
                        }

                        chat.registerPush("e2e-fcm-pixel6-${config.runId}")

                        val iosProfile =
                            waitForPeerReady(chat, transport, device, config.iosUsername)
                        val iosId = iosProfile.id
                        log("Phase 0 complete: me=$me device=${device.id} iosPeer=$iosId")
                        proof.put(
                            "phase0",
                            JSONObject()
                                .put("account_id", me.toString())
                                .put("device_id", device.id.toString())
                                .put("peer_id", iosId.toString())
                                .put("key_revision", keyRevision)
                                .put("remaining_one_time_keys", remainingKeys),
                        )

                        // Scenario 1: 1:1 LibSignal X3DH + Double Ratchet + Sealed Sender + 6A QoL
                        proof.put("scenario1", runScenario1(chat, vault, me, iosId))

                        // Scenario 2: Cross-Platform Encrypted Media (Real Photo + Voice)
                        proof.put("scenario2", runScenario2(isolated, chat, me, iosId))

                        // Scenario 3: Phase 6B VipiCollab CRDT + payment_request + call_me + tamper
                        proof.put("scenario3", runScenario3(chat, vault, me, iosId, config))

                        // Scenario 4: Live E2EE Group (loud + silent:true collab_obj PATCH)
                        proof.put("scenario4", runScenario4(chat, groups, vault, me, iosId, config))

                        // Scenario 5: LIVE Cross-Platform E2EE WebRTC Voice Call (Pixel 6 <-> iSE)
                        proof.put(
                            "scenario5",
                            runScenario5(isolated, chat, transport, vault, me, iosId, config),
                        )

                        // Scenario 6: Live Cross-Platform Universal Groups v2 (Sender Keys)
                        proof.put(
                            "scenario6",
                            runScenario6GroupsV2(isolated, chat, groups, me, iosId),
                        )

                        // Scenario 7: Live Cross-Platform Native Human Pronunciation
                        proof.put(
                            "scenario7",
                            runScenario7Pronunciation(isolated, config.pronunciation),
                        )
                    }
                }
            }

            File(base.filesDir, "cross-platform-e2e-android-proof.json")
                .writeText(proof.toString(2))
            val statusBundle = Bundle().apply { putString("proof_json", proof.toString()) }
            inst.sendStatus(0, statusBundle)
            log("VIPI_E2E_ANDROID_PROOF_JSON=${proof}")
        } finally {
            VipiTrustRoot.testExtraPublicKeyBase64 = null
            TimeZone.setDefault(originalTimeZone)
            for (pref in touchedPrefs) {
                runCatching { base.deleteSharedPreferences(pref) }
            }
            root.deleteRecursively()
        }
    }

    private suspend fun runScenario1(
        chat: ChatSession,
        vault: co.fallsoft.vipi.crypto.MessageVault,
        me: UUID,
        iosId: UUID,
    ): JSONObject {
        log("Scenario 1: Configuring timezone_hint + learning_context and sending loud DM #1")
        val now = System.currentTimeMillis()
        PeerTimezoneStore.setSharingEnabled(
            vault = vault,
            enabled = true,
            now = now,
            currentZoneId = "America/New_York",
        )
        PeerLearningContextStore.setGlobalSharingEnabled(vault, true, now)
        PeerLearningContextStore.setChatSharingEnabled(
            vault,
            ConversationRef.Direct(iosId),
            true,
            now,
        )
        PeerLearningContextStore.syncGlobalConfig(
            vault = vault,
            known = "en",
            defaultTarget = "es",
            mode = ImmersionMode.FULL_MESSAGES,
            now = now,
        )

        val spotifyUrl = "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"
        val msg1Text = "E2E_S1_PIXEL_HELLO Hola desde Pixel 6! Listen: $spotifyUrl"
        val msg1Id = chat.sendWithFeatures(msg1Text, iosId, ChatFeatures.EMPTY, silent = false)
        chat.synchronize()

        val outgoing1 = vault.transaction {
            vault.get("outgoing", msg1Id.toString())?.let(StoredChat::parse)
        }
        assertNotNull("Scenario 1 outgoing envelope must exist", outgoing1)
        assertEquals(
            "Scenario 1 must use Sealed Sender (cipher_type=4)",
            4,
            outgoing1!!.envelope.type,
        )
        assertTrue(
            "Scenario 1 outgoing must be accepted/delivered",
            outgoing1.state in setOf("accepted", "delivered", "read"),
        )
        val quietWindowStartMs = System.currentTimeMillis()
        log(
            "Scenario 1: Sent DM #1 ($msg1Id, sealed type=4). Waiting for iPhone SE quiet reply + reaction"
        )

        // Poll at 1.2s cadence so if backend mistakenly queued a push for silent reply,
        // capture_pushes would emit it.
        var quietReply: co.fallsoft.vipi.chat.ChatItem? = null
        var observedReaction: Pair<Int, String?>? = null
        val ledger = ConversationReactions(vault)
        val ref = ConversationRef.Direct(iosId)

        withTimeout(60_000L) {
            while (quietReply == null || observedReaction?.second != "🎉") {
                delay(1_200L)
                chat.synchronize()
                if (quietReply == null) {
                    quietReply =
                        chat.messages(iosId).firstOrNull {
                            !it.outgoing && it.text.startsWith("E2E_S1_IOS_QUIET_REPLY")
                        }
                }
                observedReaction = ledger.observed(ref, msg1Id, me, iosId)
            }
        }
        val quietWindowEndMs = System.currentTimeMillis()

        val replyItem = requireNotNull(quietReply)
        val incomingStored = vault.transaction {
            vault.get("incoming", replyItem.id.toString())?.let(StoredChat::parse)
        }
        assertNotNull("Incoming Sealed Sender reply must be in vault", incomingStored)
        assertEquals(
            "iPhone SE reply must arrive as Sealed Sender (cipher_type=4)",
            4,
            incomingStored!!.envelope.type,
        )
        assertEquals(msg1Id, replyItem.features.reply?.message)
        assertEquals(me, replyItem.features.reply?.sender)
        assertEquals(ChatFeatures.snippet(msg1Text), replyItem.features.reply?.excerpt)
        assertEquals("🎉", observedReaction?.second)
        assertTrue(
            "Reactions must stay out of direct message timeline",
            chat.messages(iosId).none { it.features.reaction != null },
        )
        log("Scenario 1 PASSED: Sealed Sender reply + quote + reaction verified")

        return JSONObject()
            .put("msg1_id", msg1Id.toString())
            .put("outgoing_cipher_type", outgoing1.envelope.type)
            .put("ios_reply_id", replyItem.id.toString())
            .put("ios_reply_cipher_type", incomingStored.envelope.type)
            .put("quoted_target_id", replyItem.features.reply?.message.toString())
            .put("reaction_emoji", observedReaction?.second)
            .put("quiet_window_start_ms", quietWindowStartMs)
            .put("quiet_window_end_ms", quietWindowEndMs)
    }

    private suspend fun runScenario2(
        app: Context,
        chat: ChatSession,
        me: UUID,
        iosId: UUID,
    ): JSONObject {
        log("Scenario 2: Sealing and uploading real PNG photo from Pixel 6 -> iPhone SE")
        chat.requirePeerMedia(iosId)

        val photoFile = File(app.cacheDir, "e2e-pixel6-photo.png")
        val bitmap = Bitmap.createBitmap(96, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(18, 92, 134))
        val paint = Paint().apply { color = Color.rgb(244, 162, 54) }
        canvas.drawRect(12f, 10f, 52f, 44f, paint)
        FileOutputStream(photoFile).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        bitmap.recycle()
        val photoBytes = photoFile.readBytes()
        val photoSha256 = sha256Hex(photoBytes)

        val repo = AttachmentRepository(app, me)
        val photoManifest = repo.prepare(Uri.fromFile(photoFile), AttachmentKind.PHOTO)
        val photoMsgId =
            chat.sendAttachments("E2E_S2_PHOTO:$photoSha256", iosId, listOf(photoManifest))
        chat.synchronize()
        val sentPhoto = chat.messages(iosId).single { it.id == photoMsgId }
        assertTrue(
            "Photo message must be accepted/delivered, got ${sentPhoto.state}",
            sentPhoto.state in setOf("accepted", "delivered", "read"),
        )
        log(
            "Scenario 2: Sent photo ($photoMsgId, sha256=$photoSha256). Waiting for iPhone SE voice note"
        )

        var voiceMsg: co.fallsoft.vipi.chat.ChatItem? = null
        withTimeout(60_000L) {
            while (voiceMsg == null) {
                delay(400L)
                chat.synchronize()
                voiceMsg =
                    chat.messages(iosId).firstOrNull {
                        !it.outgoing && it.text.startsWith("E2E_S2_VOICE:")
                    }
            }
        }
        val receivedVoice = requireNotNull(voiceMsg)
        val expectedVoiceSha = receivedVoice.text.removePrefix("E2E_S2_VOICE:").trim()
        val voiceManifest = receivedVoice.attachments.single { it.kind == AttachmentKind.VOICE }
        val decryptedVoiceFile = chat.openMedia(iosId, voiceManifest, repo)
        val actualVoiceSha =
            try {
                sha256Hex(decryptedVoiceFile.readBytes())
            } finally {
                decryptedVoiceFile.delete()
            }
        assertEquals(
            "Decrypted iOS voice note SHA-256 must match byte-for-byte",
            expectedVoiceSha,
            actualVoiceSha,
        )
        log(
            "Scenario 2 PASSED: Photo sent ($photoSha256), Voice received & matched ($actualVoiceSha)"
        )

        return JSONObject()
            .put("pixel_photo_msg_id", photoMsgId.toString())
            .put("pixel_photo_sha256", photoSha256)
            .put("pixel_photo_bytes", photoBytes.size)
            .put("ios_voice_msg_id", receivedVoice.id.toString())
            .put("ios_voice_sha256", actualVoiceSha)
            .put("ios_voice_duration_ms", voiceManifest.durationMillis ?: 0L)
    }

    private suspend fun runScenario3(
        chat: ChatSession,
        vault: co.fallsoft.vipi.crypto.MessageVault,
        me: UUID,
        iosId: UUID,
        config: E2EConfig,
    ): JSONObject {
        log(
            "Scenario 3: Sending tab_split + payment_request + payment_profile + trip + checklist + call_me"
        )
        val now = System.currentTimeMillis()
        val ownPaymentConfig =
            PeerPaymentProfileStore.saveOwnConfig(
                vault = vault,
                scope = PaymentProfileScope.TRUSTED_CONTACTS,
                defaultCurrency = "USD",
                rails =
                    listOf(
                        PaymentRail(PaymentRailKind.VENMO, "pixel-vipi", "USD", 1),
                        PaymentRail(PaymentRailKind.CASHAPP, "pixelvipi", "USD", 2),
                    ),
                nowMs = now,
            )
        check(ownPaymentConfig.rails.size == 2) { "Expected 2 validated payment rails" }

        val splitObj =
            TabSplitCollabCodec.createSplitObject(
                splitId = config.splitId,
                title = "Tokyo Ramen",
                currency = "USD",
                totalMinor = 4_800L,
                creditorId = me.toString(),
                sharesMinor = mapOf(iosId.toString() to 2_400L),
                groupId = null,
                nowMs = now,
            )
        val paymentReq =
            PaymentRequestPayload(
                splitId = config.splitId,
                groupId = null,
                title = "Tokyo Ramen",
                amountMinor = 2_400L,
                currency = "USD",
                memo = "Ramen night",
                creditorId = me.toString(),
                creditorRails = ownPaymentConfig.rails,
            )
        val tripObj =
            CollabPlansCodec.createTrip(
                tripId = config.tripId,
                title = "Kyoto Weekend",
                destination = "Kyoto",
                startDate = "2026-12-20",
                endDate = "2026-12-22",
                tz = "Asia/Tokyo",
                actorId = me.toString(),
                nowMs = now + 10L,
                initialStops =
                    listOf(
                        "stop-1" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.FOOD,
                                title = "Nishiki Market",
                                time = "12:00",
                                notes = "Lunch",
                            )
                    ),
            )
        val checklistObj =
            CollabPlansCodec.createChecklist(
                checklistId = config.checklistId,
                title = "Packing List",
                claimable = true,
                initialItems = listOf("item-1" to "Power Adapter", "item-2" to "JR Pass"),
                actorId = me.toString(),
                nowMs = now + 20L,
            )
        val callMeReq =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.WHEN_FREE,
                urgency = CallMeUrgency.SOON,
                topic = "Catch up about Kyoto",
                nowMs = now + 30L,
                id = config.callMeId,
            )

        chat.sendWithFeatures(
            "E2E_S3_SPLIT:${splitObj.digest}",
            iosId,
            ChatFeatures(collabObj = splitObj, paymentRequest = paymentReq),
        )
        chat.sendWithFeatures(
            "E2E_S3_TRIP:${tripObj.digest}",
            iosId,
            ChatFeatures(collabObj = tripObj),
        )
        chat.sendWithFeatures(
            "E2E_S3_CHECKLIST:${checklistObj.digest}",
            iosId,
            ChatFeatures(collabObj = checklistObj),
        )
        chat.sendWithFeatures(
            "E2E_S3_CALLME:${callMeReq.id}",
            iosId,
            ChatFeatures(callMe = callMeReq),
        )
        chat.synchronize()

        // Confirm CallMe active locally before Scenario 5 call connects
        val localCallMe = CallMeStore.activeForPeer(vault, iosId)
        assertNotNull("Active call_me must be stored locally", localCallMe)
        assertEquals(config.callMeId, localCallMe!!.payload.id)

        log("Scenario 3: Waiting for iPhone SE patches + adversarial tamper attempt")
        var doneMarker: co.fallsoft.vipi.chat.ChatItem? = null
        withTimeout(60_000L) {
            while (doneMarker == null) {
                delay(400L)
                chat.synchronize()
                doneMarker =
                    chat.messages(iosId).firstOrNull {
                        !it.outgoing && it.text.startsWith("E2E_S3_PATCHES_DONE:")
                    }
            }
        }
        val marker = requireNotNull(doneMarker)
        val parts = marker.text.removePrefix("E2E_S3_PATCHES_DONE:").split(":")
        require(parts.size == 3) { "Unexpected S3 marker: ${marker.text}" }
        val (iosTripDigest, iosChecklistDigest, iosSplitDigest) = parts

        val ref = ConversationRef.Direct(iosId)
        val mergedTrip = requireNotNull(VipiCollabStore.get(vault, ref, config.tripId))
        val parsedTrip = requireNotNull(CollabPlansCodec.parseTrip(mergedTrip))
        assertEquals(setOf("stop-1", "stop-2"), parsedTrip.stops.map { it.id }.toSet())
        assertEquals(
            "Trip 8-hex SHA-256 digest MUST converge identically across Pixel 6 and iPhone SE",
            iosTripDigest,
            mergedTrip.digest,
        )

        val mergedChecklist = requireNotNull(VipiCollabStore.get(vault, ref, config.checklistId))
        val parsedChecklist = requireNotNull(CollabPlansCodec.parseChecklist(mergedChecklist))
        val item1 = parsedChecklist.items.single { it.id == "item-1" }
        assertTrue("item-1 must be claimed by iPhone SE", iosId.toString() in item1.claimedBy)
        assertEquals(
            "Checklist 8-hex SHA-256 digest MUST converge identically across Pixel 6 and iPhone SE",
            iosChecklistDigest,
            mergedChecklist.digest,
        )

        val mergedSplit = requireNotNull(VipiCollabStore.get(vault, ref, config.splitId))
        assertEquals(
            "Debtor settlement actor_state must merge cleanly",
            TabSettlementState.CLAIMED_PAID,
            TabSplitCollabCodec.settlementState(mergedSplit, iosId.toString()),
        )
        assertEquals("venmo", TabSplitCollabCodec.claimedRailWire(mergedSplit, iosId.toString()))
        assertEquals(
            "Adversarial total_minor tampering MUST be rejected",
            4_800L,
            TabSplitCollabCodec.totalMinor(mergedSplit),
        )
        assertEquals(
            "Adversarial creditor_id tampering MUST be rejected",
            me.toString(),
            TabSplitCollabCodec.creditorId(mergedSplit),
        )
        assertEquals(
            "Tab split 8-hex SHA-256 digest MUST converge identically after tamper rejection",
            iosSplitDigest,
            mergedSplit.digest,
        )
        log(
            "Scenario 3 PASSED: digests matched (trip=${mergedTrip.digest}, checklist=${mergedChecklist.digest}, split=${mergedSplit.digest}); tamper 100% rejected"
        )

        return JSONObject()
            .put("initial_split_digest", splitObj.digest)
            .put("initial_trip_digest", tripObj.digest)
            .put("initial_checklist_digest", checklistObj.digest)
            .put("final_trip_digest", mergedTrip.digest)
            .put("final_checklist_digest", mergedChecklist.digest)
            .put("final_split_digest", mergedSplit.digest)
            .put("tamper_total_minor_preserved", TabSplitCollabCodec.totalMinor(mergedSplit))
            .put("tamper_creditor_id_preserved", TabSplitCollabCodec.creditorId(mergedSplit))
            .put(
                "debtor_settlement_state",
                TabSplitCollabCodec.settlementState(mergedSplit, iosId.toString()).name,
            )
            .put("call_me_id", config.callMeId)
    }

    private suspend fun runScenario4(
        chat: ChatSession,
        groups: GroupsSession,
        vault: co.fallsoft.vipi.crypto.MessageVault,
        me: UUID,
        iosId: UUID,
        config: E2EConfig,
    ): JSONObject {
        log("Scenario 4: Creating E2EE group on PG16 and inviting iPhone SE")
        val created =
            requireNotNull(groups.create("Vipi E2E Live Group", setOf(iosId))) {
                "Group creation failed: ${groups.notice.orEmpty()}"
            }
        val groupId = created.id
        check(groups.invite(requireNotNull(groups.group(groupId)), iosId)) {
            "Group invite failed: ${groups.notice.orEmpty()}"
        }

        // Wait for iPhone SE to accept invitation (expanding compact v2 summary via
        // ensureFullRoster)
        withTimeout(60_000L) {
            while (groups.group(groupId)?.members?.none { it.id == iosId } != false) {
                delay(400L)
                groups.refresh()
                val cur = groups.group(groupId)
                if (cur != null && (cur.isCompactSummary || cur.members.none { it.id == iosId })) {
                    runCatching { groups.v2.ensureFullRoster(cur) }.getOrNull()?.let(groups::put)
                }
            }
        }
        val fullGroup =
            groups.v2.ensureFullRoster(requireNotNull(groups.group(groupId))).also(groups::put)
        groups.approveJoin(fullGroup, iosId)
        check(groups.approved(groupId, iosId)) {
            "approveJoin failed: ${groups.notice.orEmpty()}"
        }
        log(
            "Scenario 4: Approved iPhone SE join in group $groupId. Waiting for bootstrap confirmation"
        )

        // Wait for iPhone SE bootstrap completion marker
        withTimeout(60_000L) {
            while (
                chat.messages(iosId).none {
                    !it.outgoing && it.text == "E2E_S4_BOOTSTRAPPED:$groupId"
                }
            ) {
                delay(350L)
                chat.synchronize()
            }
        }

        val now = System.currentTimeMillis()
        val groupChecklistCreate =
            CollabPlansCodec.createChecklist(
                checklistId = config.groupChecklistId,
                title = "Group Gear",
                claimable = true,
                initialItems = listOf("g-1" to "Lantern"),
                actorId = me.toString(),
                nowMs = now,
            )
        check(
            groups.send(
                group = requireNotNull(groups.group(groupId)),
                text = "E2E_S4_LOUD_GROUP:${groupChecklistCreate.digest}",
                features = ChatFeatures(collabObj = groupChecklistCreate),
                silent = false,
            )
        ) {
            "Loud group send failed: ${groups.notice.orEmpty()}"
        }
        // Let push worker flush the loud group message push before sending the silent PATCH
        delay(1_300L)

        val groupChecklistPatch =
            CollabPlansCodec.buildAddChecklistItemPatch(
                existing = groupChecklistCreate,
                itemId = "g-2",
                text = "Tent",
                actorId = me.toString(),
                nowMs = System.currentTimeMillis() + 50L,
            )
        check(
            groups.send(
                group = requireNotNull(groups.group(groupId)),
                text = "Added Tent",
                features = ChatFeatures(collabObj = groupChecklistPatch),
                silent = true,
            )
        ) {
            "Silent group collab PATCH failed: ${groups.notice.orEmpty()}"
        }
        log(
            "Scenario 4: Sent loud group msg + silent collab PATCH. Waiting for iPhone SE group reply"
        )

        var iosReplyText: String? = null
        withTimeout(60_000L) {
            while (iosReplyText == null) {
                delay(400L)
                chat.synchronize()
                iosReplyText =
                    groups
                        .messages(groupId)
                        .firstOrNull {
                            it.sender == iosId &&
                                it.delivery == GroupDelivery.RECEIVED &&
                                it.text.startsWith("E2E_S4_IOS_REPLY:")
                        }
                        ?.text
            }
        }
        val iosGroupDigest = iosReplyText!!.removePrefix("E2E_S4_IOS_REPLY:").trim()
        val localGroupObj =
            requireNotNull(
                VipiCollabStore.get(vault, ConversationRef.Group(groupId), config.groupChecklistId)
            )
        assertEquals(
            "Group collab checklist digest must converge identically across Pixel 6 and iPhone SE",
            iosGroupDigest,
            localGroupObj.digest,
        )
        assertTrue(
            "Silent collab PATCH must not appear in Android group timeline",
            groups.messages(groupId).none { it.text == "Added Tent" },
        )
        log("Scenario 4 PASSED: group=$groupId digest=${localGroupObj.digest}")

        return JSONObject()
            .put("group_id", groupId.toString())
            .put("group_checklist_id", config.groupChecklistId)
            .put("group_checklist_digest", localGroupObj.digest)
            .put("ios_group_reply", iosReplyText)
    }

    private suspend fun runScenario5(
        app: Context,
        chat: ChatSession,
        transport: ServiceClient,
        vault: co.fallsoft.vipi.crypto.MessageVault,
        me: UUID,
        iosId: UUID,
        config: E2EConfig,
    ): JSONObject {
        log("Scenario 5: Fetching real TURN credentials from live PG16 backend")
        val device = requireNotNull(chat.eventDevice())
        val turn = TurnCredentialsClient.fetch(transport, device)
        assertFalse(
            "TURN credentials must come from live PG16 backend, not fallback",
            turn.fromFallback,
        )
        assertTrue(
            "TURN credentials must include HMAC username/credential",
            turn.iceServers.any { !it.username.isNullOrBlank() && !it.credential.isNullOrBlank() },
        )
        assertNotNull(
            "Scenario 3 call_me must still be active right before WebRTC call connects",
            CallMeStore.activeForPeer(vault, iosId),
        )

        val engine = WebRtcVoiceEngine(app)
        val initialOfferRef = AtomicReference<String>()
        val restartOfferRef = AtomicReference<String>()
        val localIceQueue = CopyOnWriteArrayList<IceCandidatePayload>()
        val connectedFlag = AtomicBoolean(false)
        val failedFlag = AtomicBoolean(false)
        val receivedHealthPackets = CopyOnWriteArrayList<CallHealthPacket>()
        val receivedClips = CopyOnWriteArrayList<Triple<String, ByteArray, Int>>()

        val listener =
            object : VoiceCallEngineListener {
                override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
                    if (isIceRestart) {
                        restartOfferRef.set(sdp)
                    } else {
                        initialOfferRef.set(sdp)
                    }
                }

                override fun onLocalAnswerReady(sdp: String) = Unit

                override fun onLocalIceCandidate(candidate: IceCandidatePayload) {
                    localIceQueue.add(candidate)
                }

                override fun onConnectionStateChanged(
                    connected: Boolean,
                    disconnected: Boolean,
                    failed: Boolean,
                ) {
                    if (connected) connectedFlag.set(true)
                    if (failed) failedFlag.set(true)
                }

                override fun onRemoteHealthPacket(packet: CallHealthPacket) {
                    receivedHealthPackets.add(packet)
                }

                override fun onRemoteInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) {
                    receivedClips.add(Triple(clipId, bytes, durationMs))
                }

                override fun onPreEncoderPcm(
                    bytes: ByteArray,
                    sampleRateHz: Int,
                    channels: Int,
                ) = Unit
            }

        try {
            // 1. Start outgoing WebRTC offer on real arm64-v8a engine
            engine.startOutgoingCall(turn.iceServers, listener)
            withTimeout(15_000L) {
                while (initialOfferRef.get() == null) delay(50L)
            }
            val offerSdp = requireNotNull(initialOfferRef.get())
            assertTrue(
                "Offer SDP must contain valid RFC 4572 DTLS fingerprint",
                SdpAudioPolicy.hasValidDtlsFingerprint(offerSdp),
            )
            assertTrue("Offer SDP must negotiate Opus FEC", offerSdp.contains("useinbandfec=1"))
            assertTrue("Offer SDP must negotiate ptime=20", offerSdp.contains("a=ptime:20"))
            val localOfferFp = SdpAudioPolicy.extractDtlsFingerprints(offerSdp).first().value

            val offerSentAtMs = System.currentTimeMillis()
            val offerSignal =
                CallSignalPayload(
                    callId = config.callId,
                    type = CallSignalType.OFFER,
                    sentAtMs = offerSentAtMs,
                    sdp = offerSdp,
                    preRingWarm = true,
                )
            assertTrue(offerSignal.requiresCallUrgency)
            assertFalse(offerSignal.isSilentOnWire)
            chat.enqueueCallSignal(iosId, offerSignal)
            chat.synchronize()
            log(
                "Scenario 5: Sent E2EE OFFER (callId=${config.callId}, urgency=call, fp=${localOfferFp.take(23)})"
            )

            val seenIncomingSignalIds = mutableSetOf<UUID>()
            var sentIceCount = 0
            var receivedRemoteIceCount = 0
            var initialAnswerId: UUID? = null
            var remoteAnswerFp: String? = null

            suspend fun pumpSignalingOnce(): List<Pair<UUID, CallSignalPayload>> {
                while (sentIceCount < localIceQueue.size) {
                    val cand = localIceQueue[sentIceCount++]
                    chat.enqueueCallSignal(
                        iosId,
                        CallSignalPayload(
                            callId = config.callId,
                            type = CallSignalType.ICE,
                            sentAtMs = System.currentTimeMillis(),
                            ice = cand,
                        ),
                    )
                }
                chat.synchronize()
                val newlyArrived = mutableListOf<Pair<UUID, CallSignalPayload>>()
                vault.transaction {
                    for (idStr in vault.ids("incoming")) {
                        val msgUuid = runCatching { UUID.fromString(idStr) }.getOrNull() ?: continue
                        if (msgUuid in seenIncomingSignalIds) continue
                        val stored =
                            vault.get("incoming", idStr)?.let(StoredChat::parse) ?: continue
                        val sig = stored.features.callSignal ?: continue
                        if (sig.callId != config.callId) continue
                        seenIncomingSignalIds.add(msgUuid)
                        newlyArrived.add(msgUuid to sig)
                    }
                }
                return newlyArrived
            }

            // 2. Wait for iPhone SE ANSWER + trickled ICE + live DTLS-SRTP CONNECTED + DataChannels
            withTimeout(45_000L) {
                while (
                    !connectedFlag.get() || !engine.isClipsChannelOpen || initialAnswerId == null
                ) {
                    check(!failedFlag.get()) { "Pixel 6 WebRTC ICE/DTLS entered FAILED state" }
                    for ((msgId, sig) in pumpSignalingOnce()) {
                        when (sig.type) {
                            CallSignalType.ANSWER -> {
                                if (initialAnswerId == null && sig.sdp != null) {
                                    initialAnswerId = msgId
                                    remoteAnswerFp =
                                        SdpAudioPolicy.extractDtlsFingerprints(sig.sdp!!)
                                            .firstOrNull()
                                            ?.value
                                    engine.applyRemoteAnswer(sig.sdp!!)
                                    log(
                                        "Scenario 5: Applied remote ANSWER from iPhone SE (fp=${remoteAnswerFp?.take(23)})"
                                    )
                                }
                            }
                            CallSignalType.ICE -> {
                                sig.ice?.let {
                                    engine.addRemoteIceCandidate(it)
                                    receivedRemoteIceCount++
                                }
                            }
                            else -> Unit
                        }
                    }
                    delay(200L)
                }
            }
            log(
                "Scenario 5: LIVE DTLS-SRTP CONNECTED + DataChannels OPEN! (sentIce=$sentIceCount, rxIce=$receivedRemoteIceCount)"
            )

            // 3. Auto-resolve active call_me ping on connect
            val resolvedCallMe =
                CallMeStore.resolveOnCallConnected(vault, iosId, System.currentTimeMillis())
            assertNotNull("Active call_me must auto-resolve on WebRTC connect", resolvedCallMe)
            assertNull(
                "CallMeStore must have zero active ping after auto-resolve",
                CallMeStore.activeForPeer(vault, iosId),
            )

            // 4. Exchange bidirectional 24-byte vipi-health binary packets over DTLS-SRTP!
            val healthOut =
                CallHealthPacket(
                    localVad = true,
                    localMuted = false,
                    btRoute = false,
                    zeroPcmFault = false,
                    seq = 101L,
                    echoSeq = 0L,
                    rxAudioPkts500ms = 25,
                    rxLossPermille = 10,
                    concealedMs500ms = 0,
                    rttMs = 12,
                    sentMonoMs = 55_555L,
                )
            var healthFromIos: CallHealthPacket? = null
            withTimeout(20_000L) {
                while (healthFromIos == null) {
                    engine.sendHealthPacket(healthOut)
                    pumpSignalingOnce().forEach { (_, sig) ->
                        if (sig.type == CallSignalType.ICE)
                            sig.ice?.let(engine::addRemoteIceCandidate)
                    }
                    healthFromIos = receivedHealthPackets.firstOrNull {
                        it.seq == 202L && it.echoSeq == 101L
                    }
                    if (healthFromIos == null) delay(250L)
                }
            }
            val verifiedHealthFromIos = requireNotNull(healthFromIos)
            assertTrue(
                "iPhone SE health packet must report btRoute=true",
                verifiedHealthFromIos.btRoute,
            )
            assertEquals(24, verifiedHealthFromIos.rxAudioPkts500ms)
            assertEquals(66_666L, verifiedHealthFromIos.sentMonoMs)
            log("Scenario 5: Bidirectional 24-byte vipi-health verified! (rx seq=202 echo=101)")

            // 5. Mid-call silent ICE_RESTART + renegotiated ANSWER + post-restart health ping
            engine.restartIce()
            withTimeout(15_000L) {
                while (restartOfferRef.get() == null) delay(50L)
            }
            val restartOfferSdp = requireNotNull(restartOfferRef.get())
            assertTrue(SdpAudioPolicy.hasValidDtlsFingerprint(restartOfferSdp))
            val iceRestartSignal =
                CallSignalPayload(
                    callId = config.callId,
                    type = CallSignalType.ICE_RESTART,
                    sentAtMs = System.currentTimeMillis(),
                    sdp = restartOfferSdp,
                )
            assertTrue("ICE_RESTART must be silent on wire", iceRestartSignal.isSilentOnWire)
            assertFalse(
                "ICE_RESTART must NOT use call urgency",
                iceRestartSignal.requiresCallUrgency,
            )
            chat.enqueueCallSignal(iosId, iceRestartSignal)
            chat.synchronize()

            var restartAnswerApplied = false
            withTimeout(30_000L) {
                while (!restartAnswerApplied) {
                    for ((msgId, sig) in pumpSignalingOnce()) {
                        if (
                            sig.type == CallSignalType.ANSWER &&
                                msgId != initialAnswerId &&
                                sig.sdp != null
                        ) {
                            engine.applyRemoteAnswer(sig.sdp!!)
                            restartAnswerApplied = true
                            log(
                                "Scenario 5: Applied renegotiated ICE_RESTART ANSWER from iPhone SE"
                            )
                        } else if (sig.type == CallSignalType.ICE) {
                            sig.ice?.let(engine::addRemoteIceCandidate)
                        }
                    }
                    if (!restartAnswerApplied) delay(200L)
                }
            }

            // Confirm post-restart DTLS-SRTP DataChannel health packet seq=303 -> echo=303
            val postRestartHealth =
                CallHealthPacket(
                    localVad = false,
                    localMuted = false,
                    btRoute = false,
                    zeroPcmFault = false,
                    seq = 303L,
                    echoSeq = 202L,
                    rxAudioPkts500ms = 25,
                    rxLossPermille = 0,
                    concealedMs500ms = 0,
                    rttMs = 10,
                    sentMonoMs = 77_777L,
                )
            var postRestartEcho: CallHealthPacket? = null
            withTimeout(20_000L) {
                while (postRestartEcho == null) {
                    engine.sendHealthPacket(postRestartHealth)
                    pumpSignalingOnce().forEach { (_, sig) ->
                        if (sig.type == CallSignalType.ICE)
                            sig.ice?.let(engine::addRemoteIceCandidate)
                    }
                    postRestartEcho = receivedHealthPackets.firstOrNull {
                        it.seq == 304L && it.echoSeq == 303L
                    }
                    if (postRestartEcho == null) delay(250L)
                }
            }
            log("Scenario 5: Post-ICE-restart DTLS-SRTP health echo verified (seq=304 echo=303)")

            // 6. Exchange real vipi-clips DataChannel payloads phone-to-phone over DTLS-SRTP!
            val clipABytes = ByteArray(256) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
            val clipASha = sha256Hex(clipABytes)
            assertTrue(
                "Pixel 6 must send vipi-clips packet over live DTLS-SRTP DataChannel",
                engine.sendInstantClip(config.clipIdA, clipABytes, 1_400, "audio/mp4"),
            )

            var clipFromIos: Triple<String, ByteArray, Int>? = null
            withTimeout(20_000L) {
                while (clipFromIos == null) {
                    clipFromIos = receivedClips.firstOrNull { it.first == config.clipIdB }
                    if (clipFromIos == null) delay(150L)
                }
            }
            val expectedClipBBytes = ByteArray(192) { idx -> ((idx * 19 + 3) and 0xFF).toByte() }
            val expectedClipBSha = sha256Hex(expectedClipBBytes)
            val verifiedClipFromIos = requireNotNull(clipFromIos)
            val actualClipBSha = sha256Hex(verifiedClipFromIos.second)
            assertEquals(
                "iPhone SE vipi-clips payload SHA-256 must match byte-for-byte",
                expectedClipBSha,
                actualClipBSha,
            )
            assertEquals(1_200, verifiedClipFromIos.third)
            log(
                "Scenario 5: Bidirectional vipi-clips DataChannel verified! (clipA=$clipASha, clipB=$actualClipBSha)"
            )

            // 7. Clean E2EE hangup
            chat.enqueueCallSignal(
                iosId,
                CallSignalPayload(
                    callId = config.callId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = System.currentTimeMillis(),
                    reason = CallEndReason.COMPLETED,
                ),
            )
            chat.synchronize()
            log("Scenario 5 PASSED: Clean E2EE hangup sent & WebRTC closed")

            return JSONObject()
                .put("call_id", config.callId)
                .put("turn_ttl_seconds", turn.ttlSeconds)
                .put("turn_server_count", turn.iceServers.size)
                .put("local_dtls_fingerprint", localOfferFp)
                .put("remote_dtls_fingerprint", remoteAnswerFp ?: "")
                .put("sent_ice_candidates", sentIceCount)
                .put("received_ice_candidates", receivedRemoteIceCount)
                .put("webrtc_connected", connectedFlag.get())
                .put("call_me_auto_resolved", true)
                .put("health_tx_seq", 101)
                .put("health_rx_seq", verifiedHealthFromIos.seq)
                .put("health_rx_echo_seq", verifiedHealthFromIos.echoSeq)
                .put("ice_restart_renegotiated", restartAnswerApplied)
                .put("post_restart_health_echo_seq", postRestartEcho!!.echoSeq)
                .put("clip_a_sha256", clipASha)
                .put("clip_b_sha256", actualClipBSha)
                .put("hangup_sent", true)
        } finally {
            engine.close()
        }
    }

    private suspend fun waitForCapabilities(
        transport: ServiceClient,
        me: UUID,
        device: co.fallsoft.vipi.transport.DeviceCredential,
    ) {
        withTimeout(15_000L) {
            while (
                transport
                    .request("GET", "/v1/media/capability/$me", device = device)
                    .optString("device_id") != device.id.toString()
            ) {
                delay(200L)
            }
        }
        withTimeout(15_000L) {
            while (
                !transport.request("GET", "/v1/people/$me/chat-features", device = device).let {
                    it.optInt("version") == 1 && it.optString("device_id") == device.id.toString()
                }
            ) {
                delay(200L)
            }
        }
    }

    private suspend fun waitForPeerReady(
        chat: ChatSession,
        transport: ServiceClient,
        device: co.fallsoft.vipi.transport.DeviceCredential,
        peerUsername: String,
    ): co.fallsoft.vipi.chat.ChatProfile =
        withTimeout(90_000L) {
            var found: co.fallsoft.vipi.chat.ChatProfile? = null
            while (found == null) {
                found = runCatching { chat.find(peerUsername) }.getOrNull()
                if (found == null) delay(2_500L)
            }
            val peer = found
            while (true) {
                val mediaReady = runCatching {
                    val m =
                        transport.request("GET", "/v1/media/capability/${peer.id}", device = device)
                    m.optInt("version") == 1 && !m.isNull("device_id")
                }
                    .getOrDefault(false)
                val chatFeaturesReady = runCatching {
                    val cf =
                        transport.request(
                            "GET",
                            "/v1/people/${peer.id}/chat-features",
                            device = device,
                        )
                    cf.optInt("version") == 1 && !cf.isNull("device_id")
                }
                    .getOrDefault(false)
                if (mediaReady && chatFeaturesReady) break
                delay(1_500L)
            }
            peer
        }

    private fun loadConfig(args: Bundle, base: Context): E2EConfig {
        val rawJson =
            args
                .getString("configBase64")
                ?.takeIf { it.isNotBlank() }
                ?.let {
                    String(Base64.decode(it, Base64.DEFAULT), Charsets.UTF_8)
                } ?: File(base.filesDir, "cross-platform-e2e-config.json").readText(Charsets.UTF_8)
        val obj = JSONObject(rawJson)
        val androidObj = obj.getJSONObject("android")
        val iosObj = obj.getJSONObject("ios")
        val ids = obj.getJSONObject("ids")
        val pronObj = obj.getJSONObject("pronunciation")
        val coreWordsArr = pronObj.getJSONArray("core_words")
        val coreWords = (0 until coreWordsArr.length()).map { coreWordsArr.getString(it) }
        val pronConfig =
            PronunciationE2EConfig(
                cdnPort = pronObj.getInt("cdn_port"),
                cdnEndpointAndroid = pronObj.getString("cdn_endpoint_android"),
                language = pronObj.getString("language"),
                phrase = pronObj.getString("phrase"),
                coreWords = coreWords,
                longTailWord = pronObj.getString("long_tail_word"),
                absentProbeWord = pronObj.getString("absent_probe_word"),
                bucketCount = pronObj.getInt("bucket_count"),
                longTailBucketHex = pronObj.getString("long_tail_bucket_hex"),
                corePackSha256 = pronObj.getString("core_pack_sha256"),
                bloomSha256 = pronObj.getString("bloom_sha256"),
                bloomBitCount = pronObj.getInt("bloom_bit_count"),
                bucketSha256 = pronObj.getString("bucket_sha256"),
            )
        return E2EConfig(
            runId = obj.getString("run_id"),
            endpoint = obj.getString("endpoint_android"),
            trustRootPublicKey = obj.getString("trust_root_public_key"),
            androidSubject = androidObj.getString("subject"),
            androidUsername = androidObj.getString("username"),
            androidDisplayName = androidObj.getString("display_name"),
            androidAccessToken = androidObj.getString("access_token"),
            iosUsername = iosObj.getString("username"),
            splitId = ids.getString("split_id"),
            tripId = ids.getString("trip_id"),
            checklistId = ids.getString("checklist_id"),
            callMeId = ids.getString("call_me_id"),
            groupChecklistId = ids.getString("group_checklist_id"),
            callId = ids.getString("call_id"),
            clipIdA = ids.getString("clip_id_a"),
            clipIdB = ids.getString("clip_id_b"),
            pronunciation = pronConfig,
        )
    }

    internal fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    internal fun log(message: String) {
        Log.i(tag, message)
    }
}
