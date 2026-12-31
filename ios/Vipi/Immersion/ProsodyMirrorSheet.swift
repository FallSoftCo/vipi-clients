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
private final class RamPcm16Recorder: @unchecked Sendable {
    private let lock = NSLock()
    private var engine: AVAudioEngine?
    private var samples: [Int16] = []
    private let maxSamples = 16_000 * 12

    func start() throws {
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
        lock.withLock { samples.removeAll(keepingCapacity: true) }
        inputNode.installTap(onBus: 0, bufferSize: 1024, format: hwFormat) { [weak self] buffer, _ in
            guard let self else { return }
            self.appendTap(buffer, hwFormat: hwFormat, targetFormat: targetFormat, converter: converter)
        }
        try audioEngine.start()
        engine = audioEngine
    }

    private func appendTap(
        _ buffer: AVAudioPCMBuffer, hwFormat: AVAudioFormat, targetFormat: AVAudioFormat, converter: AVAudioConverter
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
        lock.withLock {
            let copyCount = min(count, self.maxSamples - self.samples.count)
            guard copyCount > 0 else { return }
            self.samples.append(contentsOf: UnsafeBufferPointer(start: ptr, count: copyCount))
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
        }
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

/// Bespoke Vipi Living Sound Mirror stage: warm paper-and-ink acoustic instrument with zero generic
/// navbar chrome, zero percentages, interactive editorial word highlights, full-bleed calligraphic
/// watercolor pitch & glottal ribbon, real v3 `Dual-Head` + `Head-C` + `Head-D` evaluation, and a
/// centered tactile thumb Voice Orb with progressive `3×` chorusing cadence dots.
struct ProsodyMirrorPracticeSheet: View {
    let phraseText: String
    let targetLanguage: String
    let loadReferenceAudio: @MainActor () async throws -> URL
    let onPracticed: (String) -> Void
    var initialCoachFeedback: PronunciationV3Core.CoachFeedback? = nil
    var initialLearnerProsody: ProsodyMirrorCore.PitchPhonationSummary? = nil

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var passIndex = 0
    @State private var referenceURL: URL?
    @State private var referenceAnalysis: ProsodyMirrorCore.PitchPhonationSummary?
    @State private var referenceClipEmbed: [[Double]] = []
    @State private var comparison: ProsodyComparisonResult?
    @State private var coachFeedback: PronunciationV3Core.CoachFeedback?
    @State private var headDSimilarity: Double?
    @State private var isRecording = false
    @State private var isPlayingReference = false
    @State private var recordingPulse = false
    @State private var notice: String?
    @State private var recorder = RamPcm16Recorder()
    @State private var player: AVAudioPlayer?

    private static let sageColor = Color(red: 0.30, green: 0.60, blue: 0.42)
    private static let amberColor = Color(red: 0.85, green: 0.54, blue: 0.17)

    private var currentStep: ProsodyMirrorCore.ChorusingStep {
        ProsodyMirrorCore.chorusingStep(passIndex: passIndex)
    }

    private var activeLearnerSummary: ProsodyMirrorCore.PitchPhonationSummary? {
        comparison?.learner ?? initialLearnerProsody
    }

    private var activeFeedback: PronunciationV3Core.CoachFeedback? {
        coachFeedback ?? initialCoachFeedback
    }

    var body: some View {
        VStack(spacing: 0) {
            stageHandleHeader
            ScrollView(showsIndicators: false) {
                VStack(spacing: 24) {
                    editorialPhraseHero
                    watercolorRibbonStage
                    whisperFeedbackLine
                }
                .padding(.top, 10)
                .padding(.bottom, 22)
            }
            thumbControlDock
            Text("Analyzed only in memory · never saved or sent")
                .font(.caption2)
                .foregroundStyle(VipiDesign.secondary.opacity(0.8))
                .padding(.bottom, 12)
        }
        .background(VipiDesign.canvas.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.hidden)
        .presentationCornerRadius(28)
        .task { await prepareReference() }
        .onDisappear { teardown() }
        .accessibilityIdentifier("prosody-mirror-sheet")
    }

    private var stageHandleHeader: some View {
        ZStack {
            Capsule()
                .fill(VipiDesign.separator)
                .frame(width: 36, height: 4)
            HStack {
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 32, height: 32)
                        .background(VipiDesign.surface, in: Circle())
                        .overlay(Circle().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.6))
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(String(localized: "Close"))
            }
        }
        .padding(.horizontal, 18)
        .padding(.top, 12)
        .padding(.bottom, 6)
    }

    private var editorialPhraseHero: some View {
        let statuses = activeFeedback?.wordStatuses ?? []
        return Group {
            if !statuses.isEmpty {
                CenteredWordFlowLayout(spacing: 7, lineSpacing: 10) {
                    ForEach(Array(statuses.enumerated()), id: \.offset) { _, word in
                        wordInkChip(word.text, status: word.status)
                    }
                }
                .frame(maxWidth: .infinity)
            } else {
                Text(verbatim: phraseText)
                    .font(.system(.title2, design: .serif).weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.horizontal, 24)
    }

    private func wordInkChip(_ text: String, status: PronunciationV3Core.WordVisualStatus) -> some View {
        let isPolish = status == .polish
        let isClear = status == .clear
        return Text(verbatim: text)
            .font(.system(.title2, design: .serif).weight(isPolish ? .semibold : .medium))
            .foregroundStyle(VipiDesign.ink)
            .padding(.horizontal, isClear || isPolish ? 6 : 2)
            .padding(.vertical, 2)
            .background(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(isClear ? Self.sageColor.opacity(0.11) : (isPolish ? Self.amberColor.opacity(0.12) : .clear))
            )
            .overlay(alignment: .bottom) {
                if isPolish {
                    Capsule()
                        .fill(Self.amberColor)
                        .frame(height: 2.5)
                        .padding(.horizontal, 4)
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
        return VStack(spacing: 8) {
            CalligraphicContourRibbon(
                referenceCurve: refCurve,
                learnerCurve: userCurve,
                hasGlottalCreak: hasCreak,
                learnerColor: contourDiverged ? Self.amberColor : VipiDesign.accent,
                referenceColor: VipiDesign.secondary,
                canvasBackground: VipiDesign.canvas
            )
            .frame(height: 128)
            .accessibilityLabel(String(localized: "Pitch contour comparison"))
            .accessibilityIdentifier("prosody-mirror-canvas")

            HStack(spacing: 16) {
                if !refCurve.isEmpty {
                    ribbonLegendItem(
                        color: VipiDesign.secondary.opacity(0.70), dashed: true, label: String(localized: "Native"))
                }
                if !userCurve.isEmpty {
                    ribbonLegendItem(
                        color: contourDiverged ? Self.amberColor : VipiDesign.accent, dashed: false,
                        label: String(localized: "You"))
                }
                if hasCreak {
                    HStack(spacing: 5) {
                        Circle().fill(Self.amberColor.opacity(0.8)).frame(width: 6, height: 6)
                        Text(String(localized: "Glottal tone")).font(.caption2).foregroundStyle(VipiDesign.secondary)
                    }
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
            let dotColor = fb.tone == .polishOne ? Self.amberColor : Self.sageColor
            VStack(spacing: 6) {
                HStack(spacing: 8) {
                    Circle().fill(dotColor).frame(width: 8, height: 8)
                    Text(Self.coachTipText(fb))
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                }
                if let sim = headDSimilarity, sim >= 0.72 {
                    Text(String(localized: "Voice flow matches the speaker closely"))
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }
            }
            .padding(.horizontal, 24)
        } else {
            Text(String(localized: "Tap the orb and say it aloud"))
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .padding(.horizontal, 24)
        }
    }

    private var thumbControlDock: some View {
        HStack(spacing: 28) {
            VStack(spacing: 7) {
                Button {
                    playReference(rate: Float(currentStep.playbackRate))
                } label: {
                    Image(systemName: isPlayingReference ? "speaker.wave.2.fill" : "speaker.wave.2")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(referenceURL == nil ? VipiDesign.secondary.opacity(0.45) : VipiDesign.ink)
                        .frame(width: 48, height: 48)
                        .background(VipiDesign.surface, in: Circle())
                        .overlay(Circle().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                }
                .buttonStyle(VipiPressStyle())
                .disabled(referenceURL == nil || isRecording)
                .accessibilityLabel(String(localized: "Listen"))
                .accessibilityIdentifier("prosody-mirror-listen")

                HStack(spacing: 5) {
                    ForEach(0..<3, id: \.self) { idx in
                        Circle()
                            .fill(idx == passIndex ? VipiDesign.accent : VipiDesign.separator)
                            .frame(width: 5, height: 5)
                    }
                }
                .accessibilityHidden(true)
            }

            ZStack {
                if isRecording && !reduceMotion {
                    Circle()
                        .stroke(VipiDesign.destructiveText.opacity(recordingPulse ? 0.14 : 0.42), lineWidth: 2)
                        .frame(width: recordingPulse ? 86 : 70, height: recordingPulse ? 86 : 70)
                        .animation(.easeInOut(duration: 1.0).repeatForever(autoreverses: true), value: recordingPulse)
                }
                Button {
                    toggleRecording()
                } label: {
                    Image(systemName: isRecording ? "stop.fill" : "mic.fill")
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .frame(width: 64, height: 64)
                        .background(
                            isRecording ? VipiDesign.destructiveText : VipiDesign.highlight,
                            in: Circle()
                        )
                        .shadow(color: VipiDesign.highlight.opacity(0.24), radius: 12, y: 4)
                }
                .buttonStyle(VipiPressStyle(scale: 0.94))
                .accessibilityLabel(
                    isRecording ? String(localized: "Stop recording") : String(localized: "Try saying it")
                )
                .accessibilityIdentifier("prosody-mirror-record")
            }
            .frame(width: 88, height: 88)

            // Quiet visual counterbalance spacer to keep Voice Orb dead-center on thumb axis.
            Color.clear.frame(width: 48, height: 48)
        }
        .padding(.vertical, 8)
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
        guard let url = referenceURL else { return }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default)
            try session.setActive(true)
            let nextPlayer = try AVAudioPlayer(contentsOf: url)
            nextPlayer.enableRate = true
            nextPlayer.rate = max(0.5, min(2.0, rate))
            nextPlayer.play()
            player = nextPlayer
            isPlayingReference = true
            let duration = nextPlayer.duration / Double(nextPlayer.rate)
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(Int((duration + 0.15) * 1000)))
                if self.player === nextPlayer {
                    self.isPlayingReference = false
                    self.passIndex = (self.passIndex + 1) % 3
                }
            }
        } catch {
            isPlayingReference = false
        }
    }

    private func toggleRecording() {
        if isRecording {
            finishRecording()
            return
        }
        player?.stop()
        isPlayingReference = false
        Task { @MainActor in
            let granted = await AVAudioApplication.requestRecordPermission()
            guard granted else {
                notice = String(localized: "Allow microphone access to compare your voice on device.")
                return
            }
            do {
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker])
                try session.setActive(true)
                try recorder.start()
                VipiHaptics.scriptSwitchDoubleTap()
                notice = nil
                isRecording = true
                recordingPulse = true
            } catch {
                notice = String(localized: "Couldn’t start microphone capture.")
            }
        }
    }

    private func finishRecording() {
        isRecording = false
        recordingPulse = false
        var pcm = recorder.stopAndConsumeNormalized()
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
        let word = fb.focusWordText ?? ""
        switch fb.tipKind {
        case .clearNativeEar: return String(localized: "Clear to a native ear")
        case .naturalRhythm: return String(localized: "Natural rhythm")
        case .glottalCreakAdd: return String(format: String(localized: "Add a brief glottal break on %@"), word)
        case .glottalCreakSoften, .toneContour: return String(format: String(localized: "Match the melody on %@"), word)
        case .lengthHold: return String(format: String(localized: "Hold the sound in %@ a beat longer"), word)
        case .soundContrast: return String(format: String(localized: "One sound to polish in %@"), word)
        case .speakCloser: return String(localized: "Speak a little closer to try again")
        }
    }

    private func teardown() {
        player?.stop()
        player = nil
        recorder.stopAndDiscard()
    }
}

/// Full-bleed paper-and-ink calligraphic pitch & glottal-ripple ribbon (zero boxed card borders).
private struct CalligraphicContourRibbon: View {
    let referenceCurve: [Double]
    let learnerCurve: [Double]
    let hasGlottalCreak: Bool
    let learnerColor: Color
    let referenceColor: Color
    let canvasBackground: Color

    var body: some View {
        Canvas { context, size in
            let insetY: CGFloat = 18
            let drawH = max(1, size.height - insetY * 2)
            for frac in [0.2, 0.5, 0.8] {
                let y = insetY + drawH * frac
                var staff = Path()
                staff.move(to: CGPoint(x: 16, y: y))
                staff.addLine(to: CGPoint(x: size.width - 16, y: y))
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
                let curve = smoothPath(learnerPts)
                context.stroke(
                    curve,
                    with: .color(learnerColor.opacity(0.16)),
                    style: StrokeStyle(lineWidth: 9.0, lineCap: .round, lineJoin: .round)
                )
                context.stroke(
                    curve,
                    with: .color(learnerColor.opacity(0.90)),
                    style: StrokeStyle(lineWidth: 3.4, lineCap: .round, lineJoin: .round)
                )
            }
            if let referencePath {
                // Keep the native dashed target subtly visible even on exact overlap with learner curve.
                if learnerPts.count >= 2 {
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
                        with: .color(Color(red: 0.85, green: 0.54, blue: 0.17).opacity(alpha)), lineWidth: 1.5)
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
