package co.fallsoft.vipi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.shouldDisplayInAppBanner
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.compatibleOutboundRails
import co.fallsoft.vipi.chat.isSwipeStartExcluded
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupInviteLinkJoinResult
import co.fallsoft.vipi.groups.GroupJoinRequest
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupPendingInvitation
import co.fallsoft.vipi.groups.GroupPushLevel
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.SwipeExclusionRegistry
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.CiphertextTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic JVM regression tests for RC2-B Android fixes covering real transport, storage,
 * signaling, Groups v2 notification filtering, invite-link pending approval, notices integrity,
 * swipe exclusion, in-app banner suppression, and currency-compatible payment rails.
 */
class Rc2AndroidRegressionUnitTest {

    @Test
    fun p0_1_fcmFastPathTimeoutPayloadValidationAndTokenAwareRegistrationFingerprint() {
        assertEquals(18_000L, VipiMessagingService.FAST_PATH_TIMEOUT_MS)
        assertTrue(VipiMessagingService.shouldHandlePushData(mapOf("kind" to "inbox_changed")))
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "call")
            )
        )
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "call_cancel")
            )
        )
        assertFalse(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "unknown")
            )
        )
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "extra" to "future_meta")
            )
        )

        val device = UUID.randomUUID()
        val fpA = PushDelivery.registrationFingerprint("user-1", device, "fcm-token-a")
        val fpB = PushDelivery.registrationFingerprint("user-1", device, "fcm-token-b")
        val fpOtherDevice =
            PushDelivery.registrationFingerprint("user-1", UUID.randomUUID(), "fcm-token-a")
        assertEquals(64, fpA.length)
        assertNotEquals("Rotated FCM token must invalidate cached registration digest", fpA, fpB)
        assertNotEquals(
            "New device ID must invalidate cached registration digest",
            fpA,
            fpOtherDevice,
        )
    }

    @Test
    fun p0_2_groupsV2NotificationSupportEnforcesTiersMentionsRepliesSilenceAndDismissal() {
        val selfId = UUID.randomUUID()
        val alice = UUID.randomUUID()
        val blocked = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(selfId)
        val store = GroupsStore(vault)

        fun member(id: UUID, name: String, username: String, role: GroupRole = GroupRole.MEMBER) =
            GroupMember(id, name, username, role, joinedEpoch = 1, device = UUID.randomUUID())

        val baseGroup =
            GroupSnapshot(
                id = groupId,
                title = "Spanish Club",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        member(selfId, "Me", "learner_me", GroupRole.OWNER),
                        member(alice, "Alice", "alice_es"),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
                pushLevel = GroupPushLevel.ALL,
            )
        store.save(baseGroup)

        val msg1 =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Hola a todos",
                createdAt = 1_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        store.saveMessage(msg1)

        // 1. ALL tier alerts on normal unread message and tracks dismissal.
        val first =
            GroupNotificationSupport.latestAlertableUnread(
                store = store,
                group = baseGroup,
                account = selfId,
                selfUsername = "learner_me",
                blockedPeers = setOf(blocked),
            )
        assertNotNull(first)
        assertEquals(msg1.id, first!!.message.id)
        assertTrue(first.pending)

        GroupNotificationSupport.markPosted(store, mapOf(groupId to msg1.renderID))
        val afterPost =
            GroupNotificationSupport.latestAlertableUnread(
                store = store,
                group = baseGroup,
                account = selfId,
                selfUsername = "learner_me",
                blockedPeers = setOf(blocked),
            )
        assertNotNull(afterPost)
        assertFalse("Duplicate wake must respect posted dismissal", afterPost!!.pending)

        // 2. MENTIONS tier suppresses non-mention and false-prefix @learner_me2, alerts
        // @learner_me.
        val mentionsGroup = baseGroup.copy(pushLevel = GroupPushLevel.MENTIONS)
        val prefixFake =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Hey @learner_me2 check this",
                createdAt = 2_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        store.saveMessage(prefixFake)
        assertNull(
            "Prefix-collision username must not trigger mention alert",
            GroupNotificationSupport.latestAlertableUnread(
                store,
                mentionsGroup,
                selfId,
                "learner_me",
                setOf(blocked),
            ),
        )

        val realMention =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Hola @LEARNER_ME, ¿listo?",
                createdAt = 3_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        store.saveMessage(realMention)
        val mentionAlert =
            GroupNotificationSupport.latestAlertableUnread(
                store,
                mentionsGroup,
                selfId,
                "learner_me",
                setOf(blocked),
            )
        assertNotNull(mentionAlert)
        assertEquals(realMention.id, mentionAlert!!.message.id)
        assertTrue(mentionAlert.pending)

        // 3. Direct reply to self also alerts in MENTIONS tier.
        val replyMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Sí, perfecto",
                createdAt = 4_000L,
                delivery = GroupDelivery.RECEIVED,
                features =
                    ChatFeatures(reply = MessageQuote(UUID.randomUUID(), selfId, "text", "hi")),
            )
        store.saveMessage(replyMsg)
        val replyAlert =
            GroupNotificationSupport.latestAlertableUnread(
                store,
                mentionsGroup,
                selfId,
                "learner_me",
                setOf(blocked),
            )
        assertEquals(replyMsg.id, replyAlert?.message?.id)

        // 4. MUTED tier and silent/blocked/withheld messages never alert.
        assertNull(
            GroupNotificationSupport.latestAlertableUnread(
                store,
                baseGroup.copy(pushLevel = GroupPushLevel.MUTED),
                selfId,
                "learner_me",
                setOf(blocked),
            )
        )
        val silentMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Quiet note @learner_me",
                createdAt = 5_000L,
                delivery = GroupDelivery.RECEIVED,
                silent = true,
            )
        store.saveMessage(silentMsg)
        assertEquals(
            "Silent message must be skipped in favor of earlier alertable message",
            replyMsg.id,
            GroupNotificationSupport.latestAlertableUnread(
                    store,
                    mentionsGroup,
                    selfId,
                    "learner_me",
                    setOf(blocked),
                )
                ?.message
                ?.id,
        )

        // 5. Reading all messages clears unread & posted-group-notification marker.
        assertTrue(
            store.markMessagesRead(
                groupId,
                setOf(msg1.id, prefixFake.id, realMention.id, replyMsg.id, silentMsg.id),
                selfId,
            )
        )
        assertNull(
            GroupNotificationSupport.latestAlertableUnread(
                store,
                baseGroup,
                selfId,
                "learner_me",
                setOf(blocked),
            )
        )
    }

    @Test
    fun p1_4_ciphertextTransportUploadDirectReconnectsOnDroppedSocket() {
        val blobId = UUID.randomUUID()
        val tempFile = Files.createTempFile("rc2-upload-", ".ciphertext").toFile()
        val payload = ByteArray(4096) { (it % 251).toByte() }
        tempFile.writeBytes(payload)
        val sha256 =
            MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") {
                "%02x".format(it)
            }
        val part =
            co.fallsoft.vipi.media.MediaPart(
                blobId = blobId,
                role = "original",
                ciphertextBytes = payload.size.toLong(),
                plaintextBytes = payload.size.toLong() - 28L,
                ciphertextSHA256 = sha256,
            )
        val attempts = AtomicInteger(0)
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val worker = Thread {
            while (!server.isClosed && attempts.get() < 2) {
                val socket =
                    try {
                        server.accept()
                    } catch (_: Exception) {
                        break
                    }
                val n = attempts.incrementAndGet()
                if (n == 1) {
                    // Drop the first socket abruptly to simulate a stale pooled connection.
                    socket.close()
                } else {
                    socket.use { s ->
                        val input = s.getInputStream()
                        val headerBuf = StringBuilder()
                        var prev = -1
                        while (true) {
                            val b = input.read()
                            if (b < 0) break
                            headerBuf.append(b.toChar())
                            if (headerBuf.endsWith("\r\n\r\n")) break
                            prev = b
                        }
                        val contentLen =
                            Regex("(?i)Content-Length:\\s*(\\d+)")
                                .find(headerBuf)
                                ?.groupValues
                                ?.get(1)
                                ?.toInt() ?: 0
                        val body = ByteArray(contentLen)
                        var read = 0
                        while (read < contentLen) {
                            val r = input.read(body, read, contentLen - read)
                            if (r < 0) break
                            read += r
                        }
                        val resp =
                            "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
                        s.getOutputStream().write(resp.toByteArray(Charsets.US_ASCII))
                        s.getOutputStream().flush()
                    }
                }
            }
        }
        worker.isDaemon = true
        worker.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.localPort}"
            val transport = CiphertextTransport(baseUrl) { "tok" }
            runBlocking {
                transport.uploadDirect(
                    part = part,
                    source = tempFile,
                    rawUrl = "$baseUrl/v1/media/$blobId/ciphertext?sig=test",
                )
            }
            assertEquals("uploadDirect must reconnect once on dropped socket", 2, attempts.get())
        } finally {
            server.close()
            tempFile.delete()
        }
    }

    @Test
    fun p1_5_joinInviteLinkV2ReturnsPendingApprovalAndPrunesStaleInvitations() {
        val groupId = UUID.randomUUID()
        val requestId = UUID.randomUUID()
        val admittedUser = UUID.randomUUID()
        val stillPendingUser = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")

        val transport =
            object : ChatTransport {
                var lastPath: String? = null

                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    lastPath = "$method $path"
                    return JSONObject()
                        .put("status", "pending_approval")
                        .put("group_id", groupId.toString())
                        .put("request_id", requestId.toString())
                }
            }
        val api = GroupsAPI(transport, device)
        val result = runBlocking { api.joinInviteLinkV2("claim-token-123", requestId) }
        assertEquals("POST /v1/groups/invite-links/join", transport.lastPath)
        assertTrue(result is GroupInviteLinkJoinResult.PendingApproval)
        val pending = result as GroupInviteLinkJoinResult.PendingApproval
        assertEquals(groupId, pending.groupId)
        assertEquals(requestId, pending.requestId)

        // Verify GroupsStore.save prunes already-admitted members from invitations & joinRequests.
        val vault = TestVaultStore(ownerId)
        val store = GroupsStore(vault)
        val snapshotWithStale =
            GroupSnapshot(
                id = groupId,
                title = "Book Club",
                epoch = 2,
                state = "active",
                members =
                    listOf(
                        GroupMember(
                            ownerId,
                            "Owner",
                            "owner",
                            GroupRole.OWNER,
                            1,
                            UUID.randomUUID(),
                        ),
                        GroupMember(
                            admittedUser,
                            "Admitted",
                            "admitted",
                            GroupRole.MEMBER,
                            2,
                            UUID.randomUUID(),
                        ),
                    ),
                invitations =
                    listOf(
                        GroupPendingInvitation(
                            UUID.randomUUID(),
                            admittedUser,
                            ownerId,
                            "2027-01-01T00:00:00Z",
                            "pending",
                        ),
                        GroupPendingInvitation(
                            UUID.randomUUID(),
                            stillPendingUser,
                            ownerId,
                            "2027-01-01T00:00:00Z",
                            "pending",
                        ),
                    ),
                joinRequests =
                    listOf(
                        GroupJoinRequest(
                            UUID.randomUUID(),
                            admittedUser,
                            1_000L,
                            "2027-01-01T00:00:00Z",
                            "join_requested",
                        )
                    ),
                protocolVersion = 2,
            )
        store.save(snapshotWithStale)
        val saved = store.snapshots().single { it.id == groupId }
        assertEquals(
            "Admitted member must be pruned from pending invitations",
            listOf(stillPendingUser),
            saved.invitations.map { it.user },
        )
        assertTrue(
            "Admitted member must be pruned from joinRequests",
            saved.joinRequests.isEmpty(),
        )
    }

    @Test
    fun p1_6_androidNoticesIncludeOnnxRuntimePiperAndOpusMtWithZeroEspeakAssets() {
        val candidates =
            listOf(
                File("src/main/assets"),
                File("app/src/main/assets"),
                File("android/app/src/main/assets"),
            )
        val assetsRoot = candidates.first { it.isDirectory }
        val upstreamFile = File(assetsRoot, "legal/upstream/index.json")
        val upstream = JSONObject(upstreamFile.readText(Charsets.UTF_8)).getJSONArray("licenses")
        val byCoord = mutableMapOf<String, JSONObject>()
        for (i in 0 until upstream.length()) {
            val row = upstream.getJSONObject(i)
            val coord = row.getString("coordinate")
            byCoord[coord] = row
            val assetFile = File(assetsRoot, row.getString("asset"))
            assertTrue("Missing upstream asset ${row.getString("asset")}", assetFile.isFile)
            val bytes = assetFile.readBytes()
            assertEquals("Byte count mismatch for $coord", row.getInt("bytes"), bytes.size)
            val sha =
                MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                    "%02x".format(it)
                }
            assertEquals("SHA-256 mismatch for $coord", row.getString("sha256"), sha)
            assertFalse(
                "Zero eSpeak NG notices permitted in upstream assets ($coord)",
                coord.contains("espeak", ignoreCase = true) ||
                    bytes.toString(Charsets.UTF_8).contains("espeak", ignoreCase = true),
            )
        }
        assertTrue("com.microsoft.onnxruntime:onnxruntime-android:1.24.3:MIT" in byCoord)
        assertTrue("rhasspy:piper-neural-voices:MIT" in byCoord)
        assertTrue("helsinki-nlp:opus-mt-tatoeba-mt:CC-BY-4.0" in byCoord)

        val thirdParty =
            JSONObject(File(assetsRoot, "legal/third-party/index.json").readText(Charsets.UTF_8))
                .getJSONArray("packages")
        for (i in 0 until thirdParty.length()) {
            val coord = thirdParty.getJSONObject(i).getString("coordinate")
            assertFalse(
                "Zero eSpeak NG dependency permitted",
                coord.contains("espeak", ignoreCase = true),
            )
        }
    }

    @Test
    fun p2_7_and_p0_3_voiceCallControllerPopulatesDtlsSasAndHandlesNotificationActions() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        vault.transaction {
            co.fallsoft.vipi.chat.MessageRequests.markAcceptedInTransaction(vault, peer)
        }
        val offerSdp =
            "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n" +
                "a=ice-ufrag:vipi42\r\na=ice-pwd:vipiSecretIcePassword123456\r\n" +
                "a=fingerprint:sha-256 A1:B2:C3:D4:" +
                (4 until 32).joinToString(":") { "%02X".format(it) } +
                "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"
        val answerSdp =
            "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n" +
                "a=ice-ufrag:vipi42\r\na=ice-pwd:vipiSecretIcePassword123456\r\n" +
                "a=fingerprint:sha-256 DE:AD:BE:EF:" +
                (4 until 32).joinToString(":") { "%02X".format(it) } +
                "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"

        var clearedNotifications = 0
        val sentSignals = mutableListOf<CallSignalPayload>()
        val engine =
            object : VoiceCallMediaEngine {
                override var isMicEnabled = false
                override val isRemotePlayoutMuted = false
                override val isRedEnabled = false
                override val isClipsChannelOpen = false

                override fun startOutgoingCall(
                    iceServers: List<IceServerConfig>,
                    listener: VoiceCallEngineListener,
                ) {
                    listener.onLocalOfferReady(offerSdp, isIceRestart = false)
                }

                override fun prepareIncomingOffer(
                    remoteOfferSdp: String,
                    iceServers: List<IceServerConfig>,
                    listener: VoiceCallEngineListener,
                ) = Unit

                override fun answerIncomingCall() {
                    isMicEnabled = true
                }

                override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

                override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) =
                    Unit

                override fun addRemoteIceCandidate(candidate: IceCandidatePayload) = Unit

                override fun setMicrophoneMuted(muted: Boolean) {
                    isMicEnabled = !muted
                }

                override fun setRemotePlayoutMuted(muted: Boolean) = Unit

                override fun setRedEnabled(enabled: Boolean) = Unit

                override fun restartIce() = Unit

                override fun sendHealthPacket(packet: CallHealthPacket) = true

                override fun sendInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) = false

                override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) = Unit

                override fun close() = Unit
            }
        val audio =
            object : CallAudioController {
                override val routeState = CallAudioRouteState()
                override val pcmSnapshot = PcmFrameSnapshot(true, false, false)

                override fun activateForCall(
                    onRouteChanged: (CallAudioRouteState) -> Unit,
                    onAudioFocusLost: (Boolean) -> Unit,
                    onAudioFocusGained: () -> Unit,
                ) = Unit

                override fun startNetworkMonitor(onNetworkTransition: () -> Unit) = Unit

                override fun setSpeakerEnabled(enabled: Boolean) = Unit

                override fun switchToPhoneMic() = Unit

                override fun selectRoute(route: CallAudioRoute) = Unit

                override fun playEarcon(kind: CallEarconKind, haptic: Boolean) = Unit

                override fun onPreEncoderPcm(
                    bytes: ByteArray,
                    sampleRateHz: Int,
                    channels: Int,
                    muted: Boolean,
                ) = Unit

                override fun release() = Unit
            }
        val bridge =
            object : CallSignalingBridge {
                override val accountId: UUID = account
                override val vault: VaultStore = vault
                override val blockedPeers: Set<UUID> = emptySet()
                override val peersNeedingRecovery: Set<UUID> = emptySet()

                override fun peerDisplayName(peer: UUID) = "Sofía"

                override suspend fun fetchTurnCredentials() =
                    TurnCredentialsResult(emptyList(), 300, false)

                override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
                    sentSignals += signal
                }

                override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
            }
        val controller =
            VoiceCallController(
                engineFactory = { engine },
                audioFactory = { audio },
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                wallClockMs = { 10_000L },
                monoClockMs = { 10_000L },
                autoStartTimers = false,
                onClearIncomingCallNotification = { _ -> clearedNotifications++ },
            )

        // Incoming offer populates 4-byte DTLS SAS prefix; notification Decline ends & sends
        // HANGUP.
        val incomingCallId = UUID.randomUUID().toString()
        val accepted =
            controller.onIncomingSignal(
                bridge,
                peer,
                CallSignalPayload(
                    callId = incomingCallId,
                    type = CallSignalType.OFFER,
                    sentAtMs = 10_000L,
                    sdp = offerSdp,
                ),
                nowMs = 10_000L,
            )
        assertTrue(accepted)
        assertEquals("A1:B2:C3:D4", controller.activeCall?.dtlsFingerprintPrefix)
        assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)

        controller.declineIncomingCallIfMatching(incomingCallId)
        assertTrue(clearedNotifications > 0)
        assertTrue(
            sentSignals.any {
                it.callId == incomingCallId &&
                    it.type == CallSignalType.HANGUP &&
                    it.reason == CallEndReason.DECLINED
            }
        )
        assertEquals(CallSessionState.ENDED, controller.activeCall?.sessionState)
        controller.dismissEndedCall()

        // Notification Answer transitions incoming ringing call straight to CONNECTING & updates
        // SAS on ANSWER.
        val callId2 = UUID.randomUUID().toString()
        assertTrue(
            controller.onIncomingSignal(
                bridge,
                peer,
                CallSignalPayload(
                    callId = callId2,
                    type = CallSignalType.OFFER,
                    sentAtMs = 10_000L,
                    sdp = offerSdp,
                ),
                nowMs = 10_000L,
            )
        )
        controller.answerIncomingCallIfMatching(callId2)
        assertEquals(CallSessionState.CONNECTING, controller.activeCall?.sessionState)
        assertTrue(
            controller.onIncomingSignal(
                bridge,
                peer,
                CallSignalPayload(
                    callId = callId2,
                    type = CallSignalType.ANSWER,
                    sentAtMs = 10_000L,
                    sdp = answerSdp,
                ),
                nowMs = 10_000L,
            )
        )
        assertEquals("DE:AD:BE:EF", controller.activeCall?.dtlsFingerprintPrefix)
    }

    @Test
    fun p2_8_p2_9_p2_12_inAppBannerSuppressionVoiceScrubExclusionAndCurrencyRails() {
        val peerA = UUID.randomUUID()
        val peerB = UUID.randomUUID()
        val groupA = UUID.randomUUID()
        val groupB = UUID.randomUUID()

        // P2 #8: Foreground-on-other-screen in-app banner suppression
        assertFalse(
            "Same open DM must suppress banner",
            shouldDisplayInAppBanner(
                Screen.CONVERSATION,
                peerA,
                null,
                ConversationRef.Direct(peerA),
                voiceCallActive = false,
            ),
        )
        assertTrue(
            "DM arriving while in a Group must display banner",
            shouldDisplayInAppBanner(
                Screen.GROUPS,
                null,
                groupA,
                ConversationRef.Direct(peerA),
                voiceCallActive = false,
            ),
        )
        assertTrue(
            "DM from Peer B while viewing Peer A must display banner",
            shouldDisplayInAppBanner(
                Screen.CONVERSATION,
                peerA,
                null,
                ConversationRef.Direct(peerB),
                voiceCallActive = false,
            ),
        )
        assertFalse(
            "Same open Group must suppress banner",
            shouldDisplayInAppBanner(
                Screen.GROUPS,
                null,
                groupA,
                ConversationRef.Group(groupA),
                voiceCallActive = false,
            ),
        )
        assertTrue(
            "Group B arriving while viewing Group A must display banner",
            shouldDisplayInAppBanner(
                Screen.GROUPS,
                null,
                groupA,
                ConversationRef.Group(groupB),
                voiceCallActive = false,
            ),
        )
        assertFalse(
            "Active voice call must suppress banner",
            shouldDisplayInAppBanner(
                Screen.HOME,
                null,
                null,
                ConversationRef.Direct(peerA),
                voiceCallActive = true,
            ),
        )

        // P2 #9: Voice-note waveform/track scrub exclusion prevents swipe-to-reply conflict
        val exclusions = SwipeExclusionRegistry()
        val key = Any()
        exclusions.register(key, Rect(left = 100f, top = 400f, right = 600f, bottom = 460f))
        assertTrue(
            "Touch inside voice-note scrub track must exclude parent swipe-to-reply",
            isSwipeStartExcluded(
                Offset(250f, 430f),
                edgeMarginPx = 28f,
                windowWidth = 1080f,
                exclusions,
            ),
        )
        assertFalse(
            "Touch outside voice-note scrub track must allow swipe-to-reply",
            isSwipeStartExcluded(
                Offset(250f, 520f),
                edgeMarginPx = 28f,
                windowWidth = 1080f,
                exclusions,
            ),
        )
        exclusions.unregister(key)
        assertFalse(
            isSwipeStartExcluded(
                Offset(250f, 430f),
                edgeMarginPx = 28f,
                windowWidth = 1080f,
                exclusions,
            )
        )

        // P2 #12A: Hide Venmo payment hint when non-USD currency is selected
        val venmo = PaymentRail(PaymentRailKind.VENMO, "@alice-us")
        val paypal = PaymentRail(PaymentRailKind.PAYPAL, "alice-global")
        assertEquals(
            listOf(venmo, paypal),
            compatibleOutboundRails(listOf(venmo, paypal), "USD"),
        )
        assertEquals(
            "Venmo must be hidden when EUR is selected",
            listOf(paypal),
            compatibleOutboundRails(listOf(venmo, paypal), "EUR"),
        )
        assertTrue(
            "Venmo-only handle list must be empty for JPY",
            compatibleOutboundRails(listOf(venmo), "JPY").isEmpty(),
        )
    }
}
