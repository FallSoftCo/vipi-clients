package co.fallsoft.vipi.media

import android.content.Context
import android.os.SystemClock
import co.fallsoft.vipi.transport.IceServerConfig
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

/**
 * Exponential moving-average smoother for live WebRTC `media-source` / `inbound-rtp` `audioLevel`
 * values (`0f..1f`), snapping cleanly to `0f` whenever muted or ended.
 */
internal class CallAudioLevelSmoother(
    private val attackAlpha: Float = 0.55f,
    private val releaseAlpha: Float = 0.22f,
) {
    private var current = 0f

    @Synchronized
    fun update(rawLevel: Float, mutedOrInactive: Boolean): Float {
        if (mutedOrInactive) {
            current = 0f
            return 0f
        }
        val target = rawLevel.coerceIn(0f, 1f)
        val alpha = if (target > current) attackAlpha else releaseAlpha
        current += (target - current) * alpha
        if (current < 0.005f) current = 0f
        return current.coerceIn(0f, 1f)
    }

    @Synchronized
    fun reset() {
        current = 0f
    }
}

/**
 * Real Android WebRTC 1:1 DTLS-SRTP voice engine (`io.getstream:stream-webrtc-android`).
 *
 * Enforces Opus In-Band FEC (`useinbandfec=1`, `ptime=20`), dynamic RFC 2198 RED (`audio/red`) when
 * packet loss exceeds 3%, Pre-Ring ICE warm-up with mic strictly disabled while ringing, 24-byte
 * unreliable SCTP `vipi-health` telemetry, and reliable SCTP `vipi-clips` Instant Clips transport.
 */
internal class WebRtcVoiceEngine(context: Context) : VoiceCallMediaEngine {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "vipi-webrtc-engine").apply { isDaemon = true }
    }

    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var healthChannel: DataChannel? = null
    private var clipsChannel: DataChannel? = null
    @Volatile private var healthChannelOpen = false
    @Volatile private var clipsChannelOpen = false
    @Volatile private var listener: VoiceCallEngineListener? = null

    private val pendingRemoteIce = ArrayList<IceCandidatePayload>()
    private val pendingLocalIce = ArrayList<IceCandidatePayload>()
    private var remoteDescriptionSet = false
    private var remoteOfferApplying = false
    private var pendingAnswerAfterOffer = false
    private val muteState = VoiceCallAudioMuteState()
    private var activeForceRelay = false
    @Volatile private var closed = false

    private val statsTracker = InboundAudioStatsTracker()
    private val localLevelSmoother = CallAudioLevelSmoother()
    private val remoteLevelSmoother = CallAudioLevelSmoother()

    @Volatile
    var localAudioLevel: Float = 0f
        private set

    @Volatile
    var remoteAudioLevel: Float = 0f
        private set

    @Volatile
    override var isMicEnabled: Boolean = false
        private set

    @Volatile
    override var isRemotePlayoutMuted: Boolean = true
        private set

    @Volatile
    override var isRedEnabled: Boolean = false
        private set

    override val isClipsChannelOpen: Boolean
        get() = !closed && clipsChannelOpen

    override fun startOutgoingCall(
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
    ) = startOutgoingCall(iceServers, listener, initialMuted = false, forceRelay = false)

    override fun startOutgoingCall(
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
        initialMuted: Boolean,
    ) = startOutgoingCall(iceServers, listener, initialMuted = initialMuted, forceRelay = false)

    override fun startOutgoingCall(
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
        initialMuted: Boolean,
        forceRelay: Boolean,
    ) {
        executor.execute {
            if (closed) return@execute
            this.listener = listener
            this.activeForceRelay = forceRelay
            this.muteState.reset(answeredOrOutgoing = true, initialMuted = initialMuted)
            this.remoteDescriptionSet = false
            this.remoteOfferApplying = false
            this.pendingAnswerAfterOffer = false
            this.pendingRemoteIce.clear()
            this.pendingLocalIce.clear()
            resetStatsCounters()
            val pc = initPeerConnection(iceServers, preRingMuted = false, forceRelay = forceRelay)
            if (pc == null) {
                notifyFailure()
                return@execute
            }
            openLocalDataChannels(pc)
            createOfferAndEmit(pc, iceRestartConstraints = false, emitAsIceRestartSignal = false)
        }
    }

    override fun prepareIncomingOffer(
        remoteOfferSdp: String,
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
    ) = prepareIncomingOffer(remoteOfferSdp, iceServers, listener, forceRelay = false)

    override fun prepareIncomingOffer(
        remoteOfferSdp: String,
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
        forceRelay: Boolean,
    ) {
        executor.execute {
            if (closed) return@execute
            this.listener = listener
            this.activeForceRelay = forceRelay
            if (!SdpAudioPolicy.hasValidDtlsFingerprint(remoteOfferSdp)) {
                notifyFailure()
                return@execute
            }
            this.muteState.reset(answeredOrOutgoing = false)
            this.remoteDescriptionSet = false
            this.remoteOfferApplying = true
            this.pendingAnswerAfterOffer = false
            this.pendingRemoteIce.clear()
            this.pendingLocalIce.clear()
            resetStatsCounters()
            val pc = initPeerConnection(iceServers, preRingMuted = true, forceRelay = forceRelay)
            if (pc == null) {
                remoteOfferApplying = false
                notifyFailure()
                return@execute
            }
            pc.setRemoteDescription(
                SimpleWebRtcSdpObserver(
                    onSuccess = {
                        runOnEngine {
                            remoteOfferApplying = false
                            remoteDescriptionSet = true
                            flushPendingRemoteIce(pc)
                            if (pendingAnswerAfterOffer || muteState.answeredOrOutgoing) {
                                pendingAnswerAfterOffer = false
                                attachLocalAudioTrackIfNeeded(pc)
                                applyAudioMuteStates()
                                createAndSetLocalAnswer(pc)
                            }
                        }
                    },
                    onFailure = {
                        runOnEngine {
                            remoteOfferApplying = false
                            pendingAnswerAfterOffer = false
                            notifyFailure()
                        }
                    },
                ),
                SessionDescription(SessionDescription.Type.OFFER, remoteOfferSdp),
            )
        }
    }

    override fun answerIncomingCall() {
        runOnEngine {
            val pc = peerConnection ?: return@runOnEngine
            muteState.answeredOrOutgoing = true
            if (remoteOfferApplying || !remoteDescriptionSet) {
                pendingAnswerAfterOffer = true
                return@runOnEngine
            }
            attachLocalAudioTrackIfNeeded(pc)
            applyAudioMuteStates()
            createAndSetLocalAnswer(pc)
        }
    }

    override fun applyRemoteAnswer(remoteAnswerSdp: String) {
        runOnEngine {
            if (!SdpAudioPolicy.hasValidDtlsFingerprint(remoteAnswerSdp)) return@runOnEngine
            val pc = peerConnection ?: return@runOnEngine
            if (pc.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                return@runOnEngine
            }
            pc.setRemoteDescription(
                SimpleWebRtcSdpObserver(
                    onSuccess = {
                        runOnEngine {
                            remoteDescriptionSet = true
                            flushPendingRemoteIce(pc)
                        }
                    }
                ),
                SessionDescription(SessionDescription.Type.ANSWER, remoteAnswerSdp),
            )
        }
    }

    override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) {
        runOnEngine {
            if (!SdpAudioPolicy.hasValidDtlsFingerprint(remoteOfferSdp)) return@runOnEngine
            val pc = peerConnection ?: return@runOnEngine
            val applyOffer = {
                remoteOfferApplying = true
                pc.setRemoteDescription(
                    SimpleWebRtcSdpObserver(
                        onSuccess = {
                            runOnEngine {
                                remoteOfferApplying = false
                                remoteDescriptionSet = true
                                flushPendingRemoteIce(pc)
                                if (muteState.answeredOrOutgoing) attachLocalAudioTrackIfNeeded(pc)
                                createAndSetLocalAnswer(pc)
                            }
                        },
                        onFailure = {
                            runOnEngine {
                                remoteOfferApplying = false
                                notifyFailure()
                            }
                        },
                    ),
                    SessionDescription(SessionDescription.Type.OFFER, remoteOfferSdp),
                )
            }
            if (pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                if (!polite) {
                    // RFC 8829 Perfect Negotiation: impolite peer ignores colliding remote
                    // ICE_RESTART offer so its own offer wins without symmetric rollback.
                    return@runOnEngine
                }
                pc.setLocalDescription(
                    SimpleWebRtcSdpObserver(
                        onSuccess = { runOnEngine { applyOffer() } },
                        onFailure = { runOnEngine { notifyFailure() } },
                    ),
                    SessionDescription(SessionDescription.Type.ROLLBACK, ""),
                )
            } else applyOffer()
        }
    }

    override fun addRemoteIceCandidate(candidate: IceCandidatePayload) {
        executor.execute {
            if (closed) return@execute
            val pc = peerConnection
            if (pc == null || !remoteDescriptionSet) {
                if (pendingRemoteIce.size < MAX_BUFFERED_ICE) pendingRemoteIce.add(candidate)
                return@execute
            }
            pc.addIceCandidate(
                IceCandidate(candidate.sdpMid, candidate.sdpMLineIndex, candidate.candidate)
            )
        }
    }

    override fun setMicrophoneMuted(muted: Boolean) {
        executor.execute {
            if (closed) return@execute
            muteState.userMuted = muted
            applyAudioMuteStates()
        }
    }

    override fun setRemotePlayoutMuted(muted: Boolean) {
        executor.execute {
            if (closed) return@execute
            muteState.callerRemotePlayoutMuted = muted
            applyAudioMuteStates()
        }
    }

    override fun setRedEnabled(enabled: Boolean) {
        executor.execute {
            if (closed || isRedEnabled == enabled) return@execute
            isRedEnabled = enabled
            val pc = peerConnection ?: return@execute
            if (
                pc.signalingState() == PeerConnection.SignalingState.STABLE &&
                    muteState.answeredOrOutgoing
            ) {
                // Mid-call RED renegotiation MUST travel as silent ICE_RESTART (never loud OFFER).
                createOfferAndEmit(
                    pc,
                    iceRestartConstraints = false,
                    emitAsIceRestartSignal = true,
                )
            }
        }
    }

    override fun restartIce() {
        executor.execute {
            if (closed) return@execute
            val pc = peerConnection ?: return@execute
            runCatching { pc.restartIce() }
            createOfferAndEmit(pc, iceRestartConstraints = true, emitAsIceRestartSignal = true)
        }
    }

    override fun updateIceServersAndRestartIce(iceServers: List<IceServerConfig>) {
        executor.execute {
            if (closed) return@execute
            val pc = peerConnection ?: return@execute
            runCatching { pc.setConfiguration(buildRtcConfiguration(iceServers, activeForceRelay)) }
            runCatching { pc.restartIce() }
            createOfferAndEmit(pc, iceRestartConstraints = true, emitAsIceRestartSignal = true)
        }
    }

    override fun sendHealthPacket(packet: CallHealthPacket): Boolean {
        if (closed || !healthChannelOpen || executor.isShutdown) return false
        val encoded = packet.encode()
        return runCatching {
                executor.execute {
                    if (closed) return@execute
                    val channel = healthChannel ?: return@execute
                    if (channel.state() != DataChannel.State.OPEN) {
                        healthChannelOpen = false
                        return@execute
                    }
                    runCatching { channel.send(DataChannel.Buffer(ByteBuffer.wrap(encoded), true)) }
                }
                true
            }
            .getOrDefault(false)
    }

    override fun sendInstantClip(
        clipId: String,
        bytes: ByteArray,
        durationMs: Int,
        mime: String,
    ): Boolean {
        if (closed || !clipsChannelOpen || executor.isShutdown) return false
        val payload =
            JSONObject()
                .put("clip_id", clipId)
                .put("duration_ms", durationMs)
                .put("mime", mime)
                .put("audio_b64", Base64.getEncoder().encodeToString(bytes))
                .toString()
                .toByteArray(Charsets.UTF_8)
        return runCatching {
                executor
                    .submit<Boolean> {
                        if (closed) return@submit false
                        val channel = clipsChannel ?: return@submit false
                        if (channel.state() != DataChannel.State.OPEN) {
                            clipsChannelOpen = false
                            return@submit false
                        }
                        runCatching {
                                channel.send(DataChannel.Buffer(ByteBuffer.wrap(payload), false))
                            }
                            .getOrDefault(false)
                    }
                    .get(500, TimeUnit.MILLISECONDS)
            }
            .getOrDefault(false)
    }

    override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) {
        executor.execute {
            if (closed) return@execute
            val pc = peerConnection ?: return@execute
            val nowMs = SystemClock.elapsedRealtime()
            pc.getStats { report ->
                if (closed) return@getStats
                var packetsRx = 0L
                var packetsLost = 0L
                var concealedSamples = 0L
                var hasInboundAudio = false
                var rttMs = 40
                var rawLocalLevel = 0f
                var rawRemoteLevel = 0f
                for (stat in report.statsMap.values) {
                    val m = stat.members
                    if (
                        stat.type == "inbound-rtp" &&
                            (m["kind"] == "audio" || m["mediaType"] == "audio")
                    ) {
                        hasInboundAudio = true
                        packetsRx = (m["packetsReceived"] as? Number)?.toLong() ?: packetsRx
                        packetsLost = (m["packetsLost"] as? Number)?.toLong() ?: packetsLost
                        concealedSamples =
                            (m["concealedSamples"] as? Number)?.toLong() ?: concealedSamples
                        rawRemoteLevel =
                            (m["audioLevel"] as? Number)?.toFloat()?.coerceIn(0f, 1f)
                                ?: rawRemoteLevel
                    } else if (stat.type == "media-source" && m["kind"] == "audio") {
                        rawLocalLevel =
                            (m["audioLevel"] as? Number)?.toFloat()?.coerceIn(0f, 1f)
                                ?: rawLocalLevel
                    } else if (
                        stat.type == "candidate-pair" &&
                            (m["state"] == "succeeded" || m["nominated"] == true)
                    ) {
                        val rttSec = (m["currentRoundTripTime"] as? Number)?.toDouble()
                        if (rttSec != null && rttSec >= 0.0) {
                            rttMs = (rttSec * 1000.0).toInt().coerceIn(0, 60_000)
                        }
                    }
                }
                localAudioLevel =
                    localLevelSmoother.update(
                        rawLevel = rawLocalLevel,
                        mutedOrInactive = closed || !isMicEnabled,
                    )
                remoteAudioLevel =
                    remoteLevelSmoother.update(
                        rawLevel = rawRemoteLevel,
                        mutedOrInactive = closed || isRemotePlayoutMuted,
                    )
                onStats(
                    statsTracker.compute(
                        hasInboundAudio = hasInboundAudio,
                        packetsRx = packetsRx,
                        packetsLost = packetsLost,
                        concealedSamples = concealedSamples,
                        rttMs = rttMs,
                        nowMonoMs = nowMs,
                    )
                )
            }
        }
    }

    internal fun queryCallStats(onReport: (WebRtcCallStatsReport) -> Unit) {
        if (closed || executor.isShutdown) {
            onReport(WebRtcCallStatsReport())
            return
        }
        executor.execute {
            val pc = if (closed) null else peerConnection
            if (pc == null) {
                onReport(WebRtcCallStatsReport())
                return@execute
            }
            pc.getStats { report -> onReport(extractCallStatsReport(report.statsMap)) }
        }
    }

    internal fun readNativeAudioTrackEnabled(): Boolean {
        if (closed || executor.isShutdown) return false
        return runCatching {
                executor
                    .submit<Boolean> { !closed && localAudioTrack?.enabled() == true }
                    .get(1_000, TimeUnit.MILLISECONDS)
            }
            .getOrDefault(false)
    }

    private fun extractCallStatsReport(
        statsMap: Map<String, org.webrtc.RTCStats>
    ): WebRtcCallStatsReport {
        var outPkts = 0L
        var outBytes = 0L
        var inPkts = 0L
        var inBytes = 0L
        var dtlsState = ""
        var selectedPairId: String? = null
        val pairs = ArrayList<org.webrtc.RTCStats>()
        for (stat in statsMap.values) {
            val m = stat.members
            val isAudio = m["kind"] == "audio" || m["mediaType"] == "audio"
            when {
                stat.type == "outbound-rtp" && isAudio -> {
                    outPkts = (m["packetsSent"] as? Number)?.toLong() ?: outPkts
                    outBytes = (m["bytesSent"] as? Number)?.toLong() ?: outBytes
                }
                stat.type == "inbound-rtp" && isAudio -> {
                    inPkts = (m["packetsReceived"] as? Number)?.toLong() ?: inPkts
                    inBytes = (m["bytesReceived"] as? Number)?.toLong() ?: inBytes
                }
                stat.type == "transport" -> {
                    val ds = m["dtlsState"] as? String ?: ""
                    if (ds == "connected" || dtlsState.isEmpty()) dtlsState = ds
                    val sp = m["selectedCandidatePairId"] as? String
                    if (!sp.isNullOrBlank()) selectedPairId = sp
                }
                stat.type == "candidate-pair" -> pairs.add(stat)
            }
        }
        val activePair =
            selectedPairId?.let { statsMap[it] }
                ?: pairs.firstOrNull {
                    it.members["nominated"] == true && it.members["state"] == "succeeded"
                }
                ?: pairs.firstOrNull { it.members["state"] == "succeeded" }
        val pairMembers = activePair?.members.orEmpty()
        val rttMs =
            (pairMembers["currentRoundTripTime"] as? Number)
                ?.toDouble()
                ?.takeIf { it >= 0.0 }
                ?.times(1000.0)
        val localType = resolveCandidateType(statsMap, pairMembers["localCandidateId"] as? String)
        val remoteType = resolveCandidateType(statsMap, pairMembers["remoteCandidateId"] as? String)
        return WebRtcCallStatsReport(
            outboundAudioPacketsSent = outPkts,
            outboundAudioBytesSent = outBytes,
            inboundAudioPacketsReceived = inPkts,
            inboundAudioBytesReceived = inBytes,
            candidatePairState = pairMembers["state"] as? String ?: "",
            currentRoundTripTimeMs = rttMs,
            localCandidateType = localType,
            remoteCandidateType = remoteType,
            dtlsState = dtlsState,
        )
    }

    private fun resolveCandidateType(
        statsMap: Map<String, org.webrtc.RTCStats>,
        candidateId: String?,
    ): String =
        candidateId?.let { statsMap[it]?.members?.get("candidateType") as? String }.orEmpty()

    override fun close() {
        executor.execute {
            if (closed) return@execute
            closed = true
            healthChannelOpen = false
            clipsChannelOpen = false
            muteState.reset(answeredOrOutgoing = false)
            isMicEnabled = false
            isRemotePlayoutMuted = true
            localAudioLevel = 0f
            remoteAudioLevel = 0f
            localLevelSmoother.reset()
            remoteLevelSmoother.reset()
            remoteOfferApplying = false
            pendingAnswerAfterOffer = false
            listener = null
            pendingRemoteIce.clear()
            pendingLocalIce.clear()
            runCatching { healthChannel?.unregisterObserver() }
            runCatching { healthChannel?.close() }
            runCatching { healthChannel?.dispose() }
            healthChannel = null
            runCatching { clipsChannel?.unregisterObserver() }
            runCatching { clipsChannel?.close() }
            runCatching { clipsChannel?.dispose() }
            clipsChannel = null
            runCatching { localAudioTrack?.setEnabled(false) }
            runCatching { localAudioTrack?.dispose() }
            localAudioTrack = null
            runCatching { audioSource?.dispose() }
            audioSource = null
            runCatching { peerConnection?.close() }
            runCatching { peerConnection?.dispose() }
            peerConnection = null
            runCatching { factory?.dispose() }
            factory = null
            runCatching { audioDeviceModule?.release() }
            audioDeviceModule = null
        }
        executor.shutdown()
    }

    private fun initPeerConnection(
        iceServers: List<IceServerConfig>,
        preRingMuted: Boolean,
        forceRelay: Boolean = false,
    ): PeerConnection? {
        ensureWebRtcInitialized(appContext)
        val adm =
            JavaAudioDeviceModule.builder(appContext)
                .setUseHardwareAcousticEchoCanceler(true)
                .setUseHardwareNoiseSuppressor(true)
                .setSamplesReadyCallback { samples ->
                    listener?.onPreEncoderPcm(
                        samples.data,
                        samples.sampleRate,
                        samples.channelCount,
                    )
                }
                .createAudioDeviceModule()
        audioDeviceModule = adm
        val pcf =
            PeerConnectionFactory.builder().setAudioDeviceModule(adm).createPeerConnectionFactory()
        factory = pcf

        val pc =
            pcf.createPeerConnection(buildRtcConfiguration(iceServers, forceRelay), peerObserver())
        if (pc == null) {
            runCatching { pcf.dispose() }
            factory = null
            runCatching { adm.release() }
            audioDeviceModule = null
            return null
        }
        peerConnection = pc

        // Pre-Ring safety: defer AudioRecord / local mic track attachment on incoming calls until
        // answerIncomingCall() (after RECORD_AUDIO permission is confirmed), avoiding Android 12+
        // premature mic indicator and dead first-call audio capture.
        isMicEnabled = !preRingMuted && muteState.isMicEnabled
        isRemotePlayoutMuted = preRingMuted || muteState.isRemotePlayoutMuted
        runCatching { adm.setMicrophoneMute(!isMicEnabled) }
        runCatching { adm.setSpeakerMute(isRemotePlayoutMuted) }
        if (!preRingMuted) {
            attachLocalAudioTrackIfNeeded(pc)
        }
        return pc
    }

    private fun buildRtcConfiguration(
        iceServers: List<IceServerConfig>,
        forceRelay: Boolean = false,
    ): PeerConnection.RTCConfiguration {
        val rtcServers = iceServers.map { cfg ->
            PeerConnection.IceServer.builder(cfg.urls)
                .apply {
                    if (!cfg.username.isNullOrBlank()) setUsername(cfg.username)
                    if (!cfg.credential.isNullOrBlank()) setPassword(cfg.credential)
                }
                .createIceServer()
        }
        return PeerConnection.RTCConfiguration(rtcServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            iceTransportsType =
                if (forceRelay) PeerConnection.IceTransportsType.RELAY
                else PeerConnection.IceTransportsType.ALL
        }
    }

    private fun attachLocalAudioTrackIfNeeded(pc: PeerConnection) {
        if (localAudioTrack != null) return
        val pcf = factory ?: return
        val source = pcf.createAudioSource(audioProcessingConstraints())
        audioSource = source
        val track = pcf.createAudioTrack("vipi-audio-0", source)
        localAudioTrack = track
        track.setEnabled(muteState.isMicEnabled)
        val audioTransceiver =
            pc.transceivers.firstOrNull {
                it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO
            }
        if (audioTransceiver != null) {
            audioTransceiver.sender.setTrack(track, false)
            audioTransceiver.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
        } else {
            pc.addTrack(track, listOf("vipi-voice-stream"))
        }
    }

    private fun peerObserver(): PeerConnection.Observer =
        object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED ->
                        listener?.onConnectionStateChanged(
                            connected = true,
                            disconnected = false,
                            failed = false,
                        )
                    PeerConnection.IceConnectionState.DISCONNECTED ->
                        listener?.onConnectionStateChanged(
                            connected = false,
                            disconnected = true,
                            failed = false,
                        )
                    PeerConnection.IceConnectionState.FAILED ->
                        listener?.onConnectionStateChanged(
                            connected = false,
                            disconnected = false,
                            failed = true,
                        )
                    else -> Unit
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit

            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit

            override fun onIceCandidate(candidate: IceCandidate?) {
                val c = candidate ?: return
                val payload = IceCandidatePayload(c.sdpMid ?: "0", c.sdpMLineIndex, c.sdp)
                if (!payload.isValid()) return
                runOnEngine {
                    if (muteState.answeredOrOutgoing) {
                        listener?.onLocalIceCandidate(payload)
                    } else if (pendingLocalIce.size < MAX_BUFFERED_ICE) {
                        pendingLocalIce.add(payload)
                    }
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit

            override fun onAddStream(stream: MediaStream?) = Unit

            override fun onRemoveStream(stream: MediaStream?) = Unit

            override fun onDataChannel(channel: DataChannel?) {
                val dc = channel ?: return
                runOnEngine {
                    when (dc.label()) {
                        CallHealthPacket.DATA_CHANNEL_LABEL -> bindHealthChannel(dc)
                        CallHealthPacket.CLIPS_DATA_CHANNEL_LABEL -> bindClipsChannel(dc)
                    }
                }
            }

            override fun onRenegotiationNeeded() = Unit
        }

    private fun openLocalDataChannels(pc: PeerConnection) {
        val healthInit =
            DataChannel.Init().apply {
                ordered = false
                maxRetransmits = 0
            }
        pc.createDataChannel(CallHealthPacket.DATA_CHANNEL_LABEL, healthInit)
            ?.let(::bindHealthChannel)
        val clipsInit = DataChannel.Init().apply { ordered = true }
        pc.createDataChannel(CallHealthPacket.CLIPS_DATA_CHANNEL_LABEL, clipsInit)
            ?.let(::bindClipsChannel)
    }

    private fun bindHealthChannel(channel: DataChannel) {
        healthChannel?.let { previous ->
            if (previous !== channel) {
                runCatching { previous.unregisterObserver() }
                runCatching { previous.close() }
                runCatching { previous.dispose() }
            }
        }
        healthChannel = channel
        healthChannelOpen = !closed && channel.state() == DataChannel.State.OPEN
        channel.registerObserver(
            object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit

                override fun onStateChange() {
                    healthChannelOpen = !closed && channel.state() == DataChannel.State.OPEN
                }

                override fun onMessage(buffer: DataChannel.Buffer?) {
                    if (closed) return
                    val buf = buffer?.data ?: return
                    val bytes = ByteArray(buf.remaining())
                    buf.get(bytes)
                    CallHealthPacket.decode(bytes)?.let { pkt ->
                        statsTracker.notePacketReceived(SystemClock.elapsedRealtime())
                        listener?.onRemoteHealthPacket(pkt)
                    }
                }
            }
        )
    }

    private fun bindClipsChannel(channel: DataChannel) {
        clipsChannel?.let { previous ->
            if (previous !== channel) {
                runCatching { previous.unregisterObserver() }
                runCatching { previous.close() }
                runCatching { previous.dispose() }
            }
        }
        clipsChannel = channel
        clipsChannelOpen = !closed && channel.state() == DataChannel.State.OPEN
        channel.registerObserver(
            object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit

                override fun onStateChange() {
                    clipsChannelOpen = !closed && channel.state() == DataChannel.State.OPEN
                }

                override fun onMessage(buffer: DataChannel.Buffer?) {
                    if (closed) return
                    val buf = buffer?.data ?: return
                    if (buf.remaining() > MAX_CLIPS_DC_BYTES) return
                    val bytes = ByteArray(buf.remaining())
                    buf.get(bytes)
                    runCatching {
                        val json = JSONObject(bytes.toString(Charsets.UTF_8))
                        val clipId = json.getString("clip_id")
                        val durationMs = json.getInt("duration_ms").coerceIn(250, 60_000)
                        val mime = json.optString("mime", "audio/mp4")
                        val rawAudio = Base64.getDecoder().decode(json.getString("audio_b64"))
                        if (
                            rawAudio.isNotEmpty() &&
                                rawAudio.size <= InstantClipRecorderPlayer.MAX_CLIP_BYTES
                        ) {
                            listener?.onRemoteInstantClip(clipId, rawAudio, durationMs, mime)
                        }
                    }
                }
            }
        )
    }

    private fun createAndSetLocalAnswer(pc: PeerConnection) {
        if (closed) return
        pc.createAnswer(
            SimpleWebRtcSdpObserver(
                onCreateSuccess = { desc ->
                    runOnEngine {
                        val munged = SdpAudioPolicy.applyAudioPolicy(desc.description, isRedEnabled)
                        pc.setLocalDescription(
                            SimpleWebRtcSdpObserver(
                                onSuccess = {
                                    runOnEngine {
                                        applyAudioMuteStates()
                                        listener?.onLocalAnswerReady(munged)
                                        flushPendingLocalIce()
                                    }
                                },
                                onFailure = { runOnEngine { notifyFailure() } },
                            ),
                            SessionDescription(desc.type, munged),
                        )
                    }
                },
                onFailure = { runOnEngine { notifyFailure() } },
            ),
            audioOnlyConstraints(iceRestart = false),
        )
    }

    private fun flushPendingLocalIce() {
        if (!muteState.answeredOrOutgoing || pendingLocalIce.isEmpty()) return
        val queued = pendingLocalIce.toList()
        pendingLocalIce.clear()
        for (cand in queued) {
            listener?.onLocalIceCandidate(cand)
        }
    }

    private fun createOfferAndEmit(
        pc: PeerConnection,
        iceRestartConstraints: Boolean,
        emitAsIceRestartSignal: Boolean,
    ) {
        if (closed) return
        pc.createOffer(
            SimpleWebRtcSdpObserver(
                onCreateSuccess = { desc ->
                    runOnEngine {
                        val munged = SdpAudioPolicy.applyAudioPolicy(desc.description, isRedEnabled)
                        pc.setLocalDescription(
                            SimpleWebRtcSdpObserver(
                                onSuccess = {
                                    runOnEngine {
                                        listener?.onLocalOfferReady(munged, emitAsIceRestartSignal)
                                    }
                                },
                                onFailure = { runOnEngine { notifyFailure() } },
                            ),
                            SessionDescription(desc.type, munged),
                        )
                    }
                },
                onFailure = { runOnEngine { notifyFailure() } },
            ),
            audioOnlyConstraints(iceRestart = iceRestartConstraints),
        )
    }

    private fun runOnEngine(block: () -> Unit) {
        if (closed || executor.isShutdown) return
        runCatching { executor.execute { if (!closed) block() } }
    }

    private fun notifyFailure() {
        listener?.onConnectionStateChanged(connected = false, disconnected = false, failed = true)
    }

    private fun applyAudioMuteStates() {
        val allowMic = muteState.isMicEnabled
        isMicEnabled = allowMic
        isRemotePlayoutMuted = muteState.isRemotePlayoutMuted
        if (!allowMic) {
            localLevelSmoother.reset()
            localAudioLevel = 0f
        }
        if (isRemotePlayoutMuted) {
            remoteLevelSmoother.reset()
            remoteAudioLevel = 0f
        }
        runCatching { localAudioTrack?.setEnabled(allowMic) }
        runCatching { audioDeviceModule?.setMicrophoneMute(!allowMic) }
        runCatching { audioDeviceModule?.setSpeakerMute(isRemotePlayoutMuted) }
    }

    private fun flushPendingRemoteIce(pc: PeerConnection) {
        for (cand in pendingRemoteIce) {
            pc.addIceCandidate(IceCandidate(cand.sdpMid, cand.sdpMLineIndex, cand.candidate))
        }
        pendingRemoteIce.clear()
    }

    private fun resetStatsCounters() {
        statsTracker.reset(SystemClock.elapsedRealtime())
        localLevelSmoother.reset()
        remoteLevelSmoother.reset()
        localAudioLevel = 0f
        remoteAudioLevel = 0f
    }

    private fun audioOnlyConstraints(iceRestart: Boolean): MediaConstraints =
        MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
            if (iceRestart) mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
        }

    private fun audioProcessingConstraints(): MediaConstraints =
        MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }

    companion object {
        private val initialized = AtomicBoolean(false)
        private const val MAX_BUFFERED_ICE = 64
        private const val MAX_CLIPS_DC_BYTES = 60_000

        private fun ensureWebRtcInitialized(context: Context) {
            if (initialized.compareAndSet(false, true)) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context)
                        .setEnableInternalTracer(false)
                        .createInitializationOptions()
                )
            }
        }
    }
}
