package co.fallsoft.vipi.e2e

import android.content.Context
import android.os.SystemClock
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.CallTrustGateResult
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.enqueueCallSignal
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.media.CallAudioRouter
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.SdpAudioPolicy
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.media.WebRtcCallStatsReport
import co.fallsoft.vipi.media.WebRtcVoiceEngine
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.TurnCredentialsClient
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

private suspend fun WebRtcVoiceEngine.awaitCallStats(): WebRtcCallStatsReport {
    val deferred = CompletableDeferred<WebRtcCallStatsReport>()
    queryCallStats { deferred.complete(it) }
    return withTimeout(5_000L) { deferred.await() }
}

private fun WebRtcCallStatsReport.toJson(): JSONObject =
    JSONObject()
        .put("outbound_audio_packets_sent", outboundAudioPacketsSent)
        .put("outbound_audio_bytes_sent", outboundAudioBytesSent)
        .put("inbound_audio_packets_received", inboundAudioPacketsReceived)
        .put("inbound_audio_bytes_received", inboundAudioBytesReceived)
        .put("candidate_pair_state", candidatePairState)
        .put("current_round_trip_time_ms", currentRoundTripTimeMs ?: JSONObject.NULL)
        .put("local_candidate_type", localCandidateType)
        .put("remote_candidate_type", remoteCandidateType)
        .put("dtls_state", dtlsState)

private fun assertRealMediaStats(
    label: String,
    stats: WebRtcCallStatsReport,
    requireRelay: Boolean,
) {
    assertTrue(
        "$label: outbound-rtp audio packetsSent must be > 0, got ${stats.outboundAudioPacketsSent}",
        stats.outboundAudioPacketsSent > 0L,
    )
    assertTrue(
        "$label: outbound-rtp audio bytesSent must be > 0, got ${stats.outboundAudioBytesSent}",
        stats.outboundAudioBytesSent > 0L,
    )
    assertTrue(
        "$label: inbound-rtp audio packetsReceived must be > 0, got ${stats.inboundAudioPacketsReceived}",
        stats.inboundAudioPacketsReceived > 0L,
    )
    assertTrue(
        "$label: inbound-rtp audio bytesReceived must be > 0, got ${stats.inboundAudioBytesReceived}",
        stats.inboundAudioBytesReceived > 0L,
    )
    assertEquals(
        "$label: nominated candidate-pair must succeed",
        "succeeded",
        stats.candidatePairState,
    )
    assertNotNull(
        "$label: real currentRoundTripTime must be measured",
        stats.currentRoundTripTimeMs,
    )
    assertTrue(
        "$label: currentRoundTripTimeMs must be >= 0.0, got ${stats.currentRoundTripTimeMs}",
        (stats.currentRoundTripTimeMs ?: -1.0) >= 0.0,
    )
    assertEquals("$label: real DTLS transport must be connected", "connected", stats.dtlsState)
    if (requireRelay) {
        assertTrue(
            "$label: relay-only TURN call must use relay candidate (local=${stats.localCandidateType}, remote=${stats.remoteCandidateType})",
            stats.localCandidateType == "relay" || stats.remoteCandidateType == "relay",
        )
    }
}

private suspend fun CrossPlatformLiveE2EDeviceTest.pumpCallSignals(
    chat: ChatSession,
    vault: MessageVault,
    iosId: UUID,
    callId: String,
    localIceQueue: CopyOnWriteArrayList<IceCandidatePayload>,
    sentIceCountRef: IntArray,
    seenIncomingSignalIds: MutableSet<UUID>,
): List<Pair<UUID, CallSignalPayload>> {
    while (sentIceCountRef[0] < localIceQueue.size) {
        val cand = localIceQueue[sentIceCountRef[0]++]
        chat.enqueueCallSignal(
            iosId,
            CallSignalPayload(
                callId = callId,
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
            val stored = vault.get("incoming", idStr)?.let(StoredChat::parse) ?: continue
            val sig = stored.features.callSignal ?: continue
            if (sig.callId != callId) continue
            seenIncomingSignalIds.add(msgUuid)
            newlyArrived.add(msgUuid to sig)
        }
    }
    return newlyArrived
}

internal suspend fun CrossPlatformLiveE2EDeviceTest.runScenario5LiveCalling(
    app: Context,
    chat: ChatSession,
    transport: ServiceClient,
    vault: MessageVault,
    me: UUID,
    iosId: UUID,
    config: CrossPlatformLiveE2EDeviceTest.E2EConfig,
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
    assertTrue(
        "TURN credentials must point to real reachable Coturn (not 127.0.0.1)",
        turn.iceServers.any { srv ->
            srv.urls.any { it.startsWith("turn:") && !it.contains("127.0.0.1") }
        },
    )
    assertNotNull(
        "Scenario 3 call_me must still be active right before WebRTC call connects",
        CallMeStore.activeForPeer(vault, iosId),
    )

    // Phase 5A: Outgoing Mute-During-TURN-Fetch (B-P0-1) + Pre-Answer HANGUP (R4-P1-1 call_cancel)
    val cancelProof = runPhase5ACancelAndMuteDuringTurn(app, chat, transport, vault, me, iosId)

    // Phase 5B: Live Normal Call (Pixel 6 -> iPhone SE) with real RTP getStats, real vipi-health,
    // mid-call mute/unmute, silent ICE_RESTART, vipi-clips DataChannel, and clean HANGUP.
    val normalProof = runPhase5BNormalCall(app, chat, vault, iosId, turn, config)

    // Phase 5C: Live Relay-Only TURN Call (iPhone SE -> Pixel 6, iceTransportPolicy = RELAY)
    // proving real SRTP media packets flow through real Coturn with no direct LAN host shortcut.
    val relayProof =
        runPhase5CRelayOnlyCall(app, chat, transport, vault, iosId, config, cancelProof)

    return JSONObject()
        .put("call_id", config.callId)
        .put("turn_ttl_seconds", turn.ttlSeconds)
        .put("turn_server_count", turn.iceServers.size)
        .put("turn_urls", turn.iceServers.flatMap { it.urls }.joinToString(","))
        .put("phase5a_cancel", cancelProof)
        .put("phase5c_relay", relayProof)
        .apply {
            for (key in normalProof.keys()) {
                put(key, normalProof.get(key))
            }
        }
}

private suspend fun CrossPlatformLiveE2EDeviceTest.runPhase5ACancelAndMuteDuringTurn(
    app: Context,
    chat: ChatSession,
    transport: ServiceClient,
    vault: MessageVault,
    me: UUID,
    iosId: UUID,
): JSONObject {
    log("Scenario 5A: Testing B-P0-1 mute-during-TURN-fetch and R4-P1-1 pre-answer call_cancel")
    val device = requireNotNull(chat.eventDevice())
    val turnEntered = CompletableDeferred<Unit>()
    val releaseTurn = CompletableDeferred<Unit>()
    val offerMsgIdRef = AtomicReference<UUID?>()
    val hangupMsgIdRef = AtomicReference<UUID?>()
    val cancelCallIdRef = AtomicReference<String?>()
    val createdEngineRef = AtomicReference<WebRtcVoiceEngine?>()

    val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val cancelController =
        VoiceCallController(
            engineFactory = { WebRtcVoiceEngine(app).also(createdEngineRef::set) },
            audioFactory = { CallAudioRouter(app) },
            scope = controllerScope,
            autoStartTimers = false,
        )

    try {
        val bridge =
            object : CallSignalingBridge {
                override val accountId: UUID = me
                override val vault: VaultStore = vault
                override val blockedPeers: Set<UUID> = chat.blockedPeers
                override val peersNeedingRecovery: Set<UUID> = chat.peersNeedingRecovery
                override val isUsable: Boolean = true
                override val sessionHandle = null

                override fun peerDisplayName(peer: UUID): String = "Vipi iPhone SE"

                override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
                    val msgId = chat.enqueueCallSignal(peer, signal)
                    when (signal.type) {
                        CallSignalType.OFFER -> {
                            cancelCallIdRef.set(signal.callId)
                            offerMsgIdRef.set(msgId)
                        }
                        CallSignalType.HANGUP -> hangupMsgIdRef.set(msgId)
                        else -> Unit
                    }
                }

                override suspend fun fetchTurnCredentials(): TurnCredentialsResult {
                    val fetched = TurnCredentialsClient.fetch(transport, device)
                    turnEntered.complete(Unit)
                    releaseTurn.await()
                    return fetched
                }

                override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
            }

        val gateResult = cancelController.startOutgoingCall(bridge, iosId)
        assertEquals(
            "Trusted peer must pass VoiceCallController trust gate",
            CallTrustGateResult.ALLOWED,
            gateResult,
        )
        withTimeout(10_000L) { turnEntered.await() }

        // User taps Mute WHILE POST /v1/calls/turn-credentials is still in flight (B-P0-1)!
        cancelController.toggleMute()
        assertTrue(
            "B-P0-1: activeCall.muted must become true during TURN fetch",
            cancelController.activeCall?.muted == true,
        )
        releaseTurn.complete(Unit)

        withTimeout(15_000L) {
            while (offerMsgIdRef.get() == null) delay(40L)
        }
        val cancelEngine = requireNotNull(createdEngineRef.get())
        val nativeTrackEnabledDuringMute = cancelEngine.readNativeAudioTrackEnabled()
        assertTrue(
            "B-P0-1: UI call must remain muted after OFFER creation",
            cancelController.activeCall?.muted == true,
        )
        assertFalse("B-P0-1: engine.isMicEnabled must remain false", cancelEngine.isMicEnabled)
        assertFalse(
            "B-P0-1: real native org.webrtc.AudioTrack.enabled() must be false after TURN fetch",
            nativeTrackEnabledDuringMute,
        )

        // Commit OFFER (urgency="call") to PG16, then immediately send pre-answer HANGUP
        // (urgency="call_cancel")!
        chat.synchronize()
        val cancelCallId = requireNotNull(cancelCallIdRef.get())
        val offerMsgId = requireNotNull(offerMsgIdRef.get())

        cancelController.endCall(CallEndReason.MISSED)
        withTimeout(5_000L) {
            while (hangupMsgIdRef.get() == null) delay(25L)
        }
        val hangupMsgId = requireNotNull(hangupMsgIdRef.get())
        chat.synchronize()

        // Allow PG16's 500ms capture_pushes worker to lease & dispatch urgency="call_cancel" before
        // iPhone SE drains.
        delay(1_100L)
        chat.sendWithFeatures(
            "E2E_S5A_CANCEL_DONE:$cancelCallId:$offerMsgId:$hangupMsgId",
            iosId,
            co.fallsoft.vipi.chat.ChatFeatures.EMPTY,
            silent = true,
        )
        chat.synchronize()

        // Wait for iPhone SE to confirm zero ghost ringing from the pre-answer cancel.
        withTimeout(45_000L) {
            while (
                chat.messages(iosId).none { !it.outgoing && it.text == "E2E_S5A_ACK:$cancelCallId" }
            ) {
                delay(300L)
                chat.synchronize()
            }
        }
        log("Scenario 5A PASSED: B-P0-1 mute-during-TURN verified; call_cancel sent ($hangupMsgId)")
        return JSONObject()
            .put("cancel_call_id", cancelCallId)
            .put("offer_msg_id", offerMsgId.toString())
            .put("hangup_msg_id", hangupMsgId.toString())
            .put("mute_during_turn_fetch_enforced", true)
            .put("native_track_enabled_when_muted_during_turn", nativeTrackEnabledDuringMute)
    } finally {
        cancelController.onAccountSignedOut()
        controllerScope.cancel()
    }
}

private suspend fun CrossPlatformLiveE2EDeviceTest.runPhase5BNormalCall(
    app: Context,
    chat: ChatSession,
    vault: MessageVault,
    iosId: UUID,
    turn: TurnCredentialsResult,
    config: CrossPlatformLiveE2EDeviceTest.E2EConfig,
): JSONObject {
    log(
        "Scenario 5B: Starting live Pixel 6 -> iPhone SE call with real AudioRouter + real RTP stats"
    )
    val audioRouter = CallAudioRouter(app)
    val engine = WebRtcVoiceEngine(app)
    val initialOfferRef = AtomicReference<String>()
    val restartOfferRef = AtomicReference<String>()
    val localIceQueue = CopyOnWriteArrayList<IceCandidatePayload>()
    val connectedFlag = AtomicBoolean(false)
    val failedFlag = AtomicBoolean(false)
    val receivedHealthPackets = CopyOnWriteArrayList<CallHealthPacket>()
    val receivedClips = CopyOnWriteArrayList<Triple<String, ByteArray, Int>>()
    val latestStatsRef = AtomicReference(VoiceCallStatsSnapshot())

    val listener =
        object : VoiceCallEngineListener {
            override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
                if (isIceRestart) restartOfferRef.set(sdp) else initialOfferRef.set(sdp)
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

            override fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) {
                audioRouter.onPreEncoderPcm(bytes, sampleRateHz, channels, !engine.isMicEnabled)
            }
        }

    try {
        audioRouter.activateForCall(onRouteChanged = {})
        engine.startOutgoingCall(
            turn.iceServers,
            listener,
            initialMuted = false,
            forceRelay = false,
        )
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

        val offerSignal =
            CallSignalPayload(
                callId = config.callId,
                type = CallSignalType.OFFER,
                sentAtMs = System.currentTimeMillis(),
                sdp = offerSdp,
                preRingWarm = true,
            )
        assertTrue(offerSignal.requiresCallUrgency)
        assertFalse(offerSignal.isSilentOnWire)
        chat.enqueueCallSignal(iosId, offerSignal)
        chat.synchronize()
        log("Scenario 5B: Sent E2EE OFFER (callId=${config.callId}, fp=${localOfferFp.take(23)})")

        val seenIncomingSignalIds = mutableSetOf<UUID>()
        val sentIceCount = intArrayOf(0)
        var receivedRemoteIceCount = 0
        var initialAnswerId: UUID? = null
        var remoteAnswerFp: String? = null

        withTimeout(45_000L) {
            while (!connectedFlag.get() || !engine.isClipsChannelOpen || initialAnswerId == null) {
                check(!failedFlag.get()) { "Pixel 6 WebRTC ICE/DTLS entered FAILED state" }
                for ((msgId, sig) in
                    pumpCallSignals(
                        chat,
                        vault,
                        iosId,
                        config.callId,
                        localIceQueue,
                        sentIceCount,
                        seenIncomingSignalIds,
                    )) {
                    when (sig.type) {
                        CallSignalType.ANSWER -> {
                            if (initialAnswerId == null && sig.sdp != null) {
                                initialAnswerId = msgId
                                remoteAnswerFp =
                                    SdpAudioPolicy.extractDtlsFingerprints(sig.sdp!!)
                                        .firstOrNull()
                                        ?.value
                                engine.applyRemoteAnswer(sig.sdp!!)
                                log("Scenario 5B: Applied remote ANSWER from iPhone SE")
                            }
                        }
                        CallSignalType.ICE ->
                            sig.ice?.let {
                                engine.addRemoteIceCandidate(it)
                                receivedRemoteIceCount++
                            }
                        else -> Unit
                    }
                }
                delay(200L)
            }
        }
        log("Scenario 5B: LIVE DTLS-SRTP CONNECTED + DataChannels OPEN")

        // Auto-resolve Scenario 3 call_me ping on connect
        val resolvedCallMe =
            CallMeStore.resolveOnCallConnected(vault, iosId, System.currentTimeMillis())
        assertNotNull("Active call_me must auto-resolve on WebRTC connect", resolvedCallMe)
        assertNull(
            "CallMeStore must have zero active ping after auto-resolve",
            CallMeStore.activeForPeer(vault, iosId),
        )

        // Pump real bidirectional SRTP audio + real vipi-health stats for >= 3.5 seconds!
        val mediaStartMono = SystemClock.elapsedRealtime()
        var healthSeq = 0L
        var normalStats = WebRtcCallStatsReport()
        withTimeout(20_000L) {
            while (true) {
                engine.pollHealthStats { latestStatsRef.set(it) }
                val snap = latestStatsRef.get()
                val lastPeerSeq = receivedHealthPackets.lastOrNull()?.seq ?: 0L
                val pcm = audioRouter.pcmSnapshot
                engine.sendHealthPacket(
                    CallHealthPacket(
                        localVad = pcm.localVad,
                        localMuted = !engine.isMicEnabled,
                        btRoute = false,
                        zeroPcmFault = pcm.zeroPcmFault,
                        seq = ++healthSeq,
                        echoSeq = lastPeerSeq,
                        rxAudioPkts500ms = snap.rxAudioPkts500ms,
                        rxLossPermille = snap.rxLossPermille,
                        concealedMs500ms = snap.concealedMs500ms,
                        rttMs = snap.rttMs,
                        sentMonoMs = SystemClock.elapsedRealtime() and 0xFFFF_FFFFL,
                    )
                )
                for ((_, sig) in
                    pumpCallSignals(
                        chat,
                        vault,
                        iosId,
                        config.callId,
                        localIceQueue,
                        sentIceCount,
                        seenIncomingSignalIds,
                    )) {
                    if (sig.type == CallSignalType.ICE) sig.ice?.let(engine::addRemoteIceCandidate)
                }
                normalStats = engine.awaitCallStats()
                val elapsed = SystemClock.elapsedRealtime() - mediaStartMono
                if (
                    elapsed >= 3_500L &&
                        normalStats.outboundAudioPacketsSent > 0L &&
                        normalStats.inboundAudioPacketsReceived > 0L &&
                        normalStats.candidatePairState == "succeeded" &&
                        normalStats.currentRoundTripTimeMs != null &&
                        normalStats.dtlsState == "connected" &&
                        receivedHealthPackets.isNotEmpty()
                ) {
                    break
                }
                delay(450L)
            }
        }
        assertRealMediaStats("Pixel 6 Normal Call", normalStats, requireRelay = false)
        assertTrue(
            "Pixel 6 must receive real vipi-health packets from iPhone SE",
            receivedHealthPackets.isNotEmpty(),
        )
        log(
            "Scenario 5B: REAL RTP stats verified: txPkts=${normalStats.outboundAudioPacketsSent} " +
                "txBytes=${normalStats.outboundAudioBytesSent} rxPkts=${normalStats.inboundAudioPacketsReceived} " +
                "rxBytes=${normalStats.inboundAudioBytesReceived} pair=${normalStats.localCandidateType}/${normalStats.remoteCandidateType} " +
                "rttMs=${normalStats.currentRoundTripTimeMs} dtls=${normalStats.dtlsState} rxHealth=${receivedHealthPackets.size}"
        )

        // Real mid-call Mute / Unmute verifying native org.webrtc.AudioTrack.enabled()
        engine.setMicrophoneMuted(true)
        delay(120L)
        val trackEnabledWhileMuted = engine.readNativeAudioTrackEnabled()
        assertFalse("Mid-call mute must disable engine.isMicEnabled", engine.isMicEnabled)
        assertFalse("Mid-call mute must disable real native AudioTrack", trackEnabledWhileMuted)
        engine.setMicrophoneMuted(false)
        delay(120L)
        val trackEnabledAfterUnmute = engine.readNativeAudioTrackEnabled()
        assertTrue("Mid-call unmute must re-enable engine.isMicEnabled", engine.isMicEnabled)
        assertTrue("Mid-call unmute must re-enable real native AudioTrack", trackEnabledAfterUnmute)

        // Mid-call silent ICE_RESTART + renegotiated ANSWER
        val preRestartHealthCount = receivedHealthPackets.size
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
        assertFalse("ICE_RESTART must NOT use call urgency", iceRestartSignal.requiresCallUrgency)
        chat.enqueueCallSignal(iosId, iceRestartSignal)
        chat.synchronize()

        var restartAnswerApplied = false
        withTimeout(30_000L) {
            while (!restartAnswerApplied) {
                for ((msgId, sig) in
                    pumpCallSignals(
                        chat,
                        vault,
                        iosId,
                        config.callId,
                        localIceQueue,
                        sentIceCount,
                        seenIncomingSignalIds,
                    )) {
                    if (
                        sig.type == CallSignalType.ANSWER &&
                            msgId != initialAnswerId &&
                            sig.sdp != null
                    ) {
                        engine.applyRemoteAnswer(sig.sdp!!)
                        restartAnswerApplied = true
                        log("Scenario 5B: Applied renegotiated ICE_RESTART ANSWER from iPhone SE")
                    } else if (sig.type == CallSignalType.ICE) {
                        sig.ice?.let(engine::addRemoteIceCandidate)
                    }
                }
                if (!restartAnswerApplied) delay(200L)
            }
        }

        // Wait for at least 1 post-restart real vipi-health packet from iPhone SE
        withTimeout(15_000L) {
            while (receivedHealthPackets.size <= preRestartHealthCount) {
                val snap = latestStatsRef.get()
                engine.sendHealthPacket(
                    CallHealthPacket(
                        localVad = audioRouter.pcmSnapshot.localVad,
                        localMuted = false,
                        btRoute = false,
                        zeroPcmFault = false,
                        seq = ++healthSeq,
                        echoSeq = receivedHealthPackets.lastOrNull()?.seq ?: 0L,
                        rxAudioPkts500ms = snap.rxAudioPkts500ms,
                        rxLossPermille = snap.rxLossPermille,
                        concealedMs500ms = snap.concealedMs500ms,
                        rttMs = snap.rttMs,
                        sentMonoMs = SystemClock.elapsedRealtime() and 0xFFFF_FFFFL,
                    )
                )
                for ((_, sig) in
                    pumpCallSignals(
                        chat,
                        vault,
                        iosId,
                        config.callId,
                        localIceQueue,
                        sentIceCount,
                        seenIncomingSignalIds,
                    )) {
                    if (sig.type == CallSignalType.ICE) sig.ice?.let(engine::addRemoteIceCandidate)
                }
                delay(350L)
            }
        }
        val postRestartStats = engine.awaitCallStats()
        assertEquals("connected", postRestartStats.dtlsState)

        // Wait for iPhone SE to finish its mid-call mute/unmute check before sending clipA
        // (receiving a clip switches iOS into .instantClips mode which disables mic capture).
        withTimeout(20_000L) {
            while (
                chat.messages(iosId).none {
                    !it.outgoing && it.text == "E2E_S5B_IOS_MUTE_OK:${config.callId}"
                }
            ) {
                delay(200L)
                chat.synchronize()
            }
        }

        // Exchange real vipi-clips DataChannel payloads over live DTLS-SRTP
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
            "iPhone SE vipi-clips payload SHA-256 mismatch",
            expectedClipBSha,
            actualClipBSha,
        )
        assertEquals(1_200, verifiedClipFromIos.third)

        // Wait for iPhone SE to finish reading its Phase 5B stats before sending HANGUP
        withTimeout(20_000L) {
            while (
                chat.messages(iosId).none {
                    !it.outgoing && it.text == "E2E_S5B_IOS_READY_HANGUP:${config.callId}"
                }
            ) {
                delay(250L)
                chat.synchronize()
            }
        }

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
        log(
            "Scenario 5B PASSED: Real RTP + real health + mid-call mute + ICE restart + clips + hangup"
        )

        return JSONObject()
            .put("local_dtls_fingerprint", localOfferFp)
            .put("remote_dtls_fingerprint", remoteAnswerFp ?: "")
            .put("sent_ice_candidates", sentIceCount[0])
            .put("received_ice_candidates", receivedRemoteIceCount)
            .put("webrtc_connected", connectedFlag.get())
            .put("call_me_auto_resolved", true)
            .put("real_health_packets_sent", healthSeq)
            .put("real_health_packets_received", receivedHealthPackets.size)
            .put("real_stats", normalStats.toJson())
            .put("post_restart_dtls_state", postRestartStats.dtlsState)
            .put("mid_call_mute_track_disabled", !trackEnabledWhileMuted)
            .put("mid_call_unmute_track_enabled", trackEnabledAfterUnmute)
            .put("ice_restart_renegotiated", restartAnswerApplied)
            .put("clip_a_sha256", clipASha)
            .put("clip_b_sha256", actualClipBSha)
            .put("hangup_sent", true)
    } finally {
        engine.close()
        audioRouter.release()
    }
}

private suspend fun CrossPlatformLiveE2EDeviceTest.runPhase5CRelayOnlyCall(
    app: Context,
    chat: ChatSession,
    transport: ServiceClient,
    vault: MessageVault,
    iosId: UUID,
    config: CrossPlatformLiveE2EDeviceTest.E2EConfig,
    cancelProof: JSONObject,
): JSONObject {
    log("Scenario 5C: Waiting for iPhone SE relay-only TURN OFFER (iceTransportPolicy = RELAY)")
    val cancelCallId = cancelProof.getString("cancel_call_id")
    val device = requireNotNull(chat.eventDevice())

    var relayOfferMsgId: UUID? = null
    var relayOfferSig: CallSignalPayload? = null
    withTimeout(45_000L) {
        while (relayOfferSig == null) {
            delay(250L)
            chat.synchronize()
            vault.transaction {
                for (idStr in vault.ids("incoming")) {
                    val msgUuid = runCatching { UUID.fromString(idStr) }.getOrNull() ?: continue
                    val stored = vault.get("incoming", idStr)?.let(StoredChat::parse) ?: continue
                    val sig = stored.features.callSignal ?: continue
                    if (
                        sig.type == CallSignalType.OFFER &&
                            sig.callId != config.callId &&
                            sig.callId != cancelCallId &&
                            sig.sdp != null
                    ) {
                        relayOfferMsgId = msgUuid
                        relayOfferSig = sig
                        break
                    }
                }
            }
        }
    }
    val offer = requireNotNull(relayOfferSig)
    val relayCallId = offer.callId
    val relayTurn = TurnCredentialsClient.fetch(transport, device)
    assertFalse(
        "Relay-only TURN credentials must come from live PG16 backend",
        relayTurn.fromFallback,
    )

    val audioRouter = CallAudioRouter(app)
    val engine = WebRtcVoiceEngine(app)
    val localAnswerRef = AtomicReference<String>()
    val localIceQueue = CopyOnWriteArrayList<IceCandidatePayload>()
    val connectedFlag = AtomicBoolean(false)
    val failedFlag = AtomicBoolean(false)

    val listener =
        object : VoiceCallEngineListener {
            override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) = Unit

            override fun onLocalAnswerReady(sdp: String) {
                localAnswerRef.set(sdp)
            }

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

            override fun onRemoteHealthPacket(packet: CallHealthPacket) = Unit

            override fun onRemoteInstantClip(
                clipId: String,
                bytes: ByteArray,
                durationMs: Int,
                mime: String,
            ) = Unit

            override fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) {
                audioRouter.onPreEncoderPcm(bytes, sampleRateHz, channels, !engine.isMicEnabled)
            }
        }

    try {
        // Prepare incoming offer in Pre-Ring Warm-Up with forceRelay = true
        // (IceTransportsType.RELAY)!
        engine.prepareIncomingOffer(
            remoteOfferSdp = requireNotNull(offer.sdp),
            iceServers = relayTurn.iceServers,
            listener = listener,
            forceRelay = true,
        )
        delay(250L)
        val preRingMicDisabled = !engine.isMicEnabled && !engine.readNativeAudioTrackEnabled()
        val preRingPlayoutMuted = engine.isRemotePlayoutMuted
        assertTrue(
            "Android Pre-Ring invariant: mic must be disabled before answer",
            preRingMicDisabled,
        )
        assertTrue(
            "Android Pre-Ring invariant: playout must be muted before answer",
            preRingPlayoutMuted,
        )

        audioRouter.activateForCall(onRouteChanged = {})
        engine.answerIncomingCall()
        withTimeout(15_000L) {
            while (localAnswerRef.get() == null) delay(50L)
        }
        val answerSdp = requireNotNull(localAnswerRef.get())
        chat.enqueueCallSignal(
            iosId,
            CallSignalPayload(
                callId = relayCallId,
                type = CallSignalType.ANSWER,
                sentAtMs = System.currentTimeMillis(),
                sdp = answerSdp,
            ),
        )
        chat.synchronize()

        val seenIncomingSignalIds = mutableSetOf<UUID>().apply { relayOfferMsgId?.let(::add) }
        val sentIceCount = intArrayOf(0)
        var rxIceCount = 0
        withTimeout(45_000L) {
            while (!connectedFlag.get()) {
                check(!failedFlag.get()) {
                    "Pixel 6 relay-only WebRTC ICE/DTLS entered FAILED state"
                }
                for ((_, sig) in
                    pumpCallSignals(
                        chat,
                        vault,
                        iosId,
                        relayCallId,
                        localIceQueue,
                        sentIceCount,
                        seenIncomingSignalIds,
                    )) {
                    if (sig.type == CallSignalType.ICE) {
                        sig.ice?.let {
                            engine.addRemoteIceCandidate(it)
                            rxIceCount++
                        }
                    }
                }
                delay(200L)
            }
        }
        log(
            "Scenario 5C: RELAY-ONLY DTLS-SRTP CONNECTED via Coturn! (txIce=${sentIceCount[0]}, rxIce=$rxIceCount)"
        )

        // Let real SRTP audio flow through Coturn for >= 3.5 seconds!
        val mediaStartMono = SystemClock.elapsedRealtime()
        var relayStats = WebRtcCallStatsReport()
        withTimeout(20_000L) {
            while (true) {
                for ((_, sig) in
                    pumpCallSignals(
                        chat,
                        vault,
                        iosId,
                        relayCallId,
                        localIceQueue,
                        sentIceCount,
                        seenIncomingSignalIds,
                    )) {
                    if (sig.type == CallSignalType.ICE) sig.ice?.let(engine::addRemoteIceCandidate)
                }
                relayStats = engine.awaitCallStats()
                val elapsed = SystemClock.elapsedRealtime() - mediaStartMono
                if (
                    elapsed >= 3_500L &&
                        relayStats.outboundAudioPacketsSent > 0L &&
                        relayStats.inboundAudioPacketsReceived > 0L &&
                        relayStats.candidatePairState == "succeeded" &&
                        relayStats.currentRoundTripTimeMs != null &&
                        relayStats.dtlsState == "connected" &&
                        (relayStats.localCandidateType == "relay" ||
                            relayStats.remoteCandidateType == "relay")
                ) {
                    break
                }
                delay(400L)
            }
        }
        assertRealMediaStats("Pixel 6 Relay-Only TURN Call", relayStats, requireRelay = true)
        log(
            "Scenario 5C: REAL TURN RELAY RTP stats verified: txPkts=${relayStats.outboundAudioPacketsSent} " +
                "rxPkts=${relayStats.inboundAudioPacketsReceived} pair=${relayStats.localCandidateType}/${relayStats.remoteCandidateType} " +
                "rttMs=${relayStats.currentRoundTripTimeMs} dtls=${relayStats.dtlsState}"
        )

        chat.sendWithFeatures(
            "E2E_S5C_ANDROID_STATS_OK:$relayCallId",
            iosId,
            co.fallsoft.vipi.chat.ChatFeatures.EMPTY,
            silent = true,
        )
        chat.synchronize()

        var hangupReceived = false
        withTimeout(25_000L) {
            while (!hangupReceived) {
                for ((_, sig) in
                    pumpCallSignals(
                        chat,
                        vault,
                        iosId,
                        relayCallId,
                        localIceQueue,
                        sentIceCount,
                        seenIncomingSignalIds,
                    )) {
                    if (sig.type == CallSignalType.HANGUP) hangupReceived = true
                }
                if (!hangupReceived) delay(250L)
            }
        }
        log("Scenario 5C PASSED: Real TURN relay SRTP + Android Pre-Ring + clean hangup verified")

        return JSONObject()
            .put("relay_call_id", relayCallId)
            .put("force_relay_enforced", true)
            .put("android_pre_ring_mic_disabled", preRingMicDisabled)
            .put("android_pre_ring_playout_muted", preRingPlayoutMuted)
            .put("webrtc_connected", connectedFlag.get())
            .put("hangup_received", hangupReceived)
            .put("real_stats", relayStats.toJson())
    } finally {
        engine.close()
        audioRouter.release()
    }
}
