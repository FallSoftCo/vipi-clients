package co.fallsoft.vipi.chat

import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionEvent
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSessionStateMachine
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import java.util.Base64
import kotlinx.coroutines.launch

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
    activeBridge?.sendSignal(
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

internal fun VoiceCallController.resumeLiveCallFromClips() {
    val current = activeCall ?: return
    val nextState =
        CallSessionStateMachine.reduce(current.sessionState, CallSessionEvent.ResumeLiveCall)
    if (nextState != CallSessionState.CONNECTED) return
    activeClipPlayer?.stopPlayback()
    activeEngine?.setMicrophoneMuted(current.muted)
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
            activeBridge?.sendSignal(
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
    val item = InstantClipItem(clipId, false, durationMs, bytes, mime, wallClockMs())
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
            instantClips = (current.instantClips + item).takeLast(VoiceCallController.MAX_CLIPS_UI),
        )
    }
    togglePlayInstantClip(clipId)
}
