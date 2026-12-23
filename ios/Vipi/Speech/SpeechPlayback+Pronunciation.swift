import AVFoundation
import Foundation
import UIKit
import VipiCore
import os

private let pronunciationPlaybackLogger = Logger(subsystem: "co.fallsoft.vipi", category: "pronunciation-playback")

extension PronunciationPlaybackMode {
    var isHuman: Bool {
        switch self {
        case .humanPhraseNormal, .humanWordsNormal, .humanSlow:
            return true
        case .studioVoiceNormal, .studioVoiceSlow, .neuralTtsNormal, .neuralTtsSlow:
            return false
        }
    }

    var isStudio: Bool {
        self == .studioVoiceNormal || self == .studioVoiceSlow
    }

    var isRecorded: Bool {
        isHuman || isStudio
    }
}

extension SpeechPlayback {
    nonisolated static func nonPIIErrorSummary(stage: String, error: Error) -> String {
        let nsError = error as NSError
        return
            "stage=\(stage) type=\(String(describing: type(of: error))) domain=\(nsError.domain) code=\(nsError.code)"
    }

    nonisolated static func logPlaybackError(stage: String, error: Error) {
        let summary = nonPIIErrorSummary(stage: stage, error: error)
        pronunciationPlaybackLogger.error("\(summary, privacy: .public)")
    }

    func currentClockMs() -> Int64 {
        Int64((clockValue() * 1000.0).rounded())
    }

    func hasHumanPackForAnySpan(_ spans: [(text: String, language: String)]) -> Bool {
        spans.contains { pronunciationStore.isCorePackInstalled(for: $0.language) }
            || {
                let caps = pronunciationStore.cachedCapabilities(for: spans, hasNeuralTts: false)
                return caps.hasHumanPhrase
                    || caps.hasStudioPhrase
                    || PronunciationPlaybackCyclePolicy.meetsMixedWordCoverageThreshold(for: caps)
            }()
    }

    func resolveNextPlaybackDecision(
        targetID: String,
        spans: [(text: String, language: String)],
        autoplay: Bool
    ) -> PronunciationCycleDecision? {
        let ttsAvailable = hasAvailableTTSVoice(for: spans)
        let caps = pronunciationStore.cachedCapabilities(for: spans, hasNeuralTts: ttsAvailable)
        if autoplay {
            resetCyclePolicy()
        }
        if let decision = nextCycleDecision(targetID: targetID, capabilities: caps, nowMs: currentClockMs()) {
            return decision
        }
        guard ttsAvailable else { return nil }
        return PronunciationCycleDecision(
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

    func neuralFallbackDecision(for decision: PronunciationCycleDecision) -> PronunciationCycleDecision {
        let slow =
            decision.mode == .humanSlow || decision.mode == .studioVoiceSlow || decision.mode == .neuralTtsSlow
        let mode: PronunciationPlaybackMode = slow ? .neuralTtsSlow : .neuralTtsNormal
        return PronunciationCycleDecision(
            mode: mode,
            stepIndex: decision.stepIndex,
            totalSteps: decision.totalSteps,
            playbackRate: mode.playbackRate,
            usesWholePhraseClip: false,
            preferAlternateAccent: false,
            badgeKey: mode.badgeKey,
            accentLabel: nil,
            speakerLabel: nil
        )
    }

    func presentRenderedAudioMode(
        decision: PronunciationCycleDecision,
        messageID: String,
        autoplay: Bool,
        humanWordCount: Int,
        studioWordCount: Int
    ) {
        guard !autoplay else { return }
        presentTransientMode(
            decision: decision,
            messageID: messageID,
            humanWordCount: humanWordCount,
            studioWordCount: studioWordCount
        )
    }

    func presentTransientMode(
        decision: PronunciationCycleDecision,
        messageID: String,
        humanWordCount: Int? = nil,
        studioWordCount: Int? = nil
    ) {
        let label =
            if let humanWordCount, let studioWordCount {
                PronunciationModeFormatter.badgeText(
                    for: decision, humanWordCount: humanWordCount, studioWordCount: studioWordCount)
            } else {
                PronunciationModeFormatter.badgeText(for: decision)
            }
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
            let announcement =
                if let humanWordCount, let studioWordCount {
                    PronunciationModeFormatter.voiceOverAnnouncement(
                        for: decision, humanWordCount: humanWordCount, studioWordCount: studioWordCount)
                } else {
                    PronunciationModeFormatter.voiceOverAnnouncement(for: decision)
                }
            UIAccessibility.post(notification: .announcement, argument: announcement)
        }
    }

    /// Returns `true` when Tap 1 (or human-only initial lookup) has missing phrase/word candidates
    /// that hit Stage 2 Bloom (or qualify for lazy Bloom re-hydration) so Stage 2 parallel prefetch
    /// runs even on partial-match Deep sentences (e.g. 5/6 Stage 1 + 1 Stage 2).
    func willAttemptStage2Upgrade(
        initialDecision: PronunciationCycleDecision?,
        spans: [(text: String, language: String)],
        autoplay: Bool
    ) -> Bool {
        guard !autoplay else { return false }
        if let initialDecision, initialDecision.stepIndex != 0 {
            return false
        }
        return pronunciationStore.hasPendingStage2Candidates(for: spans)
    }

    func resolveStage2UpgradeIfAvailable(
        initialDecision: PronunciationCycleDecision?,
        spans: [(text: String, language: String)],
        autoplay: Bool
    ) async -> PronunciationCycleDecision? {
        guard willAttemptStage2Upgrade(initialDecision: initialDecision, spans: spans, autoplay: autoplay) else {
            return initialDecision
        }
        await pronunciationStore.prefetchStage2Buckets(for: spans)
        guard !Task.isCancelled else { return initialDecision }
        let upgraded = PronunciationPlaybackCyclePolicy.availableDecisions(
            for: pronunciationStore.cachedCapabilities(for: spans, hasNeuralTts: hasAvailableTTSVoice(for: spans)))
        if let first = upgraded.first, first.mode.isRecorded {
            return first
        }
        return initialDecision ?? upgraded.first
    }

    /// Renders spans via `HumanSpeechStitcher` off `@MainActor` using cached Stage 1/Stage 2 human
    /// Ogg Opus clips (`allowNetwork: false` after bounded parallel prefetch completes) and bridging
    /// any rare missing word through Vipi's Piper Neural TTS / local speech pair.
    /// Never silently drops a speakable span.
    func renderHumanAudioSpans(
        _ spans: [(text: String, language: String)],
        decision: PronunciationCycleDecision,
        allowNetwork: Bool = false
    ) async throws -> (
        spans: [(span: (text: String, language: String), audio: RenderedSpeech)],
        humanWordCount: Int,
        studioWordCount: Int
    )? {
        guard decision.mode.isRecorded else { return nil }
        let speakableSpans = spans.filter { SpeechChunks.hasSpokenContent($0.text) }
        guard !speakableSpans.isEmpty else { return nil }

        let bridge = makeTTSWordBridge()
        let store = pronunciationStore
        var renderedSpans: [(span: (text: String, language: String), audio: RenderedSpeech)] = []
        renderedSpans.reserveCapacity(speakableSpans.count)
        var totalHuman = 0
        var totalStudio = 0

        for span in speakableSpans {
            try Task.checkCancellation()
            do {
                if let stitched = try await HumanSpeechStitcher.renderSpan(
                    text: span.text,
                    language: span.language,
                    decision: decision,
                    store: store,
                    allowNetwork: allowNetwork,
                    ttsWordBridge: bridge
                ) {
                    totalHuman += stitched.humanWordCount
                    totalStudio += stitched.studioWordCount
                    renderedSpans.append((span, stitched.rendered))
                } else if speakableSpans.count > 1, let pair = activeSpeechPair {
                    let fallback = try await pair.render([span])
                    renderedSpans.append((span, fallback))
                } else {
                    // Single-span abort (caller falls back to smooth full-sentence Neural TTS) or
                    // multi-span human-only mode where dropping a span is strictly forbidden.
                    return nil
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                Self.logPlaybackError(stage: "human_stitch", error: error)
                throw error
            }
        }
        return (totalHuman + totalStudio) > 0 && renderedSpans.count == speakableSpans.count
            ? (renderedSpans, totalHuman, totalStudio)
            : nil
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
            try Task.checkCancellation()
            let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
            if NeuralSpeech.isRuntimeAvailable, await MainActor.run(body: { NeuralVoiceStore.shared.isInstalled(code) })
            {
                do {
                    let rendered = try await NeuralSpeech.shared.render(word, language: code, to: nil)
                    if let pcm = rendered.pcm {
                        return pcm
                    }
                } catch is CancellationError {
                    throw CancellationError()
                } catch {
                    pronunciationPlaybackLogger.debug(
                        "Neural word bridge failed for \(code, privacy: .public): \(String(describing: type(of: error)), privacy: .public)"
                    )
                }
            }
            try Task.checkCancellation()
            guard let self else { return nil }
            let speech = try await self.renderFallbackWordViaPair(word: word, language: language)
            try Task.checkCancellation()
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

    private func renderFallbackWordViaPair(word: String, language: String) async throws -> RenderedSpeech? {
        try Task.checkCancellation()
        guard let pair = activeSpeechPair else { return nil }
        do {
            return try await pair.render([(word, language)])
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            Self.logPlaybackError(stage: "human_word_bridge_pair", error: error)
            return nil
        }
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
