import AVFoundation
import SwiftUI
import VipiCore

/// Pure-DSP summary comparing learner pitch/phonation/rhythm against a native reference clip.
struct ProsodyComparisonResult: Equatable, Sendable {
    let reference: ProsodyMirrorCore.PitchPhonationSummary
    let learner: ProsodyMirrorCore.PitchPhonationSummary
    let pitchMatch: Double
    let rhythmMatch: Double

    static func normalizedCurve(_ summary: ProsodyMirrorCore.PitchPhonationSummary) -> [Double] {
        let voiced = summary.semitoneCurve.compactMap { $0 }
        guard voiced.count >= 2 else { return [] }
        let lo = voiced.min() ?? -6.0
        let hi = voiced.max() ?? 6.0
        let span = max(2.0, hi - lo)
        return voiced.map { max(0.0, min(1.0, ($0 - lo) / span)) }
    }

    static func compare(
        reference: ProsodyMirrorCore.PitchPhonationSummary,
        learner: ProsodyMirrorCore.PitchPhonationSummary
    ) -> ProsodyComparisonResult {
        let refCurve = normalizedCurve(reference)
        let userCurve = normalizedCurve(learner)
        let pitchMatch = contourSimilarity(
            refCurve, userCurve,
            refSlope: reference.slopeSemitones, userSlope: learner.slopeSemitones
        )
        let refDuration = max(10.0, Double(reference.voicedFrames) * 10.0)
        let refWord = max(refDuration, Double(reference.activeFrames) * 10.0)
        let userDuration = max(10.0, Double(learner.voicedFrames) * 10.0)
        let userWord = max(userDuration, Double(learner.activeFrames) * 10.0)
        let rel = ProsodyMirrorCore.compareRelativeDuration(
            learnerSegmentMs: userDuration, learnerWordMs: userWord,
            nativeSegmentMs: refDuration, nativeWordMs: refWord
        )
        let rhythmMatch = max(0.0, min(1.0, 1.0 - abs(1.0 - rel.ratio)))
        return ProsodyComparisonResult(
            reference: reference, learner: learner, pitchMatch: pitchMatch, rhythmMatch: rhythmMatch
        )
    }

    private static func contourSimilarity(
        _ a: [Double], _ b: [Double], refSlope: Double, userSlope: Double
    ) -> Double {
        let sa = resample(a, count: 24)
        let sb = resample(b, count: 24)
        guard !sa.isEmpty, sa.count == sb.count else { return 0 }
        let mae = zip(sa, sb).reduce(0.0) { $0 + abs($1.0 - $1.1) } / Double(sa.count)
        let shapeScore = max(0.0, min(1.0, 1.0 - mae * 1.4))
        let slopePenalty = (abs(refSlope) > 2.0 && (refSlope * userSlope) < 0) ? 0.25 : 0.0
        return max(0.0, shapeScore - slopePenalty)
    }

    private static func resample(_ values: [Double], count: Int) -> [Double] {
        guard values.count >= 2, count >= 2 else { return values }
        return (0..<count).map { idx in
            let pos = Double(idx) * Double(values.count - 1) / Double(count - 1)
            let lo = Int(pos.rounded(.down))
            let hi = min(values.count - 1, lo + 1)
            let frac = pos - Double(lo)
            return values[lo] * (1.0 - frac) + values[hi] * frac
        }
    }
}

/// Strictly RAM-only microphone capture (`16 kHz` mono PCM16, max `12s`, zero disk writes).
/// Discards leading acoustic-tail samples after `start(skipInitialMs:)` so speaker tail never bleeds in.
final class RamPcm16Recorder: @unchecked Sendable {
    private let lock = NSLock()
    private var engine: AVAudioEngine?
    private var samples: [Int16] = []
    private let maxSamples = 16_000 * 12
    private var tailSamplesToDrop = 0

    static func tailGateSampleCount(sampleRate: Int = 16_000, tailMs: Int = 150) -> Int {
        max(0, (sampleRate * tailMs) / 1_000)
    }

    static func dropLeadingSamples(_ input: [Double], dropCount: Int) -> [Double] {
        guard dropCount > 0 else { return input }
        if dropCount >= input.count { return [] }
        return Array(input[dropCount...])
    }

    func start(skipInitialMs: Int = 150, onLevel: @escaping @Sendable (Float) -> Void) throws {
        stopAndDiscard()
        let audioEngine = AVAudioEngine()
        let inputNode = audioEngine.inputNode
        let hwFormat = inputNode.outputFormat(forBus: 0)
        guard
            let targetFormat = AVAudioFormat(
                commonFormat: .pcmFormatInt16, sampleRate: 16_000, channels: 1, interleaved: true
            ),
            let converter = AVAudioConverter(from: hwFormat, to: targetFormat)
        else { throw NSError(domain: "ProsodyMirror", code: 1) }
        lock.withLock {
            samples.removeAll(keepingCapacity: true)
            tailSamplesToDrop = Self.tailGateSampleCount(sampleRate: 16_000, tailMs: skipInitialMs)
        }
        inputNode.installTap(onBus: 0, bufferSize: 1024, format: hwFormat) { [weak self] buffer, _ in
            guard let self else { return }
            self.appendTap(
                buffer, hwFormat: hwFormat, targetFormat: targetFormat, converter: converter, onLevel: onLevel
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

    private func appendTap(
        _ buffer: AVAudioPCMBuffer, hwFormat: AVAudioFormat, targetFormat: AVAudioFormat, converter: AVAudioConverter,
        onLevel: @escaping @Sendable (Float) -> Void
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
        let startIdx: Int = lock.withLock {
            if self.tailSamplesToDrop <= 0 { return 0 }
            let dropped = min(count, self.tailSamplesToDrop)
            self.tailSamplesToDrop -= dropped
            return dropped
        }
        guard startIdx < count else {
            onLevel(0)
            return
        }
        let keptCount = count - startIdx
        var sumSquares = 0.0
        for idx in startIdx..<count {
            let v = Double(ptr[idx]) / 32_768.0
            sumSquares += v * v
        }
        let rms = Float(sqrt(sumSquares / Double(keptCount)))
        onLevel(min(1.0, max(0.0, rms * 5.2)))
        lock.withLock {
            let copyCount = min(keptCount, self.maxSamples - self.samples.count)
            guard copyCount > 0 else { return }
            self.samples.append(contentsOf: UnsafeBufferPointer(start: ptr.advanced(by: startIdx), count: copyCount))
        }
    }

    func stopAndConsumeNormalized() -> [Double] {
        engine?.inputNode.removeTap(onBus: 0)
        engine?.stop()
        engine = nil
        return lock.withLock {
            let normalized = samples.map { Double($0) / 32_768.0 }
            for idx in samples.indices { samples[idx] = 0 }
            samples.removeAll(keepingCapacity: false)
            return normalized
        }
    }

    func stopAndDiscard() {
        engine?.inputNode.removeTap(onBus: 0)
        engine?.stop()
        engine = nil
        lock.withLock {
            for idx in samples.indices { samples[idx] = 0 }
            samples.removeAll(keepingCapacity: false)
            tailSamplesToDrop = 0
        }
    }
}

/// Strict half-duplex audio ownership coordinator for `Deep dive`, preventing native playback
/// and microphone capture from ever running simultaneously across rapid tap-phrase / tap-waveform switches.
@MainActor final class ProsodyMirrorAudioOwner {
    private(set) var isPlaybackActive = false
    private(set) var isRecordingActive = false
    private(set) var playbackGeneration: UInt64 = 0
    private(set) var recordGeneration: UInt64 = 0
    var sessionGeneration: UInt64?
    var player: AVAudioPlayer?
    let recorder = RamPcm16Recorder()
    var onStateChanged: ((Bool, Bool) -> Void)?

    /// Claims exclusive `VoiceAudioHandoff` for reference playback, stopping any active mic capture first.
    @discardableResult
    func beginPlaybackClaim() -> UInt64 {
        let wasRecording = isRecordingActive
        if wasRecording {
            stopRecordingAndDiscard(releaseHandoff: false)
        }
        recordGeneration &+= 1
        playbackGeneration &+= 1
        let gen = playbackGeneration
        isPlaybackActive = true
        SpeechPlayback.stopActiveSession()
        VoiceAudioHandoff.claim(self) { [weak self] in
            self?.yieldAll()
        }
        onStateChanged?(isPlaybackActive, isRecordingActive)
        return gen
    }

    /// Claims exclusive `VoiceAudioHandoff` for mic capture, stopping any active playback first.
    /// Returns `(generation, stoppedPriorAudio)` so callers wait out the acoustic tail when needed.
    func beginRecordingClaim() -> (generation: UInt64, stoppedPriorAudio: Bool) {
        let stoppedPriorAudio = isPlaybackActive || VoiceAudioHandoff.hasActiveOwner
        if isPlaybackActive {
            stopPlayback(releaseHandoff: false)
        }
        playbackGeneration &+= 1
        recordGeneration &+= 1
        let gen = recordGeneration
        isRecordingActive = true
        SpeechPlayback.stopActiveSession()
        VoiceAudioHandoff.claim(self) { [weak self] in
            self?.yieldAll()
        }
        onStateChanged?(isPlaybackActive, isRecordingActive)
        return (gen, stoppedPriorAudio)
    }

    func finishPlayback(expectedGeneration: UInt64? = nil) {
        if let expectedGeneration, expectedGeneration != playbackGeneration { return }
        stopPlayback(releaseHandoff: true)
    }

    func stopPlayback(releaseHandoff: Bool = true) {
        playbackGeneration &+= 1
        player?.stop()
        player = nil
        isPlaybackActive = false
        if releaseHandoff && !isRecordingActive {
            VoiceAudioHandoff.release(self)
            deactivateSessionIfOwned()
        }
        onStateChanged?(isPlaybackActive, isRecordingActive)
    }

    func stopRecordingAndDiscard(releaseHandoff: Bool = true) {
        recordGeneration &+= 1
        recorder.stopAndDiscard()
        isRecordingActive = false
        if releaseHandoff && !isPlaybackActive {
            VoiceAudioHandoff.release(self)
            deactivateSessionIfOwned()
        }
        onStateChanged?(isPlaybackActive, isRecordingActive)
    }

    func consumeRecordingSamples() -> [Double] {
        recordGeneration &+= 1
        isRecordingActive = false
        let samples = recorder.stopAndConsumeNormalized()
        if !isPlaybackActive {
            VoiceAudioHandoff.release(self)
            deactivateSessionIfOwned()
        }
        onStateChanged?(isPlaybackActive, isRecordingActive)
        return samples
    }

    func yieldAll() {
        playbackGeneration &+= 1
        recordGeneration &+= 1
        player?.stop()
        player = nil
        recorder.stopAndDiscard()
        isPlaybackActive = false
        isRecordingActive = false
        deactivateSessionIfOwned()
        onStateChanged?(false, false)
    }

    func teardown() {
        yieldAll()
        VoiceAudioHandoff.release(self)
    }

    private func deactivateSessionIfOwned() {
        guard let gen = sessionGeneration else { return }
        sessionGeneration = nil
        AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe(expectedGeneration: gen)
    }
}

/// Decodes an audio file URL strictly into an in-memory `16 kHz` mono normalized PCM buffer (`[-1, 1]`).
enum ProsodyReferenceAudioDecoder {
    static func decodeNormalized16k(url: URL, maxSeconds: Double = 12.0) -> [Double] {
        guard let file = try? AVAudioFile(forReading: url),
            let targetFormat = AVAudioFormat(
                commonFormat: .pcmFormatInt16, sampleRate: 16_000, channels: 1, interleaved: true
            ),
            let converter = AVAudioConverter(from: file.processingFormat, to: targetFormat)
        else { return [] }
        let maxOutSamples = Int(maxSeconds * 16_000.0)
        var out: [Double] = []
        guard let readBuf = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 4096) else { return [] }
        while out.count < maxOutSamples {
            do { try file.read(into: readBuf, frameCount: 4096) } catch { break }
            if readBuf.frameLength == 0 { break }
            let ratio = 16_000.0 / max(1.0, file.processingFormat.sampleRate)
            let outCap = AVAudioFrameCount(max(64, Int(Double(readBuf.frameLength) * ratio) + 32))
            guard let outBuf = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: outCap) else { break }
            nonisolated(unsafe) var supplied = false
            nonisolated(unsafe) let inputReadBuf = readBuf
            var convErr: NSError?
            let status = converter.convert(to: outBuf, error: &convErr) { _, outStatus in
                if supplied {
                    outStatus.pointee = .noDataNow
                    return nil
                }
                supplied = true
                outStatus.pointee = .haveData
                return inputReadBuf
            }
            guard status != .error, convErr == nil, let ptr = outBuf.int16ChannelData?[0] else { break }
            let count = min(Int(outBuf.frameLength), maxOutSamples - out.count)
            for idx in 0..<count { out.append(Double(ptr[idx]) / 32_768.0) }
        }
        return out
    }
}

/// Full-bleed Guava & Ink Living Sound Mirror background canvas: zero modal sheet chrome, zero
/// dimmed scrim, zero drag handle, zero card borders, zero percentages. Paints interactive
/// editorial word highlights, a delicate calligraphic watercolor pitch & glottal ribbon, real v3
/// `Dual-Head` + `Head-C` + `Head-D` evaluation, and minimal Play + centered Voice Orb + Close (`×`)
/// controls directly onto Vipi's warm paper-and-ink canvas. Tap `×` or swipe down to dissolve back
/// to the live chat.
struct ProsodyMirrorPracticeSheet: View {
    let phraseText: String
    let targetLanguage: String
    let loadReferenceAudio: @MainActor () async throws -> URL
    let onPracticed: (String) -> Void
    var initialCoachFeedback: PronunciationV3Core.CoachFeedback? = nil
    var initialLearnerProsody: ProsodyMirrorCore.PitchPhonationSummary? = nil
    var previewIsRecording: Bool = false
    var previewLiveLevel: Float = 0
    var onClose: (() -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @State private var passIndex = 0
    @State private var nextPlaybackSlow = false
    @State private var referenceURL: URL?
    @State private var referenceAnalysis: ProsodyMirrorCore.PitchPhonationSummary?
    @State private var referenceClipEmbed: [[Double]] = []
    @State private var comparison: ProsodyComparisonResult?
    @State private var coachFeedback: PronunciationV3Core.CoachFeedback?
    @State private var headDSimilarity: Double?
    @State private var isRecording = false
    @State private var liveLevel: Float = 0
    @State private var isPlayingReference = false
    @State private var ambientBreath = false
    @State private var dragOffsetY: CGFloat = 0
    @State private var notice: String?
    @State private var audioOwner = ProsodyMirrorAudioOwner()
    @State private var feedbackAnimationToken = 0
    @State private var curveDrawProgress: CGFloat = 1.0
    @State private var verdictVisible = true
    @State private var playheadProgress: Double?
    @State private var playheadTask: Task<Void, Never>?

    private var effectiveIsRecording: Bool {
        isRecording || previewIsRecording
    }

    private var effectiveLiveLevel: Float {
        isRecording ? liveLevel : previewLiveLevel
    }

    private var sageColor: Color {
        VoicePracticePalette.clearDotColor(isDark: colorScheme == .dark)
    }

    private var amberColor: Color {
        VoicePracticePalette.polishDotColor(isDark: colorScheme == .dark)
    }

    private var currentStep: ProsodyMirrorCore.ChorusingStep {
        ProsodyMirrorCore.chorusingStep(passIndex: passIndex)
    }

    private var activeLearnerSummary: ProsodyMirrorCore.PitchPhonationSummary? {
        comparison?.learner ?? initialLearnerProsody
    }

    private var activeFeedback: PronunciationV3Core.CoachFeedback? {
        coachFeedback ?? initialCoachFeedback
    }

    private var dismissProgress: Double {
        min(1.0, max(0.0, Double(dragOffsetY) / 260.0))
    }

    private func closeMirror() {
        teardown()
        if let onClose {
            onClose()
        } else {
            dismiss()
        }
    }

    var body: some View {
        ZStack {
            livingPaperBackdrop
                .ignoresSafeArea()

            VStack(spacing: 0) {
                topCloseControl

                GeometryReader { geo in
                    ScrollView(showsIndicators: false) {
                        VStack(spacing: 28) {
                            Spacer(minLength: 6)
                            editorialPhraseHero
                            watercolorRibbonStage
                            whisperFeedbackLine
                            Spacer(minLength: 12)
                        }
                        .frame(maxWidth: 520)
                        .frame(minHeight: geo.size.height)
                        .padding(.vertical, 10)
                        .frame(maxWidth: .infinity)
                    }
                    .scrollBounceBehavior(.basedOnSize)
                }

                fullWidthWaveformSpeakZone
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .offset(y: max(0, dragOffsetY))
        .opacity(1.0 - dismissProgress * 0.65)
        .task(id: phraseText) { await prepareReference() }
        .onAppear {
            audioOwner.onStateChanged = { playing, recording in
                isPlayingReference = playing
                isRecording = recording
                if !recording { liveLevel = 0 }
            }
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 4.2).repeatForever(autoreverses: true)) {
                ambientBreath = true
            }
        }
        .onDisappear { teardown() }
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
        .accessibilityIdentifier("prosody-mirror-sheet")
    }

    private var livingPaperBackdrop: some View {
        let dark = colorScheme == .dark
        let baseGlow =
            effectiveIsRecording
            ? (dark ? 0.20 : 0.14)
            : (ambientBreath ? (dark ? 0.13 : 0.085) : (dark ? 0.08 : 0.05))
        let secondaryGlow =
            activeFeedback?.tone == .polishOne
            ? amberColor
            : (activeFeedback?.tone == .clear ? sageColor : VipiDesign.accent)
        return ZStack {
            VipiDesign.canvas
            RadialGradient(
                colors: [
                    VipiDesign.accent.opacity(baseGlow),
                    VipiDesign.accent.opacity(baseGlow * 0.35),
                    .clear
                ],
                center: UnitPoint(x: 0.5, y: 0.48),
                startRadius: 24,
                endRadius: 340
            )
            RadialGradient(
                colors: [
                    secondaryGlow.opacity(dark ? 0.10 : 0.075),
                    .clear
                ],
                center: UnitPoint(x: 0.5, y: 0.84),
                startRadius: 16,
                endRadius: 280
            )
            LinearGradient(
                colors: [
                    VipiDesign.accent.opacity(dark ? 0.09 : 0.055),
                    .clear,
                    .clear,
                    VipiDesign.accent.opacity(dark ? 0.11 : 0.065)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
        }
        .allowsHitTesting(false)
    }

    private var topCloseControl: some View {
        HStack {
            Button {
                closeMirror()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink.opacity(0.78))
                    .frame(width: 40, height: 40, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityLabel(String(localized: "Close"))
            .accessibilityIdentifier("prosody-mirror-close")
            Spacer()
        }
        .padding(.leading, 20)
        .padding(.trailing, 16)
        .padding(.top, 8)
        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 16, coordinateSpace: .global)
                .onChanged { value in
                    guard value.translation.height > 0,
                        abs(value.translation.height) > abs(value.translation.width) * 1.2
                    else { return }
                    dragOffsetY = value.translation.height
                }
                .onEnded { value in
                    let shouldDismiss =
                        value.translation.height > 100 || value.predictedEndTranslation.height > 190
                    if shouldDismiss {
                        closeMirror()
                    } else if reduceMotion {
                        dragOffsetY = 0
                    } else {
                        withAnimation(.easeOut(duration: 0.22)) { dragOffsetY = 0 }
                    }
                }
        )
    }

    private func triggerReferencePlayback() {
        guard referenceURL != nil, !effectiveIsRecording else { return }
        let rate: Float = nextPlaybackSlow ? 0.78 : 1.0
        nextPlaybackSlow.toggle()
        playReference(rate: rate)
    }

    private var editorialPhraseHero: some View {
        let statuses = activeFeedback?.wordStatuses ?? []
        let hasPolish = statuses.contains { $0.status == .polish }
        let phraseContent = Group {
            if !statuses.isEmpty {
                CenteredWordFlowLayout(spacing: 5, lineSpacing: 12) {
                    ForEach(Array(statuses.enumerated()), id: \.offset) { idx, word in
                        wordInkStroke(word.text, index: idx, status: word.status, accompaniesPolish: hasPolish)
                    }
                }
                .frame(maxWidth: .infinity)
            } else {
                Text(verbatim: phraseText)
                    .font(.system(size: 34, weight: .medium, design: .serif))
                    .foregroundStyle(VipiDesign.ink)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        return
            phraseContent
            .contentShape(Rectangle())
            .onTapGesture { triggerReferencePlayback() }
            .accessibilityElement(children: .combine)
            .accessibilityLabel(Text(verbatim: phraseText))
            .accessibilityHint(
                referenceURL == nil ? Text(verbatim: "") : Text(String(localized: "Listen"))
            )
            .accessibilityAddTraits(referenceURL == nil ? [] : .isButton)
            .accessibilityIdentifier("prosody-mirror-phrase")
            .padding(.horizontal, 24)
    }

    private func wordInkStroke(
        _ text: String, index: Int, status: PronunciationV3Core.WordVisualStatus, accompaniesPolish: Bool
    ) -> some View {
        let isPolish = status == .polish
        let isClear = status == .clear
        return Text(verbatim: text)
            .font(.system(size: 34, weight: isPolish ? .semibold : .medium, design: .serif))
            .foregroundStyle(VipiDesign.ink)
            .padding(.horizontal, isClear || isPolish ? 11 : 4)
            .padding(.vertical, isPolish ? 6 : 5)
            .background {
                if isClear || isPolish {
                    HandmadeHighlighterWordBackground(
                        word: text,
                        index: index,
                        status: status,
                        isDark: colorScheme == .dark,
                        accompaniesPolish: accompaniesPolish,
                        sweepToken: feedbackAnimationToken
                    )
                }
            }
    }

    private var watercolorRibbonStage: some View {
        let refCurve = referenceAnalysis.map(ProsodyComparisonResult.normalizedCurve) ?? []
        let userCurve = activeLearnerSummary.map(ProsodyComparisonResult.normalizedCurve) ?? []
        let hasCreak =
            activeLearnerSummary?.hasGlottalCreak == true
            || referenceAnalysis?.hasGlottalCreak == true
            || activeFeedback?.tipKind == .glottalCreakAdd
            || activeFeedback?.tipKind == .glottalCreakSoften
        let contourDiverged =
            comparison.map { $0.pitchMatch < 0.62 } ?? (activeFeedback?.tone == .polishOne)
        return VStack(spacing: 12) {
            CalligraphicContourRibbon(
                referenceCurve: refCurve,
                learnerCurve: userCurve,
                hasGlottalCreak: hasCreak,
                learnerColor: contourDiverged ? amberColor : VipiDesign.accent,
                referenceColor: VipiDesign.secondary,
                glottalColor: amberColor,
                canvasBackground: VipiDesign.canvas,
                drawProgress: curveDrawProgress,
                playheadProgress: playheadProgress
            )
            .frame(height: 156)
            .contentShape(Rectangle())
            .onTapGesture { triggerReferencePlayback() }
            .accessibilityLabel(String(localized: "Pitch contour comparison"))
            .accessibilityHint(
                referenceURL == nil ? Text(verbatim: "") : Text(String(localized: "Listen"))
            )
            .accessibilityAddTraits(referenceURL == nil ? [] : .isButton)
            .accessibilityIdentifier("prosody-mirror-canvas")

            HStack(spacing: 18) {
                if !refCurve.isEmpty {
                    ribbonLegendItem(
                        color: VipiDesign.secondary.opacity(0.75), dashed: true, label: String(localized: "Native"))
                }
                if !userCurve.isEmpty {
                    ribbonLegendItem(
                        color: contourDiverged ? amberColor : VipiDesign.accent, dashed: false,
                        label: String(localized: "You"))
                }
            }
            .frame(minHeight: 16)
        }
    }

    private func ribbonLegendItem(color: Color, dashed: Bool, label: String) -> some View {
        HStack(spacing: 5) {
            if dashed {
                HStack(spacing: 2) {
                    Capsule().fill(color).frame(width: 6, height: 2)
                    Capsule().fill(color).frame(width: 6, height: 2)
                }
            } else {
                Capsule().fill(color).frame(width: 14, height: 2.5)
            }
            Text(label).font(.caption2).foregroundStyle(VipiDesign.secondary)
        }
    }

    @ViewBuilder
    private var whisperFeedbackLine: some View {
        if let notice {
            Text(notice)
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 24)
        } else if let fb = activeFeedback {
            let dotColor = fb.tone == .polishOne ? amberColor : sageColor
            HStack(spacing: 10) {
                Circle()
                    .fill(dotColor)
                    .frame(width: 10, height: 10)
                    .accessibilityHidden(true)
                Text(Self.coachTipText(fb))
                    .font(.system(size: 25, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .multilineTextAlignment(.center)
            }
            .opacity(verdictVisible ? 1.0 : 0.0)
            .offset(y: verdictVisible ? 0 : 8)
            .padding(.top, 8)
            .padding(.horizontal, 24)
        } else {
            Spacer().frame(height: 16)
        }
    }

    private var fullWidthWaveformSpeakZone: some View {
        let accentTint: Color? =
            activeFeedback?.tone == .polishOne
            ? amberColor
            : (activeFeedback?.tone == .clear ? sageColor : nil)
        return Button {
            toggleRecording()
        } label: {
            VStack(spacing: 4) {
                Text(
                    effectiveIsRecording
                        ? String(localized: "Listening…")
                        : String(localized: "Tap below to speak")
                )
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .padding(.top, 14)

                LivingAcousticWaveformCanvas(
                    rms: effectiveIsRecording ? max(0.32, effectiveLiveLevel) : 0.14,
                    isActive: effectiveIsRecording,
                    reduceMotion: reduceMotion,
                    accentTint: accentTint
                )
                .frame(maxWidth: .infinity)
                .frame(height: 132)
            }
            .frame(maxWidth: .infinity)
            .background {
                VipiDesign.canvas
                    .ignoresSafeArea(edges: .bottom)
            }
            .background(alignment: .bottom) {
                LivingAcousticWaveformCanvas(
                    rms: effectiveIsRecording ? max(0.32, effectiveLiveLevel) : 0.14,
                    isActive: effectiveIsRecording,
                    reduceMotion: reduceMotion,
                    accentTint: accentTint
                )
                .frame(height: 60)
                .scaleEffect(x: 1, y: -1)
                .opacity(0.42)
                .ignoresSafeArea(edges: .bottom)
                .allowsHitTesting(false)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(
            effectiveIsRecording ? String(localized: "Stop recording") : String(localized: "Tap below to speak")
        )
        .accessibilityIdentifier("prosody-mirror-record")
    }

    private func prepareReference() async {
        do {
            let url = try await loadReferenceAudio()
            referenceURL = url
            let decoded = await Task.detached(priority: .userInitiated) {
                ProsodyReferenceAudioDecoder.decodeNormalized16k(url: url)
            }.value
            guard !decoded.isEmpty else { return }
            referenceAnalysis = await Task.detached(priority: .userInitiated) {
                ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: decoded)
            }.value
            if let refPass = try? await PronunciationDualHeadOnnx.shared.encodeRaw(samples: decoded.map(Float.init)) {
                referenceClipEmbed = refPass.clipEmbed
            }
        } catch {
            // Optional reference clip (text-bubble practice has no friend voice note).
            referenceURL = nil
        }
    }

    private func playReference(rate: Float) {
        guard let url = referenceURL, AudioSessionCoordinator.canStartNonCallAudio() else { return }
        let playGen = audioOwner.beginPlaybackClaim()
        isRecording = false
        liveLevel = 0
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default)
            try session.setActive(true)
            audioOwner.sessionGeneration = AudioSessionCoordinator.markNonCallAudioActivated()
            let nextPlayer = try AVAudioPlayer(contentsOf: url)
            nextPlayer.enableRate = true
            nextPlayer.rate = max(0.5, min(2.0, rate))
            nextPlayer.play()
            audioOwner.player = nextPlayer
            isPlayingReference = true
            let duration = nextPlayer.duration / Double(nextPlayer.rate)
            startPlayheadAnimation(duration: duration, expectedGeneration: playGen)
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(Int((duration + 0.15) * 1000)))
                guard playGen == self.audioOwner.playbackGeneration else { return }
                self.stopPlayheadAnimation()
                self.audioOwner.finishPlayback(expectedGeneration: playGen)
                self.isPlayingReference = false
                self.passIndex = (self.passIndex + 1) % 3
            }
        } catch {
            stopPlayheadAnimation()
            audioOwner.finishPlayback(expectedGeneration: playGen)
            isPlayingReference = false
        }
    }

    private func startPlayheadAnimation(duration: Double, expectedGeneration: UInt64) {
        stopPlayheadAnimation()
        guard !reduceMotion, duration > 0.05 else {
            playheadProgress = nil
            return
        }
        let startedAt = ProcessInfo.processInfo.systemUptime
        playheadProgress = 0.0
        playheadTask = Task { @MainActor [weak audioOwner] in
            while !Task.isCancelled {
                guard let audioOwner, expectedGeneration == audioOwner.playbackGeneration else { break }
                let elapsed = ProcessInfo.processInfo.systemUptime - startedAt
                let progress = min(1.0, max(0.0, elapsed / duration))
                self.playheadProgress = progress
                if progress >= 1.0 { break }
                try? await Task.sleep(for: .milliseconds(16))
            }
            if expectedGeneration == self.audioOwner.playbackGeneration {
                self.playheadProgress = nil
            }
        }
    }

    private func stopPlayheadAnimation() {
        playheadTask?.cancel()
        playheadTask = nil
        playheadProgress = nil
    }

    private func triggerFeedbackArrivalMotion() {
        feedbackAnimationToken &+= 1
        guard !reduceMotion else {
            curveDrawProgress = 1.0
            verdictVisible = true
            return
        }
        curveDrawProgress = 0.0
        verdictVisible = false
        withAnimation(.easeOut(duration: 0.42)) {
            curveDrawProgress = 1.0
        }
        withAnimation(.spring(response: 0.24, dampingFraction: 0.84).delay(0.18)) {
            verdictVisible = true
        }
    }

    private func toggleRecording() {
        if isRecording {
            finishRecording()
            return
        }
        guard AudioSessionCoordinator.canStartNonCallAudio() else { return }
        let (recGen, stoppedPriorAudio) = audioOwner.beginRecordingClaim()
        isPlayingReference = false
        Task { @MainActor in
            let granted = await AVAudioApplication.requestRecordPermission()
            guard recGen == self.audioOwner.recordGeneration, VoiceAudioHandoff.owns(self.audioOwner) else { return }
            guard granted else {
                self.audioOwner.stopRecordingAndDiscard()
                notice = String(localized: "Allow microphone access to compare your voice on device.")
                return
            }
            if stoppedPriorAudio {
                try? await Task.sleep(for: .milliseconds(160))
                guard recGen == self.audioOwner.recordGeneration, VoiceAudioHandoff.owns(self.audioOwner) else {
                    return
                }
            }
            do {
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker])
                try session.setActive(true)
                self.audioOwner.sessionGeneration = AudioSessionCoordinator.markNonCallAudioActivated()
                try self.audioOwner.recorder.start(skipInitialMs: 150) { level in
                    Task { @MainActor in
                        guard self.isRecording else { return }
                        self.liveLevel = level
                    }
                }
                VipiHaptics.scriptSwitchDoubleTap()
                notice = nil
                isRecording = true
                liveLevel = 0.08
            } catch {
                self.audioOwner.stopRecordingAndDiscard()
                notice = String(localized: "Couldn’t start microphone capture.")
            }
        }
    }

    private func finishRecording() {
        isRecording = false
        liveLevel = 0
        var pcm = audioOwner.consumeRecordingSamples()
        guard pcm.count >= 1_600 else {
            for idx in pcm.indices { pcm[idx] = 0 }
            notice = String(localized: "Speak a little longer to compare your contour.")
            return
        }
        let ref = referenceAnalysis
        let refEmb = referenceClipEmbed
        let phrase = phraseText
        let lang = targetLanguage
        let snapshotPcm = pcm
        for idx in pcm.indices { pcm[idx] = 0 }
        Task { @MainActor in
            var workingPcm = snapshotPcm
            var workingFloats = workingPcm.map(Float.init)
            defer {
                for idx in workingPcm.indices { workingPcm[idx] = 0 }
                for idx in workingFloats.indices { workingFloats[idx] = 0 }
            }
            let learner = await Task.detached(priority: .userInitiated) { [workingPcm] in
                ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: workingPcm)
            }.value
            let comp = ProsodyComparisonResult.compare(reference: ref ?? learner, learner: learner)
            comparison = comp
            let (v3Feedback, trajSim) = await Self.evaluateV3Take(
                pcm: workingFloats, phrase: phrase, language: lang,
                refEmbed: refEmb, pitchMismatch: ref != nil && comp.pitchMatch < 0.58
            )
            coachFeedback = v3Feedback ?? Self.dspFallbackFeedback(phrase: phrase, comparison: comp)
            headDSimilarity = trajSim
            passIndex = (passIndex + 1) % 3
            triggerFeedbackArrivalMotion()
            onPracticed(phrase)
        }
    }

    private static func evaluateV3Take(
        pcm: [Float], phrase: String, language: String, refEmbed: [[Double]], pitchMismatch: Bool
    ) async -> (PronunciationV3Core.CoachFeedback?, Double?) {
        guard let raw = try? await PronunciationDualHeadOnnx.shared.encodeRaw(samples: pcm) else {
            return (nil, nil)
        }
        let spans = ViewportSpeechMatcherCore.tokenizeWithIpa(text: phrase, language: language)
        var groups: [[Int]] = []
        var flags: [Bool] = []
        var p2w: [Int] = []
        var expIpa: [String] = []
        for (wIdx, sp) in spans.enumerated() {
            var first = true
            for tok in sp.ipaTokens {
                guard let id = raw.tokenToID[tok] else { continue }
                groups.append([id])
                flags.append(first)
                p2w.append(wIdx)
                expIpa.append(tok)
                first = false
            }
        }
        let batch = PronunciationV3Core.buildHeadCFeatures(
            logProbs: raw.logProbs, prosody: raw.rawProsody, clipEmbed: raw.clipEmbed,
            xRms: raw.xRms, targetGroups: groups, wordInitialFlags: flags
        )
        let hc = try? await PronunciationHeadCOnnx.shared.score(batch: batch)
        let heard = batch.phones.map { $0.heardTokenID < raw.tokens.count ? raw.tokens[$0.heardTokenID] : "" }
        let meanVoiced =
            raw.prosodyFrames.isEmpty
            ? 0.0 : raw.prosodyFrames.reduce(0.0) { $0 + $1.voicedProb } / Double(raw.prosodyFrames.count)
        let peakCreak = raw.prosodyFrames.map(\.creakyProb).max() ?? 0.0
        let fb = PronunciationV3Core.composeFeedback(
            words: spans.map(\.surface), phoneToWordIndex: p2w,
            expectedIpaByPhone: expIpa, heardIpaByPhone: heard,
            headCScores: hc, rawGops: batch.phones.map(\.rawGopPeakLp),
            meanVoicedProb: meanVoiced,
            learnerPeakCreakProb: peakCreak,
            pitchContourMismatch: pitchMismatch
        )
        let trajSim =
            (!refEmbed.isEmpty && !raw.clipEmbed.isEmpty)
            ? PronunciationV3Core.compareTrajectoryEmbeddings(learner: raw.clipEmbed, reference: refEmbed).similarity
            : nil
        return (fb, trajSim)
    }

    private static func dspFallbackFeedback(
        phrase: String, comparison: ProsodyComparisonResult
    ) -> PronunciationV3Core.CoachFeedback {
        let words = phrase.split(whereSeparator: \.isWhitespace).map(String.init)
        let clear = comparison.pitchMatch >= 0.62
        return PronunciationV3Core.CoachFeedback(
            tone: clear ? .clear : .polishOne,
            tipKind: clear ? .naturalRhythm : .toneContour,
            focusWordIndex: clear ? nil : 0,
            focusWordText: clear ? nil : words.first,
            expectedIpa: nil, heardIpa: nil,
            wordStatuses: words.enumerated().map {
                .init(
                    wordIndex: $0.offset, text: $0.element,
                    status: clear ? .clear : ($0.offset == 0 ? .polish : .clear)
                )
            },
            consumesImmersionQuota: false
        )
    }

    private static func coachTipText(_ fb: PronunciationV3Core.CoachFeedback) -> String {
        VoicePracticeBottomBar.verdictLine(fb)
    }

    private func teardown() {
        stopPlayheadAnimation()
        audioOwner.teardown()
        isPlayingReference = false
        isRecording = false
        liveLevel = 0
    }
}

/// Full-bleed paper-and-ink calligraphic pitch & glottal-ripple ribbon (zero boxed card borders).
private struct CalligraphicContourRibbon: View {
    let referenceCurve: [Double]
    let learnerCurve: [Double]
    let hasGlottalCreak: Bool
    let learnerColor: Color
    let referenceColor: Color
    let glottalColor: Color
    let canvasBackground: Color
    var drawProgress: CGFloat = 1.0
    var playheadProgress: Double? = nil

    var body: some View {
        CalligraphicContourCanvas(
            referenceCurve: referenceCurve,
            learnerCurve: learnerCurve,
            hasGlottalCreak: hasGlottalCreak,
            learnerColor: learnerColor,
            referenceColor: referenceColor,
            glottalColor: glottalColor,
            canvasBackground: canvasBackground,
            drawProgress: drawProgress,
            playheadProgress: playheadProgress
        )
    }
}

private struct CalligraphicContourCanvas: View, Animatable {
    let referenceCurve: [Double]
    let learnerCurve: [Double]
    let hasGlottalCreak: Bool
    let learnerColor: Color
    let referenceColor: Color
    let glottalColor: Color
    let canvasBackground: Color
    var drawProgress: CGFloat
    let playheadProgress: Double?

    nonisolated var animatableData: CGFloat {
        get { drawProgress }
        set { drawProgress = newValue }
    }

    var body: some View {
        Canvas { context, size in
            let insetY: CGFloat = 20
            let drawH = max(1, size.height - insetY * 2)
            for frac in [0.2, 0.5, 0.8] {
                let y = insetY + drawH * frac
                var staff = Path()
                staff.move(to: CGPoint(x: 24, y: y))
                staff.addLine(to: CGPoint(x: size.width - 24, y: y))
                context.stroke(staff, with: .color(referenceColor.opacity(0.14)), lineWidth: 0.75)
            }
            let referencePts =
                referenceCurve.count >= 2
                ? mapPoints(referenceCurve, width: size.width, top: insetY, height: drawH)
                : []
            let referencePath = referencePts.count >= 2 ? smoothPath(referencePts) : nil
            if let referencePath, let last = referencePts.last, let first = referencePts.first {
                var wash = referencePath
                wash.addLine(to: CGPoint(x: last.x, y: size.height - 6))
                wash.addLine(to: CGPoint(x: first.x, y: size.height - 6))
                wash.closeSubpath()
                context.fill(
                    wash,
                    with: .linearGradient(
                        Gradient(colors: [referenceColor.opacity(0.16), referenceColor.opacity(0.0)]),
                        startPoint: CGPoint(x: 0, y: insetY),
                        endPoint: CGPoint(x: 0, y: size.height)
                    )
                )
            }
            let learnerPts =
                learnerCurve.count >= 2
                ? mapPoints(learnerCurve, width: size.width, top: insetY, height: drawH)
                : []
            if learnerPts.count >= 2 {
                let fullCurve = smoothPath(learnerPts)
                let progress = max(0.0, min(1.0, drawProgress))
                let drawnCurve = progress >= 0.999 ? fullCurve : fullCurve.trimmedPath(from: 0, to: progress)
                if progress > 0.001 {
                    context.stroke(
                        drawnCurve,
                        with: .color(learnerColor.opacity(0.16)),
                        style: StrokeStyle(lineWidth: 9.0, lineCap: .round, lineJoin: .round)
                    )
                    context.stroke(
                        drawnCurve,
                        with: .color(learnerColor.opacity(0.90)),
                        style: StrokeStyle(lineWidth: 3.4, lineCap: .round, lineJoin: .round)
                    )
                }
            }
            if let referencePath {
                // Keep the native dashed target subtly visible even on exact overlap with learner curve.
                if learnerPts.count >= 2 && drawProgress > 0.05 {
                    context.stroke(
                        referencePath,
                        with: .color(canvasBackground.opacity(0.50)),
                        style: StrokeStyle(lineWidth: 3.4, lineCap: .round, lineJoin: .round, dash: [5, 5])
                    )
                }
                context.stroke(
                    referencePath,
                    with: .color(referenceColor.opacity(0.70)),
                    style: StrokeStyle(lineWidth: 2.0, lineCap: .round, lineJoin: .round, dash: [5, 5])
                )
            }
            if let playhead = playheadProgress, referencePts.count >= 2 {
                let clamped = max(0.0, min(1.0, playhead))
                let exactIdx = clamped * Double(referencePts.count - 1)
                let lo = Int(exactIdx.rounded(.down))
                let hi = min(referencePts.count - 1, lo + 1)
                let frac = CGFloat(exactIdx - Double(lo))
                let head = CGPoint(
                    x: referencePts[lo].x + (referencePts[hi].x - referencePts[lo].x) * frac,
                    y: referencePts[lo].y + (referencePts[hi].y - referencePts[lo].y) * frac
                )
                let haloRect = CGRect(x: head.x - 10, y: head.y - 10, width: 20, height: 20)
                context.fill(Path(ellipseIn: haloRect), with: .color(VipiDesign.accent.opacity(0.24)))
                let dotRect = CGRect(x: head.x - 4.5, y: head.y - 4.5, width: 9, height: 9)
                context.fill(Path(ellipseIn: dotRect), with: .color(VipiDesign.accent))
            }
            if learnerPts.count >= 2, hasGlottalCreak,
                let anchorPt = glottalRippleAnchor(
                    referencePts: referencePts.count >= 2 ? referencePts : learnerPts,
                    learnerPts: learnerPts)
            {
                for (radius, alpha) in [(5.5, 0.78), (11.5, 0.45)] {
                    let rect = CGRect(
                        x: anchorPt.x - radius, y: anchorPt.y - radius, width: radius * 2, height: radius * 2)
                    context.stroke(
                        Path(ellipseIn: rect),
                        with: .color(glottalColor.opacity(alpha)), lineWidth: 1.6)
                }
            }
        }
    }

    private func glottalRippleAnchor(referencePts: [CGPoint], learnerPts: [CGPoint]) -> CGPoint? {
        guard !learnerPts.isEmpty else { return nil }
        if referencePts.count >= 5 {
            let lo = referencePts.count / 5
            let hi = referencePts.count - lo
            var bestIdx = lo
            for idx in (lo + 1)..<hi where referencePts[idx].y > referencePts[bestIdx].y {
                bestIdx = idx
            }
            if bestIdx > 0, bestIdx < referencePts.count - 1 {
                let prev = referencePts[bestIdx - 1]
                let dip = referencePts[bestIdx]
                let next = referencePts[bestIdx + 1]
                return CGPoint(
                    x: 0.125 * prev.x + 0.75 * dip.x + 0.125 * next.x,
                    y: 0.125 * prev.y + 0.75 * dip.y + 0.125 * next.y
                )
            }
            return referencePts[bestIdx]
        }
        return learnerPts[learnerPts.count / 2]
    }

    private func mapPoints(_ curve: [Double], width: CGFloat, top: CGFloat, height: CGFloat) -> [CGPoint] {
        let padX: CGFloat = 20
        let spanW = max(1, width - padX * 2)
        return curve.enumerated().map { idx, val in
            let x = padX + CGFloat(idx) / CGFloat(max(1, curve.count - 1)) * spanW
            let y = top + height * (1.0 - CGFloat(max(0.0, min(1.0, val))))
            return CGPoint(x: x, y: y)
        }
    }

    private func smoothPath(_ pts: [CGPoint]) -> Path {
        var path = Path()
        guard let first = pts.first else { return path }
        path.move(to: first)
        guard pts.count > 2 else {
            if let last = pts.last { path.addLine(to: last) }
            return path
        }
        for i in 1..<pts.count {
            let prev = pts[i - 1]
            let curr = pts[i]
            let mid = CGPoint(x: (prev.x + curr.x) * 0.5, y: (prev.y + curr.y) * 0.5)
            path.addQuadCurve(to: mid, control: prev)
        }
        if let last = pts.last { path.addLine(to: last) }
        return path
    }
}

/// Centered horizontal wrapping layout for editorial phrase hero chips.
private struct CenteredWordFlowLayout: Layout {
    var spacing: CGFloat = 7
    var lineSpacing: CGFloat = 10

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let rows = computeRows(maxWidth: proposal.width ?? .infinity, subviews: subviews)
        let height = rows.reduce(0) { $0 + $1.height } + max(0, CGFloat(rows.count - 1)) * lineSpacing
        let width = proposal.width ?? (rows.map(\.width).max() ?? 0)
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let rows = computeRows(maxWidth: bounds.width, subviews: subviews)
        var y = bounds.minY
        for row in rows {
            var x = bounds.minX + max(0, (bounds.width - row.width) * 0.5)
            for item in row.items {
                subviews[item.index].place(
                    at: CGPoint(x: x, y: y + (row.height - item.size.height) * 0.5),
                    proposal: ProposedViewSize(item.size)
                )
                x += item.size.width + spacing
            }
            y += row.height + lineSpacing
        }
    }

    private struct RowItem {
        let index: Int
        let size: CGSize
    }
    private struct Row {
        var items: [RowItem] = []
        var width: CGFloat = 0
        var height: CGFloat = 0
    }

    private func computeRows(maxWidth: CGFloat, subviews: Subviews) -> [Row] {
        var rows: [Row] = []
        var current = Row()
        for (idx, view) in subviews.enumerated() {
            let size = view.sizeThatFits(.unspecified)
            let needed = current.items.isEmpty ? size.width : current.width + spacing + size.width
            if !current.items.isEmpty && needed > maxWidth {
                rows.append(current)
                current = Row()
            }
            current.width = current.items.isEmpty ? size.width : current.width + spacing + size.width
            current.height = max(current.height, size.height)
            current.items.append(RowItem(index: idx, size: size))
        }
        if !current.items.isEmpty { rows.append(current) }
        return rows
    }
}
