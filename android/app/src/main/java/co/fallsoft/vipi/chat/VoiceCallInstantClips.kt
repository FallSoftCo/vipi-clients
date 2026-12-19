package co.fallsoft.vipi.chat

import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionEvent
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSessionStateMachine
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.SdpAudioPolicy
import co.fallsoft.vipi.media.VoiceCallEngineListener
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.launch

private val INSTANT_CLIP_ALLOWED_STATES =
    setOf(CallSessionState.CONNECTED, CallSessionState.RECONNECTING, CallSessionState.INSTANT_CLIPS)

/**
 * Instant Clips fallback mode operations for [VoiceCallController]: seamless switch from live
 * duplex voice without hanging up, hold-to-speak clip transmission over SCTP `vipi-clips` with E2EE
 * signaling fallback, auto-play on receipt, and `0.75×` learner replay toggle.
 */
internal fun VoiceCallController.switchToInstantClipsMode() {
    val current = activeCall ?: return
    val nextState =
        CallSessionStateMachine.reduce(current.sessionState, CallSessionEvent.SwitchToInstantClips)
    if (nextState != CallSessionState.INSTANT_CLIPS) return
    healthRuntime.resetForRouteOrModeRecovery()
    activeEngine?.setMicrophoneMuted(true)
    activeEngine?.setRemotePlayoutMuted(true)
    sendOrBufferSignal(
        current.peer,
        CallSignalPayload(
            callId = current.callId,
            type = CallSignalType.INSTANT_CLIP,
            sentAtMs = wallClockMs(),
        ),
    )
    updateCallState {
        it.copy(
            sessionState = nextState,
            healthState = CallHealthState.CALM,
            signalRecoveredInClipsMode = false,
            micEnabledOnEngine = false,
        )
    }
}

internal fun VoiceCallController.enterRemoteInstantClipsMode() {
    val current = activeCall ?: return
    val nextState =
        CallSessionStateMachine.reduce(current.sessionState, CallSessionEvent.SwitchToInstantClips)
    if (nextState != CallSessionState.INSTANT_CLIPS) return
    healthRuntime.resetForRouteOrModeRecovery()
    activeEngine?.setMicrophoneMuted(true)
    activeEngine?.setRemotePlayoutMuted(true)
    updateCallState {
        it.copy(
            sessionState = nextState,
            healthState = CallHealthState.CALM,
            signalRecoveredInClipsMode = false,
            micEnabledOnEngine = false,
        )
    }
}

internal fun VoiceCallController.resumeLiveCallFromClips() {
    val current = activeCall ?: return
    val nextState =
        CallSessionStateMachine.reduce(current.sessionState, CallSessionEvent.ResumeLiveCall)
    if (nextState != CallSessionState.CONNECTED) return
    activeClipPlayer?.stopPlayback()
    activeEngine?.setMicrophoneMuted(current.muted)
    activeEngine?.setRemotePlayoutMuted(false)
    healthRuntime.resetForRouteOrModeRecovery()
    sendOrBufferSignal(
        current.peer,
        CallSignalPayload(
            callId = current.callId,
            type = CallSignalType.RESUME_LIVE,
            sentAtMs = wallClockMs(),
        ),
    )
    if (activeEngine?.isClipsChannelOpen != true) {
        triggerIceRestartWithTurnRefresh()
    }
    updateCallState {
        it.copy(
            sessionState = nextState,
            healthState = CallHealthState.CALM,
            signalRecoveredInClipsMode = false,
            playingClipId = null,
            micEnabledOnEngine = activeEngine?.isMicEnabled ?: !current.muted,
        )
    }
}

private fun VoiceCallController.applyRemoteResumeLive(current: ActiveVoiceCallState) {
    val nextState =
        CallSessionStateMachine.reduce(current.sessionState, CallSessionEvent.ResumeLiveCall)
    if (nextState != CallSessionState.CONNECTED) return
    activeClipPlayer?.stopPlayback()
    activeEngine?.setMicrophoneMuted(current.muted)
    activeEngine?.setRemotePlayoutMuted(false)
    healthRuntime.resetForRouteOrModeRecovery()
    updateCallState {
        it.copy(
            sessionState = nextState,
            healthState = CallHealthState.CALM,
            signalRecoveredInClipsMode = false,
            playingClipId = null,
            micEnabledOnEngine = activeEngine?.isMicEnabled ?: !current.muted,
        )
    }
}

internal fun VoiceCallController.beginRecordingInstantClip() {
    val current = activeCall ?: return
    if (current.sessionState != CallSessionState.INSTANT_CLIPS) return
    activeClipPlayer?.stopPlayback()
    if (activeClipPlayer?.startRecording() != false) {
        updateCallState { it.copy(recordingInstantClip = true, playingClipId = null) }
    }
}

internal fun VoiceCallController.completeRecordingInstantClip(send: Boolean) {
    val current = activeCall ?: return
    if (!current.recordingInstantClip) return
    val recorded = activeClipPlayer?.stopRecording(keep = send)
    updateCallState { it.copy(recordingInstantClip = false) }
    if (send && recorded != null) {
        dispatchInstantClipBytes(recorded.id, recorded.bytes, recorded.durationMs, recorded.mime)
    }
}

internal fun VoiceCallController.dispatchInstantClipBytes(
    clipId: String,
    bytes: ByteArray,
    durationMs: Int,
    mime: String = "audio/mp4",
) {
    val current = activeCall ?: return
    val sentOverDc = activeEngine?.sendInstantClip(clipId, bytes, durationMs, mime) == true
    if (!sentOverDc) {
        val b64 = Base64.getEncoder().encodeToString(bytes)
        if (b64.length <= CallSignalPayload.MAX_CLIP_BASE64_BYTES) {
            sendOrBufferSignal(
                current.peer,
                CallSignalPayload(
                    callId = current.callId,
                    type = CallSignalType.INSTANT_CLIP,
                    sentAtMs = wallClockMs(),
                    clipId = clipId,
                    clipBase64 = b64,
                    clipDurationMs = durationMs,
                    clipMime = mime,
                ),
            )
        }
    }
    val item = InstantClipItem(clipId, true, durationMs, bytes, mime, wallClockMs())
    updateCallState {
        it.copy(instantClips = (it.instantClips + item).takeLast(VoiceCallController.MAX_CLIPS_UI))
    }
}

internal fun VoiceCallController.togglePlayInstantClip(clipId: String) {
    val current = activeCall ?: return
    val clip = current.instantClips.firstOrNull { it.id == clipId } ?: return
    if (current.playingClipId == clipId) {
        activeClipPlayer?.stopPlayback()
        updateCallState { it.copy(playingClipId = null) }
        return
    }
    updateCallState { it.copy(playingClipId = clipId) }
    val player =
        activeClipPlayer
            ?: run {
                updateCallState { it.copy(playingClipId = null) }
                return
            }
    player.playClip(clip.bytes, slowSpeed = current.clipSlowSpeed) {
        scope.launch {
            updateCallState {
                if (it.playingClipId == clipId) it.copy(playingClipId = null) else it
            }
        }
    }
}

internal fun VoiceCallController.acceptIncomingInstantClip(
    clipId: String,
    bytes: ByteArray,
    durationMs: Int,
    mime: String,
) {
    val snapshot = activeCall ?: return
    if (snapshot.sessionState !in INSTANT_CLIP_ALLOWED_STATES) return
    val item = InstantClipItem(clipId, false, durationMs, bytes, mime, wallClockMs())
    val enteringClips =
        snapshot.sessionState in setOf(CallSessionState.CONNECTED, CallSessionState.RECONNECTING)
    if (enteringClips) {
        healthRuntime.resetForRouteOrModeRecovery()
        activeEngine?.setMicrophoneMuted(true)
        activeEngine?.setRemotePlayoutMuted(true)
    }
    updateCallState { current ->
        val nextState =
            if (
                current.sessionState == CallSessionState.CONNECTED ||
                    current.sessionState == CallSessionState.RECONNECTING
            ) {
                CallSessionState.INSTANT_CLIPS
            } else current.sessionState
        current.copy(
            sessionState = nextState,
            micEnabledOnEngine = if (enteringClips) false else current.micEnabledOnEngine,
            instantClips = (current.instantClips + item).takeLast(VoiceCallController.MAX_CLIPS_UI),
        )
    }
    togglePlayInstantClip(clipId)
}

private fun recordLocalDtlsFingerprint(controller: VoiceCallController, sdp: String) {
    val fp = SdpAudioPolicy.normalizedDtlsFingerprint(sdp) ?: return
    controller.updateCallState { current ->
        current.copy(
            localDtlsFingerprint = fp,
            dtlsFingerprintPrefix =
                SdpAudioPolicy.resolveCallSasPrefix(fp, current.remoteDtlsFingerprint),
        )
    }
}

private fun recordRemoteDtlsFingerprint(controller: VoiceCallController, sdp: String) {
    val fp = SdpAudioPolicy.normalizedDtlsFingerprint(sdp) ?: return
    controller.updateCallState { current ->
        current.copy(
            remoteDtlsFingerprint = fp,
            dtlsFingerprintPrefix =
                SdpAudioPolicy.resolveCallSasPrefix(current.localDtlsFingerprint, fp),
        )
    }
}

private fun applyRemoteAnswerSignal(controller: VoiceCallController, sdp: String) {
    controller.cancelRingTimeout()
    recordRemoteDtlsFingerprint(controller, sdp)
    controller.activeEngine?.applyRemoteAnswer(sdp)
    controller.transitionSession(CallSessionEvent.RemoteAnswer)
}

private fun applyRemoteIceRestartSignal(
    controller: VoiceCallController,
    peer: UUID,
    sdp: String,
) {
    recordRemoteDtlsFingerprint(controller, sdp)
    val polite =
        controller.currentAccountId?.let {
            CallSessionStateMachine.isPolitePeer(it.toString(), peer.toString())
        } ?: true
    controller.activeEngine?.applyRemoteIceRestartOffer(sdp, polite = polite)
}

private fun sendLocalOfferSignal(
    controller: VoiceCallController,
    callId: String,
    peer: UUID,
    sdp: String,
    isIceRestart: Boolean,
) {
    recordLocalDtlsFingerprint(controller, sdp)
    controller.sendOrBufferSignal(
        peer,
        CallSignalPayload(
            callId = callId,
            type = if (isIceRestart) CallSignalType.ICE_RESTART else CallSignalType.OFFER,
            sentAtMs = controller.wallClockMs(),
            sdp = sdp,
        ),
    )
}

internal fun VoiceCallController.dispatchActiveCallSignal(
    current: ActiveVoiceCallState,
    signal: CallSignalPayload,
): Boolean =
    when (signal.type) {
        CallSignalType.ANSWER -> {
            if (!current.sessionState.isActiveSession) return false
            val sdp = signal.sdp?.takeIf(SdpAudioPolicy::hasValidDtlsFingerprint) ?: return false
            applyRemoteAnswerSignal(this, sdp)
            true
        }
        CallSignalType.ICE -> {
            if (!current.sessionState.isActiveSession) return false
            val ice = signal.ice ?: return false
            activeEngine?.addRemoteIceCandidate(ice)
            true
        }
        CallSignalType.ICE_RESTART -> {
            if (
                current.sessionState !in
                    setOf(
                        CallSessionState.CONNECTED,
                        CallSessionState.RECONNECTING,
                        CallSessionState.CONNECTING,
                        CallSessionState.INSTANT_CLIPS,
                    )
            ) {
                return false
            }
            val sdp = signal.sdp?.takeIf(SdpAudioPolicy::hasValidDtlsFingerprint) ?: return false
            applyRemoteIceRestartSignal(this, current.peer, sdp)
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
            if (current.sessionState !in INSTANT_CLIP_ALLOWED_STATES) return false
            val b64 = signal.clipBase64
            if (b64 != null) {
                val decoded = runCatching { Base64.getDecoder().decode(b64) }.getOrNull()
                if (decoded != null && decoded.isNotEmpty()) {
                    acceptIncomingInstantClip(
                        signal.clipId ?: UUID.randomUUID().toString(),
                        decoded,
                        signal.clipDurationMs ?: 2_000,
                        signal.clipMime ?: "audio/mp4",
                    )
                }
            } else {
                enterRemoteInstantClipsMode()
            }
            true
        }
        CallSignalType.RESUME_LIVE -> {
            if (current.sessionState != CallSessionState.INSTANT_CLIPS) return false
            applyRemoteResumeLive(current)
            true
        }
        CallSignalType.OFFER -> false
    }

internal fun VoiceCallController.buildEngineListener(
    callId: String,
    peer: UUID,
): VoiceCallEngineListener =
    object : VoiceCallEngineListener {
        override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
            scope.launch {
                if (
                    activeCall?.let { it.callId == callId && it.sessionState.isActiveSession } !=
                        true
                )
                    return@launch
                sendLocalOfferSignal(this@buildEngineListener, callId, peer, sdp, isIceRestart)
            }
        }

        override fun onLocalAnswerReady(sdp: String) {
            scope.launch {
                if (
                    activeCall?.let { it.callId == callId && it.sessionState.isActiveSession } !=
                        true
                )
                    return@launch
                recordLocalDtlsFingerprint(this@buildEngineListener, sdp)
                sendOrBufferSignal(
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
                if (
                    activeCall?.let {
                        it.callId == callId &&
                            it.sessionState.isActiveSession &&
                            it.sessionState != CallSessionState.INCOMING_RINGING
                    } != true
                )
                    return@launch
                sendOrBufferSignal(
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
                if (current.callId != callId || !current.sessionState.isActiveSession) return@launch
                when {
                    connected -> handleEngineConnected(peer)
                    disconnected && current.sessionState == CallSessionState.CONNECTED ->
                        transitionSession(CallSessionEvent.NetworkHandoff)
                    failed -> {
                        if (current.sessionState == CallSessionState.INSTANT_CLIPS) {
                            // Instant Clips remains usable via E2EE signaling fallback even if ICE
                            // fails.
                            return@launch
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
                }
            }
        }

        override fun onRemoteHealthPacket(packet: CallHealthPacket) {
            scope.launch {
                if (
                    activeCall?.let { it.callId == callId && it.sessionState.isActiveSession } ==
                        true
                ) {
                    healthRuntime.onRemoteHealthPacket(packet, currentMonoClockMs())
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
                if (
                    activeCall?.let {
                        it.callId == callId && it.sessionState in INSTANT_CLIP_ALLOWED_STATES
                    } == true
                ) {
                    acceptIncomingInstantClip(clipId, bytes, durationMs, mime)
                }
            }
        }

        override fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) {
            dispatchPreEncoderPcm(bytes, sampleRateHz, channels)
        }
    }
