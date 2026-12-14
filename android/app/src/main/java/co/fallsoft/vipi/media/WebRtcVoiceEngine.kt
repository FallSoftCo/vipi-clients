package co.fallsoft.vipi.media

import android.content.Context
import android.os.SystemClock
import co.fallsoft.vipi.transport.IceServerConfig
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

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
    @Volatile private var healthChannel: DataChannel? = null
    @Volatile private var clipsChannel: DataChannel? = null
    @Volatile private var listener: VoiceCallEngineListener? = null

    private val pendingRemoteIce = ArrayList<IceCandidatePayload>()
    private var remoteDescriptionSet = false
    private var userMuted = false
    private var answeredOrOutgoing = false
    private var preRingPreparedAnswerSdp: String? = null
    private var preRingAnswerInFlight = false
    private var preRingAnswerRequested = false
    @Volatile private var closed = false

    private val statsTracker = InboundAudioStatsTracker()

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
        get() = clipsChannel?.state() == DataChannel.State.OPEN

    override fun startOutgoingCall(
        iceServers: List<IceServerConfig>,
        listener: VoiceCallEngineListener,
    ) {
        executor.execute {
            if (closed) return@execute
            this.listener = listener
            this.answeredOrOutgoing = true
            this.userMuted = false
            this.remoteDescriptionSet = false
            this.preRingPreparedAnswerSdp = null
            this.preRingAnswerInFlight = false
            this.preRingAnswerRequested = false
            this.pendingRemoteIce.clear()
            resetStatsCounters()
            val pc = initPeerConnection(iceServers, preRingMuted = false)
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
    ) {
        executor.execute {
            if (closed) return@execute
            this.listener = listener
            if (!SdpAudioPolicy.hasValidDtlsFingerprint(remoteOfferSdp)) {
                notifyFailure()
                return@execute
            }
            this.answeredOrOutgoing = false
            this.userMuted = false
            this.remoteDescriptionSet = false
            this.preRingPreparedAnswerSdp = null
            this.preRingAnswerInFlight = false
            this.preRingAnswerRequested = false
            this.pendingRemoteIce.clear()
            resetStatsCounters()
            val pc = initPeerConnection(iceServers, preRingMuted = true)
            if (pc == null) {
                notifyFailure()
                return@execute
            }
            pc.setRemoteDescription(
                SimpleWebRtcSdpObserver(
                    onSuccess = {
                        executor.execute {
                            if (closed) return@execute
                            remoteDescriptionSet = true
                            flushPendingRemoteIce(pc)
                            // Pre-Ring ICE warm-up: create & apply local answer immediately while
                            // keeping mic disabled & playout muted so callee ICE/TURN candidates
                            // gather during ringing; transmit answer only on answerIncomingCall().
                            beginPreRingAnswerWarmup(pc)
                        }
                    },
                    onFailure = { runOnEngine { notifyFailure() } },
                ),
                SessionDescription(SessionDescription.Type.OFFER, remoteOfferSdp),
            )
        }
    }

    override fun answerIncomingCall() {
        runOnEngine {
            val pc = peerConnection ?: return@runOnEngine
            answeredOrOutgoing = true
            applyAudioMuteStates()
            val cached = preRingPreparedAnswerSdp
            if (cached != null) {
                preRingPreparedAnswerSdp = null
                listener?.onLocalAnswerReady(cached)
                return@runOnEngine
            }
            if (preRingAnswerInFlight) {
                preRingAnswerRequested = true
                return@runOnEngine
            }
            createAndSetLocalAnswer(pc, isPreRingWarmup = false)
        }
    }

    override fun applyRemoteAnswer(remoteAnswerSdp: String) {
        runOnEngine {
            if (!SdpAudioPolicy.hasValidDtlsFingerprint(remoteAnswerSdp)) return@runOnEngine
            val pc = peerConnection ?: return@runOnEngine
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

    override fun applyRemoteIceRestartOffer(remoteOfferSdp: String) {
        runOnEngine {
            if (!SdpAudioPolicy.hasValidDtlsFingerprint(remoteOfferSdp)) return@runOnEngine
            val pc = peerConnection ?: return@runOnEngine
            preRingPreparedAnswerSdp = null
            preRingAnswerInFlight = false
            preRingAnswerRequested = false
            val applyOffer = {
                pc.setRemoteDescription(
                    SimpleWebRtcSdpObserver(
                        onSuccess = {
                            runOnEngine {
                                remoteDescriptionSet = true
                                flushPendingRemoteIce(pc)
                                createAndSetLocalAnswer(pc, isPreRingWarmup = false)
                            }
                        },
                        onFailure = { runOnEngine { notifyFailure() } },
                    ),
                    SessionDescription(SessionDescription.Type.OFFER, remoteOfferSdp),
                )
            }
            if (pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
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
            userMuted = muted
            applyAudioMuteStates()
        }
    }

    override fun setRemotePlayoutMuted(muted: Boolean) {
        executor.execute {
            if (closed) return@execute
            isRemotePlayoutMuted = muted
            runCatching { audioDeviceModule?.setSpeakerMute(muted) }
        }
    }

    override fun setRedEnabled(enabled: Boolean) {
        executor.execute {
            if (closed || isRedEnabled == enabled) return@execute
            isRedEnabled = enabled
            val pc = peerConnection ?: return@execute
            if (pc.signalingState() == PeerConnection.SignalingState.STABLE && answeredOrOutgoing) {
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

    override fun sendHealthPacket(packet: CallHealthPacket): Boolean {
        val channel = healthChannel ?: return false
        if (channel.state() != DataChannel.State.OPEN) return false
        val encoded = packet.encode()
        return runCatching { channel.send(DataChannel.Buffer(ByteBuffer.wrap(encoded), true)) }
            .getOrDefault(false)
    }

    override fun sendInstantClip(
        clipId: String,
        bytes: ByteArray,
        durationMs: Int,
        mime: String,
    ): Boolean {
        val channel = clipsChannel ?: return false
        if (channel.state() != DataChannel.State.OPEN) return false
        val payload =
            JSONObject()
                .put("clip_id", clipId)
                .put("duration_ms", durationMs)
                .put("mime", mime)
                .put("audio_b64", Base64.getEncoder().encodeToString(bytes))
                .toString()
                .toByteArray(Charsets.UTF_8)
        return runCatching { channel.send(DataChannel.Buffer(ByteBuffer.wrap(payload), false)) }
            .getOrDefault(false)
    }

    override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) {
        executor.execute {
            if (closed) return@execute
            val pc = peerConnection ?: return@execute
            val nowMs = SystemClock.elapsedRealtime()
            pc.getStats { report ->
                var packetsRx = 0L
                var packetsLost = 0L
                var concealedSamples = 0L
                var hasInboundAudio = false
                var rttMs = 40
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

    override fun close() {
        executor.execute {
            if (closed) return@execute
            closed = true
            isMicEnabled = false
            isRemotePlayoutMuted = true
            preRingPreparedAnswerSdp = null
            preRingAnswerInFlight = false
            preRingAnswerRequested = false
            listener = null
            pendingRemoteIce.clear()
            runCatching { healthChannel?.close() }
            runCatching { healthChannel?.dispose() }
            healthChannel = null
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

        val rtcServers = iceServers.map { cfg ->
            PeerConnection.IceServer.builder(cfg.urls)
                .apply {
                    if (!cfg.username.isNullOrBlank()) setUsername(cfg.username)
                    if (!cfg.credential.isNullOrBlank()) setPassword(cfg.credential)
                }
                .createIceServer()
        }
        val rtcConfig =
            PeerConnection.RTCConfiguration(rtcServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy =
                    PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            }
        val pc = pcf.createPeerConnection(rtcConfig, peerObserver()) ?: return null
        peerConnection = pc

        val source = pcf.createAudioSource(audioProcessingConstraints())
        audioSource = source
        val track = pcf.createAudioTrack("vipi-audio-0", source)
        localAudioTrack = track

        // Pre-Ring ICE Warm-Up safety: disable mic & mute remote playout while ringing.
        isMicEnabled = !preRingMuted && !userMuted
        isRemotePlayoutMuted = preRingMuted
        track.setEnabled(isMicEnabled)
        runCatching { adm.setMicrophoneMute(!isMicEnabled) }
        runCatching { adm.setSpeakerMute(isRemotePlayoutMuted) }
        pc.addTrack(track, listOf("vipi-voice-stream"))
        return pc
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
                if (payload.isValid()) listener?.onLocalIceCandidate(payload)
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit

            override fun onAddStream(stream: MediaStream?) = Unit

            override fun onRemoveStream(stream: MediaStream?) = Unit

            override fun onDataChannel(channel: DataChannel?) {
                val dc = channel ?: return
                when (dc.label()) {
                    CallHealthPacket.DATA_CHANNEL_LABEL -> bindHealthChannel(dc)
                    CallHealthPacket.CLIPS_DATA_CHANNEL_LABEL -> bindClipsChannel(dc)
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
        healthChannel = channel
        channel.registerObserver(
            object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit

                override fun onStateChange() = Unit

                override fun onMessage(buffer: DataChannel.Buffer?) {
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
        clipsChannel = channel
        channel.registerObserver(
            object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit

                override fun onStateChange() = Unit

                override fun onMessage(buffer: DataChannel.Buffer?) {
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

    private fun beginPreRingAnswerWarmup(pc: PeerConnection) {
        preRingAnswerInFlight = true
        createAndSetLocalAnswer(pc, isPreRingWarmup = true)
    }

    private fun createAndSetLocalAnswer(pc: PeerConnection, isPreRingWarmup: Boolean) {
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
                                        if (isPreRingWarmup) {
                                            preRingAnswerInFlight = false
                                            if (preRingAnswerRequested || answeredOrOutgoing) {
                                                preRingAnswerRequested = false
                                                preRingPreparedAnswerSdp = null
                                                applyAudioMuteStates()
                                                listener?.onLocalAnswerReady(munged)
                                            } else {
                                                preRingPreparedAnswerSdp = munged
                                                applyAudioMuteStates()
                                            }
                                        } else {
                                            listener?.onLocalAnswerReady(munged)
                                        }
                                    }
                                },
                                onFailure = {
                                    runOnEngine {
                                        if (isPreRingWarmup) preRingAnswerInFlight = false
                                        notifyFailure()
                                    }
                                },
                            ),
                            SessionDescription(desc.type, munged),
                        )
                    }
                },
                onFailure = {
                    runOnEngine {
                        if (isPreRingWarmup) preRingAnswerInFlight = false
                        notifyFailure()
                    }
                },
            ),
            audioOnlyConstraints(iceRestart = false),
        )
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
        val allowMic = answeredOrOutgoing && !userMuted
        isMicEnabled = allowMic
        isRemotePlayoutMuted = !answeredOrOutgoing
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
