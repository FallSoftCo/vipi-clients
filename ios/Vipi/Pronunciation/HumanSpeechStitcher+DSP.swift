import AVFoundation
import Foundation

/// Pure off-Main DSP primitives for `HumanSpeechStitcher`: filtered `-62 dBFS` room tone,
/// 18 ms Hann crossfade mixing, compound part joining, bridged TTS word loudness matching,
/// and 24 kHz mono resampling.
extension HumanSpeechStitcher {
    nonisolated static func joinCompoundPartClips(_ parts: [[Float]], isHyphenated: Bool) -> [Float]? {
        guard !parts.isEmpty else { return nil }
        if parts.count == 1 { return parts[0] }
        let gapFrames = (isHyphenated ? 25 : 10) * samplesPerMillisecond
        var total = 0
        for (i, part) in parts.enumerated() {
            total += part.count
            if i + 1 < parts.count { total += gapFrames }
        }
        guard total > 0, total <= maxUtteranceSamples else { return nil }
        var output = generateFilteredRoomTone(count: total, seed: 0x5649_5049_434F_4D50)
        var cursor = 0
        for (i, part) in parts.enumerated() {
            mixWithHannCrossfade(clip: part, into: &output, at: cursor)
            cursor += part.count
            if i + 1 < parts.count { cursor += gapFrames }
        }
        return output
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
