package co.fallsoft.vipi

import android.media.AudioDeviceInfo
import android.media.AudioManager
import co.fallsoft.vipi.chat.CallSignalBuffer
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.callEndReasonStringRes
import co.fallsoft.vipi.chat.shouldClearNotificationForIncomingSignal
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallAudioRouter
import co.fallsoft.vipi.media.CallAudioSystemAdapter
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.CommDeviceDescriptor
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic unit tests for Android Slice A2:
 * - [CallSignalBuffer] monotonic TTL, per-peer/global tombstone bounds, pre-OFFER ICE caps, wall vs
 *   monotonic clock separation
 * - [VoiceCallController] out-of-order suppression, trust-gate poison resistance, ICE ordering,
 *   polite/impolite glare, stale-engine close safety (iOS I2 HIGH #1), sign-out reset, and
 *   call-scoped notification answer/decline guards
 * - [CallAudioRouter] `setCommunicationDevice` fallback, `refreshRouteState()`, explicit route
 *   preservation, and post-`release()` callback safety
 * - [PushDelivery] request-code isolation & clear scoping, plus [callEndReasonStringRes] mapping
 */
class CallA2HardeningUnitTest {

    private val validSdp =
        "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n" +
            "a=ice-ufrag:vipi42\r\na=ice-pwd:vipiSecretIcePassword123456\r\n" +
            "a=fingerprint:sha-256 " +
            (0 until 32).joinToString(":") { "%02X".format(it) } +
            "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"

    private class RecordingEngine(private val events: MutableList<String>? = null) :
        VoiceCallMediaEngine {
        override var isMicEnabled: Boolean = false
        private var remoteMuted: Boolean = true
        private var red: Boolean = false
        override val isRemotePlayoutMuted: Boolean
            get() = remoteMuted

        override val isRedEnabled: Boolean
            get() = red

        override var isClipsChannelOpen: Boolean = true
        var listener: VoiceCallEngineListener? = null
        var closedCount = 0
        var preparedCount = 0
        var answeredCount = 0
        val addedIce = mutableListOf<IceCandidatePayload>()

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            isMicEnabled = true
            remoteMuted = false
            events?.add("startOutgoing")
        }

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
            preparedCount++
            isMicEnabled = false
            remoteMuted = true
            events?.add("prepareIncomingOffer")
        }

        override fun answerIncomingCall() {
            answeredCount++
            isMicEnabled = true
            remoteMuted = false
            events?.add("answerIncomingCall")
        }

        override fun applyRemoteAnswer(remoteAnswerSdp: String) {}

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) {}

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) {
            addedIce += candidate
            events?.add("ice:${candidate.candidate}")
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

        override fun restartIce() {}

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean = true

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean = true

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) {
            onStats(VoiceCallStatsSnapshot())
        }

        override fun close() {
            closedCount++
            events?.add("close")
        }
    }

    private class StubAudioController : CallAudioController {
        override var routeState: CallAudioRouteState = CallAudioRouteState()
        override val pcmSnapshot: PcmFrameSnapshot = PcmFrameSnapshot()

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (transient: Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) {}

        override fun startNetworkMonitor(onNetworkTransition: () -> Unit) {}

        override fun setSpeakerEnabled(enabled: Boolean) {}

        override fun switchToPhoneMic() {}

        override fun selectRoute(route: CallAudioRoute) {}

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) {}

        override fun onPreEncoderPcm(
            bytes: ByteArray,
            sampleRateHz: Int,
            channels: Int,
            muted: Boolean,
        ) {}

        override fun release() {}
    }

    private class FakeBridge(
        override val accountId: UUID,
        override val vault: VaultStore,
        val sentSignals: MutableList<Pair<UUID, CallSignalPayload>>,
        override val blockedPeers: Set<UUID> = emptySet(),
        override val peersNeedingRecovery: Set<UUID> = emptySet(),
        private val turnDeferred: (() -> CompletableDeferred<TurnCredentialsResult>)? = null,
    ) : CallSignalingBridge {
        override fun peerDisplayName(peer: UUID): String = "Peer"

        override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
            turnDeferred?.invoke()?.await() ?: TurnCredentialsResult(emptyList(), 3600, false)

        override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
            sentSignals += peer to signal
        }

        override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) {}
    }

    private fun iceSignal(callId: String, label: String, sentAtMs: Long): CallSignalPayload =
        CallSignalPayload(
            callId = callId,
            type = CallSignalType.ICE,
            sentAtMs = sentAtMs,
            ice = IceCandidatePayload("0", 0, label),
        )

    private fun offerSignal(callId: String, sentAtMs: Long): CallSignalPayload =
        CallSignalPayload(
            callId = callId,
            type = CallSignalType.OFFER,
            sentAtMs = sentAtMs,
            sdp = validSdp,
            preRingWarm = true,
        )

    private fun acceptedVault(self: UUID, vararg peers: UUID): TestVaultStore =
        TestVaultStore(self).also { v ->
            v.transaction { peers.forEach { MessageRequests.markAcceptedInTransaction(v, it) } }
        }

    // --- CallSignalBuffer ---

    @Test
    fun bufferTombstonesEnforcePerPeerGlobalCapsFifoAndMonotonicTtl() {
        val buf = CallSignalBuffer()
        val peerA = UUID.randomUUID()
        val peerB = UUID.randomUUID()

        // Record 10 tombstones for peerA at identical mono timestamp -> per-peer cap (8) evicts
        // oldest 2 via FIFO seq without touching peerB.
        buf.recordTombstone(peerB, "b-keep", nowMonoMs = 1_000L)
        for (i in 0 until 10) {
            buf.recordTombstone(peerA, "a-$i", nowMonoMs = 1_000L)
        }
        assertTrue(buf.isTombstoned(peerB, "b-keep", nowMonoMs = 1_000L))
        assertFalse(buf.isTombstoned(peerA, "a-0", nowMonoMs = 1_000L))
        assertFalse(buf.isTombstoned(peerA, "a-1", nowMonoMs = 1_000L))
        for (i in 2 until 10) {
            assertTrue(buf.isTombstoned(peerA, "a-$i", nowMonoMs = 1_000L))
        }

        // Exact monotonic TTL boundary: alive at 119_999ms, expired at 120_000ms.
        assertTrue(buf.isTombstoned(peerB, "b-keep", nowMonoMs = 120_999L))
        assertFalse(buf.isTombstoned(peerB, "b-keep", nowMonoMs = 121_000L))

        // Global cap (64) across 10 peers evicts oldest entries first.
        val buf2 = CallSignalBuffer()
        val peers = List(10) { UUID.randomUUID() }
        var idx = 0
        for (round in 0 until 7) {
            for (p in peers) {
                buf2.recordTombstone(p, "c-${idx++}", nowMonoMs = 5_000L + round)
            }
        }
        // 70 recorded; oldest 6 (c-0..c-5) must be evicted, newest 64 (c-6..c-69) retained.
        for (i in 0 until 6) {
            assertFalse(
                "Expected global FIFO eviction for c-$i",
                buf2.isTombstoned(peers[i % peers.size], "c-$i", nowMonoMs = 6_000L),
            )
        }
        for (i in 6 until 70) {
            assertTrue(
                "Expected retention for c-$i",
                buf2.isTombstoned(peers[i % peers.size], "c-$i", nowMonoMs = 6_000L),
            )
        }

        // callId-only tombstones cap at 64 and wipe pre-OFFER ICE across peers.
        val icePeer = UUID.randomUUID()
        buf2.bufferPreOfferIce(
            icePeer,
            iceSignal("orphan-id", "cand-1", 10_000L),
            nowMonoMs = 6_000L,
        )
        buf2.recordTombstone(null, "orphan-id", nowMonoMs = 6_000L)
        assertTrue(buf2.isTombstoned(icePeer, "orphan-id", nowMonoMs = 6_000L))
        assertTrue(buf2.isCallIdTombstoned("orphan-id", nowMonoMs = 6_000L))
        assertTrue(buf2.drainPreOfferIce(icePeer, "orphan-id", nowMonoMs = 6_000L).isEmpty())

        // clear() wipes everything.
        buf2.clear()
        assertFalse(buf2.isCallIdTombstoned("orphan-id", nowMonoMs = 6_000L))
        assertFalse(buf2.isTombstoned(peers.last(), "c-69", nowMonoMs = 6_000L))
    }

    @Test
    fun bufferPreOfferIceEnforcesPerCallPerPeerGlobalCapsOrderingAndTtl() {
        val buf = CallSignalBuffer()
        val peerA = UUID.randomUUID()
        val peers = List(6) { UUID.randomUUID() }

        // Null ICE ignored.
        buf.bufferPreOfferIce(
            peerA,
            CallSignalPayload(callId = "c0", type = CallSignalType.RINGING, sentAtMs = 1_000L),
            nowMonoMs = 100L,
        )
        assertTrue(buf.drainPreOfferIce(peerA, "c0", nowMonoMs = 100L).isEmpty())

        // Per-call cap (4) keeps newest 4 in FIFO order.
        for (i in 1..6) {
            buf.bufferPreOfferIce(peerA, iceSignal("c1", "cand-$i", 1_000L), nowMonoMs = 100L)
        }
        assertEquals(
            listOf("cand-3", "cand-4", "cand-5", "cand-6"),
            buf.drainPreOfferIce(peerA, "c1", nowMonoMs = 100L).map { it.ice!!.candidate },
        )

        // Per-peer cap (4) across multiple calls evicts peer's oldest call first.
        for (i in 1..5) {
            buf.bufferPreOfferIce(peerA, iceSignal("call-$i", "p-$i", 1_000L), nowMonoMs = 200L)
        }
        assertTrue(buf.drainPreOfferIce(peerA, "call-1", nowMonoMs = 200L).isEmpty())
        assertEquals(
            "p-2",
            buf.drainPreOfferIce(peerA, "call-2", nowMonoMs = 200L).single().ice!!.candidate,
        )

        // Global cap (16) across 6 peers (4 each = 24 inserted) retains newest 16.
        for (pIdx in peers.indices) {
            for (cIdx in 0 until 4) {
                buf.bufferPreOfferIce(
                    peers[pIdx],
                    iceSignal("g-$pIdx-$cIdx", "g-$pIdx-$cIdx", 1_000L),
                    nowMonoMs = 300L,
                )
            }
        }
        // First 2 peers (8 candidates) were evicted.
        assertTrue(buf.drainPreOfferIce(peers[0], "g-0-0", nowMonoMs = 300L).isEmpty())
        assertTrue(buf.drainPreOfferIce(peers[1], "g-1-3", nowMonoMs = 300L).isEmpty())
        // Last 4 peers (16 candidates) survived.
        assertEquals(
            "g-2-0",
            buf.drainPreOfferIce(peers[2], "g-2-0", nowMonoMs = 300L).single().ice!!.candidate,
        )

        // Monotonic TTL expiry: alive at 14_999ms, expired at 15_000ms.
        buf.bufferPreOfferIce(peerA, iceSignal("ttl", "ttl-1", 1_000L), nowMonoMs = 1_000L)
        assertTrue(buf.drainPreOfferIce(peerA, "ttl", nowMonoMs = 16_000L).isEmpty())
        buf.bufferPreOfferIce(peerA, iceSignal("ttl2", "ttl-2", 1_000L), nowMonoMs = 1_000L)
        assertEquals(
            "ttl-2",
            buf.drainPreOfferIce(peerA, "ttl2", nowMonoMs = 15_999L).single().ice!!.candidate,
        )

        // Tombstoned call refuses new pre-OFFER ICE.
        buf.recordTombstone(peerA, "dead", nowMonoMs = 2_000L)
        buf.bufferPreOfferIce(peerA, iceSignal("dead", "late", 1_000L), nowMonoMs = 2_000L)
        assertTrue(buf.drainPreOfferIce(peerA, "dead", nowMonoMs = 2_000L).isEmpty())

        // Wall-clock wire freshness gate respects MAX_FUTURE_SKEW_MS and maxAgeMs.
        val nowWall = 1_700_000_000_000L
        assertTrue(CallSignalBuffer.isSignalFresh(nowWall - 120_000L, nowWall, 120_000L))
        assertFalse(CallSignalBuffer.isSignalFresh(nowWall - 120_001L, nowWall, 120_000L))
        assertTrue(
            CallSignalBuffer.isSignalFresh(
                nowWall + CallSignalPayload.MAX_FUTURE_SKEW_MS,
                nowWall,
                120_000L,
            )
        )
        assertFalse(
            CallSignalBuffer.isSignalFresh(
                nowWall + CallSignalPayload.MAX_FUTURE_SKEW_MS + 1L,
                nowWall,
                120_000L,
            )
        )
    }

    // --- VoiceCallController ---

    @Test
    fun outOfOrderHangupSuppressesOfferAndBackwardWallSkewDoesNotPurgeTombstones() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = acceptedVault(self, peer)
        val sent = mutableListOf<Pair<UUID, CallSignalPayload>>()
        val wall = AtomicLong(1_700_000_000_000L)
        val mono = AtomicLong(50_000L)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val ctrl =
            VoiceCallController(
                engineFactory = { RecordingEngine() },
                audioFactory = { StubAudioController() },
                scope = scope,
                wallClockMs = wall::get,
                monoClockMs = mono::get,
                autoStartTimers = false,
            )
        val bridge = FakeBridge(self, vault, sent)

        // Fresh out-of-order HANGUP before OFFER suppresses ringing.
        val cancelledId = UUID.randomUUID().toString()
        assertFalse(
            ctrl.onIncomingSignal(
                bridge,
                peer,
                CallSignalPayload(
                    callId = cancelledId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = wall.get(),
                    reason = CallEndReason.DECLINED,
                ),
                nowMs = wall.get(),
            )
        )
        // Jump wall clock backward by 10 hours! Monotonic clock only advances 1s -> tombstone MUST
        // survive and suppress OFFER.
        wall.addAndGet(-36_000_000L)
        mono.addAndGet(1_000L)
        assertFalse(
            ctrl.onIncomingSignal(bridge, peer, offerSignal(cancelledId, wall.get()), wall.get())
        )
        assertNull(ctrl.activeCall)

        // Stale out-of-order HANGUP (>120s old by wall clock) must NOT poison tombstone cache.
        val staleHangupId = UUID.randomUUID().toString()
        assertFalse(
            ctrl.onIncomingSignal(
                bridge,
                peer,
                CallSignalPayload(
                    callId = staleHangupId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = wall.get() - 125_000L,
                ),
                nowMs = wall.get(),
            )
        )
        assertTrue(
            ctrl.onIncomingSignal(bridge, peer, offerSignal(staleHangupId, wall.get()), wall.get())
        )
        assertEquals(CallSessionState.INCOMING_RINGING, ctrl.activeCall?.sessionState)

        // Active-call HANGUP MUST always be honored even if wall clock skewed wildly during call.
        assertTrue(
            ctrl.onIncomingSignal(
                bridge,
                peer,
                CallSignalPayload(
                    callId = staleHangupId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = wall.get() - 500_000L,
                    reason = CallEndReason.COMPLETED,
                ),
                nowMs = wall.get(),
            )
        )
        assertEquals(CallSessionState.ENDED, ctrl.activeCall?.sessionState)

        // Duplicate late OFFER after HANGUP is rejected.
        ctrl.dismissEndedCall()
        assertFalse(
            ctrl.onIncomingSignal(bridge, peer, offerSignal(staleHangupId, wall.get()), wall.get())
        )
        assertNull(ctrl.activeCall)

        // Sign-out wipes tombstones cleanly.
        ctrl.onAccountSignedOut()
        assertFalse(ctrl.signalBuffer.isTombstoned(peer, cancelledId, mono.get()))
        scope.cancel()
    }

    @Test
    fun untrustedBlockedAndIdentityChangedPeersCannotPoisonBuffers() {
        val self = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val unacceptedPeer = UUID.randomUUID()
        val recoveryPeer = UUID.randomUUID()
        val vault = acceptedVault(self, blockedPeer, recoveryPeer)
        val wall = 1_700_000_000_000L
        val mono = 10_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val ctrl =
            VoiceCallController(
                engineFactory = { RecordingEngine() },
                audioFactory = { StubAudioController() },
                scope = scope,
                wallClockMs = { wall },
                monoClockMs = { mono },
                autoStartTimers = false,
            )
        val blockedBridge =
            FakeBridge(self, vault, mutableListOf(), blockedPeers = setOf(blockedPeer))
        val unacceptedBridge = FakeBridge(self, vault, mutableListOf())
        val recoveryBridge =
            FakeBridge(self, vault, mutableListOf(), peersNeedingRecovery = setOf(recoveryPeer))

        listOf(
                blockedBridge to blockedPeer,
                unacceptedBridge to unacceptedPeer,
                recoveryBridge to recoveryPeer,
            )
            .forEach { (b, p) ->
                val cid = UUID.randomUUID().toString()
                assertFalse(ctrl.onIncomingSignal(b, p, iceSignal(cid, "poison", wall), wall))
                assertFalse(
                    ctrl.onIncomingSignal(
                        b,
                        p,
                        CallSignalPayload(
                            callId = cid,
                            type = CallSignalType.HANGUP,
                            sentAtMs = wall,
                        ),
                        wall,
                    )
                )
                assertFalse(ctrl.signalBuffer.isTombstoned(p, cid, mono))
                assertTrue(ctrl.signalBuffer.drainPreOfferIce(p, cid, mono).isEmpty())
            }
        scope.cancel()
    }

    @Test
    fun preOfferAndEarlyInCallIceFlushInFifoOrderAfterPrepareIncomingOffer() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = acceptedVault(self, peer)
        val wall = 1_700_000_000_000L
        val mono = 10_000L
        val events = mutableListOf<String>()
        val turnGate = CompletableDeferred<TurnCredentialsResult>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val ctrl =
            VoiceCallController(
                engineFactory = { RecordingEngine(events) },
                audioFactory = { StubAudioController() },
                scope = scope,
                wallClockMs = { wall },
                monoClockMs = { mono },
                autoStartTimers = false,
            )
        val bridge = FakeBridge(self, vault, mutableListOf(), turnDeferred = { turnGate })
        val callId = UUID.randomUUID().toString()

        assertFalse(ctrl.onIncomingSignal(bridge, peer, iceSignal(callId, "pre-1", wall), wall))
        assertFalse(ctrl.onIncomingSignal(bridge, peer, iceSignal(callId, "pre-2", wall), wall))
        assertTrue(ctrl.onIncomingSignal(bridge, peer, offerSignal(callId, wall), wall))
        // Early in-call ICE arriving while TURN fetch is still suspended stays behind pre-OFFER
        // ICE.
        assertTrue(ctrl.onIncomingSignal(bridge, peer, iceSignal(callId, "early-3", wall), wall))
        assertTrue(events.isEmpty())

        turnGate.complete(TurnCredentialsResult(emptyList(), 3600, false))
        assertEquals(
            listOf("prepareIncomingOffer", "ice:pre-1", "ice:pre-2", "ice:early-3"),
            events,
        )
        ctrl.onAccountSignedOut()
        scope.cancel()
    }

    @Test
    fun politeAndImpoliteGlareAndStaleTurnResumeProtectLiveCall2Engine() {
        val lowId = UUID.fromString("00000000-0000-0000-0000-000000000001")
        val highId = UUID.fromString("00000000-0000-0000-0000-000000000002")
        val wall = 1_700_000_000_000L
        val mono = 10_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        // 1. Polite peer yields outgoing call (closes engine1, tombstones outgoing) & preserves
        // incoming pre-OFFER ICE, AND stale Call 1 TURN resume never closes Call 2's engine!
        val engines = mutableListOf<RecordingEngine>()
        val call1Turn = CompletableDeferred<TurnCredentialsResult>()
        val call2Turn = CompletableDeferred<TurnCredentialsResult>()
        var turnCount = 0
        val politeCtrl =
            VoiceCallController(
                engineFactory = { RecordingEngine().also { engines += it } },
                audioFactory = { StubAudioController() },
                scope = scope,
                wallClockMs = { wall },
                monoClockMs = { mono },
                autoStartTimers = false,
            )
        val politeSent = mutableListOf<Pair<UUID, CallSignalPayload>>()
        val politeBridge =
            FakeBridge(
                lowId,
                acceptedVault(lowId, highId),
                politeSent,
                turnDeferred = { if (turnCount++ == 0) call1Turn else call2Turn },
            )
        politeCtrl.startOutgoingCall(politeBridge, highId)
        val outgoingCallId = politeCtrl.activeCall!!.callId
        val incomingCallId = UUID.randomUUID().toString()
        assertFalse(
            politeCtrl.onIncomingSignal(
                politeBridge,
                highId,
                iceSignal(incomingCallId, "glare-ice", wall),
                wall,
            )
        )
        assertTrue(
            politeCtrl.onIncomingSignal(
                politeBridge,
                highId,
                offerSignal(incomingCallId, wall),
                wall,
            )
        )
        assertEquals("Yielded outgoing engine must be closed on glare", 1, engines[0].closedCount)
        assertTrue(politeCtrl.signalBuffer.isTombstoned(highId, outgoingCallId, mono))
        assertEquals(incomingCallId, politeCtrl.activeCall?.callId)

        // Simulate iOS I2 HIGH #1: even if Call 2's activeEngineCallId is temporarily null while
        // Call 2 is dialing, stale Call 1 resuming from fetchTurnCredentials MUST NOT close
        // engine2!
        politeCtrl.activeEngineCallId = null
        call1Turn.complete(TurnCredentialsResult(emptyList(), 3600, false))
        assertEquals("Stale Call 1 must never close live Call 2 engine", 0, engines[1].closedCount)
        call2Turn.complete(TurnCredentialsResult(emptyList(), 3600, false))
        assertEquals(listOf("glare-ice"), engines[1].addedIce.map { it.candidate })
        assertEquals(1, engines[1].answeredCount)

        // Verify closeStaleEngineIfOwned with activeCall == null closes only matching (callId,
        // gen).
        politeCtrl.onAccountSignedOut()
        val orphanEngine = RecordingEngine()
        politeCtrl.activeEngine = orphanEngine
        politeCtrl.activeEngineCallId = "orphan-call"
        politeCtrl.closeStaleEngineIfOwned("other-call", orphanEngine, 999L)
        assertEquals(0, orphanEngine.closedCount)
        politeCtrl.closeStaleEngineIfOwned("orphan-call", orphanEngine, 0L)
        assertEquals(1, orphanEngine.closedCount)
        assertNull(politeCtrl.activeEngine)

        // 2. Impolite peer wins glare: ignores colliding offer (no BUSY) & drops its pre-OFFER ICE.
        val impoliteSent = mutableListOf<Pair<UUID, CallSignalPayload>>()
        val impoliteCtrl =
            VoiceCallController(
                engineFactory = { RecordingEngine() },
                audioFactory = { StubAudioController() },
                scope = scope,
                wallClockMs = { wall },
                monoClockMs = { mono },
                autoStartTimers = false,
            )
        val impoliteBridge = FakeBridge(highId, acceptedVault(highId, lowId), impoliteSent)
        impoliteCtrl.startOutgoingCall(impoliteBridge, lowId)
        val losingOfferId = UUID.randomUUID().toString()
        assertFalse(
            impoliteCtrl.onIncomingSignal(
                impoliteBridge,
                lowId,
                iceSignal(losingOfferId, "drop-me", wall),
                wall,
            )
        )
        assertFalse(
            impoliteCtrl.onIncomingSignal(
                impoliteBridge,
                lowId,
                offerSignal(losingOfferId, wall),
                wall,
            )
        )
        assertTrue(impoliteSent.none { it.second.type == CallSignalType.BUSY })
        assertTrue(impoliteCtrl.signalBuffer.drainPreOfferIce(lowId, losingOfferId, mono).isEmpty())
        impoliteCtrl.onAccountSignedOut()
        scope.cancel()
    }

    @Test
    fun notificationGuardsProtectActiveCall2FromStaleCall1Actions() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = acceptedVault(self, peer)
        var cleared = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val ctrl =
            VoiceCallController(
                engineFactory = { RecordingEngine() },
                audioFactory = { StubAudioController() },
                scope = scope,
                wallClockMs = { 10_000L },
                monoClockMs = { 10_000L },
                autoStartTimers = false,
                onClearIncomingCallNotification = { _ -> cleared++ },
            )
        val bridge = FakeBridge(self, vault, mutableListOf())
        val call2 = UUID.randomUUID().toString()
        val staleCall1 = UUID.randomUUID().toString()
        assertTrue(ctrl.onIncomingSignal(bridge, peer, offerSignal(call2, 10_000L), 10_000L))
        ctrl.requestNotificationAnswer("")
        ctrl.answerIncomingCallIfMatching("   ")
        ctrl.declineIncomingCallIfMatching("")
        assertNull(ctrl.deferredNotificationAnswerCallId)
        assertEquals(0, cleared)
        ctrl.requestNotificationAnswer(staleCall1)
        assertNull(ctrl.deferredNotificationAnswerCallId)
        assertEquals(0, cleared)
        ctrl.declineIncomingCallIfMatching(staleCall1)
        assertEquals(CallSessionState.INCOMING_RINGING, ctrl.activeCall?.sessionState)
        assertEquals(0, cleared)
        assertTrue(ctrl.signalBuffer.isCallIdTombstoned(staleCall1, 10_000L))
        ctrl.requestNotificationAnswer(staleCall1)
        ctrl.answerIncomingCallIfMatching(staleCall1)
        assertNull(ctrl.deferredNotificationAnswerCallId)
        ctrl.requestNotificationAnswer(call2)
        assertEquals(call2, ctrl.deferredNotificationAnswerCallId)
        assertEquals(1, cleared)
        ctrl.onAccountSignedOut()
        assertNull(ctrl.deferredNotificationAnswerCallId)
        scope.cancel()
    }

    @Test
    fun crossPeerCollisionSinglePeerFloodAndActiveCallIceCapAreEnforced() {
        val self = UUID.randomUUID()
        val peerX = UUID.randomUUID()
        val peerY = UUID.randomUUID()
        val wall = 1_700_000_000_000L
        val mono = 10_000L
        val sent = mutableListOf<Pair<UUID, CallSignalPayload>>()
        val cleared = mutableListOf<String?>()
        val turnGate = CompletableDeferred<TurnCredentialsResult>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val events = mutableListOf<String>()
        val ctrl =
            VoiceCallController(
                engineFactory = { RecordingEngine(events) },
                audioFactory = { StubAudioController() },
                scope = scope,
                wallClockMs = { wall },
                monoClockMs = { mono },
                autoStartTimers = false,
                onClearIncomingCallNotification = { cleared += it },
            )
        val bridge =
            FakeBridge(self, acceptedVault(self, peerX, peerY), sent, turnDeferred = { turnGate })
        val sharedCallId = UUID.randomUUID().toString()

        // Peer X sends HANGUP for Peer Y's callId -> must NOT block Peer Y's notification answer.
        assertFalse(
            ctrl.onIncomingSignal(
                bridge,
                peerX,
                CallSignalPayload(
                    callId = sharedCallId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = wall,
                ),
                wall,
            )
        )
        assertTrue(ctrl.signalBuffer.isTombstoned(peerX, sharedCallId, mono))
        assertFalse(ctrl.signalBuffer.isTombstoned(peerY, sharedCallId, mono))
        assertFalse(ctrl.signalBuffer.isCallIdTombstoned(sharedCallId, mono))
        assertTrue(ctrl.onIncomingSignal(bridge, peerY, offerSignal(sharedCallId, wall), wall))
        ctrl.requestNotificationAnswer(sharedCallId)
        assertEquals(sharedCallId, ctrl.deferredNotificationAnswerCallId)

        // Peer X sends OFFER with Peer Y's active callId -> MUST return false (never re-post name).
        assertFalse(ctrl.onIncomingSignal(bridge, peerX, offerSignal(sharedCallId, wall), wall))
        assertEquals(peerY, ctrl.activeCall?.peer)

        // Active-call ICE cap (64) while TURN fetch is suspended.
        for (i in 1..80) {
            assertTrue(
                ctrl.onIncomingSignal(bridge, peerY, iceSignal(sharedCallId, "ic-$i", wall), wall)
            )
        }
        assertEquals(CallSignalBuffer.MAX_ACTIVE_CALL_PENDING_ICE, ctrl.pendingActiveCallIce.size)
        turnGate.complete(TurnCredentialsResult(emptyList(), 3600, false))
        assertEquals(1 + CallSignalBuffer.MAX_ACTIVE_CALL_PENDING_ICE, events.size)
        assertEquals("prepareIncomingOffer", events.first())
        assertEquals("ice:ic-64", events.last())

        // ChatSynchronizer clear gate: rejected/untrusted/stale HANGUP never clears notification.
        val hangupFresh =
            CallSignalPayload(callId = sharedCallId, type = CallSignalType.HANGUP, sentAtMs = wall)
        val hangupStale =
            CallSignalPayload(
                callId = sharedCallId,
                type = CallSignalType.HANGUP,
                sentAtMs = wall - 125_000L,
            )
        assertFalse(
            shouldClearNotificationForIncomingSignal(
                accepted = false,
                signal = hangupFresh,
                peerAllowed = false,
                nowMs = wall,
            )
        )
        assertFalse(
            shouldClearNotificationForIncomingSignal(
                accepted = false,
                signal = hangupStale,
                peerAllowed = true,
                nowMs = wall,
            )
        )
        assertTrue(
            shouldClearNotificationForIncomingSignal(
                accepted = true,
                signal = hangupStale,
                peerAllowed = true,
                nowMs = wall,
            )
        )
        assertTrue(
            shouldClearNotificationForIncomingSignal(
                accepted = false,
                signal = hangupFresh,
                peerAllowed = true,
                nowMs = wall,
            )
        )

        // Single-peer flood: Peer X sends 64 HANGUPS & 16 ICE -> Peer Y's tombstone & ICE survive.
        val floodBuf = CallSignalBuffer()
        floodBuf.recordTombstone(peerY, "y-tomb", mono)
        floodBuf.bufferPreOfferIce(peerY, iceSignal("y-ice", "y-cand", wall), mono)
        for (i in 0 until 64) {
            floodBuf.recordTombstone(peerX, "x-t-$i", mono)
        }
        for (i in 0 until 16) {
            floodBuf.bufferPreOfferIce(peerX, iceSignal("x-i-$i", "x-c-$i", wall), mono)
        }
        assertTrue(floodBuf.isTombstoned(peerY, "y-tomb", mono))
        assertEquals(
            listOf("y-cand"),
            floodBuf.drainPreOfferIce(peerY, "y-ice", mono).map { it.ice!!.candidate },
        )

        // isSignalFresh boundary & overflow safety.
        assertFalse(CallSignalBuffer.isSignalFresh(0L, wall, 120_000L))
        assertFalse(CallSignalBuffer.isSignalFresh(-10L, wall, 120_000L))
        assertFalse(CallSignalBuffer.isSignalFresh(Long.MIN_VALUE, wall, 120_000L))
        assertFalse(CallSignalBuffer.isSignalFresh(Long.MAX_VALUE, 1L, 120_000L))
        assertFalse(CallSignalBuffer.isSignalFresh(1L, Long.MAX_VALUE, 120_000L))
        assertFalse(CallSignalBuffer.isSignalFresh(wall, 0L, 120_000L))
        assertFalse(CallSignalBuffer.isSignalFresh(wall, wall, -1L))

        ctrl.onAccountSignedOut()
        scope.cancel()
    }

    // --- CallAudioRouter ---

    private class FakeAudioAdapter : CallAudioSystemAdapter {
        var mode = AudioManager.MODE_NORMAL
        var devices = mutableListOf<CommDeviceDescriptor>()
        var currentDevice: CommDeviceDescriptor? = null
        var acceptSetComm = true
        var throwSetComm: RuntimeException? = null
        var throwClearComm: RuntimeException? = null
        var legacySpeaker = false
        var legacySco = false
        var clearCalls = 0
        var lastRestoredMode: Int? = null
        var onFocusChange: ((Int) -> Unit)? = null
        var onCommDeviceChanged: (() -> Unit)? = null
        var onDevicesAdded: ((List<CommDeviceDescriptor>) -> Unit)? = null
        var onDevicesRemoved: ((List<CommDeviceDescriptor>) -> Unit)? = null

        override fun getAudioMode(): Int = mode

        override fun setAudioMode(mode: Int) {
            this.mode = mode
        }

        override fun availableCommunicationDevices(): List<CommDeviceDescriptor> = devices.toList()

        override fun currentCommunicationDevice(): CommDeviceDescriptor? = currentDevice

        override fun setCommunicationDevice(device: CommDeviceDescriptor): Boolean {
            throwSetComm?.let { throw it }
            if (!acceptSetComm) return false
            currentDevice = device
            return true
        }

        override fun clearCommunicationDevice() {
            throwClearComm?.let { throw it }
            clearCalls++
            currentDevice = null
        }

        override fun outputDevices(): List<CommDeviceDescriptor> = devices.toList()

        override fun isLegacySpeakerphoneOn(): Boolean = legacySpeaker

        override fun setLegacySpeakerphoneOn(enabled: Boolean) {
            legacySpeaker = enabled
        }

        override fun isLegacyBluetoothScoOn(): Boolean = legacySco

        override fun setLegacyBluetoothScoOn(enabled: Boolean) {
            legacySco = enabled
        }

        override fun startLegacyBluetoothSco() {
            legacySco = true
        }

        override fun stopLegacyBluetoothSco() {
            legacySco = false
        }

        override fun setupForCall(
            onFocusChange: (Int) -> Unit,
            onCommDeviceChanged: () -> Unit,
            onScoStateChanged: () -> Unit,
            onDevicesAdded: (List<CommDeviceDescriptor>) -> Unit,
            onDevicesRemoved: (List<CommDeviceDescriptor>) -> Unit,
        ) {
            this.onFocusChange = onFocusChange
            this.onCommDeviceChanged = onCommDeviceChanged
            this.onDevicesAdded = onDevicesAdded
            this.onDevicesRemoved = onDevicesRemoved
        }

        override fun tearDown(restoreMode: Int) {
            lastRestoredMode = restoreMode
        }
    }

    @Test
    fun callAudioRouterHandlesFallbacksRefreshExplicitRouteAndPostReleaseGuards() {
        val adapter = FakeAudioAdapter()
        val earpiece = CommDeviceDescriptor(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
        val speaker = CommDeviceDescriptor(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val bt = CommDeviceDescriptor(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "WH-1000XM5")
        val wired = CommDeviceDescriptor(AudioDeviceInfo.TYPE_WIRED_HEADSET)
        adapter.devices.addAll(listOf(earpiece, speaker))

        val router = CallAudioRouter(appContext = null, adapter = adapter, sdkInt = 34)
        val routeUpdates = mutableListOf<CallAudioRouteState>()
        var focusEvents = 0
        router.activateForCall(
            onRouteChanged = { routeUpdates += it },
            onAudioFocusLost = { focusEvents++ },
            onAudioFocusGained = { focusEvents++ },
        )
        assertTrue(routeUpdates.isNotEmpty())
        assertEquals(CallAudioRoute.EARPIECE, router.routeState.activeRoute)

        // setCommunicationDevice returning false falls back cleanly to legacy speakerphone &
        // refreshRouteState reports SPEAKER honestly.
        adapter.acceptSetComm = false
        router.selectRoute(CallAudioRoute.SPEAKER)
        assertTrue(adapter.legacySpeaker)
        assertEquals(CallAudioRoute.SPEAKER, router.routeState.activeRoute)

        // Connecting Bluetooth while user explicitly chose SPEAKER must preserve SPEAKER.
        adapter.acceptSetComm = true
        adapter.currentDevice = speaker
        adapter.devices += bt
        adapter.onDevicesAdded?.invoke(listOf(bt))
        assertEquals(CallAudioRoute.SPEAKER, router.routeState.activeRoute)
        assertTrue(CallAudioRoute.BLUETOOTH in router.routeState.availableRoutes)

        // Removing the explicitly selected WIRED_HEADSET emits ONE fallback update to BLUETOOTH.
        adapter.devices += wired
        adapter.acceptSetComm = true
        adapter.legacySco = false
        adapter.legacySpeaker = false
        router.selectRoute(CallAudioRoute.WIRED_HEADSET)
        assertEquals(CallAudioRoute.WIRED_HEADSET, router.routeState.activeRoute)
        val updatesBeforeRemove = routeUpdates.size
        adapter.devices.remove(wired)
        adapter.currentDevice = null
        adapter.onDevicesRemoved?.invoke(listOf(wired))
        assertEquals(CallAudioRoute.BLUETOOTH, router.routeState.activeRoute)
        assertEquals(updatesBeforeRemove + 1, routeUpdates.size)

        // Removing unrelated BT while user explicitly chose SPEAKER preserves SPEAKER.
        router.selectRoute(CallAudioRoute.SPEAKER)
        adapter.devices.remove(bt)
        adapter.onDevicesRemoved?.invoke(listOf(bt))
        assertEquals(CallAudioRoute.SPEAKER, router.routeState.activeRoute)

        // API 31+ SPEAKER fallback (legacySpeaker = true) -> selectRoute(EARPIECE) where
        // setCommunicationDevice returns false and clearCommunicationDevice succeeds MUST clear
        // legacySpeaker automatically (zero manual adapter.legacySpeaker = false hack!).
        adapter.acceptSetComm = false
        adapter.legacySco = false
        router.selectRoute(CallAudioRoute.SPEAKER)
        assertTrue(adapter.legacySpeaker)
        assertEquals(CallAudioRoute.SPEAKER, router.routeState.activeRoute)
        router.selectRoute(CallAudioRoute.EARPIECE)
        assertFalse(adapter.legacySpeaker)
        assertTrue(adapter.clearCalls > 0)
        assertEquals(CallAudioRoute.EARPIECE, router.routeState.activeRoute)

        // Post-release callback safety: late device/comm/focus callbacks emit zero events.
        router.release()
        val countAfterRelease = routeUpdates.size
        adapter.onCommDeviceChanged?.invoke()
        adapter.onDevicesAdded?.invoke(listOf(bt))
        adapter.onDevicesRemoved?.invoke(listOf(bt))
        adapter.onFocusChange?.invoke(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        router.refreshRouteState()
        assertEquals(countAfterRelease, routeUpdates.size)
        assertEquals(0, focusEvents)
        assertNotNull(adapter.lastRestoredMode)
    }

    @Test
    fun callAudioRouterApi31AltFallbackHonorsForcedPhoneMicAndZeroSplitBrain() {
        val earpiece = CommDeviceDescriptor(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
        val speaker = CommDeviceDescriptor(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val bt = CommDeviceDescriptor(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "WH-1000XM5")
        val wired = CommDeviceDescriptor(AudioDeviceInfo.TYPE_WIRED_HEADSET)

        // BT setCommunicationDevice throws while wired is available & legacy setters do not throw:
        // must pick alt (WIRED_HEADSET) cleanly with legacySco == false (no split-brain).
        val altBase =
            FakeAudioAdapter().apply {
                devices.addAll(listOf(earpiece, speaker, bt, wired))
                currentDevice = earpiece
            }
        val altAdapter =
            object : CallAudioSystemAdapter by altBase {
                override fun setCommunicationDevice(device: CommDeviceDescriptor): Boolean {
                    if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                        throw IllegalArgumentException("bt unavailable")
                    }
                    return altBase.setCommunicationDevice(device)
                }
            }
        val altRouter = CallAudioRouter(appContext = null, adapter = altAdapter, sdkInt = 34)
        altRouter.activateForCall(onRouteChanged = {})
        altRouter.selectRoute(CallAudioRoute.BLUETOOTH)
        assertEquals(CallAudioRoute.WIRED_HEADSET, altRouter.routeState.activeRoute)
        assertFalse(altBase.legacySco)
        altRouter.release()

        // switchToPhoneMic sets forcedPhoneMic = true; failing WIRED_HEADSET must NOT fall back to
        // BT even when BT is connected.
        val forcedBase =
            FakeAudioAdapter().apply {
                devices.addAll(listOf(earpiece, speaker, bt, wired))
                currentDevice = earpiece
            }
        val forcedAdapter =
            object : CallAudioSystemAdapter by forcedBase {
                override fun setCommunicationDevice(device: CommDeviceDescriptor): Boolean {
                    if (device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET) return false
                    return forcedBase.setCommunicationDevice(device)
                }
            }
        val forcedRouter = CallAudioRouter(appContext = null, adapter = forcedAdapter, sdkInt = 34)
        forcedRouter.activateForCall(onRouteChanged = {})
        forcedRouter.switchToPhoneMic()
        forcedRouter.selectRoute(CallAudioRoute.WIRED_HEADSET)
        assertEquals(CallAudioRoute.EARPIECE, forcedRouter.routeState.activeRoute)
        assertFalse(forcedBase.legacySco)
        forcedRouter.release()

        // SPEAKER fallback while currentDevice is another device (earpiece) clears comm device so
        // resolveModernRouteState never split-brains on stale currentDevice != null.
        val spkBase =
            FakeAudioAdapter().apply {
                devices.addAll(listOf(earpiece, speaker))
                currentDevice = earpiece
                acceptSetComm = false
            }
        val spkRouter = CallAudioRouter(appContext = null, adapter = spkBase, sdkInt = 34)
        spkRouter.activateForCall(onRouteChanged = {})
        spkRouter.selectRoute(CallAudioRoute.SPEAKER)
        assertNull(spkBase.currentDevice)
        assertTrue(spkBase.legacySpeaker)
        assertEquals(CallAudioRoute.SPEAKER, spkRouter.routeState.activeRoute)
        spkRouter.release()
    }

    @Test
    fun callAudioRouterLegacyApi29PathHandlesRoutesUnplugAndPhoneMic() {
        val adapter = FakeAudioAdapter()
        val bt = CommDeviceDescriptor(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "LegacyBT")
        val wired = CommDeviceDescriptor(AudioDeviceInfo.TYPE_WIRED_HEADSET)
        adapter.devices.addAll(listOf(bt, wired))
        val router = CallAudioRouter(appContext = null, adapter = adapter, sdkInt = 29)
        router.activateForCall(onRouteChanged = {})
        assertEquals(CallAudioRoute.WIRED_HEADSET, router.routeState.activeRoute)

        // Wired unplug falls back to BLUETOOTH SCO on legacy API 29.
        adapter.devices.remove(wired)
        adapter.onDevicesRemoved?.invoke(listOf(wired))
        assertEquals(CallAudioRoute.BLUETOOTH, router.routeState.activeRoute)
        assertTrue(adapter.legacySco)

        // 1-tap switchToPhoneMic forces earpiece on legacy API 29.
        router.switchToPhoneMic()
        assertFalse(adapter.legacySco)
        assertEquals(CallAudioRoute.EARPIECE, router.routeState.activeRoute)
        router.release()
    }

    // --- PushDelivery helpers & CallEndReason mapping ---

    @Test
    fun pendingIntentRequestCodesClearScopingAndEndReasonStringsAreExact() {
        val c1 = UUID.randomUUID().toString()
        val c2 = UUID.randomUUID().toString()
        val codes =
            setOf(
                PushDelivery.incomingCallRequestCode(1, c1),
                PushDelivery.incomingCallRequestCode(2, c1),
                PushDelivery.incomingCallRequestCode(3, c1),
                PushDelivery.incomingCallRequestCode(1, c2),
                PushDelivery.incomingCallRequestCode(2, c2),
                PushDelivery.incomingCallRequestCode(3, c2),
            )
        assertEquals(6, codes.size)
        assertTrue(codes.all { it >= 0 })

        assertTrue(PushDelivery.shouldClearIncomingCall(postedCallId = c1, requestedCallId = c1))
        assertFalse(PushDelivery.shouldClearIncomingCall(postedCallId = c2, requestedCallId = c1))
        assertTrue(PushDelivery.shouldClearIncomingCall(postedCallId = c2, requestedCallId = null))
        assertFalse(PushDelivery.shouldClearIncomingCall(postedCallId = null, requestedCallId = ""))
        assertFalse(
            PushDelivery.shouldClearIncomingCall(postedCallId = c1, requestedCallId = "   ")
        )
        val p1 = UUID.randomUUID()
        val p2 = UUID.randomUUID()
        assertFalse(
            PushDelivery.shouldClearIncomingCall(
                postedCallId = c1,
                requestedCallId = c1,
                postedPeer = p1,
                requestedPeer = p2,
            )
        )
        assertTrue(
            PushDelivery.shouldClearIncomingCall(
                postedCallId = c1,
                requestedCallId = c1,
                postedPeer = p1,
                requestedPeer = p1,
            )
        )

        // Colliding String.hashCode() ("FB" vs "Ea") still produces distinct Intent identifiers,
        // and Int.MIN_VALUE-safe masking never produces negative request codes.
        assertEquals("FB".hashCode(), "Ea".hashCode())
        assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
        assertNotEquals(
            PushDelivery.incomingCallIdentifier("answer", "FB"),
            PushDelivery.incomingCallIdentifier("answer", "Ea"),
        )
        assertTrue(PushDelivery.incomingCallRequestCode(1, "FB") >= 0)
        assertTrue(PushDelivery.incomingCallRequestCode(2, "Ea") >= 0)
        assertTrue(PushDelivery.incomingCallRequestCode(3, "polygenelubricants") >= 0)

        assertEquals(R.string.call_status_declined, callEndReasonStringRes(CallEndReason.DECLINED))
        assertEquals(R.string.call_status_busy, callEndReasonStringRes(CallEndReason.BUSY))
        assertEquals(R.string.call_status_no_answer, callEndReasonStringRes(CallEndReason.MISSED))
        assertEquals(R.string.call_status_failed, callEndReasonStringRes(CallEndReason.FAILED))
        assertEquals(R.string.call_status_ended, callEndReasonStringRes(CallEndReason.COMPLETED))
        assertEquals(R.string.call_status_ended, callEndReasonStringRes(null))
        assertNotEquals(
            callEndReasonStringRes(CallEndReason.DECLINED),
            callEndReasonStringRes(CallEndReason.FAILED),
        )
    }
}
