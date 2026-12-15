package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CallSessionHandle
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.resumeLiveCallFromClips
import co.fallsoft.vipi.chat.switchToInstantClipsMode
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecordKeyLostException
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupControlAction
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.groups.GroupTitleCrypto
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.BrowserBridgeInbound
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionBrowserBridge
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.WordMessagePlan
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round-3 Red-Team regression suite for `:app` pure-JVM production code paths. Covers
 * Findings #2, #3, #4, #5, #7, #8, #9, #10, #11, #12, #14, #15, #16, #17, and #19 without mock
 * theater.
 */
class RedTeamRound3AppUnitTest {

    private val validSdp =
        "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n" +
            "a=ice-ufrag:vipi42\r\na=ice-pwd:vipiSecretIcePassword123456\r\n" +
            "a=fingerprint:sha-256 " +
            (0 until 32).joinToString(":") { "%02X".format(it) } +
            "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"

    private class RecordingMediaEngine : VoiceCallMediaEngine {
        override var isMicEnabled: Boolean = false
        private var remoteMuted: Boolean = false
        override val isRemotePlayoutMuted: Boolean
            get() = remoteMuted

        override val isRedEnabled: Boolean = false
        override var isClipsChannelOpen: Boolean = true

        var listener: VoiceCallEngineListener? = null
        val iceRestartOffersApplied = mutableListOf<Pair<String, Boolean>>()
        var iceRestartsTriggered = 0

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            isMicEnabled = true
        }

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            isMicEnabled = false
            remoteMuted = true
        }

        override fun answerIncomingCall() {
            isMicEnabled = true
            remoteMuted = false
        }

        override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) {
            iceRestartOffersApplied += remoteOfferSdp to polite
        }

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) = Unit

        override fun setMicrophoneMuted(muted: Boolean) {
            isMicEnabled = !muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) {
            remoteMuted = muted
        }

        override fun setRedEnabled(enabled: Boolean) = Unit

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean = true

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean = isClipsChannelOpen

        override fun restartIce() {
            iceRestartsTriggered++
        }

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) = Unit

        override fun close() {
            isMicEnabled = false
            remoteMuted = true
        }
    }

    private class RecordingAudioController : CallAudioController {
        override val routeState: CallAudioRouteState =
            CallAudioRouteState(
                activeRoute = CallAudioRoute.EARPIECE,
                availableRoutes = setOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER),
            )
        override val pcmSnapshot: PcmFrameSnapshot = PcmFrameSnapshot()

        var onFocusLost: ((Boolean) -> Unit)? = null
        var onFocusGained: (() -> Unit)? = null

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (transient: Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) {
            onFocusLost = onAudioFocusLost
            onFocusGained = onAudioFocusGained
        }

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

    private fun testBridge(
        selfId: UUID,
        vault: VaultStore,
        sentSignals: MutableList<Pair<UUID, CallSignalPayload>>,
    ): CallSignalingBridge =
        object : CallSignalingBridge {
            override val accountId: UUID = selfId
            override val vault: VaultStore = vault
            override val blockedPeers: Set<UUID> = emptySet()
            override val peersNeedingRecovery: Set<UUID> = emptySet()
            override val isUsable: Boolean = true
            override val sessionHandle: CallSessionHandle? = null

            override fun peerDisplayName(peer: UUID): String = "Peer"

            override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
                TurnCredentialsResult(emptyList(), 3600, false)

            override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
                sentSignals += peer to signal
            }

            override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
        }

    // --- Finding #2 + #5 + #6 + #7 + #16 ---
    @Test
    fun preAnswerInstantClipRejectedAndPoliteGlareResumeLiveAudioFocusAndEndedGuards() =
        runBlocking {
            val lowId = UUID.fromString("00000000-0000-4000-8000-000000000001")
            val highId = UUID.fromString("ffffffff-ffff-4fff-8fff-ffffffffffff")
            val lowVault =
                TestVaultStore(lowId).also { v ->
                    v.transaction { MessageRequests.markAcceptedInTransaction(v, highId) }
                }
            val highVault =
                TestVaultStore(highId).also { v ->
                    v.transaction { MessageRequests.markAcceptedInTransaction(v, lowId) }
                }
            val sentSignals = mutableListOf<Pair<UUID, CallSignalPayload>>()
            val fgsTransitions = mutableListOf<Boolean>()
            var engine: RecordingMediaEngine? = null
            var audio: RecordingAudioController? = null
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val wall = AtomicLong(1_700_000_000_000L)
            val mono = AtomicLong(10_000L)
            val controller =
                VoiceCallController(
                    engineFactory = { RecordingMediaEngine().also { engine = it } },
                    audioFactory = { RecordingAudioController().also { audio = it } },
                    scope = scope,
                    wallClockMs = wall::get,
                    monoClockMs = mono::get,
                    autoStartTimers = false,
                    onCallForegroundServiceChanged = { active -> fgsTransitions += active },
                )
            val bridge = testBridge(lowId, lowVault, sentSignals)
            val callId = UUID.randomUUID().toString()
            val fakeClipPayload = Base64.getEncoder().encodeToString(ByteArray(32) { 7 })

            // 1. Incoming offer enters INCOMING_RINGING.
            assertTrue(
                controller.onIncomingSignal(
                    bridge = bridge,
                    peer = highId,
                    signal =
                        CallSignalPayload(
                            callId = callId,
                            type = CallSignalType.OFFER,
                            sdp = validSdp,
                            sentAtMs = wall.get(),
                        ),
                    nowMs = wall.get(),
                )
            )
            assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)

            // Finding #2: Pre-answer INSTANT_CLIP via signaling AND via DataChannel callback MUST
            // be
            // strictly rejected during INCOMING_RINGING!
            assertFalse(
                controller.onIncomingSignal(
                    bridge = bridge,
                    peer = highId,
                    signal =
                        CallSignalPayload(
                            callId = callId,
                            type = CallSignalType.INSTANT_CLIP,
                            clipId = "unsolicited-pre-answer",
                            clipBase64 = fakeClipPayload,
                            clipDurationMs = 1500,
                            clipMime = "audio/mp4",
                            sentAtMs = wall.get(),
                        ),
                    nowMs = wall.get(),
                )
            )
            engine!!
                .listener!!
                .onRemoteInstantClip(
                    "dc-unsolicited",
                    ByteArray(32) { 9 },
                    1500,
                    "audio/mp4",
                )
            assertTrue(
                "Pre-answer INSTANT_CLIP must NEVER be accepted while INCOMING_RINGING",
                controller.activeCall!!.instantClips.isEmpty(),
            )
            // Finding #6: Outbound ICE candidate emitted during INCOMING_RINGING must be dropped.
            engine!!.listener!!.onLocalIceCandidate(IceCandidatePayload("0", 0, "candidate:1"))
            assertTrue(
                "Zero outbound ICE signals may be sent during INCOMING_RINGING",
                sentSignals.none { it.second.type == CallSignalType.ICE },
            )

            // 2. Answer call -> FGS starts (Finding #7), engine connects.
            controller.answerIncomingCall()
            assertTrue("FGS must be active after answering call", fgsTransitions.last())
            engine!!
                .listener!!
                .onConnectionStateChanged(
                    connected = true,
                    disconnected = false,
                    failed = false,
                )
            assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)

            // Finding #7: Audio focus loss mutes mic & playout; regain restores mic & playout.
            audio!!.onFocusLost!!.invoke(true)
            assertFalse("Mic must mute on audio focus loss", engine!!.isMicEnabled)
            assertTrue(
                "Remote playout must mute on audio focus loss",
                engine!!.isRemotePlayoutMuted,
            )
            audio!!.onFocusGained!!.invoke()
            assertTrue(
                "Mic must restore on focus regain when user not muted",
                engine!!.isMicEnabled,
            )
            assertFalse(
                "Remote playout must restore on focus regain",
                engine!!.isRemotePlayoutMuted,
            )

            // When user explicitly muted before focus loss, focus regain MUST keep mic muted!
            controller.toggleMute()
            assertTrue(controller.activeCall!!.muted)
            audio!!.onFocusLost!!.invoke(true)
            audio!!.onFocusGained!!.invoke()
            assertFalse("Focus regain must respect explicit user mute", engine!!.isMicEnabled)
            controller.toggleMute()
            assertTrue(engine!!.isMicEnabled)

            // Finding #5: Switch to INSTANT_CLIPS, verify ICE_RESTART is allowed in INSTANT_CLIPS
            // and
            // passes polite = true because lowId < highId!
            controller.switchToInstantClipsMode()
            assertEquals(CallSessionState.INSTANT_CLIPS, controller.activeCall?.sessionState)
            assertTrue(
                controller.onIncomingSignal(
                    bridge = bridge,
                    peer = highId,
                    signal =
                        CallSignalPayload(
                            callId = callId,
                            type = CallSignalType.ICE_RESTART,
                            sdp = validSdp,
                            sentAtMs = wall.get(),
                        ),
                    nowMs = wall.get(),
                )
            )
            assertEquals(1, engine!!.iceRestartOffersApplied.size)
            assertTrue(
                "Lower account UUID must act as polite peer in RFC 8829 glare tiebreak",
                engine!!.iceRestartOffersApplied.single().second,
            )

            // Finding #5: resumeLiveCallFromClips sends RESUME_LIVE to peer and restores CONNECTED.
            engine!!.isClipsChannelOpen = false
            controller.resumeLiveCallFromClips()
            assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
            assertTrue(
                "resumeLiveCallFromClips must send RESUME_LIVE signal to peer",
                sentSignals.any { it.second.type == CallSignalType.RESUME_LIVE },
            )
            assertEquals(
                "resumeLiveCallFromClips must trigger restartIce when clips DC not open",
                1,
                engine!!.iceRestartsTriggered,
            )

            // Finding #5: Incoming RESUME_LIVE while in INSTANT_CLIPS transitions back to
            // CONNECTED!
            controller.switchToInstantClipsMode()
            assertEquals(CallSessionState.INSTANT_CLIPS, controller.activeCall?.sessionState)
            assertTrue(
                controller.onIncomingSignal(
                    bridge = bridge,
                    peer = highId,
                    signal =
                        CallSignalPayload(
                            callId = callId,
                            type = CallSignalType.RESUME_LIVE,
                            sentAtMs = wall.get(),
                        ),
                    nowMs = wall.get(),
                )
            )
            assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
            assertFalse(engine!!.isRemotePlayoutMuted)
            assertTrue(engine!!.isMicEnabled)

            // Finding #7 + #16: End call -> FGS stops, and late engine callbacks on ENDED call are
            // ignored (isActiveSession guard)!
            val signalCountBeforeEnd = sentSignals.size
            controller.endCall()
            assertFalse("FGS must stop when call ends", fgsTransitions.last())
            val signalCountAfterEnd = sentSignals.size
            assertTrue(signalCountAfterEnd >= signalCountBeforeEnd)
            engine!!.listener!!.onLocalIceCandidate(IceCandidatePayload("0", 0, "candidate:late"))
            engine!!.listener!!.onLocalOfferReady(validSdp, isIceRestart = true)
            engine!!
                .listener!!
                .onRemoteInstantClip("late-clip", ByteArray(16) { 1 }, 1000, "audio/mp4")
            assertEquals(
                "Late callbacks after ENDED must emit zero signals",
                signalCountAfterEnd,
                sentSignals.size,
            )

            // Also verify impolite tiebreak (highId > lowId -> polite == false)!
            val impoliteSignals = mutableListOf<Pair<UUID, CallSignalPayload>>()
            var impoliteEngine: RecordingMediaEngine? = null
            val impoliteController =
                VoiceCallController(
                    engineFactory = { RecordingMediaEngine().also { impoliteEngine = it } },
                    audioFactory = { RecordingAudioController() },
                    scope = scope,
                    wallClockMs = wall::get,
                    monoClockMs = mono::get,
                    autoStartTimers = false,
                )
            val impoliteBridge = testBridge(highId, highVault, impoliteSignals)
            val callId2 = UUID.randomUUID().toString()
            impoliteController.onIncomingSignal(
                bridge = impoliteBridge,
                peer = lowId,
                signal =
                    CallSignalPayload(
                        callId = callId2,
                        type = CallSignalType.OFFER,
                        sdp = validSdp,
                        sentAtMs = wall.get(),
                    ),
                nowMs = wall.get(),
            )
            impoliteController.answerIncomingCall()
            impoliteController.onIncomingSignal(
                bridge = impoliteBridge,
                peer = lowId,
                signal =
                    CallSignalPayload(
                        callId = callId2,
                        type = CallSignalType.ICE_RESTART,
                        sdp = validSdp,
                        sentAtMs = wall.get(),
                    ),
                nowMs = wall.get(),
            )
            assertFalse(
                "Higher account UUID must act as impolite peer in RFC 8829 glare tiebreak",
                impoliteEngine!!.iceRestartOffersApplied.single().second,
            )
            impoliteController.onAccountSignedOut()
            controller.onAccountSignedOut()
            scope.cancel()
        }

    // --- Finding #3 ---
    @Test
    fun certValidationTimeBoundsHonorServerStampWithinSanityWindow() {
        val now = 1_700_000_000_000L
        assertEquals(
            now,
            MessagingCore.resolveCertValidationTimeMs(
                now = now,
                stampedAtMs = null,
                maxAgeMs = MessagingCore.PENDING_CERT_MAX_AGE_MS,
            ),
        )
        val validPending = now - 72L * 60 * 60 * 1000L
        assertEquals(
            validPending,
            MessagingCore.resolveCertValidationTimeMs(
                now = now,
                stampedAtMs = validPending,
                maxAgeMs = MessagingCore.PENDING_CERT_MAX_AGE_MS,
            ),
        )
        val tooOldPending = now - MessagingCore.PENDING_CERT_MAX_AGE_MS - 1L
        assertEquals(
            "Backdated pending stamp beyond 73h must fall back to now",
            now,
            MessagingCore.resolveCertValidationTimeMs(
                now = now,
                stampedAtMs = tooOldPending,
                maxAgeMs = MessagingCore.PENDING_CERT_MAX_AGE_MS,
            ),
        )
        val tooFuture = now + MessagingCore.CERT_MAX_FUTURE_SKEW_MS + 1L
        assertEquals(
            "Future-dated stamp beyond +5m must fall back to now",
            now,
            MessagingCore.resolveCertValidationTimeMs(
                now = now,
                stampedAtMs = tooFuture,
                maxAgeMs = MessagingCore.PENDING_CERT_MAX_AGE_MS,
            ),
        )
        val validInvite = now - 7L * 24 * 60 * 60 * 1000L
        assertEquals(
            validInvite,
            MessagingCore.resolveCertValidationTimeMs(
                now = now,
                stampedAtMs = validInvite,
                maxAgeMs = MessagingCore.GROUP_INVITE_CERT_MAX_AGE_MS,
            ),
        )
        val tooOldInvite = now - MessagingCore.GROUP_INVITE_CERT_MAX_AGE_MS - 1L
        assertEquals(
            now,
            MessagingCore.resolveCertValidationTimeMs(
                now = now,
                stampedAtMs = tooOldInvite,
                maxAgeMs = MessagingCore.GROUP_INVITE_CERT_MAX_AGE_MS,
            ),
        )
    }

    // --- Finding #4 ---
    @Test
    fun groupResyncAndReapproveRestoreReinstalledMemberAndRemainIdempotentForApprovedPeers() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val mallory = UUID.randomUUID()
        val group = UUID.randomUUID()
        val titleKey = ByteArray(32) { (it + 11).toByte() }
        val roster =
            listOf(
                GroupApprovedPerson(alice, GroupRole.OWNER),
                GroupApprovedPerson(bob, GroupRole.MEMBER),
            )
        val resync =
            GroupRosterTransition(
                actor = alice,
                action = GroupControlAction.RESYNC,
                target = bob,
                fromRevision = 3,
                toRevision = 3,
                serverEpoch = 4,
                previousMembers = roster,
                members = roster,
                titleKey = titleKey,
            )

        // Wire parses both "resync" and "reapprove" cleanly.
        val wireJson = JSONObject(resync.json().toString())
        assertEquals(GroupControlAction.RESYNC, GroupRosterTransition.parse(wireJson).action)
        val reapproveJson = JSONObject(wireJson.toString()).put("action", "reapprove")
        assertEquals(GroupControlAction.RESYNC, GroupRosterTransition.parse(reapproveJson).action)

        // Reinstalled Bob (group-approved == null) bootstraps from Alice's RESYNC control!
        val bobVault = TestVaultStore(bob)
        val bobMembership = GroupsMembership(bobVault)
        bobVault.transaction {
            assertNull(bobMembership.currentInTransaction(group))
            bobMembership.bootstrapInTransaction(
                change = resync,
                group = group,
                authenticatedSender = alice,
                confirmedInviter = alice,
            )
            val restored = bobMembership.currentInTransaction(group)
            assertNotNull(restored)
            assertEquals(3, restored!!.revision)
            assertEquals(roster.toSet(), restored.members.toSet())
            assertNotNull(bobMembership.historyInTransaction(group, 3))
            assertTrue(
                "Group title key must be restored on RESYNC bootstrap",
                GroupTitleCrypto.loadRecordInTransaction(group, bobVault)!!
                    .key
                    .contentEquals(titleKey),
            )
        }

        // Non-member Mallory forging RESYNC is strictly rejected!
        val forgedResync = resync.copy(actor = mallory)
        val victimVault = TestVaultStore(bob)
        val victimMembership = GroupsMembership(victimVault)
        assertThrows(IllegalArgumentException::class.java) {
            victimVault.transaction {
                victimMembership.bootstrapInTransaction(
                    change = forgedResync,
                    group = group,
                    authenticatedSender = mallory,
                    confirmedInviter = mallory,
                )
            }
        }

        // Existing approved member Alice applies RESYNC idempotently without revision mismatch!
        val aliceVault = TestVaultStore(alice)
        val aliceMembership = GroupsMembership(aliceVault)
        aliceVault.transaction {
            aliceMembership.bootstrapInTransaction(
                change = resync.copy(target = alice),
                group = group,
                authenticatedSender = alice,
                confirmedInviter = alice,
            )
            val updatedKey = ByteArray(32) { (it + 29).toByte() }
            aliceMembership.applyInTransaction(
                change = resync.copy(titleKey = updatedKey),
                group = group,
                authenticatedSender = alice,
            )
            assertEquals(3, aliceMembership.currentInTransaction(group)!!.revision)
            assertTrue(
                GroupTitleCrypto.loadRecordInTransaction(group, aliceVault)!!
                    .key
                    .contentEquals(updatedKey)
            )
        }
    }

    // --- Finding #8 ---
    @Test
    fun privateRecordsKeyStoreLossRecoveryPurgesOrphansButRefusesWhenDeletionReceiptReadable() {
        val dir = Files.createTempDirectory("vipi-pr-recovery").toFile()
        try {
            var currentKey: SecretKey? =
                KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            var deleteCount = 0
            val provider =
                object : PrivateRecordKeyProvider {
                    override fun getKey(alias: String): SecretKey? = currentKey

                    override fun generateKey(alias: String): SecretKey =
                        KeyGenerator.getInstance("AES")
                            .apply { init(256) }
                            .generateKey()
                            .also {
                                currentKey = it
                            }

                    override fun deleteKey(alias: String) {
                        deleteCount++
                        currentKey = null
                    }
                }
            val storage =
                object : PrivateRecordStorage {
                    override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

                    override fun writeAtomic(
                        baseFile: File,
                        bytes: ByteArray,
                        syncDirectory: () -> Unit,
                    ) {
                        val tmp = File(baseFile.parentFile, "${baseFile.name}.new")
                        tmp.writeBytes(bytes)
                        check(tmp.renameTo(baseFile))
                        syncDirectory()
                    }

                    override fun syncDirectory(directory: File) = Unit
                }
            val records = PrivateRecords(dir, provider, storage)
            records.write("session", JSONObject().put("access", "tok"))
            records.write("pending-invitation", JSONObject().put("code", "abc"))

            // Simulate Android KeyStore loss: key alias disappears while encrypted files exist.
            currentKey = null
            val missingKeyErr =
                assertThrows(PrivateRecordKeyLostException::class.java) {
                    records.read("session")
                }
            assertTrue(PrivateRecords.isUnrecoverableKeyStoreFailure(missingKeyErr))

            // Simulate rotated/mismatched KeyStore key causing AEADBadTagException on decrypt.
            currentKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            val badTagErr = assertThrows(Exception::class.java) { records.read("session") }
            assertTrue(PrivateRecords.isUnrecoverableKeyStoreFailure(badTagErr))

            // Simulate missing key alias -> recoverLostKeyStore purges orphans & regenerates key!
            currentKey = null
            assertTrue(records.recoverLostKeyStore())
            assertEquals(1, deleteCount)
            assertNotNull(currentKey)
            assertNull(records.read("session"))
            assertNull(records.read("pending-invitation"))
            records.write("session", JSONObject().put("access", "fresh"))
            assertEquals("fresh", records.read("session")!!.getString("access"))

            // If a readable account-deletion receipt exists alongside a corrupted file, recovery
            // MUST refuse to wipe!
            records.write("account-deletion", JSONObject().put("phase", "REQUESTED"))
            File(dir, "session").writeBytes(ByteArray(40) { 0x5A })
            assertFalse(
                "Recovery must NOT wipe while a readable account-deletion receipt exists",
                records.recoverLostKeyStore(),
            )
            assertEquals("REQUESTED", records.read("account-deletion")!!.getString("phase"))
        } finally {
            dir.deleteRecursively()
        }
    }

    // --- Finding #9 ---
    @Test
    fun foregroundInboxEventsDoesNotRevokeOnUnconfirmed403Or4403OnlyOnRestVerifiedRevoked() =
        runBlocking {
            val device = DeviceCredential(UUID.randomUUID(), "secret")

            // Case A: Captive portal HTTP 403 + WS close 4403 where REST says NOT revoked.
            val revokedA = AtomicBoolean(false)
            val verifyCallsA = AtomicInteger(0)
            val doneA = CompletableDeferred<Unit>()
            val attemptsA = AtomicInteger(0)
            val scopeA = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val eventsA =
                ForegroundInboxEvents(
                    scope = scopeA,
                    accessToken = { "tok" },
                    device = { device },
                    synchronize = {},
                    endpoint = "http://127.0.0.1:8080",
                    sockets =
                        WebSocket.Factory { req, listener ->
                            val ws =
                                object : WebSocket {
                                    override fun request() = req

                                    override fun queueSize() = 0L

                                    override fun send(text: String) = false

                                    override fun send(bytes: ByteString) = false

                                    override fun close(code: Int, reason: String?) = true

                                    override fun cancel() = Unit
                                }
                            when (attemptsA.incrementAndGet()) {
                                1 -> {
                                    val resp403 =
                                        Response.Builder()
                                            .request(req)
                                            .protocol(Protocol.HTTP_1_1)
                                            .code(403)
                                            .message("Captive Portal")
                                            .build()
                                    listener.onFailure(ws, IOException("403"), resp403)
                                }
                                2 -> {
                                    listener.onClosing(ws, 4403, "recent_sign_in_required")
                                }
                                else -> {
                                    doneA.complete(Unit)
                                }
                            }
                            ws
                        },
                    retryPause = {},
                    onDeviceRevoked = { revokedA.set(true) },
                    verifyDeviceRevoked = {
                        verifyCallsA.incrementAndGet()
                        false
                    },
                    assertMainThread = {},
                )
            eventsA.start()
            doneA.await()
            eventsA.close()
            scopeA.cancel()
            assertFalse(
                "Unconfirmed 403 / 4403 must NEVER trigger destructive device revocation",
                revokedA.get(),
            )
            assertEquals(2, verifyCallsA.get())

            // Case B: WS close 4403 where REST explicitly confirms device_revoked -> revokes!
            val revokedB = AtomicBoolean(false)
            val scopeB = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val eventsB =
                ForegroundInboxEvents(
                    scope = scopeB,
                    accessToken = { "tok" },
                    device = { device },
                    synchronize = {},
                    endpoint = "http://127.0.0.1:8080",
                    sockets =
                        WebSocket.Factory { req, listener ->
                            val ws =
                                object : WebSocket {
                                    override fun request() = req

                                    override fun queueSize() = 0L

                                    override fun send(text: String) = false

                                    override fun send(bytes: ByteString) = false

                                    override fun close(code: Int, reason: String?) = true

                                    override fun cancel() = Unit
                                }
                            listener.onClosing(ws, 4403, "Revoked")
                            ws
                        },
                    retryPause = {},
                    onDeviceRevoked = { revokedB.set(true) },
                    verifyDeviceRevoked = { true },
                    assertMainThread = {},
                )
            eventsB.start()
            val deadline = System.currentTimeMillis() + 2_000L
            while (!revokedB.get() && System.currentTimeMillis() < deadline) delay(10)
            eventsB.close()
            scopeB.cancel()
            assertTrue("REST-confirmed device_revoked MUST trigger onDeviceRevoked", revokedB.get())
        }

    // --- Finding #10 ---
    @Test
    fun groupsStoreExplicitUnreadHandlesClockSkewQuarantineReleaseAndViewportJumpCompaction() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val group = UUID.randomUUID()
        val vault = TestVaultStore(self)
        val store = GroupsStore(vault)

        fun msg(id: UUID, createdAt: Long, delivery: GroupDelivery = GroupDelivery.RECEIVED) =
            GroupMessage(
                id = id,
                group = group,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = "msg-$createdAt",
                createdAt = createdAt,
                delivery = delivery,
            )

        // 1. Seed 140 (> MAX_OUT_OF_ORDER_READ_IDS=128) newer read messages while leaving an older
        //    message at t=500 unread -> viewport-jump compaction MUST NOT advance readWatermarkMs
        //    past 499!
        val olderUnread = UUID.randomUUID()
        store.saveMessage(msg(olderUnread, 500L))
        val newerIds = LinkedHashSet<UUID>()
        for (i in 1..140) {
            val id = UUID.randomUUID()
            newerIds += id
            store.saveMessage(msg(id, 1_000L + i * 1_000L))
        }
        store.markMessagesRead(group, newerIds, self)
        val prefsAfterJump = store.preferences(group)
        assertTrue(
            "readWatermarkMs must never advance past oldest unread timestamp",
            prefsAfterJump.readWatermarkMs < 500L,
        )
        assertFalse(prefsAfterJump.isRead(olderUnread, 500L))
        assertEquals(1, store.inboxSummary(group).second)

        // 2. Mark olderUnread read so watermark advances cleanly.
        store.markMessagesRead(group, setOf(olderUnread), self)
        val prefsAllRead = store.preferences(group)
        assertTrue(prefsAllRead.readWatermarkMs >= 1_000L)
        assertEquals(0, store.inboxSummary(group).second)

        // 3. Peer clock-skewed message arrives with createdAt <= readWatermarkMs -> tracked in
        //    explicitUnread so isRead() == false and unread badge == 1!
        val skewedId = UUID.randomUUID()
        val skewedTs = prefsAllRead.readWatermarkMs - 500L
        store.saveMessage(msg(skewedId, skewedTs))
        val prefsWithSkewed = store.preferences(group)
        assertTrue(skewedId in prefsWithSkewed.explicitUnread)
        assertFalse(prefsWithSkewed.isRead(skewedId, skewedTs))
        assertEquals(1, store.inboxSummary(group).second)

        // 4. Quarantined message released later with createdAt <= readWatermarkMs ALSO enters
        //    explicitUnread!
        val quarantinedId = UUID.randomUUID()
        val quarantinedTs = prefsAllRead.readWatermarkMs - 250L
        store.saveMessage(msg(quarantinedId, quarantinedTs, GroupDelivery.WITHHELD))
        assertEquals(1, store.inboxSummary(group).second)
        store.saveMessage(msg(quarantinedId, quarantinedTs, GroupDelivery.RECEIVED))
        val prefsAfterRelease = store.preferences(group)
        assertTrue(quarantinedId in prefsAfterRelease.explicitUnread)
        assertFalse(prefsAfterRelease.isRead(quarantinedId, quarantinedTs))
        assertEquals(2, store.inboxSummary(group).second)

        // 5. Viewing both skewed & released messages clears them from explicitUnread!
        store.markMessagesRead(group, setOf(skewedId, quarantinedId), self)
        val finalPrefs = store.preferences(group)
        assertTrue(finalPrefs.explicitUnread.isEmpty())
        assertTrue(finalPrefs.isRead(skewedId, skewedTs))
        assertTrue(finalPrefs.isRead(quarantinedId, quarantinedTs))
        assertEquals(0, store.inboxSummary(group).second)
    }

    // --- Finding #11 ---
    @Test
    fun immersionBrowserTranslateBatchCapsSegmentsAndTotalChars() {
        val segments = JSONArray()
        for (i in 0 until 50) {
            segments.put(JSONObject().put("id", "seg-$i").put("text", "a".repeat(200)))
        }
        val raw =
            JSONObject()
                .put("type", "translateBatch")
                .put("batchId", "b-1")
                .put("mode", "bilingual")
                .put("sourceLanguage", "es")
                .put("targetLanguage", "en")
                .put("segments", segments)
                .toString()
        val parsed = ImmersionBrowserBridge.parseInbound(raw) as BrowserBridgeInbound.TranslateBatch
        assertTrue(
            "Total chars must be capped <= 4096",
            parsed.segments.sumOf { it.text.length } <=
                ImmersionBrowserBridge.MAX_TRANSLATE_BATCH_CHARS,
        )
        assertEquals(20, parsed.segments.size) // 20 * 200 = 4000 <= 4096

        val manyShort = JSONArray()
        for (i in 0 until 60) {
            manyShort.put(JSONObject().put("id", "s-$i").put("text", "hola"))
        }
        val rawMany =
            JSONObject()
                .put("type", "translateBatch")
                .put("batchId", "b-2")
                .put("segments", manyShort)
                .toString()
        val parsedMany =
            ImmersionBrowserBridge.parseInbound(rawMany) as BrowserBridgeInbound.TranslateBatch
        assertEquals(
            "Segment count must be strictly capped at 32",
            ImmersionBrowserBridge.MAX_TRANSLATE_BATCH_SEGMENTS,
            parsedMany.segments.size,
        )
    }

    // --- Finding #12 ---
    @Test
    fun messageJournalQueueRetrySurvivesDeviceClockStepBack() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(self)
        val journal = MessageJournal(vault)
        val msgId = UUID.randomUUID()
        val createdAt = 1_700_000_600_000L

        val first =
            journal.queue(
                id = msgId,
                recipient = peer,
                text = "Hello before NTP jump",
                createdAt = createdAt,
                now = createdAt,
                encrypt = { 4 to ByteArray(40) { 1 } },
            )
        // Device clock steps backward by 10 minutes (> 5m skew guard on saveDraft):
        // retrying queue() on the already-saved outgoing envelope MUST NOT throw!
        val steppedBackNow = createdAt - 600_000L
        val retried =
            journal.queue(
                id = msgId,
                recipient = peer,
                text = "Hello before NTP jump",
                createdAt = createdAt,
                now = steppedBackNow,
                encrypt = { error("Must not re-encrypt already-saved outgoing envelope") },
            )
        assertEquals(first.id, retried.id)
        assertEquals(first.createdAt, retried.createdAt)
        assertTrue(first.fingerprint().contentEquals(retried.fingerprint()))
    }

    // --- Finding #14 + #19 (blank reply excerpt) ---
    @Test
    fun chatFeaturesFaultTolerantlyDropsMalformedAndZwjReactionsAndBlankReplyExcerpts() {
        val targetId = UUID.randomUUID().toString()
        val senderId = UUID.randomUUID().toString()

        // Sanity check: well-formed null-emoji reaction clear parses cleanly on pure JVM
        // (full Android ICU emoji grapheme validation is exercised on Pixel 6 in
        // RedTeamRound3DeviceTest).
        val validReaction =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reaction",
                            JSONObject()
                                .put("message_id", targetId)
                                .put("target_sender_id", senderId)
                                .put("sequence", 2)
                                .put("emoji", JSONObject.NULL),
                        ),
                )
        val parsedValid = ChatFeatures.parse(validReaction, ChatFeatures.EVENT_BODY)
        assertNotNull("Valid reaction clear must parse", parsedValid.reaction)
        assertEquals(2, parsedValid.reaction!!.sequence)
        assertNull(parsedValid.reaction!!.emoji)

        // Malformed reaction (sequence = 0) -> dropped cleanly without throwing, remains
        // non-timeline.
        val seqZero =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reaction",
                            JSONObject()
                                .put("message_id", targetId)
                                .put("target_sender_id", senderId)
                                .put("sequence", 0)
                                .put("emoji", "❤️"),
                        ),
                )
        val parsedZero = ChatFeatures.parse(seqZero, ChatFeatures.EVENT_BODY)
        assertNull(parsedZero.reaction)
        assertTrue(parsedZero.isNonTimelineEvent)
        val persisted = JSONObject()
        parsedZero.write(persisted)
        assertTrue(
            "Dropped reaction must remain non-timeline across local vault round-trip",
            ChatFeatures.parse(persisted, ChatFeatures.EVENT_BODY).isNonTimelineEvent,
        )

        // Invalid/oversized emoji (> 64 bytes or multi-grapheme) -> dropped cleanly without
        // throwing
        // (no 72h poison pill!).
        val complexEmoji =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reaction",
                            JSONObject()
                                .put("message_id", targetId)
                                .put("target_sender_id", senderId)
                                .put("sequence", 1)
                                .put("emoji", "❤️".repeat(20)),
                        ),
                )
        val parsedComplex = ChatFeatures.parse(complexEmoji, ChatFeatures.EVENT_BODY)
        assertNull(parsedComplex.reaction)
        assertTrue(parsedComplex.isNonTimelineEvent)

        // Blank reply excerpt must be rejected (Finding #19).
        val blankReply =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reply",
                            JSONObject()
                                .put("message_id", targetId)
                                .put("sender_id", senderId)
                                .put("kind", "text")
                                .put("excerpt", "   \n\t  "),
                        ),
                )
        assertNull(
            "Blank reply excerpt must be rejected",
            ChatFeatures.parse(blankReply, "hello").reply,
        )
    }

    // --- Finding #17 ---
    @Test
    fun translationPurgeCleansLegacyPreMigrationEntriesEvenWhenMessageAlsoHasIndexedEntry() {
        val vault = TestVaultStore(UUID.randomUUID())
        val store = FullMessageTranslationStore(vault)
        val msgId = UUID.randomUUID().toString()
        val text = "Hola mundo secreto"

        // 1. Seed pre-migration unindexed entries (incremental-message + word-message-plan).
        val legacyCacheKey =
            FullMessageTranslation.key(msgId, text, "en", "es", ImmersionMode.NEW_WORD)
        val legacyTranslation =
            FullMessageTranslation(
                original = text,
                practiceText = text,
                meaningText = "Hello secret world",
                inputLanguage = "es",
                practiceLanguage = "es",
                meaningLanguage = "en",
                mode = ImmersionMode.NEW_WORD,
            )
        val legacyPlanKey =
            listOf("word-message-plan-v1", msgId, WordMessagePlan.hash(text), "en", "es")
                .joinToString("\u0000")
        val legacyPlan =
            WordMessagePlan(
                originalHash = WordMessagePlan.hash(text),
                input = "es",
                target = "es",
                meaningLanguage = "en",
                words = null,
                introducedID = null,
            )
        vault.transaction {
            vault.put(
                "incremental-message",
                legacyCacheKey,
                legacyTranslation.json().toString().toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "word-message-plan",
                legacyPlanKey,
                legacyPlan.json().toString().toByteArray(Charsets.UTF_8),
            )
        }

        // 2. Post-upgrade indexed full-message-review write for the SAME msgId!
        val indexedKey =
            FullMessageTranslation.key(msgId, text, "en", "es", ImmersionMode.FULL_MESSAGES)
        store.write(
            indexedKey,
            legacyTranslation.copy(mode = ImmersionMode.FULL_MESSAGES),
            messageId = msgId,
        )

        // 3. Purge msgId -> MUST remove BOTH the newly indexed entry AND the pre-migration legacy
        //    incremental-message and word-message-plan entries!
        vault.transaction {
            FullMessageTranslationStore.purgeMessagesInTransaction(vault, mapOf(msgId to text))
            assertNull(
                "Indexed full-message-review must be purged",
                vault.get("full-message-review", indexedKey),
            )
            assertNull(
                "Pre-migration unindexed incremental-message MUST ALSO be purged",
                vault.get("incremental-message", legacyCacheKey),
            )
            assertNull(
                "Pre-migration unindexed word-message-plan MUST ALSO be purged",
                vault.get("word-message-plan", legacyPlanKey),
            )
        }
    }

    // --- Finding #19 (MessageJournal + VipiCollabStore) ---
    @Test
    fun messageJournalAndCollabStoreEnforcePaymentRequestReplyAndTabSplitAuthorization() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val thirdParty = UUID.randomUUID()
        val group = UUID.randomUUID()
        val vault = TestVaultStore(self)
        val journal = MessageJournal(vault)
        val now = 1_700_000_000_000L

        fun makePaymentReq(creditor: UUID) =
            PaymentRequestPayload(
                splitId = UUID.randomUUID().toString(),
                groupId = null,
                title = "Dinner",
                amountMinor = 2500L,
                currency = "USD",
                creditorId = creditor.toString(),
                creditorRails = listOf(PaymentRail(PaymentRailKind.VENMO, "@alice")),
                memo = "Dinner",
            )

        fun receivePayload(
            sender: UUID,
            paymentRequest: PaymentRequestPayload? = null,
            replySender: UUID? = null,
        ): ChatFeatures {
            val id = UUID.randomUUID()
            val payload =
                JSONObject()
                    .put("version", 1)
                    .put("id", id.toString())
                    .put("sender", sender.toString())
                    .put("recipient", self.toString())
                    .put("createdAt", now)
                    .put("text", "Pay me")
            if (paymentRequest != null) {
                payload.put(
                    PaymentRequestPayload.FIELD_NAME,
                    JSONObject(paymentRequest.encodeJson()),
                )
            }
            if (replySender != null) {
                payload.put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reply",
                            JSONObject()
                                .put("message_id", UUID.randomUUID().toString())
                                .put("sender_id", replySender.toString())
                                .put("kind", "text")
                                .put("excerpt", "quoted"),
                        ),
                )
            }
            val env = ChatEnvelope(id, sender, self, now, 4, ByteArray(40) { 1 })
            val plain = payload.toString().toByteArray(Charsets.UTF_8)
            return vault.transaction {
                journal.receiveInTransaction(env, now) { _, _ -> plain }.features
            }
        }

        // 1. Untrusted peer's payment_request MUST be stripped even if creditorId == sender!
        val untrustedFeatures = receivePayload(peer, paymentRequest = makePaymentReq(peer))
        assertNull(
            "Untrusted peer payment_request must be stripped",
            untrustedFeatures.paymentRequest,
        )

        // 2. Accept peer; forged creditorId != sender MUST still be stripped; valid creditorId ==
        //    sender MUST be preserved!
        MessageRequests.accept(vault, peer)
        val forgedCreditor = receivePayload(peer, paymentRequest = makePaymentReq(self))
        assertNull("Spoofed creditorId != sender must be stripped", forgedCreditor.paymentRequest)
        val validPayment = receivePayload(peer, paymentRequest = makePaymentReq(peer))
        assertNotNull(
            "Trusted peer payment_request with matching creditorId must be preserved",
            validPayment.paymentRequest,
        )

        // 3. Forged reply sender (thirdParty not in {self, peer}) MUST be stripped!
        val forgedReply = receivePayload(peer, replySender = thirdParty)
        assertNull("Reply attributing third-party sender must be stripped", forgedReply.reply)
        val validReply = receivePayload(peer, replySender = self)
        assertNotNull("Reply quoting self must be preserved", validReply.reply)

        // 4. VipiCollabStore.findTabSplit must fail closed on untrusted/blocked DM and non-member
        //    group, and allow trusted DM + active approved group member!
        val splitId = UUID.randomUUID().toString()
        val splitObj =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = "Trip",
                currency = "USD",
                totalMinor = 5000L,
                creditorId = self.toString(),
                sharesMinor = mapOf(peer.toString() to 5000L),
                groupId = group.toString(),
                nowMs = now,
            )
        VipiCollabStore.applyLocal(vault, ConversationRef.Group(group), splitObj)

        // Without group-approved, findTabSplit MUST return null!
        assertNull(
            "findTabSplit must not read group split when group-approved is missing",
            VipiCollabStore.findTabSplit(vault, splitId, ConversationRef.Direct(peer), group),
        )
        // Untrusted thirdParty cannot read group split even if group-approved includes peer!
        vault.transaction {
            val roster =
                JSONObject()
                    .put("group_id", group.toString())
                    .put("revision", 1)
                    .put(
                        "members",
                        JSONArray()
                            .put(JSONObject().put("user_id", self.toString()).put("role", "owner"))
                            .put(
                                JSONObject().put("user_id", peer.toString()).put("role", "member")
                            ),
                    )
            vault.put("group-approved", group.toString(), roster.toString().toByteArray())
            vault.put(
                "group-active",
                "ids",
                JSONArray().put(group.toString()).toString().toByteArray(),
            )
        }
        assertNotNull(
            "Trusted peer in active approved group MUST resolve group tab split",
            VipiCollabStore.findTabSplit(vault, splitId, ConversationRef.Direct(peer), group),
        )
        assertNull(
            "Untrusted third party MUST NOT resolve group tab split",
            VipiCollabStore.findTabSplit(vault, splitId, ConversationRef.Direct(thirdParty), group),
        )
        // Blocking peer revokes findTabSplit immediately!
        vault.transaction { vault.put("blocked", peer.toString(), byteArrayOf(1)) }
        assertNull(
            "Blocked peer MUST NOT resolve tab split",
            VipiCollabStore.findTabSplit(vault, splitId, ConversationRef.Direct(peer), group),
        )
    }
}
