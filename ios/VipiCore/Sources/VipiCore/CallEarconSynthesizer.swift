import Foundation

/// Eyes-free auditory cues synthesized purely via DSP math (48 kHz mono PCM16, zero bundled audio assets).
public enum CallEarconKind: String, CaseIterable, Equatable, Hashable, Sendable {
    /// ~120 ms, -18 dBFS warm muted descending two-note woodblock cue.
    case linkPaused
    /// ~140 ms, -18 dBFS warm ascending major-third chime.
    case backOnline
    /// ~160 ms, -18 dBFS gentle muted double-tap cue for Bluetooth/mic route faults.
    case micFault
}

/// Pure-math 48 kHz mono PCM16 waveform synthesizer for Vipi eyes-free call earcons.
public enum CallEarconSynthesizer: Sendable {
    public static let sampleRate: Int = 48_000
    public static let targetRmsDbFs: Double = -18.0
    public static let maxPeakLinear: Double = 0.5

    /// Generates normalized 48 kHz mono PCM16 samples bounded cleanly around `-18 dBFS` RMS.
    public static func synthesizePCM16(_ kind: CallEarconKind) -> [Int16] {
        let raw = synthesizeRawUnit(kind)
        let normalized = normalizeToTargetRms(raw, targetDbFs: targetRmsDbFs, maxPeak: maxPeakLinear)
        return normalized.map { sample in
            let clamped = max(-1.0, min(1.0, sample))
            return Int16((clamped * 32_767.0).rounded())
        }
    }

    /// Generates Float32 samples in `-1.0...1.0` directly usable by `AVAudioPCMBuffer`.
    public static func synthesizeFloat32(_ kind: CallEarconKind) -> [Float] {
        synthesizePCM16(kind).map { Float($0) / 32_767.0 }
    }

    /// Computes RMS level in dBFS (`20 * log10(rms / 32767)`).
    public static func rmsDbFs(of samples: [Int16]) -> Double {
        guard !samples.isEmpty else { return -Double.infinity }
        let sumSquares = samples.reduce(0.0) { acc, sample in
            let norm = Double(sample) / 32_767.0
            return acc + norm * norm
        }
        let rms = sqrt(sumSquares / Double(samples.count))
        guard rms > 1e-9 else { return -Double.infinity }
        return 20.0 * log10(rms)
    }

    /// Computes normalized peak magnitude (`0.0...1.0`).
    public static func peakNormalized(of samples: [Int16]) -> Double {
        let peak = samples.reduce(0) { max($0, abs(Int($1))) }
        return Double(peak) / 32_767.0
    }

    private static func synthesizeRawUnit(_ kind: CallEarconKind) -> [Double] {
        switch kind {
        case .linkPaused:
            // ~120 ms: two warm muted descending woodblock taps (523.25 Hz C5 -> 392.00 Hz G4).
            let totalSamples = (sampleRate * 120) / 1_000
            var out = [Double](repeating: 0.0, count: totalSamples)
            mixWoodblockTap(
                into: &out, startMs: 0, durationMs: 56, fundamentalHz: 523.25, decayRate: 58.0, gain: 1.0)
            mixWoodblockTap(
                into: &out, startMs: 60, durationMs: 60, fundamentalHz: 392.00, decayRate: 54.0, gain: 0.88)
            return out

        case .backOnline:
            // ~140 ms: warm ascending major-third chime (440.0 Hz A4 -> 554.37 Hz C#5).
            let totalSamples = (sampleRate * 140) / 1_000
            var out = [Double](repeating: 0.0, count: totalSamples)
            mixWarmChime(
                into: &out, startMs: 0, durationMs: 74, fundamentalHz: 440.00, decayRate: 28.0, gain: 0.92)
            mixWarmChime(
                into: &out, startMs: 56, durationMs: 84, fundamentalHz: 554.37, decayRate: 26.0, gain: 1.0)
            return out

        case .micFault:
            // ~160 ms: gentle muted double-tap (two soft damped 330 Hz E4 taps).
            let totalSamples = (sampleRate * 160) / 1_000
            var out = [Double](repeating: 0.0, count: totalSamples)
            mixWoodblockTap(
                into: &out, startMs: 0, durationMs: 54, fundamentalHz: 329.63, decayRate: 62.0, gain: 0.95)
            mixWoodblockTap(
                into: &out, startMs: 86, durationMs: 58, fundamentalHz: 329.63, decayRate: 62.0, gain: 0.95)
            return out
        }
    }

    private static func mixWoodblockTap(
        into buffer: inout [Double],
        startMs: Int,
        durationMs: Int,
        fundamentalHz: Double,
        decayRate: Double,
        gain: Double
    ) {
        let startIndex = (sampleRate * startMs) / 1_000
        let count = (sampleRate * durationMs) / 1_000
        let attackSamples = max(1, (sampleRate * 4) / 1_000)
        let releaseSamples = max(1, (sampleRate * 8) / 1_000)

        for i in 0..<count {
            let idx = startIndex + i
            guard idx < buffer.count else { break }
            let t = Double(i) / Double(sampleRate)
            let attack = i < attackSamples ? 0.5 * (1.0 - cos(.pi * Double(i) / Double(attackSamples))) : 1.0
            let release =
                i >= count - releaseSamples
                ? 0.5 * (1.0 + cos(.pi * Double(i - (count - releaseSamples)) / Double(releaseSamples)))
                : 1.0
            let env = attack * release * exp(-decayRate * t)
            let fundamental = sin(2.0 * .pi * fundamentalHz * t)
            let softOvertone = 0.22 * sin(2.0 * .pi * (fundamentalHz * 2.0) * t) * exp(-decayRate * 1.6 * t)
            buffer[idx] += gain * env * (fundamental + softOvertone)
        }
    }

    private static func mixWarmChime(
        into buffer: inout [Double],
        startMs: Int,
        durationMs: Int,
        fundamentalHz: Double,
        decayRate: Double,
        gain: Double
    ) {
        let startIndex = (sampleRate * startMs) / 1_000
        let count = (sampleRate * durationMs) / 1_000
        let attackSamples = max(1, (sampleRate * 6) / 1_000)
        let releaseSamples = max(1, (sampleRate * 14) / 1_000)

        for i in 0..<count {
            let idx = startIndex + i
            guard idx < buffer.count else { break }
            let t = Double(i) / Double(sampleRate)
            let attack = i < attackSamples ? 0.5 * (1.0 - cos(.pi * Double(i) / Double(attackSamples))) : 1.0
            let release =
                i >= count - releaseSamples
                ? 0.5 * (1.0 + cos(.pi * Double(i - (count - releaseSamples)) / Double(releaseSamples)))
                : 1.0
            let env = attack * release * exp(-decayRate * t)
            let body = sin(2.0 * .pi * fundamentalHz * t)
            let warmth = 0.18 * sin(2.0 * .pi * (fundamentalHz * 2.0) * t) * exp(-decayRate * 1.4 * t)
            let shimmer = 0.06 * sin(2.0 * .pi * (fundamentalHz * 3.0) * t) * exp(-decayRate * 2.2 * t)
            buffer[idx] += gain * env * (body + warmth + shimmer)
        }
    }

    private static func normalizeToTargetRms(
        _ samples: [Double],
        targetDbFs: Double,
        maxPeak: Double
    ) -> [Double] {
        guard !samples.isEmpty else { return [] }
        let sumSq = samples.reduce(0.0) { $0 + $1 * $1 }
        let rms = sqrt(sumSq / Double(samples.count))
        guard rms > 1e-9 else { return samples }

        let targetLinearRms = pow(10.0, targetDbFs / 20.0)
        let peak = samples.reduce(0.0) { max($0, abs($1)) }
        let rawScale = targetLinearRms / rms
        let safeScale = peak > 1e-9 ? min(rawScale, maxPeak / peak) : rawScale
        return samples.map { $0 * safeScale }
    }
}
