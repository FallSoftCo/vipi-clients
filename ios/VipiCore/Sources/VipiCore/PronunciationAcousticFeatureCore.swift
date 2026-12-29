import Foundation

/// Pure cross-platform 85-dim acoustic frontend for Vipi's Clean-Room Dual-Head ONNX pronunciation
/// encoder (`$0` server cost, zero external C++ dependencies, deterministic across iOS & Android).
///
/// Output layout per 10ms frame (`[T, 85]` row-major `[Float]`):
/// - `[0..79]`: 80-bin Kaldi log-Mel Fbank (`16 kHz`, `25ms`/`10ms`, Povey window, `preemph=0.97`,
///   DC removal, `snip_edges=false`, HTK Mel `20..8000 Hz`, `ln(max(e, FLT_EPSILON))`).
/// - `[80]`: utterance-normalized log-F0 in semitones / `12.0` (`0` when unvoiced).
/// - `[81]`: 5-frame local pitch slope in semitones / `6.0` clipped to `[-2, 2]`.
/// - `[82]`: YIN voicing confidence (`1 - cmnd_min` in `[0, 1]`).
/// - `[83]`: normalized Cepstral Peak Prominence (CPP, creaky/breathy phonation cue, clipped `[-3, 4]`).
/// - `[84]`: utterance-normalized frame log-RMS energy (clipped `[-3, 3]`).
///
/// Mirrored 1:1 in Kotlin (`co.fallsoft.vipi.pronunciation.PronunciationAcousticFeatureCore`) and
/// pinned against `qa/protocol/pronunciation-features-v1.json`.
public enum PronunciationAcousticFeatureCore: Sendable {
    public static let sampleRate = 16_000
    public static let featureDim = 85
    public static let fbankBins = 80
    public static let windowSamples = 400
    public static let hopSamples = 160
    private static let fbankNfft = 512
    private static let prosodyNfft = 1024
    private static let yinHalf = 200
    private static let yinTauMin = 35
    private static let yinTauMax = 200
    private static let preemph = 0.97
    private static let fltEpsilon = 1.1920929e-7

    public struct FeatureMatrix: Equatable, Sendable {
        public let frames: Int
        public let featureDim: Int
        public let data: [Float]

        public init(frames: Int, featureDim: Int, data: [Float]) {
            self.frames = frames
            self.featureDim = featureDim
            self.data = data
        }

        public func valueAt(frame: Int, dim: Int) -> Float {
            data[frame * featureDim + dim]
        }
    }

    private static let poveyWindow: [Double] = (0..<windowSamples).map { i in
        let v = 0.5 - 0.5 * cos(2.0 * Double.pi * Double(i) / Double(windowSamples - 1))
        return pow(v, 0.85)
    }

    private static let hannWindow: [Double] = (0..<windowSamples).map { i in
        0.5 - 0.5 * cos(2.0 * Double.pi * Double(i) / Double(windowSamples - 1))
    }

    private static let melFilterbank: [[Double]] = buildMelFilterbank()

    /// Extracts `[T, 85]` row-major float32 features from mono 16 kHz PCM samples in `[-1, 1]`.
    public static func extract85Dim(samples16k: [Float]) -> FeatureMatrix {
        let wav: [Float]
        if samples16k.count < windowSamples {
            var padded = [Float](repeating: 0, count: windowSamples)
            for i in 0..<samples16k.count { padded[i] = samples16k[i] }
            wav = padded
        } else {
            wav = samples16k
        }
        let numFrames = (wav.count + hopSamples / 2) / hopSamples
        guard numFrames > 0 else {
            return FeatureMatrix(frames: 0, featureDim: featureDim, data: [])
        }
        var out = [Float](repeating: 0, count: numFrames * featureDim)
        fillKaldiFbank(wav: wav, numFrames: numFrames, out: &out)
        fillProsodyChannels(wav: wav, numFrames: numFrames, out: &out)
        return FeatureMatrix(frames: numFrames, featureDim: featureDim, data: out)
    }

    /// Linearly resamples mono PCM from `sourceSampleRate` to 16 kHz.
    public static func resampleTo16k(samples: [Float], sourceSampleRate: Int) -> [Float] {
        guard !samples.isEmpty, sourceSampleRate > 0, sourceSampleRate != sampleRate else {
            return samples
        }
        let outLen = max(1, Int((Int64(samples.count) * Int64(sampleRate)) / Int64(sourceSampleRate)))
        var out = [Float](repeating: 0, count: outLen)
        let ratio = Double(sourceSampleRate) / Double(sampleRate)
        let last = samples.count - 1
        for i in 0..<outLen {
            let pos = Double(i) * ratio
            let lo = min(max(Int(pos), 0), last)
            let hi = min(lo + 1, last)
            let frac = Float(pos - Double(lo))
            out[i] = samples[lo] * (1.0 - frac) + samples[hi] * frac
        }
        return out
    }

    private static func hzToMel(_ freqHz: Double) -> Double {
        1127.0 * log(1.0 + freqHz / 700.0)
    }

    private static func buildMelFilterbank() -> [[Double]] {
        let nSpec = fbankNfft / 2 + 1
        let lowMel = hzToMel(20.0)
        let highMel = hzToMel(Double(sampleRate) / 2.0)
        let deltaMel = (highMel - lowMel) / Double(fbankBins + 1)
        let fftBinWidth = Double(sampleRate) / Double(fbankNfft)
        return (0..<fbankBins).map { b in
            let left = lowMel + Double(b) * deltaMel
            let center = lowMel + Double(b + 1) * deltaMel
            let right = lowMel + Double(b + 2) * deltaMel
            return (0..<nSpec).map { k in
                if k == nSpec - 1 { return 0.0 }
                let m = hzToMel(fftBinWidth * Double(k))
                let up = (m - left) / (center - left)
                let down = (right - m) / (right - center)
                return max(0.0, min(up, down))
            }
        }
    }

    private static func reflectIndex(_ pos: Int, _ n: Int) -> Int {
        var p = pos
        while p < 0 || p >= n {
            if p < 0 { p = -p - 1 }
            if p >= n { p = 2 * n - 1 - p }
        }
        return p
    }

    private static func fillKaldiFbank(wav: [Float], numFrames: Int, out: inout [Float]) {
        let n = wav.count
        var re = [Double](repeating: 0, count: fbankNfft)
        var im = [Double](repeating: 0, count: fbankNfft)
        var power = [Double](repeating: 0, count: fbankNfft / 2 + 1)
        var frame = [Double](repeating: 0, count: windowSamples)
        let filters = melFilterbank
        let win = poveyWindow

        for f in 0..<numFrames {
            let start = f * hopSamples + hopSamples / 2 - windowSamples / 2
            var sum = 0.0
            for i in 0..<windowSamples {
                let s = Double(wav[reflectIndex(start + i, n)])
                frame[i] = s
                sum += s
            }
            let mean = sum / Double(windowSamples)
            for i in 0..<windowSamples { frame[i] -= mean }
            for i in stride(from: windowSamples - 1, through: 1, by: -1) {
                frame[i] -= preemph * frame[i - 1]
            }
            frame[0] *= (1.0 - preemph)
            for i in 0..<windowSamples {
                re[i] = frame[i] * win[i]
                im[i] = 0.0
            }
            for i in windowSamples..<fbankNfft {
                re[i] = 0.0
                im[i] = 0.0
            }
            fftInPlace(&re, &im, inverse: false)
            for k in 0...(fbankNfft / 2) {
                power[k] = re[k] * re[k] + im[k] * im[k]
            }
            let base = f * featureDim
            for b in 0..<fbankBins {
                let w = filters[b]
                var energy = 0.0
                for k in 0...(fbankNfft / 2) where w[k] > 0.0 {
                    energy += w[k] * power[k]
                }
                out[base + b] = Float(log(max(energy, fltEpsilon)))
            }
        }
    }

    private static func fillProsodyChannels(wav: [Float], numFrames: Int, out: inout [Float]) {
        var rms = [Double](repeating: 0, count: numFrames)
        var logRms = [Double](repeating: 0, count: numFrames)
        var voicingConf = [Double](repeating: 0, count: numFrames)
        var bestTau = [Int](repeating: yinTauMin, count: numFrames)
        var bestVal = [Double](repeating: 1.0, count: numFrames)
        var cppDb = [Double](repeating: 0, count: numFrames)

        var frame = [Double](repeating: 0, count: windowSamples)
        var reA = [Double](repeating: 0, count: prosodyNfft)
        var imA = [Double](repeating: 0, count: prosodyNfft)
        var reB = [Double](repeating: 0, count: prosodyNfft)
        var imB = [Double](repeating: 0, count: prosodyNfft)
        var csq = [Double](repeating: 0, count: windowSamples + 1)
        var d = [Double](repeating: 0, count: yinHalf + 1)
        let hann = hannWindow

        let qLen = yinTauMax - yinTauMin + 1
        let qMean = Double(qLen - 1) / 2.0
        var qDenom = 0.0
        for j in 0..<qLen {
            let dj = Double(j) - qMean
            qDenom += dj * dj
        }

        for f in 0..<numFrames {
            let start = f * hopSamples
            var sum = 0.0
            for i in 0..<windowSamples {
                let idx = start + i
                let s = idx < wav.count ? Double(wav[idx]) : 0.0
                frame[i] = s
                sum += s
            }
            let mean = sum / Double(windowSamples)
            var sqSum = 0.0
            csq[0] = 0.0
            for i in 0..<windowSamples {
                let v = frame[i] - mean
                frame[i] = v
                sqSum += v * v
                csq[i + 1] = sqSum
            }
            let frameRms = sqrt(sqSum / Double(windowSamples) + 1e-12)
            rms[f] = frameRms
            logRms[f] = log(frameRms + 1e-6)

            let yin = computeYinFrame(
                frame: frame, csq: csq, reA: &reA, imA: &imA, reB: &reB, imB: &imB, d: &d)
            bestTau[f] = yin.tau
            bestVal[f] = yin.val
            voicingConf[f] = yin.conf
            cppDb[f] = computeCppFrame(
                frame: frame, hann: hann, re: &reA, im: &imA, qLen: qLen, qMean: qMean, qDenom: qDenom)
        }

        let rmsMedian = median(logRms)
        let rmsStd = stdDev(logRms)
        let activeThr = max(0.008, 0.08 * percentile(rms, 95.0))
        var voiced = [Bool](repeating: false, count: numFrames)
        var active = [Bool](repeating: false, count: numFrames)
        var f0List: [Double] = []
        f0List.reserveCapacity(numFrames)
        var f0Hz = [Double](repeating: 0, count: numFrames)

        for f in 0..<numFrames {
            active[f] = rms[f] >= activeThr
            voiced[f] = active[f] && bestVal[f] < 0.28
            if voiced[f] {
                let hz = Double(sampleRate) / Double(max(1, bestTau[f]))
                f0Hz[f] = hz
                f0List.append(hz)
            }
        }

        var semi = [Double](repeating: 0, count: numFrames)
        if f0List.count >= 3 {
            let medF0 = median(f0List)
            for f in 0..<numFrames where voiced[f] {
                let s = 12.0 * (log(max(f0Hz[f], 40.0) / medF0) / log(2.0))
                semi[f] = min(max(s, -12.0), 12.0)
            }
        }

        var slope = [Double](repeating: 0, count: numFrames)
        if numFrames >= 5 {
            for i in 2..<(numFrames - 2) {
                if voiced[i - 2] && voiced[i + 2] {
                    slope[i] = semi[i + 2] - semi[i - 2]
                } else if voiced[i - 1] && voiced[i + 1] {
                    slope[i] = (semi[i + 1] - semi[i - 1]) * 2.0
                }
            }
        }

        for f in 0..<numFrames {
            let base = f * featureDim
            let rmsNorm = min(max((logRms[f] - rmsMedian) / (rmsStd + 1e-4), -3.0), 3.0)
            let cppNorm = active[f] ? min(max((cppDb[f] - 1.5) / 1.5, -3.0), 4.0) : 0.0
            out[base + 80] = Float(semi[f] / 12.0)
            out[base + 81] = Float(min(max(slope[f] / 6.0, -2.0), 2.0))
            out[base + 82] = Float(voicingConf[f])
            out[base + 83] = Float(cppNorm)
            out[base + 84] = Float(rmsNorm)
        }
    }

    private static func computeYinFrame(
        frame: [Double],
        csq: [Double],
        reA: inout [Double],
        imA: inout [Double],
        reB: inout [Double],
        imB: inout [Double],
        d: inout [Double]
    ) -> (tau: Int, val: Double, conf: Double) {
        for i in 0..<prosodyNfft {
            reA[i] = i < windowSamples ? frame[i] : 0.0
            imA[i] = 0.0
            reB[i] = i < yinHalf ? frame[i] : 0.0
            imB[i] = 0.0
        }
        fftInPlace(&reA, &imA, inverse: false)
        fftInPlace(&reB, &imB, inverse: false)
        for i in 0..<prosodyNfft {
            let xr = reA[i]
            let xi = imA[i]
            let fr = reB[i]
            let fi = imB[i]
            reA[i] = xr * fr + xi * fi
            imA[i] = xi * fr - xr * fi
        }
        fftInPlace(&reA, &imA, inverse: true)
        let e0 = csq[yinHalf]
        d[0] = 1.0
        for tau in 1...yinHalf {
            let eTau = csq[yinHalf + tau] - csq[tau]
            d[tau] = max(0.0, e0 + eTau - 2.0 * reA[tau])
        }
        var csum = 0.0
        var minVal = Double.infinity
        var minTau = yinTauMin
        for tau in 1...yinHalf {
            csum += d[tau]
            let cmndVal = csum > 1e-12 ? d[tau] * Double(tau) / csum : 1.0
            if tau >= yinTauMin && tau <= yinTauMax && cmndVal < minVal {
                minVal = cmndVal
                minTau = tau
            }
        }
        return (minTau, minVal, min(max(1.0 - minVal, 0.0), 1.0))
    }

    private static func computeCppFrame(
        frame: [Double],
        hann: [Double],
        re: inout [Double],
        im: inout [Double],
        qLen: Int,
        qMean: Double,
        qDenom: Double
    ) -> Double {
        for i in 0..<prosodyNfft {
            re[i] = i < windowSamples ? frame[i] * hann[i] : 0.0
            im[i] = 0.0
        }
        fftInPlace(&re, &im, inverse: false)
        let halfSpec = prosodyNfft / 2
        for k in 0...halfSpec {
            let mag = sqrt(re[k] * re[k] + im[k] * im[k]) + 1e-12
            let logPow = 20.0 * log10(mag)
            re[k] = logPow
            im[k] = 0.0
            if k > 0 && k < halfSpec {
                re[prosodyNfft - k] = logPow
                im[prosodyNfft - k] = 0.0
            }
        }
        fftInPlace(&re, &im, inverse: true)
        var meanQ = 0.0
        for j in 0..<qLen { meanQ += re[yinTauMin + j] }
        meanQ /= Double(qLen)
        var dot = 0.0
        for j in 0..<qLen { dot += re[yinTauMin + j] * (Double(j) - qMean) }
        let slopeQ = dot / qDenom
        let interceptQ = meanQ - slopeQ * qMean
        var maxPeak = -Double.infinity
        for j in 0..<qLen {
            let prom = re[yinTauMin + j] - (slopeQ * Double(j) + interceptQ)
            if prom > maxPeak { maxPeak = prom }
        }
        return maxPeak
    }

    private static func fftInPlace(_ re: inout [Double], _ im: inout [Double], inverse: Bool) {
        let n = re.count
        var j = 0
        for i in 1..<n {
            var bit = n >> 1
            while (j & bit) != 0 {
                j ^= bit
                bit >>= 1
            }
            j ^= bit
            if i < j {
                re.swapAt(i, j)
                im.swapAt(i, j)
            }
        }
        let sign = inverse ? 1.0 : -1.0
        var len = 2
        while len <= n {
            let ang = sign * 2.0 * Double.pi / Double(len)
            let wLenRe = cos(ang)
            let wLenIm = sin(ang)
            let half = len >> 1
            var i = 0
            while i < n {
                var wRe = 1.0
                var wIm = 0.0
                for k in 0..<half {
                    let uRe = re[i + k]
                    let uIm = im[i + k]
                    let vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    let vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    let nextRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextRe
                }
                i += len
            }
            len <<= 1
        }
        if inverse {
            let invN = 1.0 / Double(n)
            for i in 0..<n {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }

    private static func median(_ values: [Double]) -> Double {
        guard !values.isEmpty else { return 0.0 }
        let sorted = values.sorted()
        let mid = sorted.count / 2
        return sorted.count % 2 == 1 ? sorted[mid] : 0.5 * (sorted[mid - 1] + sorted[mid])
    }

    private static func stdDev(_ values: [Double]) -> Double {
        guard !values.isEmpty else { return 0.0 }
        let mean = values.reduce(0.0, +) / Double(values.count)
        let sumSq = values.reduce(0.0) { acc, v in
            let d = v - mean
            return acc + d * d
        }
        return sqrt(sumSq / Double(values.count))
    }

    private static func percentile(_ values: [Double], _ pct: Double) -> Double {
        guard !values.isEmpty else { return 0.0 }
        let sorted = values.sorted()
        let idx = (pct / 100.0) * Double(sorted.count - 1)
        let lo = min(max(Int(idx), 0), sorted.count - 1)
        let hi = min(lo + 1, sorted.count - 1)
        let frac = idx - Double(lo)
        return sorted[lo] * (1.0 - frac) + sorted[hi] * frac
    }
}
