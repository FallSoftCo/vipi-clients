import AVFoundation
import CoreGraphics
import Foundation
import ImageIO
import VipiCore
@preconcurrency import Vision

#if canImport(Speech)
import Speech
#endif

/// Extracted offline context and media duration returned by `MyPhoneAiMediaAnalyzing`.
struct MyPhoneAiMediaAnalysis: Sendable, Equatable {
    let extractedContext: String?
    let durationMs: Int64?

    init(extractedContext: String? = nil, durationMs: Int64? = nil) {
        self.extractedContext = extractedContext
        self.durationMs = durationMs
    }
}

/// Swappable strictly offline on-device analyzer for `"My Phone"` photos, voice notes, and videos.
protocol MyPhoneAiMediaAnalyzing: Sendable {
    func analyzePhoto(
        data: Data,
        mimeType: String,
        preferredLanguages: [String]
    ) async -> MyPhoneAiMediaAnalysis

    func analyzeVoiceNote(
        url: URL,
        durationMs: Int64?,
        preferredLanguages: [String]
    ) async -> MyPhoneAiMediaAnalysis

    func analyzeVideo(
        url: URL,
        isVideoCircle: Bool,
        durationMs: Int64?,
        preferredLanguages: [String]
    ) async -> MyPhoneAiMediaAnalysis
}

/// Production strictly offline analyzer using Apple Vision OCR/classification, AVFoundation
/// keyframe & audio-track extraction, and on-device Speech recognition with zero network I/O.
/// Optional hooks let the `App` layer plug in `CoreMLPhotoVisionEngine` and
/// `AppleOfflineVoiceTranscriber` without violating `MeBot`'s folder DAG boundaries.
struct DefaultMyPhoneAiMediaAnalyzer: MyPhoneAiMediaAnalyzing {
    typealias ObjectTagsExtractor = @Sendable (CGImage) -> [String]
    typealias SpeechTranscriberHook = @Sendable (URL, Int64, [String]) async -> String?

    private static let maxContextChars = 900
    private static let maxOcrLines = 16
    private static let maxSceneLabels = 4
    private static let ignoredSceneLabels: Set<String> = [
        "structure", "indoors", "outdoors", "interior room", "exterior", "material",
        "pattern", "photography", "art", "illustration", "document", "text", "screenshot",
        "blur", "daytime", "night", "sunlight", "horizon", "lighting", "color", "texture",
        "object", "thing", "scenery"
    ]

    let objectTagsExtractor: ObjectTagsExtractor?
    let speechTranscriber: SpeechTranscriberHook?
    let allowSpeechAuthorizationPrompt: Bool

    init(
        objectTagsExtractor: ObjectTagsExtractor? = nil,
        speechTranscriber: SpeechTranscriberHook? = nil,
        allowSpeechAuthorizationPrompt: Bool = true
    ) {
        self.objectTagsExtractor = objectTagsExtractor
        self.speechTranscriber = speechTranscriber
        self.allowSpeechAuthorizationPrompt = allowSpeechAuthorizationPrompt
    }

    func analyzePhoto(
        data: Data,
        mimeType: String,
        preferredLanguages: [String]
    ) async -> MyPhoneAiMediaAnalysis {
        let tagsHook = objectTagsExtractor
        return await Task.detached(priority: .userInitiated) {
            guard !Task.isCancelled, let image = Self.decodeCGImage(from: data) else {
                return MyPhoneAiMediaAnalysis()
            }
            let extraTags = tagsHook?(image) ?? []
            let context = Self.analyzeCGImage(
                image,
                preferredLanguages: preferredLanguages,
                extraObjectTags: extraTags
            )
            return MyPhoneAiMediaAnalysis(extractedContext: context, durationMs: nil)
        }.value
    }

    func analyzeVoiceNote(
        url: URL,
        durationMs: Int64?,
        preferredLanguages: [String]
    ) async -> MyPhoneAiMediaAnalysis {
        let measured = await Self.resolveDurationMs(url: url, fallbackMs: durationMs)
        guard !Task.isCancelled else { return MyPhoneAiMediaAnalysis(durationMs: measured) }
        let transcript = await transcribeAudio(
            url: url,
            durationMs: measured ?? 0,
            preferredLanguages: preferredLanguages
        )
        return MyPhoneAiMediaAnalysis(
            extractedContext: Self.truncateContext(transcript),
            durationMs: measured
        )
    }

    func analyzeVideo(
        url: URL,
        isVideoCircle: Bool,
        durationMs: Int64?,
        preferredLanguages: [String]
    ) async -> MyPhoneAiMediaAnalysis {
        let frameResult = await Self.extractVideoKeyframe(url: url)
        let resolvedDuration = frameResult.durationMs ?? durationMs
        let tagsHook = objectTagsExtractor
        var visualContext: String?
        if let keyframe = frameResult.image, !Task.isCancelled {
            visualContext = await Task.detached(priority: .userInitiated) {
                let extraTags = tagsHook?(keyframe) ?? []
                return Self.analyzeCGImage(
                    keyframe,
                    preferredLanguages: preferredLanguages,
                    extraObjectTags: extraTags
                )
            }.value
        }

        var audioTranscript: String?
        if !Task.isCancelled, let tempAudio = await Self.extractAudioTrackToTempM4A(videoURL: url) {
            defer { try? FileManager.default.removeItem(at: tempAudio) }
            let audioDuration = await Self.resolveDurationMs(url: tempAudio, fallbackMs: resolvedDuration)
            audioTranscript = await transcribeAudio(
                url: tempAudio,
                durationMs: audioDuration ?? 0,
                preferredLanguages: preferredLanguages
            )
        }

        let combined = Self.combineVideoContext(
            audioTranscript: audioTranscript,
            visualContext: visualContext
        )
        return MyPhoneAiMediaAnalysis(
            extractedContext: combined,
            durationMs: resolvedDuration
        )
    }

    private func transcribeAudio(
        url: URL,
        durationMs: Int64,
        preferredLanguages: [String]
    ) async -> String? {
        if let speechTranscriber {
            let hooked = await speechTranscriber(url, durationMs, preferredLanguages)
            if let cleaned = Self.truncateContext(hooked) {
                return cleaned
            }
        }
        return await Self.transcribeOnDeviceWithSFSpeech(
            url: url,
            preferredLanguages: preferredLanguages,
            allowAuthorizationPrompt: allowSpeechAuthorizationPrompt
        )
    }

    // MARK: - Static Reusable Offline Helpers

    static func decodeCGImage(from data: Data, maxPixelSize: Int = 1_280) -> CGImage? {
        guard !data.isEmpty,
            let source = CGImageSourceCreateWithData(data as CFData, nil)
        else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: max(64, maxPixelSize)
        ]
        return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
    }

    static func analyzeCGImage(
        _ image: CGImage,
        preferredLanguages: [String],
        extraObjectTags: [String] = []
    ) -> String? {
        let ocrText = recognizeText(in: image, preferredLanguages: preferredLanguages)
        let sceneLabels = classifyScene(in: image)
        var mergedLabels: [String] = []
        var seen = Set<String>()
        for raw in extraObjectTags + sceneLabels {
            let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            guard !cleaned.isEmpty, seen.insert(cleaned).inserted else { continue }
            mergedLabels.append(cleaned)
            if mergedLabels.count >= 6 { break }
        }
        var sections: [String] = []
        if let ocrText, !ocrText.isEmpty {
            sections.append("Text: \(ocrText)")
        }
        if !mergedLabels.isEmpty {
            sections.append("Scene: \(mergedLabels.joined(separator: ", "))")
        }
        return sections.isEmpty ? nil : truncateContext(sections.joined(separator: ". "))
    }

    static func recognizeText(in image: CGImage, preferredLanguages: [String]) -> String? {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        let scoped = resolveVisionLanguages(preferredLanguages, request: request)
        if !scoped.isEmpty {
            request.automaticallyDetectsLanguage = false
            request.recognitionLanguages = scoped
        } else {
            request.automaticallyDetectsLanguage = true
        }
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        guard (try? handler.perform([request])) != nil,
            let observations = request.results,
            !observations.isEmpty
        else { return nil }
        var lines: [String] = []
        lines.reserveCapacity(min(observations.count, maxOcrLines))
        for observation in observations {
            guard let candidate = observation.topCandidates(1).first,
                candidate.confidence >= 0.35
            else { continue }
            let collapsed = candidate.string
                .components(separatedBy: .whitespacesAndNewlines)
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            guard !collapsed.isEmpty else { continue }
            lines.append(collapsed)
            if lines.count >= maxOcrLines { break }
        }
        return lines.isEmpty ? nil : truncateContext(lines.joined(separator: " · "), limit: 600)
    }

    private static func resolveVisionLanguages(
        _ preferred: [String],
        request: VNRecognizeTextRequest
    ) -> [String] {
        guard let supported = try? request.supportedRecognitionLanguages(), !supported.isEmpty else {
            return []
        }
        var chosen: [String] = []
        for raw in preferred + ["en"] {
            let base =
                raw.trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .replacingOccurrences(of: "_", with: "-")
                .split(separator: "-")
                .first
                .map(String.init) ?? ""
            guard !base.isEmpty else { continue }
            if let match = supported.first(where: {
                $0.lowercased() == base || $0.lowercased().hasPrefix("\(base)-")
            }), !chosen.contains(match) {
                chosen.append(match)
            }
        }
        return chosen
    }

    static func classifyScene(in image: CGImage) -> [String] {
        let request = VNClassifyImageRequest()
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        guard (try? handler.perform([request])) != nil,
            let results = request.results,
            !results.isEmpty
        else { return [] }
        var labels: [String] = []
        for obs in results.sorted(by: { $0.confidence > $1.confidence }) where obs.confidence >= 0.30 {
            let label = obs.identifier
                .replacingOccurrences(of: "_", with: " ")
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
            guard label.count >= 2, label.count <= 40, !ignoredSceneLabels.contains(label) else {
                continue
            }
            if !labels.contains(label) {
                labels.append(label)
            }
            if labels.count >= maxSceneLabels { break }
        }
        return labels
    }

    static func extractVideoKeyframe(
        url: URL,
        maxSize: CGSize = CGSize(width: 960, height: 960)
    ) async -> (image: CGImage?, durationMs: Int64?) {
        let asset = AVURLAsset(url: url)
        let duration = try? await asset.load(.duration)
        let seconds = duration?.seconds ?? 0
        let durationMs: Int64? =
            seconds.isFinite && seconds > 0 ? Int64((seconds * 1_000.0).rounded()) : nil
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = maxSize
        let sampleTime: CMTime
        if seconds.isFinite && seconds > 0.2 {
            sampleTime = CMTime(seconds: min(0.5, seconds * 0.25), preferredTimescale: 600)
        } else {
            sampleTime = .zero
        }
        if let cgImage = try? await generator.image(at: sampleTime).image {
            return (cgImage, durationMs)
        }
        let zeroImage = try? await generator.image(at: .zero).image
        return (zeroImage, durationMs)
    }

    static func extractAudioTrackToTempM4A(videoURL: URL) async -> URL? {
        let asset = AVURLAsset(url: videoURL)
        guard let tracks = try? await asset.loadTracks(withMediaType: .audio), !tracks.isEmpty else {
            return nil
        }
        guard let exporter = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else {
            return nil
        }
        let tempURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-myphone-audio-\(UUID().uuidString.lowercased()).m4a")
        try? FileManager.default.removeItem(at: tempURL)
        do {
            try await exporter.export(to: tempURL, as: .m4a)
            guard FileManager.default.fileExists(atPath: tempURL.path) else { return nil }
            try? FileManager.default.setAttributes(
                [.posixPermissions: 0o600, .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
                ofItemAtPath: tempURL.path
            )
            return tempURL
        } catch {
            try? FileManager.default.removeItem(at: tempURL)
            return nil
        }
    }

    static func resolveDurationMs(url: URL, fallbackMs: Int64?) async -> Int64? {
        if let fallbackMs, fallbackMs > 0 { return fallbackMs }
        let fileDuration = await Task.detached(priority: .utility) { () -> Int64? in
            guard let audioFile = try? AVAudioFile(forReading: url),
                audioFile.fileFormat.sampleRate > 0
            else { return nil }
            let seconds = Double(audioFile.length) / audioFile.fileFormat.sampleRate
            return seconds.isFinite && seconds > 0 ? Int64((seconds * 1_000.0).rounded()) : nil
        }.value
        if let fileDuration { return fileDuration }
        let assetSeconds = (try? await AVURLAsset(url: url).load(.duration).seconds) ?? 0
        guard assetSeconds.isFinite, assetSeconds > 0 else { return nil }
        return Int64((assetSeconds * 1_000.0).rounded())
    }

    static func combineVideoContext(audioTranscript: String?, visualContext: String?) -> String? {
        let cleanAudio = audioTranscript?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let cleanVisual = visualContext?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !cleanAudio.isEmpty && !cleanVisual.isEmpty {
            return truncateContext("Audio: \(cleanAudio). Visual: \(cleanVisual)")
        }
        if !cleanAudio.isEmpty {
            return truncateContext("Audio: \(cleanAudio)")
        }
        if !cleanVisual.isEmpty {
            return truncateContext("Visual: \(cleanVisual)")
        }
        return nil
    }

    static func truncateContext(_ raw: String?, limit: Int = maxContextChars) -> String? {
        guard let raw else { return nil }
        let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return nil }
        if cleaned.count <= limit { return cleaned }
        return String(cleaned.prefix(limit)).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func transcribeOnDeviceWithSFSpeech(
        url: URL,
        preferredLanguages: [String],
        allowAuthorizationPrompt: Bool
    ) async -> String? {
        #if canImport(Speech)
        var auth = SFSpeechRecognizer.authorizationStatus()
        if auth == .notDetermined {
            guard allowAuthorizationPrompt else { return nil }
            auth = await withCheckedContinuation { continuation in
                SFSpeechRecognizer.requestAuthorization { status in
                    continuation.resume(returning: status)
                }
            }
        }
        guard auth == .authorized, !Task.isCancelled else { return nil }
        guard let localeID = resolveSpeechLocale(preferredLanguages: preferredLanguages),
            let recognizer = SFSpeechRecognizer(locale: Locale(identifier: localeID)),
            recognizer.isAvailable,
            recognizer.supportsOnDeviceRecognition
        else { return nil }

        return await withTaskGroup(of: String?.self) { group in
            group.addTask {
                await runSingleOnDeviceRecognition(url: url, localeID: localeID)
            }
            group.addTask {
                try? await Task.sleep(for: .seconds(15))
                return nil
            }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
        #else
        return nil
        #endif
    }

    #if canImport(Speech)
    private static func resolveSpeechLocale(preferredLanguages: [String]) -> String? {
        let supported = SFSpeechRecognizer.supportedLocales().map(\.identifier)
        for raw in preferredLanguages + Locale.preferredLanguages {
            let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .replacingOccurrences(of: "_", with: "-")
            let base = normalized.split(separator: "-").first.map(String.init) ?? ""
            guard !base.isEmpty else { continue }
            if let exact = supported.first(where: { $0.lowercased() == normalized }) {
                return exact
            }
            if let prefix = supported.first(where: {
                $0.lowercased() == base || $0.lowercased().hasPrefix("\(base)-")
            }) {
                return prefix
            }
        }
        return nil
    }

    private final class RecognitionContinuationBox: @unchecked Sendable {
        private let lock = NSLock()
        private var task: SFSpeechRecognitionTask?
        private var continuation: CheckedContinuation<String?, Never>?
        private var finished = false

        func attach(continuation: CheckedContinuation<String?, Never>) -> Bool {
            lock.withLock {
                if finished { return false }
                self.continuation = continuation
                return true
            }
        }

        func store(task: SFSpeechRecognitionTask) {
            let cancelNow = lock.withLock { () -> Bool in
                if finished { return true }
                self.task = task
                return false
            }
            if cancelNow { task.cancel() }
        }

        func finish(_ value: String?) {
            let pending = lock.withLock { () -> CheckedContinuation<String?, Never>? in
                guard !finished else { return nil }
                finished = true
                task = nil
                let cont = continuation
                continuation = nil
                return cont
            }
            pending?.resume(returning: value)
        }

        func cancel() {
            typealias CancelledState = (CheckedContinuation<String?, Never>?, SFSpeechRecognitionTask?)
            let (pending, active) = lock.withLock { () -> CancelledState in
                guard !finished else { return (nil, nil) }
                finished = true
                let cont = continuation
                let t = task
                continuation = nil
                task = nil
                return (cont, t)
            }
            active?.cancel()
            pending?.resume(returning: nil)
        }
    }

    private static func runSingleOnDeviceRecognition(url: URL, localeID: String) async -> String? {
        guard let recognizer = SFSpeechRecognizer(locale: Locale(identifier: localeID)),
            recognizer.isAvailable,
            recognizer.supportsOnDeviceRecognition
        else { return nil }
        let request = SFSpeechURLRecognitionRequest(url: url)
        request.requiresOnDeviceRecognition = true
        request.shouldReportPartialResults = false
        request.addsPunctuation = true
        let box = RecognitionContinuationBox()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                guard box.attach(continuation: continuation) else {
                    continuation.resume(returning: nil)
                    return
                }
                let task = recognizer.recognitionTask(with: request) { result, error in
                    if error != nil {
                        box.finish(nil)
                        return
                    }
                    guard let result, result.isFinal else { return }
                    let text = result.bestTranscription.formattedString
                        .trimmingCharacters(in: .whitespacesAndNewlines)
                    box.finish(text.isEmpty ? nil : text)
                }
                box.store(task: task)
            }
        } onCancel: {
            box.cancel()
        }
    }
    #endif
}
