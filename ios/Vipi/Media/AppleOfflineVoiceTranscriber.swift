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
            return try await transcribeWithSpeechAnalyzer(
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

    #if canImport(Speech)
    @available(iOS 26.0, *)
    private func transcribeWithSpeechAnalyzer(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        let locale = Locale(identifier: localeIdentifier)
        let transcriber = SpeechTranscriber(
            locale: locale,
            preset: .timeIndexedProgressiveTranscription
        )
        let status = await AssetInventory.status(forModules: [transcriber])
        guard status == .installed else {
            throw MediaCryptography.Failure.invalidFile
        }

        let audioFile = try AVAudioFile(forReading: audioURL)
        let measuredDurationMs: Int64 =
            audioFile.fileFormat.sampleRate > 0
            ? Int64((Double(audioFile.length) / audioFile.fileFormat.sampleRate) * 1000.0)
            : audioDurationMs

        let results = transcriber.results
        let collector = Task<([VoiceTranscriptSegment], [String]), Error> {
            var segments: [VoiceTranscriptSegment] = []
            var finalizedChunks: [String] = []
            for try await result in results where result.isFinal {
                try Task.checkCancellation()
                let chunkText = String(result.text.characters)
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                if !chunkText.isEmpty {
                    finalizedChunks.append(chunkText)
                }
                for run in result.text.runs {
                    let token = String(result.text[run.range].characters)
                        .trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !token.isEmpty else { continue }
                    let timeRange = run.audioTimeRange ?? result.range
                    let startMs = max(0, Int64((CMTimeGetSeconds(timeRange.start) * 1000.0).rounded()))
                    let durMs = max(0, Int64((CMTimeGetSeconds(timeRange.duration) * 1000.0).rounded()))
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
            return (segments, finalizedChunks)
        }
        defer { collector.cancel() }

        let analyzer = SpeechAnalyzer(modules: [transcriber])
        try await analyzer.start(inputAudioFile: audioFile, finishAfterFile: true)
        let (segments, finalizedChunks) = try await collector.value
        guard !segments.isEmpty else { throw MediaCryptography.Failure.invalidFile }

        let canonicalLang = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        let separator = VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: canonicalLang) ? " " : ""
        let fullText: String
        if !finalizedChunks.isEmpty {
            fullText = finalizedChunks.joined(separator: separator)
        } else {
            fullText = segments.map(\.text).joined(separator: separator)
        }

        return VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: canonicalLang,
            localeIdentifier: localeIdentifier,
            audioDurationMs: max(audioDurationMs, measuredDurationMs),
            truncatedAtMs: nil,
            segments: segments,
            fullText: fullText,
            generatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
        )
    }
    #endif
}
