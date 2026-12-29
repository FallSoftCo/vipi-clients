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

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let rawIndex = try c.decode(Int.self, forKey: .index)
        let rawText = try c.decode(String.self, forKey: .text)
        let rawStartMs = try c.decode(Int64.self, forKey: .startMs)
        let rawDurationMs = try c.decode(Int64.self, forKey: .durationMs)
        let rawConfidence = try c.decodeIfPresent(Float.self, forKey: .confidence)

        guard rawIndex >= 0 else {
            throw DecodingError.dataCorruptedError(
                forKey: .index, in: c, debugDescription: "Segment index must be >= 0")
        }
        guard !rawText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw DecodingError.dataCorruptedError(
                forKey: .text, in: c, debugDescription: "Segment text must not be blank")
        }
        guard rawStartMs >= 0, rawStartMs <= VoiceTranscriptMetadata.vipiMaxVoiceDurationMs else {
            throw DecodingError.dataCorruptedError(
                forKey: .startMs, in: c, debugDescription: "Segment start_ms out of bounds")
        }
        guard rawDurationMs >= 0, rawDurationMs <= VoiceTranscriptMetadata.vipiMaxVoiceDurationMs else {
            throw DecodingError.dataCorruptedError(
                forKey: .durationMs, in: c, debugDescription: "Segment duration_ms out of bounds")
        }
        if let rawConfidence {
            guard rawConfidence.isFinite, rawConfidence >= 0, rawConfidence <= 1 else {
                throw DecodingError.dataCorruptedError(
                    forKey: .confidence, in: c, debugDescription: "Segment confidence must be in 0...1")
            }
        }

        self.index = rawIndex
        self.text = rawText
        self.startMs = rawStartMs
        self.durationMs = rawDurationMs
        self.confidence = rawConfidence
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
        self.audioDurationMs = min(max(0, audioDurationMs), Self.vipiMaxVoiceDurationMs)
        self.truncatedAtMs = truncatedAtMs.flatMap { $0 > 0 ? min($0, Self.vipiMaxVoiceDurationMs) : nil }
        self.segments = segments
        self.fullText = fullText
        self.generatedAtEpochMs = max(0, generatedAtEpochMs)
    }

    public var isTruncated: Bool {
        guard let truncatedAtMs else { return false }
        if truncatedAtMs >= Self.vipiMaxVoiceDurationMs {
            return audioDurationMs >= Self.vipiMaxVoiceDurationMs
        }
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

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let rawSchema = try c.decode(Int.self, forKey: .schema)
        let rawEngine = try c.decode(String.self, forKey: .engine)
        let rawLanguageCode = try c.decode(String.self, forKey: .languageCode)
        let rawLocaleIdentifier = try c.decode(String.self, forKey: .localeIdentifier)
        let rawAudioDurationMs = try c.decode(Int64.self, forKey: .audioDurationMs)
        let rawTruncatedAtMs = try c.decodeIfPresent(Int64.self, forKey: .truncatedAtMs)
        let rawSegments = try c.decode([VoiceTranscriptSegment].self, forKey: .segments)
        let rawFullText = try c.decode(String.self, forKey: .fullText)
        let rawGeneratedAtEpochMs = try c.decode(Int64.self, forKey: .generatedAtEpochMs)

        guard rawSchema == Self.currentSchema else {
            throw DecodingError.dataCorruptedError(
                forKey: .schema, in: c, debugDescription: "Unsupported transcript schema version")
        }
        guard !rawEngine.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw DecodingError.dataCorruptedError(
                forKey: .engine, in: c, debugDescription: "Transcript engine must not be blank")
        }
        guard !rawLanguageCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw DecodingError.dataCorruptedError(
                forKey: .languageCode, in: c, debugDescription: "Language code must not be blank")
        }
        guard !rawLocaleIdentifier.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw DecodingError.dataCorruptedError(
                forKey: .localeIdentifier, in: c, debugDescription: "Locale identifier must not be blank")
        }
        guard rawAudioDurationMs >= 0, rawAudioDurationMs <= Self.vipiMaxVoiceDurationMs else {
            throw DecodingError.dataCorruptedError(
                forKey: .audioDurationMs, in: c, debugDescription: "audio_duration_ms out of bounds")
        }
        if let rawTruncatedAtMs {
            guard rawTruncatedAtMs > 0, rawTruncatedAtMs <= Self.vipiMaxVoiceDurationMs else {
                throw DecodingError.dataCorruptedError(
                    forKey: .truncatedAtMs, in: c, debugDescription: "truncated_at_ms out of bounds")
            }
        }
        guard rawGeneratedAtEpochMs >= 0 else {
            throw DecodingError.dataCorruptedError(
                forKey: .generatedAtEpochMs, in: c, debugDescription: "generated_at_epoch_ms must be >= 0")
        }

        self.schema = rawSchema
        self.engine = rawEngine
        self.languageCode = rawLanguageCode
        self.localeIdentifier = rawLocaleIdentifier
        self.audioDurationMs = rawAudioDurationMs
        self.truncatedAtMs = rawTruncatedAtMs
        self.segments = rawSegments
        self.fullText = rawFullText
        self.generatedAtEpochMs = rawGeneratedAtEpochMs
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

/// Cross-platform sender-side short voice & walkie transcription policy shared between
/// the main app, Notification Service Extension, and core wire vector checks.
public enum VoiceNoteTranscriptCore: Sendable {
    public static let shortNotificationTranscriptMaxDurationMs: Int64 = 30_000
    public static let senderTranscriptBudgetSeconds: TimeInterval = 2.8
    public static let maxTranscriptPreviewChars: Int = 220

    private static func isBlockedBiDiOrFormatScalar(_ scalar: UnicodeScalar) -> Bool {
        let value = scalar.value
        if (0x202A...0x202E).contains(value)
            || (0x2066...0x2069).contains(value)
            || (0x200E...0x200F).contains(value)
            || value == 0x061C
        {
            return true
        }
        let category = scalar.properties.generalCategory
        return category == .control || category == .format
    }

    /// Strips control, format, and BiDi override/isolate scalars, collapses whitespace/newlines
    /// into single ASCII spaces, trims, and caps to `maxTranscriptPreviewChars` extended grapheme
    /// clusters (appending `"…"` if truncated). Returns `nil` if empty.
    public static func sanitizeTranscriptPreview(_ raw: String?) -> String? {
        guard let raw, !raw.isEmpty else { return nil }
        var normalized = String.UnicodeScalarView()
        normalized.reserveCapacity(raw.unicodeScalars.count)
        for scalar in raw.unicodeScalars {
            if scalar.properties.isWhitespace
                || scalar.value == 0x0A
                || scalar.value == 0x0D
                || scalar.value == 0x09
                || scalar.value == 0x0B
                || scalar.value == 0x0C
                || scalar.value == 0x85
                || scalar.value == 0x2028
                || scalar.value == 0x2029
            {
                normalized.append(" ")
            } else if isBlockedBiDiOrFormatScalar(scalar) {
                continue
            } else {
                normalized.append(scalar)
            }
        }
        let collapsed = String(normalized)
            .split(whereSeparator: { $0 == " " })
            .joined(separator: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !collapsed.isEmpty else { return nil }
        if collapsed.count > maxTranscriptPreviewChars {
            return String(collapsed.prefix(maxTranscriptPreviewChars - 1)) + "…"
        }
        return collapsed
    }

    /// Normalizes an optional BCP-47 transcript language hint (ASCII `[a-z0-9-]{2,16}`).
    public static func sanitizeTranscriptLanguage(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
        guard (2...16).contains(trimmed.count),
            trimmed.unicodeScalars.allSatisfy({ scalar in
                let v = scalar.value
                return (0x61...0x7A).contains(v) || (0x30...0x39).contains(v) || v == 0x2D
            })
        else { return nil }
        return trimmed
    }

    /// Formats a decrypted voice/walkie notification body using a sanitized transcript snippet
    /// when available, falling back to `fallback` otherwise.
    public static func formatVoiceNotificationBody(transcriptPreview: String?, fallback: String) -> String {
        guard let clean = sanitizeTranscriptPreview(transcriptPreview) else { return fallback }
        return "🎤 \"\(clean)\""
    }
}
