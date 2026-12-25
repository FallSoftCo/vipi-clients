import Foundation

public struct CustomSoundNormalizedAudio: Equatable, Sendable {
    public let accepted: Bool
    public let rejectedReason: String?
    public let outputSamples: [Float]
    public let sampleRateHz: Int
    public let durationMs: Int64
    public let inputLoudnessLufs: Double
    public let outputLoudnessLufs: Double
    public let appliedGainDb: Double
    public let outputSamplePeakLinear: Double
    public let outputTruePeakLinear: Double
    public let outputTruePeakDbtp: Double
    public let peakLimited: Bool
    public let fadeInSamples: Int
    public let fadeOutSamples: Int

    public init(
        accepted: Bool,
        rejectedReason: String?,
        outputSamples: [Float],
        sampleRateHz: Int,
        durationMs: Int64,
        inputLoudnessLufs: Double,
        outputLoudnessLufs: Double,
        appliedGainDb: Double,
        outputSamplePeakLinear: Double,
        outputTruePeakLinear: Double,
        outputTruePeakDbtp: Double,
        peakLimited: Bool,
        fadeInSamples: Int,
        fadeOutSamples: Int
    ) {
        self.accepted = accepted
        self.rejectedReason = rejectedReason
        self.outputSamples = outputSamples
        self.sampleRateHz = sampleRateHz
        self.durationMs = durationMs
        self.inputLoudnessLufs = inputLoudnessLufs
        self.outputLoudnessLufs = outputLoudnessLufs
        self.appliedGainDb = appliedGainDb
        self.outputSamplePeakLinear = outputSamplePeakLinear
        self.outputTruePeakLinear = outputTruePeakLinear
        self.outputTruePeakDbtp = outputTruePeakDbtp
        self.peakLimited = peakLimited
        self.fadeInSamples = fadeInSamples
        self.fadeOutSamples = fadeOutSamples
    }
}

/// Deterministic pure-Swift IEEE-754 PCM Float32 mastering & safety normalizer for Phase 3 Custom
/// Notification Sounds (exact algorithmic mirror of Kotlin `:core` `CustomSoundAudioNormalizer`).
public enum CustomSoundAudioNormalizer: Sendable {
    public static let minSampleRateHz: Int = 8_000
    public static let maxSampleRateHz: Int = 96_000
    public static let minGainDb: Double = -48.0
    public static let maxGainDb: Double = 44.0

    private static let kShelfDb: Double = 3.999843853973347
    private static let kShelfF0Hz: Double = 1681.974450955533
    private static let kShelfQ: Double = 0.7071752369554196
    private static let kShelfVbExp: Double = 0.4996667741545416
    private static let kRlbF0Hz: Double = 38.13547087602444
    private static let kRlbQ: Double = 0.5003270373238773

    private struct BiquadCoeffs: Sendable {
        let b0: Double
        let b1: Double
        let b2: Double
        let a1: Double
        let a2: Double
    }

    public static func normalize(
        samples: [Float],
        sampleRateHz: Int,
        channels: Int = 1
    ) -> CustomSoundNormalizedAudio {
        guard sampleRateHz >= minSampleRateHz && sampleRateHz <= maxSampleRateHz,
            channels == 1 || channels == 2
        else {
            return rejectedResult(reason: "unsupported_sample_format", sampleRateHz: sampleRateHz)
        }
        guard !samples.isEmpty, samples.count % channels == 0 else {
            return rejectedResult(reason: "invalid_duration", sampleRateHz: sampleRateHz)
        }
        if samples.contains(where: { !$0.isFinite }) {
            return rejectedResult(reason: "non_finite_samples", sampleRateHz: sampleRateHz)
        }
        let frameCount = samples.count / channels
        let maxFrames = (Int64(sampleRateHz) * CustomSoundsPolicy.maxDurationMs) / 1_000
        if Int64(frameCount) > maxFrames {
            return rejectedResult(reason: "duration_too_long", sampleRateHz: sampleRateHz)
        }
        let durationMs = Int64(((Double(frameCount) * 1_000.0) / Double(sampleRateHz)).rounded())
        if durationMs < CustomSoundsPolicy.minDurationMs {
            return rejectedResult(reason: "invalid_duration", sampleRateHz: sampleRateHz)
        }

        let mono = downmixToMono(samples: samples, channels: channels, frameCount: frameCount)
        let rawInputLufs = measureKWeightedLoudnessLufs(mono: mono, sampleRateHz: sampleRateHz)
        if !rawInputLufs.isFinite || rawInputLufs <= CustomSoundsPolicy.silenceFloorLufs {
            return rejectedResult(
                reason: "silence_only",
                sampleRateHz: sampleRateHz,
                durationMs: durationMs,
                inputLufs: rawInputLufs
            )
        }

        let nominalFadeIn = (sampleRateHz * CustomSoundsPolicy.fadeInMs) / 1_000
        let nominalFadeOut = (sampleRateHz * CustomSoundsPolicy.fadeOutMs) / 1_000
        let fadeInSamples = min(nominalFadeIn, frameCount)
        let fadeOutSamples = min(nominalFadeOut, frameCount)
        let envelope = buildFadeEnvelope(
            frameCount: frameCount, fadeInSamples: fadeInSamples, fadeOutSamples: fadeOutSamples)

        var faded = [Double](repeating: 0.0, count: frameCount)
        for idx in 0..<frameCount {
            faded[idx] = mono[idx] * envelope[idx]
        }
        let fadedLufs = measureKWeightedLoudnessLufs(mono: faded, sampleRateHz: sampleRateHz)
        if !fadedLufs.isFinite || fadedLufs <= CustomSoundsPolicy.silenceFloorLufs {
            return rejectedResult(
                reason: "silence_only",
                sampleRateHz: sampleRateHz,
                durationMs: durationMs,
                inputLufs: fadedLufs
            )
        }

        let targetGainDb = min(
            maxGainDb, max(minGainDb, CustomSoundsPolicy.targetLoudnessLufs - fadedLufs))
        let linearGain = pow(10.0, targetGainDb / 20.0)
        var working = [Double](repeating: 0.0, count: frameCount)
        var peakLimited = false
        for idx in 0..<frameCount {
            let scaled = faded[idx] * linearGain
            let envCeiling = CustomSoundsPolicy.maxLinearPeak * envelope[idx]
            if abs(scaled) > envCeiling + 1e-12 {
                peakLimited = true
                working[idx] = min(envCeiling, max(-envCeiling, scaled))
            } else {
                working[idx] = scaled
            }
        }

        var truePeak = measureTruePeakLinear(working)
        var effectiveGainDb = targetGainDb
        if truePeak > CustomSoundsPolicy.maxLinearPeak {
            let trim = CustomSoundsPolicy.maxLinearPeak / truePeak
            for idx in 0..<frameCount {
                working[idx] *= trim
            }
            effectiveGainDb += 20.0 * log10(trim)
            peakLimited = true
            truePeak = measureTruePeakLinear(working)
        }

        let outFloat = working.map { Float($0) }
        let verifyDouble = outFloat.map { Double($0) }
        let outLufs = measureKWeightedLoudnessLufs(mono: verifyDouble, sampleRateHz: sampleRateHz)
        let samplePeak = measureSamplePeakLinear(verifyDouble)
        let finalTruePeak = max(samplePeak, measureTruePeakLinear(verifyDouble))
        let finalTruePeakDbtp =
            finalTruePeak <= 1e-12 ? -Double.infinity : 20.0 * log10(finalTruePeak)

        return CustomSoundNormalizedAudio(
            accepted: true,
            rejectedReason: nil,
            outputSamples: outFloat,
            sampleRateHz: sampleRateHz,
            durationMs: durationMs,
            inputLoudnessLufs: rawInputLufs,
            outputLoudnessLufs: outLufs,
            appliedGainDb: effectiveGainDb,
            outputSamplePeakLinear: samplePeak,
            outputTruePeakLinear: finalTruePeak,
            outputTruePeakDbtp: finalTruePeakDbtp,
            peakLimited: peakLimited,
            fadeInSamples: fadeInSamples,
            fadeOutSamples: fadeOutSamples
        )
    }

    /// Measures ITU-R BS.1770-4 K-weighted integrated loudness in LUFS on mono float32 samples.
    public static func measureLoudnessLufs(samples: [Float], sampleRateHz: Int) -> Double {
        guard !samples.isEmpty,
            sampleRateHz >= minSampleRateHz && sampleRateHz <= maxSampleRateHz
        else {
            return -Double.infinity
        }
        let mono = samples.map { Double($0) }
        return measureKWeightedLoudnessLufs(mono: mono, sampleRateHz: sampleRateHz)
    }

    /// Measures `4x` Catmull-Rom cubic oversampled true-peak amplitude (`0.0...+inf`).
    public static func measureTruePeak(samples: [Float]) -> Double {
        guard !samples.isEmpty else { return 0.0 }
        let mono = samples.map { Double($0) }
        return max(measureSamplePeakLinear(mono), measureTruePeakLinear(mono))
    }

    private static func downmixToMono(
        samples: [Float],
        channels: Int,
        frameCount: Int
    ) -> [Double] {
        if channels == 1 {
            return samples.map { Double($0) }
        }
        var out = [Double](repeating: 0.0, count: frameCount)
        for idx in 0..<frameCount {
            out[idx] = 0.5 * (Double(samples[idx * 2]) + Double(samples[idx * 2 + 1]))
        }
        return out
    }

    private static func buildFadeEnvelope(
        frameCount: Int,
        fadeInSamples: Int,
        fadeOutSamples: Int
    ) -> [Double] {
        var env = [Double](repeating: 1.0, count: frameCount)
        if fadeInSamples > 0 {
            let denom = Double(fadeInSamples)
            for idx in 0..<fadeInSamples {
                env[idx] *= 0.5 * (1.0 - cos(.pi * Double(idx) / denom))
            }
        }
        if fadeOutSamples > 0 {
            let denom = Double(fadeOutSamples)
            let start = frameCount - fadeOutSamples
            for idx in start..<frameCount {
                let rem = max(0, frameCount - 1 - idx)
                env[idx] *= 0.5 * (1.0 - cos(.pi * Double(rem) / denom))
            }
        }
        return env
    }

    private static func measureKWeightedLoudnessLufs(
        mono: [Double],
        sampleRateHz: Int
    ) -> Double {
        guard !mono.isEmpty else { return -Double.infinity }
        let fs = Double(sampleRateHz)
        let shelf = computeHighShelfCoeffs(fs: fs)
        let rlb = computeRlbHighPassCoeffs(fs: fs)
        var sZ1 = 0.0
        var sZ2 = 0.0
        var rZ1 = 0.0
        var rZ2 = 0.0
        var sumSq = 0.0
        for x in mono {
            let y1 = shelf.b0 * x + sZ1
            sZ1 = shelf.b1 * x - shelf.a1 * y1 + sZ2
            sZ2 = shelf.b2 * x - shelf.a2 * y1

            let y2 = rlb.b0 * y1 + rZ1
            rZ1 = rlb.b1 * y1 - rlb.a1 * y2 + rZ2
            rZ2 = rlb.b2 * y1 - rlb.a2 * y2

            sumSq += y2 * y2
        }
        let meanSq = sumSq / Double(mono.count)
        guard meanSq > 1e-18 && meanSq.isFinite else { return -Double.infinity }
        return -0.691 + 10.0 * log10(meanSq)
    }

    private static func computeHighShelfCoeffs(fs: Double) -> BiquadCoeffs {
        let k = tan(.pi * kShelfF0Hz / fs)
        let vh = pow(10.0, kShelfDb / 20.0)
        let vb = pow(vh, kShelfVbExp)
        let kSq = k * k
        let a0 = 1.0 + k / kShelfQ + kSq
        return BiquadCoeffs(
            b0: (vh + vb * k / kShelfQ + kSq) / a0,
            b1: 2.0 * (kSq - vh) / a0,
            b2: (vh - vb * k / kShelfQ + kSq) / a0,
            a1: 2.0 * (kSq - 1.0) / a0,
            a2: (1.0 - k / kShelfQ + kSq) / a0
        )
    }

    private static func computeRlbHighPassCoeffs(fs: Double) -> BiquadCoeffs {
        let k = tan(.pi * kRlbF0Hz / fs)
        let kSq = k * k
        let a0 = 1.0 + k / kRlbQ + kSq
        return BiquadCoeffs(
            b0: 1.0 / a0,
            b1: -2.0 / a0,
            b2: 1.0 / a0,
            a1: 2.0 * (kSq - 1.0) / a0,
            a2: (1.0 - k / kRlbQ + kSq) / a0
        )
    }

    private static func measureSamplePeakLinear(_ samples: [Double]) -> Double {
        var peak = 0.0
        for v in samples {
            let a = abs(v)
            if a > peak { peak = a }
        }
        return peak
    }

    private static func measureTruePeakLinear(_ samples: [Double]) -> Double {
        let n = samples.count
        guard n > 0 else { return 0.0 }
        var peak = 0.0
        for idx in 0..<n {
            let p1 = samples[idx]
            let a1 = abs(p1)
            if a1 > peak { peak = a1 }
            if idx + 1 < n {
                let p0 = idx > 0 ? samples[idx - 1] : 0.0
                let p2 = samples[idx + 1]
                let p3 = idx + 2 < n ? samples[idx + 2] : 0.0
                let c3 = -0.5 * p0 + 1.5 * p1 - 1.5 * p2 + 0.5 * p3
                let c2 = p0 - 2.5 * p1 + 2.0 * p2 - 0.5 * p3
                let c1 = -0.5 * p0 + 0.5 * p2
                for sub in 1...3 {
                    let t = Double(sub) * 0.25
                    let interp = abs(((c3 * t + c2) * t + c1) * t + p1)
                    if interp > peak { peak = interp }
                }
            }
        }
        return peak
    }

    private static func rejectedResult(
        reason: String,
        sampleRateHz: Int,
        durationMs: Int64 = 0,
        inputLufs: Double = -Double.infinity
    ) -> CustomSoundNormalizedAudio {
        CustomSoundNormalizedAudio(
            accepted: false,
            rejectedReason: reason,
            outputSamples: [],
            sampleRateHz: sampleRateHz,
            durationMs: durationMs,
            inputLoudnessLufs: inputLufs,
            outputLoudnessLufs: -Double.infinity,
            appliedGainDb: 0.0,
            outputSamplePeakLinear: 0.0,
            outputTruePeakLinear: 0.0,
            outputTruePeakDbtp: -Double.infinity,
            peakLimited: false,
            fadeInSamples: 0,
            fadeOutSamples: 0
        )
    }
}
