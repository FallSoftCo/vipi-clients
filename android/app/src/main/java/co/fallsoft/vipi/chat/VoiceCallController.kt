package co.fallsoft.vipi.chat

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallAudioRouter
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallForegroundService
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionEvent
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSessionStateMachine
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.InstantClipRecorderPlayer
import co.fallsoft.vipi.media.SdpAudioPolicy
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.WebRtcVoiceEngine
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.transport.TurnCredentialsResult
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
    private val monoClockMs: () -> Long = SystemClock::elapsedRealtime,
    private val autoStartTimers: Boolean = true,
    private val onClearIncomingCallNotification: (String?) -> Unit = {},
    private val onCallForegroundServiceChanged: (Boolean) -> Unit = {},
    private val onHeadlessHangupFlush: ((PendingTerminalHangup) -> Unit)? = null,
) {
    var activeCall by mutableStateOf<ActiveVoiceCallState?>(null)
        private set

    internal val healthRuntime = VoiceCallHealthRuntime()
    internal var activeBridge: CallSignalingBridge? = null
    internal var activeEngine: VoiceCallMediaEngine? = null
    internal var activeEngineCallId: String? = null
    private var activeEngineGeneration = 0L
    private var nextEngineGeneration = 0L
    internal val signalBuffer = CallSignalBuffer()
    internal var awaitingIncomingOfferPrepare = false
    internal val pendingActiveCallIce = ArrayDeque<IceCandidatePayload>()
    private var activeAudio: CallAudioController? = null
    internal var activeClipPlayer: InstantClipRecorderPlayer? = null
    private var attachedSession: CallSessionHandle? = null
    private var activeAccountId: UUID? = null
    private var healthJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var connectingTimeoutJob: Job? = null
    private var reconnectingTimeoutJob: Job? = null
    private var iceDisconnectDebounceJob: Job? = null
    private var iceFailedRestartCount = 0
    private var resolvedCallMeForActiveCall = false
    private var incomingOfferPrepared = false
    private var pendingAnswer = false
    private var pendingNotificationAnswerCallId: String? = null
    internal var deferredNotificationAnswerCallId by mutableStateOf<String?>(null)
        private set

    private var heldByAudioFocusLoss = false
    internal val turnLease = VoiceCallTurnLeaseCoordinator(scope, monoClockMs, wallClockMs)
    @Volatile private var cachedMuted = false
    private val pendingOutboundSignals = ArrayDeque<Pair<UUID, CallSignalPayload>>()
    internal val pendingTerminalHangups = PendingTerminalHangupQueue()
    @Volatile internal var accountEpoch = 0L

    internal val currentAccountId: UUID?
        get() = activeAccountId ?: activeBridge?.accountId

    fun attachSession(session: CallSessionHandle?) {
        val nextAccount = session?.sessionAccountId
        if (nextAccount != null && activeAccountId != null && nextAccount != activeAccountId) {
            onAccountSignedOut()
        }
        if (attachedSession != null && attachedSession !== session) {
            onSessionClosed(attachedSession!!)
        }
        attachedSession = session
        if (
            session != null &&
                !session.isSessionClosed &&
                activeCall?.sessionState?.isActiveSession == true
        ) {
            if (activeBridge == null || activeBridge?.sessionHandle != null) {
                reattachBridge(session.createCallSignalingBridge())
            }
        }
    }

    internal fun reattachBridge(bridge: CallSignalingBridge) {
        activeBridge = bridge
        pendingTerminalHangups.flushTo(bridge)
        flushPendingOutboundSignals()
        val current = activeCall
        if (
            current != null &&
                current.sessionState == CallSessionState.CONNECTED &&
                !resolvedCallMeForActiveCall &&
                activeBridge?.isUsable == true
        ) {
            resolvedCallMeForActiveCall = true
            activeBridge?.resolveCallMeOnConnected(current.peer, wallClockMs())
        }
        if (
            current != null &&
                turnLease.turnFromFallback &&
                bridge.isUsable &&
                activeEngine != null &&
                incomingOfferPrepared &&
                current.sessionState in
                    setOf(
                        CallSessionState.CONNECTING,
                        CallSessionState.CONNECTED,
                        CallSessionState.RECONNECTING,
                    )
        ) {
            triggerIceRestartWithTurnRefresh(current.sessionState == CallSessionState.RECONNECTING)
        }
    }

    /**
     * Detaches a closing [CallSessionHandle] (e.g. background `InboxWorker` releasing its transient
     * `ChatSession`) WITHOUT hanging up an active incoming/connecting/connected call. Active calls
     * are only torn down on explicit [onAccountSignedOut] or user/peer hangup.
     */
    fun onSessionClosed(session: CallSessionHandle) {
        if (attachedSession === session) attachedSession = null
        if (activeBridge?.sessionHandle === session) {
            activeBridge = null
        }
        if (activeCall?.sessionState?.isActiveSession != true) dismissEndedCall()
    }

    /** Explicit account sign-out / deletion tear-down: terminates any active call and clears UI. */
    fun onAccountSignedOut() {
        accountEpoch++
        onClearIncomingCallNotification(null)
        activeBridge?.invalidate()
        turnLease.reset()
        if (activeCall?.sessionState?.isActiveSession == true) {
            endCall(CallEndReason.COMPLETED, flushHeadless = false)
        } else {
            tearDownResources()
        }
        pendingTerminalHangups.clear()
        activeCall = null
        cachedMuted = false
        pendingNotificationAnswerCallId = null
        deferredNotificationAnswerCallId = null
        signalBuffer.clear()
        attachedSession = null
        activeAccountId = null
    }

    fun startOutgoingCall(session: CallSessionHandle, peer: UUID): CallTrustGateResult {
        val nextAccount = session.sessionAccountId
        if (nextAccount != null && activeAccountId != null && nextAccount != activeAccountId) {
            onAccountSignedOut()
        }
        attachedSession = session
        return startOutgoingCall(session.createCallSignalingBridge(), peer)
    }

    fun startOutgoingCall(bridge: CallSignalingBridge, peer: UUID): CallTrustGateResult {
        val gate = evaluatePeerVoiceCallGate(bridge, peer)
        if (gate != CallTrustGateResult.ALLOWED) return gate
        if (activeCall?.sessionState?.isActiveSession == true) return CallTrustGateResult.ALLOWED

        val callId = UUID.randomUUID().toString()
        prepareCallResources(bridge)
        CallAudioArbitration.setVoiceCallActive(true)
        activeAudio?.activateForCall(
            ::onAudioRouteUpdated,
            ::onAudioFocusLost,
            ::onAudioFocusGained,
        )
        activeAudio?.startNetworkMonitor(::onNetworkTransition)
        onCallForegroundServiceChanged(true)
        val engineGen = ++nextEngineGeneration
        val engine =
            engineFactory().also {
                activeEngine = it
                activeEngineCallId = callId
                activeEngineGeneration = engineGen
            }
        val initialRoute = activeAudio?.routeState ?: CallAudioRouteState()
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
                speakerEnabled = initialRoute.speakerEnabled,
                audioRoute = initialRoute.activeRoute,
                availableRoutes = initialRoute.availableRoutes,
                bluetoothDeviceName = initialRoute.bluetoothDeviceName,
                micEnabledOnEngine = true,
            )

        scope.launch {
            val turn = bridge.fetchTurnCredentials()
            val current = activeCall
            if (
                current == null || current.callId != callId || !current.sessionState.isActiveSession
            ) {
                closeStaleEngineIfOwned(callId, engine, engineGen)
                return@launch
            }
            recordTurnCredentials(turn)
            val shouldMute = current.muted || heldByAudioFocusLoss
            engine.startOutgoingCall(
                turn.iceServers,
                buildEngineListener(callId, peer),
                initialMuted = shouldMute,
            )
            val afterStart = activeCall
            if (afterStart != null && afterStart.callId == callId) {
                val mustMute = afterStart.muted || heldByAudioFocusLoss
                if (mustMute) engine.setMicrophoneMuted(true)
                if (heldByAudioFocusLoss) engine.setRemotePlayoutMuted(true)
                updateCallState {
                    it.copy(micEnabledOnEngine = if (mustMute) false else engine.isMicEnabled)
                }
            }
        }
        scheduleRingTimeout(callId, outgoing = true)
        return CallTrustGateResult.ALLOWED
    }

    fun onIncomingSignal(
        session: CallSessionHandle,
        peer: UUID,
        signal: CallSignalPayload,
        nowMs: Long = wallClockMs(),
    ): Boolean {
        val nextAccount = session.sessionAccountId
        if (nextAccount != null && activeAccountId != null && nextAccount != activeAccountId) {
            return false
        }
        attachedSession = session
        return onIncomingSignal(session.createCallSignalingBridge(), peer, signal, nowMs)
    }

    fun onIncomingSignal(
        bridge: CallSignalingBridge,
        peer: UUID,
        signal: CallSignalPayload,
        nowMs: Long = wallClockMs(),
    ): Boolean {
        if (evaluatePeerVoiceCallGate(bridge, peer) != CallTrustGateResult.ALLOWED) return false
        if (!signal.isAcceptableAt(nowMs)) return false
        if (signal.type == CallSignalType.OFFER)
            return handleIncomingOffer(bridge, peer, signal, nowMs)
        val current = activeCall
        if (current == null || current.callId != signal.callId || current.peer != peer) {
            signalBuffer.recordOutOfOrderSignal(peer, signal, current, nowMs, monoClockMs())
            return false
        }
        if (activeBridge == null || activeBridge?.isUsable != true) {
            activeBridge = bridge
            flushPendingOutboundSignals()
        }
        return dispatchActiveCallSignal(current, signal)
    }

    private fun handleIncomingOffer(
        bridge: CallSignalingBridge,
        peer: UUID,
        signal: CallSignalPayload,
        nowMs: Long,
    ): Boolean {
        val sdp = signal.sdp?.takeIf(SdpAudioPolicy::hasValidDtlsFingerprint) ?: return false
        val monoNow = monoClockMs()
        if (signalBuffer.isTombstoned(peer, signal.callId, monoNow)) return false
        val existing = activeCall
        if (
            existing != null &&
                existing.sessionState.isActiveSession &&
                existing.peer == peer &&
                existing.callId == signal.callId
        ) {
            return true
        }
        val glare =
            signalBuffer.resolveIncomingOfferGlare(existing, currentAccountId, peer, signal.callId)
        if (!glare.proceed) {
            if (glare.replyBusy) {
                bridge.sendSignal(
                    peer,
                    CallSignalPayload(
                        callId = signal.callId,
                        type = CallSignalType.BUSY,
                        sentAtMs = nowMs,
                        reason = CallEndReason.BUSY,
                    ),
                )
            }
            return false
        }
        if (VoiceCallSanctuaryGate.isIncomingCallSilenced(bridge, peer, nowMs)) return false
        val autoAnswerGlare = glare.autoAnswer
        val preserveMuted = glare.preserveMuted
        val preOfferIce = signalBuffer.drainPreOfferIce(peer, signal.callId, monoNow)
        glare.yieldedOutgoing?.let { signalBuffer.recordTombstone(it.first, it.second, monoNow) }
        prepareCallResources(bridge)
        CallAudioArbitration.setVoiceCallActive(true)
        val engineGen = ++nextEngineGeneration
        val engine =
            engineFactory().also {
                activeEngine = it
                activeEngineCallId = signal.callId
                activeEngineGeneration = engineGen
            }
        pendingActiveCallIce.addAll(preOfferIce.mapNotNull { it.ice })
        awaitingIncomingOfferPrepare = true
        val answerFromNotification = pendingNotificationAnswerCallId == signal.callId
        if (answerFromNotification) pendingNotificationAnswerCallId = null
        val autoAnswerNow = autoAnswerGlare || answerFromNotification
        val initialSessionState =
            if (autoAnswerNow) {
                pendingAnswer = true
                onClearIncomingCallNotification(signal.callId)
                activeAudio?.activateForCall(
                    ::onAudioRouteUpdated,
                    ::onAudioFocusLost,
                    ::onAudioFocusGained,
                )
                activeAudio?.startNetworkMonitor(::onNetworkTransition)
                onCallForegroundServiceChanged(true)
                CallSessionState.CONNECTING
            } else {
                CallSessionStateMachine.reduce(
                    CallSessionState.IDLE,
                    CallSessionEvent.IncomingOffer(preRingWarm = true),
                )
            }
        val remoteDtlsFingerprint = SdpAudioPolicy.normalizedDtlsFingerprint(sdp)
        activeCall =
            ActiveVoiceCallState(
                callId = signal.callId,
                peer = peer,
                peerName = bridge.peerDisplayName(peer),
                sessionState = initialSessionState,
                muted = preserveMuted,
                isPreRingWarm = true,
                micEnabledOnEngine = false,
                remoteDtlsFingerprint = remoteDtlsFingerprint,
                dtlsFingerprintPrefix =
                    SdpAudioPolicy.resolveCallSasPrefix(null, remoteDtlsFingerprint),
            )
        cachedMuted = preserveMuted

        launchIncomingOfferWarmup(bridge, engine, engineGen, peer, signal, sdp)
        scheduleRingTimeout(signal.callId, outgoing = false)
        if (autoAnswerNow) scheduleConnectingTimeout(signal.callId)
        return true
    }

    private fun launchIncomingOfferWarmup(
        bridge: CallSignalingBridge,
        engine: VoiceCallMediaEngine,
        engineGen: Long,
        peer: UUID,
        signal: CallSignalPayload,
        sdp: String,
    ) {
        turnLease.launchIncomingOfferWarmup(
            bridge = bridge,
            engine = engine,
            engineGen = engineGen,
            peer = peer,
            signal = signal,
            isCallStillActive = { callId ->
                activeCall?.let { it.callId == callId && it.sessionState.isActiveSession } == true
            },
            closeStaleEngine = ::closeStaleEngineIfOwned,
            onOfferPrepared = { preparedEngine, iceServers, offerSignal, offerPeer ->
                preparedEngine.prepareIncomingOffer(
                    sdp,
                    iceServers,
                    buildEngineListener(offerSignal.callId, offerPeer),
                )
                incomingOfferPrepared = true
                awaitingIncomingOfferPrepare = false
                while (pendingActiveCallIce.isNotEmpty()) {
                    preparedEngine.addRemoteIceCandidate(pendingActiveCallIce.removeFirst())
                }
                if (pendingAnswer) {
                    pendingAnswer = false
                    preparedEngine.answerIncomingCall()
                    val mustMute = activeCall?.muted == true || heldByAudioFocusLoss
                    if (mustMute) preparedEngine.setMicrophoneMuted(true)
                    if (heldByAudioFocusLoss) preparedEngine.setRemotePlayoutMuted(true)
                    updateCallState {
                        it.copy(
                            micEnabledOnEngine =
                                if (mustMute) false else preparedEngine.isMicEnabled
                        )
                    }
                    false
                } else {
                    updateCallState { it.copy(micEnabledOnEngine = preparedEngine.isMicEnabled) }
                    true
                }
            },
            onRingingFallbackBuffer = ::sendOrBufferSignal,
        )
    }

    internal suspend fun awaitIncomingWarmupForSession(
        session: CallSessionHandle,
        timeoutMs: Long,
    ) = turnLease.awaitWarmupForSession(session, timeoutMs)

    fun answerIncomingCall() {
        val current = activeCall ?: return
        if (current.sessionState != CallSessionState.INCOMING_RINGING) return
        onClearIncomingCallNotification(current.callId)
        if (deferredNotificationAnswerCallId == current.callId) {
            deferredNotificationAnswerCallId = null
        }
        ringTimeoutJob?.cancel()
        activeAudio?.activateForCall(
            ::onAudioRouteUpdated,
            ::onAudioFocusLost,
            ::onAudioFocusGained,
        )
        activeAudio?.startNetworkMonitor(::onNetworkTransition)
        onCallForegroundServiceChanged(true)
        val engine = activeEngine
        if (incomingOfferPrepared && engine != null) {
            engine.answerIncomingCall()
            if (current.muted) engine.setMicrophoneMuted(true)
            updateCallState {
                it.copy(
                    sessionState =
                        CallSessionStateMachine.reduce(
                            it.sessionState,
                            CallSessionEvent.LocalAnswer,
                        ),
                    micEnabledOnEngine = engine.isMicEnabled,
                )
            }
        } else {
            pendingAnswer = true
            updateCallState {
                it.copy(
                    sessionState =
                        CallSessionStateMachine.reduce(
                            it.sessionState,
                            CallSessionEvent.LocalAnswer,
                        ),
                    micEnabledOnEngine = false,
                )
            }
        }
        scheduleConnectingTimeout(current.callId)
    }

    fun declineIncomingCall(triggerHeadlessFlush: Boolean = true): PendingTerminalHangup? {
        val current = activeCall ?: return null
        onClearIncomingCallNotification(current.callId)
        val hangup =
            CallSignalPayload(
                callId = current.callId,
                type = CallSignalType.HANGUP,
                sentAtMs = wallClockMs(),
                reason = CallEndReason.DECLINED,
            )
        val queued = sendOrBufferTerminalHangup(current.peer, hangup, triggerHeadlessFlush)
        finishLocally(CallEndReason.DECLINED, offerLeaveCallMe = false)
        return queued
    }

    fun requestNotificationAnswer(callId: String) {
        if (callId.isBlank()) return
        val current = activeCall
        val peerForCall = current?.takeIf { it.callId == callId }?.peer
        if (signalBuffer.isTombstonedOrLocalDeclined(peerForCall, callId, monoClockMs())) return
        if (current != null && current.sessionState.isActiveSession && current.callId != callId) {
            return
        }
        onClearIncomingCallNotification(callId)
        deferredNotificationAnswerCallId = callId
    }

    internal fun consumeDeferredNotificationAnswer(callId: String): Boolean {
        if (deferredNotificationAnswerCallId != callId) return false
        deferredNotificationAnswerCallId = null
        return true
    }

    fun answerIncomingCallIfMatching(callId: String) {
        if (callId.isBlank()) return
        val current = activeCall
        val peerForCall = current?.takeIf { it.callId == callId }?.peer
        if (signalBuffer.isTombstonedOrLocalDeclined(peerForCall, callId, monoClockMs())) return
        if (current != null && current.sessionState.isActiveSession && current.callId != callId) {
            return
        }
        onClearIncomingCallNotification(callId)
        if (current != null && current.callId == callId) {
            if (current.sessionState == CallSessionState.INCOMING_RINGING) answerIncomingCall()
            return
        }
        pendingNotificationAnswerCallId = callId
    }

    fun declineIncomingCallIfMatching(
        callId: String,
        triggerHeadlessFlush: Boolean = true,
    ): PendingTerminalHangup? {
        if (callId.isBlank()) return null
        val current = activeCall
        if (current == null || !current.sessionState.isActiveSession || current.callId == callId) {
            onClearIncomingCallNotification(callId)
        }
        if (pendingNotificationAnswerCallId == callId) pendingNotificationAnswerCallId = null
        if (deferredNotificationAnswerCallId == callId) deferredNotificationAnswerCallId = null
        signalBuffer.recordTombstone(
            current?.takeIf { it.callId == callId }?.peer,
            callId,
            monoClockMs(),
        )
        return if (
            current != null &&
                current.callId == callId &&
                current.sessionState == CallSessionState.INCOMING_RINGING
        ) {
            declineIncomingCall(triggerHeadlessFlush)
        } else null
    }

    fun endCall(reason: CallEndReason = CallEndReason.COMPLETED, flushHeadless: Boolean = true) {
        val current = activeCall ?: return
        onClearIncomingCallNotification(current.callId)
        if (current.sessionState.isActiveSession) {
            sendOrBufferTerminalHangup(
                current.peer,
                CallSignalPayload(
                    callId = current.callId,
                    type = CallSignalType.HANGUP,
                    sentAtMs = wallClockMs(),
                    reason = reason,
                ),
                flushHeadless,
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
        val engineMutedBlocked =
            heldByAudioFocusLoss ||
                current.sessionState == CallSessionState.INCOMING_RINGING ||
                current.sessionState == CallSessionState.INSTANT_CLIPS
        if (!engineMutedBlocked) {
            activeEngine?.setMicrophoneMuted(nextMuted)
        }
        updateCallState {
            it.copy(
                muted = nextMuted,
                localAudioLevel = if (nextMuted) 0f else it.localAudioLevel,
                micEnabledOnEngine =
                    if (engineMutedBlocked) false else activeEngine?.isMicEnabled ?: !nextMuted,
            )
        }
    }

    fun toggleSpeaker() {
        val current = activeCall ?: return
        val nextSpeaker = !current.speakerEnabled
        activeAudio?.setSpeakerEnabled(nextSpeaker)
        val restoredRoute =
            if (nextSpeaker) CallAudioRoute.SPEAKER
            else CallAudioRouter.preferredNonSpeakerRoute(current.availableRoutes)
        updateCallState {
            it.copy(
                speakerEnabled = nextSpeaker,
                audioRoute = restoredRoute,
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
            healthRuntime.runTick(
                call = current,
                engine = engine,
                audio = activeAudio,
                nowMonoMs = monoClockMs(),
                networkTransition = networkTransition,
                onRequestIceRestart = { triggerIceRestartWithTurnRefresh() },
            )
        val webrtc = engine as? WebRtcVoiceEngine
        updateCallState {
            it.copy(
                healthState = tick.healthState,
                missedSpeechDurationMs = tick.missedSpeechDurationMs,
                signalRecoveredInClipsMode = tick.signalRecoveredInClipsMode,
                localAudioLevel = if (it.muted) 0f else (webrtc?.localAudioLevel ?: 0f),
                remoteAudioLevel = webrtc?.remoteAudioLevel ?: 0f,
            )
        }
    }

    internal fun recordTurnCredentials(turn: TurnCredentialsResult) =
        turnLease.recordTurnCredentials(turn)

    internal fun shouldRefreshTurnCredentials(nowMonoMs: Long = monoClockMs()): Boolean =
        turnLease.shouldRefreshTurnCredentials(nowMonoMs)

    internal fun triggerIceRestartWithTurnRefresh(
        isRecoveringOrFailed: Boolean = activeCall?.sessionState == CallSessionState.RECONNECTING
    ) {
        val current = activeCall ?: return
        val engine = activeEngine ?: return
        if (!current.sessionState.isActiveSession) return
        turnLease.triggerIceRestartWithTurnRefresh(
            callId = current.callId,
            engine = engine,
            bridge = activeBridge,
            isRecoveringOrFailed = isRecoveringOrFailed,
        ) { callId, ownedEngine ->
            val latest = activeCall
            latest != null &&
                latest.callId == callId &&
                latest.sessionState.isActiveSession &&
                activeEngine === ownedEngine
        }
    }

    private fun onNetworkTransition() {
        scope.launch {
            val current = activeCall ?: return@launch
            if (current.sessionState == CallSessionState.CONNECTED) {
                transitionSession(CallSessionEvent.NetworkHandoff)
                scheduleReconnectingTimeout(current.callId)
                runHealthTick(networkTransition = true)
            }
        }
    }

    internal fun onEngineDisconnected(callId: String) {
        val current = activeCall ?: return
        if (current.callId != callId || current.sessionState != CallSessionState.CONNECTED) return
        transitionSession(CallSessionEvent.NetworkHandoff)
        scheduleReconnectingTimeout(callId)
        iceDisconnectDebounceJob?.cancel()
        iceDisconnectDebounceJob = scope.launch {
            delay(ICE_DISCONNECT_DEBOUNCE_MS)
            val latest = activeCall ?: return@launch
            if (latest.callId == callId && latest.sessionState == CallSessionState.RECONNECTING) {
                triggerIceRestartWithTurnRefresh(isRecoveringOrFailed = true)
            }
        }
    }

    internal fun onEngineFailed(callId: String, peer: UUID) {
        val current = activeCall ?: return
        if (current.callId != callId || !current.sessionState.isActiveSession) return
        if (current.sessionState == CallSessionState.INSTANT_CLIPS) {
            return
        }
        if (iceFailedRestartCount < MAX_ICE_FAILED_RESTARTS) {
            iceFailedRestartCount++
            if (current.sessionState == CallSessionState.CONNECTED) {
                transitionSession(CallSessionEvent.NetworkHandoff)
            }
            if (activeCall?.sessionState == CallSessionState.RECONNECTING) {
                scheduleReconnectingTimeout(callId)
            }
            triggerIceRestartWithTurnRefresh(isRecoveringOrFailed = true)
            return
        }
        sendOrBufferSignal(
            peer,
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.HANGUP,
                sentAtMs = wallClockMs(),
                reason = CallEndReason.FAILED,
            ),
        )
        finishLocally(CallEndReason.FAILED, offerLeaveCallMe = false)
    }

    internal fun scheduleConnectingTimeout(callId: String) {
        if (!autoStartTimers) return
        connectingTimeoutJob?.cancel()
        connectingTimeoutJob = scope.launch {
            delay(CONNECTING_TIMEOUT_MS)
            val current = activeCall ?: return@launch
            if (current.callId == callId && current.sessionState == CallSessionState.CONNECTING) {
                sendOrBufferSignal(
                    current.peer,
                    CallSignalPayload(
                        callId = callId,
                        type = CallSignalType.HANGUP,
                        sentAtMs = wallClockMs(),
                        reason = CallEndReason.FAILED,
                    ),
                )
                finishLocally(CallEndReason.FAILED, offerLeaveCallMe = false)
            }
        }
    }

    internal fun scheduleReconnectingTimeout(callId: String) {
        if (!autoStartTimers || reconnectingTimeoutJob?.isActive == true) return
        reconnectingTimeoutJob = scope.launch {
            delay(RECONNECTING_TIMEOUT_MS)
            val current = activeCall ?: return@launch
            if (current.callId == callId && current.sessionState == CallSessionState.RECONNECTING) {
                sendOrBufferSignal(
                    current.peer,
                    CallSignalPayload(
                        callId = callId,
                        type = CallSignalType.HANGUP,
                        sentAtMs = wallClockMs(),
                        reason = CallEndReason.FAILED,
                    ),
                )
                finishLocally(CallEndReason.FAILED, offerLeaveCallMe = false)
            }
        }
    }

    internal fun cancelReconnectingTimers() {
        reconnectingTimeoutJob?.cancel()
        reconnectingTimeoutJob = null
        iceDisconnectDebounceJob?.cancel()
        iceDisconnectDebounceJob = null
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

    private fun onAudioFocusLost(@Suppress("UNUSED_PARAMETER") transient: Boolean) {
        scope.launch {
            val current = activeCall ?: return@launch
            if (
                current.sessionState in
                    setOf(
                        CallSessionState.OUTGOING_DIALING,
                        CallSessionState.CONNECTING,
                        CallSessionState.CONNECTED,
                        CallSessionState.RECONNECTING,
                    )
            ) {
                heldByAudioFocusLoss = true
                activeEngine?.setMicrophoneMuted(true)
                activeEngine?.setRemotePlayoutMuted(true)
                updateCallState { it.copy(micEnabledOnEngine = false) }
            }
        }
    }

    private fun onAudioFocusGained() {
        scope.launch {
            if (!heldByAudioFocusLoss) return@launch
            heldByAudioFocusLoss = false
            val current = activeCall ?: return@launch
            if (
                current.sessionState in
                    setOf(
                        CallSessionState.OUTGOING_DIALING,
                        CallSessionState.CONNECTING,
                        CallSessionState.CONNECTED,
                        CallSessionState.RECONNECTING,
                    )
            ) {
                activeEngine?.setMicrophoneMuted(current.muted)
                activeEngine?.setRemotePlayoutMuted(false)
                updateCallState {
                    it.copy(micEnabledOnEngine = activeEngine?.isMicEnabled ?: !current.muted)
                }
            }
        }
    }

    internal fun currentMonoClockMs(): Long = monoClockMs()

    internal fun dispatchPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) {
        activeAudio?.onPreEncoderPcm(bytes, sampleRateHz, channels, cachedMuted)
    }

    internal fun handleEngineConnected(peer: UUID) {
        val current = activeCall ?: return
        if (current.sessionState == CallSessionState.INCOMING_RINGING) return
        ringTimeoutJob?.cancel()
        connectingTimeoutJob?.cancel()
        connectingTimeoutJob = null
        cancelReconnectingTimers()
        iceFailedRestartCount = 0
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
        if (
            nextState == CallSessionState.CONNECTED &&
                !resolvedCallMeForActiveCall &&
                activeBridge?.isUsable == true
        ) {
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

    internal fun sendOrBufferTerminalHangup(
        peer: UUID,
        signal: CallSignalPayload,
        triggerHeadlessFlush: Boolean,
    ): PendingTerminalHangup? {
        val bridge = activeBridge
        if (bridge != null && bridge.isUsable) {
            bridge.sendSignal(peer, signal)
            return null
        }
        val pending = PendingTerminalHangup(currentAccountId, peer, signal, accountEpoch)
        pendingTerminalHangups.enqueue(pending)
        if (triggerHeadlessFlush) onHeadlessHangupFlush?.invoke(pending)
        return pending
    }

    internal fun sendOrBufferSignal(peer: UUID, signal: CallSignalPayload) {
        val bridge = activeBridge
        if (bridge != null && bridge.isUsable) {
            bridge.sendSignal(peer, signal)
        } else if (
            activeCall?.let {
                it.callId == signal.callId && it.sessionState.isActiveSession
            } == true && pendingOutboundSignals.size < MAX_BUFFERED_SIGNALS
        ) {
            pendingOutboundSignals.addLast(peer to signal)
        }
    }

    private fun flushPendingOutboundSignals() {
        val bridge = activeBridge ?: return
        if (!bridge.isUsable) return
        val activeId = activeCall?.callId
        while (pendingOutboundSignals.isNotEmpty()) {
            val (peer, signal) = pendingOutboundSignals.removeFirst()
            if (activeId == null || signal.callId == activeId) bridge.sendSignal(peer, signal)
        }
    }

    internal fun isCallTombstonedOrDeclined(peer: UUID, callId: String): Boolean =
        signalBuffer.isTombstonedOrLocalDeclined(peer, callId, monoClockMs())

    internal fun cancelRingTimeout() {
        ringTimeoutJob?.cancel()
    }

    private fun prepareCallResources(bridge: CallSignalingBridge) {
        tearDownResources()
        activeBridge = bridge
        activeAccountId = bridge.accountId
        activeAudio = audioFactory()
        activeClipPlayer = clipFactory()
        healthRuntime.reset(monoClockMs())
        resolvedCallMeForActiveCall = false
        incomingOfferPrepared = false
        pendingAnswer = false
        heldByAudioFocusLoss = false
        turnLease.reset()
        cachedMuted = false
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
                sendOrBufferTerminalHangup(
                    current.peer,
                    CallSignalPayload(
                        callId = callId,
                        type = CallSignalType.HANGUP,
                        sentAtMs = wallClockMs(),
                        reason = CallEndReason.MISSED,
                    ),
                    triggerHeadlessFlush = true,
                )
                finishLocally(CallEndReason.MISSED, offerLeaveCallMe = outgoing)
            }
        }
    }

    /**
     * Terminates an active outgoing dialing/connecting call when signaling delivery fails
     * terminally (e.g., HTTP 403 `call_conversation_required`).
     */
    fun failOutgoingCall(
        peer: UUID,
        callId: String,
        reason: CallEndReason = CallEndReason.FAILED,
    ) {
        val current = activeCall ?: return
        if (
            current.peer == peer &&
                current.callId == callId &&
                current.sessionState in
                    setOf(CallSessionState.OUTGOING_DIALING, CallSessionState.CONNECTING)
        ) {
            finishLocally(reason, offerLeaveCallMe = false)
        }
    }

    internal fun finishLocally(reason: CallEndReason, offerLeaveCallMe: Boolean) {
        val ending = activeCall
        ending?.let { signalBuffer.recordTombstone(it.peer, it.callId, monoClockMs()) }
        onClearIncomingCallNotification(ending?.callId)
        tearDownResources()
        updateCallState {
            it.copy(
                sessionState = CallSessionState.ENDED,
                healthState = CallHealthState.CALM,
                micEnabledOnEngine = false,
                localAudioLevel = 0f,
                remoteAudioLevel = 0f,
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
                    cachedMuted = false
                }
            }
        }
    }

    internal fun closeStaleEngineIfOwned(
        staleCallId: String,
        staleEngine: VoiceCallMediaEngine,
        staleEngineGen: Long,
    ) {
        if (
            activeEngine === staleEngine &&
                activeEngineGeneration == staleEngineGen &&
                (activeEngineCallId == staleCallId || activeCall == null)
        ) {
            staleEngine.close()
            activeEngine = null
            activeEngineCallId = null
            activeEngineGeneration = 0L
        }
    }

    private fun tearDownResources() {
        CallAudioArbitration.setVoiceCallActive(false)
        onCallForegroundServiceChanged(false)
        healthJob?.cancel()
        healthJob = null
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        connectingTimeoutJob?.cancel()
        connectingTimeoutJob = null
        cancelReconnectingTimers()
        iceFailedRestartCount = 0
        pendingOutboundSignals.clear()
        incomingOfferPrepared = false
        awaitingIncomingOfferPrepare = false
        pendingActiveCallIce.clear()
        pendingAnswer = false
        heldByAudioFocusLoss = false
        turnLease.reset()
        activeClipPlayer?.release()
        activeClipPlayer = null
        activeEngine?.close()
        activeEngine = null
        activeEngineCallId = null
        activeEngineGeneration = 0L
        activeAudio?.release()
        activeAudio = null
        activeBridge = null
    }

    internal fun transitionSession(event: CallSessionEvent) {
        updateCallState {
            it.copy(sessionState = CallSessionStateMachine.reduce(it.sessionState, event))
        }
    }

    internal inline fun updateCallState(transform: (ActiveVoiceCallState) -> ActiveVoiceCallState) {
        val current = activeCall ?: return
        val next = transform(current)
        cachedMuted = next.muted
        activeCall = next
    }

    companion object {
        private const val HEALTH_TICK_INTERVAL_MS = 500L
        private const val MAX_BUFFERED_SIGNALS = 64
        internal const val CONNECTING_TIMEOUT_MS = 30_000L
        internal const val RECONNECTING_TIMEOUT_MS = 40_000L
        internal const val ICE_DISCONNECT_DEBOUNCE_MS = 2_500L
        internal const val MAX_ICE_FAILED_RESTARTS = 2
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
                            onClearIncomingCallNotification = { callId ->
                                PushDelivery.clearIncomingCall(app, callId)
                            },
                            onCallForegroundServiceChanged = { active ->
                                if (active) CallForegroundService.start(app)
                                else CallForegroundService.stop(app)
                            },
                            onHeadlessHangupFlush =
                                HeadlessCallHangupFlush.callbackFor(app) { sharedInstance },
                        )
                        .also { sharedInstance = it }
            }
        }

        private fun dispatchOnMain(action: (VoiceCallController) -> Unit) {
            val instance = sharedInstance ?: return
            val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
            if (mainLooper == null || Looper.myLooper() == mainLooper) action(instance)
            else Handler(mainLooper).post { action(instance) }
        }

        fun failOutgoingCallIfInitialized(
            peer: UUID,
            callId: String,
            reason: CallEndReason = CallEndReason.FAILED,
        ) = dispatchOnMain { it.failOutgoingCall(peer, callId, reason) }

        fun onAccountSignedOutIfInitialized() = dispatchOnMain { it.onAccountSignedOut() }

        fun onAccountSignedOutSynchronously() {
            val instance = sharedInstance ?: return
            HeadlessCallHangupFlush.runOnMainSync { instance.onAccountSignedOut() }
        }

        fun evaluatePeerCallGate(bridge: CallSignalingBridge, peer: UUID): CallTrustGateResult =
            evaluatePeerVoiceCallGate(bridge, peer)

        fun hasRingingCall(): Boolean =
            sharedInstance?.activeCall?.sessionState == CallSessionState.INCOMING_RINGING

        fun hasActiveCall(): Boolean =
            sharedInstance?.activeCall?.sessionState?.isActiveSession == true

        internal suspend fun awaitIncomingWarmupIfInitialized(
            session: CallSessionHandle,
            timeoutMs: Long,
        ) {
            sharedInstance?.awaitIncomingWarmupForSession(session, timeoutMs)
        }

        fun answerIncomingCallFromNotification(callId: String) = dispatchOnMain {
            it.answerIncomingCallIfMatching(callId)
        }

        fun declineIncomingCallFromNotification(callId: String) = dispatchOnMain {
            it.declineIncomingCallIfMatching(callId)
        }

        suspend fun declineIncomingCallFromNotificationAndFlush(
            context: Context,
            callId: String,
            expectedAccount: String? = null,
            peerHint: UUID? = null,
        ): Boolean =
            HeadlessCallHangupFlush.declineAndFlush(
                context,
                sharedInstance,
                callId,
                expectedAccount,
                peerHint,
            )
    }
}
