import AVFoundation
import Foundation
import VipiCore

enum VoiceQualityTier: Equatable, Sendable {
    case neural
    case applePremiumOrEnhanced
    case appleDefault
    case bundledFallback
}

/// One prepared local synthesizer per language. It speaks the original script.
@MainActor final class LocalVoice {
    let language: String
    private enum Provider {
        case neural(NeuralVoiceSpec)
        case system(AVSpeechSynthesisVoice)
        case bundled(String)
    }
    private var provider: Provider
    private let systemFallback: AVSpeechSynthesisVoice?
    private let bundledFallback: String?
    var identifier: String {
        switch provider {
        case .neural(let spec): NeuralSpeech.identifier(for: spec)
        case .system(let voice): voice.identifier
        case .bundled(let voice): BundledSpeech.identifier(for: voice)
        }
    }
    var qualityTier: VoiceQualityTier {
        switch provider {
        case .neural: .neural
        case .system(let voice): voice.quality == .default ? .appleDefault : .applePremiumOrEnhanced
        case .bundled: .bundledFallback
        }
    }
    var usingBundledFallback: Bool { qualityTier == .bundledFallback }
    var needsBetterVoice: Bool { usingBundledFallback }

    private let synth = AVSpeechSynthesizer()
    private var active: SpeechFileWriter?
    private var bundledJob: BundledSpeech.Job?
    private var neuralJob: NeuralSpeech.Job?
    private var renderID = UUID()
    #if DEBUG
    /// Controlled stalled callback qualification; never enabled by app UI.
    var qualificationStallTimeout: Duration?
    #endif

    private static var warmedIdentifiers: Set<String> = []
    private static var failedSystemIdentifiers: Set<String> = []
    private static var failedNeuralIdentifiers: Set<String> = []
    static func isVoiceWarmed(_ identifier: String) -> Bool { warmedIdentifiers.contains(identifier) }
    static func markVoiceWarmed(_ identifier: String) { warmedIdentifiers.insert(identifier) }
    static func invalidateVoice(identifier: String) {
        warmedIdentifiers.remove(identifier)
        failedNeuralIdentifiers.remove(identifier)
    }
    static func clearFailedNeuralIdentifiers() {
        failedNeuralIdentifiers.removeAll()
    }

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

    static func installedVoices() async -> [AVSpeechSynthesisVoice] {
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
        let storage = NeuralVoiceStore.shared.storage
        let neural = await Task.detached(priority: .utility) { storage.installedLanguages() }.value
        return codes.union(BundledSpeech.availableLanguages).union(neural).intersection(LocalLanguageCatalog.codes)
    }
    convenience init(language: String) async throws {
        let available = LocalLanguageCatalog.canonicalCode(language) == "sw" ? [] : await Self.installedVoices()
        try Task.checkCancellation()
        try self.init(language: language, available: available)
    }
    init(
        language: String,
        available: [AVSpeechSynthesisVoice],
        neuralStorage: NeuralVoiceStorage = NeuralVoiceStore.shared.storage,
        neuralRuntimeAvailable: Bool = NeuralSpeech.isRuntimeAvailable
    ) throws {
        self.language = language
        let code = LocalLanguageCatalog.canonicalCode(language)
        let fallback = BundledSpeech.voice(for: code)
        self.bundledFallback = fallback

        let preferred =
            [
                "en": "en-US", "es": "es-ES", "fr": "fr-FR", "de": "de-DE", "it": "it-IT", "pt": "pt-BR",
                "ar": "ar-001", "zh": "zh-CN", "ja": "ja-JP", "ko": "ko-KR"
            ][language] ?? language
        let matching =
            code == "sw"
            ? []
            : available.filter {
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
        self.systemFallback = matching.first

        // Priority 1: Installed Vipi Neural VITS voice (Swahili, any language without a native
        // Apple voice, or any language where the user explicitly installed the neural pack).
        if neuralRuntimeAvailable,
            let installedNeural = neuralStorage.installedFiles(for: code),
            !Self.failedNeuralIdentifiers.contains(NeuralSpeech.identifier(for: installedNeural.spec))
        {
            provider = .neural(installedNeural.spec)
            return
        }
        // Priority 2: Installed Apple AVSpeechSynthesisVoice (Premium > Enhanced > Default).
        if let voice = matching.first {
            provider = .system(voice)
        } else if let fallback {
            // Priority 3: Bundled eSpeak-NG as last-resort fallback.
            provider = .bundled(fallback)
        } else {
            throw LocalSpeechError.missingVoice(language)
        }
    }

    func render(_ text: String, to url: URL) async throws -> RenderedSpeech {
        try Task.checkCancellation()
        guard active == nil, bundledJob == nil, neuralJob == nil,
            !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            text.utf8.count <= FullMessageBudget.recordBytes
        else { throw LocalSpeechError.unavailable }
        switch provider {
        case .neural(let spec):
            return try await renderNeuralWithFallback(text, spec: spec, to: url, fallbackURL: url)
        case .bundled(let voice):
            return try await renderBundled(text, voice: voice, to: url)
        case .system(let voice):
            return try await renderSystemWithFallback(text, voice: voice, to: url, fallbackURL: url)
        }
    }

    func renderToMemory(_ text: String, fallbackURL: URL) async throws -> RenderedSpeech {
        try Task.checkCancellation()
        guard active == nil, bundledJob == nil, neuralJob == nil,
            !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            text.utf8.count <= FullMessageBudget.recordBytes
        else { throw LocalSpeechError.unavailable }
        switch provider {
        case .neural(let spec):
            return try await renderNeuralWithFallback(text, spec: spec, to: nil, fallbackURL: fallbackURL)
        case .bundled(let voice):
            return try await renderBundled(text, voice: voice, to: fallbackURL)
        case .system(let voice):
            return try await renderSystemWithFallback(text, voice: voice, to: nil, fallbackURL: fallbackURL)
        }
    }

    private func renderNeuralWithFallback(
        _ text: String, spec: NeuralVoiceSpec, to url: URL?, fallbackURL: URL
    ) async throws -> RenderedSpeech {
        let job = NeuralSpeech.Job()
        neuralJob = job
        defer { neuralJob = nil }
        do {
            return try await NeuralSpeech.shared.render(text, language: spec.language, to: url, job: job)
        } catch let error {
            guard !(error is CancellationError), !Task.isCancelled else { throw error }
            Self.failedNeuralIdentifiers.insert(NeuralSpeech.identifier(for: spec))
            if let systemFallback {
                provider = .system(systemFallback)
                return try await renderSystemWithFallback(
                    text, voice: systemFallback, to: url, fallbackURL: fallbackURL)
            }
            if let bundledFallback {
                provider = .bundled(bundledFallback)
                return try await renderBundled(text, voice: bundledFallback, to: fallbackURL)
            }
            throw error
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
            provider = .bundled(bundledFallback)
            return try await renderBundled(text, voice: bundledFallback, to: fallbackURL)
        }
        do {
            return try await renderSystem(text, voice: voice, to: url)
        } catch let error {
            guard allowFallback, !(error is CancellationError), !Task.isCancelled, let bundledFallback else {
                throw error
            }
            Self.failedSystemIdentifiers.insert(voice.identifier)
            provider = .bundled(bundledFallback)
            return try await renderBundled(text, voice: bundledFallback, to: fallbackURL)
        }
    }

    private func renderSystem(_ text: String, voice: AVSpeechSynthesisVoice, to url: URL?) async throws
        -> RenderedSpeech
    {
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = voice
        // Render cached PCM at 1.0x default rate; SpeechPlayback applies repeat-tap cadence
        // via AVAudioUnitTimePitch across all synthesis tiers without double-slowing cached audio.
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
        neuralJob?.cancel()
        bundledJob?.cancel()
        finish(request: renderID, error: CancellationError())
    }
}
