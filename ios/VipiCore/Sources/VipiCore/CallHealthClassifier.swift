import Foundation

/// Exact 24-byte big-endian binary heartbeat carried over the unreliable unordered
/// `vipi-health` SCTP DataChannel every 500ms (byte-for-byte Android parity):
///
/// - `[0..1]`   `UInt16` magic `0x5648` ("VH")
/// - `[2]`      `UInt8`  version `1`
/// - `[3]`      `UInt8`  flags (`bit0=local_vad`, `bit1=local_muted`, `bit2=bt_route`, `bit3=zero_pcm_fault`)
/// - `[4..7]`   `UInt32` `seq`
/// - `[8..11]`  `UInt32` `echo_seq`
/// - `[12..13]` `UInt16` `rx_audio_pkts_500ms`
/// - `[14..15]` `UInt16` `rx_loss_permille` (0...1000)
/// - `[16..17]` `UInt16` `concealed_ms_500ms`
/// - `[18..19]` `UInt16` `rtt_ms`
/// - `[20..23]` `UInt32` `sent_mono_ms`
public struct VipiHealthPacket: Equatable, Hashable, Sendable {
    public static let byteCount = 24
    public static let magic: UInt16 = 0x5648
    public static let version: UInt8 = 1
    public static let validFlagsMask: UInt8 = 0x0F

    public struct Flags: OptionSet, Equatable, Hashable, Sendable {
        public let rawValue: UInt8

        public init(rawValue: UInt8) {
            self.rawValue = rawValue
        }

        public static let localVad = Flags(rawValue: 1 << 0)
        public static let localMuted = Flags(rawValue: 1 << 1)
        public static let btRoute = Flags(rawValue: 1 << 2)
        public static let zeroPcmFault = Flags(rawValue: 1 << 3)
    }

    public let flags: Flags
    public let seq: UInt32
    public let echoSeq: UInt32
    public let rxAudioPkts500ms: UInt16
    public let rxLossPermille: UInt16
    public let concealedMs500ms: UInt16
    public let rttMs: UInt16
    public let sentMonoMs: UInt32

    public init(
        flags: Flags,
        seq: UInt32,
        echoSeq: UInt32,
        rxAudioPkts500ms: UInt16,
        rxLossPermille: UInt16,
        concealedMs500ms: UInt16,
        rttMs: UInt16,
        sentMonoMs: UInt32
    ) {
        self.flags = Flags(rawValue: flags.rawValue & Self.validFlagsMask)
        self.seq = seq
        self.echoSeq = echoSeq
        self.rxAudioPkts500ms = rxAudioPkts500ms
        self.rxLossPermille = min(rxLossPermille, 1_000)
        self.concealedMs500ms = concealedMs500ms
        self.rttMs = rttMs
        self.sentMonoMs = sentMonoMs
    }

    public var rxLossPercent: Double {
        Double(min(rxLossPermille, 1_000)) / 10.0
    }

    public func encode() -> Data {
        var bytes = [UInt8](repeating: 0, count: Self.byteCount)
        writeUInt16BE(Self.magic, into: &bytes, at: 0)
        bytes[2] = Self.version
        bytes[3] = flags.rawValue & Self.validFlagsMask
        writeUInt32BE(seq, into: &bytes, at: 4)
        writeUInt32BE(echoSeq, into: &bytes, at: 8)
        writeUInt16BE(rxAudioPkts500ms, into: &bytes, at: 12)
        writeUInt16BE(rxLossPermille, into: &bytes, at: 14)
        writeUInt16BE(concealedMs500ms, into: &bytes, at: 16)
        writeUInt16BE(rttMs, into: &bytes, at: 18)
        writeUInt32BE(sentMonoMs, into: &bytes, at: 20)
        return Data(bytes)
    }

    public static func decode(_ data: Data) -> VipiHealthPacket? {
        guard data.count == Self.byteCount else { return nil }
        let bytes = [UInt8](data)
        guard readUInt16BE(bytes, at: 0) == Self.magic,
            bytes[2] == Self.version
        else { return nil }
        return VipiHealthPacket(
            flags: Flags(rawValue: bytes[3] & Self.validFlagsMask),
            seq: readUInt32BE(bytes, at: 4),
            echoSeq: readUInt32BE(bytes, at: 8),
            rxAudioPkts500ms: readUInt16BE(bytes, at: 12),
            rxLossPermille: readUInt16BE(bytes, at: 14),
            concealedMs500ms: readUInt16BE(bytes, at: 16),
            rttMs: readUInt16BE(bytes, at: 18),
            sentMonoMs: readUInt32BE(bytes, at: 20)
        )
    }

    private func writeUInt16BE(_ value: UInt16, into bytes: inout [UInt8], at offset: Int) {
        bytes[offset] = UInt8((value >> 8) & 0xFF)
        bytes[offset + 1] = UInt8(value & 0xFF)
    }

    private func writeUInt32BE(_ value: UInt32, into bytes: inout [UInt8], at offset: Int) {
        bytes[offset] = UInt8((value >> 24) & 0xFF)
        bytes[offset + 1] = UInt8((value >> 16) & 0xFF)
        bytes[offset + 2] = UInt8((value >> 8) & 0xFF)
        bytes[offset + 3] = UInt8(value & 0xFF)
    }

    private static func readUInt16BE(_ bytes: [UInt8], at offset: Int) -> UInt16 {
        (UInt16(bytes[offset]) << 8) | UInt16(bytes[offset + 1])
    }

    private static func readUInt32BE(_ bytes: [UInt8], at offset: Int) -> UInt32 {
        (UInt32(bytes[offset]) << 24)
            | (UInt32(bytes[offset + 1]) << 16)
            | (UInt32(bytes[offset + 2]) << 8)
            | UInt32(bytes[offset + 3])
    }
}

/// Asymmetric audio-path health states (§4.2).
public enum CallHealthState: String, Equatable, Hashable, Sendable {
    case calm
    case micRouteFault
    case handoffReconnecting
    case uplinkDegraded
    case downlinkDegraded
    case offerInstantClips
    case recovered
}

/// Non-verbal eyes-free earcon cues (§4.3).
public enum CallHealthEarconCue: String, Equatable, Hashable, Sendable {
    case none
    case linkPaused
    case backOnline
    case micFault
}

/// 500ms snapshot combining local WebRTC `getStats()`, audio route guard, `NWPathMonitor`,
/// and the peer's latest `vipi-health` telemetry packet.
public struct CallHealthSample: Equatable, Sendable {
    public let nowMs: Int64
    public let localVad: Bool
    public let localMuted: Bool
    public let btRoute: Bool
    public let zeroPcmFault: Bool
    public let networkPathTransitioning: Bool
    public let lastRemoteMediaOrHealthMs: Int64?
    public let localConcealedMs500ms: UInt16
    public let localRxLossPermille: UInt16
    public let localRttMs: UInt16
    public let remotePacket: VipiHealthPacket?

    public init(
        nowMs: Int64,
        localVad: Bool = false,
        localMuted: Bool = false,
        btRoute: Bool = false,
        zeroPcmFault: Bool = false,
        networkPathTransitioning: Bool = false,
        lastRemoteMediaOrHealthMs: Int64? = nil,
        localConcealedMs500ms: UInt16 = 0,
        localRxLossPermille: UInt16 = 0,
        localRttMs: UInt16 = 0,
        remotePacket: VipiHealthPacket? = nil
    ) {
        self.nowMs = nowMs
        self.localVad = localVad
        self.localMuted = localMuted
        self.btRoute = btRoute
        self.zeroPcmFault = zeroPcmFault
        self.networkPathTransitioning = networkPathTransitioning
        self.lastRemoteMediaOrHealthMs = lastRemoteMediaOrHealthMs
        self.localConcealedMs500ms = localConcealedMs500ms
        self.localRxLossPermille = min(localRxLossPermille, 1_000)
        self.localRttMs = localRttMs
        self.remotePacket = remotePacket
    }

    public var remoteVad: Bool {
        remotePacket?.flags.contains(.localVad) ?? false
    }

    public var localRxLossPercent: Double {
        Double(min(localRxLossPermille, 1_000)) / 10.0
    }
}

/// Output of each 500ms classifier tick.
public struct CallHealthDecision: Equatable, Sendable {
    public let state: CallHealthState
    public let earcon: CallHealthEarconCue
    public let shouldEnableRed: Bool
    public let tier1WeakSignal: Bool
    public let shouldRestartIce: Bool
    public let missedSpeechSeconds: Int?
    public let canResumeLiveFromClips: Bool

    public init(
        state: CallHealthState,
        earcon: CallHealthEarconCue = .none,
        shouldEnableRed: Bool = false,
        tier1WeakSignal: Bool = false,
        shouldRestartIce: Bool = false,
        missedSpeechSeconds: Int? = nil,
        canResumeLiveFromClips: Bool = false
    ) {
        self.state = state
        self.earcon = earcon
        self.shouldEnableRed = shouldEnableRed
        self.tier1WeakSignal = tier1WeakSignal
        self.shouldRestartIce = shouldRestartIce
        self.missedSpeechSeconds = missedSpeechSeconds
        self.canResumeLiveFromClips = canResumeLiveFromClips
    }
}

/// Bidirectional anti-`"Can You Hear Me?"` audio-path health classifier (§4.2).
public struct CallHealthClassifier: Equatable, Sendable {
    public static let zeroPcmFaultThresholdMs: Int64 = 800
    public static let silentBtRouteThresholdMs: Int64 = 6_000
    public static let handoffDisconnectThresholdMs: Int64 = 1_200
    public static let speechStallThresholdMs: Int64 = 900
    public static let concealedThresholdMs: UInt16 = 350
    public static let redLossThresholdPercent: Double = 3.0
    public static let recoveryMaxLossPercent: Double = 5.0
    public static let recoveryCleanIntervalsRequired = 2
    public static let tier1MinLossPercent: Double = 10.0
    public static let severeLossThresholdPercent: Double = 25.0
    public static let sustainedSevereLossMs: Int64 = 1_000
    public static let tier1MinRttMs: UInt16 = 600
    public static let severeRttThresholdMs: UInt16 = 1_500
    public static let stallsWindowMs: Int64 = 20_000
    public static let stallsForClipsCount = 3
    public static let clipsResumeCleanDurationMs: Int64 = 10_000

    public private(set) var currentState: CallHealthState = .calm
    private var zeroPcmStartMs: Int64?
    private var silentBtStartMs: Int64?
    private var uplinkBadStartMs: Int64?
    private var downlinkBadStartMs: Int64?
    private var severeLossStartMs: Int64?
    private var cleanSinceMs: Int64?
    private var consecutiveCleanIntervals = 0
    private var stallStartMs: Int64?
    private var pendingRecoveryStallMs: Int64 = 0
    private var speakerTalkedDuringStall = false
    private var inActiveStallEpisode = false
    private var stallTimestampsMs: [Int64] = []

    public init() {}

    public mutating func reset() {
        self = CallHealthClassifier()
    }

    /// Post-answer connecting deadline (30 s) before tearing down a stuck call.
    public static let connectingTimeoutMs: Int64 = 30_000
    /// Dead-peer silence deadline while reconnecting (40 s) before tearing down a zombie call.
    public static let reconnectingDeadPeerTimeoutMs: Int64 = 40_000

    /// Returns `true` when silence from the remote peer during reconnection exceeds `reconnectingDeadPeerTimeoutMs`.
    public static func isDeadPeerTimeoutReached(remoteSilenceMs: Int64?) -> Bool {
        guard let remoteSilenceMs else { return false }
        return remoteSilenceMs >= reconnectingDeadPeerTimeoutMs
    }

    public mutating func evaluate(_ sample: CallHealthSample) -> CallHealthDecision {
        let now = sample.nowMs
        pruneStallWindow(nowMs: now)

        let localLossPct = sample.localRxLossPercent
        let peerLossPct = sample.remotePacket?.rxLossPercent ?? 0.0
        let effectiveLossPct = max(localLossPct, peerLossPct)
        let effectiveRttMs = max(sample.localRttMs, sample.remotePacket?.rttMs ?? 0)
        let shouldEnableRed = effectiveLossPct > Self.redLossThresholdPercent
        let tier1Weak =
            (effectiveLossPct >= Self.tier1MinLossPercent && effectiveLossPct <= Self.severeLossThresholdPercent)
            || (effectiveRttMs >= Self.tier1MinRttMs && effectiveRttMs <= Self.severeRttThresholdMs)

        // 1. Hardware Mic Route Fault & Bluetooth Zero-PCM Route Guard
        if !sample.localMuted && sample.zeroPcmFault {
            if zeroPcmStartMs == nil { zeroPcmStartMs = now }
        } else {
            zeroPcmStartMs = nil
        }

        if !sample.localMuted && sample.btRoute && !sample.localVad {
            if sample.remoteVad, silentBtStartMs == nil {
                silentBtStartMs = now
            }
        } else {
            silentBtStartMs = nil
        }

        let hasZeroPcmFault = zeroPcmStartMs.map { now - $0 >= Self.zeroPcmFaultThresholdMs } ?? false
        let hasSilentBtFault =
            sample.remoteVad
            && (silentBtStartMs.map { now - $0 > Self.silentBtRouteThresholdMs } ?? false)

        if hasZeroPcmFault || hasSilentBtFault {
            consecutiveCleanIntervals = 0
            cleanSinceMs = nil
            let cue: CallHealthEarconCue = currentState == .micRouteFault ? .none : .micFault
            currentState = .micRouteFault
            return CallHealthDecision(
                state: .micRouteFault,
                earcon: cue,
                shouldEnableRed: shouldEnableRed,
                tier1WeakSignal: tier1Weak
            )
        }

        // 2. Network Handoff / Total Silence >= 1200ms
        let remoteSilenceMs: Int64? = sample.lastRemoteMediaOrHealthMs.map { max(0, now - $0) }
        let linkDropped =
            sample.networkPathTransitioning
            || (remoteSilenceMs.map { $0 >= Self.handoffDisconnectThresholdMs } ?? false)

        if linkDropped {
            consecutiveCleanIntervals = 0
            cleanSinceMs = nil
            uplinkBadStartMs = nil
            downlinkBadStartMs = nil
            beginOrExtendStall(
                nowMs: now,
                minDurationMs: max(remoteSilenceMs ?? 0, Self.handoffDisconnectThresholdMs),
                speakerTalking: sample.localVad
            )
            let entering = currentState != .handoffReconnecting
            let cue: CallHealthEarconCue = entering ? .linkPaused : .none
            currentState = .handoffReconnecting
            return CallHealthDecision(
                state: .handoffReconnecting,
                earcon: cue,
                shouldEnableRed: true,
                tier1WeakSignal: false,
                shouldRestartIce: entering || sample.networkPathTransitioning
            )
        }

        // 3. Clean Interval & Post-Stall Recovery Check
        let peerConcealed = sample.remotePacket?.concealedMs500ms ?? 0
        let peerRxPkts = sample.remotePacket?.rxAudioPkts500ms ?? 1
        let uplinkBlocked =
            sample.localVad && sample.remotePacket != nil
            && (peerRxPkts == 0 || peerConcealed >= Self.concealedThresholdMs)
        let downlinkBlocked = sample.remoteVad && sample.localConcealedMs500ms >= Self.concealedThresholdMs

        let isClean =
            effectiveLossPct < Self.recoveryMaxLossPercent
            && sample.localConcealedMs500ms == 0
            && peerConcealed == 0
            && !uplinkBlocked
            && !downlinkBlocked

        if isClean {
            consecutiveCleanIntervals += 1
            if cleanSinceMs == nil { cleanSinceMs = now }
            uplinkBadStartMs = nil
            downlinkBadStartMs = nil
            severeLossStartMs = nil
            inActiveStallEpisode = false
            stallStartMs = nil

            let canResumeLive =
                cleanSinceMs.map { now - $0 >= Self.clipsResumeCleanDurationMs } ?? false

            if pendingRecoveryStallMs >= Self.speechStallThresholdMs
                && consecutiveCleanIntervals >= Self.recoveryCleanIntervalsRequired
            {
                let missedSeconds: Int? =
                    speakerTalkedDuringStall
                    ? max(1, Int((pendingRecoveryStallMs + 500) / 1_000))
                    : nil
                pendingRecoveryStallMs = 0
                speakerTalkedDuringStall = false
                currentState = .recovered
                return CallHealthDecision(
                    state: .recovered,
                    earcon: .backOnline,
                    shouldEnableRed: shouldEnableRed,
                    tier1WeakSignal: false,
                    missedSpeechSeconds: missedSeconds,
                    canResumeLiveFromClips: canResumeLive
                )
            }

            currentState = .calm
            return CallHealthDecision(
                state: .calm,
                earcon: .none,
                shouldEnableRed: shouldEnableRed,
                tier1WeakSignal: tier1Weak,
                canResumeLiveFromClips: canResumeLive
            )
        }

        // Not clean: reset clean streak.
        consecutiveCleanIntervals = 0
        cleanSinceMs = nil

        // 4. Golden Calm Invariant: Zero banners & zero earcons when neither user is speaking.
        let activeSpeech = sample.localVad || sample.remoteVad
        guard activeSpeech else {
            uplinkBadStartMs = nil
            downlinkBadStartMs = nil
            severeLossStartMs = nil
            currentState = .calm
            return CallHealthDecision(
                state: .calm,
                earcon: .none,
                shouldEnableRed: shouldEnableRed,
                tier1WeakSignal: false
            )
        }

        // Track sustained severe loss (>25%) during active speech.
        if effectiveLossPct > Self.severeLossThresholdPercent {
            if severeLossStartMs == nil { severeLossStartMs = now }
        } else {
            severeLossStartMs = nil
        }

        // 5. Asymmetric Uplink Degradation (speaker talking, peer receives 0 pkts or concealed >= 350ms for >= 900ms)
        if uplinkBlocked {
            if uplinkBadStartMs == nil { uplinkBadStartMs = now }
            let elapsed = now - (uplinkBadStartMs ?? now)
            if elapsed >= Self.speechStallThresholdMs {
                beginOrExtendStall(nowMs: now, minDurationMs: elapsed, speakerTalking: true)
                if stallTimestampsMs.count >= Self.stallsForClipsCount {
                    currentState = .offerInstantClips
                    return CallHealthDecision(
                        state: .offerInstantClips,
                        earcon: .none,
                        shouldEnableRed: true
                    )
                }
                let cue: CallHealthEarconCue = currentState == .uplinkDegraded ? .none : .linkPaused
                currentState = .uplinkDegraded
                return CallHealthDecision(
                    state: .uplinkDegraded,
                    earcon: cue,
                    shouldEnableRed: true
                )
            }
        } else {
            uplinkBadStartMs = nil
        }

        // 6. Asymmetric Downlink Degradation (remote talking, local concealed >= 350ms for >= 900ms)
        if downlinkBlocked {
            if downlinkBadStartMs == nil { downlinkBadStartMs = now }
            let elapsed = now - (downlinkBadStartMs ?? now)
            if elapsed >= Self.speechStallThresholdMs {
                beginOrExtendStall(nowMs: now, minDurationMs: elapsed, speakerTalking: sample.localVad)
                if stallTimestampsMs.count >= Self.stallsForClipsCount {
                    currentState = .offerInstantClips
                    return CallHealthDecision(
                        state: .offerInstantClips,
                        earcon: .none,
                        shouldEnableRed: true
                    )
                }
                currentState = .downlinkDegraded
                return CallHealthDecision(
                    state: .downlinkDegraded,
                    earcon: .none,
                    shouldEnableRed: true
                )
            }
        } else {
            downlinkBadStartMs = nil
        }

        // 7. Severe Spotty-Zone Fallback Offer (sustained loss >25%, RTT >1500ms, or >=3 stalls in 20s)
        let sustainedSevereLoss =
            severeLossStartMs.map { now - $0 >= Self.sustainedSevereLossMs } ?? false
        let severeRtt = effectiveRttMs > Self.severeRttThresholdMs
        let frequentStalls = stallTimestampsMs.count >= Self.stallsForClipsCount

        if sustainedSevereLoss || severeRtt || frequentStalls {
            currentState = .offerInstantClips
            return CallHealthDecision(
                state: .offerInstantClips,
                earcon: .none,
                shouldEnableRed: true
            )
        }

        currentState = .calm
        return CallHealthDecision(
            state: .calm,
            earcon: .none,
            shouldEnableRed: shouldEnableRed,
            tier1WeakSignal: tier1Weak
        )
    }

    private mutating func beginOrExtendStall(nowMs: Int64, minDurationMs: Int64, speakerTalking: Bool) {
        if !inActiveStallEpisode {
            inActiveStallEpisode = true
            stallStartMs = nowMs
            stallTimestampsMs.append(nowMs)
            pruneStallWindow(nowMs: nowMs)
        }
        let episodeDuration = max(minDurationMs, nowMs - (stallStartMs ?? nowMs))
        pendingRecoveryStallMs = max(pendingRecoveryStallMs, episodeDuration)
        if speakerTalking {
            speakerTalkedDuringStall = true
        }
    }

    private mutating func pruneStallWindow(nowMs: Int64) {
        let cutoff = nowMs - Self.stallsWindowMs
        stallTimestampsMs.removeAll { $0 < cutoff }
    }
}
