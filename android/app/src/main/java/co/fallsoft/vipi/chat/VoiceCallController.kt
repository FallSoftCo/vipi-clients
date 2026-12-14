package co.fallsoft.vipi.chat

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallAudioRouter
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionEvent
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSessionStateMachine
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.InstantClipRecorderPlayer
import co.fallsoft.vipi.media.SdpAudioPolicy
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.WebRtcVoiceEngine
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Process-scoped 1:1 E2EE WebRTC voice call coordinator.
 *
 * Enforces fail-closed trust/block/identity-change gates, Pre-Ring ICE warm-up with mic strictly
 * disabled while ringing, bidirectional `vipi-health` telemetry + eyes-free earcons, BT zero-PCM
 * 1-tap phone-mic recovery, Instant Clips fallback with `0.75×` learner replay, and automatic
 * `CallMeStore.resolveOnCallConnected` clearing the instant a call connects.
 */
internal class VoiceCallController(
    private val engineFactory: () -> VoiceCallMediaEngine,
    private val audioFactory: () -> CallAudioController,
    private val clipFactory: () -> InstantClipRecorderPlayer? = { null },
    internal val scope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    internal val wallClockMs: () -> Long = System::currentTimeMillis,
    private val monoClockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val autoStartTimers: Boolean = true,
) {
    var activeCall by mutableStateOf<ActiveVoiceCallState?>(null)
        private set

    internal val healthRuntime = VoiceCallHealthRuntime()
    internal var activeBridge: CallSignalingBridge? = null
    internal var activeEngine: VoiceCallMediaEngine? = null
    private var activeAudio: CallAudioController? = null
    internal var activeClipPlayer: InstantClipRecorderPlayer? = null
    private var attachedSession: ChatSession? = null
    private var healthJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var resolvedCallMeForActiveCall = false

    fun attachSession(session: ChatSession?) {
        if (attachedSession != null && attachedSession !== session) {
            onSessionClosed(attachedSession!!)
        }
        attachedSession = session
    }

    fun onSessionClosed(session: ChatSession) {
        if (attachedSession !== session) return
        attachedSession = null
        if (activeCall?.sessionState?.isActiveSession == true) endCall(CallEndReason.COMPLETED)
        else dismissEndedCall()
    }

    fun startOutgoingCall(session: ChatSession, peer: UUID): CallTrustGateResult {
        attachedSession = session
        return startOutgoingCall(ChatSessionCallBridge(session), peer)
    }

    fun startOutgoingCall(bridge: CallSignalingBridge, peer: UUID): CallTrustGateResult {
        val gate = evaluatePeerVoiceCallGate(bridge, peer)
        if (gate != CallTrustGateResult.ALLOWED) return gate
        if (activeCall?.sessionState?.isActiveSession == true) return CallTrustGateResult.ALLOWED

        val callId = UUID.randomUUID().toString()
        prepareCallResources(bridge)
        activeAudio?.activateForCall(::onAudioRouteUpdated)
        activeAudio?.startNetworkMonitor(::onNetworkTransition)
        val engine = engineFactory().also { activeEngine = it }
        activeCall =
            ActiveVoiceCallState(
                callId = callId,
                peer = peer,
                peerName = bridge.peerDisplayName(peer),
                sessionState =
                    CallSessionStateMachine.reduce(
                        CallSessionState.IDLE,
                        CallSessionEvent.StartOutgoing,
                    ),
                micEnabledOnEngine = true,
            )

        scope.launch {
            val turn = bridge.fetchTurnCredentials()
            if (activeCall?.callId != callId) return@launch
            engine.startOutgoingCall(turn.iceServers, createEngineListener(callId, peer))
            updateCallState { it.copy(micEnabledOnEngine = engine.isMicEnabled) }
        }
        scheduleRingTimeout(callId, outgoing = true)
        return CallTrustGateResult.ALLOWED
    }

    fun onIncomingSignal(
        session: ChatSession,
        peer: UUID,
        signal: CallSignalPayload,
        nowMs: Long = wallClockMs(),
    ): Boolean {
        attachedSession = session
        return onIncomingSignal(ChatSessionCallBridge(session), peer, signal, nowMs)
    }

    fun onIncomingSignal(
        bridge: CallSignalingBridge,
        peer: UUID,
        signal: CallSignalPayload,
        nowMs: Long = wallClockMs(),
    ): Boolean {
        if (evaluatePeerVoiceCallGate(bridge, peer) != CallTrustGateResult.ALLOWED) return false
        if (!signal.isAcceptableAt(nowMs)) return false
        if (signal.type == CallSignalType.OFFER) {
            return handleIncomingOffer(bridge, peer, signal, nowMs)
        }
        val current = activeCall ?: return false
        if (current.callId != signal.callId || current.peer != peer) return false
        return when (signal.type) {
            CallSignalType.ANSWER -> {
                val sdp =
                    signal.sdp?.takeIf(SdpAudioPolicy::hasValidDtlsFingerprint) ?: return false
                ringTimeoutJob?.cancel()
                activeEngine?.applyRemoteAnswer(sdp)
                transitionSession(CallSessionEvent.RemoteAnswer)
                true
            }
            CallSignalType.ICE -> {
                val ice = signal.ice ?: return false
                activeEngine?.addRemoteIceCandidate(ice)
                true
            }
            CallSignalType.ICE_RESTART -> {
                val sdp =
                    signal.sdp?.takeIf(SdpAudioPolicy::hasValidDtlsFingerprint) ?: return false
                activeEngine?.applyRemoteIceRestartOffer(sdp)
                transitionSession(CallSessionEvent.NetworkHandoff)
                true
            }
            CallSignalType.RINGING -> {
                if (signal.preRingWarm) updateCallState { it.copy(isPreRingWarm = true) }
                true
            }
            CallSignalType.BUSY -> {
                finishLocally(
                    signal.reason ?: CallEndReason.BUSY,
                    offerLeaveCallMe = current.sessionState == CallSessionState.OUTGOING_DIALING,
                )
                true
            }
            CallSignalType.HANGUP -> {
                finishLocally(
                    signal.reason ?: CallEndReason.COMPLETED,
                    offerLeaveCallMe = current.sessionState == CallSessionState.OUTGOING_DIALING,
                )
                true
            }
            CallSignalType.INSTANT_CLIP -> {
                val b64 = signal.clipBase64
                if (b64 != null) {
                    val decoded = runCatching { Base64.getDecoder().decode(b64) }.getOrNull()
                    if (decoded != null && decoded.isNotEmpty()) {
                        handleReceivedInstantClip(
                            signal.clipId ?: UUID.randomUUID().toString(),
                            decoded,
                            signal.clipDurationMs ?: 2_000,
                            signal.clipMime ?: "audio/mp4",
                        )
                    }
                } else {
                    transitionSession(CallSessionEvent.SwitchToInstantClips)
                }
                true
            }
            CallSignalType.OFFER -> false
        }
    }

    private fun handleIncomingOffer(
        bridge: CallSignalingBridge,
        peer: UUID,
        signal: CallSignalPayload,
        nowMs: Long,
    ): Boolean {
        val sdp = signal.sdp?.takeIf(SdpAudioPolicy::hasValidDtlsFingerprint) ?: return false
        val existing = activeCall
        if (existing != null && existing.sessionState.isActiveSession) {
            if (existing.callId == signal.callId) return true
            bridge.sendSignal(
                peer,
                CallSignalPayload(
                    callId = signal.callId,
                    type = CallSignalType.BUSY,
                    sentAtMs = nowMs,
                    reason = CallEndReason.BUSY,
                ),
            )
            return false
        }

        prepareCallResources(bridge)
        val engine = engineFactory().also { activeEngine = it }
        // Pre-Ring ICE Warm-Up: initialize PeerConnection while ringing with mic strictly disabled.
        activeCall =
            ActiveVoiceCallState(
                callId = signal.callId,
                peer = peer,
                peerName = bridge.peerDisplayName(peer),
                sessionState =
                    CallSessionStateMachine.reduce(
                        CallSessionState.IDLE,
                        CallSessionEvent.IncomingOffer(preRingWarm = true),
                    ),
                isPreRingWarm = true,
                micEnabledOnEngine = false,
            )

        scope.launch {
            val turn = bridge.fetchTurnCredentials()
            if (activeCall?.callId != signal.callId) return@launch
            engine.prepareIncomingOffer(
                sdp,
                turn.iceServers,
                createEngineListener(signal.callId, peer),
            )
            updateCallState { it.copy(micEnabledOnEngine = engine.isMicEnabled) }
            bridge.sendSignal(
                peer,
                CallSignalPayload(
                    callId = signal.callId,
                    type = CallSignalType.RINGING,
                    sentAtMs = wallClockMs(),
                    preRingWarm = true,
                ),
            )
        }
        scheduleRingTimeout(signal.callId, outgoing = false)
        return true
    }

    fun answerIncomingCall() {
        val current = activeCall ?: return
        if (current.sessionState != CallSessionState.INCOMING_RINGING) return
        ringTimeoutJob?.cancel()
        activeAudio?.activateForCall(::onAudioRouteUpdated)
        activeAudio?.startNetworkMonitor(::onNetworkTransition)
        val engine = activeEngine
        engine?.answerIncomingCall()
        updateCallState {
            it.copy(
                sessionState =
                    CallSessionStateMachine.reduce(it.sessionState, CallSessionEvent.LocalAnswer),
                micEnabledOnEngine = engine?.isMicEnabled ?: true,
            )
        }
    }

    fun declineIncomingCall() {
        val current = activeCall ?: return
        activeBridge?.sendSignal(
            current.peer,
            CallSignalPayload(
                callId = current.callId,
                type = CallSignalType.HANGUP,
                sentAtMs = wallClockMs(),
                reason = CallEndReason.DECLINED,
            ),
        )
        finishLocally(CallEndReason.DECLINED, offerLeaveCallMe = false)
    }

    fun endCall(reason: CallEndReason = CallEndReason.COMPLETED) {
        val current = activeCall ?: return
        if (current.sessionState.isActiveSession) {
            activeBridge?.sendSignal(
                current.peer,
                CallSignalPayload(
                    callId = current.callId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = wallClockMs(),
                    reason = reason,
                ),
            )
        }
        finishLocally(reason, offerLeaveCallMe = false)
    }

    fun dismissEndedCall() {
        if (activeCall?.sessionState?.isActiveSession != true) activeCall = null
    }

    fun toggleMute() {
        val current = activeCall ?: return
        val nextMuted = !current.muted
        if (current.sessionState != CallSessionState.INCOMING_RINGING) {
            activeEngine?.setMicrophoneMuted(nextMuted)
        }
        updateCallState {
            it.copy(
                muted = nextMuted,
                micEnabledOnEngine = activeEngine?.isMicEnabled ?: !nextMuted,
            )
        }
    }

    fun toggleSpeaker() {
        val current = activeCall ?: return
        val nextSpeaker = !current.speakerEnabled
        activeAudio?.setSpeakerEnabled(nextSpeaker)
        updateCallState {
            it.copy(
                speakerEnabled = nextSpeaker,
                audioRoute = if (nextSpeaker) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE,
            )
        }
    }

    fun selectAudioRoute(route: CallAudioRoute) {
        activeAudio?.selectRoute(route)
        updateCallState {
            it.copy(audioRoute = route, speakerEnabled = route == CallAudioRoute.SPEAKER)
        }
    }

    fun usePhoneMic() {
        activeAudio?.switchToPhoneMic()
        healthRuntime.resetForRouteOrModeRecovery()
        updateCallState {
            it.copy(
                healthState = CallHealthState.CALM,
                audioRoute =
                    if (it.speakerEnabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE,
            )
        }
    }

    fun switchToInstantClips() = switchToInstantClipsMode()

    fun resumeLiveCall() = resumeLiveCallFromClips()

    fun startRecordingInstantClip() = beginRecordingInstantClip()

    fun finishRecordingInstantClip(send: Boolean) = completeRecordingInstantClip(send)

    internal fun sendInstantClipBytes(
        clipId: String,
        bytes: ByteArray,
        durationMs: Int,
        mime: String = "audio/mp4",
    ) = dispatchInstantClipBytes(clipId, bytes, durationMs, mime)

    fun playInstantClip(clipId: String) = togglePlayInstantClip(clipId)

    fun toggleClipSlowSpeed() {
        updateCallState { it.copy(clipSlowSpeed = !it.clipSlowSpeed) }
    }

    internal fun runHealthTick(networkTransition: Boolean = false) {
        val current = activeCall ?: return
        if (
            current.sessionState !in
                setOf(
                    CallSessionState.CONNECTED,
                    CallSessionState.RECONNECTING,
                    CallSessionState.INSTANT_CLIPS,
                )
        )
            return
        val engine = activeEngine ?: return
        val tick =
            healthRuntime.runTick(current, engine, activeAudio, monoClockMs(), networkTransition)
        updateCallState {
            it.copy(
                healthState = tick.healthState,
                missedSpeechDurationMs = tick.missedSpeechDurationMs,
                signalRecoveredInClipsMode = tick.signalRecoveredInClipsMode,
            )
        }
    }

    private fun onNetworkTransition() {
        scope.launch {
            if (activeCall?.sessionState == CallSessionState.CONNECTED) {
                transitionSession(CallSessionEvent.NetworkHandoff)
                runHealthTick(networkTransition = true)
            }
        }
    }

    private fun onAudioRouteUpdated(routeState: CallAudioRouteState) {
        scope.launch {
            updateCallState {
                it.copy(
                    audioRoute = routeState.activeRoute,
                    availableRoutes = routeState.availableRoutes,
                    bluetoothDeviceName = routeState.bluetoothDeviceName,
                    speakerEnabled = routeState.speakerEnabled,
                )
            }
        }
    }

    private fun createEngineListener(callId: String, peer: UUID): VoiceCallEngineListener =
        object : VoiceCallEngineListener {
            override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
                scope.launch {
                    if (activeCall?.callId != callId) return@launch
                    activeBridge?.sendSignal(
                        peer,
                        CallSignalPayload(
                            callId = callId,
                            type =
                                if (isIceRestart) CallSignalType.ICE_RESTART
                                else CallSignalType.OFFER,
                            sentAtMs = wallClockMs(),
                            sdp = sdp,
                        ),
                    )
                }
            }

            override fun onLocalAnswerReady(sdp: String) {
                scope.launch {
                    if (activeCall?.callId != callId) return@launch
                    activeBridge?.sendSignal(
                        peer,
                        CallSignalPayload(
                            callId = callId,
                            type = CallSignalType.ANSWER,
                            sentAtMs = wallClockMs(),
                            sdp = sdp,
                        ),
                    )
                }
            }

            override fun onLocalIceCandidate(candidate: IceCandidatePayload) {
                scope.launch {
                    if (activeCall?.callId != callId) return@launch
                    activeBridge?.sendSignal(
                        peer,
                        CallSignalPayload(
                            callId = callId,
                            type = CallSignalType.ICE,
                            sentAtMs = wallClockMs(),
                            ice = candidate,
                        ),
                    )
                }
            }

            override fun onConnectionStateChanged(
                connected: Boolean,
                disconnected: Boolean,
                failed: Boolean,
            ) {
                scope.launch {
                    val current = activeCall ?: return@launch
                    if (current.callId != callId) return@launch
                    when {
                        connected -> handleEngineConnected(peer)
                        disconnected && current.sessionState == CallSessionState.CONNECTED ->
                            transitionSession(CallSessionEvent.NetworkHandoff)
                        failed -> finishLocally(CallEndReason.FAILED, offerLeaveCallMe = false)
                    }
                }
            }

            override fun onRemoteHealthPacket(packet: CallHealthPacket) {
                scope.launch {
                    if (activeCall?.callId == callId) {
                        healthRuntime.onRemoteHealthPacket(packet, monoClockMs())
                    }
                }
            }

            override fun onRemoteInstantClip(
                clipId: String,
                bytes: ByteArray,
                durationMs: Int,
                mime: String,
            ) {
                scope.launch {
                    if (activeCall?.callId == callId) {
                        handleReceivedInstantClip(clipId, bytes, durationMs, mime)
                    }
                }
            }

            override fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) {
                activeAudio?.onPreEncoderPcm(
                    bytes,
                    sampleRateHz,
                    channels,
                    activeCall?.muted == true,
                )
            }
        }

    private fun handleEngineConnected(peer: UUID) {
        val current = activeCall ?: return
        if (current.sessionState == CallSessionState.INCOMING_RINGING) return
        ringTimeoutJob?.cancel()
        healthRuntime.onConnected(monoClockMs())
        val nowWall = wallClockMs()
        val nextState =
            CallSessionStateMachine.reduce(
                current.sessionState,
                if (current.sessionState == CallSessionState.RECONNECTING) {
                    CallSessionEvent.IceRecovered
                } else {
                    CallSessionEvent.IceConnected
                },
            )
        if (nextState == CallSessionState.CONNECTED && !resolvedCallMeForActiveCall) {
            resolvedCallMeForActiveCall = true
            activeBridge?.resolveCallMeOnConnected(peer, nowWall)
        }
        updateCallState {
            it.copy(
                sessionState = nextState,
                connectedAtMs = it.connectedAtMs ?: nowWall,
                micEnabledOnEngine = activeEngine?.isMicEnabled ?: !it.muted,
            )
        }
        startHealthLoop()
    }

    private fun handleReceivedInstantClip(
        clipId: String,
        bytes: ByteArray,
        durationMs: Int,
        mime: String,
    ) = acceptIncomingInstantClip(clipId, bytes, durationMs, mime)

    private fun prepareCallResources(bridge: CallSignalingBridge) {
        tearDownResources()
        activeBridge = bridge
        activeAudio = audioFactory()
        activeClipPlayer = clipFactory()
        healthRuntime.reset(monoClockMs())
        resolvedCallMeForActiveCall = false
    }

    private fun startHealthLoop() {
        if (!autoStartTimers || healthJob?.isActive == true) return
        healthJob = scope.launch {
            while (isActive && activeCall?.sessionState?.isActiveSession == true) {
                delay(HEALTH_TICK_INTERVAL_MS)
                runHealthTick(networkTransition = false)
            }
        }
    }

    private fun scheduleRingTimeout(callId: String, outgoing: Boolean) {
        if (!autoStartTimers) return
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(CallSignalPayload.MAX_OFFER_AGE_MS)
            val current = activeCall ?: return@launch
            if (
                current.callId == callId &&
                    current.sessionState in
                        setOf(
                            CallSessionState.OUTGOING_DIALING,
                            CallSessionState.INCOMING_RINGING,
                        )
            ) {
                activeBridge?.sendSignal(
                    current.peer,
                    CallSignalPayload(
                        callId = callId,
                        type = CallSignalType.HANGUP,
                        sentAtMs = wallClockMs(),
                        reason = CallEndReason.MISSED,
                    ),
                )
                finishLocally(CallEndReason.MISSED, offerLeaveCallMe = outgoing)
            }
        }
    }

    private fun finishLocally(reason: CallEndReason, offerLeaveCallMe: Boolean) {
        tearDownResources()
        updateCallState {
            it.copy(
                sessionState = CallSessionState.ENDED,
                healthState = CallHealthState.CALM,
                micEnabledOnEngine = false,
                recordingInstantClip = false,
                playingClipId = null,
                showLeaveCallMeOffer = offerLeaveCallMe,
                endReason = reason,
            )
        }
        if (!offerLeaveCallMe && autoStartTimers) {
            val endedId = activeCall?.callId
            scope.launch {
                delay(1_200L)
                if (
                    activeCall?.callId == endedId &&
                        activeCall?.sessionState == CallSessionState.ENDED
                ) {
                    activeCall = null
                }
            }
        }
    }

    private fun tearDownResources() {
        healthJob?.cancel()
        healthJob = null
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        activeClipPlayer?.release()
        activeClipPlayer = null
        activeEngine?.close()
        activeEngine = null
        activeAudio?.release()
        activeAudio = null
        activeBridge = null
    }

    private fun transitionSession(event: CallSessionEvent) {
        updateCallState {
            it.copy(sessionState = CallSessionStateMachine.reduce(it.sessionState, event))
        }
    }

    internal inline fun updateCallState(transform: (ActiveVoiceCallState) -> ActiveVoiceCallState) {
        val current = activeCall ?: return
        activeCall = transform(current)
    }

    companion object {
        private const val HEALTH_TICK_INTERVAL_MS = 500L
        internal const val MAX_CLIPS_UI = 24
        @Volatile private var sharedInstance: VoiceCallController? = null

        fun ensureInitialized(context: Context): VoiceCallController {
            sharedInstance?.let {
                return it
            }
            val app = context.applicationContext
            return synchronized(this) {
                sharedInstance
                    ?: VoiceCallController(
                            engineFactory = { WebRtcVoiceEngine(app) },
                            audioFactory = { CallAudioRouter(app) },
                            clipFactory = { InstantClipRecorderPlayer(app) },
                        )
                        .also { sharedInstance = it }
            }
        }

        fun evaluatePeerCallGate(bridge: CallSignalingBridge, peer: UUID): CallTrustGateResult =
            evaluatePeerVoiceCallGate(bridge, peer)
    }
}
