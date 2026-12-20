package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CallSessionHandle
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.CallTrustGateResult
import co.fallsoft.vipi.chat.SenderLinkPreview
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.InboundAudioStatsTracker
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallAndMediaRuntimeTest {

    private val validSdp =
        "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n" +
            "a=ice-ufrag:vipi42\r\na=ice-pwd:vipiSecretIcePassword123456\r\n" +
            "a=fingerprint:sha-256 " +
            (0 until 32).joinToString(":") { "%02X".format(it) } +
            "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"

    private class FakeMediaEngine : VoiceCallMediaEngine {
        override var isMicEnabled: Boolean = false
        private var remoteMuted: Boolean = false
        private var red: Boolean = false
        override val isRemotePlayoutMuted: Boolean
            get() = remoteMuted

        override val isRedEnabled: Boolean
            get() = red

        override var isClipsChannelOpen: Boolean = true

        var listener: VoiceCallEngineListener? = null
        var outgoingStarted = 0
        var incomingPrepared = 0
        var answered = 0
        var remoteAnswersApplied = 0
        var remoteIceRestartsApplied = 0
        var remoteIceAdded = 0
        var iceRestarts = 0
        var closed = 0
        val healthPacketsSent = mutableListOf<CallHealthPacket>()
        val clipsSentOverDc = mutableListOf<String>()
        var nextStats =
            VoiceCallStatsSnapshot(
                rxAudioPkts500ms = 25,
                rxLossPermille = 0,
                concealedMs500ms = 0,
                rttMs = 45,
                lastMediaRxMs = 1_000L,
            )

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            outgoingStarted++
            isMicEnabled = true
        }

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            incomingPrepared++
            isMicEnabled = false
            remoteMuted = true
        }

        override fun answerIncomingCall() {
            answered++
            isMicEnabled = true
            remoteMuted = false
        }

        override fun applyRemoteAnswer(remoteAnswerSdp: String) {
            remoteAnswersApplied++
        }

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) {
            remoteIceRestartsApplied++
        }

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) {
            remoteIceAdded++
        }

        override fun setMicrophoneMuted(muted: Boolean) {
            isMicEnabled = !muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) {
            remoteMuted = muted
        }

        override fun setRedEnabled(enabled: Boolean) {
            red = enabled
        }

        override fun restartIce() {
            iceRestarts++
        }

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean {
            healthPacketsSent += packet
            return true
        }

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean {
            if (!isClipsChannelOpen) return false
            clipsSentOverDc += clipId
            return true
        }

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) {
            onStats(nextStats)
        }

        override fun close() {
            closed++
            isMicEnabled = false
        }
    }

    private class FakeAudioController : CallAudioController {
        override var routeState = CallAudioRouteState()
        override var pcmSnapshot =
            PcmFrameSnapshot(localVad = true, rawAllZero = false, zeroPcmFault = false)
        var activated = 0
        var released = 0
        var phoneMicSwitched = 0
        val earcons = mutableListOf<CallEarconKind>()
        var onRouteChangedCb: ((CallAudioRouteState) -> Unit)? = null
        var onNetworkTransitionCb: (() -> Unit)? = null

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (transient: Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) {
            activated++
            onRouteChangedCb = onRouteChanged
        }

        override fun startNetworkMonitor(onNetworkTransition: () -> Unit) {
            onNetworkTransitionCb = onNetworkTransition
        }

        override fun setSpeakerEnabled(enabled: Boolean) {
            routeState =
                routeState.copy(
                    activeRoute = if (enabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE,
                    speakerEnabled = enabled,
                )
        }

        override fun switchToPhoneMic() {
            phoneMicSwitched++
            pcmSnapshot = pcmSnapshot.copy(rawAllZero = false, zeroPcmFault = false)
            routeState = routeState.copy(activeRoute = CallAudioRoute.EARPIECE)
        }

        override fun selectRoute(route: CallAudioRoute) {
            routeState =
                routeState.copy(
                    activeRoute = route,
                    speakerEnabled = route == CallAudioRoute.SPEAKER,
                )
        }

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) {
            earcons += kind
        }

        override fun onPreEncoderPcm(
            bytes: ByteArray,
            sampleRateHz: Int,
            channels: Int,
            muted: Boolean,
        ) = Unit

        override fun release() {
            released++
        }
    }

    private class FakeBridge(
        override val accountId: UUID,
        override val vault: VaultStore,
        override val blockedPeers: Set<UUID> = emptySet(),
        override val peersNeedingRecovery: Set<UUID> = emptySet(),
        override var isUsable: Boolean = true,
        override var sessionHandle: CallSessionHandle? = null,
    ) : CallSignalingBridge {
        val sentSignals = mutableListOf<Pair<UUID, CallSignalPayload>>()
        val resolvedCallMePeers = mutableListOf<UUID>()

        override fun peerDisplayName(peer: UUID) = "Peer-${peer.toString().take(4)}"

        override suspend fun fetchTurnCredentials() =
            TurnCredentialsResult(emptyList(), 3600, false)

        override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
            sentSignals += peer to signal
        }

        override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) {
            resolvedCallMePeers += peer
        }
    }

    private class FakeSessionHandle(
        override val sessionAccountId: UUID,
        val bridge: FakeBridge,
        override var isSessionClosed: Boolean = false,
    ) : CallSessionHandle {
        override fun createCallSignalingBridge(): CallSignalingBridge = bridge
    }

    private fun seedAcceptedPeer(vault: TestVaultStore, peer: UUID) {
        vault.transaction {
            co.fallsoft.vipi.chat.MessageRequests.markAcceptedInTransaction(vault, peer)
        }
    }

    @Test
    fun voiceCallControllerFullOutgoingIncomingClipsHealthAndAccountIsolation() {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vaultA = TestVaultStore(accountA)
        val vaultB = TestVaultStore(accountB)
        seedAcceptedPeer(vaultA, peer)
        seedAcceptedPeer(vaultB, peer)

        val engines = mutableListOf<FakeMediaEngine>()
        val audios = mutableListOf<FakeAudioController>()
        val wall = AtomicLong(1_700_000_000_000L)
        val mono = AtomicLong(10_000L)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var clearedNotifications = 0

        val controller =
            VoiceCallController(
                engineFactory = { FakeMediaEngine().also { engines += it } },
                audioFactory = { FakeAudioController().also { audios += it } },
                scope = scope,
                wallClockMs = wall::get,
                monoClockMs = mono::get,
                autoStartTimers = false,
                onClearIncomingCallNotification = { _ -> clearedNotifications++ },
            )

        // Trust gates: self-call, blocked peer, recovery-needed peer all fail closed!
        val blockedBridge = FakeBridge(accountA, vaultA, blockedPeers = setOf(peer))
        assertEquals(
            CallTrustGateResult.SELF_CALL,
            controller.startOutgoingCall(blockedBridge, accountA),
        )
        assertEquals(
            CallTrustGateResult.BLOCKED_PEER,
            controller.startOutgoingCall(blockedBridge, peer),
        )
        val recoveryBridge = FakeBridge(accountA, vaultA, peersNeedingRecovery = setOf(peer))
        assertEquals(
            CallTrustGateResult.IDENTITY_CHANGED_UNVERIFIED,
            controller.startOutgoingCall(recoveryBridge, peer),
        )

        // Outgoing call happy path through RINGING -> ANSWER -> ICE -> ICE_RESTART -> CONNECTED.
        val bridgeA = FakeBridge(accountA, vaultA)
        val handleA = FakeSessionHandle(accountA, bridgeA)
        bridgeA.sessionHandle = handleA
        assertEquals(CallTrustGateResult.ALLOWED, controller.startOutgoingCall(handleA, peer))
        val callId = requireNotNull(controller.activeCall?.callId)
        val engine1 = engines.last()
        val audio1 = audios.last()
        assertEquals(1, engine1.outgoingStarted)
        assertEquals(CallSessionState.OUTGOING_DIALING, controller.activeCall?.sessionState)

        assertTrue(
            controller.onIncomingSignal(
                handleA,
                peer,
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.RINGING,
                    sentAtMs = wall.get(),
                    preRingWarm = true,
                ),
            )
        )
        assertTrue(controller.activeCall!!.isPreRingWarm)

        // Foreign account incoming signal MUST be rejected!
        val bridgeB = FakeBridge(accountB, vaultB)
        val handleB = FakeSessionHandle(accountB, bridgeB)
        assertFalse(
            controller.onIncomingSignal(
                handleB,
                peer,
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = wall.get(),
                    reason = CallEndReason.DECLINED,
                ),
            )
        )
        assertEquals(CallSessionState.OUTGOING_DIALING, controller.activeCall?.sessionState)

        // Remote answer + ICE + ICE_RESTART + engine connected -> resolves CallMe!
        assertTrue(
            controller.onIncomingSignal(
                handleA,
                peer,
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.ANSWER,
                    sentAtMs = wall.get(),
                    sdp = validSdp,
                ),
            )
        )
        assertEquals(1, engine1.remoteAnswersApplied)
        assertTrue(
            controller.onIncomingSignal(
                handleA,
                peer,
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.ICE,
                    sentAtMs = wall.get(),
                    ice =
                        IceCandidatePayload(
                            "audio",
                            0,
                            "candidate:1 1 UDP 2122252543 192.0.2.1 54400 typ host",
                        ),
                ),
            )
        )
        assertEquals(1, engine1.remoteIceAdded)
        controller.handleEngineConnected(peer)
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
        assertEquals(listOf(peer), bridgeA.resolvedCallMePeers)

        assertTrue(
            controller.onIncomingSignal(
                handleA,
                peer,
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.ICE_RESTART,
                    sentAtMs = wall.get(),
                    sdp = validSdp,
                ),
            )
        )
        assertEquals(1, engine1.remoteIceRestartsApplied)

        // Mute, speaker, route selection, BT zero-PCM recovery!
        controller.toggleMute()
        assertTrue(controller.activeCall!!.muted)
        assertFalse(engine1.isMicEnabled)
        controller.toggleMute()
        assertFalse(controller.activeCall!!.muted)
        controller.toggleSpeaker()
        assertEquals(CallAudioRoute.SPEAKER, controller.activeCall!!.audioRoute)
        controller.selectAudioRoute(CallAudioRoute.BLUETOOTH)
        assertEquals(CallAudioRoute.BLUETOOTH, controller.activeCall!!.audioRoute)

        // Health tick: severe loss / BT zero-PCM triggers RED / health transition; usePhoneMic
        // recovers.
        audio1.pcmSnapshot =
            PcmFrameSnapshot(localVad = true, rawAllZero = true, zeroPcmFault = true)
        engine1.nextStats =
            VoiceCallStatsSnapshot(
                rxAudioPkts500ms = 20,
                rxLossPermille = 120,
                concealedMs500ms = 200,
                rttMs = 450,
                lastMediaRxMs = mono.get(),
            )
        repeat(4) {
            mono.addAndGet(500L)
            controller.runHealthTick()
        }
        assertTrue(engine1.healthPacketsSent.size >= 4)
        controller.usePhoneMic()
        assertEquals(1, audio1.phoneMicSwitched)
        assertEquals(CallHealthState.CALM, controller.activeCall!!.healthState)

        // Instant Clips mode: switch -> send over DC -> send over signaling fallback -> receive
        // clip ->
        // slow-speed toggle -> 20 clean health ticks -> signalRecoveredInClipsMode ->
        // resumeLiveCall!
        controller.switchToInstantClips()
        assertEquals(CallSessionState.INSTANT_CLIPS, controller.activeCall?.sessionState)
        assertFalse(engine1.isMicEnabled)
        controller.sendInstantClipBytes("clip-dc", byteArrayOf(1, 2, 3, 4), 1200)
        assertEquals(listOf("clip-dc"), engine1.clipsSentOverDc)

        engine1.isClipsChannelOpen = false
        controller.sendInstantClipBytes("clip-sig", byteArrayOf(5, 6, 7), 900)
        assertTrue(
            bridgeA.sentSignals.any {
                it.second.type == CallSignalType.INSTANT_CLIP && it.second.clipId == "clip-sig"
            }
        )

        val incomingClipB64 = Base64.getEncoder().encodeToString(byteArrayOf(9, 8, 7, 6))
        assertTrue(
            controller.onIncomingSignal(
                handleA,
                peer,
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.INSTANT_CLIP,
                    sentAtMs = wall.get(),
                    clipId = "clip-in",
                    clipBase64 = incomingClipB64,
                    clipDurationMs = 1500,
                ),
            )
        )
        assertTrue(controller.activeCall!!.instantClips.any { it.id == "clip-in" && !it.outgoing })
        controller.toggleClipSlowSpeed()
        assertTrue(controller.activeCall!!.clipSlowSpeed)

        engine1.nextStats =
            VoiceCallStatsSnapshot(
                rxAudioPkts500ms = 25,
                rxLossPermille = 0,
                concealedMs500ms = 0,
                rttMs = 40,
                lastMediaRxMs = mono.get(),
            )
        repeat(20) {
            mono.addAndGet(500L)
            controller.runHealthTick()
        }
        assertTrue(controller.activeCall!!.signalRecoveredInClipsMode)
        controller.resumeLiveCall()
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)

        // Session close preserves active call & buffers outbound signals; reattach flushes!
        val bridgeA2 = FakeBridge(accountA, vaultA)
        controller.onSessionClosed(handleA)
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
        controller.sendOrBufferSignal(
            peer,
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.RINGING,
                sentAtMs = wall.get(),
            ),
        )
        controller.reattachBridge(bridgeA2)
        assertTrue(bridgeA2.sentSignals.any { it.second.type == CallSignalType.RINGING })

        // Starting a call on accountB automatically tears down accountA's active call!
        assertEquals(CallTrustGateResult.ALLOWED, controller.startOutgoingCall(handleB, peer))
        assertEquals(1, engine1.closed)
        assertEquals(1, audio1.released)
        controller.onAccountSignedOut()
        assertNull(controller.activeCall)
        assertTrue(clearedNotifications >= 1)

        // Pre-Ring ICE warm-up incoming call: mic strictly disabled while ringing, enabled on
        // answer,
        // concurrent second offer gets BUSY!
        val incomingCallId = UUID.randomUUID().toString()
        assertTrue(
            controller.onIncomingSignal(
                handleA,
                peer,
                CallSignalPayload(
                    callId = incomingCallId,
                    type = CallSignalType.OFFER,
                    sentAtMs = wall.get(),
                    sdp = validSdp,
                ),
            )
        )
        val engineIn = engines.last()
        assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)
        assertFalse(engineIn.isMicEnabled)
        assertFalse(controller.activeCall!!.micEnabledOnEngine)
        assertTrue(
            bridgeA.sentSignals.any {
                it.second.type == CallSignalType.RINGING && it.second.callId == incomingCallId
            }
        )

        val competingId = UUID.randomUUID().toString()
        assertFalse(
            controller.onIncomingSignal(
                handleA,
                peer,
                CallSignalPayload(
                    callId = competingId,
                    type = CallSignalType.OFFER,
                    sentAtMs = wall.get(),
                    sdp = validSdp,
                ),
            )
        )
        assertTrue(
            bridgeA.sentSignals.any {
                it.second.type == CallSignalType.BUSY && it.second.callId == competingId
            }
        )

        controller.answerIncomingCall()
        assertEquals(1, engineIn.answered)
        assertTrue(engineIn.isMicEnabled)
        controller.declineIncomingCall()
        assertEquals(CallSessionState.ENDED, controller.activeCall?.sessionState)
        controller.dismissEndedCall()
        assertNull(controller.activeCall)
    }

    @Test
    fun inboundAudioStatsTrackerSenderLinkPreviewSsrfAndAttachmentQuota() {
        // 1. InboundAudioStatsTracker computes deltas, loss permille, and concealed ms accurately.
        val tracker = InboundAudioStatsTracker()
        tracker.reset(1_000L)
        val first =
            tracker.compute(
                true,
                packetsRx = 100,
                packetsLost = 0,
                concealedSamples = 0,
                rttMs = 35,
                nowMonoMs = 1_500L,
            )
        assertEquals(0, first.rxAudioPkts500ms)
        val second =
            tracker.compute(
                true,
                packetsRx = 120,
                packetsLost = 5,
                concealedSamples = 4_800,
                rttMs = 50,
                nowMonoMs = 2_000L,
            )
        assertEquals(20, second.rxAudioPkts500ms)
        assertEquals(200, second.rxLossPermille) // 5 / 25 * 1000
        assertEquals(100, second.concealedMs500ms) // 4800 / 48
        assertEquals(2_000L, second.lastMediaRxMs)

        // 2. SenderLinkPreview.publicAddress blocks ALL non-public IPv4/IPv6 SSRF ranges!
        val blockedIps =
            listOf(
                "0.0.0.0",
                "127.0.0.1",
                "10.0.0.1",
                "100.64.0.1",
                "169.254.169.254",
                "172.16.0.1",
                "172.31.255.254",
                "192.168.1.1",
                "192.0.2.1",
                "192.88.99.1",
                "198.18.0.1",
                "198.51.100.1",
                "203.0.113.5",
                "224.0.0.1",
                "::1",
                "fe80::1",
                "fc00::1",
                "2001:db8::1",
                "2002::1",
            )
        for (ip in blockedIps) {
            assertFalse(
                "Expected SSRF block for $ip",
                SenderLinkPreview.publicAddress(InetAddress.getByName(ip)),
            )
        }
        val publicIps = listOf("1.1.1.1", "8.8.8.8", "93.184.216.34", "2606:4700:4700::1111")
        for (ip in publicIps) {
            assertTrue(
                "Expected public IP allowed for $ip",
                SenderLinkPreview.publicAddress(InetAddress.getByName(ip)),
            )
        }

        // 3. AttachmentManifest & MediaPart validation + AttachmentRepository LRU quota & verified
        // temp pruning.
        val validPart = MediaPart(UUID.randomUUID(), "original", 100, 128, "a".repeat(64))
        val validManifest =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.VOICE,
                key = ByteArray(32) { 5 },
                original = validPart,
                thumbnail = null,
                filename = "voice.m4a",
                contentType = "audio/mp4",
                durationMillis = 5000L,
            )
        assertEquals(validManifest, AttachmentManifest.parse(validManifest.json()))
        assertThrows(IllegalArgumentException::class.java) {
            validPart.copy(ciphertextBytes = 100).validate()
        }

        val dir = Files.createTempDirectory("vipi-quota-test").toFile()
        try {
            val f1 =
                File(dir, "1.ciphertext").apply {
                    writeBytes(ByteArray(400))
                    setLastModified(1_000L)
                }
            val f2 =
                File(dir, "2.ciphertext").apply {
                    writeBytes(ByteArray(400))
                    setLastModified(2_000L)
                }
            val f3 =
                File(dir, "3.ciphertext").apply {
                    writeBytes(ByteArray(400))
                    setLastModified(3_000L)
                }
            val f4 =
                File(dir, "4.ciphertext").apply {
                    writeBytes(ByteArray(400))
                    setLastModified(4_000L)
                }
            val unrelated = File(dir, "keep.txt").apply { writeBytes(ByteArray(500)) }

            // Cap at 900 bytes while protecting oldest f1 -> f2 & f3 evicted, f1 & f4 + unrelated
            // remain!
            AttachmentRepository.enforceDirectoryQuota(
                dir,
                maxBytes = 900L,
                protectedFiles = setOf(f1.name),
            )
            assertTrue(f1.exists())
            assertFalse(f2.exists())
            assertFalse(f3.exists())
            assertTrue(f4.exists())
            assertTrue(unrelated.exists())

            // Verified playback temp files prune down to maxFiles = 2 while keeping protectedName!
            val p1 =
                File(dir, "play-1.verified").apply {
                    writeBytes(ByteArray(100))
                    setLastModified(1_000L)
                }
            val p2 =
                File(dir, "play-2.verified").apply {
                    writeBytes(ByteArray(100))
                    setLastModified(2_000L)
                }
            val p3 =
                File(dir, "play-3.verified").apply {
                    writeBytes(ByteArray(100))
                    setLastModified(3_000L)
                }
            val p4 =
                File(dir, "play-4.verified").apply {
                    writeBytes(ByteArray(100))
                    setLastModified(4_000L)
                }
            AttachmentRepository.pruneVerifiedPlaybackFiles(
                dir,
                protectedName = p1.name,
                maxFiles = 2,
                maxBytes = 1024L,
            )
            assertTrue(p1.exists())
            assertFalse(p2.exists())
            assertFalse(p3.exists())
            assertTrue(p4.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
