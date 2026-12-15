import AVFoundation
import Foundation
import UIKit
import VipiCore

extension PronunciationPlaybackMode {
    var isHuman: Bool {
        switch self {
        case .humanPhraseNormal, .humanWordsNormal, .humanSlow:
            return true
        case .neuralTtsNormal, .neuralTtsSlow:
            return false
        }
    }
}

extension SpeechPlayback {
    func currentClockMs() -> Int64 {
        Int64((clockValue() * 1000.0).rounded())
    }

    func resolveNextPlaybackDecision(
        message: String,
        spans: [(text: String, language: String)],
        autoplay: Bool
    ) -> PronunciationCycleDecision {
        let caps = pronunciationStore.cachedCapabilities(for: spans, hasNeuralTts: true)
        if autoplay {
            resetCyclePolicy()
        }
        return nextCycleDecision(targetID: message, capabilities: caps, nowMs: currentClockMs())
            ?? PronunciationCycleDecision(
                mode: .neuralTtsNormal,
                stepIndex: 0,
                totalSteps: 1,
                playbackRate: PronunciationPlaybackCyclePolicy.normalRate,
                usesWholePhraseClip: false,
                preferAlternateAccent: false,
                badgeKey: PronunciationPlaybackMode.neuralTtsNormal.badgeKey,
                accentLabel: nil,
                speakerLabel: nil
            )
    }

    func presentTransientMode(decision: PronunciationCycleDecision, messageID: String) {
        let label = PronunciationModeFormatter.badgeText(for: decision)
        updateTransientMode(label: label, messageID: messageID)
        replaceModeLabelFadeTask(
            Task { @MainActor [weak self] in
                do { try await Task.sleep(for: .milliseconds(2_200)) } catch { return }
                guard let self, !Task.isCancelled else { return }
                if self.transientModeMessageID == messageID && self.transientModeLabel == label {
                    self.updateTransientMode(label: nil, messageID: nil)
                }
            }
        )
        if UIAccessibility.isVoiceOverRunning {
            let announcement = PronunciationModeFormatter.voiceOverAnnouncement(for: decision)
            UIAccessibility.post(notification: .announcement, argument: announcement)
        }
    }

    func resolveStage2UpgradeIfAvailable(
        initialDecision: PronunciationCycleDecision,
        spans: [(text: String, language: String)],
        autoplay: Bool
    ) async -> PronunciationCycleDecision {
        guard !autoplay && initialDecision.stepIndex == 0 && !initialDecision.mode.isHuman,
            pronunciationStore.hasPendingStage2Candidates(for: spans)
        else {
            return initialDecision
        }
        await pronunciationStore.prefetchStage2Buckets(for: spans)
        guard !Task.isCancelled else { return initialDecision }
        let upgraded = PronunciationPlaybackCyclePolicy.availableDecisions(
            for: pronunciationStore.cachedCapabilities(for: spans, hasNeuralTts: true))
        if let first = upgraded.first, first.mode.isHuman {
            return first
        }
        return initialDecision
    }

    /// Renders spans via `HumanSpeechStitcher` off `@MainActor` using cached Stage 1/Stage 2 human
    /// Ogg Opus clips (`allowNetwork: false` after bounded prefetch completes) and bridging any rare
    /// missing word through Vipi's Piper Neural TTS / local speech pair.
    func renderHumanAudioSpans(
        _ spans: [(text: String, language: String)],
        decision: PronunciationCycleDecision,
        allowNetwork: Bool = false
    ) async throws -> [(span: (text: String, language: String), audio: RenderedSpeech)]? {
        guard decision.mode.isHuman else { return nil }
        let bridge = makeTTSWordBridge()
        let store = pronunciationStore
        var renderedSpans: [(span: (text: String, language: String), audio: RenderedSpeech)] = []
        renderedSpans.reserveCapacity(spans.count)
        var anyHuman = false

        for span in spans {
            try Task.checkCancellation()
            guard SpeechChunks.hasSpokenContent(span.text) else {
                continue
            }
            if let stitched = try await HumanSpeechStitcher.renderSpan(
                text: span.text,
                language: span.language,
                decision: decision,
                store: store,
                allowNetwork: allowNetwork,
                ttsWordBridge: bridge
            ) {
                anyHuman = true
                renderedSpans.append((span, stitched.rendered))
            } else if let pair = activeSpeechPair {
                let fallback = try await pair.render([span])
                renderedSpans.append((span, fallback))
            }
        }
        return anyHuman && !renderedSpans.isEmpty ? renderedSpans : nil
    }

    func registerTimedWords(
        marks: [SpeechMark],
        chunkLength: Int,
        textOffset: Int,
        spokenText: NSString,
        bytesPerFrame: Int,
        frameLength: Int64
    ) {
        let ordered = marks.sorted { $0.byteSampleOffset < $1.byteSampleOffset }
        for (index, mark) in ordered.enumerated() {
            guard mark.start >= 0, mark.start <= chunkLength, mark.length > 0,
                mark.length <= chunkLength - mark.start
            else { continue }
            let range = NSRange(location: textOffset + mark.start, length: mark.length)
            guard range.location >= 0, range.length > 0, NSMaxRange(range) <= spokenText.length else { continue }
            let start = scheduledFrames + Int64(mark.byteSampleOffset / bytesPerFrame)
            let nextFrame =
                index + 1 < ordered.count
                ? Int64(ordered[index + 1].byteSampleOffset / bytesPerFrame) : frameLength
            let end =
                scheduledFrames
                + min(nextFrame, mark.endByteSampleOffset.map { Int64($0 / bytesPerFrame) } ?? nextFrame)
            guard end > start else { continue }
            timedWords.append(.init(range: range, text: spokenText.substring(with: range), start: start, end: end))
        }
    }

    private func makeTTSWordBridge() -> HumanSpeechStitcher.TTSWordBridge {
        return { [weak self] word, language in
            let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
            if NeuralSpeech.isRuntimeAvailable, await MainActor.run(body: { NeuralVoiceStore.shared.isInstalled(code) })
            {
                if let rendered = try? await NeuralSpeech.shared.render(word, language: code, to: nil),
                    let pcm = rendered.pcm
                {
                    return pcm
                }
            }
            guard let self else { return nil }
            let speech = await self.renderFallbackWordViaPair(word: word, language: language)
            guard let speech else { return nil }
            if let pcm = speech.pcm {
                return pcm
            }
            if let file = try? AVAudioFile(forReading: speech.file) {
                return Self.readPCMFromAudioFile(file)
            }
            return nil
        }
    }

    private func renderFallbackWordViaPair(word: String, language: String) async -> RenderedSpeech? {
        guard let pair = activeSpeechPair else { return nil }
        return try? await pair.render([(word, language)])
    }

    nonisolated private static func readPCMFromAudioFile(_ file: AVAudioFile) -> BufferedPCM? {
        let format = file.processingFormat
        let frames = AVAudioFrameCount(max(0, min(file.length, 24_000 * 10)))
        guard frames > 0, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frames) else { return nil }
        do {
            try file.read(into: buffer)
        } catch {
            return nil
        }
        let count = Int(buffer.frameLength)
        guard count > 0, let channel = buffer.floatChannelData?[0] else { return nil }
        var samples = [Float](repeating: 0, count: count)
        samples.withUnsafeMutableBufferPointer { dst in
            if let base = dst.baseAddress {
                base.update(from: channel, count: count)
            }
        }
        return BufferedPCM(sampleRate: format.sampleRate, channels: 1, samples: samples)
    }
}
