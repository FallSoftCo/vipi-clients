package co.fallsoft.vipi.media

import co.fallsoft.vipi.transport.IceServerConfig
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription

internal data class VoiceCallStatsSnapshot(
    val rxAudioPkts500ms: Int = 0,
    val rxLossPermille: Int = 0,
    val concealedMs500ms: Int = 0,
    val rttMs: Int = 40,
    val lastMediaRxMs: Long = 0L,
)

internal data class WebRtcCallStatsReport(
    val outboundAudioPacketsSent: Long = 0L,
    val outboundAudioBytesSent: Long = 0L,
    val inboundAudioPacketsReceived: Long = 0L,
    val inboundAudioBytesReceived: Long = 0L,
    val candidatePairState: String = "",
    val currentRoundTripTimeMs: Double? = null,
    val localCandidateType: String = "",
    val remoteCandidateType: String = "",
    val dtlsState: String = "",
)

internal interface VoiceCallEngineListener {
    fun onLocalOfferReady(sdp: String, isIceRestart: Boolean)

    fun onLocalAnswerReady(sdp: String)

    fun onLocalIceCandidate(candidate: IceCandidatePayload)

    fun onConnectionStateChanged(connected: Boolean, disconnected: Boolean, failed: Boolean)

    fun onRemoteHealthPacket(packet: CallHealthPacket)

    fun onRemoteInstantClip(clipId: String, bytes: ByteArray, durationMs: Int, mime: String)

    fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int)
}

internal interface VoiceCallMediaEngine {
    val isMicEnabled: Boolean
    val isRemotePlayoutMuted: Boolean
    val isRedEnabled: Boolean
    val isClipsChannelOpen: Boolean

    fun startOutgoingCall(iceServers: List<IceServerConfig>, listener: VoiceCallEngineListener)

    fun startOutgoingCall(
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
        initialMuted: Boolean,
    ) {
        startOutgoingCall(iceServers, listener)
        if (initialMuted) setMicrophoneMuted(true)
    }

    fun startOutgoingCall(
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
        initialMuted: Boolean,
        forceRelay: Boolean,
    ) {
        startOutgoingCall(iceServers, listener, initialMuted)
    }

    /**
     * Pre-Ring ICE Warm-Up: immediately creates PeerConnection, sets remote offer, and gathers
     * ICE/TURN candidates while ringing with microphone disabled and remote playout muted until
     * [answerIncomingCall] is invoked.
     */
    fun prepareIncomingOffer(
        remoteOfferSdp: String,
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
    )

    fun prepareIncomingOffer(
        remoteOfferSdp: String,
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
        forceRelay: Boolean,
    ) {
        prepareIncomingOffer(remoteOfferSdp, iceServers, listener)
    }

    fun answerIncomingCall()

    fun applyRemoteAnswer(remoteAnswerSdp: String)

    fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean = true)

    fun addRemoteIceCandidate(candidate: IceCandidatePayload)

    fun setMicrophoneMuted(muted: Boolean)

    fun setRemotePlayoutMuted(muted: Boolean)

    fun setRedEnabled(enabled: Boolean)

    fun restartIce()

    fun updateIceServersAndRestartIce(iceServers: List<IceServerConfig>) {
        restartIce()
    }

    fun sendHealthPacket(packet: CallHealthPacket): Boolean

    fun sendInstantClip(clipId: String, bytes: ByteArray, durationMs: Int, mime: String): Boolean

    fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit)

    fun close()
}

internal class SimpleWebRtcSdpObserver(
    private val onCreateSuccess: ((SessionDescription) -> Unit)? = null,
    private val onSuccess: (() -> Unit)? = null,
    private val onFailure: ((String?) -> Unit)? = null,
) : SdpObserver {
    override fun onCreateSuccess(desc: SessionDescription?) {
        if (desc != null) onCreateSuccess?.invoke(desc)
    }

    override fun onSetSuccess() {
        onSuccess?.invoke()
    }

    override fun onCreateFailure(error: String?) {
        onFailure?.invoke(error)
    }

    override fun onSetFailure(error: String?) {
        onFailure?.invoke(error)
    }
}

internal class InboundAudioStatsTracker {
    private var prevPacketsReceived = -1L
    private var prevPacketsLost = -1L
    private var prevConcealedSamples = -1L
    @Volatile var lastMediaRxMonoMs = 0L

    @Synchronized
    fun reset(nowMonoMs: Long) {
        prevPacketsReceived = -1L
        prevPacketsLost = -1L
        prevConcealedSamples = -1L
        lastMediaRxMonoMs = nowMonoMs
    }

    @Synchronized
    fun notePacketReceived(nowMonoMs: Long) {
        if (nowMonoMs > lastMediaRxMonoMs) lastMediaRxMonoMs = nowMonoMs
    }

    @Synchronized
    fun compute(
        hasInboundAudio: Boolean,
        packetsRx: Long,
        packetsLost: Long,
        concealedSamples: Long,
        rttMs: Int,
        nowMonoMs: Long,
    ): VoiceCallStatsSnapshot {
        var deltaRx = 0
        var lossPermille = 0
        var concealedMs = 0
        if (hasInboundAudio) {
            if (prevPacketsReceived >= 0L) {
                deltaRx = (packetsRx - prevPacketsReceived).coerceAtLeast(0L).toInt()
                val deltaLost = (packetsLost - prevPacketsLost).coerceAtLeast(0L)
                val total = deltaRx.toLong() + deltaLost
                if (total > 0L) {
                    lossPermille = ((deltaLost * 1000L) / total).toInt().coerceIn(0, 1000)
                }
                val deltaConcealed = (concealedSamples - prevConcealedSamples).coerceAtLeast(0L)
                concealedMs = ((deltaConcealed * 1000L) / 48_000L).toInt().coerceIn(0, 500)
                if (deltaRx > 0) lastMediaRxMonoMs = nowMonoMs
            } else {
                lastMediaRxMonoMs = nowMonoMs
            }
            prevPacketsReceived = packetsRx
            prevPacketsLost = packetsLost
            prevConcealedSamples = concealedSamples
        }
        return VoiceCallStatsSnapshot(
            rxAudioPkts500ms = deltaRx,
            rxLossPermille = lossPermille,
            concealedMs500ms = concealedMs,
            rttMs = rttMs,
            lastMediaRxMs = lastMediaRxMonoMs,
        )
    }
}

/**
 * Pure mute state machine for [WebRtcVoiceEngine], preserving caller-requested remote playout mute
 * (e.g. audio-focus loss) across microphone toggles and SDP/answer mute re-application.
 */
internal class VoiceCallAudioMuteState {
    var answeredOrOutgoing: Boolean = false
    var userMuted: Boolean = false
    var callerRemotePlayoutMuted: Boolean = false

    val isMicEnabled: Boolean
        get() = answeredOrOutgoing && !userMuted

    val isRemotePlayoutMuted: Boolean
        get() = !answeredOrOutgoing || callerRemotePlayoutMuted

    fun reset(answeredOrOutgoing: Boolean, initialMuted: Boolean = false) {
        this.answeredOrOutgoing = answeredOrOutgoing
        this.userMuted = initialMuted
        this.callerRemotePlayoutMuted = false
    }
}
