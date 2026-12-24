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
    private var hasPreparedTTSVoice = false
    @ObservationIgnored private var preparedLanguages: Set<String> = []
    var hasNeuralTtsVoice: Bool { hasPreparedTTSVoice && pair != nil }
    func supportsTTSVoice(for spans: [(text: String, language: String)]) -> Bool {
        guard hasPreparedTTSVoice, let pair else { return false }
        return spans.allSatisfy { pair.supports(language: $0.language) }
    }
    func hasAvailableTTSVoice(for spans: [(text: String, language: String)]) -> Bool {
        if supportsTTSVoice(for: spans) { return true }
        guard NeuralSpeech.isRuntimeAvailable, !spans.isEmpty else { return false }
        return spans.allSatisfy {
            NeuralVoiceStore.shared.isInstalled(LocalLanguageCatalog.canonicalCode($0.language))
        }
    }
    @ObservationIgnored private var activeCycleTargetID: String?
    private let pairFactory: (String, String, URL) throws -> any PreparedSpeechPair
    private let autoDownloadNeuralVoice: Bool
    private let allowCellularProvider: @MainActor () -> Bool
    private let neuralAutoDownload: @MainActor (String, Bool) async -> Void
    private var clock: @MainActor () -> TimeInterval
    func clockValue() -> TimeInterval { clock() }
    private var autoDownloadTask: Task<Void, Never>? {
        get { cleanup.autoDownloadTask }
        set { cleanup.autoDownloadTask = newValue }
    }
    @ObservationIgnored private var autoDownloadRequestedLanguages: Set<String> = []
    init(
        autoDownloadNeuralVoice: Bool = false,
        pronunciationStore: NativePronunciationStore = .shared,
        pairFactory: @escaping (String, String, URL) throws -> any PreparedSpeechPair = {
            try LocalSpeechPair(source: $0, target: $1, root: $2)
        },
        allowCellularProvider: @escaping @MainActor () -> Bool = { CellularDownloadPreference.isAllowed() },
        neuralAutoDownload: @escaping @MainActor (String, Bool) async -> Void = { language, allowCellular in
            await NeuralVoiceStore.shared.autoDownloadIfNeeded(language: language, allowCellular: allowCellular)
        }
    ) {
        self.autoDownloadNeuralVoice = autoDownloadNeuralVoice
        self.pronunciationStore = pronunciationStore
        self.allowCellularProvider = allowCellularProvider
        self.neuralAutoDownload = neuralAutoDownload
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
    var player: AVAudioPlayerNode? {
        get { cleanup.player }
        set { cleanup.player = newValue }
    }
    var timePitch: AVAudioUnitTimePitch?
    var engine: AVAudioEngine? {
        get { cleanup.engine }
        set { cleanup.engine = newValue }
    }
    @ObservationIgnored var engineFormat: AVAudioFormat?
    @ObservationIgnored private var cyclePolicy = PronunciationPlaybackCyclePolicy()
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
    @ObservationIgnored var scheduled: Set<UUID> = []
    @ObservationIgnored var schedulingFinished = false
    @ObservationIgnored var outputUnderruns = 0
    private var preparation: Task<Void, Never>? {
        get { cleanup.preparation }
        set { cleanup.preparation = newValue }
    }
    @ObservationIgnored private var preparationID = UUID()
    private var rendering: Task<Void, Never>? {
        get { cleanup.rendering }
        set { cleanup.rendering = newValue }
    }
    private struct PrewarmRequest {
        let message: String
        let chunks: [[(text: String, language: String)]]
    }
    @ObservationIgnored private var prewarmQueue: [PrewarmRequest] = []
    @ObservationIgnored private var prewarmQueued = Set<String>()
    private var prewarmTask: Task<Void, Never>? {
        get { cleanup.prewarmTask }
        set { cleanup.prewarmTask = newValue }
    }
    @ObservationIgnored private var prewarmRendering = false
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
    @ObservationIgnored var timedWords: [TimedWord] = []
    private var wordTracking: Task<Void, Never>? {
        get { cleanup.wordTracking }
        set { cleanup.wordTracking = newValue }
    }
    @ObservationIgnored var scheduledFrames: Int64 = 0
    func resetWordSchedule() {
        scheduledFrames = 0
        timedWords.removeAll()
        activeWord = nil
    }
    func trackWords(request: Int) {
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
                        QualificationHooks.recordSpeechActiveWord(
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
    var epoch = 0
    private var ready = false
    // AVAudioSession is shared by every conversation and the tutorial.
    static weak var sessionOwner: SpeechPlayback?
    static func stopActiveSession() { sessionOwner?.stop() }
    @ObservationIgnored var onUnavailable: (() -> Void)?
    @ObservationIgnored var onInterruption: (() -> Void)?
    var state: SpeechState = .preparing {
        didSet { if state == .unavailable { onUnavailable?() } }
    }
    private(set) var error: String?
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
    func completed(_ message: String, succeeded: Bool) {
        if succeeded {
            cyclePolicy.onPlaybackEnded(targetID: activeCycleTargetID ?? message, nowMs: currentClockMs())
        }
        lastCompletion = .init(serial: playbackSerial, message: message, succeeded: succeeded)
        stop()
    }
    #if DEBUG
    /// Component-only preparation failure injection; no account or audio state.
    var qualificationPrepare: (() async throws -> Void)?
    #endif
    private func prepareVoices(source: String, target: String, warmups: [String: String]) async throws {
        await pronunciationStore.warmLanguage(source)
        if target != source {
            await pronunciationStore.warmLanguage(target)
        }
        #if DEBUG
        if let qualificationPrepare {
            try await qualificationPrepare()
            return
        }
        #endif
        let next = try pairFactory(source, target, MessageSpeechCache.directory)
        pair = next
        try await next.prepare(warmups: warmups)
    }

    func reloadVoice(source: String, target: String, warmups: [String: String]) {
        error = nil
        resetAudioEngineGraph()
        close()
        prepare(source: source, target: target, warmups: warmups)
    }

    func retryVoices(source: String, target: String, warmups: [String: String]) {
        if error != nil || pair == nil || !ready {
            error = nil
            resetAudioEngineGraph()
            close()
            prepare(source: source, target: target, warmups: warmups, preserveErrorOnHumanOnlyFailure: true)
        } else {
            prepare(source: source, target: target, warmups: warmups)
        }
    }

    func prepare(
        source: String, target: String, warmups: [String: String],
        preserveErrorOnHumanOnlyFailure: Bool = false
    ) {
        let requested = Set([
            LocalLanguageCatalog.canonicalCode(source),
            LocalLanguageCatalog.canonicalCode(target)
        ])
        if ready || preparation != nil {
            if preparedLanguages == requested { return }
            close()
        }
        preparedLanguages = requested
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
                self.hasPreparedTTSVoice = self.pair != nil
                self.ready = true
                self.needsBetterVoice = self.pair?.needsBetterVoice ?? false
                self.state = .ready
                self.maybeStartVoiceAutoDownloads(target: target, includeNeural: self.needsBetterVoice)
                self.drainPrewarm()
            } catch is CancellationError {
                guard self.preparationID == preparationID, !Task.isCancelled else { return }
                Self.logPlaybackError(stage: "prepare.cancelled", error: CancellationError())
                self.finishPreparationFailure(
                    target: target, missingVoiceLanguage: nil,
                    preserveErrorOnHumanOnlyFailure: preserveErrorOnHumanOnlyFailure)
            } catch LocalSpeechError.missingVoice(let language) {
                guard self.preparationID == preparationID else { return }
                Self.logPlaybackError(stage: "prepare.missing_voice", error: LocalSpeechError.missingVoice(language))
                self.finishPreparationFailure(
                    target: target, missingVoiceLanguage: language,
                    preserveErrorOnHumanOnlyFailure: preserveErrorOnHumanOnlyFailure)
            } catch {
                guard self.preparationID == preparationID else { return }
                Self.logPlaybackError(stage: "prepare", error: error)
                self.finishPreparationFailure(
                    target: target, missingVoiceLanguage: nil,
                    preserveErrorOnHumanOnlyFailure: preserveErrorOnHumanOnlyFailure)
            }
        }
    }

    func maybeStartVoiceAutoDownloads(target: String, includeNeural: Bool) {
        guard autoDownloadNeuralVoice else { return }
        let targetCode = LocalLanguageCatalog.canonicalCode(target)
        let allowCellular = allowCellularProvider()
        _ = pronunciationStore.startCorePackDownload(for: targetCode, allowCellular: allowCellular)
        if includeNeural, NeuralVoiceCatalog.forLanguage(targetCode) != nil,
            !autoDownloadRequestedLanguages.contains(targetCode)
        {
            autoDownloadRequestedLanguages.insert(targetCode)
            autoDownloadTask?.cancel()
            let autoDownload = self.neuralAutoDownload
            autoDownloadTask = Task { @MainActor in
                await autoDownload(targetCode, allowCellular)
            }
        }
    }

    static func missingVoiceMessage(for language: String) -> String {
        String(
            localized:
                "Add the \(VipiLanguage.named(language).localizedName) voice in Settings → Accessibility → Spoken Content → Voices, then retry."
        )
    }

    private func finishPreparationFailure(
        target: String, missingVoiceLanguage: String?, preserveErrorOnHumanOnlyFailure: Bool = false
    ) {
        pair = nil
        hasPreparedTTSVoice = false
        preparedLanguages.removeAll()
        let targetCode = PronunciationTextNormalizer.canonicalizeLanguage(target)
        needsBetterVoice = true
        maybeStartVoiceAutoDownloads(target: targetCode, includeNeural: true)
        if pronunciationStore.hasAnyCorePackInstalled(for: targetCode) {
            ready = true
            if preserveErrorOnHumanOnlyFailure {
                error =
                    missingVoiceLanguage.map(Self.missingVoiceMessage(for:))
                    ?? String(localized: "Voices couldn’t get ready. Try again.")
            } else {
                error = nil
            }
            state = .ready
            return
        }
        if let missingVoiceLanguage {
            error = Self.missingVoiceMessage(for: missingVoiceLanguage)
        } else {
            error = String(localized: "Voices couldn’t get ready. Try again.")
        }
        state = .unavailable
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
        guard AudioSessionCoordinator.canStartNonCallAudio() else { return }
        guard ready, (pair != nil || hasHumanPackForAnySpan(spans) || hasAvailableTTSVoice(for: spans)) else {
            return
        }
        QualificationHooks.recordSpeech(message, spans: spans)
        let previous = rendering
        let priorPrewarm = prewarmTask
        stop(keepSessionActive: true)
        // Claim audio handoff BEFORE async synthesis so starting a voice recording or call
        // while speech is rendering immediately cancels this render instead of getting clobbered.
        VoiceAudioHandoff.claim(self) { [weak self] in self?.stop() }
        let cycleTargetID = wordID.map { "\(message)#word:\($0)" } ?? message
        let initialDecision = resolveNextPlaybackDecision(
            targetID: cycleTargetID, spans: spans, autoplay: autoplay)
        let deferBadgeForStage2 =
            !autoplay && willAttemptStage2Upgrade(initialDecision: initialDecision, spans: spans, autoplay: autoplay)
        let request = epoch
        playbackSerial &+= 1
        activeMessage = message
        activeCycleTargetID = cycleTargetID
        activeFace = face
        activePracticeWordID = wordID
        activePronunciationDecision = initialDecision
        activeRate = initialDecision?.playbackRate ?? PronunciationPlaybackCyclePolicy.normalRate
        autoplayOwned = autoplay
        state = .rendering
        error = nil
        if !autoplay, !deferBadgeForStage2, let initialDecision {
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
                guard
                    var activeDecision = await self.resolveStage2UpgradeIfAvailable(
                        initialDecision: initialDecision, spans: spans, autoplay: autoplay)
                else {
                    if self.pair == nil, !self.hasAvailableTTSVoice(for: spans),
                        let missingLanguage =
                            spans.first(where: {
                                !self.hasAvailableTTSVoice(for: [$0]) && SpeechChunks.hasSpokenContent($0.text)
                            })?.language ?? spans.first(where: { !self.hasAvailableTTSVoice(for: [$0]) })?.language
                    {
                        throw LocalSpeechError.missingVoice(LocalLanguageCatalog.canonicalCode(missingLanguage))
                    }
                    throw LocalSpeechError.unavailable
                }
                guard !Task.isCancelled, request == self.epoch else { return }
                if deferBadgeForStage2 || activeDecision != initialDecision {
                    self.activePronunciationDecision = activeDecision
                    self.activeRate = activeDecision.playbackRate
                    if !autoplay {
                        self.presentTransientMode(decision: activeDecision, messageID: message)
                    }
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
                if activeDecision.mode.isRecorded,
                    let renderedResult = try await self.renderHumanAudioSpans(
                        spans, decision: activeDecision, allowNetwork: false)
                {
                    guard !Task.isCancelled, request == self.epoch else { return }
                    self.presentRenderedAudioMode(
                        decision: activeDecision,
                        messageID: message,
                        autoplay: autoplay,
                        humanWordCount: renderedResult.humanWordCount,
                        studioWordCount: renderedResult.studioWordCount
                    )
                    var spanCursor = 0
                    for entry in renderedResult.spans {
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
                guard !Task.isCancelled, request == self.epoch else { return }
                if !renderedAny {
                    renderedAny = try await self.renderAndScheduleTTS(
                        spans: spans, decision: &activeDecision, autoplay: autoplay,
                        pauseBetweenSpans: pauseBetweenSpans, pauseOffsets: pauseOffsets,
                        spokenText: spokenText, textOffset: &textOffset, message: message, request: request)
                }
                guard renderedAny else { throw LocalSpeechError.invalidAudio }
                self.schedulingFinished = true
                if self.scheduled.isEmpty { self.completed(message, succeeded: true) }
            } catch is CancellationError {
                if request == self.epoch { self.completed(message, succeeded: false) }
            } catch LocalSpeechError.missingVoice(let language) {
                if request == self.epoch {
                    Self.logPlaybackError(
                        stage: "playback.missing_voice", error: LocalSpeechError.missingVoice(language))
                    self.completed(message, succeeded: false)
                    self.needsBetterVoice = true
                    self.error = Self.missingVoiceMessage(for: language)
                }
            } catch {
                if request == self.epoch {
                    Self.logPlaybackError(stage: "playback", error: error)
                    self.completed(message, succeeded: false)
                    self.error = String(localized: "This message couldn’t play. Try again.")
                }
            }
        }
    }

    func stop(keepSessionActive: Bool = false) {
        if let previousTarget = activeCycleTargetID ?? activeMessage {
            cyclePolicy.onPlaybackEnded(targetID: previousTarget, nowMs: currentClockMs())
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
        if !keepSessionActive, Self.sessionOwner === self {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe()
            Self.sessionOwner = nil
        }
        if !keepSessionActive {
            VoiceAudioHandoff.release(self)
        }
        activeMessage = nil
        activeCycleTargetID = nil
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
        hasPreparedTTSVoice = false
        preparedLanguages.removeAll()
        ready = false
        needsBetterVoice = false
        observers.forEach(NotificationCenter.default.removeObserver)
        observers.removeAll()
    }

    private func renderAndScheduleTTS(
        spans: [(text: String, language: String)],
        decision: inout PronunciationCycleDecision,
        autoplay: Bool,
        pauseBetweenSpans: Bool,
        pauseOffsets: Set<Int>,
        spokenText: NSString,
        textOffset: inout Int,
        message: String,
        request: Int
    ) async throws -> Bool {
        let activePair = try await resolveSpeechPair(for: spans)
        if decision.mode.isRecorded {
            decision = neuralFallbackDecision(for: decision)
            activePronunciationDecision = decision
            activeRate = decision.playbackRate
            if !autoplay { presentTransientMode(decision: decision, messageID: message) }
        }
        let chunks: [[(text: String, language: String)]] =
            pauseBetweenSpans
            ? try spans.flatMap {
                try SpeechChunks.plan([$0], checkCancellation: { try Task.checkCancellation() })
            } : SpeechChunks.sentencePlan(spans)
        try Task.checkCancellation()
        guard !chunks.isEmpty else { throw LocalSpeechError.unavailable }
        var rendered = false
        for chunk in chunks {
            guard chunk.contains(where: { SpeechChunks.hasSpokenContent($0.text) }) else {
                textOffset += chunk.reduce(0) { $0 + $1.text.utf16.count }
                continue
            }
            rendered = true
            guard try await waitForScheduledSlot(expectedEpoch: request) else {
                throw LocalSpeechError.unavailable
            }
            let audio =
                if let activePair {
                    try await activePair.render(chunk)
                } else {
                    try await renderDirectNeuralChunk(chunk)
                }
            try Task.checkCancellation()
            guard request == epoch else { return rendered }
            let chunkLength = chunk.reduce(0) { $0 + $1.text.utf16.count }
            try scheduleAudioChunk(
                audio: audio, chunkLength: chunkLength, textOffset: textOffset,
                spokenText: spokenText, pauseBetweenSpans: pauseBetweenSpans,
                pauseOffsets: pauseOffsets, selectedRate: decision.playbackRate,
                message: message, request: request)
            textOffset += chunkLength
        }
        return rendered
    }

    static let defaultQueueDrainTimeout: Duration = .seconds(20)

    func waitForScheduledSlot(
        maxInFlight: Int = 3,
        timeout: Duration = defaultQueueDrainTimeout,
        expectedEpoch: Int? = nil,
        sampleTimeProvider: (() -> Int64?)? = nil
    ) async throws -> Bool {
        let clock = ContinuousClock()
        var lastProgressAt = clock.now
        var lastCount = scheduled.count
        let readSampleTime: () -> Int64? =
            sampleTimeProvider ?? { [weak self] in
                self?.player.flatMap { node in
                    node.lastRenderTime.flatMap { node.playerTime(forNodeTime: $0)?.sampleTime }
                }
            }
        var lastSampleTime = readSampleTime()
        while scheduled.count >= maxInFlight {
            try Task.checkCancellation()
            if let expectedEpoch, expectedEpoch != epoch {
                throw CancellationError()
            }
            let currentCount = scheduled.count
            let currentSampleTime = readSampleTime()
            if currentCount < lastCount {
                lastCount = currentCount
                lastProgressAt = clock.now
            } else if let currentSampleTime,
                lastSampleTime == nil || currentSampleTime > lastSampleTime!
            {
                lastSampleTime = currentSampleTime
                lastProgressAt = clock.now
            } else if clock.now - lastProgressAt >= timeout {
                return false
            }
            try await Task.sleep(for: .milliseconds(20))
        }
        return true
    }

    private func resolveSpeechPair(for spans: [(text: String, language: String)]) async throws
        -> (any PreparedSpeechPair)?
    {
        if let pair, spans.allSatisfy({ pair.supports(language: $0.language) }) {
            return pair
        }
        let languages = Array(Set(spans.map { LocalLanguageCatalog.canonicalCode($0.language) })).sorted()
        guard let first = languages.first else { throw LocalSpeechError.unavailable }
        let second = languages.count > 1 ? languages[1] : first
        var warmups: [String: String] = [:]
        for code in [first, second] {
            warmups[code] = VipiLanguage.named(code).localName
        }
        do {
            let refreshed = try pairFactory(first, second, MessageSpeechCache.directory)
            try await refreshed.prepare(warmups: warmups)
            try Task.checkCancellation()
            if spans.allSatisfy({ refreshed.supports(language: $0.language) }) {
                self.pair = refreshed
                self.hasPreparedTTSVoice = true
                self.preparedLanguages = Set([first, second])
                self.needsBetterVoice = refreshed.needsBetterVoice
                return refreshed
            }
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            Self.logPlaybackError(stage: "resolve_pair", error: error)
            if NeuralSpeech.isRuntimeAvailable,
                spans.allSatisfy({
                    NeuralVoiceStore.shared.isInstalled(LocalLanguageCatalog.canonicalCode($0.language))
                })
            {
                return nil
            }
            throw error
        }
        if NeuralSpeech.isRuntimeAvailable,
            spans.allSatisfy({
                NeuralVoiceStore.shared.isInstalled(LocalLanguageCatalog.canonicalCode($0.language))
            })
        {
            return nil
        }
        throw LocalSpeechError.unavailable
    }

    @ObservationIgnored var directNeuralRenderer: (@Sendable (String, String) async throws -> RenderedSpeech)?

    func renderDirectNeuralChunk(_ chunk: [(text: String, language: String)]) async throws -> RenderedSpeech {
        let normalized = SpeechChunks.coalesced(chunk)
        guard !normalized.isEmpty else { throw LocalSpeechError.unavailable }
        let renderer = directNeuralRenderer
        var parts: [LocalSpeechPair.JoinedInput] = []
        parts.reserveCapacity(normalized.count)
        for span in normalized {
            try Task.checkCancellation()
            let code = LocalLanguageCatalog.canonicalCode(span.language)
            var rendered =
                if let renderer {
                    try await renderer(span.text, code)
                } else {
                    try await NeuralSpeech.shared.render(span.text, language: code, to: nil)
                }
            let syntheticFallback = rendered.marks.filter(\.isSyntheticEstimate)
            let authentic = rendered.marks.filter { !$0.isSyntheticEstimate }
            if !SpeechChunks.marksCoverWords(authentic, text: span.text, language: code),
                let pcm = rendered.pcm
            {
                let spanText = span.text
                let guided = await Task.detached(priority: .userInitiated) {
                    LocalSpeechPair.guidedMarks(pcm: pcm, text: spanText, language: code, marks: authentic)
                }.value
                rendered.marks = guided.isEmpty ? syntheticFallback : guided
            }
            parts.append(
                LocalSpeechPair.JoinedInput(
                    file: rendered.pcm == nil ? rendered.file : nil,
                    timing: rendered,
                    textLength: span.text.utf16.count))
        }
        let inputs = parts
        return try await Task.detached(priority: .userInitiated) {
            try LocalSpeechPair.joinInMemory(inputs)
        }.value
    }
}
