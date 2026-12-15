import AVFoundation
import Foundation
import VipiCore

struct StitchedHumanSpeech: Sendable {
    let rendered: RenderedSpeech
    let decision: PronunciationCycleDecision
    let humanWordCount: Int
    let bridgedWordCount: Int
    let anchorSpeakerName: String?
    let accentCode: String?
}

/// Ownership: Anchor-speaker DSP word stitching engine producing 24 kHz mono Float32 PCM with
/// 18 ms Hann crossfades into a -62 dBFS filtered room-tone floor, exact punctuation pauses from
/// `PronunciationTextNormalizer`, seamless Piper/TTS bridging for rare missing words, and
/// sample-exact `SpeechMark` offsets (`±0 ms` karaoke accuracy).
enum HumanSpeechStitcher: Sendable {
    static let sampleRate: Double = 24_000
    static let samplesPerMillisecond: Int = 24
    static let hannCrossfadeMs: Int = 18
    static let hannCrossfadeSamples: Int = 432  // 18 ms @ 24 kHz
    static let roomToneDbfs: Double = -62.0
    static let targetBridgeRmsDbfs: Double = -16.0
    static let maxUtteranceSamples: Int = 24_000 * 120  // 120 s safety ceiling

    typealias TTSWordBridge = @Sendable (String, String) async throws -> BufferedPCM?

    private struct ResolvedWordClip: Sendable {
        let span: PronunciationWordSpan
        let samples: [Float]
        let isHuman: Bool
        let speakerName: String?
        let accentCode: String?
    }

    /// Synthesizes one utterance span in a human-first playback mode (`.humanPhraseNormal`,
    /// `.humanWordsNormal`, or `.humanSlow`) completely off `@MainActor`, returning `nil` if no human
    /// audio is usable so callers can cleanly fall back to full-utterance neural TTS.
    nonisolated static func renderSpan(
        text: String,
        language: String,
        decision: PronunciationCycleDecision,
        store: NativePronunciationStore,
        allowNetwork: Bool = false,
        ttsWordBridge: @escaping TTSWordBridge
    ) async throws -> StitchedHumanSpeech? {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !baseLang.isEmpty else { return nil }

        // Whole-phrase recording path (`HUMAN_PHRASE_NORMAL` or `HUMAN_SLOW` with whole-phrase clip).
        if decision.usesWholePhraseClip {
            let resolved = await store.resolveSpanMatches(
                text: text,
                language: baseLang,
                usesWholePhrase: true,
                tokens: [],
                allowNetwork: allowNetwork
            )
            try Task.checkCancellation()
            if let phraseMatch = resolved.phrase,
                let selected = selectPhraseClip(
                    in: phraseMatch,
                    preferAlternateAccent: decision.preferAlternateAccent
                )
            {
                return try await Task.detached(priority: .userInitiated) {
                    try Task.checkCancellation()
                    guard let audioData = try? phraseMatch.reader.readClipAudioVerified(for: selected.clip) else {
                        return nil
                    }
                    return try buildWholePhraseSpeech(
                        text: text,
                        language: baseLang,
                        audioData: audioData,
                        clip: selected.clip,
                        speaker: selected.speaker,
                        decision: decision
                    )
                }.value
            }
            return nil
        }

        // Word-by-word anchor-speaker stitching path (`HUMAN_WORDS_NORMAL` or word-level `HUMAN_SLOW`).
        let spans = PronunciationTextNormalizer.tokenize(text, language: baseLang)
        guard !spans.isEmpty else { return nil }

        let resolved = await store.resolveSpanMatches(
            text: text,
            language: baseLang,
            usesWholePhrase: false,
            tokens: spans,
            allowNetwork: allowNetwork
        )
        try Task.checkCancellation()
        let matchesByIndex = resolved.words
        guard !matchesByIndex.isEmpty else { return nil }

        return try await Task.detached(priority: .userInitiated) {
            let anchor = chooseAnchorSpeaker(matches: Array(matchesByIndex.values))
            let slow = decision.mode == .humanSlow

            var resolvedClips: [ResolvedWordClip] = []
            resolvedClips.reserveCapacity(spans.count)
            var humanCount = 0
            var bridgedCount = 0
            var usedAccent: String?

            for (idx, span) in spans.enumerated() {
                try Task.checkCancellation()
                if let match = matchesByIndex[idx],
                    let picked = pickWordClip(
                        in: match,
                        anchorKey: anchor?.speakerKey,
                        anchorF0: anchor?.f0MedianHz ?? 0,
                        primaryAccent: anchor?.accentCode,
                        preferAlternateAccent: decision.preferAlternateAccent
                    ),
                    let opusData = try? match.reader.readClipAudioVerified(for: picked.clip),
                    let decoded = try? decodeAndTrimClip(opusData, clip: picked.clip),
                    !decoded.isEmpty
                {
                    humanCount += 1
                    if usedAccent == nil && !picked.clip.accentCode.isEmpty {
                        usedAccent = picked.clip.accentCode
                    }
                    resolvedClips.append(
                        ResolvedWordClip(
                            span: span,
                            samples: decoded,
                            isHuman: true,
                            speakerName: picked.speaker.name,
                            accentCode: picked.clip.accentCode
                        )
                    )
                    continue
                }

                // Rare missing word -> bridge seamlessly via Piper Neural TTS / local voice PCM.
                if let bridged = try? await ttsWordBridge(span.token, baseLang),
                    let normalized = try? prepareBridgedWordPCM(bridged),
                    !normalized.isEmpty
                {
                    bridgedCount += 1
                    resolvedClips.append(
                        ResolvedWordClip(
                            span: span,
                            samples: normalized,
                            isHuman: false,
                            speakerName: nil,
                            accentCode: nil
                        )
                    )
                }
            }

            guard humanCount > 0, !resolvedClips.isEmpty else { return nil }
            try Task.checkCancellation()
            let rendered = try stitchClipsDSP(clips: resolvedClips, slow: slow)
            return StitchedHumanSpeech(
                rendered: rendered,
                decision: decision,
                humanWordCount: humanCount,
                bridgedWordCount: bridgedCount,
                anchorSpeakerName: anchor?.speakerName,
                accentCode: usedAccent ?? anchor?.accentCode
            )
        }.value
    }

    // MARK: - Anchor & Accent Selection

    private struct AnchorProfile {
        let speakerKey: String
        let speakerName: String
        let accentCode: String
        let f0MedianHz: Int
    }

    private static func selectPhraseClip(
        in match: PronunciationTermMatch,
        preferAlternateAccent: Bool
    ) -> (clip: VpackClip, speaker: VpackSpeaker)? {
        guard let primary = NativePronunciationStore.preferredPrimaryClip(in: match) else { return nil }
        if preferAlternateAccent,
            let alternate = NativePronunciationStore.preferredAlternateClip(
                in: match, excludingAccent: primary.clip.accentCode)
        {
            return alternate
        }
        return primary
    }

    private static func chooseAnchorSpeaker(matches: [PronunciationTermMatch]) -> AnchorProfile? {
        struct Tally {
            var count = 0
            var anchorHits = 0
            var studioHits = 0
            let key: String
            let name: String
            var accent: String
            var f0: Int
        }
        var tallies: [String: Tally] = [:]
        for match in matches {
            var seenInTerm = Set<String>()
            for clip in match.term.clips {
                let speaker = match.reader.speaker(for: clip)
                let key = "\(speaker.source)|\(speaker.name)"
                guard seenInTerm.insert(key).inserted else { continue }
                var entry =
                    tallies[key]
                    ?? Tally(
                        key: key,
                        name: speaker.name,
                        accent: clip.accentCode,
                        f0: Int(clip.f0MedianHz > 0 ? clip.f0MedianHz : speaker.f0MedianHz)
                    )
                entry.count += 1
                if clip.isAnchor { entry.anchorHits += 1 }
                if clip.isStudio { entry.studioHits += 1 }
                if entry.accent.isEmpty { entry.accent = clip.accentCode }
                if entry.f0 == 0 { entry.f0 = Int(clip.f0MedianHz) }
                tallies[key] = entry
            }
        }
        guard
            let winner = tallies.values.max(by: { lhs, rhs in
                let ls = lhs.count * 100 + lhs.anchorHits * 30 + lhs.studioHits * 10
                let rs = rhs.count * 100 + rhs.anchorHits * 30 + rhs.studioHits * 10
                if ls != rs { return ls < rs }
                return lhs.name > rhs.name
            })
        else {
            return nil
        }
        return AnchorProfile(
            speakerKey: winner.key,
            speakerName: winner.name,
            accentCode: winner.accent,
            f0MedianHz: winner.f0
        )
    }

    private static func pickWordClip(
        in match: PronunciationTermMatch,
        anchorKey: String?,
        anchorF0: Int,
        primaryAccent: String?,
        preferAlternateAccent: Bool
    ) -> (clip: VpackClip, speaker: VpackSpeaker)? {
        guard !match.term.clips.isEmpty else { return nil }
        if preferAlternateAccent, let primaryAccent, !primaryAccent.isEmpty,
            let alt = NativePronunciationStore.preferredAlternateClip(in: match, excludingAccent: primaryAccent)
        {
            return alt
        }
        if let anchorKey {
            if let anchorClip = match.term.clips.first(where: { clip in
                let spk = match.reader.speaker(for: clip)
                return "\(spk.source)|\(spk.name)" == anchorKey
            }) {
                return (anchorClip, match.reader.speaker(for: anchorClip))
            }
        }
        let sorted = match.term.clips.sorted { lhs, rhs in
            let lSpk = match.reader.speaker(for: lhs)
            let rSpk = match.reader.speaker(for: rhs)
            let lAccentBonus =
                (primaryAccent != nil && lhs.accentCode.caseInsensitiveCompare(primaryAccent!) == .orderedSame) ? 40 : 0
            let rAccentBonus =
                (primaryAccent != nil && rhs.accentCode.caseInsensitiveCompare(primaryAccent!) == .orderedSame) ? 40 : 0
            let lF0Penalty = anchorF0 > 0 && lhs.f0MedianHz > 0 ? abs(Int(lhs.f0MedianHz) - anchorF0) / 4 : 0
            let rF0Penalty = anchorF0 > 0 && rhs.f0MedianHz > 0 ? abs(Int(rhs.f0MedianHz) - anchorF0) / 4 : 0
            let lScore = lAccentBonus + (lhs.isAnchor ? 25 : 0) + (lhs.isStudio ? 10 : 0) - lF0Penalty
            let rScore = rAccentBonus + (rhs.isAnchor ? 25 : 0) + (rhs.isStudio ? 10 : 0) - rF0Penalty
            if lScore != rScore { return lScore > rScore }
            return lSpk.name < rSpk.name
        }
        guard let best = sorted.first else { return nil }
        return (best, match.reader.speaker(for: best))
    }

    // MARK: - DSP Primitives (Hann 18 ms Crossfade, -62 dBFS Room Tone, Resampling)

    nonisolated private static func buildWholePhraseSpeech(
        text: String,
        language: String,
        audioData: Data,
        clip: VpackClip,
        speaker: VpackSpeaker,
        decision: PronunciationCycleDecision
    ) throws -> StitchedHumanSpeech? {
        let trimmed = try decodeAndTrimClip(audioData, clip: clip)
        guard !trimmed.isEmpty else { return nil }

        let padFrames = 12 * samplesPerMillisecond  // 12 ms leading/trailing room-tone cushion
        let totalFrames = padFrames + trimmed.count + padFrames
        var output = generateFilteredRoomTone(count: totalFrames, seed: 0x5649_5049_5048_5241)
        mixWithHannCrossfade(clip: trimmed, into: &output, at: padFrames)

        let words = PronunciationTextNormalizer.tokenize(text, language: language)
        let marks: [SpeechMark]
        if words.count == 1, let single = words.first {
            marks = [
                SpeechMark(
                    start: single.startUTF16,
                    length: single.endUTF16 - single.startUTF16,
                    byteSampleOffset: padFrames * 4,
                    source: "human_phrase_vpack",
                    endByteSampleOffset: (padFrames + trimmed.count) * 4
                )
            ]
        } else {
            let window = 240  // 10 ms @ 24 kHz
            var energy: [Float] = []
            energy.reserveCapacity((output.count + window - 1) / window)
            var idx = 0
            while idx < output.count {
                let end = min(output.count, idx + window)
                var sumSq: Float = 0
                for j in idx..<end {
                    let s = output[j]
                    sumSq += s * s
                }
                energy.append(sqrt(sumSq / Float(max(1, end - idx))))
                idx = end
            }
            let regions = SpeechWordTiming.regions(
                energy: energy, window: window, frames: output.count, sampleRate: sampleRate)
            marks = SpeechWordTiming.interpolate(
                text: text,
                language: language,
                marks: [],
                regions: regions,
                frames: output.count,
                bytesPerFrame: 4,
                sampleRate: sampleRate
            )
        }

        let pcm = BufferedPCM(sampleRate: sampleRate, channels: 1, samples: output)
        let rendered = RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"),
            milliseconds: Double(output.count) * 1000.0 / sampleRate,
            sampleRate: sampleRate,
            channels: 1,
            marks: marks,
            pcm: pcm
        )
        return StitchedHumanSpeech(
            rendered: rendered,
            decision: decision,
            humanWordCount: max(1, words.count),
            bridgedWordCount: 0,
            anchorSpeakerName: speaker.name,
            accentCode: clip.accentCode
        )
    }

    nonisolated private static func decodeAndTrimClip(_ opusData: Data, clip: VpackClip) throws -> [Float] {
        let decoded = try OggOpusDecoder.decode(opusData)
        let samples = decoded.samples
        guard !samples.isEmpty else { return [] }

        // Respect VAD bounds when they fit cleanly inside the decoded buffer (protecting compact test fixtures).
        if clip.vadEndMs > clip.vadStartMs {
            let start = max(0, (Int(clip.vadStartMs) - 15) * samplesPerMillisecond)
            let end = min(samples.count, (Int(clip.vadEndMs) + 35) * samplesPerMillisecond)
            let minKept = 20 * samplesPerMillisecond  // 20 ms minimum
            if start < end && end <= samples.count && (end - start) >= minKept {
                return Array(samples[start..<end])
            }
        }
        return samples
    }

    nonisolated private static func stitchClipsDSP(clips: [ResolvedWordClip], slow: Bool) throws -> RenderedSpeech {
        let leadPad = 10 * samplesPerMillisecond  // 10 ms
        let tailPad = 20 * samplesPerMillisecond  // 20 ms

        var totalFrames = leadPad
        var placement: [(clip: ResolvedWordClip, startFrame: Int, pauseAfterFrames: Int)] = []
        placement.reserveCapacity(clips.count)

        for (index, item) in clips.enumerated() {
            let startFrame = totalFrames
            totalFrames += item.samples.count
            let pauseFrames: Int
            if index + 1 < clips.count {
                let pauseMs = slow ? item.span.pauseSlowMs : item.span.pauseNormalMs
                pauseFrames = max(0, pauseMs * samplesPerMillisecond)
            } else {
                pauseFrames = tailPad
            }
            totalFrames += pauseFrames
            guard totalFrames <= maxUtteranceSamples else {
                throw OggOpusDecoderError.durationLimitExceeded(totalFrames)
            }
            placement.append((item, startFrame, pauseFrames))
        }

        var output = generateFilteredRoomTone(count: totalFrames, seed: 0x5649_5049_524F_4F4D)
        var marks: [SpeechMark] = []
        marks.reserveCapacity(placement.count)

        for entry in placement {
            mixWithHannCrossfade(clip: entry.clip.samples, into: &output, at: entry.startFrame)
            let endFrame = entry.startFrame + entry.clip.samples.count
            marks.append(
                SpeechMark(
                    start: entry.clip.span.startUTF16,
                    length: entry.clip.span.endUTF16 - entry.clip.span.startUTF16,
                    byteSampleOffset: entry.startFrame * 4,
                    source: entry.clip.isHuman ? "human_vpack" : "piper_bridge",
                    endByteSampleOffset: endFrame * 4
                )
            )
        }

        let pcm = BufferedPCM(sampleRate: sampleRate, channels: 1, samples: output)
        return RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"),
            milliseconds: Double(output.count) * 1000.0 / sampleRate,
            sampleRate: sampleRate,
            channels: 1,
            marks: marks,
            pcm: pcm
        )
    }

    /// Generates a deterministic low-passed room-tone bed calibrated precisely to `-62 dBFS` RMS.
    nonisolated static func generateFilteredRoomTone(count: Int, seed: UInt64) -> [Float] {
        guard count > 0 else { return [] }
        var state = seed == 0 ? 0x9E37_79B9_7F4A_7C15 : seed
        var buffer = [Float](repeating: 0, count: count)
        let alpha: Float = 0.09  // 1-pole low-pass ~350 Hz @ 24 kHz for natural room air
        var lp: Float = 0
        var sumSq: Double = 0

        for i in 0..<count {
            state ^= state >> 12
            state ^= state << 25
            state ^= state >> 27
            let rand = state &* 2_685_821_657_736_338_717
            let white = (Float(rand >> 40) / Float(1 << 24)) * 2.0 - 1.0
            lp += alpha * (white - lp)
            buffer[i] = lp
            sumSq += Double(lp) * Double(lp)
        }

        let rms = sqrt(sumSq / Double(count))
        let targetRms = pow(10.0, roomToneDbfs / 20.0)  // ~0.000794328
        if rms > 1e-9 {
            let scale = Float(targetRms / rms)
            for i in 0..<count {
                buffer[i] *= scale
            }
        }
        return buffer
    }

    /// Applies an 18 ms Hann crossfade at both edges of `clip` against the existing room-tone floor in `output`.
    nonisolated static func mixWithHannCrossfade(clip: [Float], into output: inout [Float], at startOffset: Int) {
        let count = clip.count
        guard count > 0, startOffset >= 0, startOffset + count <= output.count else { return }
        let fade = min(hannCrossfadeSamples, count / 4)
        for i in 0..<count {
            let dstIdx = startOffset + i
            let sample = clip[i].isFinite ? clip[i] : 0
            if fade > 0 && i < fade {
                let w = 0.5 * (1.0 - cos(Float.pi * Float(i) / Float(fade)))
                output[dstIdx] = sample * w + output[dstIdx] * (1.0 - w)
            } else if fade > 0 && i >= count - fade {
                let tailPos = i - (count - fade)
                let w = 0.5 * (1.0 + cos(Float.pi * Float(tailPos) / Float(fade)))
                output[dstIdx] = sample * w + output[dstIdx] * (1.0 - w)
            } else {
                output[dstIdx] = sample
            }
        }
    }

    /// Resamples Piper / local TTS fallback word audio to 24 kHz mono Float32, trims dead-air margins,
    /// and matches loudness to `-16 dBFS` RMS so bridged rare words blend seamlessly with human clips.
    nonisolated static func prepareBridgedWordPCM(_ input: BufferedPCM) throws -> [Float] {
        guard input.sampleRate > 0, !input.samples.isEmpty else { return [] }
        let mono: [Float]
        let channels = max(1, Int(input.channels))
        if channels == 1 {
            mono = input.samples
        } else {
            let frames = input.samples.count / channels
            var down = [Float](repeating: 0, count: frames)
            for f in 0..<frames {
                var sum: Float = 0
                for c in 0..<channels {
                    sum += input.samples[f * channels + c]
                }
                down[f] = sum / Float(channels)
            }
            mono = down
        }

        let resampled = resampleTo24k(samples: mono, sourceRate: input.sampleRate)
        guard !resampled.isEmpty else { return [] }

        // Trim excessive leading/trailing silence while retaining natural 15 ms pre-roll / 25 ms tail.
        let threshold: Float = 0.004
        var firstActive = 0
        while firstActive < resampled.count && abs(resampled[firstActive]) < threshold {
            firstActive += 1
        }
        var lastActive = resampled.count - 1
        while lastActive > firstActive && abs(resampled[lastActive]) < threshold {
            lastActive -= 1
        }
        let trimmed: [Float]
        if firstActive < lastActive {
            let start = max(0, firstActive - 15 * samplesPerMillisecond)
            let end = min(resampled.count, lastActive + 25 * samplesPerMillisecond)
            trimmed = Array(resampled[start..<end])
        } else {
            trimmed = resampled
        }

        // Loudness-match bridged TTS word to -16 dBFS active RMS (with 0.90 soft ceiling).
        var sumSq: Double = 0
        var activeCount = 0
        for s in trimmed where abs(s) >= threshold {
            sumSq += Double(s) * Double(s)
            activeCount += 1
        }
        guard activeCount > 0 else { return trimmed }
        let rms = sqrt(sumSq / Double(activeCount))
        let targetRms = pow(10.0, targetBridgeRmsDbfs / 20.0)
        let rawGain = rms > 1e-6 ? Float(targetRms / rms) : 1.0
        let gain = min(max(rawGain, 0.25), 3.0)
        var out = [Float](repeating: 0, count: trimmed.count)
        for i in trimmed.indices {
            let v = trimmed[i] * gain
            out[i] = max(-0.90, min(0.90, v.isFinite ? v : 0))
        }
        return out
    }

    nonisolated static func resampleTo24k(samples: [Float], sourceRate: Double) -> [Float] {
        guard !samples.isEmpty, sourceRate > 0 else { return [] }
        if abs(sourceRate - sampleRate) < 1.0 {
            return samples
        }
        if let srcFormat = AVAudioFormat(standardFormatWithSampleRate: sourceRate, channels: 1),
            let dstFormat = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1),
            let srcBuffer = AVAudioPCMBuffer(pcmFormat: srcFormat, frameCapacity: AVAudioFrameCount(samples.count)),
            let dstCapacity = AVAudioFrameCount(
                exactly: max(1, Int(ceil(Double(samples.count) * sampleRate / sourceRate)) + 128)),
            let dstBuffer = AVAudioPCMBuffer(pcmFormat: dstFormat, frameCapacity: dstCapacity),
            let converter = AVAudioConverter(from: srcFormat, to: dstFormat),
            let srcChannel = srcBuffer.floatChannelData?[0]
        {
            srcBuffer.frameLength = AVAudioFrameCount(samples.count)
            samples.withUnsafeBufferPointer { raw in
                if let base = raw.baseAddress {
                    srcChannel.update(from: base, count: samples.count)
                }
            }
            let input = ConverterInput(srcBuffer)
            var convertError: NSError?
            let status = converter.convert(to: dstBuffer, error: &convertError) { _, outStatus in
                input.next(outStatus)
            }
            if convertError == nil, status != .error, dstBuffer.frameLength > 0,
                let dstChannel = dstBuffer.floatChannelData?[0]
            {
                let count = Int(dstBuffer.frameLength)
                var out = [Float](repeating: 0, count: count)
                out.withUnsafeMutableBufferPointer { dst in
                    if let base = dst.baseAddress {
                        base.update(from: dstChannel, count: count)
                    }
                }
                return out
            }
        }
        // Deterministic linear interpolation fallback.
        let ratio = sourceRate / sampleRate
        let outCount = max(1, Int(Double(samples.count) / ratio))
        var out = [Float](repeating: 0, count: outCount)
        for i in 0..<outCount {
            let pos = Double(i) * ratio
            let lo = min(samples.count - 1, Int(pos))
            let hi = min(samples.count - 1, lo + 1)
            let frac = Float(pos - Double(lo))
            out[i] = samples[lo] * (1.0 - frac) + samples[hi] * frac
        }
        return out
    }
}
