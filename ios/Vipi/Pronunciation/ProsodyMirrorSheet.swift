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
            refCurve,
            userCurve,
            refSlope: reference.slopeSemitones,
            userSlope: learner.slopeSemitones
        )
        let refDuration = max(10.0, Double(reference.voicedFrames) * 10.0)
        let refWord = max(refDuration, Double(reference.activeFrames) * 10.0)
        let userDuration = max(10.0, Double(learner.voicedFrames) * 10.0)
        let userWord = max(userDuration, Double(learner.activeFrames) * 10.0)
        let rel = ProsodyMirrorCore.compareRelativeDuration(
            learnerSegmentMs: userDuration,
            learnerWordMs: userWord,
            nativeSegmentMs: refDuration,
            nativeWordMs: refWord
        )
        let rhythmMatch = max(0.0, min(1.0, 1.0 - abs(1.0 - rel.ratio)))
        return ProsodyComparisonResult(
            reference: reference,
            learner: learner,
            pitchMatch: pitchMatch,
            rhythmMatch: rhythmMatch
        )
    }

    private static func contourSimilarity(
        _ a: [Double],
        _ b: [Double],
        refSlope: Double,
        userSlope: Double
    ) -> Double {
        let sa = resample(a, count: 24)
        let sb = resample(b, count: 24)
        guard !sa.isEmpty, sa.count == sb.count else { return 0 }
        let mae = zip(sa, sb).reduce(0.0) { $0 + abs($1.0 - $1.1) } / Double(sa.count)
        let shapeScore = max(0.0, min(1.0, 1.0 - mae * 1.4))
        let slopePenalty =
            (abs(refSlope) > 2.0 && (refSlope * userSlope) < 0) ? 0.25 : 0.0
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
                commonFormat: .pcmFormatInt16,
                sampleRate: 16_000,
                channels: 1,
                interleaved: true
            ),
            let converter = AVAudioConverter(from: hwFormat, to: targetFormat)
        else {
            throw NSError(domain: "ProsodyMirror", code: 1)
        }
        lock.withLock { samples.removeAll(keepingCapacity: true) }
        inputNode.installTap(onBus: 0, bufferSize: 1024, format: hwFormat) { [weak self] buffer, _ in
            guard let self else { return }
            let ratio = 16_000.0 / max(1.0, hwFormat.sampleRate)
            let outCap = AVAudioFrameCount(max(64, Int(Double(buffer.frameLength) * ratio) + 32))
            guard let outBuf = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: outCap) else { return }
            var supplied = false
            var convErr: NSError?
            let status = converter.convert(to: outBuf, error: &convErr) { _, outStatus in
                if supplied {
                    outStatus.pointee = .noDataNow
                    return nil
                }
                supplied = true
                outStatus.pointee = .haveData
                return buffer
            }
            guard status != .error, convErr == nil, let ptr = outBuf.int16ChannelData?[0] else { return }
            let count = Int(outBuf.frameLength)
            guard count > 0 else { return }
            self.lock.withLock {
                let remaining = self.maxSamples - self.samples.count
                guard remaining > 0 else { return }
                let copyCount = min(count, remaining)
                self.samples.append(contentsOf: UnsafeBufferPointer(start: ptr, count: copyCount))
            }
        }
        try audioEngine.start()
        engine = audioEngine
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
                commonFormat: .pcmFormatInt16,
                sampleRate: 16_000,
                channels: 1,
                interleaved: true
            ),
            let converter = AVAudioConverter(from: file.processingFormat, to: targetFormat)
        else { return [] }

        let maxOutSamples = Int(maxSeconds * 16_000.0)
        var out: [Double] = []
        let chunkFrames: AVAudioFrameCount = 4096
        guard let readBuf = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: chunkFrames) else {
            return []
        }
        while out.count < maxOutSamples {
            do {
                try file.read(into: readBuf, frameCount: chunkFrames)
            } catch {
                break
            }
            if readBuf.frameLength == 0 { break }
            let ratio = 16_000.0 / max(1.0, file.processingFormat.sampleRate)
            let outCap = AVAudioFrameCount(max(64, Int(Double(readBuf.frameLength) * ratio) + 32))
            guard let outBuf = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: outCap) else { break }
            var supplied = false
            var convErr: NSError?
            let status = converter.convert(to: outBuf, error: &convErr) { _, outStatus in
                if supplied {
                    outStatus.pointee = .noDataNow
                    return nil
                }
                supplied = true
                outStatus.pointee = .haveData
                return readBuf
            }
            guard status != .error, convErr == nil, let ptr = outBuf.int16ChannelData?[0] else { break }
            let count = min(Int(outBuf.frameLength), maxOutSamples - out.count)
            for idx in 0..<count {
                out.append(Double(ptr[idx]) / 32_768.0)
            }
        }
        return out
    }
}

/// Interactive RAM-only pure-DSP Prosody & Phonation Mirror + 3x Chorusing practice sheet.
struct ProsodyMirrorPracticeSheet: View {
    let phraseText: String
    let targetLanguage: String
    let loadReferenceAudio: @MainActor () async throws -> URL
    let onPracticed: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var passIndex = 0
    @State private var referenceURL: URL?
    @State private var referenceAnalysis: ProsodyMirrorCore.PitchPhonationSummary?
    @State private var comparison: ProsodyComparisonResult?
    @State private var isRecording = false
    @State private var isPlayingReference = false
    @State private var notice: String?
    @State private var recorder = RamPcm16Recorder()
    @State private var player: AVAudioPlayer?

    private var currentStep: ProsodyMirrorCore.ChorusingStep {
        ProsodyMirrorCore.chorusingStep(passIndex: passIndex)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text(verbatim: phraseText)
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .fixedSize(horizontal: false, vertical: true)

                    chorusingControls
                    contourCanvas
                    feedbackSection

                    if let notice {
                        Text(notice)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }

                    Text("Analyzed only in memory · never saved or sent")
                        .font(.caption2)
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.top, 4)
                }
                .padding(18)
            }
            .background(VipiDesign.canvas)
            .navigationTitle("Practice pronunciation")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .task { await prepareReference() }
        .onDisappear { teardown() }
        .accessibilityIdentifier("prosody-mirror-sheet")
    }

    private var chorusingControls: some View {
        HStack(spacing: 10) {
            Button {
                playReference(rate: Float(currentStep.playbackRate))
            } label: {
                Label(
                    String(localized: "Listen \(String(format: "%.2gx", currentStep.playbackRate))"),
                    systemImage: isPlayingReference ? "speaker.wave.2.fill" : "play.fill"
                )
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(VipiDesign.surface, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
            }
            .buttonStyle(VipiPressStyle())
            .disabled(referenceURL == nil || isRecording)
            .accessibilityIdentifier("prosody-mirror-listen")

            Button {
                toggleRecording()
            } label: {
                Label(
                    isRecording ? String(localized: "Stop recording") : String(localized: "Try saying it"),
                    systemImage: isRecording ? "stop.circle.fill" : "mic.fill"
                )
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.onHighlight)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(
                    isRecording ? VipiDesign.destructiveText : VipiDesign.highlight,
                    in: Capsule()
                )
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("prosody-mirror-record")
        }
    }

    private var contourCanvas: some View {
        let refContour = referenceAnalysis.map(ProsodyComparisonResult.normalizedCurve) ?? []
        let userContour = comparison.map { ProsodyComparisonResult.normalizedCurve($0.learner) } ?? []
        let hasCreak =
            comparison?.learner.hasGlottalCreak == true
            || comparison?.reference.hasGlottalCreak == true
        return Canvas { context, size in
            drawContour(
                refContour,
                in: context,
                size: size,
                color: VipiDesign.secondary.opacity(0.65),
                dashed: true
            )
            drawContour(
                userContour,
                in: context,
                size: size,
                color: VipiDesign.accent,
                dashed: false
            )
            if hasCreak {
                let rect = CGRect(x: size.width - 14, y: size.height - 14, width: 8, height: 8)
                context.fill(Path(ellipseIn: rect), with: .color(.orange.opacity(0.85)))
            }
        }
        .frame(height: 124)
        .padding(12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityLabel(String(localized: "Pitch contour comparison"))
        .accessibilityIdentifier("prosody-mirror-canvas")
    }

    @ViewBuilder
    private var feedbackSection: some View {
        if let comparison {
            HStack(spacing: 12) {
                metricPill(
                    title: String(localized: "Pitch match"),
                    value: "\(Int((comparison.pitchMatch * 100).rounded()))%"
                )
                metricPill(
                    title: String(localized: "Rhythm match"),
                    value: "\(Int((comparison.rhythmMatch * 100).rounded()))%"
                )
            }
            if comparison.learner.hasGlottalCreak || comparison.reference.hasGlottalCreak {
                Label(
                    String(localized: "Glottal / creaky tone detected"),
                    systemImage: "waveform.path.ecg"
                )
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.practiceInk)
            }
        }
    }

    private func metricPill(title: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.caption2).foregroundStyle(VipiDesign.secondary)
            Text(value).font(.headline).foregroundStyle(VipiDesign.ink)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func drawContour(
        _ points: [Double],
        in context: GraphicsContext,
        size: CGSize,
        color: Color,
        dashed: Bool
    ) {
        guard points.count >= 2 else { return }
        var path = Path()
        for (idx, val) in points.enumerated() {
            let x = CGFloat(idx) / CGFloat(points.count - 1) * size.width
            let y = size.height * (1.0 - CGFloat(max(0, min(1, val))))
            if idx == 0 { path.move(to: CGPoint(x: x, y: y)) } else { path.addLine(to: CGPoint(x: x, y: y)) }
        }
        let style = StrokeStyle(
            lineWidth: dashed ? 2.0 : 3.0,
            lineCap: .round,
            lineJoin: .round,
            dash: dashed ? [6, 5] : []
        )
        context.stroke(path, with: .color(color), style: style)
    }

    private func prepareReference() async {
        do {
            let url = try await loadReferenceAudio()
            referenceURL = url
            let analysis = await Task.detached(priority: .userInitiated) {
                let pcm = ProsodyReferenceAudioDecoder.decodeNormalized16k(url: url)
                return ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: pcm)
            }.value
            referenceAnalysis = analysis
        } catch {
            notice = String(localized: "Couldn’t load reference audio.")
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
                notice = nil
                isRecording = true
            } catch {
                notice = String(localized: "Couldn’t start microphone capture.")
            }
        }
    }

    private func finishRecording() {
        isRecording = false
        let pcm = recorder.stopAndConsumeNormalized()
        guard pcm.count >= 1_600 else {
            notice = String(localized: "Speak a little longer to compare your contour.")
            return
        }
        let ref = referenceAnalysis
        Task { @MainActor in
            let learner = await Task.detached(priority: .userInitiated) {
                ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: pcm)
            }.value
            if let ref {
                comparison = ProsodyComparisonResult.compare(reference: ref, learner: learner)
            } else {
                comparison = ProsodyComparisonResult.compare(reference: learner, learner: learner)
            }
            passIndex = (passIndex + 1) % 3
            onPracticed(phraseText)
        }
    }

    private func teardown() {
        player?.stop()
        player = nil
        recorder.stopAndDiscard()
    }
}
