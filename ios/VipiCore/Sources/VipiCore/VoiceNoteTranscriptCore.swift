import Foundation

/// Fail-closed reason explaining why strictly on-device voice note transcription cannot run.
///
/// There is never a network fallback: audio bytes remain strictly on the device.
public enum VoiceTranscriptUnavailableReason: String, Codable, Equatable, Hashable, Sendable {
    case osUnsupported
    case languageUnsupported
    case offlineAssetMissing
    case permissionDenied
    case engineDisabled
    case formatUnsupported
    case featureDisabled
    case untrustedPeer
}

/// Fail-closed capability state evaluated before offering or running voice transcription.
public enum VoiceTranscriptCapability: Equatable, Hashable, Sendable {
    case availableOffline(engine: String, localeIdentifier: String, maxAudioDurationMs: Int64?)
    case unavailable(reason: VoiceTranscriptUnavailableReason)

    public var isAvailable: Bool {
        if case .availableOffline = self { return true }
        return false
    }
}

/// Single time-aligned word or phrase segment inside an offline voice note transcript.
public struct VoiceTranscriptSegment: Codable, Equatable, Hashable, Sendable {
    public let index: Int
    public let text: String
    public let startMs: Int64
    public let durationMs: Int64
    public let confidence: Float?

    public init(
        index: Int,
        text: String,
        startMs: Int64,
        durationMs: Int64,
        confidence: Float? = nil
    ) {
        self.index = max(0, index)
        self.text = text
        self.startMs = max(0, startMs)
        self.durationMs = max(0, durationMs)
        if let confidence, confidence.isFinite {
            self.confidence = min(max(confidence, 0), 1)
        } else {
            self.confidence = nil
        }
    }

    public var endMs: Int64 { startMs + durationMs }

    private enum CodingKeys: String, CodingKey {
        case index, text
        case startMs = "start_ms"
        case durationMs = "duration_ms"
        case confidence
    }
}

/// Versioned encrypted-at-rest transcript record for one voice note attachment.
public struct VoiceTranscriptMetadata: Codable, Equatable, Sendable {
    public static let currentSchema = 1
    public static let engineAppleSpeechTranscriber = "apple-speech-transcriber-v1"
    public static let vipiMaxVoiceDurationMs: Int64 = 180_000

    public let schema: Int
    public let engine: String
    public let languageCode: String
    public let localeIdentifier: String
    public let audioDurationMs: Int64
    public let truncatedAtMs: Int64?
    public let segments: [VoiceTranscriptSegment]
    public let fullText: String
    public let generatedAtEpochMs: Int64

    public init(
        schema: Int = VoiceTranscriptMetadata.currentSchema,
        engine: String,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64,
        truncatedAtMs: Int64? = nil,
        segments: [VoiceTranscriptSegment],
        fullText: String,
        generatedAtEpochMs: Int64
    ) {
        self.schema = schema
        self.engine = engine
        self.languageCode = languageCode
        self.localeIdentifier = localeIdentifier
        self.audioDurationMs = max(0, audioDurationMs)
        self.truncatedAtMs = truncatedAtMs.flatMap { $0 > 0 ? $0 : nil }
        self.segments = segments
        self.fullText = fullText
        self.generatedAtEpochMs = max(0, generatedAtEpochMs)
    }

    public var isTruncated: Bool {
        guard let truncatedAtMs else { return false }
        return audioDurationMs > truncatedAtMs + 500
    }

    private enum CodingKeys: String, CodingKey {
        case schema, engine
        case languageCode = "language_code"
        case localeIdentifier = "locale_identifier"
        case audioDurationMs = "audio_duration_ms"
        case truncatedAtMs = "truncated_at_ms"
        case segments
        case fullText = "full_text"
        case generatedAtEpochMs = "generated_at_epoch_ms"
    }
}

/// Deterministic timestamp-to-segment synchronization for live voice note caption highlighting.
public enum VoiceTranscriptSync {
    public static func activeSegmentIndex(
        segments: [VoiceTranscriptSegment],
        elapsedMs: Int64,
        leadToleranceMs: Int64 = 30,
        gapBridgeMs: Int64 = 140
    ) -> Int? {
        guard !segments.isEmpty, elapsedMs >= 0 else { return nil }
        let firstStart = segments[0].startMs
        if elapsedMs + leadToleranceMs < firstStart { return nil }
        if elapsedMs < firstStart { return 0 }

        var activeMatch: Int?
        var priorSegmentIndex: Int?
        for idx in segments.indices {
            let seg = segments[idx]
            let start = seg.startMs
            let end = max(seg.startMs, seg.endMs)
            if elapsedMs >= start && elapsedMs <= end {
                activeMatch = idx
            }
            if seg.startMs <= elapsedMs {
                priorSegmentIndex = idx
            } else {
                break
            }
        }
        if let activeMatch { return activeMatch }

        guard let priorIdx = priorSegmentIndex else { return nil }
        let prior = segments[priorIdx]
        let gapAfterPrior = elapsedMs - prior.endMs
        if gapAfterPrior >= 0 && gapAfterPrior <= gapBridgeMs {
            return priorIdx
        }
        return nil
    }

    public static func progressFraction(elapsedMs: Int64, totalDurationMs: Int64) -> Double {
        guard totalDurationMs > 0 else { return 0 }
        return min(1.0, max(0.0, Double(elapsedMs) / Double(totalDurationMs)))
    }
}

/// Pure Foundation capability evaluator and measured iOS 26+ `SpeechTranscriber` catalog bounds.
public enum VoiceTranscriptCatalog {
    /// Exact 9 Vipi base languages verified on iOS 26 `SpeechTranscriber`
    /// (`SpeechTranscriber.supportedLocales`), strictly intersected with live runtime locales.
    public static let appleSpeechTranscriberBaseLanguages: Set<String> = [
        "de", "en", "es", "fr", "it", "ja", "ko", "pt", "zh"
    ]

    public static func canonicalBaseCode(_ tag: String) -> String {
        let trimmed = tag.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
        let base = String(trimmed.split(separator: "-").first ?? "")
        switch base {
        case "nb", "nn": return "no"
        case "iw": return "he"
        case "in": return "id"
        case "fil": return "tl"
        case "cmn": return "zh"
        default: return base
        }
    }

    /// Returns whether adjacent timed transcript runs should be separated by ASCII spaces.
    public static func usesSpacesBetweenSegments(languageCode: String) -> Bool {
        let base = canonicalBaseCode(languageCode)
        return base != "ja" && base != "zh"
    }

    /// Intersects live `SpeechTranscriber.supportedLocales` with Vipi's verified offline allowlist
    /// (`de, en, es, fr, it, ja, ko, pt, zh`), normalizing locale separators to `-`.
    public static func verifiedAppleSpeechTranscriberLocales(from liveLocales: [String]) -> [String] {
        liveLocales.compactMap { raw in
            let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                .replacingOccurrences(of: "_", with: "-")
            let base = canonicalBaseCode(normalized)
            guard !base.isEmpty, appleSpeechTranscriberBaseLanguages.contains(base) else {
                return nil
            }
            return normalized
        }
    }

    /// Evaluates iOS 26+ `SpeechTranscriber` capability fail-closed.
    ///
    /// Never trusts `supportedLocale(equivalentTo:)` alone: requires membership in both the
    /// verified 9-language Vipi allowlist (`de, en, es, fr, it, ja, ko, pt, zh`) and live
    /// `SpeechTranscriber.supportedLocales`, plus an installed offline asset in `installedLocales`.
    public static func evaluateAppleSpeechTranscriberCapability(
        languageCode: String,
        isTranscriberAvailable: Bool,
        supportedLocales: [String],
        installedLocales: [String]
    ) -> VoiceTranscriptCapability {
        guard isTranscriberAvailable else {
            return .unavailable(reason: .osUnsupported)
        }
        let targetBase = canonicalBaseCode(languageCode)
        guard !targetBase.isEmpty, appleSpeechTranscriberBaseLanguages.contains(targetBase) else {
            return .unavailable(reason: .languageUnsupported)
        }
        let verifiedSupported = verifiedAppleSpeechTranscriberLocales(from: supportedLocales)
        guard let supportedMatch = findBestMatchingLocale(targetBase: targetBase, locales: verifiedSupported) else {
            return .unavailable(reason: .languageUnsupported)
        }
        let verifiedInstalled = verifiedAppleSpeechTranscriberLocales(from: installedLocales)
        guard let installedMatch = findBestMatchingLocale(targetBase: targetBase, locales: verifiedInstalled) else {
            return .unavailable(reason: .offlineAssetMissing)
        }
        return .availableOffline(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            localeIdentifier: installedMatch.isEmpty ? supportedMatch : installedMatch,
            maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
        )
    }

    public static func findBestMatchingLocale(targetBase: String, locales: [String]) -> String? {
        let normalizedTarget = canonicalBaseCode(targetBase)
        guard !normalizedTarget.isEmpty else { return nil }
        let preferredMap: [String: String] = [
            "en": "en-US",
            "es": "es-ES",
            "fr": "fr-FR",
            "de": "de-DE",
            "it": "it-IT",
            "pt": "pt-BR",
            "ja": "ja-JP",
            "ko": "ko-KR",
            "zh": "zh-CN",
            "ar": "ar-SA",
            "no": "nb-NO"
        ]
        let normalized = locales.map { $0.replacingOccurrences(of: "_", with: "-") }
        if let preferred = preferredMap[normalizedTarget],
            let exact = normalized.first(where: { $0.caseInsensitiveCompare(preferred) == .orderedSame })
        {
            return exact
        }
        return normalized.first(where: { canonicalBaseCode($0) == normalizedTarget })
    }
}
