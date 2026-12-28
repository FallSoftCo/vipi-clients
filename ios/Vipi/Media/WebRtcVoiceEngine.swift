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
    private var isCallKitAudioActivated = false
    var isCallKitAudioSessionActivated: Bool { isCallKitAudioActivated }
    var isNativeLocalAudioTrackEnabled: Bool { localAudioTrack?.isEnabled == true }
    private(set) var currentLocalSdpFingerprint: String?
    private(set) var currentRemoteSdpFingerprint: String?
    var hasLocalOfferPending: Bool { peerConnection?.signalingState == .haveLocalOffer }
    var signalingStateAllowsRemoteAnswer: Bool { peerConnection?.signalingState == .haveLocalOffer }

    var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
    var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
    var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
    var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
    var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?
    var onAudioLevelsSample: ((Double, Double) -> Void)?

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
    var healthChannel: RTCDataChannel? {
        get { resources.healthChannel }
        set { resources.healthChannel = newValue }
    }
    var clipsChannel: RTCDataChannel? {
        get { resources.clipsChannel }
        set { resources.clipsChannel = newValue }
    }
    var isHealthChannelOpen = false
    var isClipsChannelOpen = false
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
    private var lastRemoteAudioLevel: Double = 0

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
                rtcAudio.isAudioEnabled = isRemotePlayoutEnabled && isCallKitAudioActivated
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
        try await startOutgoingOffer(iceServers: iceServers, forceRelay: forceRelay, initialMuted: false)
    }

    func startOutgoingOffer(
        iceServers: [TurnIceServer], forceRelay: Bool, initialMuted: Bool
    ) async throws -> String {
        resetPeerConnection(preserveCallKitActivation: true)
        isPreRingWarm = false
        let pc = try makePeerConnection(
            iceServers: iceServers, forceRelay: forceRelay, enableMicInitially: !initialMuted)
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
        resetPeerConnection(preserveCallKitActivation: true)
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

    func updateIceServers(_ iceServers: [TurnIceServer], forceRelay: Bool) {
        guard let pc = peerConnection else { return }
        let config = makeRTCConfiguration(iceServers: iceServers, forceRelay: forceRelay)
        pc.setConfiguration(config)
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
            let once = OnceContinuation(continuation)
            pc.add(rtcCandidate) { _ in
                once.resume()
            }
        }
    }

    func setLocalAudioEnabled(_ enabled: Bool) {
        isLocalAudioEnabled = enabled
        localAudioTrack?.isEnabled = enabled
        if !enabled {
            onAudioLevelsSample?(0.0, lastRemoteAudioLevel)
        }
    }

    func setRemotePlayoutEnabled(_ enabled: Bool) {
        isRemotePlayoutEnabled = enabled
        configureRTCAudioSession { rtcAudio in
            // Gate hardware audio I/O on CallKit activation when CallKit manages the session;
            // disabling playout always takes effect immediately.
            rtcAudio.isAudioEnabled = enabled && isCallKitAudioActivated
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
        isCallKitAudioActivated = true
        configureRTCAudioSession { rtcAudio in
            if !resources.audioSessionConfigured {
                resources.audioSessionConfigured = true
                rtcAudio.useManualAudio = true
            }
            rtcAudio.audioSessionDidActivate(session)
            rtcAudio.isAudioEnabled = isRemotePlayoutEnabled
        }
    }

    func audioSessionDidDeactivate(_ session: AVAudioSession) {
        isCallKitAudioActivated = false
        configureRTCAudioSession { rtcAudio in
            rtcAudio.audioSessionDidDeactivate(session)
            rtcAudio.isAudioEnabled = false
        }
    }

    func close() {
        resetPeerConnection(preserveCallKitActivation: false)
    }

    private func resetPeerConnection(preserveCallKitActivation: Bool) {
        resources.teardown()
        isLocalAudioEnabled = false
        isRemotePlayoutEnabled = false
        if !preserveCallKitActivation {
            isCallKitAudioActivated = false
        }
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
        lastRemoteAudioLevel = 0
        onAudioLevelsSample?(0.0, 0.0)
        if resources.audioSessionConfigured {
            configureRTCAudioSession { rtcAudio in
                rtcAudio.isAudioEnabled = false
            }
        }
    }

    // MARK: - PeerConnection Setup & Async Bridges

    private func makeRTCConfiguration(iceServers: [TurnIceServer], forceRelay: Bool) -> RTCConfiguration {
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
        return config
    }

    private func makePeerConnection(
        iceServers: [TurnIceServer],
        forceRelay: Bool,
        enableMicInitially: Bool
    ) throws -> RTCPeerConnection {
        let factory = ensureFactory()
        let config = makeRTCConfiguration(iceServers: iceServers, forceRelay: forceRelay)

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
            let once = OnceThrowingContinuation(continuation)
            pc.offer(for: constraints) { desc, error in
                if let error {
                    once.resume(throwing: error)
                } else if let sdp = desc?.sdp {
                    once.resume(returning: sdp)
                } else {
                    once.resume(throwing: ServiceFailure(status: 0, code: "sdp_offer_failed"))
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
            let once = OnceThrowingContinuation(continuation)
            pc.answer(for: constraints) { desc, error in
                if let error {
                    once.resume(throwing: error)
                } else if let sdp = desc?.sdp {
                    once.resume(returning: sdp)
                } else {
                    once.resume(throwing: ServiceFailure(status: 0, code: "sdp_answer_failed"))
                }
            }
        }
        return RTCSessionDescription(type: .answer, sdp: sdpString)
    }

    private func setLocalSdp(on pc: RTCPeerConnection, type: RTCSdpType, sdp: String) async throws {
        let desc = RTCSessionDescription(type: type, sdp: sdp)
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            let once = OnceThrowingContinuation(continuation)
            pc.setLocalDescription(desc) { error in
                if let error {
                    once.resume(throwing: error)
                } else {
                    once.resume()
                }
            }
        }
    }

    private func setRemoteSdp(on pc: RTCPeerConnection, type: RTCSdpType, sdp: String) async throws {
        let desc = RTCSessionDescription(type: type, sdp: sdp)
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            let once = OnceThrowingContinuation(continuation)
            pc.setRemoteDescription(desc) { error in
                if let error {
                    once.resume(throwing: error)
                } else {
                    once.resume()
                }
            }
        }
    }

    func collectCallStats() async -> WebRtcCallStatsReport {
        guard let pc = peerConnection else { return .empty }
        return await withCheckedContinuation { continuation in
            let once = OnceContinuation(continuation)
            pc.statistics { report in
                once.resume(returning: Self.parseCallStatsReport(report.statistics))
            }
        }
    }

    private nonisolated static func parseCallStatsReport(_ stats: [String: RTCStatistics]) -> WebRtcCallStatsReport {
        var outPkts: UInt64 = 0
        var outBytes: UInt64 = 0
        var inPkts: UInt64 = 0
        var inBytes: UInt64 = 0
        var dtlsState = ""
        var selectedPairID: String?
        var pairs: [RTCStatistics] = []

        for (_, stat) in stats {
            let isAudio =
                (stat.values["kind"] as? String) == "audio" || (stat.values["mediaType"] as? String) == "audio"
            if stat.type == "outbound-rtp", isAudio {
                outPkts = (stat.values["packetsSent"] as? NSNumber)?.uint64Value ?? outPkts
                outBytes = (stat.values["bytesSent"] as? NSNumber)?.uint64Value ?? outBytes
            } else if stat.type == "inbound-rtp", isAudio {
                inPkts = (stat.values["packetsReceived"] as? NSNumber)?.uint64Value ?? inPkts
                inBytes = (stat.values["bytesReceived"] as? NSNumber)?.uint64Value ?? inBytes
            } else if stat.type == "transport" {
                let ds = stat.values["dtlsState"] as? String ?? ""
                if ds == "connected" || dtlsState.isEmpty { dtlsState = ds }
                if let sp = stat.values["selectedCandidatePairId"] as? String, !sp.isEmpty {
                    selectedPairID = sp
                }
            } else if stat.type == "candidate-pair" {
                pairs.append(stat)
            }
        }

        let activePair =
            selectedPairID.flatMap { stats[$0] }
            ?? pairs.first {
                ($0.values["nominated"] as? NSNumber)?.boolValue == true
                    && ($0.values["state"] as? String) == "succeeded"
            }
            ?? pairs.first { ($0.values["state"] as? String) == "succeeded" }
        let pairValues = activePair?.values ?? [:]
        let rttSec = (pairValues["currentRoundTripTime"] as? NSNumber)?.doubleValue
        let rttMs = rttSec.flatMap { $0 >= 0.0 ? $0 * 1_000.0 : nil }
        let localID = pairValues["localCandidateId"] as? String
        let remoteID = pairValues["remoteCandidateId"] as? String
        let localType = localID.flatMap { stats[$0]?.values["candidateType"] as? String } ?? ""
        let remoteType = remoteID.flatMap { stats[$0]?.values["candidateType"] as? String } ?? ""

        return WebRtcCallStatsReport(
            outboundAudioPacketsSent: outPkts,
            outboundAudioBytesSent: outBytes,
            inboundAudioPacketsReceived: inPkts,
            inboundAudioBytesReceived: inBytes,
            candidatePairState: pairValues["state"] as? String ?? "",
            currentRoundTripTimeMs: rttMs,
            localCandidateType: localType,
            remoteCandidateType: remoteType,
            dtlsState: dtlsState
        )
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
        let remoteAudioLevel: Double?
        let totalAudioEnergy: Double?
        let totalSamplesDuration: Double?
        let hasLocalAudioSource: Bool
    }

    private func readRawStats(from pc: RTCPeerConnection) async -> RawStatsCounters {
        await withCheckedContinuation { continuation in
            let once = OnceContinuation(continuation)
            pc.statistics { report in
                var pktsRx: UInt64 = 0
                var pktsLost: Int64 = 0
                var concealed: UInt64 = 0
                var rttMs: UInt16 = 0
                var localAudioLevel: Double?
                var remoteAudioLevel: Double?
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
                        if let rxLevel = stat.values["audioLevel"] as? NSNumber {
                            remoteAudioLevel = rxLevel.doubleValue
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
                once.resume(
                    returning: RawStatsCounters(
                        packetsReceived: pktsRx,
                        packetsLost: pktsLost,
                        concealedSamples: concealed,
                        rttMs: rttMs,
                        localAudioLevel: localAudioLevel,
                        remoteAudioLevel: remoteAudioLevel,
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

        let clampedLocal = isLocalAudioEnabled ? min(1.0, max(0.0, raw.localAudioLevel ?? 0.0)) : 0.0
        let clampedRemote = isRemotePlayoutEnabled ? min(1.0, max(0.0, raw.remoteAudioLevel ?? 0.0)) : 0.0
        lastRemoteAudioLevel = clampedRemote
        onAudioLevelsSample?(clampedLocal, clampedRemote)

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
