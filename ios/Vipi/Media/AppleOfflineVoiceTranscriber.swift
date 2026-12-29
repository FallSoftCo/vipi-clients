import AVFoundation
import CoreMedia
import Foundation
import VipiCore
import os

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

/// Ownership: Strictly offline Apple Speech transcription adapter for voice note captions.
/// Prefers iOS 26+ `SpeechTranscriber` + `SpeechAnalyzer` when its `AssetInventory` module is
/// installed (attempting zero-network `AssetInventory.reserve(locale:)` when `.supported`), and
/// falls back cleanly to strictly on-device `SFSpeechRecognizer` (`requiresOnDeviceRecognition = true`)
/// whenever `SpeechAnalyzer` is unavailable or its module is not installed.
/// Threading: Stateless `Sendable` struct whose async methods run off `@MainActor` and cancel
/// active recognition tasks cleanly on task cancellation or timeout.
/// Security: Strictly fail-closed with zero network upload and zero cloud recognition fallback.
/// Only runs on Vipi's 9 verified offline languages (`de, en, es, fr, it, ja, ko, pt, zh`), and
/// suppresses interactive speech authorization prompts when `allowAuthorizationPrompt == false`
/// (e.g. automatic short-clip sender preview).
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

    let allowAuthorizationPrompt: Bool

    init(allowAuthorizationPrompt: Bool = true) {
        self.allowAuthorizationPrompt = allowAuthorizationPrompt
    }

    static func transcriptionTimeoutSeconds(forAudioDurationMs durationMs: Int64) -> TimeInterval {
        let clampedSeconds =
            Double(min(max(durationMs, 0), VoiceTranscriptMetadata.vipiMaxVoiceDurationMs)) / 1000.0
        return min(max(clampedSeconds * 0.75 + 25.0, 25.0), 160.0)
    }

    static func safeTimeMilliseconds(_ time: CMTime) -> Int64 {
        safeTimeSeconds(CMTimeGetSeconds(time))
    }

    static func safeTimeSeconds(_ seconds: TimeInterval) -> Int64 {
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
        if #available(iOS 26.0, *), SpeechTranscriber.isAvailable {
            let supported = await SpeechTranscriber.supportedLocales.map(\.identifier)
            let installed = await SpeechTranscriber.installedLocales.map(\.identifier)
            let analyzerCap = VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: languageCode,
                isTranscriberAvailable: true,
                supportedLocales: supported,
                installedLocales: installed
            )
            if analyzerCap.isAvailable {
                return analyzerCap
            }
        }
        return Self.evaluateOnDeviceSpeechRecognizerCapability(
            languageCode: languageCode,
            allowAuthorizationPrompt: allowAuthorizationPrompt
        )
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
        let canonicalLang = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        guard VoiceTranscriptCatalog.appleSpeechTranscriberBaseLanguages.contains(canonicalLang) else {
            throw MediaCryptography.Failure.invalidFile
        }
        if #available(iOS 26.0, *), SpeechTranscriber.isAvailable {
            do {
                return try await transcribeWithSpeechAnalyzer(
                    audioURL: audioURL,
                    languageCode: canonicalLang,
                    localeIdentifier: localeIdentifier,
                    audioDurationMs: audioDurationMs
                )
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                let authStatus = SFSpeechRecognizer.authorizationStatus()
                guard authStatus == .authorized || allowAuthorizationPrompt else {
                    throw error
                }
                // Fall back to strictly on-device SFSpeechRecognizer when SpeechAnalyzer's
                // AssetInventory module is not installed or fails on this OS build.
                let errType = String(describing: type(of: error))
                let fallbackLogger = Logger(subsystem: "co.fallsoft.vipi", category: "VoiceTranscript")
                fallbackLogger.debug(
                    "SpeechAnalyzer fallback to on-device SFSpeechRecognizer: \(errType, privacy: .public)"
                )
            }
        }
        guard SFSpeechRecognizer.authorizationStatus() == .authorized || allowAuthorizationPrompt else {
            throw MediaCryptography.Failure.invalidFile
        }
        return try await transcribeWithOnDeviceSpeechRecognizer(
            audioURL: audioURL,
            languageCode: canonicalLang,
            localeIdentifier: localeIdentifier,
            audioDurationMs: audioDurationMs
        )
        #else
        throw MediaCryptography.Failure.invalidFile
        #endif
    }

    #if canImport(Speech)
    private static func evaluateOnDeviceSpeechRecognizerCapability(
        languageCode: String,
        allowAuthorizationPrompt: Bool
    ) -> VoiceTranscriptCapability {
        let base = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        guard !base.isEmpty, VoiceTranscriptCatalog.appleSpeechTranscriberBaseLanguages.contains(base) else {
            return .unavailable(reason: .languageUnsupported)
        }
        let auth = SFSpeechRecognizer.authorizationStatus()
        if auth == .denied || auth == .restricted {
            return .unavailable(reason: .permissionDenied)
        }
        if auth == .notDetermined && !allowAuthorizationPrompt {
            return .unavailable(reason: .permissionDenied)
        }
        let supported = SFSpeechRecognizer.supportedLocales().map(\.identifier)
        guard let localeID = VoiceTranscriptCatalog.findBestMatchingLocale(targetBase: base, locales: supported) else {
            return .unavailable(reason: .languageUnsupported)
        }
        guard let recognizer = SFSpeechRecognizer(locale: Locale(identifier: localeID)) else {
            return .unavailable(reason: .languageUnsupported)
        }
        guard recognizer.supportsOnDeviceRecognition else {
            return .unavailable(reason: .offlineAssetMissing)
        }
        return .availableOffline(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            localeIdentifier: localeID,
            maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
        )
    }

    private static func requestSpeechAuthorization() async -> SFSpeechRecognizerAuthorizationStatus {
        await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { status in
                continuation.resume(returning: status)
            }
        }
    }

    private final class SpeechRecognitionTaskBox: @unchecked Sendable {
        private let lock = NSLock()
        private var task: SFSpeechRecognitionTask?
        private var continuation: CheckedContinuation<VoiceTranscriptMetadata, Error>?
        private var cancelled = false
        private var finished = false

        func register(
            continuation: CheckedContinuation<VoiceTranscriptMetadata, Error>
        ) -> Bool {
            let shouldResumeCancelled: Bool = lock.withLock {
                if cancelled || finished {
                    finished = true
                    return true
                }
                self.continuation = continuation
                return false
            }
            if shouldResumeCancelled {
                continuation.resume(throwing: CancellationError())
                return false
            }
            return true
        }

        func store(_ task: SFSpeechRecognitionTask) {
            let shouldCancel: Bool = lock.withLock {
                if cancelled || finished {
                    return true
                }
                self.task = task
                return false
            }
            if shouldCancel {
                task.cancel()
            }
        }

        func cancel() {
            var activeTask: SFSpeechRecognitionTask?
            var pendingContinuation: CheckedContinuation<VoiceTranscriptMetadata, Error>?
            lock.withLock {
                cancelled = true
                activeTask = task
                task = nil
                if !finished {
                    finished = true
                    pendingContinuation = continuation
                    continuation = nil
                }
            }
            pendingContinuation?.resume(throwing: CancellationError())
            activeTask?.cancel()
        }

        func finishOnce(_ result: Result<VoiceTranscriptMetadata, Error>) {
            let pendingContinuation: CheckedContinuation<VoiceTranscriptMetadata, Error>? = lock.withLock {
                guard !finished else { return nil }
                finished = true
                task = nil
                let pending = continuation
                continuation = nil
                return pending
            }
            pendingContinuation?.resume(with: result)
        }
    }

    private func transcribeWithOnDeviceSpeechRecognizer(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        try Task.checkCancellation()
        let audioFile = try AVAudioFile(forReading: audioURL)
        let measuredDurationMs: Int64 =
            audioFile.fileFormat.sampleRate > 0
            ? Int64((Double(audioFile.length) / audioFile.fileFormat.sampleRate) * 1000.0)
            : audioDurationMs
        let effectiveDurationMs = max(audioDurationMs, measuredDurationMs)
        let timeoutSeconds = Self.transcriptionTimeoutSeconds(forAudioDurationMs: effectiveDurationMs)

        var auth = SFSpeechRecognizer.authorizationStatus()
        if auth == .notDetermined {
            guard allowAuthorizationPrompt else {
                throw MediaCryptography.Failure.invalidFile
            }
            auth = await Self.requestSpeechAuthorization()
            try Task.checkCancellation()
        }
        guard auth == .authorized else {
            throw MediaCryptography.Failure.invalidFile
        }

        guard let preflightRecognizer = SFSpeechRecognizer(locale: Locale(identifier: localeIdentifier)),
            preflightRecognizer.isAvailable,
            preflightRecognizer.supportsOnDeviceRecognition
        else {
            throw MediaCryptography.Failure.invalidFile
        }

        return try await withThrowingTaskGroup(of: VoiceTranscriptMetadata.self) { group in
            group.addTask {
                try await Self.runOnDeviceRecognitionTask(
                    audioURL: audioURL,
                    languageCode: languageCode,
                    localeIdentifier: localeIdentifier,
                    effectiveDurationMs: effectiveDurationMs
                )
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
    }

    private static func runOnDeviceRecognitionTask(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        effectiveDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        guard let recognizer = SFSpeechRecognizer(locale: Locale(identifier: localeIdentifier)),
            recognizer.isAvailable,
            recognizer.supportsOnDeviceRecognition
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        let request = SFSpeechURLRecognitionRequest(url: audioURL)
        request.requiresOnDeviceRecognition = true
        request.shouldReportPartialResults = false
        request.addsPunctuation = true

        let box = SpeechRecognitionTaskBox()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                guard box.register(continuation: continuation) else { return }
                let task = recognizer.recognitionTask(with: request) { result, error in
                    if let error {
                        box.finishOnce(.failure(error))
                        return
                    }
                    guard let result, result.isFinal else { return }
                    let built = Self.buildMetadata(
                        from: result.bestTranscription,
                        languageCode: languageCode,
                        localeIdentifier: localeIdentifier,
                        effectiveDurationMs: effectiveDurationMs
                    )
                    if let built {
                        box.finishOnce(.success(built))
                    } else {
                        box.finishOnce(.failure(MediaCryptography.Failure.invalidFile))
                    }
                }
                box.store(task)
            }
        } onCancel: {
            box.cancel()
        }
    }

    private static func buildMetadata(
        from transcription: SFTranscription,
        languageCode: String,
        localeIdentifier: String,
        effectiveDurationMs: Int64
    ) -> VoiceTranscriptMetadata? {
        let formattedText = transcription.formattedString.trimmingCharacters(in: .whitespacesAndNewlines)
        var rawSegments: [VoiceTranscriptSegment] = []
        rawSegments.reserveCapacity(transcription.segments.count)
        for seg in transcription.segments {
            let token = seg.substring.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !token.isEmpty else { continue }
            let confidence: Float? = (seg.confidence > 0 && seg.confidence.isFinite) ? seg.confidence : nil
            rawSegments.append(
                VoiceTranscriptSegment(
                    index: rawSegments.count,
                    text: token,
                    startMs: safeTimeSeconds(seg.timestamp),
                    durationMs: safeTimeSeconds(seg.duration),
                    confidence: confidence
                )
            )
        }
        if rawSegments.isEmpty && !formattedText.isEmpty {
            let fallbackDuration = max(1, min(effectiveDurationMs, VoiceTranscriptMetadata.vipiMaxVoiceDurationMs))
            rawSegments = [
                VoiceTranscriptSegment(
                    index: 0,
                    text: formattedText,
                    startMs: 0,
                    durationMs: fallbackDuration,
                    confidence: nil
                )
            ]
        }
        let (segments, truncatedAtMs) = clampSegments(rawSegments, audioDurationMs: effectiveDurationMs)
        guard !segments.isEmpty else { return nil }

        let canonicalLang = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        let separator = VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: canonicalLang) ? " " : ""
        let fullText: String
        if truncatedAtMs == nil && !formattedText.isEmpty {
            fullText = formattedText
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

    @available(iOS 26.0, *)
    private func transcribeWithSpeechAnalyzer(
        audioURL: URL,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Int64
    ) async throws -> VoiceTranscriptMetadata {
        let requestedLocale = Locale(identifier: localeIdentifier)
        let locale = await SpeechTranscriber.supportedLocale(equivalentTo: requestedLocale) ?? requestedLocale
        try Task.checkCancellation()
        let transcriber = SpeechTranscriber(
            locale: locale,
            preset: .timeIndexedProgressiveTranscription
        )
        var status = await AssetInventory.status(forModules: [transcriber])
        if status == .supported {
            if (try? await AssetInventory.reserve(locale: locale)) == true {
                status = await AssetInventory.status(forModules: [transcriber])
            }
        }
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
