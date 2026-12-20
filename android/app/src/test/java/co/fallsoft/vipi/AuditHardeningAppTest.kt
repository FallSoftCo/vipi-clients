package co.fallsoft.vipi

import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CallMeWindow
import co.fallsoft.vipi.chat.CallSessionHandle
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.chat.PeerTimezoneStore
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.isPaymentRequestIdentityLocked
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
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
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Comprehensive regression suite covering every P0, P1, and P2 audit hardening fix in `:app`. */
class AuditHardeningAppTest {
    private val validSdp =
        listOf(
                "v=0",
                "o=- 1 2 IN IP4 127.0.0.1",
                "s=-",
                "t=0 0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "c=IN IP4 0.0.0.0",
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

        private fun checkTx() = check(inTx) { "Vault requires an atomic transaction" }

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

    private class TestVoiceEngine : VoiceCallMediaEngine {
        var listener: VoiceCallEngineListener? = null
        var prepareCalls = 0
        var answerCalls = 0
        var remoteIceRestartOffers = mutableListOf<String>()
        var closed = false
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
            prepareCalls++
            micEnabled = false
            remotePlayoutMuted = true
        }

        override fun answerIncomingCall() {
            answerCalls++
            micEnabled = true
            remotePlayoutMuted = false
            listener?.onLocalAnswerReady("v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n")
        }

        override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) {
            remoteIceRestartOffers += remoteOfferSdp
            listener?.onLocalAnswerReady("v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n")
        }

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) = Unit

        override fun setMicrophoneMuted(muted: Boolean) {
            micEnabled = !muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) {
            remotePlayoutMuted = muted
        }

        override fun setRedEnabled(enabled: Boolean) {
            if (redEnabled == enabled) return
            redEnabled = enabled
            // Mirrors WebRtcVoiceEngine mid-call RED renegotiation emitting ICE_RESTART (NEVER
            // OFFER)
            listener?.onLocalOfferReady("v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 63 111\r\n", true)
        }

        override fun restartIce() {
            listener?.onLocalOfferReady("v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n", true)
        }

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean = true

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean = isClipsChannelOpen

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) =
            onStats(VoiceCallStatsSnapshot(rxAudioPkts500ms = 25, rttMs = 40))

        override fun close() {
            closed = true
            micEnabled = false
            remotePlayoutMuted = true
        }
    }

    private class TestAudioController : CallAudioController {
        override var routeState = CallAudioRouteState()
        override var pcmSnapshot = PcmFrameSnapshot()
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

        override fun switchToPhoneMic() = Unit

        override fun selectRoute(route: CallAudioRoute) {
            routeState =
                routeState.copy(
                    activeRoute = route,
                    speakerEnabled = route == CallAudioRoute.SPEAKER,
                )
        }

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) = Unit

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

    private class RecordingBridge(
        override val vault: VaultStore,
        val peerName: String = "Maya",
        var turnProvider: suspend () -> TurnCredentialsResult = {
            TurnCredentialsResult(emptyList(), ttlSeconds = 300, fromFallback = false)
        },
        val sentSignals: MutableList<Pair<UUID, CallSignalPayload>> = mutableListOf(),
        override val sessionHandle: CallSessionHandle? = null,
    ) : CallSignalingBridge {
        override val accountId: UUID = vault.account
        override var blockedPeers: Set<UUID> = emptySet()
        override var peersNeedingRecovery: Set<UUID> = emptySet()

        override fun peerDisplayName(peer: UUID): String = peerName

        override suspend fun fetchTurnCredentials(): TurnCredentialsResult = turnProvider()

        override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
            sentSignals += peer to signal
        }

        override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
    }

    private class FakeSessionHandle(
        private val vault: VaultStore,
        override val sessionAccountId: UUID = vault.account,
        val sentSignals: MutableList<Pair<UUID, CallSignalPayload>> = mutableListOf(),
    ) : CallSessionHandle {
        override var isSessionClosed: Boolean = false

        override fun createCallSignalingBridge(): CallSignalingBridge =
            RecordingBridge(vault = vault, sentSignals = sentSignals, sessionHandle = this)
    }

    private fun seedTrustedPeer(vault: VaultStore, peer: UUID) {
        MessageRequests.accept(vault, peer)
    }

    private fun newController(
        engine: TestVoiceEngine,
        audio: TestAudioController,
        nowMs: AtomicLong = AtomicLong(1_700_000_000_000L),
        monoMs: AtomicLong = AtomicLong(10_000L),
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    ): VoiceCallController =
        VoiceCallController(
            engineFactory = { engine },
            audioFactory = { audio },
            scope = scope,
            wallClockMs = { nowMs.get() },
            monoClockMs = { monoMs.get() },
            autoStartTimers = false,
        )

    @Test
    fun fastAnswerWhileTurnCredentialsAreInFlightCompletesCleanlyWithoutHanging() = runBlocking {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        seedTrustedPeer(vault, peer)
        val turnGate = CompletableDeferred<TurnCredentialsResult>()
        val bridge = RecordingBridge(vault, turnProvider = { turnGate.await() })
        val engine = TestVoiceEngine()
        val audio = TestAudioController()
        val now = AtomicLong(1_700_000_000_000L)
        val controller = newController(engine = engine, audio = audio, nowMs = now)

        val callId = UUID.randomUUID().toString()
        controller.onIncomingSignal(
            bridge = bridge,
            peer = peer,
            signal =
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.OFFER,
                    sentAtMs = now.get(),
                    sdp = validSdp,
                ),
            nowMs = now.get(),
        )
        assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)
        assertEquals(0, engine.prepareCalls)

        // User taps Answer BEFORE fetchTurnCredentials resolves!
        controller.answerIncomingCall()
        assertEquals(CallSessionState.CONNECTING, controller.activeCall?.sessionState)
        assertEquals(0, engine.answerCalls)
        assertTrue(bridge.sentSignals.none { it.second.type == CallSignalType.ANSWER })

        // TURN credentials arrive -> controller prepares offer AND immediately fulfills
        // pendingAnswer
        turnGate.complete(
            TurnCredentialsResult(emptyList(), ttlSeconds = 300, fromFallback = false)
        )

        assertEquals(1, engine.prepareCalls)
        assertEquals(1, engine.answerCalls)
        assertTrue(engine.isMicEnabled)
        assertFalse(engine.isRemotePlayoutMuted)
        assertTrue(bridge.sentSignals.any { it.second.type == CallSignalType.ANSWER })
    }

    @Test
    fun sessionCloseDoesNotAutoHangupActiveCallAndAccountSignOutDoes() = runBlocking {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        seedTrustedPeer(vault, peer)
        val backgroundSession = FakeSessionHandle(vault)
        val engine = TestVoiceEngine()
        val audio = TestAudioController()
        val now = AtomicLong(1_700_000_000_000L)
        val controller = newController(engine = engine, audio = audio, nowMs = now)

        val callId = UUID.randomUUID().toString()
        controller.attachSession(backgroundSession)
        controller.onIncomingSignal(
            session = backgroundSession,
            peer = peer,
            signal =
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.OFFER,
                    sentAtMs = now.get(),
                    sdp = validSdp,
                ),
            nowMs = now.get(),
        )
        assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)

        // Simulate InboxWorker finishing its transient ChatSession via real onSessionClosed:
        // call MUST STAY ALIVE without hanging up!
        backgroundSession.isSessionClosed = true
        controller.onSessionClosed(backgroundSession)
        assertNull(controller.activeBridge)
        assertEquals(CallSessionState.INCOMING_RINGING, controller.activeCall?.sessionState)
        assertFalse(engine.closed)
        assertTrue(backgroundSession.sentSignals.none { it.second.type == CallSignalType.HANGUP })

        // Answering while bridge is momentarily detached buffers ANSWER until foreground session
        // attaches via real attachSession(...)
        controller.answerIncomingCall()
        assertEquals(CallSessionState.CONNECTING, controller.activeCall?.sessionState)

        val foregroundSession = FakeSessionHandle(vault)
        controller.attachSession(foregroundSession)
        assertNotNull(controller.activeBridge)
        assertTrue(
            "Buffered ANSWER must flush to newly attached foreground session",
            foregroundSession.sentSignals.any { it.second.type == CallSignalType.ANSWER },
        )

        // Transition to CONNECTED and verify another transient session close STILL preserves call
        engine.listener?.onConnectionStateChanged(
            connected = true,
            disconnected = false,
            failed = false,
        )
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
        foregroundSession.isSessionClosed = true
        controller.onSessionClosed(foregroundSession)
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
        assertFalse(engine.closed)

        // Reattaching a fresh session for the same account keeps call alive
        val resumedSession = FakeSessionHandle(vault)
        controller.attachSession(resumedSession)
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)

        // Explicit account sign-out MUST tear down the active call
        controller.onAccountSignedOut()
        assertNull(controller.activeCall)
        assertTrue(engine.closed)

        // Switching to a different account session also terminates any active call
        val engine2 = TestVoiceEngine()
        val controller2 =
            newController(engine = engine2, audio = TestAudioController(), nowMs = now)
        val sameAcctSession = FakeSessionHandle(vault)
        controller2.startOutgoingCall(sameAcctSession, peer)
        assertEquals(CallSessionState.OUTGOING_DIALING, controller2.activeCall?.sessionState)
        val differentAcctSession =
            FakeSessionHandle(InMemoryVaultStore(account = UUID.randomUUID()))
        controller2.attachSession(differentAcctSession)
        assertNull("Account switch must terminate previous account's call", controller2.activeCall)
        assertTrue(engine2.closed)
    }

    @Test
    fun midCallRedRenegotiationUsesSilentIceRestartAndIncomingIceRestartPreservesConnectedState() =
        runBlocking {
            val vault = InMemoryVaultStore()
            val peer = UUID.randomUUID()
            seedTrustedPeer(vault, peer)
            val bridge = RecordingBridge(vault)
            val engine = TestVoiceEngine()
            val audio = TestAudioController()
            val now = AtomicLong(1_700_000_000_000L)
            val controller = newController(engine = engine, audio = audio, nowMs = now)

            controller.startOutgoingCall(bridge, peer)
            val callId = requireNotNull(controller.activeCall?.callId)
            bridge.sentSignals.clear()

            engine.listener?.onConnectionStateChanged(
                connected = true,
                disconnected = false,
                failed = false,
            )
            assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)

            // Mid-call RED toggle triggers renegotiation via silent ICE_RESTART, NEVER loud OFFER
            engine.setRedEnabled(true)
            val emitted = bridge.sentSignals.map { it.second }
            assertEquals(1, emitted.size)
            assertEquals(CallSignalType.ICE_RESTART, emitted.single().type)
            assertTrue(emitted.single().isSilentOnWire)
            assertFalse(emitted.single().requiresCallUrgency)
            bridge.sentSignals.clear()

            // Incoming ICE_RESTART on an active CONNECTED call applies offer & answers without
            // degrading state
            controller.onIncomingSignal(
                bridge = bridge,
                peer = peer,
                signal =
                    CallSignalPayload(
                        callId = callId,
                        type = CallSignalType.ICE_RESTART,
                        sentAtMs = now.get(),
                        sdp = validSdp,
                    ),
                nowMs = now.get(),
            )
            assertEquals(1, engine.remoteIceRestartOffers.size)
            assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
            assertTrue(bridge.sentSignals.any { it.second.type == CallSignalType.ANSWER })
        }

    @Test
    fun incomingInstantClipModeSwitchMutesMicAndRemotePlayoutUntilResumed() = runBlocking {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        seedTrustedPeer(vault, peer)
        val bridge = RecordingBridge(vault)
        val engine = TestVoiceEngine()
        val audio = TestAudioController()
        val now = AtomicLong(1_700_000_000_000L)
        val controller = newController(engine = engine, audio = audio, nowMs = now)

        controller.startOutgoingCall(bridge, peer)
        val callId = requireNotNull(controller.activeCall?.callId)
        engine.listener?.onConnectionStateChanged(
            connected = true,
            disconnected = false,
            failed = false,
        )
        assertTrue(engine.isMicEnabled)
        assertFalse(engine.isRemotePlayoutMuted)

        controller.onIncomingSignal(
            bridge = bridge,
            peer = peer,
            signal =
                CallSignalPayload(
                    callId = callId,
                    type = CallSignalType.INSTANT_CLIP,
                    sentAtMs = now.get(),
                ),
            nowMs = now.get(),
        )
        assertEquals(CallSessionState.INSTANT_CLIPS, controller.activeCall?.sessionState)
        assertFalse("Mic must mute on incoming INSTANT_CLIP mode switch", engine.isMicEnabled)
        assertTrue(
            "Remote playout must mute on incoming INSTANT_CLIP mode switch",
            engine.isRemotePlayoutMuted,
        )

        controller.resumeLiveCall()
        assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)
        assertFalse("Remote playout restored when resuming live call", engine.isRemotePlayoutMuted)
        assertTrue("Mic restored when resuming live call", engine.isMicEnabled)
    }

    @Test
    fun identityChangeLockBlocksPaymentRequestTimezoneAndCallMeUntilVerified() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val attacker = UUID.randomUUID()
        seedTrustedPeer(vault, peer)

        // Initially unlocked for authentic peer creditor
        assertFalse(isPaymentRequestIdentityLocked(vault, peer, peer.toString(), isDebtor = true))
        // Spoofed creditorId != peer AND non-UUID creditorId in a 1:1 DM are ALWAYS hard-locked
        assertTrue(
            isPaymentRequestIdentityLocked(vault, peer, attacker.toString(), isDebtor = true)
        )
        assertTrue(
            "Non-UUID creditorId must fail closed",
            isPaymentRequestIdentityLocked(vault, peer, "not-a-uuid", isDebtor = true),
        )
        assertTrue(
            "Blank creditorId must fail closed",
            isPaymentRequestIdentityLocked(vault, peer, "", isDebtor = true),
        )

        // Persist timezone & Call Me before identity change
        vault.transaction {
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 10L).put("tz", "Europe/London"),
                now = 1_000L,
            )
            CallMeStore.receiveInTransaction(
                vault,
                peer,
                CallMePayload(
                    id = UUID.randomUUID().toString(),
                    action = CallMeAction.REQUEST,
                    urgency = CallMeUrgency.SOON,
                    window = CallMeWindow.WHEN_FREE,
                    delayMin = 0,
                    expiresAtMs = 60_000L,
                ),
                nowMs = 1_000L,
            )
        }
        assertNotNull(PeerTimezoneStore.peerTimezone(vault, peer))
        assertNotNull(CallMeStore.activeForPeer(vault, peer, nowMs = 2_000L))

        // 1. Unreviewed recovery (`peer-recovery-needed`) blocks payments, timezone, AND Call Me
        vault.transaction { vault.put("peer-recovery-needed", peer.toString(), byteArrayOf(1)) }
        assertNull(PeerTimezoneStore.peerTimezone(vault, peer))
        assertNull(CallMeStore.activeForPeer(vault, peer, nowMs = 2_000L))
        val outDuringRecovery = JSONObject().put("text", "hi")
        vault.transaction {
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                outDuringRecovery,
                peer,
                "dev-1",
                UUID.randomUUID(),
                currentZoneId = "America/New_York",
                now = 2_500L,
            )
        }
        assertFalse(outDuringRecovery.has(PeerTimezoneHint.FIELD_NAME))

        // 2. Simulate SignalKeys.confirmRecovery completing recovery -> clears peer-recovery-needed
        // and sets "identity-change" until manual verification clears it.
        // Payments remain locked until verified, while non-payment features (timezone & Call Me)
        // resume immediately once recovery is confirmed (matching iOS).
        vault.transaction {
            SignalKeys.recordPeerIdentityRecoveredInTransaction(vault, peer)
            assertNull(vault.get("peer-recovery-needed", peer.toString()))
        }
        assertTrue(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, peer))
        assertTrue(isPaymentRequestIdentityLocked(vault, peer, peer.toString(), isDebtor = true))
        assertNotNull(PeerTimezoneStore.peerTimezone(vault, peer))
        assertNotNull(CallMeStore.activeForPeer(vault, peer, nowMs = 2_000L))

        val outAfterRecovery = JSONObject().put("text", "hi")
        vault.transaction {
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                outAfterRecovery,
                peer,
                "dev-1",
                UUID.randomUUID(),
                currentZoneId = "America/New_York",
                now = 3_000L,
            )
        }
        assertTrue(outAfterRecovery.has(PeerTimezoneHint.FIELD_NAME))

        // 3. Manual verification clears the payment identity-change lock as well
        vault.transaction { PeerPaymentProfileStore.clearIdentityChangeInTransaction(vault, peer) }
        assertFalse(isPaymentRequestIdentityLocked(vault, peer, peer.toString(), isDebtor = true))
        assertNotNull(PeerTimezoneStore.peerTimezone(vault, peer))
        assertNotNull(CallMeStore.activeForPeer(vault, peer, nowMs = 4_000L))
        val outAfterVerify = JSONObject().put("text", "hi again")
        vault.transaction {
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault,
                outAfterVerify,
                peer,
                "dev-1",
                UUID.randomUUID(),
                currentZoneId = "America/New_York",
                now = 4_500L,
            )
        }
        assertTrue(
            "Verified peer must resume emitting canonical timezone_hint",
            outAfterVerify.has(PeerTimezoneHint.FIELD_NAME),
        )
    }

    @Test
    fun collabStoreRejectsNonMemberDmTabSplitMirrorAndAllowsApprovedMemberWithoutTampering() {
        val vault = InMemoryVaultStore()
        val member = UUID.randomUUID()
        val outsider = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        seedTrustedPeer(vault, member)
        seedTrustedPeer(vault, outsider)

        val groupRef = ConversationRef.Group(groupId)
        val splitId = UUID.randomUUID().toString()
        val split =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = "Cabin Rental",
                currency = "USD",
                totalMinor = 20_000L,
                creditorId = vault.account.toString(),
                sharesMinor =
                    mapOf(vault.account.toString() to 10_000L, member.toString() to 10_000L),
                groupId = groupId.toString(),
                nowMs = 10_000L,
            )
        VipiCollabStore.applyLocal(vault, groupRef, split)

        // Seed approved roster containing ONLY self + member (NOT outsider)
        vault.transaction {
            val roster =
                JSONObject()
                    .put("group_id", groupId.toString())
                    .put("revision", 1)
                    .put(
                        "members",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("user_id", vault.account.toString())
                                    .put("role", "owner")
                            )
                            .put(
                                JSONObject().put("user_id", member.toString()).put("role", "member")
                            ),
                    )
            vault.put(
                "group-approved",
                groupId.toString(),
                roster.toString().toByteArray(Charsets.UTF_8),
            )
        }

        // Outsider sends DM patch targeting groupId -> MUST NOT mirror into group split!
        val outsiderPatch =
            TabSplitCollabCodec.buildMarkSentPatch(split, outsider.toString(), "venmo", 15_000L)
        vault.transaction {
            VipiCollabStore.receiveInTransaction(
                vault,
                ConversationRef.Direct(outsider),
                outsider,
                outsiderPatch,
            )
        }
        val groupAfterOutsider = VipiCollabStore.get(vault, groupRef, splitId)!!
        assertNull(
            "Outsider must never mirror into group split",
            groupAfterOutsider.actorState[outsider.toString()],
        )

        // Active member sends DM mark_sent patch -> mirrors cleanly!
        val memberPatch =
            TabSplitCollabCodec.buildMarkSentPatch(split, member.toString(), "venmo", 20_000L)
        vault.transaction {
            VipiCollabStore.receiveInTransaction(
                vault,
                ConversationRef.Direct(member),
                member,
                memberPatch,
            )
        }
        val groupAfterMember = VipiCollabStore.get(vault, groupRef, splitId)!!
        assertEquals(
            TabSettlementState.CLAIMED_PAID,
            TabSplitCollabCodec.settlementState(groupAfterMember, member.toString()),
        )
    }

    @Test
    fun groupSilentWireEmissionAndTimelineCleanlinessMatchIos() {
        val groupId = UUID.randomUUID()
        val self = UUID.randomUUID()
        val baseSplit =
            TabSplitCollabCodec.createSplitObject(
                splitId = "split-silent",
                title = "Lunch",
                currency = "USD",
                totalMinor = 2000L,
                creditorId = self.toString(),
                sharesMinor = mapOf(self.toString() to 1000L),
                groupId = null,
                nowMs = 10_000L,
            )
        val patch =
            TabSplitCollabCodec.buildMarkSentPatch(baseSplit, self.toString(), "venmo", 12_000L)

        // Collab PATCH (without payment_request) & Call Me follow-up are non-timeline events
        assertTrue(ChatFeatures(collabObj = patch).isNonTimelineEvent)
        assertFalse(ChatFeatures(collabObj = baseSplit).isNonTimelineEvent)
        assertTrue(
            ChatFeatures(
                    callMe =
                        CallMePayload(
                            id = "c1",
                            action = CallMeAction.ACK,
                            urgency = CallMeUrgency.CASUAL,
                            window = CallMeWindow.WHEN_FREE,
                            delayMin = 0,
                            expiresAtMs = 60_000L,
                        )
                )
                .isNonTimelineEvent
        )
        assertFalse(
            ChatFeatures(
                    callMe =
                        CallMePayload(
                            id = "c2",
                            action = CallMeAction.REQUEST,
                            urgency = CallMeUrgency.SOON,
                            window = CallMeWindow.WHEN_FREE,
                            delayMin = 0,
                            expiresAtMs = 60_000L,
                        )
                )
                .isNonTimelineEvent
        )

        // GroupsCrypto fanout JSON emits "silent": true for silent group CRDT PATCH
        val silentPatchMessage =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = self,
                text = "Marked paid",
                createdAt = 12_000L,
                delivery = GroupDelivery.QUEUED,
                features = ChatFeatures(collabObj = patch),
                silent = true,
            )
        val fanoutJson =
            JSONObject(GroupsCrypto.buildFanoutRequestBody(silentPatchMessage, 1, JSONArray()))
        assertTrue(fanoutJson.optBoolean("silent", false))

        val normalMessage =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = self,
                text = "Hello group!",
                createdAt = 13_000L,
                delivery = GroupDelivery.QUEUED,
                silent = false,
            )
        val normalJson =
            JSONObject(GroupsCrypto.buildFanoutRequestBody(normalMessage, 1, JSONArray()))
        assertFalse(normalJson.has("silent"))
    }

    @Test
    fun untrustedMessageRequestsDoNotPersistPeerTimezoneOrPaymentProfileAtIngest() {
        val vault = InMemoryVaultStore()
        val stranger = UUID.randomUUID()

        vault.transaction {
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                stranger,
                JSONObject().put("version", 1).put("revision", 1L).put("tz", "Asia/Seoul"),
                now = 1_000L,
            )
            PeerPaymentProfileStore.receivePeerInTransaction(
                vault,
                stranger,
                JSONObject()
                    .put("version", 1)
                    .put("revision", 1L)
                    .put("default_currency", "USD")
                    .put(
                        "rails",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("kind", "venmo")
                                    .put("handle", "stranger")
                                    .put("currency", "USD")
                                    .put("priority", 1)
                            ),
                    ),
                requireDirectTrust = true,
            )
        }

        // Neither record may exist in the vault at all
        vault.transaction {
            assertNull(vault.get("peer-timezone", stranger.toString()))
            assertNull(vault.get(PeerPaymentProfileStore.KIND_PEER, stranger.toString()))
        }
        // Accepting later must not surface anything from the untrusted ingest
        MessageRequests.accept(vault, stranger)
        assertNull(PeerTimezoneStore.peerTimezone(vault, stranger))
        assertNull(PeerPaymentProfileStore.peerProfile(vault, stranger))
    }

    @Test
    fun historyBackupExportExcludesCallSignalsAndNonTimelineEvents() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val now = 1_700_000_000_000L

        val normalId = UUID.randomUUID()
        val callSignalId = UUID.randomUUID()
        val callMeAckId = UUID.randomUUID()

        val normalStored =
            StoredChat(
                envelope =
                    ChatEnvelope(
                        id = normalId,
                        sender = peer,
                        recipient = vault.account,
                        createdAt = now,
                        type = 2,
                        ciphertext = byteArrayOf(1, 2, 3),
                    ),
                text = "Real message",
                state = "delivered",
                features = ChatFeatures.EMPTY,
            )
        val signalStored =
            StoredChat(
                envelope =
                    ChatEnvelope(
                        id = callSignalId,
                        sender = peer,
                        recipient = vault.account,
                        createdAt = now + 1000L,
                        type = 2,
                        ciphertext = byteArrayOf(4, 5, 6),
                    ),
                text = " ",
                state = "delivered",
                features =
                    ChatFeatures(
                        callSignal =
                            CallSignalPayload(
                                callId = UUID.randomUUID().toString(),
                                type = CallSignalType.OFFER,
                                sentAtMs = now + 1000L,
                                sdp = validSdp,
                            )
                    ),
            )
        val callMeAckStored =
            StoredChat(
                envelope =
                    ChatEnvelope(
                        id = callMeAckId,
                        sender = peer,
                        recipient = vault.account,
                        createdAt = now + 2000L,
                        type = 2,
                        ciphertext = byteArrayOf(7, 8, 9),
                    ),
                text = "Free now",
                state = "delivered",
                features =
                    ChatFeatures(
                        callMe =
                            CallMePayload(
                                id = UUID.randomUUID().toString(),
                                action = CallMeAction.ACK,
                                urgency = CallMeUrgency.CASUAL,
                                window = CallMeWindow.WHEN_FREE,
                                delayMin = 0,
                                expiresAtMs = now + 60_000L,
                            )
                    ),
            )

        vault.transaction {
            vault.put("incoming", normalId.toString(), normalStored.encode())
            vault.put("incoming", callSignalId.toString(), signalStored.encode())
            vault.put("incoming", callMeAckId.toString(), callMeAckStored.encode())
        }

        val tempFile = Files.createTempFile("vipi-backup-hardening", ".vipibackup").toFile()
        try {
            val store = HistoryBackupStore(vault)
            assertNotNull(store.portable("incoming", normalStored.encode()))
            assertNull(store.portable("incoming", signalStored.encode()))
            assertNull(store.portable("incoming", callMeAckStored.encode()))
            val summary = store.export(tempFile, "correct-horse-battery-staple")
            assertEquals("Only the 1 real timeline message must be exported", 1, summary.messages)
            assertEquals(1, summary.peers)
            assertTrue(tempFile.length() > 0L)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun accountDeletionDeletesInstantClipsCacheAndGroupPurgeWipesDerivedStores() {
        val noBackup = Files.createTempDirectory("vipi-nobackup").toFile()
        val cache = Files.createTempDirectory("vipi-cache").toFile()
        try {
            val account = UUID.randomUUID()
            val clipsDir = File(cache, "call-instant-clips").apply { mkdirs() }
            val clipFile = File(clipsDir, "clip-123.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertTrue(clipFile.exists())

            AccountDeletion.deleteLocalMediaDirectories(noBackup, cache, account)
            assertFalse("call-instant-clips directory must be deleted", clipsDir.exists())
        } finally {
            noBackup.deleteRecursively()
            cache.deleteRecursively()
        }

        // Group purge wipes group sent-payment-profile AND PeerLearningContextStore
        val vault = InMemoryVaultStore()
        val groupId = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val groupRef = ConversationRef.Group(groupId)
        vault.transaction {
            vault.put(
                PeerPaymentProfileStore.KIND_SENT,
                "delivered:${groupRef.storageKey}:$peer:dev-1",
                JSONObject().put("revision", 1L).toString().toByteArray(Charsets.UTF_8),
            )
            PeerLearningContextStore.receivePeerInTransaction(
                vault = vault,
                ref = groupRef,
                peer = peer,
                raw =
                    JSONObject()
                        .put("version", 1)
                        .put("revision", 1L)
                        .put("known", "en")
                        .put("practice", "ja"),
            )
        }
        vault.transaction {
            assertTrue(vault.ids(PeerPaymentProfileStore.KIND_SENT).isNotEmpty())
            assertNotNull(PeerLearningContextStore.peerContextInTransaction(vault, groupRef, peer))
            GroupsStore.purgeGroupDerivedIndexesInTransaction(vault, groupId)
            assertTrue(
                "Group sent-payment-profile tracking must be purged",
                vault.ids(PeerPaymentProfileStore.KIND_SENT).isEmpty(),
            )
            assertNull(
                "Group PeerLearningContext must be purged",
                PeerLearningContextStore.peerContextInTransaction(vault, groupRef, peer),
            )
        }
    }

    @Test
    fun signOutLocallySerializesWithRefreshLockAndPreventsSessionResurrection() = runBlocking {
        val dir = Files.createTempDirectory("vipi-signout-lock-test").toFile()
        try {
            val keyProvider =
                object : PrivateRecordKeyProvider {
                    val keys = mutableMapOf<String, SecretKey>()

                    override fun getKey(alias: String): SecretKey? = keys[alias]

                    override fun generateKey(alias: String): SecretKey =
                        KeyGenerator.getInstance("AES")
                            .apply { init(256) }
                            .generateKey()
                            .also { keys[alias] = it }
                }
            val storage =
                object : PrivateRecordStorage {
                    override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

                    override fun writeAtomic(
                        baseFile: File,
                        bytes: ByteArray,
                        syncDirectory: () -> Unit,
                    ) {
                        baseFile.writeBytes(bytes)
                    }

                    override fun syncDirectory(directory: File) = Unit
                }
            val records = PrivateRecords(dir, keyProvider, storage)
            val nowMs = 1_700_000_000_000L
            val enc = Base64.getUrlEncoder().withoutPadding()
            fun jwt(expSec: Long): String {
                val h = enc.encodeToString("""{"alg":"RS256"}""".toByteArray())
                val p = enc.encodeToString("""{"sub":"user_lock_1","exp":$expSec}""".toByteArray())
                return "$h.$p.sig"
            }
            val expiredJwt = jwt(nowMs / 1000L - 600L)
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_lock_1")
                        .put("accessToken", expiredJwt)
                        .put("refreshToken", "rt-old")
                        .put("refreshedAtMs", nowMs - 600_000L)
                ),
            )

            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                    clockMs = { nowMs },
                )
            assertEquals("user_lock_1", auth.userID)

            val enteredNetwork = CompletableDeferred<Unit>()
            val releaseNetwork = CompletableDeferred<Unit>()
            val signOutDone = AtomicBoolean(false)

            auth.qualificationExchange = {
                enteredNetwork.complete(Unit)
                releaseNetwork.await()
                JSONObject()
                    .put("user", JSONObject().put("id", "user_lock_1"))
                    .put("access_token", jwt(nowMs / 1000L + 3600L))
                    .put("refresh_token", "rt-resurrected")
            }

            val refreshJob =
                async(Dispatchers.IO) {
                    try {
                        auth.accessToken("user_lock_1", expiredJwt)
                        null
                    } catch (err: Throwable) {
                        err
                    }
                }

            enteredNetwork.await()
            // signOutLocally() MUST return immediately without blocking on in-flight network I/O
            // (prevents Main-thread ANR when signing out during slow refresh).
            auth.signOutLocally()
            signOutDone.set(true)
            assertTrue("signOutLocally must not block on in-flight refresh", signOutDone.get())
            assertNull("userID must clear immediately on sign-out", auth.userID)
            assertNull("Session record must clear immediately on sign-out", records.read("session"))

            // Release the valid WorkOS refresh response and verify generation check rejects it
            // with SignInRequired (NOT JSONException) and NEVER resurrects the session.
            releaseNetwork.complete(Unit)
            val refreshError = refreshJob.await()
            assertTrue(
                "In-flight refresh must fail with SignInRequired on generation mismatch (got $refreshError)",
                refreshError is Authentication.SignInRequired,
            )

            assertNull("Signed-out userID must remain null", auth.userID)
            assertNull(
                "Session record must NEVER be resurrected after signOutLocally",
                records.read("session"),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun offlineVoiceTranscriberClampsZeroFormatAndCapsDecodedPcmAt120Seconds() {
        val samplePcm = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        repeat(16) { samplePcm.putShort(1200) }
        val bytes = samplePcm.array()

        // Zero / negative sampleRate & channelCount must never divide by zero
        val zeroRateOut = ByteArrayOutputStream()
        AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
            buffer = ByteBuffer.wrap(bytes),
            byteCount = bytes.size,
            srcSampleRate = 0,
            channels = 0,
            output = zeroRateOut,
        )
        assertTrue(zeroRateOut.size() > 0)

        val negativeOut = ByteArrayOutputStream()
        AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
            buffer = ByteBuffer.wrap(bytes),
            byteCount = bytes.size,
            srcSampleRate = -48_000,
            channels = -2,
            output = negativeOut,
        )
        assertTrue(negativeOut.size() > 0)

        // Cap strictly at <= MAX_DECODED_PCM_BYTES (120s @ 16kHz mono 16-bit = 3,840,000 bytes)
        assertEquals(3_840_000, AndroidOfflineVoiceTranscriber.MAX_DECODED_PCM_BYTES)
        val cappedOut = ByteArrayOutputStream()
        val oneSecondChunk = ByteArray(16_000 * 2) // 1s @ 16kHz mono PCM16
        repeat(150) {
            AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
                buffer = ByteBuffer.wrap(oneSecondChunk),
                byteCount = oneSecondChunk.size,
                srcSampleRate = 16_000,
                channels = 1,
                output = cappedOut,
            )
        }
        assertEquals(AndroidOfflineVoiceTranscriber.MAX_DECODED_PCM_BYTES, cappedOut.size())
    }
}
