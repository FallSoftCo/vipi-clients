import Foundation

/// Errors thrown when decoding a Piper VITS `.onnx.json` voice configuration.
public enum PiperConfigError: Error, Equatable, Sendable {
    case invalidEncoding
    case invalidSampleRate
    case emptyPhonemeMap
}

/// Fail-closed guard error thrown when Piper VITS produces runaway duration or trailing stutter
/// even after a deterministic retry (`noiseScale = 0.333`, `noiseW = 0.0`).
public enum PiperSynthesisGuardError: Error, Equatable, Sendable {
    case durationBoundExceeded
}

/// Inference scale parameters passed to Piper VITS (`scales = [noiseScale, lengthScale, noiseW]`).
public struct NeuralInferenceParams: Equatable, Sendable {
    public let noiseScale: Float
    public let lengthScale: Float
    public let noiseW: Float

    public init(noiseScale: Float, lengthScale: Float, noiseW: Float) {
        self.noiseScale = noiseScale
        self.lengthScale = lengthScale
        self.noiseW = noiseW
    }
}

/// Parsed Piper VITS voice configuration (`model.onnx.json`), matching the schema emitted by
/// `piper-train` / `rhasspy/piper-voices`.
public struct PiperVoiceConfig: Equatable, Sendable {
    public let sampleRate: Int
    public let noiseScale: Float
    public let lengthScale: Float
    public let noiseW: Float
    public let phonemeIdMap: [String: [Int]]
    public let phonemeType: String
    public let numSpeakers: Int
    public let defaultSpeakerId: Int?

    public init(
        sampleRate: Int,
        noiseScale: Float = 0.667,
        lengthScale: Float = 1.0,
        noiseW: Float = 0.8,
        phonemeIdMap: [String: [Int]],
        phonemeType: String = "rule_ipa",
        numSpeakers: Int = 1,
        defaultSpeakerId: Int? = nil
    ) {
        self.sampleRate = sampleRate
        self.noiseScale = noiseScale
        self.lengthScale = lengthScale
        self.noiseW = noiseW
        self.phonemeIdMap = phonemeIdMap
        self.phonemeType = phonemeType
        self.numSpeakers = max(1, numSpeakers)
        self.defaultSpeakerId = defaultSpeakerId
    }

    public func resolveSpeakerId(specSpeakerId: Int?) -> Int64 {
        let raw = specSpeakerId ?? defaultSpeakerId ?? 0
        let maxSpeaker = max(0, numSpeakers - 1)
        return Int64(min(max(raw, 0), maxSpeaker))
    }

    private struct RawConfig: Decodable {
        struct Audio: Decodable {
            let sample_rate: Int
        }
        struct Inference: Decodable {
            let noise_scale: Double?
            let length_scale: Double?
            let noise_w: Double?
        }
        let audio: Audio
        let inference: Inference?
        let phoneme_id_map: [String: [Int]]
        let phoneme_type: String?
        let num_speakers: Int?
        let default_speaker_id: Int?
    }

    public static func parse(jsonText: String) throws -> PiperVoiceConfig {
        guard let data = jsonText.data(using: .utf8) else {
            throw PiperConfigError.invalidEncoding
        }
        return try parse(data: data)
    }

    public static func parse(data: Data) throws -> PiperVoiceConfig {
        let raw = try JSONDecoder().decode(RawConfig.self, from: data)
        guard raw.audio.sample_rate > 0 else {
            throw PiperConfigError.invalidSampleRate
        }
        guard !raw.phoneme_id_map.isEmpty else {
            throw PiperConfigError.emptyPhonemeMap
        }
        let trimmedType = raw.phoneme_type?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
        return PiperVoiceConfig(
            sampleRate: raw.audio.sample_rate,
            noiseScale: Float(raw.inference?.noise_scale ?? 0.667),
            lengthScale: Float(raw.inference?.length_scale ?? 1.0),
            noiseW: Float(raw.inference?.noise_w ?? 0.8),
            phonemeIdMap: raw.phoneme_id_map,
            phonemeType: trimmedType.isEmpty ? "rule_ipa" : trimmedType,
            numSpeakers: max(1, raw.num_speakers ?? 1),
            defaultSpeakerId: raw.default_speaker_id)
    }
}

/// Proportional word timing estimate for synthesized neural audio in UTF-16 code units.
public struct PiperWordTimingEstimate: Equatable, Sendable {
    public let startUTF16: Int
    public let lengthUTF16: Int
    public let frame: Int

    public init(startUTF16: Int, lengthUTF16: Int, frame: Int) {
        self.startUTF16 = startUTF16
        self.lengthUTF16 = lengthUTF16
        self.frame = frame
    }
}

/// Pure Piper VITS phoneme encoding, pinyin syllable splitting, PCM clamping, WAV encoding,
/// and proportional word timing.
public enum PiperPhonemeEncoder {
    public static let retryNoiseScale: Float = 0.333
    public static let retryNoiseW: Float = 0.0

    private static let wordSeparators = CharacterSet.whitespacesAndNewlines.union(
        CharacterSet(charactersIn: ".,!?;:。！？、؛،।॥"))

    private static let pinyinInitials: [String] = [
        "zh", "ch", "sh", "b", "p", "m", "f", "d", "t", "n", "l",
        "g", "k", "h", "j", "q", "x", "r", "z", "c", "s", "y", "w"
    ]

    private static let mandarinDigits: [Character] = ["零", "一", "二", "三", "四", "五", "六", "七", "八", "九"]
    private static let sentenceTerminators: Set<Character> = ["。", "？", "！", ".", "?", "!", "।", "॥", "\n"]

    /// Encodes an IPA or text clause to Piper VITS phoneme IDs matching `piper-phonemize`:
    /// normalizes the clause (NFD for IPA models, NFC when `useNFC` is true for grapheme `"text"`
    /// models), prepends BOS (`^`) + PAD (`_`), interleaves every mapped symbol with PAD (`_`),
    /// and appends EOS (`$`). When `matchMultiChar` is true (e.g. Lithuanian diphthongs `aɪ`, `aʊ`,
    /// `ɔɪ`, `eɪ`, `oʊ`), longest multi-scalar keys in `phonemeIdMap` are matched before single
    /// scalars.
    public static func encode(
        _ ipaSentence: String,
        phonemeIdMap: [String: [Int]],
        useNFC: Bool = false,
        matchMultiChar: Bool = false
    ) -> [Int64] {
        let bos = phonemeIdMap["^"] ?? [1]
        let eos = phonemeIdMap["$"] ?? [2]
        let pad = phonemeIdMap["_"] ?? [0]
        var scalars: [String] = []
        if useNFC {
            let normalized = ipaSentence.precomposedStringWithCanonicalMapping
            scalars = Array(normalized.unicodeScalars).map { String($0) }
        } else {
            // Preserve precomposed IPA base symbols explicitly present in phonemeIdMap (e.g. 'ç'
            // U+00E7) while NFD-decomposing combining diacritics (e.g. 'ã' -> 'a' + U+0303).
            let nfc = ipaSentence.precomposedStringWithCanonicalMapping
            scalars.reserveCapacity(nfc.unicodeScalars.count)
            for scalar in nfc.unicodeScalars {
                let sym = String(scalar)
                if phonemeIdMap[sym] != nil {
                    scalars.append(sym)
                } else {
                    for dScalar in sym.decomposedStringWithCanonicalMapping.unicodeScalars {
                        scalars.append(String(dScalar))
                    }
                }
            }
        }
        let maxKeyScalars: Int
        if matchMultiChar {
            maxKeyScalars = max(1, phonemeIdMap.keys.map { $0.unicodeScalars.count }.max() ?? 1)
        } else {
            maxKeyScalars = 1
        }
        var ids: [Int64] = []
        ids.reserveCapacity(scalars.count * 2 + bos.count + pad.count + eos.count)
        for id in bos { ids.append(Int64(id)) }
        for id in pad { ids.append(Int64(id)) }
        var pos = 0
        while pos < scalars.count {
            var matched: [Int]?
            var consumed = 1
            if maxKeyScalars > 1 {
                let limit = min(maxKeyScalars, scalars.count - pos)
                if limit >= 2 {
                    for len in stride(from: limit, through: 2, by: -1) {
                        let candidate = scalars[pos..<(pos + len)].joined()
                        if let found = phonemeIdMap[candidate] {
                            matched = found
                            consumed = len
                            break
                        }
                    }
                }
            }
            if matched == nil {
                matched = phonemeIdMap[scalars[pos]]
                consumed = 1
            }
            if let mapped = matched {
                for id in mapped { ids.append(Int64(id)) }
                for id in pad { ids.append(Int64(id)) }
            }
            pos += consumed
        }
        for id in eos { ids.append(Int64(id)) }
        return ids
    }

    /// Number of framing IDs emitted when zero symbols match `phonemeIdMap` (BOS + initial PAD + EOS).
    public static func emptyEncodedCount(phonemeIdMap: [String: [Int]]) -> Int {
        let bos = phonemeIdMap["^"] ?? [1]
        let eos = phonemeIdMap["$"] ?? [2]
        let pad = phonemeIdMap["_"] ?? [0]
        return bos.count + pad.count + eos.count
    }

    /// Encodes an ordered sequence of multi-character Piper phoneme tokens (e.g. Mandarin pinyin
    /// initials, finals, tones, and punctuation) with BOS (`^`), interleaved PAD (`_`), and EOS (`$`).
    public static func encodeTokens(_ tokens: [String], phonemeIdMap: [String: [Int]]) -> [Int64] {
        let bos = phonemeIdMap["^"] ?? [1]
        let eos = phonemeIdMap["$"] ?? [2]
        let pad = phonemeIdMap["_"] ?? [0]
        var ids: [Int64] = []
        ids.reserveCapacity(tokens.count * 2 + bos.count + pad.count + eos.count)
        for id in bos { ids.append(Int64(id)) }
        for id in pad { ids.append(Int64(id)) }
        for token in tokens {
            guard let mapped = phonemeIdMap[token] else { continue }
            for id in mapped { ids.append(Int64(id)) }
            for id in pad { ids.append(Int64(id)) }
        }
        for id in eos { ids.append(Int64(id)) }
        return ids
    }

    /// Expands ASCII digits (`0`–`9`) into spoken Mandarin characters (`零`–`九`).
    public static func expandMandarinDigits(_ text: String) -> String {
        guard text.unicodeScalars.contains(where: { $0.value >= 0x30 && $0.value <= 0x39 }) else {
            return text
        }
        var output = ""
        output.reserveCapacity(text.count)
        for ch in text {
            if let ascii = ch.asciiValue, ascii >= 0x30, ascii <= 0x39 {
                output.append(mandarinDigits[Int(ascii - 0x30)])
            } else {
                output.append(ch)
            }
        }
        return output
    }

    /// Splits text into trimmed non-empty sentences on CJK/Latin sentence terminators and newlines.
    public static func splitSentences(_ text: String) -> [String] {
        var result: [String] = []
        var current = ""
        for ch in text {
            if ch == "\n" {
                let trimmed = current.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty { result.append(trimmed) }
                current = ""
                continue
            }
            current.append(ch)
            if sentenceTerminators.contains(ch) {
                let trimmed = current.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty { result.append(trimmed) }
                current = ""
            }
        }
        let tail = current.trimmingCharacters(in: .whitespacesAndNewlines)
        if !tail.isEmpty { result.append(tail) }
        return result
    }

    /// Decomposes a tone-marked Mandarin pinyin syllable (e.g. `nǐ`, `lǜ`, `lüè`, `ài`, `ér`) into
    /// the 3-token `[initial, final, tone]` sequence expected by Piper `phoneme_type: "pinyin"`
    /// models (`zh_CN-chaowen-medium`), using `Ø` for zero-initial syllables and `1`–`5` for tones.
    public static func splitPinyinSyllable(_ markedPinyin: String) -> [String] {
        let normalized = markedPinyin.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .decomposedStringWithCanonicalMapping
        let scalars = Array(normalized.unicodeScalars)
        guard !scalars.isEmpty else { return [] }

        var tone = "5"
        var letters: [Character] = []
        letters.reserveCapacity(scalars.count)
        var index = 0
        while index < scalars.count {
            let scalar = scalars[index]
            if scalar == "u", index + 1 < scalars.count, scalars[index + 1].value == 0x0308 {
                letters.append("v")
                index += 2
                continue
            }
            switch scalar.value {
            case 0x0304: tone = "1"
            case 0x0301: tone = "2"
            case 0x030C: tone = "3"
            case 0x0300: tone = "4"
            case 0x0302: break
            case 0x0308:
                if letters.last == "u" {
                    letters[letters.count - 1] = "v"
                }
            case 0x61...0x7A:
                letters.append(Character(scalar))
            default:
                break
            }
            index += 1
        }
        let plain = String(letters)
        guard !plain.isEmpty else { return [] }
        switch plain {
        case "m": return ["m", "en", tone]
        case "n": return ["Ø", "en", tone]
        case "ng": return ["Ø", "eng", tone]
        case "hm": return ["h", "en", tone]
        case "hng": return ["h", "eng", tone]
        case "zh": return ["zh", "i", tone]
        default: break
        }
        var initial = "Ø"
        var finalPart = plain
        for candidate in pinyinInitials {
            if plain.hasPrefix(candidate), plain.count > candidate.count {
                initial = candidate
                finalPart = String(plain.dropFirst(candidate.count))
                break
            }
        }
        switch finalPart {
        case "ve": finalPart = "ue"
        case "van": finalPart = "uan"
        case "vn": finalPart = "un"
        default: break
        }
        guard !finalPart.isEmpty else { return [] }
        return [initial, finalPart, tone]
    }

    /// Clamps floating-point audio samples to `[-1.0, 1.0]` (replacing non-finite samples with 0).
    public static func sanitizeFloatSamples(_ samples: [Float]) -> [Float] {
        samples.map { value in
            value.isFinite ? min(max(value, -1.0), 1.0) : 0
        }
    }

    /// Converts normalized float audio samples in `[-1.0, 1.0]` to signed 16-bit PCM.
    public static func clampToPCM16(_ samples: [Float]) -> [Int16] {
        samples.map { value in
            guard value.isFinite else { return 0 }
            let clamped = min(max(value, -1.0), 1.0)
            return Int16(clamped * 32767.0)
        }
    }

    /// Encodes signed 16-bit little-endian PCM samples into a standard 44-byte RIFF/WAVE container.
    public static func encodeWAV(pcm16: [Int16], sampleRate: Int, channels: UInt16 = 1) -> Data {
        let validRate = UInt32(max(1, sampleRate))
        let validChannels = max(UInt16(1), channels)
        let dataBytes = UInt32(pcm16.count * MemoryLayout<Int16>.size)
        let byteRate = validRate &* UInt32(validChannels) &* 2
        let blockAlign = validChannels &* 2
        var data = Data(capacity: 44 + Int(dataBytes))
        data.append(contentsOf: [0x52, 0x49, 0x46, 0x46])  // "RIFF"
        appendLE32(36 &+ dataBytes, to: &data)
        data.append(contentsOf: [0x57, 0x41, 0x56, 0x45])  // "WAVE"
        data.append(contentsOf: [0x66, 0x6D, 0x74, 0x20])  // "fmt "
        appendLE32(16, to: &data)
        appendLE16(1, to: &data)  // PCM linear quantization
        appendLE16(validChannels, to: &data)
        appendLE32(validRate, to: &data)
        appendLE32(byteRate, to: &data)
        appendLE16(blockAlign, to: &data)
        appendLE16(16, to: &data)  // bits per sample
        data.append(contentsOf: [0x64, 0x61, 0x74, 0x61])  // "data"
        appendLE32(dataBytes, to: &data)
        for sample in pcm16 {
            appendLE16(UInt16(bitPattern: sample), to: &data)
        }
        return data
    }

    /// Estimates proportional word-level speech timing marks in UTF-16 coordinates so highlight
    /// tracking remains smooth even when neural VITS produces audio without per-word callbacks.
    public static func estimateWordMarks(text: String, totalFrames: Int) -> [PiperWordTimingEstimate] {
        guard totalFrames > 0, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return []
        }
        var tokens: [(startUTF16: Int, lengthUTF16: Int, scalarCount: Int)] = []
        var utf16Offset = 0
        var tokenStartUTF16: Int?
        var tokenScalarCount = 0

        func isHan(_ scalar: Unicode.Scalar) -> Bool {
            let v = scalar.value
            return (0x3400...0x4DBF).contains(v)
                || (0x4E00...0x9FFF).contains(v)
                || (0xF900...0xFAFF).contains(v)
        }

        for scalar in text.unicodeScalars {
            let scalarUTF16 = scalar.utf16.count
            if wordSeparators.contains(scalar) {
                if let start = tokenStartUTF16 {
                    tokens.append((start, utf16Offset - start, tokenScalarCount))
                    tokenStartUTF16 = nil
                    tokenScalarCount = 0
                }
            } else if isHan(scalar) {
                if let start = tokenStartUTF16 {
                    tokens.append((start, utf16Offset - start, tokenScalarCount))
                    tokenStartUTF16 = nil
                    tokenScalarCount = 0
                }
                tokens.append((utf16Offset, scalarUTF16, 1))
            } else {
                if tokenStartUTF16 == nil {
                    tokenStartUTF16 = utf16Offset
                }
                tokenScalarCount += 1
            }
            utf16Offset += scalarUTF16
        }
        if let start = tokenStartUTF16 {
            tokens.append((start, utf16Offset - start, tokenScalarCount))
        }
        guard !tokens.isEmpty else { return [] }

        let weights = tokens.map { Double(max(1, $0.scalarCount) + 1) }
        let totalWeight = weights.reduce(0, +)
        var cumulative = 0.0
        var results: [PiperWordTimingEstimate] = []
        results.reserveCapacity(tokens.count)
        for (index, token) in tokens.enumerated() {
            let rawFrame = Int((cumulative / totalWeight) * Double(totalFrames))
            let frame = min(max(rawFrame, 0), totalFrames - 1)
            cumulative += weights[index]
            results.append(
                PiperWordTimingEstimate(
                    startUTF16: token.startUTF16,
                    lengthUTF16: token.lengthUTF16,
                    frame: frame))
        }
        return results
    }

    /// Estimates the number of spoken phonemes from an encoded Piper VITS input ID sequence
    /// (excluding framing BOS/initial-PAD/EOS IDs and interleaved PAD symbols).
    public static func estimatePhonemeCount(
        encodedIdCount: Int,
        emptyIdsCount: Int,
        phonemeIdMap: [String: [Int]]
    ) -> Int {
        let padSize = (phonemeIdMap["_"] ?? [0]).count
        let perSymbol = max(1, 1 + padSize)
        return max(1, (encodedIdCount - emptyIdsCount + perSymbol - 1) / perSymbol)
    }

    /// Upper-bound frame budget for a single Piper VITS sentence (matching Android `NeuralSpeech`
    /// byte-for-byte: `min(max(3.5, phonemes * 0.28) * clamp(lengthScale, 0.5..2.5), 30.0)` seconds).
    public static func maxNeuralSentenceFrames(
        sampleRate: Int,
        phonemeCount: Int,
        effectiveLengthScale: Float = 1.0
    ) -> Int {
        guard sampleRate > 0 else { return 0 }
        let clampedScale = Double(min(max(effectiveLengthScale, 0.5), 2.5))
        let baseSeconds = max(3.5, Double(max(1, phonemeCount)) * 0.28)
        let scaledSeconds = min(baseSeconds * clampedScale, 30.0)
        return Int(Double(sampleRate) * scaledSeconds)
    }

    /// Detects Piper VITS runaway trailing monotone drones or periodic stuttering loops past
    /// expected sentence duration (matching Android `hasAbnormalTrailingRepetition` algorithm).
    public static func hasAbnormalTrailingRepetition(
        samples: [Float],
        sampleRate: Int,
        phonemeCount: Int,
        effectiveLengthScale: Float = 1.0
    ) -> Bool {
        guard !samples.isEmpty, sampleRate > 0 else { return false }
        let clampedScale = Double(min(max(effectiveLengthScale, 0.5), 2.5))
        let expectedSeconds = max(1.6, Double(max(1, phonemeCount)) * 0.14) * clampedScale
        let expectedFrames = Int(Double(sampleRate) * expectedSeconds)
        let minTailFrames = Int(Double(sampleRate) * 0.8)
        guard samples.count > expectedFrames + minTailFrames else { return false }

        let hop = max(1, sampleRate / 50)  // 20 ms blocks
        let totalBlocks = samples.count / hop
        guard totalBlocks >= 10 else { return false }

        var overallPeakRms: Float = 0
        for block in 0..<totalBlocks {
            let base = block * hop
            var sumSq = 0.0
            for i in 0..<hop {
                let v = Double(samples[base + i])
                sumSq += v * v
            }
            let rms = Float(sqrt(sumSq / Double(hop)))
            if rms > overallPeakRms { overallPeakRms = rms }
        }
        guard overallPeakRms >= 0.02 else { return false }

        let tailStartBlock = min(expectedFrames / hop, totalBlocks - 1)
        let tailCount = totalBlocks - tailStartBlock
        guard tailCount >= 40 else { return false }

        var tailRms = [Float](repeating: 0, count: tailCount)
        let activeThreshold = max(Float(0.02), overallPeakRms * 0.15)
        var activeBlocks = 0
        var mean = 0.0
        for t in 0..<tailCount {
            let base = (tailStartBlock + t) * hop
            var sumSq = 0.0
            for i in 0..<hop {
                let v = Double(samples[base + i])
                sumSq += v * v
            }
            let rms = Float(sqrt(sumSq / Double(hop)))
            tailRms[t] = rms
            if rms >= activeThreshold { activeBlocks += 1 }
            mean += Double(rms)
        }
        let activeFraction = Double(activeBlocks) / Double(tailCount)
        guard activeFraction >= 0.60 else { return false }
        mean /= Double(tailCount)
        guard mean > 1e-6 else { return false }

        var varianceSum = 0.0
        for v in tailRms {
            let d = Double(v) - mean
            varianceSum += d * d
        }
        let stdDev = sqrt(varianceSum / Double(tailCount))
        // Sustained flat monotone vowel/hum drone past expected duration.
        if activeFraction >= 0.75 && stdDev / mean < 0.22 { return true }
        guard varianceSum > 1e-9 else { return false }

        // Periodic stuttering repetition (80 ms .. 400 ms lag on 20 ms envelope).
        let maxLag = min(20, tailCount / 2)
        if maxLag >= 4 {
            for lag in 4...maxLag {
                var dot = 0.0
                var normA = 0.0
                var normB = 0.0
                let limit = tailCount - lag
                for i in 0..<limit {
                    let a = Double(tailRms[i]) - mean
                    let b = Double(tailRms[i + lag]) - mean
                    dot += a * b
                    normA += a * a
                    normB += b * b
                }
                let denom = sqrt(normA * normB)
                if denom > 1e-9 && dot / denom >= 0.75 { return true }
            }
        }
        return false
    }

    /// Runs single-sentence Piper VITS inference under a strict duration & repetition sanity guard,
    /// retrying once with deterministic scales (`noiseScale = 0.333, noiseW = 0.0`) before failing
    /// closed with `PiperSynthesisGuardError.durationBoundExceeded`.
    public static func synthesizeSentenceWithGuard(
        sampleRate: Int,
        phonemeCount: Int,
        baseParams: NeuralInferenceParams,
        runInference: (NeuralInferenceParams) throws -> [Float]
    ) throws -> [Float] {
        let limit = maxNeuralSentenceFrames(
            sampleRate: sampleRate, phonemeCount: phonemeCount, effectiveLengthScale: baseParams.lengthScale)
        let first = try runInference(baseParams)
        let firstInvalid =
            first.count > limit
            || hasAbnormalTrailingRepetition(
                samples: first, sampleRate: sampleRate, phonemeCount: phonemeCount,
                effectiveLengthScale: baseParams.lengthScale)
        if !firstInvalid { return first }

        let retryParams = NeuralInferenceParams(
            noiseScale: retryNoiseScale,
            lengthScale: baseParams.lengthScale,
            noiseW: retryNoiseW)
        let retry = try runInference(retryParams)
        let retryInvalid =
            retry.count > limit
            || hasAbnormalTrailingRepetition(
                samples: retry, sampleRate: sampleRate, phonemeCount: phonemeCount,
                effectiveLengthScale: retryParams.lengthScale)
        if retryInvalid {
            throw PiperSynthesisGuardError.durationBoundExceeded
        }
        return retry
    }

    private static func appendLE16(_ value: UInt16, to data: inout Data) {
        var le = value.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }

    private static func appendLE32(_ value: UInt32, to data: inout Data) {
        var le = value.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }
}
