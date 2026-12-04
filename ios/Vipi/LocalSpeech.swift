import AVFoundation
import CryptoKit
import Foundation
import VipiCore

/// An erased generation is never recreated by a new account or voice pair.
/// Late synthesis/join callbacks retain their old directory and cannot publish
/// private audio into the new generation after account deletion.
@MainActor enum MessageSpeechCache {
    private static let key = "vipi-private-speech-generation"
    private static var generation: UUID = {
        if let value = UserDefaults.standard.string(forKey: key), let id = UUID(uuidString: value) { return id }
        let id = UUID()
        UserDefaults.standard.set(id.uuidString, forKey: key)
        return id
    }()
    private static var parent: URL {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent(
            "vipi-speech", isDirectory: true)
    }
    static var directory: URL { parent.appendingPathComponent(generation.uuidString.lowercased(), isDirectory: true) }
    static func erase() throws {
        generation = UUID()
        UserDefaults.standard.set(generation.uuidString, forKey: key)
        if FileManager.default.fileExists(atPath: parent.path) { try FileManager.default.removeItem(at: parent) }
    }
}

enum LocalSpeechError: Error {
    case missingVoice(String), invalidAudio, unavailable, formatMismatch, notPrepared, timedOut
}

struct BufferedPCM: Sendable {
    let sampleRate: Double
    let channels: UInt32
    let samples: [Float]

    var byteCount: Int { samples.count * MemoryLayout<Float>.size }

    func makePCMBuffer() -> AVAudioPCMBuffer? {
        guard sampleRate > 0, channels > 0, !samples.isEmpty,
            let format = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: channels)
        else { return nil }
        let frameCount = AVAudioFrameCount(samples.count / Int(channels))
        guard frameCount > 0, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frameCount),
            let dst = buffer.floatChannelData?[0]
        else { return nil }
        buffer.frameLength = frameCount
        samples.withUnsafeBufferPointer { src in
            if let base = src.baseAddress { dst.update(from: base, count: samples.count) }
        }
        return buffer
    }
}

struct RenderedSpeech: Sendable {
    let file: URL
    let milliseconds: Double
    let sampleRate: Double
    let channels: UInt32
    var marks: [SpeechMark] = []
    var boundaryFrames: [Int] = []
    var pcm: BufferedPCM? = nil
}

struct SpeechMark: Codable, Sendable {
    let start: Int
    let length: Int
    let byteSampleOffset: Int
    var source: String? = nil
    var endByteSampleOffset: Int? = nil
}

/// AVSpeechSynthesizer invokes buffer callbacks outside the main actor.
/// This object confines AVAudioFile / memory buffer capture and continuation completion to a lock.
private final class SpeechFileWriter: @unchecked Sendable {
    private let lock = NSLock()
    private var file: AVAudioFile?
    private var capturedFormat: AVAudioFormat?
    private var capturedSamples: [Float] = []
    private var frames: AVAudioFramePosition = 0
    private var continuation: CheckedContinuation<RenderedSpeech, Error>?
    private let url: URL?
    private var marks: [SpeechMark] = []

    init(url: URL?, continuation: CheckedContinuation<RenderedSpeech, Error>) {
        self.url = url
        self.continuation = continuation
    }

    private func extractFloatSamples(from pcm: AVAudioPCMBuffer) throws -> [Float] {
        let count = Int(pcm.frameLength)
        let channels = max(1, Int(pcm.format.channelCount))
        var out = [Float](repeating: 0, count: count)
        if let floatData = pcm.floatChannelData {
            if channels == 1 {
                out.withUnsafeMutableBufferPointer { dst in
                    dst.baseAddress!.update(from: floatData[0], count: count)
                }
            } else {
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += floatData[ch][frame] }
                    out[frame] = sum / Float(channels)
                }
            }
            return out
        }
        if let int16Data = pcm.int16ChannelData {
            let scale: Float = 1.0 / 32768.0
            if channels == 1 {
                for i in 0..<count { out[i] = Float(int16Data[0][i]) * scale }
            } else {
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += Float(int16Data[ch][frame]) * scale }
                    out[frame] = sum / Float(channels)
                }
            }
            return out
        }
        if let int32Data = pcm.int32ChannelData {
            let scale: Float = 1.0 / 2147483648.0
            if channels == 1 {
                for i in 0..<count { out[i] = Float(int32Data[0][i]) * scale }
            } else {
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += Float(int32Data[ch][frame]) * scale }
                    out[frame] = sum / Float(channels)
                }
            }
            return out
        }
        throw LocalSpeechError.invalidAudio
    }

    func accept(_ buffer: AVAudioBuffer) {
        lock.lock()
        defer { lock.unlock() }
        guard let continuation else { return }
        do {
            guard let pcm = buffer as? AVAudioPCMBuffer else { throw LocalSpeechError.invalidAudio }
            if pcm.frameLength == 0 {
                let sampleRate: Double
                let channels: UInt32
                var outputPCM: BufferedPCM? = nil
                if let url {
                    guard let file, frames > 0 else { throw LocalSpeechError.invalidAudio }
                    sampleRate = file.processingFormat.sampleRate
                    channels = file.processingFormat.channelCount
                    self.file = nil
                    self.continuation = nil
                    continuation.resume(
                        returning: RenderedSpeech(
                            file: url, milliseconds: Double(frames) * 1000 / sampleRate,
                            sampleRate: sampleRate, channels: channels, marks: marks))
                } else {
                    guard let capturedFormat, frames > 0, !capturedSamples.isEmpty else {
                        throw LocalSpeechError.invalidAudio
                    }
                    sampleRate = capturedFormat.sampleRate
                    channels = 1
                    let bytesPerFrame = max(1, Int(capturedFormat.streamDescription.pointee.mBytesPerFrame))
                    let scaledMarks = marks.map {
                        SpeechMark(
                            start: $0.start, length: $0.length,
                            byteSampleOffset: ($0.byteSampleOffset / bytesPerFrame) * 4,
                            source: $0.source, endByteSampleOffset: $0.endByteSampleOffset)
                    }
                    outputPCM = BufferedPCM(sampleRate: sampleRate, channels: channels, samples: capturedSamples)
                    capturedSamples = []
                    self.capturedFormat = nil
                    self.continuation = nil
                    continuation.resume(
                        returning: RenderedSpeech(
                            file: URL(fileURLWithPath: "/dev/null"),
                            milliseconds: Double(frames) * 1000 / sampleRate,
                            sampleRate: sampleRate, channels: channels, marks: scaledMarks, pcm: outputPCM))
                }
            } else if let url {
                if file == nil {
                    file = try AVAudioFile(
                        forWriting: url, settings: pcm.format.settings,
                        commonFormat: pcm.format.commonFormat, interleaved: pcm.format.isInterleaved)
                }
                guard file!.processingFormat == pcm.format else { throw LocalSpeechError.formatMismatch }
                try file!.write(from: pcm)
                frames += AVAudioFramePosition(pcm.frameLength)
            } else {
                if capturedFormat == nil {
                    capturedFormat = pcm.format
                } else if capturedFormat!.sampleRate != pcm.format.sampleRate
                    || capturedFormat!.channelCount != pcm.format.channelCount
                {
                    throw LocalSpeechError.formatMismatch
                }
                capturedSamples.append(contentsOf: try extractFloatSamples(from: pcm))
                frames += AVAudioFramePosition(pcm.frameLength)
            }
        } catch {
            self.file = nil
            self.capturedSamples = []
            self.capturedFormat = nil
            self.continuation = nil
            continuation.resume(throwing: error)
        }
    }
    func fail(_ error: Error) {
        lock.lock()
        defer { lock.unlock() }
        file = nil
        capturedSamples = []
        capturedFormat = nil
        continuation?.resume(throwing: error)
        continuation = nil
    }
    var hasFrames: Bool {
        lock.lock()
        defer { lock.unlock() }
        return frames > 0
    }
    func acceptMarkers(_ values: [AVSpeechSynthesisMarker]) {
        lock.lock()
        defer { lock.unlock() }
        for value in values where value.mark == .word {
            marks.append(
                SpeechMark(
                    start: value.textRange.location, length: value.textRange.length,
                    byteSampleOffset: value.byteSampleOffset))
        }
    }
}

private final class ConverterInput: @unchecked Sendable {
    private let lock = NSLock()
    private let buffer: AVAudioPCMBuffer
    private var supplied = false
    init(_ buffer: AVAudioPCMBuffer) { self.buffer = buffer }
    func next(_ state: UnsafeMutablePointer<AVAudioConverterInputStatus>) -> AVAudioBuffer? {
        lock.lock()
        defer { lock.unlock() }
        if supplied {
            state.pointee = .endOfStream
            return nil
        }
        supplied = true
        state.pointee = .haveData
        return buffer
    }
}

/// One prepared local synthesizer per language. It speaks the original script.
@MainActor final class LocalVoice {
    let language: String
    private enum Provider {
        case system(AVSpeechSynthesisVoice)
        case bundled(String)
    }
    private let provider: Provider
    private let bundledFallback: String?
    var identifier: String {
        switch provider {
        case .system(let voice): voice.identifier
        case .bundled(let voice): BundledSpeech.identifier(for: voice)
        }
    }
    private let synth = AVSpeechSynthesizer()
    private var active: SpeechFileWriter?
    private var bundledJob: BundledSpeech.Job?
    private var renderID = UUID()
    #if DEBUG
    /// Controlled stalled callback qualification; never enabled by app UI.
    var qualificationStallTimeout: Duration?
    #endif

    private static var warmedIdentifiers: Set<String> = []
    private static var failedSystemIdentifiers: Set<String> = []
    static func isVoiceWarmed(_ identifier: String) -> Bool { warmedIdentifiers.contains(identifier) }
    static func markVoiceWarmed(_ identifier: String) { warmedIdentifiers.insert(identifier) }

    /// Passively warms voice discovery and synthesis on Home so opening the first chat is instant.
    static func warmDefault(language: String) async {
        guard let voice = try? await LocalVoice(language: language) else { return }
        if isVoiceWarmed(voice.identifier) { return }
        let sample = VipiLanguage.named(language).localName
        let temp = FileManager.default.temporaryDirectory.appendingPathComponent("vipi-warm-\(UUID()).caf")
        defer { try? FileManager.default.removeItem(at: temp) }
        if (try? await voice.render(sample, to: temp)) != nil {
            markVoiceWarmed(voice.identifier)
        }
    }

    private static var voiceInventory: Task<[AVSpeechSynthesisVoice], Never>?
    private static let voiceChangeObserver = NotificationCenter.default.addObserver(
        forName: AVSpeechSynthesizer.availableVoicesDidChangeNotification, object: nil, queue: .main
    ) { _ in
        MainActor.assumeIsolated {
            voiceInventory = nil
            warmedIdentifiers.removeAll()
            failedSystemIdentifiers.removeAll()
        }
    }

    fileprivate static func installedVoices() async -> [AVSpeechSynthesisVoice] {
        _ = voiceChangeObserver
        if let voiceInventory { return await voiceInventory.value }
        // Reuse the in-flight or completed inventory until the OS reports a
        // change. Opening another chat shouldn't repeat a cold catalog query.
        let task = Task.detached(priority: .userInitiated) {
            AVSpeechSynthesisVoice.speechVoices().filter { !$0.voiceTraits.contains(.isNoveltyVoice) }
        }
        voiceInventory = task
        return await task.value
    }
    static func availableLanguageCodes() async -> Set<String> {
        let voices = await installedVoices()
        let codes = Set(voices.compactMap { LocalLanguageCatalog.practiceVoiceCode($0.language) })
        return codes.union(BundledSpeech.availableLanguages).intersection(LocalLanguageCatalog.codes)
    }
    convenience init(language: String) async throws {
        let available = language.components(separatedBy: "-")[0] == "sw" ? [] : await Self.installedVoices()
        try Task.checkCancellation()
        try self.init(language: language, available: available)
    }
    fileprivate init(language: String, available: [AVSpeechSynthesisVoice]) throws {
        self.language = language
        let code = LocalLanguageCatalog.canonicalCode(language)
        let fallback = BundledSpeech.voice(for: code)
        self.bundledFallback = fallback
        if code == "sw", let fallback {
            provider = .bundled(fallback)
            return
        }
        let preferred =
            [
                "en": "en-US", "es": "es-ES", "fr": "fr-FR", "de": "de-DE", "it": "it-IT", "pt": "pt-BR",
                "ar": "ar-001", "zh": "zh-CN", "ja": "ja-JP", "ko": "ko-KR"
            ][language] ?? language
        let matching = available.filter {
            LocalLanguageCatalog.practiceVoiceCode($0.language) == code
                && (!Self.failedSystemIdentifiers.contains($0.identifier) || fallback == nil)
        }.sorted {
            // An explicitly selected dialect takes precedence. For a language
            // without a region, prefer its best installed natural voice.
            if language.contains("-"), ($0.language == preferred) != ($1.language == preferred) {
                return $0.language == preferred
            }
            if $0.quality != $1.quality { return $0.quality.rawValue > $1.quality.rawValue }
            if ($0.language == preferred) != ($1.language == preferred) { return $0.language == preferred }
            if $0.identifier.hasPrefix("com.apple.voice.") != $1.identifier.hasPrefix("com.apple.voice.") {
                return $0.identifier.hasPrefix("com.apple.voice.")
            }
            return $0.identifier < $1.identifier
        }
        if let voice = matching.first {
            provider = .system(voice)
        } else if let fallback {
            provider = .bundled(fallback)
        } else {
            throw LocalSpeechError.missingVoice(language)
        }
    }

    func render(_ text: String, to url: URL) async throws -> RenderedSpeech {
        try Task.checkCancellation()
        guard active == nil, bundledJob == nil, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            text.utf8.count <= FullMessageBudget.recordBytes
        else { throw LocalSpeechError.unavailable }
        switch provider {
        case .bundled(let voice):
            return try await renderBundled(text, voice: voice, to: url)
        case .system(let voice):
            return try await renderSystemWithFallback(text, voice: voice, to: url, fallbackURL: url)
        }
    }

    func renderToMemory(_ text: String, fallbackURL: URL) async throws -> RenderedSpeech {
        try Task.checkCancellation()
        guard active == nil, bundledJob == nil, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            text.utf8.count <= FullMessageBudget.recordBytes
        else { throw LocalSpeechError.unavailable }
        switch provider {
        case .bundled(let voice):
            return try await renderBundled(text, voice: voice, to: fallbackURL)
        case .system(let voice):
            return try await renderSystemWithFallback(text, voice: voice, to: nil, fallbackURL: fallbackURL)
        }
    }

    private func renderBundled(_ text: String, voice: String, to url: URL) async throws -> RenderedSpeech {
        let job = BundledSpeech.Job()
        bundledJob = job
        defer { bundledJob = nil }
        return try await BundledSpeech.shared.render(text, voice: voice, to: url, job: job)
    }

    private func renderSystemWithFallback(
        _ text: String, voice: AVSpeechSynthesisVoice, to url: URL?, fallbackURL: URL
    ) async throws -> RenderedSpeech {
        #if DEBUG
        let allowFallback = qualificationStallTimeout == nil
        #else
        let allowFallback = true
        #endif
        if allowFallback, Self.failedSystemIdentifiers.contains(voice.identifier), let bundledFallback {
            return try await renderBundled(text, voice: bundledFallback, to: fallbackURL)
        }
        do {
            return try await renderSystem(text, voice: voice, to: url)
        } catch let error {
            guard allowFallback, !(error is CancellationError), !Task.isCancelled, let bundledFallback else {
                throw error
            }
            Self.failedSystemIdentifiers.insert(voice.identifier)
            return try await renderBundled(text, voice: bundledFallback, to: fallbackURL)
        }
    }

    private func renderSystem(_ text: String, voice: AVSpeechSynthesisVoice, to url: URL?) async throws
        -> RenderedSpeech
    {
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = voice
        utterance.rate = AVSpeechUtteranceDefaultSpeechRate
        utterance.preUtteranceDelay = 0
        utterance.postUtteranceDelay = 0
        let request = UUID()
        renderID = request
        var deadline: Duration = .seconds(30)
        var initialFrameDeadline: Duration? = bundledFallback != nil ? .seconds(5) : nil
        #if DEBUG
        if let qualificationStallTimeout {
            deadline = qualificationStallTimeout
            initialFrameDeadline = nil
        }
        #endif
        let timeout = Task { @MainActor [weak self] in
            do {
                try await Task.sleep(for: deadline)
                try Task.checkCancellation()
                self?.finish(request: request, error: LocalSpeechError.timedOut)
            } catch {}
        }
        let earlyWatchdog: Task<Void, Never>? = initialFrameDeadline.map { wait in
            Task { @MainActor [weak self] in
                do {
                    try await Task.sleep(for: wait)
                    try Task.checkCancellation()
                    if let self, self.renderID == request, self.active?.hasFrames == false {
                        self.finish(request: request, error: LocalSpeechError.unavailable)
                    }
                } catch {}
            }
        }
        defer {
            timeout.cancel()
            earlyWatchdog?.cancel()
            if renderID == request { active = nil }
        }
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let writer = SpeechFileWriter(url: url, continuation: continuation)
                active = writer
                #if DEBUG
                if qualificationStallTimeout != nil { return }
                #endif
                synth.write(
                    utterance, toBufferCallback: { buffer in writer.accept(buffer) },
                    toMarkerCallback: { markers in writer.acceptMarkers(markers) })
            }
        } onCancel: {
            Task { @MainActor [weak self] in self?.finish(request: request, error: CancellationError()) }
        }
    }
    private func finish(request: UUID, error: Error) {
        guard renderID == request else { return }
        renderID = UUID()
        active?.fail(error)
        active = nil
        synth.stopSpeaking(at: .immediate)
    }
    func stop() {
        bundledJob?.cancel()
        finish(request: renderID, error: CancellationError())
    }
}

/// SDK seam retains the production native synthesizer/file pipeline. Tests can
/// forward through a pair in their own directory without altering user audio.
@MainActor protocol PreparedSpeechPair: AnyObject {
    func prepare(warmups: [String: String]) async throws
    func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech
    func stop()
    func isCached(_ spans: [(text: String, language: String)]) -> Bool
    func prewarm(_ spans: [(text: String, language: String)]) async
}

extension PreparedSpeechPair {
    func isCached(_ spans: [(text: String, language: String)]) -> Bool { false }
    func prewarm(_ spans: [(text: String, language: String)]) async {}
}

@MainActor final class LocalSpeechPair: PreparedSpeechPair {
    private let root: URL
    private let languages: [String]
    private var voices: [String: LocalVoice] = [:]
    private var prepared = false
    private var busy = false
    private var memoryCache: [String: RenderedSpeech] = [:]
    private var memoryOrder: [String] = []
    private var memoryBytes = 0
    private static let maxMemoryBytes = 8 * 1024 * 1024
    #if DEBUG
    /// Simulate incomplete OS marker coverage without altering synthesized audio.
    var qualificationRetainNativeMarkers: Int?
    #endif

    init(source: String, target: String, root: URL) throws {
        self.root = root
        languages = source == target ? [source] : [source, target]
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
    }

    private func cacheIdentity(for spans: [(text: String, language: String)]) -> (
        normalized: [(text: String, language: String)], hash: String, output: URL, metadata: URL
    )? {
        let normalized = SpeechChunks.coalesced(spans)
        guard !normalized.isEmpty else { return nil }
        for span in normalized where voices[span.language] == nil { return nil }
        let identity =
            "native-phrase-pcm-4\0guided\0"
            + normalized.map { $0.language + "\0" + voices[$0.language]!.identifier + "\0" + $0.text }.joined(
                separator: "\0")
        let hash = SHA256.hash(data: Data(identity.utf8)).map { String(format: "%02x", $0) }.joined()
        let output = root.appendingPathComponent(hash + ".caf")
        let metadata = output.appendingPathExtension("words.json")
        return (normalized, hash, output, metadata)
    }

    private func clearMemoryCache() {
        memoryCache.removeAll()
        memoryOrder.removeAll()
        memoryBytes = 0
    }

    private func storeInMemory(hash: String, speech: RenderedSpeech) {
        let bytes = speech.pcm?.byteCount ?? 0
        guard bytes > 0, bytes <= Self.maxMemoryBytes else { return }
        if let existing = memoryCache.removeValue(forKey: hash) {
            memoryBytes -= existing.pcm?.byteCount ?? 0
            memoryOrder.removeAll { $0 == hash }
        }
        memoryCache[hash] = speech
        memoryOrder.append(hash)
        memoryBytes += bytes
        while memoryBytes > Self.maxMemoryBytes, let oldest = memoryOrder.first {
            memoryOrder.removeFirst()
            if let removed = memoryCache.removeValue(forKey: oldest) {
                memoryBytes -= removed.pcm?.byteCount ?? 0
            }
        }
    }

    func isCached(_ spans: [(text: String, language: String)]) -> Bool {
        guard prepared, FileManager.default.fileExists(atPath: root.path),
            let key = cacheIdentity(for: spans)
        else { return false }
        if memoryCache[key.hash] != nil { return true }
        return FileManager.default.fileExists(atPath: key.output.path)
            && FileManager.default.fileExists(atPath: key.metadata.path)
    }

    func prewarm(_ spans: [(text: String, language: String)]) async {
        guard prepared, !busy, !isCached(spans) else { return }
        _ = try? await render(spans)
    }

    func prepare(warmups: [String: String]) async throws {
        if prepared { return }
        guard !busy else { throw LocalSpeechError.unavailable }
        busy = true
        defer { busy = false }
        let installed =
            languages.contains(where: { $0.components(separatedBy: "-")[0] != "sw" })
            ? await LocalVoice.installedVoices() : []
        try Task.checkCancellation()
        var selected: [String: LocalVoice] = [:]
        for language in languages { selected[language] = try LocalVoice(language: language, available: installed) }
        voices = selected
        for (language, voice) in voices {
            guard let text = warmups[language] else { throw LocalSpeechError.unavailable }
            #if DEBUG
            let forceWarmup = voice.qualificationStallTimeout != nil
            #else
            let forceWarmup = false
            #endif
            if !forceWarmup && LocalVoice.isVoiceWarmed(voice.identifier) { continue }
            let file = root.appendingPathComponent("warm-\(UUID()).caf")
            defer { try? FileManager.default.removeItem(at: file) }
            _ = try await voice.render(text, to: file)
            LocalVoice.markVoiceWarmed(voice.identifier)
        }
        prepared = true
    }

    func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech {
        guard prepared else { throw LocalSpeechError.notPrepared }
        guard !busy, !spans.isEmpty, spans.reduce(0, { $0 + $1.text.utf8.count }) <= FullMessageBudget.recordBytes
        else { throw LocalSpeechError.unavailable }
        busy = true
        defer { busy = false }
        for span in spans {
            guard voices[span.language] != nil else { throw LocalSpeechError.missingVoice(span.language) }
        }
        guard let key = cacheIdentity(for: spans) else { throw LocalSpeechError.unavailable }
        let normalized = key.normalized, hash = key.hash, output = key.output, metadata = key.metadata
        if !FileManager.default.fileExists(atPath: root.path) {
            clearMemoryCache()
        } else if let cached = memoryCache[hash], FileManager.default.fileExists(atPath: output.path) {
            memoryOrder.removeAll { $0 == hash }
            memoryOrder.append(hash)
            return cached
        }
        // Older audio has no native timing metadata. Regenerate instead of
        // guessing word timing or showing a whole-message highlight.
        if FileManager.default.fileExists(atPath: output.path),
            let bytes = try? Data(contentsOf: metadata),
            let rawMarks = try? JSONDecoder().decode([SpeechMark].self, from: bytes)
        {
            let marks = SpeechChunks.alignedNativeMarks(rawMarks, spans: normalized)
            var result = try await Task.detached(priority: .userInitiated) {
                var inspected = try Self.inspect(output, loadPCM: true)
                inspected.marks = marks
                return inspected
            }.value
            storeInMemory(hash: hash, speech: result)
            return result
        }
        try? FileManager.default.removeItem(at: output)
        var parts: [JoinedInput] = [], temporary: [URL] = []
        defer { for part in temporary { try? FileManager.default.removeItem(at: part) } }
        for span in normalized {
            let fallback = root.appendingPathComponent("span-\(UUID()).caf")
            temporary.append(fallback)
            var native = try await voices[span.language]!.renderToMemory(span.text, fallbackURL: fallback)
            let nativeBytesPerFrame: Int
            let nativeFrames: Int
            if let pcm = native.pcm {
                nativeBytesPerFrame = 4
                nativeFrames = pcm.samples.count / max(1, Int(pcm.channels))
            } else {
                let nativeFile = try AVAudioFile(forReading: native.file)
                nativeBytesPerFrame = max(1, Int(nativeFile.processingFormat.streamDescription.pointee.mBytesPerFrame))
                nativeFrames = Int(nativeFile.length)
            }
            native.marks = SpeechChunks.alignedNativeMarks(
                native.marks.filter {
                    $0.byteSampleOffset >= 0 && $0.byteSampleOffset / nativeBytesPerFrame < nativeFrames
                }, text: span.text, language: span.language)
            #if DEBUG
            if let count = qualificationRetainNativeMarkers { native.marks = Array(native.marks.prefix(count)) }
            #endif
            // Word callbacks are optional. Resynthesizing words one at a time
            // changes the speaker’s cadence and loses punctuation context.
            // Derive missing visual timing from this same recording.
            if !SpeechChunks.marksCoverWords(native.marks, text: span.text, language: span.language) {
                let words = SpeechChunks.wordRanges(span.text, language: span.language)
                if words.count == 1, let word = words.first {
                    // This entire rendered file belongs to one practice word.
                    // Its measured start is sufficient even without a callback.
                    native.marks = [
                        .init(
                            start: word.location, length: word.length, byteSampleOffset: 0,
                            source: "measured_single_word_pcm")
                    ]
                } else {
                    let marks = native.marks
                    let pcm = native.pcm
                    let partFile = native.file
                    native.marks = try await Task.detached(priority: .userInitiated) {
                        if let pcm {
                            return Self.guidedMarks(pcm: pcm, text: span.text, language: span.language, marks: marks)
                        }
                        return try Self.guidedMarks(
                            file: partFile, text: span.text, language: span.language, marks: marks)
                    }.value
                }
            }
            parts.append(
                .init(file: native.pcm == nil ? native.file : nil, timing: native, textLength: span.text.utf16.count))
        }
        let inputs = parts
        let result = try await Task.detached(priority: .userInitiated) { [inputs, output, metadata] in
            let rendered = try Self.join(inputs, to: output)
            try JSONEncoder().encode(rendered.marks).write(to: metadata, options: .atomic)
            Self.pruneCache(in: output.deletingLastPathComponent(), keeping: output)
            return rendered
        }.value
        storeInMemory(hash: hash, speech: result)
        return result
    }

    func stop() { for voice in voices.values { voice.stop() } }

    private struct JoinedInput: Sendable {
        let file: URL?
        let timing: RenderedSpeech
        let textLength: Int
    }

    private nonisolated static func guidedMarks(
        pcm: BufferedPCM, text: String, language: String, marks: [SpeechMark]
    ) -> [SpeechMark] {
        let frames = pcm.samples.count / max(1, Int(pcm.channels))
        let window = max(1, Int(pcm.sampleRate * 0.01))
        guard frames > 0, pcm.sampleRate > 0 else { return [] }
        var energy: [Float] = []
        energy.reserveCapacity((frames + window - 1) / window)
        for start in stride(from: 0, to: frames, by: window) {
            let end = min(frames, start + window)
            var sum: Float = 0
            for i in start..<end {
                let value = pcm.samples[i]
                sum += value * value
            }
            energy.append(sqrt(sum / Float(end - start)))
        }
        let voiced = SpeechWordTiming.regions(
            energy: energy, window: window, frames: frames, sampleRate: pcm.sampleRate)
        return SpeechWordTiming.interpolate(
            text: text, language: language, marks: marks, regions: voiced,
            frames: frames, bytesPerFrame: 4, sampleRate: pcm.sampleRate)
    }

    private nonisolated static func guidedMarks(file url: URL, text: String, language: String, marks: [SpeechMark])
        throws -> [SpeechMark]
    {
        let file = try AVAudioFile(forReading: url), format = file.processingFormat
        let frames = Int(file.length), window = max(1, Int(format.sampleRate * 0.01))
        guard frames > 0, frames < 10_000_000,
            let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(window * 40))
        else { throw LocalSpeechError.invalidAudio }
        var energy: [Float] = []
        while file.framePosition < file.length {
            try Task.checkCancellation()
            try file.read(into: buffer)
            guard buffer.frameLength > 0, let pcm = buffer.floatChannelData else { break }
            for start in stride(from: 0, to: Int(buffer.frameLength), by: window) {
                let end = min(Int(buffer.frameLength), start + window)
                var sum: Float = 0
                for i in start..<end {
                    let value = pcm[0][i]
                    sum += value * value
                }
                energy.append(sqrt(sum / Float(end - start)))
            }
        }
        let voiced = SpeechWordTiming.regions(
            energy: energy, window: window, frames: frames, sampleRate: format.sampleRate)
        return SpeechWordTiming.interpolate(
            text: text, language: language, marks: marks, regions: voiced,
            frames: frames, bytesPerFrame: Int(format.streamDescription.pointee.mBytesPerFrame),
            sampleRate: format.sampleRate)
    }

    private nonisolated static func pruneCache(in root: URL, keeping output: URL) {
        let keys: Set<URLResourceKey> = [.fileSizeKey, .contentModificationDateKey]
        guard
            let files = try? FileManager.default.contentsOfDirectory(at: root, includingPropertiesForKeys: Array(keys))
        else { return }
        let cached = files.filter {
            $0.pathExtension == "caf"
                && $0.deletingPathExtension().lastPathComponent.range(of: "^[a-f0-9]{64}$", options: .regularExpression)
                    != nil
        }
        .compactMap { url -> (url: URL, bytes: Int, date: Date)? in
            guard let values = try? url.resourceValues(forKeys: keys) else { return nil }
            return (url, values.fileSize ?? 0, values.contentModificationDate ?? .distantPast)
        }.sorted { $0.date < $1.date }
        var total = cached.reduce(0) { $0 + $1.bytes }
        for file in cached where file.url != output {
            guard total > 64 * 1024 * 1024 else { break }
            do {
                try FileManager.default.removeItem(at: file.url)
                try? FileManager.default.removeItem(at: file.url.appendingPathExtension("words.json"))
                total -= file.bytes
            } catch {}
        }
    }

    private nonisolated static func inspect(_ url: URL, loadPCM: Bool = false) throws -> RenderedSpeech {
        let file = try AVAudioFile(forReading: url)
        guard file.length > 0 else { throw LocalSpeechError.invalidAudio }
        var pcm: BufferedPCM? = nil
        if loadPCM, file.length < 10_000_000,
            let buffer = AVAudioPCMBuffer(
                pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(file.length))
        {
            try file.read(into: buffer)
            if buffer.frameLength > 0, let channel = buffer.floatChannelData?[0] {
                let count = Int(buffer.frameLength)
                pcm = BufferedPCM(
                    sampleRate: file.processingFormat.sampleRate,
                    channels: file.processingFormat.channelCount,
                    samples: Array(UnsafeBufferPointer(start: channel, count: count)))
            }
        }
        return RenderedSpeech(
            file: url, milliseconds: Double(file.length) * 1000 / file.processingFormat.sampleRate,
            sampleRate: file.processingFormat.sampleRate, channels: file.processingFormat.channelCount, pcm: pcm)
    }

    private nonisolated static func join(_ inputs: [JoinedInput], to output: URL) throws -> RenderedSpeech {
        let temporary = output.deletingLastPathComponent().appendingPathComponent("joined-\(UUID()).caf")
        defer { try? FileManager.default.removeItem(at: temporary) }
        let format = AVAudioFormat(standardFormatWithSampleRate: 24_000, channels: 1)!
        var destination: AVAudioFile? = try AVAudioFile(forWriting: temporary, settings: format.settings)
        var frames = 0
        var boundaries: [Int] = [], marks: [SpeechMark] = [], textOffset = 0
        var joinedSamples: [Float] = []
        for part in inputs {
            let inputRate: Double
            let inputBytesPerFrame: Int
            let converted: AVAudioPCMBuffer
            let convertedSamples: [Float]
            if let sourcePCM = part.timing.pcm {
                inputRate = sourcePCM.sampleRate
                inputBytesPerFrame = 4
                if sourcePCM.sampleRate == format.sampleRate && sourcePCM.channels == format.channelCount,
                    let direct = sourcePCM.makePCMBuffer()
                {
                    converted = direct
                    convertedSamples = sourcePCM.samples
                } else {
                    guard let buffer = sourcePCM.makePCMBuffer(),
                        let converter = AVAudioConverter(from: buffer.format, to: format),
                        let out = AVAudioPCMBuffer(
                            pcmFormat: format,
                            frameCapacity: AVAudioFrameCount(
                                ceil(Double(buffer.frameLength) * format.sampleRate / buffer.format.sampleRate)) + 64)
                    else { throw LocalSpeechError.invalidAudio }
                    let provider = ConverterInput(buffer)
                    var error: NSError?
                    let status = converter.convert(to: out, error: &error) { _, state in provider.next(state) }
                    guard status != .error, error == nil, out.frameLength > 0, let channel = out.floatChannelData?[0]
                    else { throw error ?? LocalSpeechError.invalidAudio as NSError }
                    converted = out
                    convertedSamples = Array(UnsafeBufferPointer(start: channel, count: Int(out.frameLength)))
                }
            } else if let fileURL = part.file {
                let input = try AVAudioFile(forReading: fileURL)
                guard input.length > 0, input.length < 10_000_000,
                    let buffer = AVAudioPCMBuffer(
                        pcmFormat: input.processingFormat, frameCapacity: AVAudioFrameCount(input.length))
                else { throw LocalSpeechError.invalidAudio }
                try input.read(into: buffer)
                guard let converter = AVAudioConverter(from: input.processingFormat, to: format),
                    let out = AVAudioPCMBuffer(
                        pcmFormat: format,
                        frameCapacity: AVAudioFrameCount(
                            ceil(Double(buffer.frameLength) * format.sampleRate / buffer.format.sampleRate)) + 64)
                else { throw LocalSpeechError.invalidAudio }
                let provider = ConverterInput(buffer)
                var error: NSError?
                let status = converter.convert(to: out, error: &error) { _, state in provider.next(state) }
                guard status != .error, error == nil, out.frameLength > 0, let channel = out.floatChannelData?[0]
                else { throw error ?? LocalSpeechError.invalidAudio as NSError }
                inputRate = input.processingFormat.sampleRate
                inputBytesPerFrame = max(1, Int(input.processingFormat.streamDescription.pointee.mBytesPerFrame))
                converted = out
                convertedSamples = Array(UnsafeBufferPointer(start: channel, count: Int(out.frameLength)))
            } else {
                throw LocalSpeechError.invalidAudio
            }
            if frames > 0 { boundaries.append(frames) }
            for mark in part.timing.marks
            where mark.start >= 0 && mark.start <= part.textLength && mark.length > 0
                && mark.length <= part.textLength - mark.start
            {
                let localFrame = Double(mark.byteSampleOffset) / Double(inputBytesPerFrame)
                let outputFrame =
                    frames + Int((localFrame * format.sampleRate / inputRate).rounded())
                guard outputFrame >= frames, outputFrame < frames + Int(converted.frameLength) else { continue }
                let outputBytes = Int(format.streamDescription.pointee.mBytesPerFrame)
                let end = mark.endByteSampleOffset.map { offset in
                    let local = Double(offset) / Double(inputBytesPerFrame)
                    return min(
                        frames + Int(converted.frameLength),
                        frames + Int((local * format.sampleRate / inputRate).rounded()))
                        * outputBytes
                }
                marks.append(
                    .init(
                        start: textOffset + mark.start, length: mark.length,
                        byteSampleOffset: outputFrame * outputBytes, source: mark.source, endByteSampleOffset: end))
            }
            textOffset += part.textLength
            try destination!.write(from: converted)
            joinedSamples.append(contentsOf: convertedSamples)
            frames += Int(converted.frameLength)
        }
        destination = nil
        try FileManager.default.moveItem(at: temporary, to: output)
        let pcm = BufferedPCM(sampleRate: format.sampleRate, channels: format.channelCount, samples: joinedSamples)
        return RenderedSpeech(
            file: output,
            milliseconds: Double(frames) * 1000 / format.sampleRate,
            sampleRate: format.sampleRate,
            channels: format.channelCount,
            marks: marks,
            boundaryFrames: boundaries,
            pcm: pcm)
    }
}
