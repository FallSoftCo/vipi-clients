package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.CallTrustGateResult
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.evaluatePeerVoiceCallGate
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.media.AudioPcmFrameInspector
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.TurnCredentialsClient
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6C1AppTest {
    private val validSdp =
        listOf(
                "v=0",
                "o=- 1 2 IN IP4 127.0.0.1",
                "s=-",
                "t=0 0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:01:23:45:67:89:AB:CD:EF:10:20:30:40:50:60:70:80",
                "a=rtpmap:111 opus/48000/2",
            )
            .joinToString("\r\n") + "\r\n"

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

        private fun checkTx() {
            check(inTx) { "Vault requires an atomic transaction" }
        }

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

    private class FakeVoiceEngine : VoiceCallMediaEngine {
        var listener: VoiceCallEngineListener? = null
        var preparedOfferCount = 0
        var answerCount = 0
        var addedRemoteIce = mutableListOf<IceCandidatePayload>()
        var sentHealthPackets = mutableListOf<CallHealthPacket>()
        var sentDcClips = mutableListOf<String>()
        var iceRestartCount = 0
        var closed = false
        var statsToReport = VoiceCallStatsSnapshot(rxAudioPkts500ms = 25, rttMs = 40)

        private var micEnabled = false
        private var remotePlayoutMuted = true
        private var redEnabled = false

        override val isMicEnabled: Boolean
            get() = micEnabled

        override val isRemotePlayoutMuted: Boolean
            get() = remotePlayoutMuted

        override val isRedEnabled: Boolean
            get() = redEnabled

        override var isClipsChannelOpen: Boolean = true

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            micEnabled = true
            remotePlayoutMuted = false
            listener.onLocalOfferReady("v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n", false)
        }

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            preparedOfferCount++
            // Pre-Ring ICE Warm-Up invariant: mic MUST stay disabled & remote muted while ringing!
            micEnabled = false
            remotePlayoutMuted = true
        }

        override fun answerIncomingCall() {
            answerCount++
            micEnabled = true
            remotePlayoutMuted = false
            listener?.onLocalAnswerReady("v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n")
        }

        override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) = Unit

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) {
            addedRemoteIce += candidate
        }

        override fun setMicrophoneMuted(muted: Boolean) {
            micEnabled = !muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) {
            remotePlayoutMuted = muted
        }

        override fun setRedEnabled(enabled: Boolean) {
            redEnabled = enabled
        }

        override fun restartIce() {
            iceRestartCount++
        }

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean {
            sentHealthPackets += packet
            return true
        }

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean {
            if (!isClipsChannelOpen) return false
            sentDcClips += clipId
            return true
        }

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) {
            onStats(statsToReport)
        }

        override fun close() {
            closed = true
            micEnabled = false
            remotePlayoutMuted = true
        }
    }

    private class FakeAudioController : CallAudioController {
        override var routeState = CallAudioRouteState()
        override var pcmSnapshot = PcmFrameSnapshot()
        val playedEarcons = mutableListOf<CallEarconKind>()
        var switchedToPhoneMicCount = 0
        var released = false

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (transient: Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) = Unit

        override fun startNetworkMonitor(onNetworkTransition: () -> Unit) = Unit

        override fun setSpeakerEnabled(enabled: Boolean) {
            routeState =
                routeState.copy(
                    activeRoute = if (enabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE,
                    speakerEnabled = enabled,
                )
        }

        override fun switchToPhoneMic() {
            switchedToPhoneMicCount++
            routeState = routeState.copy(activeRoute = CallAudioRoute.EARPIECE)
            pcmSnapshot = PcmFrameSnapshot()
        }

        override fun selectRoute(route: CallAudioRoute) {
            routeState =
                routeState.copy(
                    activeRoute = route,
                    speakerEnabled = route == CallAudioRoute.SPEAKER,
                )
        }

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) {
            playedEarcons += kind
        }

        override fun onPreEncoderPcm(
            bytes: ByteArray,
            sampleRateHz: Int,
            channels: Int,
            muted: Boolean,
        ) = Unit

        override fun release() {
            released = true
        }
    }

    private class FakeBridge(
        override val vault: VaultStore,
        override var blockedPeers: Set<UUID> = emptySet(),
        override var peersNeedingRecovery: Set<UUID> = emptySet(),
    ) : CallSignalingBridge {
        override val accountId: UUID = vault.account
        val sentSignals = mutableListOf<Pair<UUID, CallSignalPayload>>()
        var resolvedCallMePeers = mutableListOf<UUID>()

        override fun peerDisplayName(peer: UUID): String = "Maya"

        override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
            TurnCredentialsResult(
                iceServers =
                    listOf(IceServerConfig(listOf("turn:turn.mambovipi.app:3478"), "u", "p")),
                ttlSeconds = 3600,
                fromFallback = false,
            )

        override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
            sentSignals += peer to signal
        }

        override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) {
            resolvedCallMePeers += peer
            CallMeStore.resolveOnCallConnected(vault, peer.toString(), nowMs)
        }
    }

    @Test
    fun voiceCallControllerFailsClosedOnUntrustedBlockedAndIdentityChangedPeers() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val bridge = FakeBridge(vault)
        var engineCreatedCount = 0
        val controller =
            VoiceCallController(
                engineFactory = {
                    engineCreatedCount++
                    FakeVoiceEngine()
                },
                audioFactory = { FakeAudioController() },
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                autoStartTimers = false,
            )
        val offer =
            CallSignalPayload(
                callId = UUID.randomUUID().toString(),
                type = CallSignalType.OFFER,
                sentAtMs = 1_000_000L,
                sdp = validSdp,
            )

        // 1. Untrusted Message Request -> fail closed on outgoing AND incoming
        assertEquals(
            CallTrustGateResult.UNTRUSTED_MESSAGE_REQUEST,
            controller.startOutgoingCall(bridge, peer),
        )
        assertFalse(controller.onIncomingSignal(bridge, peer, offer, nowMs = 1_001_000L))
        assertNull(controller.activeCall)
        assertEquals(0, engineCreatedCount)
        assertTrue(bridge.sentSignals.isEmpty())

        // 2. Accept peer, then mark blocked -> fail closed
        MessageRequests.accept(vault, peer)
        bridge.blockedPeers = setOf(peer)
        assertEquals(CallTrustGateResult.BLOCKED_PEER, controller.startOutgoingCall(bridge, peer))
        assertFalse(controller.onIncomingSignal(bridge, peer, offer, nowMs = 1_001_000L))
        assertEquals(0, engineCreatedCount)

        // 3. Unblock, then mark unreviewed peer-recovery-needed -> fail closed
        bridge.blockedPeers = emptySet()
        vault.transaction { vault.put("peer-recovery-needed", peer.toString(), byteArrayOf(1)) }
        assertEquals(
            CallTrustGateResult.IDENTITY_CHANGED_UNVERIFIED,
            controller.startOutgoingCall(bridge, peer),
        )
        assertFalse(controller.onIncomingSignal(bridge, peer, offer, nowMs = 1_001_000L))
        assertEquals(0, engineCreatedCount)

        // 4. Confirm recovery (clears peer-recovery-needed, keeps payment-only identity-change) ->
        // voice calls are ALLOWED (matching iOS), while stale offers (>45s old) are still rejected.
        vault.transaction {
            vault.remove("peer-recovery-needed", peer.toString())
            PeerPaymentProfileStore.markIdentityChangeInTransaction(vault, peer)
        }
        assertEquals(CallTrustGateResult.ALLOWED, evaluatePeerVoiceCallGate(bridge, peer))
        assertFalse(controller.onIncomingSignal(bridge, peer, offer, nowMs = 1_046_000L))
        assertEquals(0, engineCreatedCount)
    }

    @Test
    fun preRingIceWarmUpKeepsMicDisabledUntilAnswerAndAutoClearsCallMeOnConnect() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val now = 1_765_670_400_000L
        MessageRequests.accept(vault, peer)

        // Seed an active incoming "Call Me" ping for this peer
        val ping =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.FREE_FOR_30M,
                urgency = CallMeUrgency.SOON,
                topic = "Quick catchup",
                nowMs = now,
            )
        vault.transaction { CallMeStore.receiveInTransaction(vault, peer, ping, now) }
        assertNotNull(CallMeStore.activeForPeer(vault, peer, now + 1_000L))

        val bridge = FakeBridge(vault)
        lateinit var engine: FakeVoiceEngine
        val controller =
            VoiceCallController(
                engineFactory = { FakeVoiceEngine().also { engine = it } },
                audioFactory = { FakeAudioController() },
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                wallClockMs = { now + 2_000L },
                monoClockMs = { 10_000L },
                autoStartTimers = false,
            )

        val callId = UUID.randomUUID().toString()
        val offer =
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.OFFER,
                sentAtMs = now + 1_000L,
                sdp = validSdp,
                preRingWarm = true,
            )

        // Incoming offer triggers Pre-Ring ICE Warm-Up immediately while ringing
        assertTrue(controller.onIncomingSignal(bridge, peer, offer, nowMs = now + 2_000L))
        assertEquals(1, engine.preparedOfferCount)
        assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)
        assertTrue(controller.activeCall?.isPreRingWarm == true)

        // STRICT INVARIANT: mic disabled & remote playout muted while ringing, even if ICE warms up
        assertFalse(engine.isMicEnabled)
        assertTrue(engine.isRemotePlayoutMuted)
        assertFalse(controller.activeCall?.micEnabledOnEngine == true)
        assertEquals(CallSignalType.RINGING, bridge.sentSignals.last().second.type)
        assertTrue(bridge.sentSignals.last().second.preRingWarm)

        // ICE candidate received while ringing is immediately applied to warm PeerConnection
        val cand =
            IceCandidatePayload("0", 0, "candidate:1 1 UDP 2122252543 192.0.2.9 50000 typ host")
        assertTrue(
            controller.onIncomingSignal(
                bridge,
                peer,
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.ICE,
                    sentAtMs = now + 2_100L,
                    ice = cand,
                ),
                nowMs = now + 2_100L,
            )
        )
        assertEquals(listOf(cand), engine.addedRemoteIce)

        // Even if ICE reports CONNECTED during pre-ring warm-up, call stays INCOMING_RINGING &
        // muted!
        engine.listener?.onConnectionStateChanged(
            connected = true,
            disconnected = false,
            failed = false,
        )
        assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)
        assertFalse(engine.isMicEnabled)
        assertNotNull(CallMeStore.activeForPeer(vault, peer, now + 2_500L))

        // User taps Answer -> mic enables, remote unmutes, ANSWER SDP sent
        controller.answerIncomingCall()
        assertEquals(1, engine.answerCount)
        assertTrue(engine.isMicEnabled)
        assertFalse(engine.isRemotePlayoutMuted)
        assertEquals(CallSessionState.CONNECTING, controller.activeCall?.sessionState)
        assertEquals(CallSignalType.ANSWER, bridge.sentSignals.last().second.type)

        // Connection completes -> transitions to CONNECTED and AUTOMATICALLY clears CallMeStore!
        engine.listener?.onConnectionStateChanged(
            connected = true,
            disconnected = false,
            failed = false,
        )
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
        assertEquals(listOf(peer), bridge.resolvedCallMePeers)
        assertNull(CallMeStore.activeForPeer(vault, peer, now + 3_000L))
    }

    @Test
    fun instantClipsModeSwitchFallbackAndBtZeroPcmRouteGuardWorkEndToEnd() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        MessageRequests.accept(vault, peer)
        val bridge = FakeBridge(vault)
        lateinit var engine: FakeVoiceEngine
        lateinit var audio: FakeAudioController
        var monoNow = 10_000L

        val controller =
            VoiceCallController(
                engineFactory = { FakeVoiceEngine().also { engine = it } },
                audioFactory = { FakeAudioController().also { audio = it } },
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                wallClockMs = { 1_765_670_400_000L },
                monoClockMs = { monoNow },
                autoStartTimers = false,
            )

        assertEquals(CallTrustGateResult.ALLOWED, controller.startOutgoingCall(bridge, peer))
        engine.listener?.onConnectionStateChanged(
            connected = true,
            disconnected = false,
            failed = false,
        )
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)

        // Simulate BT HFP zero-PCM lockup via AudioPcmFrameInspector + 1-tap phone mic recovery
        val inspector = AudioPcmFrameInspector()
        val zero20ms = ByteArray(1920) // 960 samples @ 48kHz mono = 20ms of exact 0x0000
        repeat(42) { idx ->
            inspector.onPcm16LeFrame(zero20ms, 48_000, 1, muted = false, nowMs = 1_000L + idx * 20L)
        }
        assertTrue(inspector.latest.zeroPcmFault)

        audio.routeState = CallAudioRouteState(activeRoute = CallAudioRoute.BLUETOOTH)
        audio.pcmSnapshot = inspector.latest
        controller.runHealthTick()
        monoNow += 900L
        controller.runHealthTick()
        assertEquals(CallHealthState.MIC_ROUTE_FAULT, controller.activeCall?.healthState)
        assertTrue(CallEarconKind.MIC_FAULT in audio.playedEarcons)

        // 1-tap [Use Phone Mic] switches off BT without dropping the call
        controller.usePhoneMic()
        assertEquals(1, audio.switchedToPhoneMicCount)
        assertEquals(CallHealthState.CALM, controller.activeCall?.healthState)
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)

        // Switch to Instant Clips mode: mutes duplex mic, sends clips over DC and falls back to
        // E2EE signaling
        controller.switchToInstantClips()
        assertEquals(CallSessionState.INSTANT_CLIPS, controller.activeCall?.sessionState)
        assertFalse(engine.isMicEnabled)

        val clipId1 = UUID.randomUUID().toString()
        controller.sendInstantClipBytes(clipId1, byteArrayOf(1, 2, 3, 4), durationMs = 2_400)
        assertEquals(listOf(clipId1), engine.sentDcClips)
        assertEquals(1, controller.activeCall?.instantClips?.size)

        // Close SCTP clips channel -> seamlessly falls back to E2EE
        // call_signal(type="instant_clip")
        engine.isClipsChannelOpen = false
        val clipId2 = UUID.randomUUID().toString()
        controller.sendInstantClipBytes(clipId2, byteArrayOf(5, 6, 7, 8), durationMs = 1_800)
        val fallbackSignal = bridge.sentSignals.last().second
        assertEquals(CallSignalType.INSTANT_CLIP, fallbackSignal.type)
        assertEquals(clipId2, fallbackSignal.clipId)
        assertNotNull(fallbackSignal.clipBase64)

        // Toggle 0.75x learner replay speed & resume live duplex call
        assertFalse(controller.activeCall?.clipSlowSpeed == true)
        controller.toggleClipSlowSpeed()
        assertTrue(controller.activeCall?.clipSlowSpeed == true)
        controller.resumeLiveCall()
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
        assertTrue(engine.isMicEnabled)
    }

    @Test
    fun turnCredentialsClientParsesServersRejectsBadUrlsAndFallsBackOn503() = runBlocking {
        val device = DeviceCredential(UUID.randomUUID(), "secret")

        // Valid response with mixed valid/malicious URLs
        val validTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    assertEquals("POST", method)
                    assertEquals(TurnCredentialsClient.ENDPOINT_PATH, path)
                    return JSONObject(
                        """{
                          "ttl_seconds": 1800,
                          "ice_servers": [
                            {
                              "urls": [
                                "stun:stun.cloudflare.com:3478",
                                "turns:turn.cloudflare.com:5349?transport=tcp",
                                "https://evil.example.com/ssrf"
                              ],
                              "username": "cf-user",
                              "credential": "cf-pass"
                            }
                          ]
                        }"""
                    )
                }
            }
        val parsed = TurnCredentialsClient.fetch(validTransport, device)
        assertFalse(parsed.fromFallback)
        assertEquals(1800, parsed.ttlSeconds)
        assertEquals(1, parsed.iceServers.size)
        assertEquals(
            listOf(
                "stun:stun.cloudflare.com:3478",
                "turns:turn.cloudflare.com:5349?transport=tcp",
            ),
            parsed.iceServers.first().urls,
        )
        assertEquals("cf-user", parsed.iceServers.first().username)
        assertEquals("cf-pass", parsed.iceServers.first().credential)

        // Graceful STUN fallback on 503 ServiceFailure
        val unavailableTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject = throw ServiceFailure(503, "turn_unavailable")
            }
        val fallback = TurnCredentialsClient.fetch(unavailableTransport, device)
        assertTrue(fallback.fromFallback)
        assertTrue(fallback.iceServers.first().urls.any { it.startsWith("stun:") })
    }

    @Test
    fun callSignalRoundTripsInChatFeaturesAndRoutedMessageEmitsUrgencyCall() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val callId = UUID.randomUUID().toString()
        val signal =
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.OFFER,
                sentAtMs = 1_765_670_400_000L,
                sdp = validSdp,
                preRingWarm = true,
            )
        val features = ChatFeatures(callSignal = signal)
        assertTrue(features.isNonTimelineEvent)

        val wire = JSONObject().put("text", signal.fallbackText())
        features.writeWire(wire)
        assertFalse(wire.has("chat_features"))
        assertTrue(wire.has(CallSignalPayload.FIELD_NAME))

        val draft =
            DraftChat(msgId, peer, signal.fallbackText(), 1_765_670_400_000L, features = features)
        assertEquals(signal, DraftChat.parse(draft.encode()).features.callSignal)

        val env = ChatEnvelope(msgId, self, peer, 1_765_670_400_000L, 4, ByteArray(32) { 7 })
        val stored = StoredChat(env, signal.fallbackText(), "delivered", features = features)
        assertEquals(signal, StoredChat.parse(stored.encode()).features.callSignal)

        // Verify urgency = "call" on 1:1 RoutedMessage.sendJSON()
        val routed =
            RoutedMessage(
                envelope = env,
                senderDevice = UUID.randomUUID(),
                recipientDevice = UUID.randomUUID(),
                urgency = "call",
            )
        val sendBody = routed.sendJSON()
        assertEquals("call", sendBody.getString("urgency"))
        assertFalse(sendBody.has("required_chat_features_version"))
    }
}
