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
    let studioWordCount: Int

    init(
        rendered: RenderedSpeech,
        decision: PronunciationCycleDecision,
        humanWordCount: Int,
        bridgedWordCount: Int,
        anchorSpeakerName: String?,
        accentCode: String?,
        studioWordCount: Int = 0
    ) {
        self.rendered = rendered
        self.decision = decision
        self.humanWordCount = humanWordCount
        self.bridgedWordCount = bridgedWordCount
        self.anchorSpeakerName = anchorSpeakerName
        self.accentCode = accentCode
        self.studioWordCount = studioWordCount
    }
}

/// Ownership: Anchor-speaker DSP word & conversational sub-phrase stitching engine producing
/// 24 kHz mono Float32 PCM with 18 ms Hann crossfades into a -62 dBFS filtered room-tone floor,
/// exact punctuation pauses from `PronunciationTokenizer`, seamless Piper/TTS bridging for rare
/// missing words, compound/elision sequential fallback (`l'eau`, `d'accord`, `rendez-vous`), strict
/// zero-word-deletion semantics, and sample-exact `SpeechMark` offsets.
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

    struct ResolvedWordClip: Sendable {
        let spans: [PronunciationWordSpan]
        let clip: TrimmedClip
        let isHuman: Bool
        let isStudio: Bool
        let speakerName: String?
        let accentCode: String?
    }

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
        let preferStudio = decision.mode == .studioVoiceNormal || decision.mode == .studioVoiceSlow

        if decision.usesWholePhraseClip {
            return try await renderWholePhraseSpan(
                text: text, baseLang: baseLang, decision: decision, store: store, allowNetwork: allowNetwork)
        }
        if preferStudio && StudioPhrasesStore.isEligiblePhrase(text, language: baseLang) {
            if let studioWhole = try await renderWholePhraseSpan(
                text: text,
                baseLang: baseLang,
                decision: decision,
                store: store,
                allowNetwork: allowNetwork,
                requireStudioClip: true
            ) {
                return studioWhole
            }
        }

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
        let subPhraseSegments = resolved.studioSubPhraseSegments
        let subPhraseMatches = resolved.studioSubPhraseMatches
        guard !matchesByIndex.isEmpty || !compoundsByIndex.isEmpty || !subPhraseMatches.isEmpty else {
            return nil
        }

        let worker = Task.detached(priority: .userInitiated) { () -> StitchedHumanSpeech? in
            try await stitchResolvedSpanWorker(
                spans: spans,
                baseLang: baseLang,
                decision: decision,
                preferStudio: preferStudio,
                resolved: resolved,
                ttsWordBridge: ttsWordBridge
            )
        }
        return try await withTaskCancellationHandler {
            try await worker.value
        } onCancel: {
            worker.cancel()
        }
    }

    nonisolated private static func stitchResolvedSpanWorker(
        spans: [PronunciationWordSpan],
        baseLang: String,
        decision: PronunciationCycleDecision,
        preferStudio: Bool,
        resolved: SpanMatchResolution,
        ttsWordBridge: @escaping TTSWordBridge
    ) async throws -> StitchedHumanSpeech? {
        let matchesByIndex = resolved.words
        let compoundsByIndex = resolved.compoundWords
        let subPhraseMatches = resolved.studioSubPhraseMatches
        let anchorPool = buildAnchorPool(
            spans: spans, matchesByIndex: matchesByIndex, compoundsByIndex: compoundsByIndex,
            subPhraseMatches: preferStudio ? subPhraseMatches : [:]
        )
        let anchor = chooseAnchorSpeaker(matches: anchorPool, studioOnly: preferStudio)
        let slow = decision.mode == .humanSlow || decision.mode == .studioVoiceSlow
        var resolvedClips: [ResolvedWordClip] = []
        resolvedClips.reserveCapacity(spans.count)
        var (humanCount, studioCount, bridgedCount) = (0, 0, 0)
        var usedAccent: String?

        func appendSingleWord(at idx: Int) async throws -> Bool {
            guard
                let wordClip = try await resolveSingleStitchedWordClip(
                    span: spans[idx],
                    directMatch: matchesByIndex[idx],
                    compoundParts: compoundsByIndex[idx],
                    baseLang: baseLang,
                    anchor: anchor,
                    preferAlternateAccent: decision.preferAlternateAccent,
                    preferStudio: preferStudio,
                    ttsWordBridge: ttsWordBridge
                )
            else {
                return false
            }
            if wordClip.isStudio {
                studioCount += 1
            } else if wordClip.isHuman {
                humanCount += 1
            } else {
                bridgedCount += 1
            }
            if usedAccent == nil, let acc = wordClip.accentCode, !acc.isEmpty {
                usedAccent = acc
            }
            resolvedClips.append(wordClip)
            return true
        }

        let activeSegments: [PhraseStitchSegment] =
            (preferStudio && !resolved.studioSubPhraseSegments.isEmpty)
            ? resolved.studioSubPhraseSegments
            : spans.indices.map { .singleWord(spanIndex: $0) }

        for segment in activeSegments {
            try Task.checkCancellation()
            switch segment {
            case .phrase(let startIdx, let endExclusive, let key):
                if let phraseMatch = subPhraseMatches[key],
                    let decodedPhrase = decodeStudioSubPhraseClip(
                        in: phraseMatch,
                        expectedKey: key,
                        preferAlternateAccent: decision.preferAlternateAccent
                    )
                {
                    studioCount += (endExclusive - startIdx)
                    if usedAccent == nil && !decodedPhrase.accentCode.isEmpty {
                        usedAccent = decodedPhrase.accentCode
                    }
                    resolvedClips.append(
                        ResolvedWordClip(
                            spans: Array(spans[startIdx..<endExclusive]),
                            clip: decodedPhrase.clip,
                            isHuman: false,
                            isStudio: true,
                            speakerName: decodedPhrase.speakerName,
                            accentCode: decodedPhrase.accentCode
                        )
                    )
                } else {
                    for idx in startIdx..<endExclusive {
                        guard try await appendSingleWord(at: idx) else { return nil }
                    }
                }
            case .singleWord(let idx):
                guard try await appendSingleWord(at: idx) else { return nil }
            }
        }

        let emittedSpanCount = resolvedClips.reduce(0) { $0 + $1.spans.count }
        let recordedCount = humanCount + studioCount
        guard emittedSpanCount == spans.count, recordedCount > 0 else { return nil }
        let coverageCaps = PronunciationCapabilities(
            totalWordCount: spans.count,
            matchedHumanWordCount: humanCount,
            matchedStudioWordCount: studioCount,
            matchedMixedWordCount: recordedCount
        )
        guard PronunciationPlaybackCyclePolicy.meetsMixedWordCoverageThreshold(for: coverageCaps) else {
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
            accentCode: usedAccent ?? anchor?.accentCode,
            studioWordCount: studioCount
        )
    }

    nonisolated private static func resolveSingleStitchedWordClip(
        span: PronunciationWordSpan,
        directMatch: PronunciationTermMatch?,
        compoundParts: [(part: String, match: PronunciationTermMatch?)]?,
        baseLang: String,
        anchor: AnchorProfile?,
        preferAlternateAccent: Bool,
        preferStudio: Bool,
        ttsWordBridge: @escaping TTSWordBridge
    ) async throws -> ResolvedWordClip? {
        try Task.checkCancellation()
        if let match = directMatch,
            let decoded = decodePreferredHumanWord(
                in: match,
                token: span.token,
                anchor: anchor,
                preferAlternateAccent: preferAlternateAccent,
                preferStudio: preferStudio
            )
        {
            return ResolvedWordClip(
                spans: [span],
                clip: decoded.clip,
                isHuman: !decoded.isStudioVoice,
                isStudio: decoded.isStudioVoice,
                speakerName: decoded.speakerName,
                accentCode: decoded.accentCode
            )
        }
        if let compoundParts,
            let joinedCompound = try decodeCompoundWordClip(
                span: span,
                compoundParts: compoundParts,
                anchor: anchor,
                preferAlternateAccent: preferAlternateAccent,
                preferStudio: preferStudio
            )
        {
            return joinedCompound
        }
        return try await bridgeFallbackWord(
            span: span,
            baseLang: baseLang,
            ttsWordBridge: ttsWordBridge
        )
    }

    nonisolated private static func renderWholePhraseSpan(
        text: String,
        baseLang: String,
        decision: PronunciationCycleDecision,
        store: NativePronunciationStore,
        allowNetwork: Bool,
        requireStudioClip: Bool = false
    ) async throws -> StitchedHumanSpeech? {
        let resolved = await store.resolveSpanMatches(
            text: text,
            language: baseLang,
            usesWholePhrase: true,
            tokens: [],
            allowNetwork: allowNetwork
        )
        try Task.checkCancellation()
        let preferStudio = decision.mode == .studioVoiceNormal || decision.mode == .studioVoiceSlow
        guard let phraseMatch = resolved.phrase,
            let selected = selectPhraseClip(
                in: phraseMatch,
                token: text,
                preferAlternateAccent: decision.preferAlternateAccent,
                preferStudio: preferStudio,
                requireStudioOnly: requireStudioClip
            )
        else { return nil }
        let worker = Task.detached(priority: .userInitiated) {
            try Task.checkCancellation()
            guard let audioData = try? selected.reader.readClipAudioVerified(for: selected.clip) else {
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

    nonisolated static func decodePreferredHumanWord(
        in match: PronunciationTermMatch,
        token: String,
        anchor: AnchorProfile?,
        preferAlternateAccent: Bool,
        preferStudio: Bool
    ) -> (clip: TrimmedClip, speakerName: String, accentCode: String, isStudioVoice: Bool)? {
        guard
            let picked = pickWordClip(
                in: match,
                token: token,
                anchorKey: anchor?.speakerKey,
                anchorF0: anchor?.f0MedianHz ?? 0,
                primaryAccent: anchor?.accentCode,
                preferAlternateAccent: preferAlternateAccent,
                preferStudio: preferStudio
            ),
            let opusData = try? picked.reader.readClipAudioVerified(for: picked.clip),
            let decoded = try? decodeAndTrimClip(
                opusData, clip: picked.clip, token: token, prePadMs: deepPrePadMs, postPadMs: deepPostPadMs),
            !decoded.samples.isEmpty
        else {
            return nil
        }
        return (decoded, picked.speaker.name, picked.clip.accentCode, picked.isStudioVoice)
    }

    nonisolated private static func decodeStudioSubPhraseClip(
        in match: PronunciationTermMatch,
        expectedKey: String,
        preferAlternateAccent: Bool
    ) -> (clip: TrimmedClip, speakerName: String, accentCode: String)? {
        guard
            let picked = selectPhraseClip(
                in: match,
                token: expectedKey,
                preferAlternateAccent: preferAlternateAccent,
                preferStudio: true,
                requireStudioOnly: true
            ),
            let opusData = try? picked.reader.readClipAudioVerified(for: picked.clip),
            let decoded = try? decodeAndTrimClip(
                opusData,
                clip: picked.clip,
                token: expectedKey,
                prePadMs: wholePhrasePrePadMs,
                postPadMs: wholePhrasePostPadMs
            ),
            !decoded.samples.isEmpty
        else {
            return nil
        }
        return (decoded, picked.speaker.name, picked.clip.accentCode)
    }

    private static func selectPhraseClip(
        in match: PronunciationTermMatch,
        token: String,
        preferAlternateAccent: Bool,
        preferStudio: Bool,
        requireStudioOnly: Bool = false
    ) -> PronunciationClipRef? {
        let primaryCandidate =
            NativePronunciationStore.preferredPrimaryClip(
                in: match, token: token, studioOnly: preferStudio)
            ?? (requireStudioOnly ? nil : NativePronunciationStore.preferredPrimaryClip(in: match, token: token))
        guard let primary = primaryCandidate else { return nil }
        if preferAlternateAccent {
            if preferStudio,
                let altStudio = NativePronunciationStore.preferredAlternateStudioClip(
                    in: match, excluding: primary, token: token)
            {
                return altStudio
            }
            if let alternate = NativePronunciationStore.preferredAlternateClip(
                in: match,
                excludingAccent: primary.clip.accentCode,
                token: token,
                studioOnly: preferStudio)
            {
                return alternate
            }
        }
        return primary
    }

    nonisolated private static func buildWholePhraseSpeech(
        text: String,
        language: String,
        audioData: Data,
        clip: VpackClip,
        speaker: VpackSpeaker,
        decision: PronunciationCycleDecision
    ) throws -> StitchedHumanSpeech? {
        guard
            let trimmed = try decodeAndTrimClip(
                audioData, clip: clip, token: text, prePadMs: wholePhrasePrePadMs, postPadMs: wholePhrasePostPadMs),
            !trimmed.samples.isEmpty
        else { return nil }

        let padFrames = 12 * samplesPerMillisecond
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
                    source: speaker.license == .studioVoice ? "studio_phrase_vpack" : "human_phrase_vpack",
                    endByteSampleOffset: markEnd * 4
                )
            ]
        } else {
            let window = 240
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
        let isStudio = speaker.license == .studioVoice
        let count = max(1, words.count)
        return StitchedHumanSpeech(
            rendered: rendered,
            decision: decision,
            humanWordCount: isStudio ? 0 : count,
            bridgedWordCount: 0,
            anchorSpeakerName: speaker.name,
            accentCode: clip.accentCode,
            studioWordCount: isStudio ? count : 0
        )
    }

    nonisolated private static func decodeAndTrimClip(
        _ opusData: Data,
        clip: VpackClip,
        token: String,
        prePadMs: Int,
        postPadMs: Int
    ) throws -> TrimmedClip? {
        guard
            isClipSpeechDurationPlausible(
                token: token,
                vadStartMs: Int(clip.vadStartMs),
                vadEndMs: Int(clip.vadEndMs)
            )
        else {
            return nil
        }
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
        let leadPad = 10 * samplesPerMillisecond
        let tailPad = 20 * samplesPerMillisecond

        var totalFrames = leadPad
        var placement: [(clip: ResolvedWordClip, startFrame: Int, pauseAfterFrames: Int)] = []
        placement.reserveCapacity(clips.count)

        for (index, item) in clips.enumerated() {
            let startFrame = totalFrames
            totalFrames += item.clip.samples.count
            let pauseFrames: Int
            if index + 1 < clips.count, let lastSpan = item.spans.last {
                let pauseMs = slow ? lastSpan.pauseSlowMs : lastSpan.pauseNormalMs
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
        marks.reserveCapacity(placement.reduce(0) { $0 + $1.clip.spans.count })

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
            let sourceTag =
                entry.clip.isHuman
                ? "human_vpack"
                : (entry.clip.isStudio ? "studio_vpack" : "piper_bridge")
            if entry.clip.spans.count > 1 {
                let vadStart = entry.startFrame + entry.clip.clip.vadStartSample
                let vadEnd = max(vadStart + 1, entry.startFrame + entry.clip.clip.vadEndSample)
                let activeFrames = Double(max(1, vadEnd - vadStart))
                let weights = entry.clip.spans.map { max(1, $0.token.count) + 1 }
                let totalWeight = Double(weights.reduce(0, +))
                var cumulative = 0.0
                for (wIdx, span) in entry.clip.spans.enumerated() {
                    let sFrame = vadStart + Int(((cumulative / totalWeight) * activeFrames).rounded())
                    cumulative += Double(weights[wIdx])
                    let eFrame = min(
                        vadEnd,
                        max(sFrame + 1, vadStart + Int(((cumulative / totalWeight) * activeFrames).rounded()))
                    )
                    marks.append(
                        SpeechMark(
                            start: span.startUTF16,
                            length: span.endUTF16 - span.startUTF16,
                            byteSampleOffset: sFrame * 4,
                            source: sourceTag,
                            endByteSampleOffset: eFrame * 4
                        )
                    )
                }
            } else if let span = entry.clip.spans.first {
                marks.append(
                    SpeechMark(
                        start: span.startUTF16,
                        length: span.endUTF16 - span.startUTF16,
                        byteSampleOffset: entry.startFrame * 4,
                        source: sourceTag,
                        endByteSampleOffset: endFrame * 4
                    )
                )
            }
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
