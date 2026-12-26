import AVFoundation
import Foundation
import VipiCore

/// Pure off-Main DSP primitives for `HumanSpeechStitcher`: filtered `-62 dBFS` room tone,
/// asymmetric pad-bounded Hann crossfade mixing, VAD trimming, compound part joining,
/// bridged TTS word loudness matching (`-18.5 dBFS` RMS matching Broadcast DSP v3 `-16.0 LUFS`),
/// and 24 kHz mono resampling.
extension HumanSpeechStitcher {
    /// Rejects truncated or VAD-corrupt `.vpack` clips whose active speech duration
    /// (`vadEndMs - vadStartMs`) is implausibly short for the token's base letter count
    /// (e.g. Arabic `'الجديدة'` with 130 ms speech or `'الأزمة'` with 20 ms speech).
    /// Missing VAD bounds (`vadEndMs <= vadStartMs`) remain allowed for unannotated packs.
    nonisolated static func isClipSpeechDurationPlausible(
        token: String,
        vadStartMs: Int,
        vadEndMs: Int
    ) -> Bool {
        if vadEndMs <= vadStartMs { return true }
        var baseLetterCount = 0
        for scalar in token.unicodeScalars {
            switch scalar.properties.generalCategory {
            case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter:
                if scalar.value != 0x0640 {
                    baseLetterCount += 1
                }
            default:
                break
            }
        }
        let minMs: Int
        if baseLetterCount >= 4 {
            minMs = min(220, baseLetterCount * 35)
        } else if baseLetterCount >= 1 {
            minMs = 60
        } else {
            return true
        }
        return (vadEndMs - vadStartMs) >= minMs
    }

    nonisolated static func trimDecodedSamples(
        _ samples: [Float],
        vadStartMs: Int,
        vadEndMs: Int,
        prePadMs: Int,
        postPadMs: Int
    ) -> TrimmedClip {
        guard !samples.isEmpty else {
            return TrimmedClip(
                samples: [],
                leadingPadSamples: 0,
                trailingPadSamples: 0,
                vadStartSample: 0,
                vadEndSample: 0,
                hasVadBounds: false
            )
        }
        if vadEndMs > vadStartMs {
            let vadStartFrame = max(0, min(samples.count, vadStartMs * samplesPerMillisecond))
            let vadEndFrame = max(vadStartFrame, min(samples.count, vadEndMs * samplesPerMillisecond))
            let start = max(0, vadStartFrame - max(0, prePadMs) * samplesPerMillisecond)
            let end = min(samples.count, vadEndFrame + max(0, postPadMs) * samplesPerMillisecond)
            let minKept = 20 * samplesPerMillisecond
            if start < end && (end - start) >= minKept {
                let sliced = Array(samples[start..<end])
                let rebasedStart = vadStartFrame - start
                let rebasedEnd = vadEndFrame - start
                return TrimmedClip(
                    samples: sliced,
                    leadingPadSamples: rebasedStart,
                    trailingPadSamples: max(0, sliced.count - rebasedEnd),
                    vadStartSample: rebasedStart,
                    vadEndSample: rebasedEnd,
                    hasVadBounds: true
                )
            }
        }
        return TrimmedClip(
            samples: samples,
            leadingPadSamples: 0,
            trailingPadSamples: 0,
            vadStartSample: 0,
            vadEndSample: samples.count,
            hasVadBounds: false
        )
    }

    nonisolated static func boundedDeepFadeSamples(availablePadSamples: Int) -> Int {
        min(hannCrossfadeSamples, max(minEdgeFadeSamples, availablePadSamples))
    }

    nonisolated static func boundedWholePhraseFadeSamples(
        availablePadSamples: Int,
        hasVadBounds: Bool,
        clipCount: Int
    ) -> Int {
        if hasVadBounds {
            return min(wholePhraseMaxEdgeFadeSamples, max(0, availablePadSamples))
        }
        return min(wholePhraseMaxEdgeFadeSamples, clipCount / 4)
    }

    nonisolated static func joinCompoundPartClips(_ parts: [TrimmedClip], isHyphenated: Bool) -> TrimmedClip? {
        guard !parts.isEmpty else { return nil }
        if parts.count == 1 { return parts[0] }
        let gapFrames = (isHyphenated ? 25 : 10) * samplesPerMillisecond
        var total = 0
        for (i, part) in parts.enumerated() {
            total += part.samples.count
            if i + 1 < parts.count { total += gapFrames }
        }
        guard total > 0, total <= maxUtteranceSamples else { return nil }
        var output = generateFilteredRoomTone(count: total, seed: 0x5649_5049_434F_4D50)
        var cursor = 0
        for (i, part) in parts.enumerated() {
            let fadeIn = boundedDeepFadeSamples(availablePadSamples: part.leadingPadSamples)
            let fadeOut = boundedDeepFadeSamples(availablePadSamples: part.trailingPadSamples)
            mixWithHannCrossfade(
                clip: part.samples, into: &output, at: cursor, fadeInSamples: fadeIn, fadeOutSamples: fadeOut)
            cursor += part.samples.count
            if i + 1 < parts.count { cursor += gapFrames }
        }
        let firstLead = parts.first?.leadingPadSamples ?? 0
        let lastTrail = parts.last?.trailingPadSamples ?? 0
        return TrimmedClip(
            samples: output,
            leadingPadSamples: firstLead,
            trailingPadSamples: lastTrail,
            vadStartSample: firstLead,
            vadEndSample: max(firstLead, output.count - lastTrail),
            hasVadBounds: parts.contains(where: \.hasVadBounds)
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

    /// Applies an asymmetric raised-cosine Hann crossfade at both edges of `clip` against the existing
    /// room-tone floor in `output`, keeping the active interior strictly at unity gain (`1.0`).
    nonisolated static func mixWithHannCrossfade(
        clip: [Float],
        into output: inout [Float],
        at startOffset: Int,
        fadeInSamples: Int = hannCrossfadeSamples,
        fadeOutSamples: Int = hannCrossfadeSamples
    ) {
        let count = clip.count
        guard count > 0, startOffset >= 0, startOffset + count <= output.count else { return }
        let fadeIn = max(0, min(fadeInSamples, count / 2))
        let fadeOut = max(0, min(fadeOutSamples, count - fadeIn))
        for i in 0..<count {
            let dstIdx = startOffset + i
            let sample = clip[i].isFinite ? clip[i] : 0
            if fadeIn > 0 && i < fadeIn {
                let w = 0.5 * (1.0 - cos(Float.pi * Float(i) / Float(fadeIn)))
                output[dstIdx] = sample * w + output[dstIdx] * (1.0 - w)
            } else if fadeOut > 0 && i >= count - fadeOut {
                let distFromEnd = count - 1 - i
                let w = 0.5 * (1.0 - cos(Float.pi * Float(distFromEnd) / Float(fadeOut)))
                output[dstIdx] = sample * w + output[dstIdx] * (1.0 - w)
            } else {
                output[dstIdx] = sample
            }
        }
    }

    /// Resamples Piper / local TTS fallback word audio to 24 kHz mono Float32, trims dead-air margins,
    /// and matches loudness to `-18.5 dBFS` RMS (Broadcast DSP v3 `-16.0 LUFS` K-weighted parity).
    nonisolated static func prepareBridgedWordPCM(_ input: BufferedPCM) throws -> [Float] {
        try prepareBridgedWordTrimmed(input).samples
    }

    nonisolated static func prepareBridgedWordTrimmed(_ input: BufferedPCM) throws -> TrimmedClip {
        guard input.sampleRate > 0, !input.samples.isEmpty else {
            return TrimmedClip(
                samples: [],
                leadingPadSamples: 0,
                trailingPadSamples: 0,
                vadStartSample: 0,
                vadEndSample: 0,
                hasVadBounds: false
            )
        }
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
        guard !resampled.isEmpty else {
            return TrimmedClip(
                samples: [],
                leadingPadSamples: 0,
                trailingPadSamples: 0,
                vadStartSample: 0,
                vadEndSample: 0,
                hasVadBounds: false
            )
        }

        // Trim excessive leading/trailing silence while retaining 25 ms pre-roll / 45 ms release tail.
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
        let leadingPad: Int
        let trailingPad: Int
        let hasActiveBounds: Bool
        if firstActive < lastActive {
            let start = max(0, firstActive - deepPrePadMs * samplesPerMillisecond)
            let end = min(resampled.count, lastActive + 1 + deepPostPadMs * samplesPerMillisecond)
            trimmed = Array(resampled[start..<end])
            leadingPad = firstActive - start
            trailingPad = max(0, end - (lastActive + 1))
            hasActiveBounds = true
        } else {
            trimmed = resampled
            leadingPad = 0
            trailingPad = 0
            hasActiveBounds = false
        }

        // Loudness-match bridged TTS word to -18.5 dBFS active RMS (Broadcast DSP v3 -16.0 LUFS parity).
        var sumSq: Double = 0
        var activeCount = 0
        for s in trimmed where abs(s) >= threshold {
            sumSq += Double(s) * Double(s)
            activeCount += 1
        }
        guard activeCount > 0 else {
            return TrimmedClip(
                samples: trimmed,
                leadingPadSamples: leadingPad,
                trailingPadSamples: trailingPad,
                vadStartSample: leadingPad,
                vadEndSample: max(leadingPad, trimmed.count - trailingPad),
                hasVadBounds: hasActiveBounds
            )
        }
        let rms = sqrt(sumSq / Double(activeCount))
        let targetRms = pow(10.0, targetBridgeRmsDbfs / 20.0)
        let rawGain = rms > 1e-6 ? Float(targetRms / rms) : 1.0
        let gain = min(max(rawGain, 0.25), 3.0)
        var out = [Float](repeating: 0, count: trimmed.count)
        for i in trimmed.indices {
            let v = trimmed[i] * gain
            out[i] = max(-0.90, min(0.90, v.isFinite ? v : 0))
        }
        return TrimmedClip(
            samples: out,
            leadingPadSamples: leadingPad,
            trailingPadSamples: trailingPad,
            vadStartSample: leadingPad,
            vadEndSample: max(leadingPad, out.count - trailingPad),
            hasVadBounds: hasActiveBounds
        )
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

    struct AnchorProfile: Sendable {
        let speakerKey: String
        let speakerName: String
        let accentCode: String
        let f0MedianHz: Int
    }

    nonisolated static func maxNeuralBridgeWordSamples(token: String) -> Int {
        let scalarCount = token.unicodeScalars.count
        return max(2_200, scalarCount * 350) * samplesPerMillisecond
    }

    nonisolated static func prepareBoundedBridgedWord(token: String, bridged: BufferedPCM?) -> TrimmedClip? {
        guard let bridged,
            let normalized = try? prepareBridgedWordTrimmed(bridged),
            !normalized.samples.isEmpty,
            normalized.samples.count <= maxNeuralBridgeWordSamples(token: token)
        else {
            return nil
        }
        return normalized
    }

    nonisolated static func buildAnchorPool(
        spans: [PronunciationWordSpan],
        matchesByIndex: [Int: PronunciationTermMatch],
        compoundsByIndex: [Int: [(part: String, match: PronunciationTermMatch?)]],
        subPhraseMatches: [String: PronunciationTermMatch] = [:]
    ) -> [(token: String, match: PronunciationTermMatch)] {
        var pool: [(token: String, match: PronunciationTermMatch)] = []
        pool.reserveCapacity(matchesByIndex.count + compoundsByIndex.count + subPhraseMatches.count)
        for (idx, match) in matchesByIndex {
            pool.append((token: spans[idx].token, match: match))
        }
        for parts in compoundsByIndex.values {
            for entry in parts {
                if let match = entry.match { pool.append((token: entry.part, match: match)) }
            }
        }
        for (key, match) in subPhraseMatches {
            pool.append((token: key, match: match))
        }
        return pool
    }

    nonisolated static func chooseAnchorSpeaker(
        matches: [(token: String, match: PronunciationTermMatch)],
        studioOnly: Bool = false
    ) -> AnchorProfile? {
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
        for entry in matches {
            let match = entry.match
            var seenInTerm = Set<String>()
            for ref in match.allClips
            where ref.isStudioVoice == studioOnly
                && isClipSpeechDurationPlausible(
                    token: entry.token, vadStartMs: Int(ref.clip.vadStartMs), vadEndMs: Int(ref.clip.vadEndMs))
            {
                let key = "\(ref.speaker.source)|\(ref.speaker.name)"
                guard seenInTerm.insert(key).inserted else { continue }
                var tally =
                    tallies[key]
                    ?? Tally(
                        key: key,
                        name: ref.speaker.name,
                        accent: ref.clip.accentCode,
                        f0: Int(ref.clip.f0MedianHz > 0 ? ref.clip.f0MedianHz : ref.speaker.f0MedianHz)
                    )
                tally.count += 1
                if ref.clip.isAnchor { tally.anchorHits += 1 }
                if ref.clip.isStudio { tally.studioHits += 1 }
                if tally.accent.isEmpty { tally.accent = ref.clip.accentCode }
                if tally.f0 == 0 { tally.f0 = Int(ref.clip.f0MedianHz) }
                tallies[key] = tally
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

    nonisolated static func pickWordClip(
        in match: PronunciationTermMatch,
        token: String,
        anchorKey: String?,
        anchorF0: Int,
        primaryAccent: String?,
        preferAlternateAccent: Bool,
        preferStudio: Bool
    ) -> PronunciationClipRef? {
        let plausibleClips = match.allClips.filter { ref in
            isClipSpeechDurationPlausible(
                token: token, vadStartMs: Int(ref.clip.vadStartMs), vadEndMs: Int(ref.clip.vadEndMs))
        }
        guard !plausibleClips.isEmpty else { return nil }
        if preferAlternateAccent, let primaryAccent, !primaryAccent.isEmpty,
            let alt = NativePronunciationStore.preferredAlternateClip(
                in: match, excludingAccent: primaryAccent, token: token, studioOnly: preferStudio)
        {
            return alt
        }
        if preferAlternateAccent, preferStudio, let anchorKey,
            let altSpeaker = plausibleClips.first(where: { ref in
                ref.isStudioVoice && "\(ref.speaker.source)|\(ref.speaker.name)" != anchorKey
            })
        {
            return altSpeaker
        }
        if let anchorKey {
            if let anchorClip = plausibleClips.first(where: { ref in
                ref.isStudioVoice == preferStudio && "\(ref.speaker.source)|\(ref.speaker.name)" == anchorKey
            }) {
                return anchorClip
            }
        }
        let sorted = plausibleClips.sorted { lhs, rhs in
            if lhs.isStudioVoice != rhs.isStudioVoice {
                return preferStudio ? lhs.isStudioVoice : !lhs.isStudioVoice
            }
            let lAccentBonus =
                (primaryAccent != nil && lhs.clip.accentCode.caseInsensitiveCompare(primaryAccent!) == .orderedSame)
                ? 40 : 0
            let rAccentBonus =
                (primaryAccent != nil && rhs.clip.accentCode.caseInsensitiveCompare(primaryAccent!) == .orderedSame)
                ? 40 : 0
            let lF0Penalty = anchorF0 > 0 && lhs.clip.f0MedianHz > 0 ? abs(Int(lhs.clip.f0MedianHz) - anchorF0) / 4 : 0
            let rF0Penalty = anchorF0 > 0 && rhs.clip.f0MedianHz > 0 ? abs(Int(rhs.clip.f0MedianHz) - anchorF0) / 4 : 0
            let lScore = lAccentBonus + (lhs.clip.isAnchor ? 25 : 0) + (lhs.clip.isStudio ? 10 : 0) - lF0Penalty
            let rScore = rAccentBonus + (rhs.clip.isAnchor ? 25 : 0) + (rhs.clip.isStudio ? 10 : 0) - rF0Penalty
            if lScore != rScore { return lScore > rScore }
            return lhs.speaker.name < rhs.speaker.name
        }
        return sorted.first
    }

    nonisolated static func bridgeFallbackWord(
        span: PronunciationWordSpan,
        baseLang: String,
        ttsWordBridge: @escaping TTSWordBridge
    ) async throws -> ResolvedWordClip? {
        let bridged: BufferedPCM?
        do {
            bridged = try await ttsWordBridge(span.token, baseLang)
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            bridged = nil
        }
        try Task.checkCancellation()
        guard let normalized = prepareBoundedBridgedWord(token: span.token, bridged: bridged) else {
            return nil
        }
        return ResolvedWordClip(
            spans: [span],
            clip: normalized,
            isHuman: false,
            isStudio: false,
            speakerName: nil,
            accentCode: nil
        )
    }

    nonisolated static func decodeCompoundWordClip(
        span: PronunciationWordSpan,
        compoundParts: [(part: String, match: PronunciationTermMatch?)],
        anchor: AnchorProfile?,
        preferAlternateAccent: Bool,
        preferStudio: Bool
    ) throws -> ResolvedWordClip? {
        guard !compoundParts.isEmpty, compoundParts.allSatisfy({ $0.match != nil }) else {
            return nil
        }
        var partBuffers: [TrimmedClip] = []
        partBuffers.reserveCapacity(compoundParts.count)
        var firstSpeaker: String?
        var firstAccent: String?
        var anyStudio = false
        for partEntry in compoundParts {
            try Task.checkCancellation()
            guard let match = partEntry.match,
                let decoded = decodePreferredHumanWord(
                    in: match,
                    token: partEntry.part,
                    anchor: anchor,
                    preferAlternateAccent: preferAlternateAccent,
                    preferStudio: preferStudio
                )
            else {
                return nil
            }
            partBuffers.append(decoded.clip)
            if decoded.isStudioVoice { anyStudio = true }
            if firstSpeaker == nil { firstSpeaker = decoded.speakerName }
            if firstAccent == nil && !decoded.accentCode.isEmpty { firstAccent = decoded.accentCode }
        }
        guard
            let joined = joinCompoundPartClips(
                partBuffers, isHyphenated: span.canonicalKey.contains("-")),
            !joined.samples.isEmpty
        else {
            return nil
        }
        return ResolvedWordClip(
            spans: [span],
            clip: joined,
            isHuman: !anyStudio,
            isStudio: anyStudio,
            speakerName: firstSpeaker,
            accentCode: firstAccent
        )
    }
}
