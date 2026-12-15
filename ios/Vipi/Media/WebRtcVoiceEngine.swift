import AVFoundation
import Foundation
import VipiCore
import WebRTC

private enum WebRtcSSLBootstrap {
    static let initializeOnce: Void = {
        RTCInitializeSSL()
    }()
}

/// Real DTLS-SRTP WebRTC 1:1 Opus voice engine backed by `stasel/WebRTC`.
///
/// Features:
/// - **Pre-Ring ICE Warm-Up:** Incoming `offer` immediately creates `RTCPeerConnection` and
///   begins ICE/TURN candidate gathering while keeping `localAudioTrack.isEnabled = false`
///   and `RTCAudioSession.isAudioEnabled = false` until Answer.
/// - **Adaptive Opus FEC + Dynamic RFC 2198 RED:** Munges SDP via `SdpAudioPolicy`.
/// - **Dual SCTP DataChannels:**
///   - `"vipi-health"` (`ordered = false, maxRetransmits = 0`) for 24-byte 500ms heartbeats.
///   - `"vipi-clips"` (`ordered = true`) for Instant Clips spotty-zone fallback.
@MainActor final class WebRtcVoiceEngine: NSObject, VoiceCallMediaEngine {
    static let healthChannelLabel = "vipi-health"
    static let clipsChannelLabel = "vipi-clips"

    private(set) var isLocalAudioEnabled = false
    private(set) var isRemotePlayoutEnabled = false
    private(set) var isPreRingWarm = false
    private(set) var isHealthChannelOpen = false
    private(set) var isClipsChannelOpen = false
    private(set) var currentLocalSdpFingerprint: String?
    private(set) var currentRemoteSdpFingerprint: String?
    var hasLocalOfferPending: Bool { peerConnection?.signalingState == .haveLocalOffer }
    var signalingStateAllowsRemoteAnswer: Bool { peerConnection?.signalingState == .haveLocalOffer }

    var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
    var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
    var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
    var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
    var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?

    private final class ResourceBox: @unchecked Sendable {
        var peerConnection: RTCPeerConnection?
        var localAudioTrack: RTCAudioTrack?
        var healthChannel: RTCDataChannel?
        var clipsChannel: RTCDataChannel?
        var statsTask: Task<Void, Never>?
        var audioSessionConfigured = false

        func teardown() {
            statsTask?.cancel()
            statsTask = nil
            healthChannel?.delegate = nil
            healthChannel?.close()
            healthChannel = nil
            clipsChannel?.delegate = nil
            clipsChannel?.close()
            clipsChannel = nil
            localAudioTrack?.isEnabled = false
            localAudioTrack = nil
            peerConnection?.delegate = nil
            peerConnection?.close()
            peerConnection = nil
        }

        deinit { teardown() }
    }

    private var _factory: RTCPeerConnectionFactory?
    private let resources = ResourceBox()
    private var peerConnection: RTCPeerConnection? {
        get { resources.peerConnection }
        set { resources.peerConnection = newValue }
    }
    private var localAudioTrack: RTCAudioTrack? {
        get { resources.localAudioTrack }
        set { resources.localAudioTrack = newValue }
    }
    private var healthChannel: RTCDataChannel? {
        get { resources.healthChannel }
        set { resources.healthChannel = newValue }
    }
    private var clipsChannel: RTCDataChannel? {
        get { resources.clipsChannel }
        set { resources.clipsChannel = newValue }
    }
    private var statsTask: Task<Void, Never>? {
        get { resources.statsTask }
        set { resources.statsTask = newValue }
    }
    private var cachedPacketLossPercent: Double = 0.0
    private var cachedSpottyTier1 = false

    private var prevPacketsReceived: UInt64 = 0
    private var prevPacketsLost: Int64 = 0
    private var prevConcealedSamples: UInt64 = 0
    private var prevLocalAudioEnergy: Double = 0
    private var prevLocalSamplesDuration: Double = 0
    private var hasPrevStats = false
    private var hasPrevLocalAudioSourceStats = false

    override init() {
        super.init()
    }

    deinit {
        resources.teardown()
    }

    /// Lazily initializes WebRTC SSL and an audio-only `RTCPeerConnectionFactory` on first call
    /// so cold launch pays zero WebRTC thread/memory overhead and omits unused video factories.
    private func ensureFactory() -> RTCPeerConnectionFactory {
        if let existing = _factory { return existing }
        _ = WebRtcSSLBootstrap.initializeOnce
        let created = RTCPeerConnectionFactory(encoderFactory: nil, decoderFactory: nil)
        _factory = created
        if !resources.audioSessionConfigured {
            resources.audioSessionConfigured = true
            configureRTCAudioSession { rtcAudio in
                rtcAudio.useManualAudio = true
                rtcAudio.isAudioEnabled = false
            }
        }
        return created
    }

    private func configureRTCAudioSession(_ body: (RTCAudioSession) -> Void) {
        let rtcAudio = RTCAudioSession.sharedInstance()
        rtcAudio.lockForConfiguration()
        defer { rtcAudio.unlockForConfiguration() }
        body(rtcAudio)
    }

    func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
        close()
        isPreRingWarm = false
        let pc = try makePeerConnection(iceServers: iceServers, forceRelay: forceRelay, enableMicInitially: true)
        createDataChannels(on: pc)
        setRemotePlayoutEnabled(true)

        let rawOffer = try await createSdpOffer(on: pc, iceRestart: false)
        let munged = SdpAudioPolicy.configureAudioSdp(
            rawOffer.sdp,
            packetLossPercent: cachedPacketLossPercent,
            spottyTier1: cachedSpottyTier1
        )
        try await setLocalSdp(on: pc, type: .offer, sdp: munged)
        currentLocalSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: munged)
        startStatsPolling()
        return munged
    }

    /// Pre-Ring ICE Warm-Up: starts ICE/TURN gathering and provisional remote offer processing
    /// while strictly keeping mic capture OFF and playout muted until `acceptIncomingAndCreateAnswer()`.
    func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
        close()
        isPreRingWarm = true
        let pc = try makePeerConnection(iceServers: iceServers, forceRelay: forceRelay, enableMicInitially: false)
        setRemotePlayoutEnabled(false)
        currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        try await setRemoteSdp(on: pc, type: .offer, sdp: sdp)
    }

    func acceptIncomingAndCreateAnswer() async throws -> String {
        guard let pc = peerConnection else {
            throw ServiceFailure(status: 0, code: "call_not_prepared")
        }
        isPreRingWarm = false
        setLocalAudioEnabled(true)
        setRemotePlayoutEnabled(true)

        let rawAnswer = try await createSdpAnswer(on: pc)
        let munged = SdpAudioPolicy.configureAudioSdp(
            rawAnswer.sdp,
            packetLossPercent: cachedPacketLossPercent,
            spottyTier1: cachedSpottyTier1
        )
        try await setLocalSdp(on: pc, type: .answer, sdp: munged)
        currentLocalSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: munged)
        startStatsPolling()
        return munged
    }

    func applyRemoteAnswer(sdp: String) async throws {
        guard let pc = peerConnection else {
            throw ServiceFailure(status: 0, code: "call_not_prepared")
        }
        guard pc.signalingState == .haveLocalOffer else { return }
        currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        try await setRemoteSdp(on: pc, type: .answer, sdp: sdp)
    }

    func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
        guard let answer = try await applyRemoteOfferAndCreateAnswer(sdp: sdp, polite: true) else {
            throw ServiceFailure(status: 0, code: "sdp_answer_failed")
        }
        return answer
    }

    func applyRemoteOfferAndCreateAnswer(sdp: String, polite: Bool) async throws -> String? {
        guard let pc = peerConnection else {
            throw ServiceFailure(status: 0, code: "call_not_prepared")
        }
        if pc.signalingState == .haveLocalOffer {
            guard polite else { return nil }
            try await setLocalSdp(on: pc, type: .rollback, sdp: "")
        }
        currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        try await setRemoteSdp(on: pc, type: .offer, sdp: sdp)
        let rawAnswer = try await createSdpAnswer(on: pc)
        let munged = SdpAudioPolicy.configureAudioSdp(
            rawAnswer.sdp,
            packetLossPercent: cachedPacketLossPercent,
            spottyTier1: cachedSpottyTier1
        )
        try await setLocalSdp(on: pc, type: .answer, sdp: munged)
        currentLocalSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: munged)
        return munged
    }

    func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
        guard let pc = peerConnection else {
            throw ServiceFailure(status: 0, code: "call_not_prepared")
        }
        cachedPacketLossPercent = packetLossPercent
        cachedSpottyTier1 = spottyTier1
        let rawOffer = try await createSdpOffer(on: pc, iceRestart: true)
        let munged = SdpAudioPolicy.configureAudioSdp(
            rawOffer.sdp,
            packetLossPercent: packetLossPercent,
            spottyTier1: spottyTier1
        )
        try await setLocalSdp(on: pc, type: .offer, sdp: munged)
        currentLocalSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: munged)
        return munged
    }

    func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async {
        guard let pc = peerConnection else { return }
        let rtcCandidate = RTCIceCandidate(
            sdp: candidate.candidate,
            sdpMLineIndex: candidate.sdpMLineIndex,
            sdpMid: candidate.sdpMid
        )
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            pc.add(rtcCandidate) { _ in
                continuation.resume()
            }
        }
    }

    func setLocalAudioEnabled(_ enabled: Bool) {
        isLocalAudioEnabled = enabled
        localAudioTrack?.isEnabled = enabled
    }

    func setRemotePlayoutEnabled(_ enabled: Bool) {
        isRemotePlayoutEnabled = enabled
        configureRTCAudioSession { rtcAudio in
            rtcAudio.isAudioEnabled = enabled
        }
    }

    func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) {
        cachedPacketLossPercent = enableRed ? max(cachedPacketLossPercent, 5.0) : 0.0
        cachedSpottyTier1 = spottyTier1
        guard let pc = peerConnection else { return }
        let targetBps = spottyTier1 ? SdpAudioPolicy.resilientOpusBitrateBps : SdpAudioPolicy.normalOpusBitrateBps
        for sender in pc.senders where sender.track?.kind == kRTCMediaStreamTrackKindAudio {
            let params = sender.parameters
            for encoding in params.encodings {
                encoding.maxBitrateBps = NSNumber(
                    value: enableRed ? max(targetBps, SdpAudioPolicy.redOpusBitrateBps) : targetBps)
            }
            sender.parameters = params
        }
    }

    func sendHealthPacket(_ packet: VipiHealthPacket) {
        guard let channel = healthChannel, channel.readyState == .open else { return }
        let buffer = RTCDataBuffer(data: packet.encode(), isBinary: true)
        _ = channel.sendData(buffer)
    }

    @discardableResult
    func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
        guard let channel = clipsChannel, channel.readyState == .open,
            let encoded = try? JSONEncoder().encode(packet)
        else { return false }
        let buffer = RTCDataBuffer(data: encoded, isBinary: true)
        return channel.sendData(buffer)
    }

    func audioSessionDidActivate(_ session: AVAudioSession) {
        configureRTCAudioSession { rtcAudio in
            rtcAudio.audioSessionDidActivate(session)
            rtcAudio.isAudioEnabled = isRemotePlayoutEnabled
        }
    }

    func audioSessionDidDeactivate(_ session: AVAudioSession) {
        configureRTCAudioSession { rtcAudio in
            rtcAudio.audioSessionDidDeactivate(session)
            rtcAudio.isAudioEnabled = false
        }
    }

    func close() {
        resources.teardown()
        isLocalAudioEnabled = false
        isRemotePlayoutEnabled = false
        isPreRingWarm = false
        isHealthChannelOpen = false
        isClipsChannelOpen = false
        currentLocalSdpFingerprint = nil
        currentRemoteSdpFingerprint = nil
        hasPrevStats = false
        hasPrevLocalAudioSourceStats = false
        prevPacketsReceived = 0
        prevPacketsLost = 0
        prevConcealedSamples = 0
        prevLocalAudioEnergy = 0
        prevLocalSamplesDuration = 0
        if resources.audioSessionConfigured {
            configureRTCAudioSession { rtcAudio in
                rtcAudio.isAudioEnabled = false
            }
        }
    }

    // MARK: - PeerConnection Setup & Async Bridges

    private func makePeerConnection(
        iceServers: [TurnIceServer],
        forceRelay: Bool,
        enableMicInitially: Bool
    ) throws -> RTCPeerConnection {
        let factory = ensureFactory()
        let config = RTCConfiguration()
        config.sdpSemantics = .unifiedPlan
        config.continualGatheringPolicy = .gatherContinually
        config.bundlePolicy = .maxBundle
        config.rtcpMuxPolicy = .require
        config.iceTransportPolicy = forceRelay ? .relay : .all
        config.iceServers = iceServers.map { server in
            if let user = server.username, let cred = server.credential {
                return RTCIceServer(urlStrings: server.urls, username: user, credential: cred)
            }
            return RTCIceServer(urlStrings: server.urls)
        }

        let constraints = RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil)
        guard let pc = factory.peerConnection(with: config, constraints: constraints, delegate: self) else {
            throw ServiceFailure(status: 0, code: "webrtc_init_failed")
        }

        let audioConstraints = RTCMediaConstraints(
            mandatoryConstraints: [
                "googEchoCancellation": "true",
                "googAutoGainControl": "true",
                "googNoiseSuppression": "true",
                "googHighpassFilter": "true"
            ],
            optionalConstraints: nil
        )
        let source = factory.audioSource(with: audioConstraints)
        let track = factory.audioTrack(with: source, trackId: "vipi-audio-0")
        track.isEnabled = enableMicInitially
        pc.add(track, streamIds: ["vipi-stream"])

        peerConnection = pc
        localAudioTrack = track
        isLocalAudioEnabled = enableMicInitially
        return pc
    }

    private func createDataChannels(on pc: RTCPeerConnection) {
        let healthConfig = RTCDataChannelConfiguration()
        healthConfig.isOrdered = false
        healthConfig.maxRetransmits = 0
        if let channel = pc.dataChannel(forLabel: Self.healthChannelLabel, configuration: healthConfig) {
            channel.delegate = self
            healthChannel = channel
        }

        let clipsConfig = RTCDataChannelConfiguration()
        clipsConfig.isOrdered = true
        if let channel = pc.dataChannel(forLabel: Self.clipsChannelLabel, configuration: clipsConfig) {
            channel.delegate = self
            clipsChannel = channel
        }
    }

    private func createSdpOffer(on pc: RTCPeerConnection, iceRestart: Bool) async throws -> RTCSessionDescription {
        var mandatory: [String: String] = [
            "OfferToReceiveAudio": "true",
            "OfferToReceiveVideo": "false"
        ]
        if iceRestart {
            mandatory["IceRestart"] = "true"
        }
        let constraints = RTCMediaConstraints(mandatoryConstraints: mandatory, optionalConstraints: nil)
        let sdpString: String = try await withCheckedThrowingContinuation { continuation in
            pc.offer(for: constraints) { desc, error in
                if let error {
                    continuation.resume(throwing: error)
                } else if let sdp = desc?.sdp {
                    continuation.resume(returning: sdp)
                } else {
                    continuation.resume(throwing: ServiceFailure(status: 0, code: "sdp_offer_failed"))
                }
            }
        }
        return RTCSessionDescription(type: .offer, sdp: sdpString)
    }

    private func createSdpAnswer(on pc: RTCPeerConnection) async throws -> RTCSessionDescription {
        let constraints = RTCMediaConstraints(
            mandatoryConstraints: [
                "OfferToReceiveAudio": "true",
                "OfferToReceiveVideo": "false"
            ],
            optionalConstraints: nil
        )
        let sdpString: String = try await withCheckedThrowingContinuation { continuation in
            pc.answer(for: constraints) { desc, error in
                if let error {
                    continuation.resume(throwing: error)
                } else if let sdp = desc?.sdp {
                    continuation.resume(returning: sdp)
                } else {
                    continuation.resume(throwing: ServiceFailure(status: 0, code: "sdp_answer_failed"))
                }
            }
        }
        return RTCSessionDescription(type: .answer, sdp: sdpString)
    }

    private func setLocalSdp(on pc: RTCPeerConnection, type: RTCSdpType, sdp: String) async throws {
        let desc = RTCSessionDescription(type: type, sdp: sdp)
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            pc.setLocalDescription(desc) { error in
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume()
                }
            }
        }
    }

    private func setRemoteSdp(on pc: RTCPeerConnection, type: RTCSdpType, sdp: String) async throws {
        let desc = RTCSessionDescription(type: type, sdp: sdp)
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            pc.setRemoteDescription(desc) { error in
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume()
                }
            }
        }
    }

    // MARK: - 500ms WebRTC Statistics Polling

    private func startStatsPolling() {
        statsTask?.cancel()
        statsTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(500))
                guard !Task.isCancelled, let self, let pc = self.peerConnection else { break }
                let raw = await self.readRawStats(from: pc)
                guard !Task.isCancelled else { break }
                self.emitStatsDelta(raw)
            }
        }
    }

    private struct RawStatsCounters: Sendable {
        let packetsReceived: UInt64
        let packetsLost: Int64
        let concealedSamples: UInt64
        let rttMs: UInt16
        let localAudioLevel: Double?
        let totalAudioEnergy: Double?
        let totalSamplesDuration: Double?
        let hasLocalAudioSource: Bool
    }

    private func readRawStats(from pc: RTCPeerConnection) async -> RawStatsCounters {
        await withCheckedContinuation { continuation in
            pc.statistics { report in
                var pktsRx: UInt64 = 0
                var pktsLost: Int64 = 0
                var concealed: UInt64 = 0
                var rttMs: UInt16 = 0
                var localAudioLevel: Double?
                var totalAudioEnergy: Double?
                var totalSamplesDuration: Double?
                var hasLocalAudioSource = false
                for (_, stat) in report.statistics {
                    if stat.type == "inbound-rtp",
                        (stat.values["kind"] as? String) == "audio" || (stat.values["mediaType"] as? String) == "audio"
                    {
                        if let rx = stat.values["packetsReceived"] as? NSNumber {
                            pktsRx = rx.uint64Value
                        }
                        if let lost = stat.values["packetsLost"] as? NSNumber {
                            pktsLost = lost.int64Value
                        }
                        if let conc = stat.values["concealedSamples"] as? NSNumber {
                            concealed = conc.uint64Value
                        }
                    } else if stat.type == "media-source",
                        (stat.values["kind"] as? String) == "audio" || (stat.values["mediaType"] as? String) == "audio"
                    {
                        hasLocalAudioSource = true
                        if let level = stat.values["audioLevel"] as? NSNumber {
                            localAudioLevel = level.doubleValue
                        }
                        if let energy = stat.values["totalAudioEnergy"] as? NSNumber {
                            totalAudioEnergy = energy.doubleValue
                        }
                        if let duration = stat.values["totalSamplesDuration"] as? NSNumber {
                            totalSamplesDuration = duration.doubleValue
                        }
                    } else if stat.type == "candidate-pair",
                        (stat.values["state"] as? String) == "succeeded",
                        let rttSec = stat.values["currentRoundTripTime"] as? NSNumber
                    {
                        let ms = max(0.0, min(Double(UInt16.max), rttSec.doubleValue * 1_000.0))
                        rttMs = UInt16(ms.rounded())
                    }
                }
                continuation.resume(
                    returning: RawStatsCounters(
                        packetsReceived: pktsRx,
                        packetsLost: pktsLost,
                        concealedSamples: concealed,
                        rttMs: rttMs,
                        localAudioLevel: localAudioLevel,
                        totalAudioEnergy: totalAudioEnergy,
                        totalSamplesDuration: totalSamplesDuration,
                        hasLocalAudioSource: hasLocalAudioSource
                    )
                )
            }
        }
    }

    private func emitStatsDelta(_ raw: RawStatsCounters) {
        if !hasPrevStats {
            hasPrevStats = true
            prevPacketsReceived = raw.packetsReceived
            prevPacketsLost = raw.packetsLost
            prevConcealedSamples = raw.concealedSamples
            if raw.hasLocalAudioSource, let energy = raw.totalAudioEnergy, let duration = raw.totalSamplesDuration {
                hasPrevLocalAudioSourceStats = true
                prevLocalAudioEnergy = energy
                prevLocalSamplesDuration = duration
            }
            return
        }
        let deltaRx = raw.packetsReceived >= prevPacketsReceived ? raw.packetsReceived - prevPacketsReceived : 0
        let deltaLost = max(0, raw.packetsLost - prevPacketsLost)
        let deltaConcealedSamples =
            raw.concealedSamples >= prevConcealedSamples ? raw.concealedSamples - prevConcealedSamples : 0

        prevPacketsReceived = raw.packetsReceived
        prevPacketsLost = raw.packetsLost
        prevConcealedSamples = raw.concealedSamples

        var energyDelta: Double?
        var durationDelta: Double?
        if raw.hasLocalAudioSource, let energy = raw.totalAudioEnergy, let duration = raw.totalSamplesDuration {
            if hasPrevLocalAudioSourceStats {
                energyDelta = energy >= prevLocalAudioEnergy ? energy - prevLocalAudioEnergy : energy
                durationDelta = duration >= prevLocalSamplesDuration ? duration - prevLocalSamplesDuration : duration
            }
            hasPrevLocalAudioSourceStats = true
            prevLocalAudioEnergy = energy
            prevLocalSamplesDuration = duration
        }

        let totalPkts = deltaRx + UInt64(deltaLost)
        let lossPermille: UInt16 =
            totalPkts > 0 ? UInt16(min(1_000, (UInt64(deltaLost) * 1_000) / totalPkts)) : 0
        // Opus runs at 48 kHz: 48 samples = 1 ms.
        let concealedMs = UInt16(min(500, deltaConcealedSamples / 48))

        let snapshot = VoiceEngineStatsSnapshot(
            rxAudioPkts500ms: UInt16(min(UInt64(UInt16.max), deltaRx)),
            rxLossPermille: lossPermille,
            concealedMs500ms: concealedMs,
            rttMs: raw.rttMs,
            receivedMediaNow: deltaRx > 0,
            localAudioLevel: raw.localAudioLevel,
            localAudioEnergyDelta: energyDelta,
            localAudioSamplesDurationDelta: durationDelta,
            hasLocalAudioSourceStats: raw.hasLocalAudioSource
        )
        onLocalStatsSample?(snapshot)
    }
}

// MARK: - RTCPeerConnectionDelegate & RTCDataChannelDelegate

extension WebRtcVoiceEngine: RTCPeerConnectionDelegate, RTCDataChannelDelegate {
    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didChange stateChanged: RTCSignalingState) {}
    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didAdd stream: RTCMediaStream) {}
    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didRemove stream: RTCMediaStream) {}
    nonisolated func peerConnectionShouldNegotiate(_ peerConnection: RTCPeerConnection) {}

    nonisolated func peerConnection(
        _ peerConnection: RTCPeerConnection, didChange newState: RTCIceConnectionState
    ) {
        let mapped: VoiceEngineConnectionState
        switch newState {
        case .connected, .completed: mapped = .connected
        case .disconnected: mapped = .disconnected
        case .failed: mapped = .failed
        case .closed: mapped = .closed
        default: mapped = .connecting
        }
        Task { @MainActor [weak self] in
            self?.onConnectionStateChanged?(mapped)
        }
    }

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceGatheringState) {}

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didGenerate candidate: RTCIceCandidate) {
        let payload = IceCandidatePayload(
            sdpMid: candidate.sdpMid,
            sdpMLineIndex: candidate.sdpMLineIndex,
            candidate: candidate.sdp
        )
        Task { @MainActor [weak self] in
            self?.onLocalIceCandidate?(payload)
        }
    }

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didRemove candidates: [RTCIceCandidate]) {}

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didOpen dataChannel: RTCDataChannel) {
        _ = peerConnection
        // Assign delegate synchronously on WebRTC's signaling thread so early packets or state
        // transitions cannot arrive before the MainActor hop completes.
        dataChannel.delegate = self
        let label = dataChannel.label
        final class ChannelBox: @unchecked Sendable {
            let channel: RTCDataChannel
            init(_ channel: RTCDataChannel) { self.channel = channel }
        }
        let box = ChannelBox(dataChannel)
        Task { @MainActor [weak self] in
            guard let self else { return }
            if label == Self.healthChannelLabel {
                self.healthChannel = box.channel
                self.isHealthChannelOpen = box.channel.readyState == .open
            } else if label == Self.clipsChannelLabel {
                self.clipsChannel = box.channel
                self.isClipsChannelOpen = box.channel.readyState == .open
            }
        }
    }

    nonisolated func dataChannelDidChangeState(_ dataChannel: RTCDataChannel) {
        let label = dataChannel.label
        let isOpen = dataChannel.readyState == .open
        Task { @MainActor [weak self] in
            guard let self else { return }
            if label == Self.healthChannelLabel {
                self.isHealthChannelOpen = isOpen
            } else if label == Self.clipsChannelLabel {
                self.isClipsChannelOpen = isOpen
            }
        }
    }

    nonisolated func dataChannel(_ dataChannel: RTCDataChannel, didReceiveMessageWith buffer: RTCDataBuffer) {
        let label = dataChannel.label
        let data = buffer.data
        Task { @MainActor [weak self] in
            guard let self else { return }
            if label == Self.healthChannelLabel, let packet = VipiHealthPacket.decode(data) {
                self.onRemoteHealthPacket?(packet)
            } else if label == Self.clipsChannelLabel,
                let clip = try? JSONDecoder().decode(InstantClipWirePacket.self, from: data)
            {
                self.onRemoteInstantClip?(clip)
            }
        }
    }
}
