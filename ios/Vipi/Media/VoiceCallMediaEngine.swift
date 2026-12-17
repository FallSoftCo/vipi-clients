import AVFoundation
import Foundation
import VipiCore

/// Ordered reliable SCTP DataChannel (`vipi-clips`) wire packet for Instant Clips fallback.
struct InstantClipWirePacket: Codable, Equatable, Sendable {
    let clipID: String
    let durationMs: Int
    let mime: String
    let audioBase64: String

    private enum CodingKeys: String, CodingKey {
        case clipID = "clip_id"
        case durationMs = "duration_ms"
        case mime
        case audioBase64 = "audio_b64"
    }

    var decodedData: Data? { Data(base64Encoded: audioBase64) }
}

/// High-level peer connection state forwarded from WebRTC to `VoiceCallController`.
enum VoiceEngineConnectionState: Equatable, Sendable {
    case connecting
    case connected
    case disconnected
    case failed
    case closed
}

/// Per-500ms inbound audio and local media-source telemetry snapshot from `RTCPeerConnection.statistics()`.
struct VoiceEngineStatsSnapshot: Equatable, Sendable {
    let rxAudioPkts500ms: UInt16
    let rxLossPermille: UInt16
    let concealedMs500ms: UInt16
    let rttMs: UInt16
    let receivedMediaNow: Bool
    let localAudioLevel: Double?
    let localAudioEnergyDelta: Double?
    let localAudioSamplesDurationDelta: Double?
    let hasLocalAudioSourceStats: Bool

    init(
        rxAudioPkts500ms: UInt16,
        rxLossPermille: UInt16,
        concealedMs500ms: UInt16,
        rttMs: UInt16,
        receivedMediaNow: Bool,
        localAudioLevel: Double? = nil,
        localAudioEnergyDelta: Double? = nil,
        localAudioSamplesDurationDelta: Double? = nil,
        hasLocalAudioSourceStats: Bool = false
    ) {
        self.rxAudioPkts500ms = rxAudioPkts500ms
        self.rxLossPermille = rxLossPermille
        self.concealedMs500ms = concealedMs500ms
        self.rttMs = rttMs
        self.receivedMediaNow = receivedMediaNow
        self.localAudioLevel = localAudioLevel
        self.localAudioEnergyDelta = localAudioEnergyDelta
        self.localAudioSamplesDurationDelta = localAudioSamplesDurationDelta
        self.hasLocalAudioSourceStats = hasLocalAudioSourceStats
    }
}

/// Real-boundary cumulative `RTCPeerConnection.statistics()` report for live RTP, ICE, and DTLS verification.
struct WebRtcCallStatsReport: Equatable, Sendable {
    let outboundAudioPacketsSent: UInt64
    let outboundAudioBytesSent: UInt64
    let inboundAudioPacketsReceived: UInt64
    let inboundAudioBytesReceived: UInt64
    let candidatePairState: String
    let currentRoundTripTimeMs: Double?
    let localCandidateType: String
    let remoteCandidateType: String
    let dtlsState: String

    static let empty = WebRtcCallStatsReport(
        outboundAudioPacketsSent: 0,
        outboundAudioBytesSent: 0,
        inboundAudioPacketsReceived: 0,
        inboundAudioBytesReceived: 0,
        candidatePairState: "",
        currentRoundTripTimeMs: nil,
        localCandidateType: "",
        remoteCandidateType: "",
        dtlsState: ""
    )
}

/// Abstraction over real `WebRtcVoiceEngine` enabling deterministic Swift 6 unit testing.
@MainActor protocol VoiceCallMediaEngine: AnyObject {
    var isLocalAudioEnabled: Bool { get }
    var isRemotePlayoutEnabled: Bool { get }
    var isPreRingWarm: Bool { get }
    var isHealthChannelOpen: Bool { get }
    var isClipsChannelOpen: Bool { get }
    var currentLocalSdpFingerprint: String? { get }
    var currentRemoteSdpFingerprint: String? { get }
    var hasLocalOfferPending: Bool { get }
    var signalingStateAllowsRemoteAnswer: Bool { get }

    var onLocalIceCandidate: ((IceCandidatePayload) -> Void)? { get set }
    var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)? { get set }
    var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)? { get set }
    var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)? { get set }
    var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)? { get set }

    func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String
    func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool, initialMuted: Bool) async throws -> String
    func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws
    func acceptIncomingAndCreateAnswer() async throws -> String
    func applyRemoteAnswer(sdp: String) async throws
    func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String
    func applyRemoteOfferAndCreateAnswer(sdp: String, polite: Bool) async throws -> String?
    func updateIceServers(_ iceServers: [TurnIceServer], forceRelay: Bool)
    func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String
    func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async
    func setLocalAudioEnabled(_ enabled: Bool)
    func setRemotePlayoutEnabled(_ enabled: Bool)
    func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool)
    func sendHealthPacket(_ packet: VipiHealthPacket)
    @discardableResult func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool
    func audioSessionDidActivate(_ session: AVAudioSession)
    func audioSessionDidDeactivate(_ session: AVAudioSession)
    func close()
}

extension VoiceCallMediaEngine {
    var hasLocalOfferPending: Bool { false }
    var signalingStateAllowsRemoteAnswer: Bool { true }

    func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool, initialMuted: Bool) async throws -> String {
        let sdp = try await startOutgoingOffer(iceServers: iceServers, forceRelay: forceRelay)
        if initialMuted { setLocalAudioEnabled(false) }
        return sdp
    }

    func updateIceServers(_ iceServers: [TurnIceServer], forceRelay: Bool) {
        _ = (iceServers, forceRelay)
    }

    func applyRemoteOfferAndCreateAnswer(sdp: String, polite: Bool) async throws -> String? {
        if hasLocalOfferPending && !polite { return nil }
        return try await applyRemoteOfferAndCreateAnswer(sdp: sdp)
    }
}
