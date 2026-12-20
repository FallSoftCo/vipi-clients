import CryptoKit
import Foundation

/// Wire signal types carried inside 1:1 `ChatPayload.call_signal` (byte-for-byte Android parity).
public enum CallSignalType: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case offer = "offer"
    case answer = "answer"
    case ice = "ice"
    case ringing = "ringing"
    case busy = "busy"
    case hangup = "hangup"
    case iceRestart = "ice_restart"
    case instantClip = "instant_clip"
    case resumeLive = "resume_live"
}

/// Terminal call reason carried in `call_signal.reason` (exact Android parity).
public enum CallHangupReason: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case completed = "completed"
    case declined = "declined"
    case missed = "missed"
    case busy = "busy"
    case failed = "failed"
}

/// ICE candidate wire payload nested under `call_signal.ice`.
public struct IceCandidatePayload: Codable, Equatable, Hashable, Sendable {
    public static let maxCandidateUtf8Bytes = 2_048
    public static let maxSdpMidUtf8Bytes = 128
    public static let maxMLineIndex: Int32 = 64

    public let sdpMid: String?
    public let sdpMLineIndex: Int32
    public let candidate: String

    public init(sdpMid: String?, sdpMLineIndex: Int32, candidate: String) {
        self.sdpMid = sdpMid
        self.sdpMLineIndex = sdpMLineIndex
        self.candidate = candidate
    }

    private enum CodingKeys: String, CodingKey {
        case sdpMid = "sdp_mid"
        case sdpMLineIndex = "sdp_m_line_index"
        case candidate
    }

    public func validated() -> IceCandidatePayload? {
        let trimmedCandidate = candidate.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedCandidate.isEmpty,
            trimmedCandidate.utf8.count <= Self.maxCandidateUtf8Bytes,
            !trimmedCandidate.unicodeScalars.contains(where: CharacterSet.controlCharacters.contains),
            sdpMLineIndex >= 0,
            sdpMLineIndex <= Self.maxMLineIndex
        else { return nil }

        let cleanMid: String?
        if let sdpMid {
            let trimmed = sdpMid.trimmingCharacters(in: .whitespacesAndNewlines)
            guard trimmed.utf8.count <= Self.maxSdpMidUtf8Bytes,
                !trimmed.unicodeScalars.contains(where: CharacterSet.controlCharacters.contains)
            else { return nil }
            cleanMid = trimmed.isEmpty ? nil : trimmed
        } else {
            cleanMid = nil
        }

        return IceCandidatePayload(
            sdpMid: cleanMid,
            sdpMLineIndex: sdpMLineIndex,
            candidate: trimmedCandidate
        )
    }
}

/// Wire payload carried under `"call_signal"` inside 1:1 E2EE `ChatPayload`.
public struct CallSignalPayload: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let offerMaxAgeMs: Int64 = 45_000
    public static let maxFutureSkewMs: Int64 = 60_000
    public static let maxSdpUtf8Bytes = 24_576
    public static let maxClipBase64Bytes = 48_000
    public static let minClipDurationMs = 100
    public static let maxClipDurationMs = 30_000
    public static let allowedClipMimes: Set<String> = [
        "audio/mp4", "audio/aac", "audio/ogg", "audio/opus", "audio/webm"
    ]

    public let version: Int
    public let callID: String
    public let type: CallSignalType
    public let sentAtMs: Int64
    public let sdp: String?
    public let ice: IceCandidatePayload?
    public let reason: CallHangupReason?
    public let preRingWarm: Bool?
    public let clipID: String?
    public let clipDataBase64: String?
    public let clipDurationMs: Int?
    public let clipMime: String?

    public init(
        version: Int = CallSignalPayload.currentVersion,
        callID: String,
        type: CallSignalType,
        sentAtMs: Int64,
        sdp: String? = nil,
        ice: IceCandidatePayload? = nil,
        reason: CallHangupReason? = nil,
        preRingWarm: Bool? = nil,
        clipID: String? = nil,
        clipDataBase64: String? = nil,
        clipDurationMs: Int? = nil,
        clipMime: String? = nil
    ) {
        self.version = version
        self.callID = callID.lowercased()
        self.type = type
        self.sentAtMs = sentAtMs
        self.sdp = sdp
        self.ice = ice
        self.reason = reason
        self.preRingWarm = preRingWarm
        self.clipID = clipID?.lowercased()
        self.clipDataBase64 = clipDataBase64
        self.clipDurationMs = clipDurationMs
        self.clipMime = clipMime
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case callID = "call_id"
        case type
        case sentAtMs = "sent_at_ms"
        case sdp
        case ice
        case reason
        case preRingWarm = "pre_ring_warm"
        case clipID = "clip_id"
        case clipDataBase64 = "clip_data_b64"
        case clipDataBase64Alias = "clip_b64"
        case clipDurationMs = "clip_duration_ms"
        case clipMime = "clip_mime"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decode(Int.self, forKey: .version)
        callID = try c.decode(String.self, forKey: .callID).lowercased()
        type = try c.decode(CallSignalType.self, forKey: .type)
        sentAtMs = try c.decode(Int64.self, forKey: .sentAtMs)
        sdp = try c.decodeIfPresent(String.self, forKey: .sdp)
        ice = try c.decodeIfPresent(IceCandidatePayload.self, forKey: .ice)
        reason = try c.decodeIfPresent(CallHangupReason.self, forKey: .reason)
        preRingWarm = try c.decodeIfPresent(Bool.self, forKey: .preRingWarm)
        clipID = try c.decodeIfPresent(String.self, forKey: .clipID)?.lowercased()
        if c.contains(.clipDataBase64) {
            clipDataBase64 = try c.decodeIfPresent(String.self, forKey: .clipDataBase64)
        } else {
            clipDataBase64 = try c.decodeIfPresent(String.self, forKey: .clipDataBase64Alias)
        }
        clipDurationMs = try c.decodeIfPresent(Int.self, forKey: .clipDurationMs)
        clipMime = try c.decodeIfPresent(String.self, forKey: .clipMime)
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(version, forKey: .version)
        try c.encode(callID, forKey: .callID)
        try c.encode(type, forKey: .type)
        try c.encode(sentAtMs, forKey: .sentAtMs)
        try c.encodeIfPresent(sdp, forKey: .sdp)
        try c.encodeIfPresent(ice, forKey: .ice)
        try c.encodeIfPresent(reason, forKey: .reason)
        try c.encodeIfPresent(preRingWarm, forKey: .preRingWarm)
        try c.encodeIfPresent(clipID, forKey: .clipID)
        try c.encodeIfPresent(clipDataBase64, forKey: .clipDataBase64)
        try c.encodeIfPresent(clipDurationMs, forKey: .clipDurationMs)
        try c.encodeIfPresent(clipMime, forKey: .clipMime)
    }

    public var callUUID: UUID? { UUID(uuidString: callID) }

    /// Offers wake the peer via high-priority `"call"` urgency; hangup/busy use `"call_cancel"`
    /// while remaining silent (`silent: true`) to match backend `SendInput` validation.
    public var shouldSendSilently: Bool { type != .offer }

    /// Transport urgency hint for `POST /v1/messages` (`"call"` on outgoing offer,
    /// `"call_cancel"` on hangup/busy to stop ghost ringing on backgrounded peers).
    public var transportUrgency: String? {
        switch type {
        case .offer: return "call"
        case .hangup, .busy: return "call_cancel"
        default: return nil
        }
    }

    /// Staleness guard: incoming `offer` signals older than 45 seconds (or skewed >60s into the future) are ignored.
    public func isOfferStale(nowMs: Int64) -> Bool {
        guard type == .offer else { return false }
        let ageMs = nowMs - sentAtMs
        return ageMs > Self.offerMaxAgeMs || ageMs < -Self.maxFutureSkewMs
    }

    public func isOfferFresh(nowMs: Int64) -> Bool {
        type == .offer && !isOfferStale(nowMs: nowMs)
    }

    public func validated() -> CallSignalPayload? {
        guard version == Self.currentVersion,
            let uuid = UUID(uuidString: callID),
            sentAtMs > 0
        else { return nil }

        let canonicalID = uuid.uuidString.lowercased()

        let validatedSdp: String?
        if let sdp {
            guard SdpAudioPolicy.isValidSdp(sdp) else {
                return nil
            }
            validatedSdp = sdp
        } else {
            validatedSdp = nil
        }

        let validatedIce: IceCandidatePayload?
        if let ice {
            guard let clean = ice.validated() else { return nil }
            validatedIce = clean
        } else {
            validatedIce = nil
        }

        var validatedClipMime = clipMime
        switch type {
        case .offer, .answer, .iceRestart:
            guard validatedSdp != nil else { return nil }
        case .ice:
            guard validatedIce != nil else { return nil }
        case .ringing, .busy, .hangup, .resumeLive:
            break
        case .instantClip:
            let hasAnyClipField =
                clipID != nil || clipDataBase64 != nil || clipDurationMs != nil || clipMime != nil
            if !hasAnyClipField {
                // Mode-switch notification without embedded audio bytes (cross-platform Android parity).
                break
            }
            guard let clipID, UUID(uuidString: clipID) != nil,
                let clipDataBase64,
                !clipDataBase64.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                clipDataBase64.utf8.count <= Self.maxClipBase64Bytes,
                !clipDataBase64.unicodeScalars.contains(where: CharacterSet.controlCharacters.contains),
                let duration = clipDurationMs,
                (Self.minClipDurationMs...Self.maxClipDurationMs).contains(duration)
            else { return nil }
            if let clipMime {
                let normalized = clipMime.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                guard Self.allowedClipMimes.contains(normalized) else { return nil }
                validatedClipMime = normalized
            }
        }

        return CallSignalPayload(
            version: version,
            callID: canonicalID,
            type: type,
            sentAtMs: sentAtMs,
            sdp: validatedSdp,
            ice: validatedIce,
            reason: reason,
            preRingWarm: preRingWarm,
            clipID: clipID.flatMap { UUID(uuidString: $0)?.uuidString.lowercased() },
            clipDataBase64: clipDataBase64,
            clipDurationMs: clipDurationMs,
            clipMime: validatedClipMime
        )
    }

    public func fallbackText() -> String {
        switch type {
        case .offer: return "📞 Voice call"
        case .answer: return "📞 Call answered"
        case .ice: return "📞 Call connection update"
        case .ringing: return "📞 Ringing"
        case .busy: return "📞 Line busy"
        case .hangup:
            switch reason {
            case .missed: return "📞 Missed voice call"
            case .declined: return "📞 Declined voice call"
            case .busy: return "📞 Busy"
            case .failed: return "📞 Call ended"
            case .completed, .none: return "📞 Voice call ended"
            }
        case .iceRestart: return "📞 Reconnecting voice call"
        case .instantClip: return "📞 Instant voice clip"
        case .resumeLive: return "📞 Resuming voice call"
        }
    }

    public static func makeOffer(
        callID: UUID, sdp: String, sentAtMs: Int64, preRingWarm: Bool = true
    ) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .offer,
            sentAtMs: sentAtMs,
            sdp: sdp,
            preRingWarm: preRingWarm
        )
    }

    public static func makeAnswer(callID: UUID, sdp: String, sentAtMs: Int64) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .answer,
            sentAtMs: sentAtMs,
            sdp: sdp
        )
    }

    public static func makeIce(
        callID: UUID, candidate: IceCandidatePayload, sentAtMs: Int64
    ) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .ice,
            sentAtMs: sentAtMs,
            ice: candidate
        )
    }

    public static func makeRinging(
        callID: UUID, sentAtMs: Int64, preRingWarm: Bool = true
    ) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .ringing,
            sentAtMs: sentAtMs,
            preRingWarm: preRingWarm
        )
    }

    public static func makeBusy(callID: UUID, sentAtMs: Int64) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .busy,
            sentAtMs: sentAtMs,
            reason: .busy
        )
    }

    public static func makeHangup(
        callID: UUID, reason: CallHangupReason, sentAtMs: Int64
    ) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .hangup,
            sentAtMs: sentAtMs,
            reason: reason
        )
    }

    public static func makeIceRestart(callID: UUID, sdp: String, sentAtMs: Int64) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .iceRestart,
            sentAtMs: sentAtMs,
            sdp: sdp
        )
    }

    public static func makeInstantClipModeSwitch(
        callID: UUID,
        sentAtMs: Int64
    ) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .instantClip,
            sentAtMs: sentAtMs
        )
    }

    public static func makeResumeLive(callID: UUID, sentAtMs: Int64) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .resumeLive,
            sentAtMs: sentAtMs
        )
    }

    public static func makeInstantClip(
        callID: UUID,
        clipID: UUID = UUID(),
        audioData: Data,
        durationMs: Int,
        mime: String = "audio/mp4",
        sentAtMs: Int64
    ) -> CallSignalPayload {
        CallSignalPayload(
            callID: callID.uuidString.lowercased(),
            type: .instantClip,
            sentAtMs: sentAtMs,
            clipID: clipID.uuidString.lowercased(),
            clipDataBase64: audioData.base64EncodedString(),
            clipDurationMs: durationMs,
            clipMime: mime
        )
    }
}

/// Fault-tolerant wire wrapper so malformed or future `call_signal` JSON never drops valid messages.
public struct EncodedCallSignal: Codable, Equatable, Sendable {
    public let value: CallSignalPayload?

    public init(_ payload: CallSignalPayload) {
        self.value = payload
    }

    public init(from decoder: Decoder) throws {
        self.value = try? CallSignalPayload(from: decoder)
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Pure SDP audio policy for Opus In-Band FEC (`useinbandfec=1`, `ptime=20`),
/// dynamic RFC 2198 Audio Redundancy (`audio/red`) when loss > 3%, and DTLS fingerprint extraction.
public enum SdpAudioPolicy: Sendable {
    public static let defaultPtimeMs = 20
    public static let normalOpusBitrateBps = 32_000
    public static let redOpusBitrateBps = 48_000
    public static let resilientOpusBitrateBps = 14_000
    public static let redLossThresholdPercent = 3.0

    private static let dtlsAlgorithmOctetCount: [String: Int] = [
        "sha-256": 32,
        "sha-384": 48,
        "sha-512": 64
    ]

    /// Applies Opus In-Band FEC, packetization time (`ptime=20`), bitrate target (`48_000` with RED,
    /// `14_000` on weak signal without RED, `32_000` otherwise), and dynamic RFC 2198 RED.
    public static func applyAudioPolicy(
        _ sdp: String,
        enableRed: Bool = false,
        weakSignal: Bool = false
    ) -> String {
        let bitrate: Int
        if enableRed {
            bitrate = redOpusBitrateBps
        } else if weakSignal {
            bitrate = resilientOpusBitrateBps
        } else {
            bitrate = normalOpusBitrateBps
        }
        let withOpus = preferOpusFec(
            in: sdp,
            ptimeMs: defaultPtimeMs,
            maxAverageBitrateBps: bitrate,
            enableDtx: weakSignal
        )
        return applyDynamicRed(
            in: withOpus,
            packetLossPercent: enableRed ? redLossThresholdPercent + 1.0 : 0.0,
            lossThresholdPercent: redLossThresholdPercent
        )
    }

    /// Applies Opus In-Band FEC, packetization time (`ptime=20`), bitrate target, and dynamic RED
    /// when smoothed packet loss exceeds `3%` (or Tier-1 spotty fallback is engaged).
    public static func configureAudioSdp(
        _ sdp: String,
        packetLossPercent: Double = 0.0,
        spottyTier1: Bool = false
    ) -> String {
        let effectiveLoss = spottyTier1 ? max(packetLossPercent, redLossThresholdPercent + 1.0) : packetLossPercent
        return applyAudioPolicy(
            sdp,
            enableRed: effectiveLoss > redLossThresholdPercent,
            weakSignal: spottyTier1
        )
    }

    /// Ensures Opus `a=fmtp` sets `useinbandfec=1`, `minptime=10`, `maxaveragebitrate`, optional `usedtx=1`,
    /// and sets `a=ptime:<ptimeMs>` strictly after `i=`/`c=`/`b=`/`k=` lines in the `m=audio` section.
    public static func preferOpusFec(
        in sdp: String,
        ptimeMs: Int = defaultPtimeMs,
        maxAverageBitrateBps: Int = normalOpusBitrateBps,
        enableDtx: Bool = false
    ) -> String {
        let (rawLines, trailingNewline) = splitSdpLines(sdp)
        var lines = rawLines
        guard let audioStart = lines.firstIndex(where: { $0.hasPrefix("m=audio ") }) else {
            return sdp
        }
        let audioEnd =
            lines[(audioStart + 1)...].firstIndex(where: { $0.hasPrefix("m=") }) ?? lines.endIndex

        guard let opusPt = findPayloadType(codecName: "opus", in: lines[audioStart..<audioEnd]) else {
            return sdp
        }

        let fmtpPrefix = "a=fmtp:\(opusPt) "
        if let fmtpIndex = lines[audioStart..<audioEnd].firstIndex(where: { $0.hasPrefix(fmtpPrefix) }) {
            let existingParams = String(lines[fmtpIndex].dropFirst(fmtpPrefix.count))
            let updated = upsertFmtpParameters(
                existingParams,
                updates: [
                    ("minptime", "10"),
                    ("useinbandfec", "1"),
                    ("maxaveragebitrate", String(maxAverageBitrateBps))
                ] + (enableDtx ? [("usedtx", "1")] : [])
            )
            lines[fmtpIndex] = fmtpPrefix + updated
        } else if let rtpmapIndex = lines[audioStart..<audioEnd].firstIndex(where: {
            $0.hasPrefix("a=rtpmap:\(opusPt) ")
        }) {
            var params = "minptime=10;useinbandfec=1;maxaveragebitrate=\(maxAverageBitrateBps)"
            if enableDtx { params += ";usedtx=1" }
            lines.insert("a=fmtp:\(opusPt) \(params)", at: rtpmapIndex + 1)
        }

        let refreshedAudioEnd =
            lines[(audioStart + 1)...].firstIndex(where: { $0.hasPrefix("m=") }) ?? lines.endIndex
        let ptimeLine = "a=ptime:\(max(10, ptimeMs))"
        // RFC 4566 §5: attribute (`a=`) lines MUST follow `m=`, `i=`, `c=`, `b=`, `k=` lines.
        var lastMediaHeaderIdx = audioStart
        for idx in (audioStart + 1)..<refreshedAudioEnd {
            let line = lines[idx]
            if line.hasPrefix("i=") || line.hasPrefix("c=") || line.hasPrefix("b=") || line.hasPrefix("k=") {
                lastMediaHeaderIdx = idx
            }
        }
        if let existingPtime = lines[audioStart..<refreshedAudioEnd].firstIndex(where: { $0.hasPrefix("a=ptime:") }) {
            if existingPtime > lastMediaHeaderIdx {
                lines[existingPtime] = ptimeLine
            } else {
                lines.remove(at: existingPtime)
                lines.insert(ptimeLine, at: lastMediaHeaderIdx)
            }
        } else {
            lines.insert(ptimeLine, at: lastMediaHeaderIdx + 1)
        }

        return joinSdpLines(lines, trailingNewline: trailingNewline)
    }

    /// Dynamically prioritizes RFC 2198 `audio/red` (wrapping Opus) immediately ahead of Opus when
    /// `packetLossPercent > lossThresholdPercent`, or restores Opus-first ordering on clean links.
    public static func applyDynamicRed(
        in sdp: String,
        packetLossPercent: Double,
        lossThresholdPercent: Double = redLossThresholdPercent
    ) -> String {
        let (rawLines, trailingNewline) = splitSdpLines(sdp)
        var lines = rawLines
        guard let audioStart = lines.firstIndex(where: { $0.hasPrefix("m=audio ") }) else {
            return sdp
        }
        let audioEnd =
            lines[(audioStart + 1)...].firstIndex(where: { $0.hasPrefix("m=") }) ?? lines.endIndex

        guard let opusPt = findPayloadType(codecName: "opus", in: lines[audioStart..<audioEnd]) else {
            return sdp
        }

        let enableRed = packetLossPercent > lossThresholdPercent
        var parts = lines[audioStart].split(separator: " ").map(String.init)
        guard parts.count >= 4 else { return sdp }
        let header = Array(parts.prefix(3))
        var payloads = Array(parts.dropFirst(3))

        var redPt = findPayloadType(codecName: "red", in: lines[audioStart..<audioEnd])

        if enableRed {
            if redPt == nil {
                let used = Set(payloads.compactMap(Int.init))
                let chosen = chooseFreeDynamicPayloadType(excluding: used)
                redPt = chosen
                let insertPos = payloads.firstIndex(of: opusPt) ?? 0
                payloads.insert(chosen, at: insertPos)
                if let opusRtpmapIdx = lines[audioStart..<audioEnd].firstIndex(where: {
                    $0.hasPrefix("a=rtpmap:\(opusPt) ")
                }) {
                    lines.insert("a=fmtp:\(chosen) \(opusPt)/\(opusPt)", at: opusRtpmapIdx)
                    lines.insert("a=rtpmap:\(chosen) red/48000/2", at: opusRtpmapIdx)
                }
            } else if let existingRed = redPt {
                payloads.removeAll { $0 == existingRed }
                let insertPos = payloads.firstIndex(of: opusPt) ?? 0
                payloads.insert(existingRed, at: insertPos)
                let redFmtpPrefix = "a=fmtp:\(existingRed) "
                let currentEnd =
                    lines[(audioStart + 1)...].firstIndex(where: { $0.hasPrefix("m=") }) ?? lines.endIndex
                if let fmtpIdx = lines[audioStart..<currentEnd].firstIndex(where: { $0.hasPrefix(redFmtpPrefix) }) {
                    lines[fmtpIdx] = "a=fmtp:\(existingRed) \(opusPt)/\(opusPt)"
                } else if let rtpmapIdx = lines[audioStart..<currentEnd].firstIndex(where: {
                    $0.hasPrefix("a=rtpmap:\(existingRed) ")
                }) {
                    lines.insert("a=fmtp:\(existingRed) \(opusPt)/\(opusPt)", at: rtpmapIdx + 1)
                }
            }
        } else {
            payloads.removeAll { $0 == opusPt }
            payloads.insert(opusPt, at: 0)
        }

        parts = header + payloads
        lines[audioStart] = parts.joined(separator: " ")
        return joinSdpLines(lines, trailingNewline: trailingNewline)
    }

    /// Extracts all valid RFC 4572 DTLS-SRTP fingerprints from an SDP description, enforcing exact
    /// octet counts for `sha-256` (32), `sha-384` (48), and `sha-512` (64).
    public static func extractAllDtlsFingerprints(from sdp: String) -> [(algorithm: String, value: String)] {
        let (lines, _) = splitSdpLines(sdp)
        var results: [(algorithm: String, value: String)] = []
        for line in lines where line.hasPrefix("a=fingerprint:") {
            let value = String(line.dropFirst("a=fingerprint:".count)).trimmingCharacters(in: .whitespacesAndNewlines)
            let comps = value.split(separator: " ", maxSplits: 1).map(String.init)
            guard comps.count == 2 else { continue }
            let alg = comps[0].lowercased()
            guard let expectedOctets = dtlsAlgorithmOctetCount[alg],
                let normalized = normalizeFingerprintValue(comps[1], expectedOctets: expectedOctets)
            else { continue }
            results.append((algorithm: alg, value: normalized))
        }
        return results
    }

    /// Extracts normalized RFC 4572 DTLS-SRTP fingerprint (`a=fingerprint:<alg> <HEX>`) from an SDP description,
    /// preferring `sha-256` when multiple valid fingerprints are present and enforcing exact octet counts for
    /// `sha-256` (32), `sha-384` (48), and `sha-512` (64).
    public static func extractDtlsFingerprint(from sdp: String) -> String? {
        let fingerprints = extractAllDtlsFingerprints(from: sdp)
        guard let chosen = fingerprints.first(where: { $0.algorithm == "sha-256" }) ?? fingerprints.first else {
            return nil
        }
        return "\(chosen.algorithm) \(chosen.value)"
    }

    /// Canonical normalized DTLS fingerprint hex value (`XX:XX:...` uppercase), preferring `sha-256`
    /// when multiple fingerprints are present in the SDP.
    public static func normalizedDtlsFingerprint(from sdp: String) -> String? {
        let fingerprints = extractAllDtlsFingerprints(from: sdp)
        return (fingerprints.first(where: { $0.algorithm == "sha-256" }) ?? fingerprints.first)?.value
    }

    /// Normalizes a raw colon-separated hex DTLS fingerprint (`32`, `48`, or `64` hex octets) to
    /// uppercase canonical form, or returns `nil` if malformed.
    public static func normalizeFingerprintValue(_ raw: String, expectedOctets: Int? = nil) -> String? {
        let hex = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard !hex.isEmpty else { return nil }
        let octets = hex.split(separator: ":", omittingEmptySubsequences: false)
        if let expectedOctets {
            guard octets.count == expectedOctets else { return nil }
        } else {
            guard octets.count == 32 || octets.count == 48 || octets.count == 64 else { return nil }
        }
        guard
            octets.allSatisfy({ octet in
                octet.count == 2
                    && octet.unicodeScalars.allSatisfy { s in
                        (s.value >= 0x30 && s.value <= 0x39) || (s.value >= 0x41 && s.value <= 0x46)
                    }
            })
        else { return nil }
        return octets.joined(separator: ":")
    }

    /// Compact 4-byte hex prefix (`XX:XX:XX:XX`) for pre-answer in-call E2EE verification UI.
    public static func shortFingerprintPrefix(from sdp: String) -> String? {
        guard let fp = normalizedDtlsFingerprint(from: sdp) else { return nil }
        let bytes = fp.split(separator: ":").prefix(4)
        guard bytes.count == 4 else { return nil }
        return bytes.joined(separator: ":")
    }

    /// Symmetric 4-byte call SAS code (`XX:XX:XX:XX`) derived identically on caller and callee from
    /// both endpoints' normalized DTLS fingerprints: `SHA-256(min(fpA, fpB) + "|" + max(fpA, fpB))`
    /// formatted as the first 4 uppercase hex octets (byte-for-byte Android parity).
    public static func symmetricPairSas(_ fingerprintA: String, _ fingerprintB: String) -> String? {
        guard let normA = normalizeFingerprintValue(fingerprintA),
            let normB = normalizeFingerprintValue(fingerprintB)
        else { return nil }
        let (first, second) =
            normA.utf8.lexicographicallyPrecedes(normB.utf8) ? (normA, normB) : (normB, normA)
        let digest = Array(SHA256.hash(data: Data("\(first)|\(second)".utf8)))
        return digest.prefix(4).map { String(format: "%02X", $0) }.joined(separator: ":")
    }

    /// Computes `symmetricPairSas` directly from local and remote SDPs when both carry valid DTLS
    /// fingerprints.
    public static func symmetricPairSas(localSdp: String, remoteSdp: String) -> String? {
        guard let localFp = normalizedDtlsFingerprint(from: localSdp),
            let remoteFp = normalizedDtlsFingerprint(from: remoteSdp)
        else { return nil }
        return symmetricPairSas(localFp, remoteFp)
    }

    /// Resolves the 4-byte SAS display code for a call: symmetric pair SAS once both local and
    /// remote fingerprints are known, falling back to the 4-byte prefix of `remote ?? local` during
    /// pre-answer dialing/ringing.
    public static func resolveCallSasPrefix(localFingerprint: String?, remoteFingerprint: String?) -> String? {
        let localNorm = localFingerprint.flatMap { normalizeFingerprintValue($0) }
        let remoteNorm = remoteFingerprint.flatMap { normalizeFingerprintValue($0) }
        if let localNorm, let remoteNorm {
            return symmetricPairSas(localNorm, remoteNorm)
        }
        guard let fallback = remoteNorm ?? localNorm else { return nil }
        let octets = fallback.split(separator: ":").prefix(4)
        guard octets.count == 4 else { return nil }
        return octets.joined(separator: ":")
    }

    public static func isValidSdp(_ sdp: String) -> Bool {
        !sdp.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && sdp.utf8.count <= CallSignalPayload.maxSdpUtf8Bytes
            && sdp.unicodeScalars.allSatisfy {
                $0 == "\r" || $0 == "\n" || !CharacterSet.controlCharacters.contains($0)
            }
    }

    public static func hasValidDtlsFingerprint(in sdp: String) -> Bool {
        let (lines, _) = splitSdpLines(sdp)
        var hasAudio = false
        var hasIceUfrag = false
        var hasIcePwd = false
        for line in lines {
            if line.hasPrefix("m=audio ") {
                hasAudio = true
            } else if line.hasPrefix("a=ice-ufrag:"),
                !line.dropFirst("a=ice-ufrag:".count).trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            {
                hasIceUfrag = true
            } else if line.hasPrefix("a=ice-pwd:"),
                !line.dropFirst("a=ice-pwd:".count).trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            {
                hasIcePwd = true
            }
        }
        return hasAudio && hasIceUfrag && hasIcePwd && extractDtlsFingerprint(from: sdp) != nil
    }

    /// Extracts the first `a=ice-ufrag:` token from an SDP payload (trimmed), or `nil` if absent.
    public static func extractIceUfrag(from sdp: String) -> String? {
        let (lines, _) = splitSdpLines(sdp)
        for line in lines where line.hasPrefix("a=ice-ufrag:") {
            let value = String(line.dropFirst("a=ice-ufrag:".count))
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if !value.isEmpty {
                return value
            }
        }
        return nil
    }

    private static func splitSdpLines(_ sdp: String) -> ([String], Bool) {
        let normalized = sdp.replacingOccurrences(of: "\r\n", with: "\n")
        let trailingNewline = normalized.hasSuffix("\n")
        var lines = normalized.components(separatedBy: "\n")
        if trailingNewline && lines.last == "" {
            lines.removeLast()
        }
        return (lines, trailingNewline)
    }

    private static func joinSdpLines(_ lines: [String], trailingNewline: Bool) -> String {
        let body = lines.joined(separator: "\r\n")
        return trailingNewline ? body + "\r\n" : body
    }

    private static func findPayloadType(codecName: String, in section: ArraySlice<String>) -> String? {
        let needle = codecName.lowercased() + "/"
        for line in section where line.hasPrefix("a=rtpmap:") {
            let body = line.dropFirst("a=rtpmap:".count)
            let parts = body.split(separator: " ", maxSplits: 1)
            guard parts.count == 2 else { continue }
            if parts[1].lowercased().hasPrefix(needle) {
                return String(parts[0])
            }
        }
        return nil
    }

    private static func upsertFmtpParameters(_ raw: String, updates: [(String, String)]) -> String {
        var order: [String] = []
        var map: [String: String] = [:]
        for entry in raw.split(separator: ";") {
            let trimmed = entry.trimmingCharacters(in: .whitespaces)
            guard !trimmed.isEmpty else { continue }
            if let eq = trimmed.firstIndex(of: "=") {
                let key = String(trimmed[..<eq]).trimmingCharacters(in: .whitespaces)
                let val = String(trimmed[trimmed.index(after: eq)...]).trimmingCharacters(in: .whitespaces)
                if map[key] == nil { order.append(key) }
                map[key] = val
            } else if map[trimmed] == nil {
                order.append(trimmed)
                map[trimmed] = ""
            }
        }
        for (key, value) in updates {
            if map[key] == nil { order.append(key) }
            map[key] = value
        }
        return order.map { key in
            let value = map[key] ?? ""
            return value.isEmpty ? key : "\(key)=\(value)"
        }.joined(separator: ";")
    }

    private static func chooseFreeDynamicPayloadType(excluding used: Set<Int>) -> String {
        if !used.contains(63) { return "63" }
        for pt in 96...127 where !used.contains(pt) {
            return String(pt)
        }
        for pt in 64...95 where !used.contains(pt) {
            return String(pt)
        }
        return "63"
    }
}

/// Deterministic lifecycle state for a 1:1 E2EE voice call.
public enum CallSessionState: Equatable, Hashable, Sendable {
    case idle
    case outgoingDialing
    case incomingRinging
    case connecting
    case connected
    case reconnecting
    case instantClips
    case ended(CallHangupReason)

    public var isActive: Bool {
        switch self {
        case .outgoingDialing, .incomingRinging, .connecting, .connected, .reconnecting, .instantClips:
            return true
        case .idle, .ended:
            return false
        }
    }

    public var isTerminal: Bool {
        if case .ended = self { return true }
        return false
    }
}

public enum CallSessionEvent: Equatable, Sendable {
    case startOutgoing(callID: UUID)
    case receiveOffer(callID: UUID, preRingWarm: Bool)
    case receiveRinging
    case localAnswer
    case receiveAnswer
    case mediaConnected
    case networkHandoffStarted
    case mediaReconnected
    case enterInstantClips
    case resumeLiveAudio
    case end(CallHangupReason)
}

/// Pure state machine guaranteeing the Pre-Ring ICE Warm-Up invariant:
/// during `.incomingRinging`, ICE/DTLS warms up while `microphoneEnabled` and
/// `remotePlayoutEnabled` remain strictly `false` until `.localAnswer`.
public struct CallSessionStateMachine: Equatable, Sendable {
    public private(set) var state: CallSessionState = .idle
    public private(set) var callID: UUID?
    public private(set) var isOutgoing = false
    public private(set) var isPreRingWarm = false
    public private(set) var microphoneEnabled = false
    public private(set) var remotePlayoutEnabled = false

    public init() {}

    @discardableResult
    public mutating func apply(_ event: CallSessionEvent) -> Bool {
        switch event {
        case .startOutgoing(let id):
            guard state == .idle || state.isTerminal else { return false }
            callID = id
            isOutgoing = true
            isPreRingWarm = false
            microphoneEnabled = true
            remotePlayoutEnabled = true
            state = .outgoingDialing
            return true

        case .receiveOffer(let id, let preRingWarm):
            guard state == .idle || state.isTerminal else { return false }
            callID = id
            isOutgoing = false
            isPreRingWarm = preRingWarm
            // Pre-Ring ICE Warm-Up invariant: mic & remote playout stay strictly OFF until Answer.
            microphoneEnabled = false
            remotePlayoutEnabled = false
            state = .incomingRinging
            return true

        case .receiveRinging:
            guard state == .outgoingDialing else { return false }
            return true

        case .localAnswer:
            guard state == .incomingRinging else { return false }
            microphoneEnabled = true
            remotePlayoutEnabled = true
            state = .connecting
            return true

        case .receiveAnswer:
            guard state == .outgoingDialing else { return false }
            state = .connecting
            return true

        case .mediaConnected:
            guard state == .connecting || state == .outgoingDialing else { return false }
            microphoneEnabled = true
            remotePlayoutEnabled = true
            state = .connected
            return true

        case .networkHandoffStarted:
            guard state == .connected || state == .connecting else { return false }
            state = .reconnecting
            return true

        case .mediaReconnected:
            guard state == .reconnecting || state == .connecting else { return false }
            state = .connected
            return true

        case .enterInstantClips:
            guard state == .connected || state == .reconnecting || state == .connecting else { return false }
            microphoneEnabled = false
            remotePlayoutEnabled = true
            state = .instantClips
            return true

        case .resumeLiveAudio:
            guard state == .instantClips else { return false }
            microphoneEnabled = true
            remotePlayoutEnabled = true
            state = .connected
            return true

        case .end(let reason):
            guard state != .idle, !state.isTerminal else { return false }
            microphoneEnabled = false
            remotePlayoutEnabled = false
            isPreRingWarm = false
            state = .ended(reason)
            return true
        }
    }

    public mutating func reset() {
        self = CallSessionStateMachine()
    }

    /// RFC 8829 Perfect Negotiation tiebreaker: lexicographically lower UUID acts as polite peer.
    public static func isPolitePeer(localUserID: UUID, peerUserID: UUID) -> Bool {
        localUserID.uuidString.lowercased() < peerUserID.uuidString.lowercased()
    }
}
