import AVFoundation
import Foundation
import Observation
import VipiCore

enum SpeechState { case preparing, ready, rendering, playing, unavailable }

/// Ownership: Per-conversation audio playback controller owning one `AVAudioEngine`,
/// one `AVAudioPlayerNode`, shared `AVAudioSession` handoff, and word-highlight tracking.
/// Threading: `@MainActor @Observable`; increments `epoch` on every stop/switch so late
/// synthesis or `dataPlayedBack` callbacks from prior messages are safely ignored.
/// Security: Never persists raw plaintext outside the erasable speech cache directory
/// and stops immediately on backgrounding, audio interruptions, or voice unavailability.
@MainActor @Observable final class SpeechPlayback: NSObject {
    private final class CleanupBox: @unchecked Sendable {
        var observers: [NSObjectProtocol] = []
        var preparation: Task<Void, Never>?
        var rendering: Task<Void, Never>?
        var prewarmTask: Task<Void, Never>?
        var wordTracking: Task<Void, Never>?
        var autoDownloadTask: Task<Void, Never>?
        var modeLabelFadeTask: Task<Void, Never>?
        var player: AVAudioPlayerNode?
        var engine: AVAudioEngine?

        func teardown() {
            wordTracking?.cancel()
            wordTracking = nil
            modeLabelFadeTask?.cancel()
            modeLabelFadeTask = nil
            prewarmTask?.cancel()
            prewarmTask = nil
            rendering?.cancel()
            rendering = nil
            preparation?.cancel()
            preparation = nil
            autoDownloadTask?.cancel()
            autoDownloadTask = nil
            player?.stop()
            engine?.stop()
            player = nil
            engine = nil
            observers.forEach(NotificationCenter.default.removeObserver)
            observers.removeAll()
        }

        deinit { teardown() }
    }

    @ObservationIgnored private let cleanup = CleanupBox()
    let pronunciationStore: NativePronunciationStore
    private var pair: (any PreparedSpeechPair)?
    var activeSpeechPair: (any PreparedSpeechPair)? { pair }
    private let pairFactory: (String, String, URL) throws -> any PreparedSpeechPair
    private let autoDownloadNeuralVoice: Bool
    private var clock: @MainActor () -> TimeInterval
    func clockValue() -> TimeInterval { clock() }
    private var autoDownloadTask: Task<Void, Never>? {
        get { cleanup.autoDownloadTask }
        set { cleanup.autoDownloadTask = newValue }
    }
    private var autoDownloadRequestedLanguages: Set<String> = []
    init(
        autoDownloadNeuralVoice: Bool = false,
        pronunciationStore: NativePronunciationStore = .shared,
        pairFactory: @escaping (String, String, URL) throws -> any PreparedSpeechPair = {
            try LocalSpeechPair(source: $0, target: $1, root: $2)
        }
    ) {
        self.autoDownloadNeuralVoice = autoDownloadNeuralVoice
        self.pronunciationStore = pronunciationStore
        self.clock = { ProcessInfo.processInfo.systemUptime }
        self.pairFactory = pairFactory
        super.init()
    }

    deinit {
        cleanup.teardown()
    }

    convenience init(
        autoDownloadNeuralVoice: Bool = false, pronunciationStore: NativePronunciationStore = .shared,
        clock: @escaping @MainActor () -> TimeInterval,
        pairFactory: @escaping (String, String, URL) throws -> any PreparedSpeechPair = {
            try LocalSpeechPair(source: $0, target: $1, root: $2)
        }
    ) {
        self.init(
            autoDownloadNeuralVoice: autoDownloadNeuralVoice, pronunciationStore: pronunciationStore,
            pairFactory: pairFactory)
        self.clock = clock
    }
    private var player: AVAudioPlayerNode? {
        get { cleanup.player }
        set { cleanup.player = newValue }
    }
    private var timePitch: AVAudioUnitTimePitch?
    private var engine: AVAudioEngine? {
        get { cleanup.engine }
        set { cleanup.engine = newValue }
    }
    private var engineFormat: AVAudioFormat?
    private var cyclePolicy = PronunciationPlaybackCyclePolicy()
    private(set) var activePronunciationDecision: PronunciationCycleDecision?
    private(set) var transientModeLabel: String?
    private(set) var transientModeMessageID: String?
    private(set) var activeRate: Double = PronunciationPlaybackCyclePolicy.normalRate
    func resetCyclePolicy() { cyclePolicy.reset() }
    func nextCycleDecision(
        targetID: String, capabilities: PronunciationCapabilities, nowMs: Int64
    ) -> PronunciationCycleDecision? {
        cyclePolicy.nextDecision(targetID: targetID, capabilities: capabilities, nowMs: nowMs)
    }
    func updateTransientMode(label: String?, messageID: String?) {
        transientModeLabel = label
        transientModeMessageID = messageID
    }
    func replaceModeLabelFadeTask(_ task: Task<Void, Never>?) {
        cleanup.modeLabelFadeTask?.cancel()
        cleanup.modeLabelFadeTask = task
    }
    var activeTimePitchRate: Float? { timePitch?.rate }
    var activeTimePitchCents: Float? { timePitch?.pitch }
    static func utteranceRate(for cadenceRate: Double) -> Float {
        SpeechCadencePolicy.utteranceRate(
            for: cadenceRate,
            defaultRate: AVSpeechUtteranceDefaultSpeechRate,
            minRate: AVSpeechUtteranceMinimumSpeechRate,
            maxRate: AVSpeechUtteranceMaximumSpeechRate
        )
    }
    private var scheduled: Set<UUID> = []
    private var schedulingFinished = false
    private(set) var outputUnderruns = 0
    private var preparation: Task<Void, Never>? {
        get { cleanup.preparation }
        set { cleanup.preparation = newValue }
    }
    private var preparationID = UUID()
    private var rendering: Task<Void, Never>? {
        get { cleanup.rendering }
        set { cleanup.rendering = newValue }
    }
    private struct PrewarmRequest {
        let message: String
        let chunks: [[(text: String, language: String)]]
    }
    private var prewarmQueue: [PrewarmRequest] = []
    private var prewarmQueued = Set<String>()
    private var prewarmTask: Task<Void, Never>? {
        get { cleanup.prewarmTask }
        set { cleanup.prewarmTask = newValue }
    }
    private var prewarmRendering = false
    struct ActiveWord: Equatable {
        let range: NSRange
        let text: String
    }
    private(set) var activeWord: ActiveWord?
    struct TimedWord {
        let range: NSRange
        let text: String
        let start: Int64
        var end: Int64
    }
    var timedWords: [TimedWord] = []
    private var wordTracking: Task<Void, Never>? {
        get { cleanup.wordTracking }
        set { cleanup.wordTracking = newValue }
    }
    var scheduledFrames: Int64 = 0
    private func trackWords(request: Int) {
        guard wordTracking == nil else { return }
        wordTracking = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                guard let self, request == self.epoch, let node = self.player else { return }
                if let time = node.lastRenderTime.flatMap({ node.playerTime(forNodeTime: $0) }) {
                    let sample = time.sampleTime
                    let word = self.timedWords.first { sample >= $0.start && sample < $0.end }
                    let next = word.map { ActiveWord(range: $0.range, text: $0.text) }
                    if self.activeWord != next {
                        self.activeWord = next
                        LiveImmersionQualification.recordSpeechActiveWord(
                            messageID: self.activeMessage ?? "", sampleTime: sample,
                            start: next?.range.location ?? -1, length: next?.range.length ?? 0)
                    }
                }
                do { try await Task.sleep(for: .milliseconds(20)) } catch { return }
            }
        }
    }
    private var observers: [NSObjectProtocol] {
        get { cleanup.observers }
        set { cleanup.observers = newValue }
    }
    private var epoch = 0
    private var ready = false
    // AVAudioSession is shared by every conversation and the tutorial.
    private static weak var sessionOwner: SpeechPlayback?
    static func stopActiveSession() { sessionOwner?.stop() }
    @ObservationIgnored var onUnavailable: (() -> Void)?
    @ObservationIgnored var onInterruption: (() -> Void)?
    private(set) var state: SpeechState = .preparing {
        didSet { if state == .unavailable { onUnavailable?() } }
    }
    private(set) var error: String?
    private(set) var usingBundledFallback = false
    private(set) var needsBetterVoice = false
    private(set) var activeMessage: String?
    private(set) var activeFace: ImmersionTextFace?
    private(set) var activePracticeWordID: Int?
    func matchesDisplayedFace(_ face: ImmersionTextFace?) -> Bool { activeFace == face }
    private(set) var autoplayOwned = false
    struct Completion: Equatable {
        let serial: UInt64
        let message: String
        let succeeded: Bool
    }
    private(set) var playbackSerial: UInt64 = 0
    private(set) var lastCompletion: Completion?
    private func completed(_ message: String, succeeded: Bool) {
        if succeeded {
            cyclePolicy.onPlaybackEnded(targetID: message, nowMs: currentClockMs())
        }
        lastCompletion = .init(serial: playbackSerial, message: message, succeeded: succeeded)
        stop()
    }
    #if DEBUG
    /// Component-only preparation failure injection; no account or audio state.
    var qualificationPrepare: (() async throws -> Void)?
    #endif
    private func prepareVoices(source: String, target: String, warmups: [String: String]) async throws {
        #if DEBUG
        if let qualificationPrepare {
            try await qualificationPrepare()
            return
        }
        #endif
        let next = try pairFactory(source, target, MessageSpeechCache.directory)
        pair = next
        await pronunciationStore.warmLanguage(source)
        if target != source {
            await pronunciationStore.warmLanguage(target)
        }
        try await next.prepare(warmups: warmups)
    }

    func reloadVoice(source: String, target: String, warmups: [String: String]) {
        close()
        prepare(source: source, target: target, warmups: warmups)
    }

    func prepare(source: String, target: String, warmups: [String: String]) {
        guard !ready, preparation == nil else { return }
        state = .preparing
        error = nil
        if observers.isEmpty {
            for name in [
                AVAudioSession.interruptionNotification, AVAudioSession.routeChangeNotification,
                AVAudioSession.mediaServicesWereResetNotification
            ] {
                observers.append(
                    NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) {
                        [weak self] note in
                        if name == AVAudioSession.routeChangeNotification,
                            (note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt)
                                != AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue
                        {
                            return
                        }
                        if name == AVAudioSession.interruptionNotification,
                            (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt)
                                != AVAudioSession.InterruptionType.began.rawValue
                        {
                            return
                        }
                        Task { @MainActor [weak self] in
                            guard let self else { return }
                            if name == AVAudioSession.mediaServicesWereResetNotification {
                                self.player = nil
                                self.timePitch = nil
                                self.engine = nil
                                self.engineFormat = nil
                            }
                            self.onInterruption?()
                            self.stop()
                            self.resetCyclePolicy()
                        }
                    })
            }
        }
        let preparationID = UUID()
        self.preparationID = preparationID
        preparation = Task { [weak self] in
            guard let self else { return }
            defer { if self.preparationID == preparationID { self.preparation = nil } }
            do {
                try await self.prepareVoices(source: source, target: target, warmups: warmups)
                try Task.checkCancellation()
                guard self.preparationID == preparationID else { return }
                self.ready = true
                self.usingBundledFallback = self.pair?.usingBundledFallback ?? false
                self.needsBetterVoice = self.pair?.needsBetterVoice ?? false
                self.state = .ready
                if self.autoDownloadNeuralVoice, self.needsBetterVoice {
                    let targetCode = LocalLanguageCatalog.canonicalCode(target)
                    if NeuralVoiceCatalog.forLanguage(targetCode) != nil,
                        !self.autoDownloadRequestedLanguages.contains(targetCode)
                    {
                        self.autoDownloadRequestedLanguages.insert(targetCode)
                        self.autoDownloadTask?.cancel()
                        self.autoDownloadTask = Task { @MainActor in
                            await NeuralVoiceStore.shared.autoDownloadIfNeeded(
                                language: targetCode, allowCellular: false)
                        }
                    }
                }
                self.drainPrewarm()
            } catch is CancellationError {
                guard self.preparationID == preparationID, !Task.isCancelled else { return }
                self.error = String(localized: "Voices couldn’t get ready. Try again.")
                self.state = .unavailable
            } catch LocalSpeechError.missingVoice(let language) {
                guard self.preparationID == preparationID else { return }
                self.error = String(
                    localized:
                        "Add a \(VipiLanguage.named(language).localizedName) voice in Settings → Accessibility → Spoken Content → Voices, then retry."
                )
                self.state = .unavailable
            } catch {
                guard self.preparationID == preparationID else { return }
                self.error = String(localized: "Voices couldn’t get ready. Try again.")
                self.state = .unavailable
            }
        }
    }

    func prewarm(message: String, spans: [(text: String, language: String)], pauseBetweenSpans: Bool = false) {
        guard ready, let pair, activeMessage != message, !prewarmQueued.contains(message) else { return }
        guard spans.reduce(0, { $0 + $1.text.utf8.count }) <= FullMessageBudget.recordBytes else { return }
        let chunks =
            pauseBetweenSpans
            ? spans.flatMap { SpeechChunks.plan([$0]) }
            : SpeechChunks.sentencePlan(spans)
        let speakable = chunks.filter { $0.contains(where: { SpeechChunks.hasSpokenContent($0.text) }) }
        guard let first = speakable.first, !pair.isCached(first) else { return }
        if prewarmQueue.count >= 12 {
            let dropped = prewarmQueue.removeFirst()
            prewarmQueued.remove(dropped.message)
        }
        prewarmQueued.insert(message)
        prewarmQueue.append(.init(message: message, chunks: Array(speakable.prefix(2))))
        drainPrewarm()
    }

    private func cancelPrewarm() {
        prewarmTask?.cancel()
        prewarmQueue.removeAll()
        prewarmQueued.removeAll()
        if prewarmRendering {
            pair?.stop()
            prewarmRendering = false
        }
    }

    private func drainPrewarm() {
        guard ready, activeMessage == nil, rendering == nil, prewarmTask == nil, !prewarmQueue.isEmpty else { return }
        let request = prewarmQueue.removeFirst()
        prewarmTask = Task(priority: .utility) { @MainActor [weak self] in
            guard let self else { return }
            defer {
                self.prewarmRendering = false
                self.prewarmTask = nil
                self.drainPrewarm()
            }
            guard !Task.isCancelled, self.ready, self.activeMessage == nil, self.rendering == nil,
                let pair = self.pair
            else { return }
            for chunk in request.chunks {
                guard !Task.isCancelled, self.activeMessage == nil, self.rendering == nil else { return }
                self.prewarmRendering = true
                await pair.prewarm(chunk)
                self.prewarmRendering = false
            }
        }
    }

    /// Start or replace practice playback without toggling the selected item off.
    func start(
        message: String, spans: [(text: String, language: String)], autoplay: Bool = false,
        pauseBetweenSpans: Bool = false, face: ImmersionTextFace? = nil, wordID: Int? = nil
    ) {
        if activeMessage == message { stop() }
        beginPlayback(
            message: message, spans: spans, autoplay: autoplay,
            pauseBetweenSpans: pauseBetweenSpans, face: face, wordID: wordID)
    }

    /// One-tap degrading human-first playback cycle (advances even mid-playback, wraps cleanly).
    func cycleTap(
        message: String, spans: [(text: String, language: String)],
        pauseBetweenSpans: Bool = false, face: ImmersionTextFace? = nil, wordID: Int? = nil
    ) {
        beginPlayback(
            message: message, spans: spans, autoplay: false,
            pauseBetweenSpans: pauseBetweenSpans, face: face, wordID: wordID)
    }

    func toggle(
        message: String, spans: [(text: String, language: String)], pauseBetweenSpans: Bool = false,
        face: ImmersionTextFace? = nil, wordID: Int? = nil
    ) {
        if activeMessage == message {
            stop()
            return
        }
        beginPlayback(
            message: message, spans: spans, autoplay: false,
            pauseBetweenSpans: pauseBetweenSpans, face: face, wordID: wordID)
    }

    private func beginPlayback(
        message: String, spans: [(text: String, language: String)], autoplay: Bool,
        pauseBetweenSpans: Bool, face: ImmersionTextFace?, wordID: Int?
    ) {
        guard ready, let pair else { return }
        LiveImmersionQualification.recordSpeech(message, spans: spans)
        let previous = rendering
        let priorPrewarm = prewarmTask
        stop()
        let initialDecision = resolveNextPlaybackDecision(message: message, spans: spans, autoplay: autoplay)
        let request = epoch
        playbackSerial &+= 1
        activeMessage = message
        activeFace = face
        activePracticeWordID = wordID
        activePronunciationDecision = initialDecision
        activeRate = initialDecision.playbackRate
        autoplayOwned = autoplay
        state = .rendering
        error = nil
        if !autoplay {
            presentTransientMode(decision: initialDecision, messageID: message)
        }
        rendering = Task { [weak self] in
            defer {
                if let self, request == self.epoch { self.rendering = nil }
            }
            // Await cancellation cleanup before reusing AVSpeechSynthesizer.
            await priorPrewarm?.value
            await previous?.value
            guard let self, !Task.isCancelled, request == self.epoch else { return }
            do {
                guard spans.reduce(0, { $0 + $1.text.utf8.count }) <= FullMessageBudget.recordBytes else {
                    throw LocalSpeechError.unavailable
                }
                let activeDecision = await self.resolveStage2UpgradeIfAvailable(
                    initialDecision: initialDecision, spans: spans, autoplay: autoplay)
                guard !Task.isCancelled, request == self.epoch else { return }
                if activeDecision != initialDecision {
                    self.activePronunciationDecision = activeDecision
                    self.activeRate = activeDecision.playbackRate
                    self.presentTransientMode(decision: activeDecision, messageID: message)
                }
                self.schedulingFinished = false
                self.outputUnderruns = 0
                let spokenText = spans.map(\.text).joined() as NSString
                var boundary = 0
                let pauseOffsets = Set(
                    spans.dropLast().map { span -> Int in
                        boundary += span.text.utf16.count
                        return boundary
                    })
                var renderedAny = false, textOffset = 0
                if activeDecision.mode.isHuman,
                    let humanSpans = try await self.renderHumanAudioSpans(
                        spans, decision: activeDecision, allowNetwork: false)
                {
                    guard !Task.isCancelled, request == self.epoch else { return }
                    var spanCursor = 0
                    for entry in humanSpans {
                        while spanCursor < spans.count && !SpeechChunks.hasSpokenContent(spans[spanCursor].text) {
                            textOffset += spans[spanCursor].text.utf16.count
                            spanCursor += 1
                        }
                        let chunkLength = entry.span.text.utf16.count
                        try self.scheduleAudioChunk(
                            audio: entry.audio, chunkLength: chunkLength, textOffset: textOffset,
                            spokenText: spokenText, pauseBetweenSpans: pauseBetweenSpans,
                            pauseOffsets: pauseOffsets, selectedRate: activeDecision.playbackRate,
                            message: message, request: request)
                        renderedAny = true
                        textOffset += chunkLength
                        spanCursor += 1
                    }
                }
                if !renderedAny {
                    let chunks: [[(text: String, language: String)]] =
                        pauseBetweenSpans
                        ? try spans.flatMap {
                            try SpeechChunks.plan([$0], checkCancellation: { try Task.checkCancellation() })
                        } : SpeechChunks.sentencePlan(spans)
                    try Task.checkCancellation()
                    guard !chunks.isEmpty else { throw LocalSpeechError.unavailable }
                    for chunk in chunks {
                        guard chunk.contains(where: { SpeechChunks.hasSpokenContent($0.text) }) else {
                            textOffset += chunk.reduce(0) { $0 + $1.text.utf16.count }
                            continue
                        }
                        renderedAny = true
                        while self.scheduled.count >= 3 { try await Task.sleep(for: .milliseconds(20)) }
                        let audio = try await pair.render(chunk)
                        try Task.checkCancellation()
                        guard request == self.epoch else { return }
                        let chunkLength = chunk.reduce(0) { $0 + $1.text.utf16.count }
                        try self.scheduleAudioChunk(
                            audio: audio, chunkLength: chunkLength, textOffset: textOffset,
                            spokenText: spokenText, pauseBetweenSpans: pauseBetweenSpans,
                            pauseOffsets: pauseOffsets, selectedRate: activeDecision.playbackRate,
                            message: message, request: request)
                        textOffset += chunkLength
                    }
                }
                guard renderedAny else { throw LocalSpeechError.invalidAudio }
                self.schedulingFinished = true
                if self.scheduled.isEmpty { self.completed(message, succeeded: true) }
            } catch is CancellationError {
                if request == self.epoch { self.completed(message, succeeded: false) }
            } catch {
                if request == self.epoch {
                    self.completed(message, succeeded: false)
                    self.error = String(localized: "This message couldn’t play. Try again.")
                }
            }
        }
    }

    private func scheduleAudioChunk(
        audio: RenderedSpeech, chunkLength: Int, textOffset: Int, spokenText: NSString,
        pauseBetweenSpans: Bool, pauseOffsets: Set<Int>, selectedRate: Double,
        message: String, request: Int
    ) throws {
        let buffer = audio.pcm?.makePCMBuffer()
        let file = buffer == nil ? try AVAudioFile(forReading: audio.file) : nil
        let format = buffer?.format ?? file!.processingFormat
        let frameLength = buffer.map { Int64($0.frameLength) } ?? file!.length
        let bytesPerFrame = max(1, Int(format.streamDescription.pointee.mBytesPerFrame))
        let session = AVAudioSession.sharedInstance()
        if Self.sessionOwner !== self {
            Self.sessionOwner?.stop()
            try session.setCategory(.playback, mode: .spokenAudio, options: .duckOthers)
            try session.setActive(true)
            Self.sessionOwner = self
        }
        if engine == nil || player == nil || timePitch == nil || engineFormat != format {
            player?.stop()
            engine?.stop()
            let engine = AVAudioEngine()
            let node = AVAudioPlayerNode()
            let pitchUnit = AVAudioUnitTimePitch()
            pitchUnit.pitch = 0
            pitchUnit.rate = Float(selectedRate)
            engine.attach(node)
            engine.attach(pitchUnit)
            engine.connect(node, to: pitchUnit, format: format)
            engine.connect(pitchUnit, to: engine.mainMixerNode, format: format)
            self.engine = engine
            self.player = node
            self.timePitch = pitchUnit
            self.engineFormat = format
            engine.prepare()
        }
        timePitch?.pitch = 0
        timePitch?.rate = Float(selectedRate)
        if let engine, !engine.isRunning { try engine.start() }
        guard let node = player else { throw LocalSpeechError.unavailable }
        if pauseBetweenSpans, pauseOffsets.contains(textOffset),
            let silence = AVAudioPCMBuffer(
                pcmFormat: format, frameCapacity: AVAudioFrameCount(format.sampleRate * 0.16))
        {
            silence.frameLength = silence.frameCapacity
            for buf in UnsafeMutableAudioBufferListPointer(silence.mutableAudioBufferList) {
                if let bytes = buf.mData { memset(bytes, 0, Int(buf.mDataByteSize)) }
            }
            Self.scheduleWithoutWaiting(silence, on: node)
            scheduledFrames += Int64(silence.frameLength)
        }
        registerTimedWords(
            marks: audio.marks, chunkLength: chunkLength, textOffset: textOffset,
            spokenText: spokenText, bytesPerFrame: bytesPerFrame, frameLength: frameLength)
        scheduledFrames += frameLength
        let id = UUID()
        scheduled.insert(id)
        LiveImmersionQualification.recordSpeechFileScheduled(
            messageID: message, fileName: audio.file.lastPathComponent,
            frames: frameLength, sampleRate: format.sampleRate)
        let finishChunk: @Sendable (AVAudioPlayerNodeCompletionCallbackType) -> Void = { [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self, request == self.epoch else { return }
                LiveImmersionQualification.recordSpeechFilePlayedBack(
                    messageID: message, fileName: audio.file.lastPathComponent,
                    frames: frameLength, sampleRate: format.sampleRate,
                    player: self.player, engineRunning: self.engine?.isRunning == true)
                self.scheduled.remove(id)
                if self.scheduled.isEmpty {
                    if self.schedulingFinished {
                        self.completed(message, succeeded: true)
                    } else {
                        self.outputUnderruns += 1
                    }
                }
            }
        }
        if let buffer {
            node.scheduleBuffer(buffer, completionCallbackType: .dataPlayedBack, completionHandler: finishChunk)
        } else if let file {
            node.scheduleFile(file, at: nil, completionCallbackType: .dataPlayedBack, completionHandler: finishChunk)
        }
        if !node.isPlaying {
            node.play()
            state = .playing
            trackWords(request: request)
        }
    }
    func stop() {
        if let previousMessage = activeMessage {
            cyclePolicy.onPlaybackEnded(targetID: previousMessage, nowMs: currentClockMs())
        }
        epoch += 1
        wordTracking?.cancel()
        wordTracking = nil
        activeWord = nil
        timedWords.removeAll()
        scheduledFrames = 0
        cancelPrewarm()
        rendering?.cancel()
        // Keep the task reference until the next request has awaited its cleanup.
        player?.stop()
        player?.reset()
        timePitch?.reset()
        engine?.pause()
        scheduled.removeAll()
        if Self.sessionOwner === self {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
            Self.sessionOwner = nil
        }
        activeMessage = nil
        activeFace = nil
        activePracticeWordID = nil
        activePronunciationDecision = nil
        activeRate = PronunciationPlaybackCyclePolicy.normalRate
        autoplayOwned = false
        if ready { state = .ready }
    }
    func close() {
        stop()
        cyclePolicy.reset()
        cleanup.modeLabelFadeTask?.cancel()
        cleanup.modeLabelFadeTask = nil
        transientModeLabel = nil
        transientModeMessageID = nil
        player?.stop()
        engine?.stop()
        player = nil
        timePitch = nil
        engine = nil
        engineFormat = nil
        preparationID = UUID()
        preparation?.cancel()
        preparation = nil
        autoDownloadTask?.cancel()
        autoDownloadTask = nil
        pair?.stop()
        pair = nil
        ready = false
        usingBundledFallback = false
        needsBetterVoice = false
        observers.forEach(NotificationCenter.default.removeObserver)
        observers.removeAll()
    }

    private static func scheduleWithoutWaiting(_ buffer: AVAudioPCMBuffer, on node: AVAudioPlayerNode) {
        node.scheduleBuffer(buffer, at: nil, options: [])
    }
}
