import AVFoundation
import Foundation
import Observation
import os
import VipiCore

struct RegisteredViewportItem {
    let candidate: ViewportSpeechMatcherCore.VisibleSpeechCandidate
    let onReplay: (@MainActor () -> Void)?
    let loadReferenceAudio: (@MainActor () async throws -> URL)?
    let onPracticed: (@MainActor (String) -> Void)?
}

struct ViewportActiveHighlight: Equatable {
    let candidateID: String
    let match: ViewportSpeechMatcherCore.ViewportMatchResult
    let feedback: PronunciationV3Core.CoachFeedback
    let learnerProsody: ProsodyMirrorCore.PitchPhonationSummary?
    let headDTrajectorySimilarity: Double?
    let hasReplay: Bool
    let hasReferenceLoader: Bool
}

enum ViewportMirrorPhase: Equatable {
    case idle
    case listening
    case analyzing
}

/// Strictly RAM-only `16 kHz` streaming VAD capture (zero disk writes, zeroed on stop).
private final class RamVadStreamCapture: @unchecked Sendable {
    private let lock = NSLock()
    private var engine: AVAudioEngine?
    private var utterBuf: [Float] = []
    private var vadState = ViewportSpeechMatcherCore.VadFrameState()
    private let maxSamples = 16_000 * 12
    private let frameSamples = 320
    private var tailSamplesToDrop = 0

    static func tailGateSampleCount(sampleRate: Int = 16_000, tailMs: Int = 150) -> Int {
        max(0, (sampleRate * tailMs) / 1_000)
    }

    func start(
        skipInitialMs: Int = 150,
        onLevel: @escaping @Sendable (Float) -> Void,
        onUtterance: @escaping @Sendable ([Float]) -> Void,
        onAutoSleep: @escaping @Sendable () -> Void
    ) throws {
        stopAndDiscard()
        let audioEngine = AVAudioEngine()
        let inputNode = audioEngine.inputNode
        let hwFormat = inputNode.outputFormat(forBus: 0)
        guard
            let targetFormat = AVAudioFormat(
                commonFormat: .pcmFormatInt16, sampleRate: 16_000, channels: 1, interleaved: true
            ),
            let converter = AVAudioConverter(from: hwFormat, to: targetFormat)
        else {
            throw NSError(domain: "ViewportVoiceMirror", code: 1)
        }
        lock.withLock {
            utterBuf.removeAll(keepingCapacity: true)
            vadState = ViewportSpeechMatcherCore.VadFrameState()
            tailSamplesToDrop = Self.tailGateSampleCount(sampleRate: 16_000, tailMs: skipInitialMs)
        }
        inputNode.installTap(onBus: 0, bufferSize: 1024, format: hwFormat) { [weak self] buffer, _ in
            guard let self else { return }
            self.processTapBuffer(
                buffer, hwFormat: hwFormat, targetFormat: targetFormat, converter: converter,
                onLevel: onLevel, onUtterance: onUtterance, onAutoSleep: onAutoSleep
            )
        }
        do {
            try audioEngine.start()
        } catch {
            audioEngine.inputNode.removeTap(onBus: 0)
            throw error
        }
        engine = audioEngine
    }

    private func processTapBuffer(
        _ buffer: AVAudioPCMBuffer,
        hwFormat: AVAudioFormat,
        targetFormat: AVAudioFormat,
        converter: AVAudioConverter,
        onLevel: @escaping @Sendable (Float) -> Void,
        onUtterance: @escaping @Sendable ([Float]) -> Void,
        onAutoSleep: @escaping @Sendable () -> Void
    ) {
        let ratio = 16_000.0 / max(1.0, hwFormat.sampleRate)
        let outCap = AVAudioFrameCount(max(64, Int(Double(buffer.frameLength) * ratio) + 32))
        guard let outBuf = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: outCap) else { return }
        nonisolated(unsafe) var supplied = false
        nonisolated(unsafe) let inputBuffer = buffer
        var convErr: NSError?
        let status = converter.convert(to: outBuf, error: &convErr) { _, outStatus in
            if supplied {
                outStatus.pointee = .noDataNow
                return nil
            }
            supplied = true
            outStatus.pointee = .haveData
            return inputBuffer
        }
        guard status != .error, convErr == nil, let ptr = outBuf.int16ChannelData?[0] else { return }
        let count = Int(outBuf.frameLength)
        guard count > 0 else { return }
        var floats = [Float](repeating: 0, count: count)
        defer { for idx in floats.indices { floats[idx] = 0 } }
        for i in 0..<count { floats[i] = Float(ptr[i]) / 32_768.0 }

        // Discard initial post-playback acoustic tail so speaker output never triggers VAD or enters PCM.
        let startIndex: Int = lock.withLock {
            if self.tailSamplesToDrop <= 0 { return 0 }
            let dropped = min(count, self.tailSamplesToDrop)
            self.tailSamplesToDrop -= dropped
            return dropped
        }
        guard startIndex < count else {
            onLevel(0)
            return
        }

        var cursor = startIndex
        while cursor < count {
            let end = min(count, cursor + frameSamples)
            var chunk = Array(floats[cursor..<end])
            defer { for idx in chunk.indices { chunk[idx] = 0 } }
            cursor = end
            let rms = ViewportSpeechMatcherCore.frameRms(chunk)
            onLevel(min(1.0, max(0.0, Float(rms * 5.5))))
            var readyClip: [Float]? = nil
            var shouldSleep = false
            lock.withLock {
                let (nextVad, event) = ViewportSpeechMatcherCore.stepVadFrame(state: self.vadState, frameRms: rms)
                self.vadState = nextVad
                if nextVad.speechActive || event == .utteranceReady {
                    let room = self.maxSamples - self.utterBuf.count
                    if room > 0 { self.utterBuf.append(contentsOf: chunk.prefix(room)) }
                } else {
                    self.zeroAndClearLocked()
                }
                if event == .utteranceReady {
                    if self.utterBuf.count >= 3_200 { readyClip = self.utterBuf }
                    self.zeroAndClearLocked()
                } else if event == .autoSleep {
                    self.zeroAndClearLocked()
                    shouldSleep = true
                }
            }
            if let clip = readyClip { onUtterance(clip) }
            if shouldSleep {
                onAutoSleep()
                return
            }
        }
    }

    func stopAndDiscard() {
        engine?.inputNode.removeTap(onBus: 0)
        engine?.stop()
        engine = nil
        lock.withLock { zeroAndClearLocked() }
    }

    private func zeroAndClearLocked() {
        for idx in utterBuf.indices { utterBuf[idx] = 0 }
        utterBuf.removeAll(keepingCapacity: false)
    }
}

/// Ownership: Global Viewport Voice Mirror coordinator triggered by global triple-tap anywhere on
/// screen. Tracks visible target-language items, streams RAM-only audio, runs single-pass v3
/// encoding (`11–64 ms`) + `< 2 ms` viewport matching + `1.5 ms` `Head-C` scoring, and updates
/// in-place highlights directly on visible views.
@MainActor @Observable final class ViewportVoiceMirrorController {
    static let shared = ViewportVoiceMirrorController()

    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "ViewportVoiceMirror")
    private static let vietnameseGlottalChars: Set<Character> = Set("ãẫẵẽễĩõỗỡũữỹạậặẹệịọộợụựỵ")

    private(set) var phase: ViewportMirrorPhase = .idle
    private(set) var liveRms: Float = 0
    private(set) var activeHighlight: ViewportActiveHighlight?
    private(set) var statusNotice: String?
    private(set) var expandedMirrorHighlight: ViewportActiveHighlight?
    private(set) var expandedMirrorPreviewRecording = false
    private(set) var expandedMirrorPreviewLevel: Float = 0
    private(set) var activeBottomClearance: CGFloat = 0
    private var composerDockTokens: Set<UUID> = []

    var hasComposerDock: Bool { !composerDockTokens.isEmpty }
    var isBottomBarVisible: Bool {
        (phase != .idle || activeHighlight != nil || statusNotice != nil)
            && expandedMirrorHighlight == nil
    }

    @ObservationIgnored private var registry: [String: RegisteredViewportItem] = [:]
    @ObservationIgnored private var bottomClearances: [UUID: CGFloat] = [:]
    @ObservationIgnored private var activeHostID: UUID?
    @ObservationIgnored private let capture = RamVadStreamCapture()
    @ObservationIgnored private var lastTripleTapUptime: TimeInterval = 0
    @ObservationIgnored private var currentAnchorY: Double?
    @ObservationIgnored private var analyzeTask: Task<Void, Never>?
    @ObservationIgnored private var expiryTask: Task<Void, Never>?
    @ObservationIgnored private var listenGeneration: UInt64 = 0
    @ObservationIgnored private var audioSessionGeneration: UInt64?

    func registerHost(_ id: UUID) {
        activeHostID = id
    }

    func unregisterHost(_ id: UUID) {
        guard activeHostID == id else { return }
        activeHostID = nil
        stopListening(clearHighlight: false)
    }

    func registerBottomClearance(id: UUID, height: CGFloat) {
        let clamped = height.isFinite ? max(0, height) : 0
        bottomClearances[id] = clamped
        let next = bottomClearances.values.max() ?? 0
        if abs(activeBottomClearance - next) > 0.5 {
            activeBottomClearance = next
        }
    }

    func unregisterBottomClearance(id: UUID) {
        guard bottomClearances.removeValue(forKey: id) != nil else { return }
        let next = bottomClearances.values.max() ?? 0
        if abs(activeBottomClearance - next) > 0.5 {
            activeBottomClearance = next
        }
    }

    func registerComposerDock(_ token: UUID) {
        composerDockTokens.insert(token)
    }

    func unregisterComposerDock(_ token: UUID) {
        composerDockTokens.remove(token)
    }

    func handleBottomBarTap() {
        if phase != .idle {
            stopListening(clearHighlight: false)
        } else {
            startListening()
        }
    }

    func registerCandidate(_ item: RegisteredViewportItem) {
        if item.candidate.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            registry.removeValue(forKey: item.candidate.id)
        } else {
            registry[item.candidate.id] = item
        }
    }

    func unregisterCandidate(id: String) {
        registry.removeValue(forKey: id)
    }

    func replayActiveHighlight() {
        guard let id = activeHighlight?.candidateID else { return }
        registry[id]?.onReplay?()
    }

    func referenceLoader(for candidateID: String) -> (@MainActor () async throws -> URL)? {
        registry[candidateID]?.loadReferenceAudio
    }

    func practicedHandler(for candidateID: String) -> (@MainActor (String) -> Void)? {
        registry[candidateID]?.onPracticed
    }

    func openExpandedMirror(_ highlight: ViewportActiveHighlight) {
        stopListening(clearHighlight: false)
        expandedMirrorPreviewRecording = false
        expandedMirrorPreviewLevel = 0
        expandedMirrorHighlight = highlight
    }

    func closeExpandedMirror() {
        expandedMirrorHighlight = nil
        expandedMirrorPreviewRecording = false
        expandedMirrorPreviewLevel = 0
    }

    func dismissAll() {
        stopListening(clearHighlight: true)
        expandedMirrorHighlight = nil
        expandedMirrorPreviewRecording = false
        expandedMirrorPreviewLevel = 0
        statusNotice = nil
    }

    #if DEBUG
    func applyPreviewExpandedRecording(isRecording: Bool, liveLevel: Float) {
        expandedMirrorPreviewRecording = isRecording
        expandedMirrorPreviewLevel = liveLevel
    }
    #endif

    #if DEBUG
    func applyPreviewState(
        phase: ViewportMirrorPhase = .idle,
        liveRms: Float = 0,
        activeHighlight: ViewportActiveHighlight? = nil,
        statusNotice: String? = nil
    ) {
        stopListening(clearHighlight: false)
        self.phase = phase
        self.liveRms = liveRms
        self.activeHighlight = activeHighlight
        self.statusNotice = statusNotice
    }
    #endif

    func toggleFromTripleTap(anchorYNormalized: Double) {
        let now = ProcessInfo.processInfo.systemUptime
        guard now - lastTripleTapUptime >= 0.35 else { return }
        lastTripleTapUptime = now
        if phase != .idle {
            stopListening(clearHighlight: false)
            return
        }
        currentAnchorY = min(1.0, max(0.0, anchorYNormalized))
        startListening()
    }

    func startListening() {
        guard AudioSessionCoordinator.canStartNonCallAudio() else { return }
        statusNotice = nil
        listenGeneration &+= 1
        let gen = listenGeneration
        let hadActiveAudio = VoiceAudioHandoff.hasActiveOwner
        // Strict half-duplex: stop any active playback BEFORE configuring `.playAndRecord` & mic tap.
        SpeechPlayback.stopActiveSession()
        VoiceAudioHandoff.claim(self) { [weak self] in
            self?.stopListening(clearHighlight: false)
        }
        Task { @MainActor [weak self] in
            guard let self else { return }
            let granted = await AVAudioApplication.requestRecordPermission()
            guard gen == self.listenGeneration, VoiceAudioHandoff.owns(self) else { return }
            guard granted else {
                VoiceAudioHandoff.release(self)
                self.statusNotice = String(localized: "Allow microphone access to practice anything on screen.")
                return
            }
            if hadActiveAudio {
                try? await Task.sleep(for: .milliseconds(160))
                guard gen == self.listenGeneration, VoiceAudioHandoff.owns(self) else { return }
            }
            do {
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker])
                try session.setActive(true)
                self.audioSessionGeneration = AudioSessionCoordinator.markNonCallAudioActivated()
                try self.capture.start(
                    skipInitialMs: 150,
                    onLevel: { level in
                        Task { @MainActor [weak self] in
                            guard let self, self.phase != .idle else { return }
                            self.liveRms = level
                        }
                    },
                    onUtterance: { clip in
                        Task { @MainActor [weak self] in self?.handleUtterance(clip) }
                    },
                    onAutoSleep: {
                        Task { @MainActor [weak self] in self?.stopListening(clearHighlight: false) }
                    }
                )
                self.phase = .listening
            } catch {
                Self.logger.debug("Viewport mirror capture failed: \(error.localizedDescription, privacy: .public)")
                VoiceAudioHandoff.release(self)
                if let sessionGen = self.audioSessionGeneration {
                    self.audioSessionGeneration = nil
                    AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe(expectedGeneration: sessionGen)
                }
                self.phase = .idle
            }
        }
    }

    func stopListening(clearHighlight: Bool) {
        listenGeneration &+= 1
        capture.stopAndDiscard()
        analyzeTask?.cancel()
        analyzeTask = nil
        phase = .idle
        liveRms = 0
        VoiceAudioHandoff.release(self)
        if let sessionGen = audioSessionGeneration {
            audioSessionGeneration = nil
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe(expectedGeneration: sessionGen)
        }
        if clearHighlight {
            expiryTask?.cancel()
            activeHighlight = nil
        }
    }

    private func handleUtterance(_ clip: [Float]) {
        let items = Array(registry.values)
        guard !items.isEmpty else { return }
        let anchorY = currentAnchorY
        let candidates = items.map(\.candidate)
        let replayIDs = Set(items.filter { $0.onReplay != nil }.map(\.candidate.id))
        let refIDs = Set(items.filter { $0.loadReferenceAudio != nil }.map(\.candidate.id))

        analyzeTask?.cancel()
        analyzeTask = Task { @MainActor [weak self] in
            guard let self else { return }
            if self.phase == .listening { self.phase = .analyzing }
            let highlight = await Self.evaluateUtterance(
                pcm16k: clip, candidates: candidates, anchorY: anchorY,
                replayIDs: replayIDs, refIDs: refIDs
            )
            if !Task.isCancelled, let highlight {
                self.activeHighlight = highlight
                self.registry[highlight.candidateID]?.onPracticed?(highlight.match.matchedText)
                self.scheduleHighlightAutoClear()
            }
            if self.phase == .analyzing { self.phase = .listening }
        }
    }

    private static func evaluateUtterance(
        pcm16k: [Float],
        candidates: [ViewportSpeechMatcherCore.VisibleSpeechCandidate],
        anchorY: Double?,
        replayIDs: Set<String>,
        refIDs: Set<String>
    ) async -> ViewportActiveHighlight? {
        var workingPcm = pcm16k
        defer { for idx in workingPcm.indices { workingPcm[idx] = 0 } }
        let learnerDsp = await Task.detached(priority: .userInitiated) { [workingPcm] in
            var pcmDouble = workingPcm.map(Double.init)
            defer { for idx in pcmDouble.indices { pcmDouble[idx] = 0 } }
            return ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: pcmDouble)
        }.value

        let rawPass = try? await PronunciationDualHeadOnnx.shared.encodeRaw(samples: workingPcm)
        guard let rawPass else {
            return buildDspFallback(
                candidates: candidates, anchorY: anchorY, dsp: learnerDsp,
                replayIDs: replayIDs, refIDs: refIDs
            )
        }
        guard
            let match = ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens: rawPass.greedyIpaTokens,
                candidates: candidates,
                anchorYNormalized: anchorY
            )
        else {
            return nil
        }
        let feedback = await scoreMatchedSpan(raw: rawPass, match: match)
        return ViewportActiveHighlight(
            candidateID: match.candidateID,
            match: match,
            feedback: feedback,
            learnerProsody: learnerDsp,
            headDTrajectorySimilarity: nil,
            hasReplay: replayIDs.contains(match.candidateID),
            hasReferenceLoader: refIDs.contains(match.candidateID)
        )
    }

    private static func scoreMatchedSpan(
        raw: DualHeadRawPass,
        match: ViewportSpeechMatcherCore.ViewportMatchResult
    ) async -> PronunciationV3Core.CoachFeedback {
        let words = match.matchedWordTokens.map(\.surface)
        var targetGroups: [[Int]] = []
        var wordFlags: [Bool] = []
        var phoneToWord: [Int] = []
        var expectedIpas: [String] = []
        for (wIdx, span) in match.matchedWordTokens.enumerated() {
            var first = true
            for tok in span.ipaTokens {
                guard let id = raw.tokenToID[tok] else { continue }
                targetGroups.append([id])
                wordFlags.append(first)
                phoneToWord.append(wIdx)
                expectedIpas.append(tok)
                first = false
            }
        }
        let batch = PronunciationV3Core.buildHeadCFeatures(
            logProbs: raw.logProbs,
            prosody: raw.rawProsody,
            clipEmbed: raw.clipEmbed,
            xRms: raw.xRms,
            targetGroups: targetGroups,
            wordInitialFlags: wordFlags
        )
        let headCScores = try? await PronunciationHeadCOnnx.shared.score(batch: batch)
        let heardIpas = batch.phones.map { $0.heardTokenID < raw.tokens.count ? raw.tokens[$0.heardTokenID] : "" }
        let rawGops = batch.phones.map(\.rawGopPeakLp)
        let meanVoiced =
            raw.prosodyFrames.isEmpty
            ? 0.0 : raw.prosodyFrames.reduce(0.0) { $0 + $1.voicedProb } / Double(raw.prosodyFrames.count)
        let peakCreak = raw.prosodyFrames.map(\.creakyProb).max() ?? 0.0
        let expectsCreak =
            match.language.lowercased().hasPrefix("vi")
            && match.matchedText.contains { vietnameseGlottalChars.contains($0) }
        return PronunciationV3Core.composeFeedback(
            words: words,
            phoneToWordIndex: phoneToWord,
            expectedIpaByPhone: expectedIpas,
            heardIpaByPhone: heardIpas,
            headCScores: headCScores,
            rawGops: rawGops,
            meanVoicedProb: meanVoiced,
            expectedGlottalCreak: expectsCreak,
            learnerPeakCreakProb: peakCreak
        )
    }

    private static func buildDspFallback(
        candidates: [ViewportSpeechMatcherCore.VisibleSpeechCandidate],
        anchorY: Double?,
        dsp: ProsodyMirrorCore.PitchPhonationSummary,
        replayIDs: Set<String>,
        refIDs: Set<String>
    ) -> ViewportActiveHighlight? {
        guard dsp.voicedFrames >= 6 else { return nil }
        let targetY = anchorY ?? 0.5
        guard
            let nearest = candidates.min(by: {
                abs($0.centerYNormalized - targetY) < abs($1.centerYNormalized - targetY)
            })
        else {
            return nil
        }
        let spans = ViewportSpeechMatcherCore.tokenizeWithIpa(
            text: nearest.text, language: nearest.language,
            readingHint: nearest.readingHint, ipaHint: nearest.ipaHint
        )
        guard !spans.isEmpty else { return nil }
        let match = ViewportSpeechMatcherCore.ViewportMatchResult(
            candidateID: nearest.id, matchedText: nearest.text,
            wordStart: 0, wordEndInclusive: spans.count - 1,
            charStart: 0, charEndExclusive: (nearest.text as NSString).length,
            language: nearest.language, confidence: 0.72, acousticSimilarity: 0.72,
            matchedWordTokens: spans, hasReferenceAudio: nearest.hasReferenceAudio,
            sourceKind: nearest.sourceKind
        )
        let feedback = PronunciationV3Core.CoachFeedback(
            tone: .retryQuiet, tipKind: .naturalRhythm, focusWordIndex: nil, focusWordText: nil,
            expectedIpa: nil, heardIpa: nil,
            wordStatuses: spans.map { .init(wordIndex: $0.wordIndex, text: $0.surface, status: .neutral) },
            consumesImmersionQuota: false
        )
        return ViewportActiveHighlight(
            candidateID: nearest.id, match: match, feedback: feedback, learnerProsody: dsp,
            headDTrajectorySimilarity: nil, hasReplay: replayIDs.contains(nearest.id),
            hasReferenceLoader: refIDs.contains(nearest.id)
        )
    }

    private func scheduleHighlightAutoClear() {
        expiryTask?.cancel()
        expiryTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(9))
            guard let self, !Task.isCancelled, self.phase == .idle else { return }
            self.activeHighlight = nil
        }
    }
}
