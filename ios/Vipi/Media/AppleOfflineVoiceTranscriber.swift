import AVFoundation
import CoreMedia
import Foundation
import VipiCore

#if canImport(Speech)
import Speech
#endif

protocol VoiceNoteTranscriptEngine: Sendable {
    func capability(for languageCode: String) async -> VoiceTranscriptCapability
    func transcribe(
        audioURL: URL,
        languageCode: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata
    func transcribeResolved(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata
}

extension VoiceNoteTranscriptEngine {
    func transcribeResolved(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        try await transcribe(
            audioURL: audioURL,
            languageCode: languageCode,
            audioDurationMs: audioDurationMs
        )
    }
}

/// Ownership: Strictly offline iOS 26+ Apple Speech transcription adapter (`SpeechTranscriber` +
/// `SpeechAnalyzer`) for voice note captions.
/// Threading: Stateless `Sendable` struct whose async methods run off `@MainActor` and cancel
/// child result collectors cleanly on task cancellation.
/// Security: Strictly fail-closed with zero network upload, zero Siri/TCC authorization prompt,
/// and zero legacy `SFSpeechRecognizer` fallback. Only runs when iOS 26+ `SpeechTranscriber` is
/// available, the language intersects Vipi's 9 verified offline languages
/// (`de, en, es, fr, it, ja, ko, pt, zh`) with live `SpeechTranscriber.supportedLocales`, and
/// the offline model asset is already `.installed`.
struct AppleOfflineVoiceTranscriber: VoiceNoteTranscriptEngine {
    enum Failure: LocalizedError, Equatable {
        case timedOut

        var errorDescription: String? {
            switch self {
            case .timedOut:
                return String(localized: "Captions unavailable offline.")
            }
        }
    }

    static func transcriptionTimeoutSeconds(forAudioDurationMs durationMs: Int64) -> TimeInterval {
        let clampedSeconds =
            Double(min(max(durationMs, 0), VoiceTranscriptMetadata.vipiMaxVoiceDurationMs)) / 1000.0
        return min(max(clampedSeconds * 0.75 + 25.0, 25.0), 160.0)
    }

    static func safeTimeMilliseconds(_ time: CMTime) -> Int64 {
        let seconds = CMTimeGetSeconds(time)
        guard seconds.isFinite else { return 0 }
        let millis = (seconds * 1000.0).rounded()
        guard millis.isFinite else { return 0 }
        if millis <= 0 { return 0 }
        let maxAllowed = Double(Int64.max / 2)
        if millis >= maxAllowed { return Int64.max / 2 }
        return Int64(millis)
    }

    static func clampSegments(
        _ segments: [VoiceTranscriptSegment],
        audioDurationMs: Int64,
        maxDurationMs: Int64 = VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
    ) -> (segments: [VoiceTranscriptSegment], truncatedAtMs: Int64?) {
        let cap = max(1, maxDurationMs)
        var clamped: [VoiceTranscriptSegment] = []
        clamped.reserveCapacity(segments.count)
        var truncated = audioDurationMs > cap
        for seg in segments {
            guard seg.startMs < cap else {
                truncated = true
                continue
            }
            let maxAllowedDuration = cap - seg.startMs
            let nextDuration: Int64
            if seg.durationMs > maxAllowedDuration {
                nextDuration = maxAllowedDuration
                truncated = true
            } else {
                nextDuration = seg.durationMs
            }
            clamped.append(
                VoiceTranscriptSegment(
                    index: clamped.count,
                    text: seg.text,
                    startMs: seg.startMs,
                    durationMs: nextDuration,
                    confidence: seg.confidence
                )
            )
        }
        return (clamped, truncated ? cap : nil)
    }

    func capability(for languageCode: String) async -> VoiceTranscriptCapability {
        #if canImport(Speech)
        if #available(iOS 26.0, *) {
            guard SpeechTranscriber.isAvailable else {
                return .unavailable(reason: .osUnsupported)
            }
            let supported = await SpeechTranscriber.supportedLocales.map(\.identifier)
            let installed = await SpeechTranscriber.installedLocales.map(\.identifier)
            return VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: languageCode,
                isTranscriberAvailable: true,
                supportedLocales: supported,
                installedLocales: installed
            )
        }
        return .unavailable(reason: .osUnsupported)
        #else
        return .unavailable(reason: .osUnsupported)
        #endif
    }

    func transcribe(
        audioURL: URL,
        languageCode: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        #if canImport(Speech)
        if #available(iOS 26.0, *) {
            let cap = await capability(for: languageCode)
            guard case .availableOffline(_, let localeID, _) = cap else {
                throw MediaCryptography.Failure.invalidFile
            }
            return try await transcribeResolved(
                audioURL: audioURL,
                languageCode: languageCode,
                localeIdentifier: localeID,
                audioDurationMs: audioDurationMs
            )
        }
        throw MediaCryptography.Failure.invalidFile
        #else
        throw MediaCryptography.Failure.invalidFile
        #endif
    }

    func transcribeResolved(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        #if canImport(Speech)
        if #available(iOS 26.0, *) {
            return try await transcribeWithSpeechAnalyzer(
                audioURL: audioURL,
                languageCode: languageCode,
                localeIdentifier: localeIdentifier,
                audioDurationMs: audioDurationMs
            )
        }
        throw MediaCryptography.Failure.invalidFile
        #else
        throw MediaCryptography.Failure.invalidFile
        #endif
    }

    #if canImport(Speech)
    @available(iOS 26.0, *)
    private func transcribeWithSpeechAnalyzer(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        let locale = Locale(identifier: localeIdentifier)
        try Task.checkCancellation()
        let transcriber = SpeechTranscriber(
            locale: locale,
            preset: .timeIndexedProgressiveTranscription
        )
        let status = await AssetInventory.status(forModules: [transcriber])
        try Task.checkCancellation()
        guard status == .installed else {
            throw MediaCryptography.Failure.invalidFile
        }

        let audioFile = try AVAudioFile(forReading: audioURL)
        let measuredDurationMs: Int64 =
            audioFile.fileFormat.sampleRate > 0
            ? Int64((Double(audioFile.length) / audioFile.fileFormat.sampleRate) * 1000.0)
            : audioDurationMs
        let effectiveDurationMs = max(audioDurationMs, measuredDurationMs)
        let timeoutSeconds = Self.transcriptionTimeoutSeconds(forAudioDurationMs: effectiveDurationMs)

        let results = transcriber.results
        let (rawSegments, finalizedChunks): ([VoiceTranscriptSegment], [String]) = try await withThrowingTaskGroup(
            of: ([VoiceTranscriptSegment], [String]).self
        ) { group in
            group.addTask {
                let collector = Task<([VoiceTranscriptSegment], [String]), Error> {
                    var segments: [VoiceTranscriptSegment] = []
                    var chunks: [String] = []
                    for try await result in results where result.isFinal {
                        try Task.checkCancellation()
                        let chunkText = String(result.text.characters)
                            .trimmingCharacters(in: .whitespacesAndNewlines)
                        if !chunkText.isEmpty {
                            chunks.append(chunkText)
                        }
                        for run in result.text.runs {
                            let token = String(result.text[run.range].characters)
                                .trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !token.isEmpty else { continue }
                            let timeRange = run.audioTimeRange ?? result.range
                            let startMs = Self.safeTimeMilliseconds(timeRange.start)
                            let durMs = Self.safeTimeMilliseconds(timeRange.duration)
                            segments.append(
                                VoiceTranscriptSegment(
                                    index: segments.count,
                                    text: token,
                                    startMs: startMs,
                                    durationMs: durMs,
                                    confidence: run.transcriptionConfidence.map { Float($0) }
                                )
                            )
                        }
                    }
                    return (segments, chunks)
                }
                defer { collector.cancel() }
                let analyzer = SpeechAnalyzer(modules: [transcriber])
                return try await withTaskCancellationHandler {
                    try Task.checkCancellation()
                    try await analyzer.start(inputAudioFile: audioFile, finishAfterFile: true)
                    return try await collector.value
                } onCancel: {
                    collector.cancel()
                    Task { await analyzer.cancelAndFinishNow() }
                }
            }
            group.addTask {
                try await Task.sleep(for: .milliseconds(Int64((timeoutSeconds * 1000.0).rounded())))
                throw Failure.timedOut
            }
            guard let first = try await group.next() else {
                throw Failure.timedOut
            }
            group.cancelAll()
            return first
        }
        let (segments, truncatedAtMs) = Self.clampSegments(rawSegments, audioDurationMs: effectiveDurationMs)
        guard !segments.isEmpty else { throw MediaCryptography.Failure.invalidFile }

        let canonicalLang = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        let separator = VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: canonicalLang) ? " " : ""
        let fullText: String
        if truncatedAtMs == nil, !finalizedChunks.isEmpty {
            fullText = finalizedChunks.joined(separator: separator)
        } else {
            fullText = segments.map(\.text).joined(separator: separator)
        }

        return VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: canonicalLang,
            localeIdentifier: localeIdentifier,
            audioDurationMs: effectiveDurationMs,
            truncatedAtMs: truncatedAtMs,
            segments: segments,
            fullText: fullText,
            generatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
        )
    }
    #endif
}
