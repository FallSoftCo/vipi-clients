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
/// `PronunciationTokenizer`, seamless Piper/TTS bridging for rare missing words, compound/elision
/// sequential fallback (`l'eau`, `d'accord`, `rendez-vous`), strict zero-word-deletion semantics,
/// and sample-exact `SpeechMark` offsets (`±0 ms` karaoke accuracy).
enum HumanSpeechStitcher: Sendable {
    static let sampleRate: Double = 24_000
    static let samplesPerMillisecond: Int = 24
    static let hannCrossfadeMs: Int = 18
    static let hannCrossfadeSamples: Int = 432  // 18 ms @ 24 kHz
    static let deepPrePadMs: Int = 25
    static let deepPostPadMs: Int = 45
    static let wholePhrasePrePadMs: Int = 25
    static let wholePhrasePostPadMs: Int = 65
    static let minEdgeFadeMs: Int = 5
    static let minEdgeFadeSamples: Int = 120  // 5 ms @ 24 kHz
    static let wholePhraseMaxEdgeFadeMs: Int = 5
    static let wholePhraseMaxEdgeFadeSamples: Int = 120  // 5 ms @ 24 kHz
    static let roomToneDbfs: Double = -62.0
    static let targetBridgeRmsDbfs: Double = -18.5
    static let maxUtteranceSamples: Int = 24_000 * 120  // 120 s safety ceiling

    typealias TTSWordBridge = @Sendable (String, String) async throws -> BufferedPCM?

    struct TrimmedClip: Sendable {
        let samples: [Float]
        let leadingPadSamples: Int
        let trailingPadSamples: Int
        let vadStartSample: Int
        let vadEndSample: Int
        let hasVadBounds: Bool
    }

    private struct ResolvedWordClip: Sendable {
        let span: PronunciationWordSpan
        let clip: TrimmedClip
        let isHuman: Bool
        let speakerName: String?
        let accentCode: String?
    }

    /// Synthesizes one utterance span in a human-first playback mode (`.humanPhraseNormal`,
    /// `.humanWordsNormal`, or `.humanSlow`) completely off `@MainActor`, returning `nil` if any
    /// word cannot be rendered or coverage falls below policy so callers cleanly fall back to
    /// full-utterance neural TTS with zero dropped words.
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
                let worker = Task.detached(priority: .userInitiated) {
                    try Task.checkCancellation()
                    guard let audioData = try? phraseMatch.reader.readClipAudioVerified(for: selected.clip) else {
                        return Optional<StitchedHumanSpeech>.none
                    }
                    return try buildWholePhraseSpeech(
                        text: text,
                        language: baseLang,
                        audioData: audioData,
                        clip: selected.clip,
                        speaker: selected.speaker,
                        decision: decision
                    )
                }
                return try await withTaskCancellationHandler {
                    try await worker.value
                } onCancel: {
                    worker.cancel()
                }
            }
            return nil
        }

        // Word-by-word anchor-speaker stitching path (`HUMAN_WORDS_NORMAL` or word-level `HUMAN_SLOW`).
        let spans = PronunciationTokenizer.tokenize(text, language: baseLang)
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
        let compoundsByIndex = resolved.compoundWords
        guard !matchesByIndex.isEmpty || !compoundsByIndex.isEmpty else { return nil }

        let worker = Task.detached(priority: .userInitiated) { () -> StitchedHumanSpeech? in
            var anchorPool = Array(matchesByIndex.values)
            for parts in compoundsByIndex.values {
                for entry in parts {
                    if let match = entry.match { anchorPool.append(match) }
                }
            }
            let anchor = chooseAnchorSpeaker(matches: anchorPool)
            let slow = decision.mode == .humanSlow

            var resolvedClips: [ResolvedWordClip] = []
            resolvedClips.reserveCapacity(spans.count)
            var humanCount = 0
            var bridgedCount = 0
            var usedAccent: String?

            for (idx, span) in spans.enumerated() {
                try Task.checkCancellation()
                if let match = matchesByIndex[idx],
                    let decoded = decodePreferredHumanWord(
                        in: match, anchor: anchor, preferAlternateAccent: decision.preferAlternateAccent)
                {
                    humanCount += 1
                    if usedAccent == nil && !decoded.accentCode.isEmpty { usedAccent = decoded.accentCode }
                    resolvedClips.append(
                        ResolvedWordClip(
                            span: span,
                            clip: decoded.clip,
                            isHuman: true,
                            speakerName: decoded.speakerName,
                            accentCode: decoded.accentCode
                        )
                    )
                    continue
                }

                // Compound / apostrophe elision sequential fallback (only after exact miss; ZERO dropped parts!).
                if let compoundParts = compoundsByIndex[idx], !compoundParts.isEmpty {
                    var partBuffers: [TrimmedClip] = []
                    partBuffers.reserveCapacity(compoundParts.count)
                    var allHuman = true
                    var firstSpeaker: String?
                    var firstAccent: String?
                    var compoundFailed = false

                    for partEntry in compoundParts {
                        try Task.checkCancellation()
                        if let match = partEntry.match,
                            let decoded = decodePreferredHumanWord(
                                in: match, anchor: anchor, preferAlternateAccent: decision.preferAlternateAccent)
                        {
                            partBuffers.append(decoded.clip)
                            if firstSpeaker == nil { firstSpeaker = decoded.speakerName }
                            if firstAccent == nil && !decoded.accentCode.isEmpty { firstAccent = decoded.accentCode }
                            if usedAccent == nil && !decoded.accentCode.isEmpty { usedAccent = decoded.accentCode }
                        } else {
                            let bridged: BufferedPCM?
                            do {
                                bridged = try await ttsWordBridge(partEntry.part, baseLang)
                            } catch is CancellationError {
                                throw CancellationError()
                            } catch {
                                bridged = nil
                            }
                            try Task.checkCancellation()
                            if let bridged,
                                let normalized = try? prepareBridgedWordTrimmed(bridged),
                                !normalized.samples.isEmpty
                            {
                                allHuman = false
                                partBuffers.append(normalized)
                            } else {
                                compoundFailed = true
                                break
                            }
                        }
                    }

                    guard !compoundFailed, partBuffers.count == compoundParts.count,
                        let joined = joinCompoundPartClips(partBuffers, isHyphenated: span.canonicalKey.contains("-")),
                        !joined.samples.isEmpty
                    else {
                        return nil
                    }
                    if allHuman { humanCount += 1 } else { bridgedCount += 1 }
                    resolvedClips.append(
                        ResolvedWordClip(
                            span: span,
                            clip: joined,
                            isHuman: allHuman,
                            speakerName: allHuman ? firstSpeaker : nil,
                            accentCode: allHuman ? firstAccent : nil
                        )
                    )
                    continue
                }

                // Rare missing word -> bridge seamlessly via Piper Neural TTS / local voice PCM.
                // NEVER silently drop a word: if bridging fails or returns empty PCM, abort stitching cleanly!
                let bridged: BufferedPCM?
                do {
                    bridged = try await ttsWordBridge(span.token, baseLang)
                } catch is CancellationError {
                    throw CancellationError()
                } catch {
                    bridged = nil
                }
                try Task.checkCancellation()
                guard let bridged,
                    let normalized = try? prepareBridgedWordTrimmed(bridged),
                    !normalized.samples.isEmpty
                else {
                    return nil
                }
                bridgedCount += 1
                resolvedClips.append(
                    ResolvedWordClip(
                        span: span,
                        clip: normalized,
                        isHuman: false,
                        speakerName: nil,
                        accentCode: nil
                    )
                )
            }

            // Enforce exact word count (0 silent drops) and VipiCore 100% / 65% human coverage policy.
            guard resolvedClips.count == spans.count else { return nil }
            let coverageCaps = PronunciationCapabilities(
                totalWordCount: spans.count,
                matchedHumanWordCount: humanCount
            )
            guard PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(for: coverageCaps) else {
                return nil
            }
            try Task.checkCancellation()
            guard let rendered = stitchClipsDSP(clips: resolvedClips, slow: slow) else {
                return nil
            }
            return StitchedHumanSpeech(
                rendered: rendered,
                decision: decision,
                humanWordCount: humanCount,
                bridgedWordCount: bridgedCount,
                anchorSpeakerName: anchor?.speakerName,
                accentCode: usedAccent ?? anchor?.accentCode
            )
        }
        return try await withTaskCancellationHandler {
            try await worker.value
        } onCancel: {
            worker.cancel()
        }
    }

    // MARK: - Anchor & Accent Selection

    private struct AnchorProfile {
        let speakerKey: String
        let speakerName: String
        let accentCode: String
        let f0MedianHz: Int
    }

    nonisolated private static func decodePreferredHumanWord(
        in match: PronunciationTermMatch,
        anchor: AnchorProfile?,
        preferAlternateAccent: Bool
    ) -> (clip: TrimmedClip, speakerName: String, accentCode: String)? {
        guard
            let picked = pickWordClip(
                in: match,
                anchorKey: anchor?.speakerKey,
                anchorF0: anchor?.f0MedianHz ?? 0,
                primaryAccent: anchor?.accentCode,
                preferAlternateAccent: preferAlternateAccent
            ),
            let opusData = try? match.reader.readClipAudioVerified(for: picked.clip),
            let decoded = try? decodeAndTrimClip(
                opusData, clip: picked.clip, prePadMs: deepPrePadMs, postPadMs: deepPostPadMs),
            !decoded.samples.isEmpty
        else {
            return nil
        }
        return (decoded, picked.speaker.name, picked.clip.accentCode)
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

    // MARK: - Whole-Phrase & Multi-Word Stitching

    nonisolated private static func buildWholePhraseSpeech(
        text: String,
        language: String,
        audioData: Data,
        clip: VpackClip,
        speaker: VpackSpeaker,
        decision: PronunciationCycleDecision
    ) throws -> StitchedHumanSpeech? {
        let trimmed = try decodeAndTrimClip(
            audioData, clip: clip, prePadMs: wholePhrasePrePadMs, postPadMs: wholePhrasePostPadMs)
        guard !trimmed.samples.isEmpty else { return nil }

        let padFrames = 12 * samplesPerMillisecond  // 12 ms leading/trailing room-tone cushion
        let totalFrames = padFrames + trimmed.samples.count + padFrames
        var output = generateFilteredRoomTone(count: totalFrames, seed: 0x5649_5049_5048_5241)
        let fadeIn = boundedWholePhraseFadeSamples(
            availablePadSamples: trimmed.leadingPadSamples,
            hasVadBounds: trimmed.hasVadBounds,
            clipCount: trimmed.samples.count
        )
        let fadeOut = boundedWholePhraseFadeSamples(
            availablePadSamples: trimmed.trailingPadSamples,
            hasVadBounds: trimmed.hasVadBounds,
            clipCount: trimmed.samples.count
        )
        mixWithHannCrossfade(
            clip: trimmed.samples, into: &output, at: padFrames, fadeInSamples: fadeIn, fadeOutSamples: fadeOut)

        let words = PronunciationTokenizer.tokenize(text, language: language)
        let marks: [SpeechMark]
        if words.count == 1, let single = words.first {
            let markStart = padFrames + trimmed.vadStartSample
            let markEnd = max(markStart + 1, padFrames + trimmed.vadEndSample)
            marks = [
                SpeechMark(
                    start: single.startUTF16,
                    length: single.endUTF16 - single.startUTF16,
                    byteSampleOffset: markStart * 4,
                    source: "human_phrase_vpack",
                    endByteSampleOffset: markEnd * 4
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

    nonisolated private static func decodeAndTrimClip(
        _ opusData: Data,
        clip: VpackClip,
        prePadMs: Int,
        postPadMs: Int
    ) throws -> TrimmedClip {
        let decoded = try OggOpusDecoder.decode(opusData)
        return trimDecodedSamples(
            decoded.samples,
            vadStartMs: Int(clip.vadStartMs),
            vadEndMs: Int(clip.vadEndMs),
            prePadMs: prePadMs,
            postPadMs: postPadMs
        )
    }

    nonisolated private static func stitchClipsDSP(clips: [ResolvedWordClip], slow: Bool) -> RenderedSpeech? {
        let leadPad = 10 * samplesPerMillisecond  // 10 ms
        let tailPad = 20 * samplesPerMillisecond  // 20 ms

        var totalFrames = leadPad
        var placement: [(clip: ResolvedWordClip, startFrame: Int, pauseAfterFrames: Int)] = []
        placement.reserveCapacity(clips.count)

        for (index, item) in clips.enumerated() {
            let startFrame = totalFrames
            totalFrames += item.clip.samples.count
            let pauseFrames: Int
            if index + 1 < clips.count {
                let pauseMs = slow ? item.span.pauseSlowMs : item.span.pauseNormalMs
                pauseFrames = max(0, pauseMs * samplesPerMillisecond)
            } else {
                pauseFrames = tailPad
            }
            totalFrames += pauseFrames
            guard totalFrames <= maxUtteranceSamples else {
                return nil
            }
            placement.append((item, startFrame, pauseFrames))
        }

        var output = generateFilteredRoomTone(count: totalFrames, seed: 0x5649_5049_524F_4F4D)
        var marks: [SpeechMark] = []
        marks.reserveCapacity(placement.count)

        for entry in placement {
            let fadeIn = boundedDeepFadeSamples(availablePadSamples: entry.clip.clip.leadingPadSamples)
            let fadeOut = boundedDeepFadeSamples(availablePadSamples: entry.clip.clip.trailingPadSamples)
            mixWithHannCrossfade(
                clip: entry.clip.clip.samples,
                into: &output,
                at: entry.startFrame,
                fadeInSamples: fadeIn,
                fadeOutSamples: fadeOut
            )
            let endFrame = entry.startFrame + entry.clip.clip.samples.count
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
}
