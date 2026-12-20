import Foundation
import VipiCore
import XCTest

final class PiperVoiceCoreTests: XCTestCase {
    func testPiperVoiceConfigParsesFullAndDefaultFields() throws {
        let minimalJSON = """
            {
              "audio": { "sample_rate": 22050 },
              "phoneme_id_map": {
                "_": [0],
                "^": [1],
                "$": [2],
                "a": [14]
              }
            }
            """
        let minimal = try PiperVoiceConfig.parse(jsonText: minimalJSON)
        XCTAssertEqual(minimal.sampleRate, 22050)
        XCTAssertEqual(minimal.noiseScale, 0.667, accuracy: 0.0001)
        XCTAssertEqual(minimal.lengthScale, 1.0, accuracy: 0.0001)
        XCTAssertEqual(minimal.noiseW, 0.8, accuracy: 0.0001)
        XCTAssertEqual(minimal.phonemeType, "rule_ipa")
        XCTAssertEqual(minimal.numSpeakers, 1)
        XCTAssertNil(minimal.defaultSpeakerId)
        XCTAssertEqual(minimal.resolveSpeakerId(specSpeakerId: nil), 0)

        let multiSpeakerJSON = """
            {
              "audio": { "sample_rate": 22050 },
              "inference": { "noise_scale": 0.5, "length_scale": 1.15, "noise_w": 0.75 },
              "phoneme_type": "Pinyin",
              "num_speakers": 4,
              "default_speaker_id": 2,
              "phoneme_id_map": { "_": [0], "^": [1], "$": [2], "n": [10], "i": [11], "3": [12] }
            }
            """
        let multi = try PiperVoiceConfig.parse(jsonText: multiSpeakerJSON)
        XCTAssertEqual(multi.phonemeType, "pinyin")
        XCTAssertEqual(multi.numSpeakers, 4)
        XCTAssertEqual(multi.defaultSpeakerId, 2)
        XCTAssertEqual(multi.resolveSpeakerId(specSpeakerId: nil), 2)
        XCTAssertEqual(multi.resolveSpeakerId(specSpeakerId: 1), 1)
        XCTAssertEqual(multi.resolveSpeakerId(specSpeakerId: 99), 3)
        XCTAssertEqual(multi.resolveSpeakerId(specSpeakerId: -5), 0)
    }

    func testPiperVoiceConfigRejectsInvalidSampleRateAndEmptyMap() {
        let zeroRate = #"{"audio":{"sample_rate":0},"phoneme_id_map":{"a":[1]}}"#
        XCTAssertThrowsError(try PiperVoiceConfig.parse(jsonText: zeroRate)) { error in
            XCTAssertEqual(error as? PiperConfigError, .invalidSampleRate)
        }
        let emptyMap = #"{"audio":{"sample_rate":22050},"phoneme_id_map":{}}"#
        XCTAssertThrowsError(try PiperVoiceConfig.parse(jsonText: emptyMap)) { error in
            XCTAssertEqual(error as? PiperConfigError, .emptyPhonemeMap)
        }
    }

    func testNFDPhonemeEncodingWithBOSPadEOSAndCombiningMarks() {
        let map: [String: [Int]] = [
            "_": [0],
            "^": [1],
            "$": [2],
            "e": [18],
            "\u{0301}": [120],
            " ": [3],
            "a": [14]
        ]
        // Precomposed U+00E9 ("é") must NFD-decompose into "e" + U+0301 ("́").
        let precomposed = "\u{00E9} a?"
        let ids = PiperPhonemeEncoder.encode(precomposed, phonemeIdMap: map)
        // Expected: BOS(1), PAD(0), e(18), PAD(0), combining-acute(120),
        // PAD(0), space(3), PAD(0), a(14), PAD(0), EOS(2); unknown "?" skipped.
        XCTAssertEqual(ids, [1, 0, 18, 0, 120, 0, 3, 0, 14, 0, 2])
        XCTAssertEqual(PiperPhonemeEncoder.emptyEncodedCount(phonemeIdMap: map), 3)
    }

    func testNFCTextEncodingPreservesPrecomposedDiacriticsAndEmptyFramingCount() {
        let map: [String: [Int]] = [
            "_": [77],
            "^": [],
            "$": [],
            "ñ": [73],
            "á": [70],
            "è": [31],
            " ": [13]
        ]
        // Decomposed NFD input ("n" + U+0303, "a" + U+0301, "e" + U+0300) must NFC-compose
        // so grapheme ("phoneme_type": "text") voices do not drop diacritics.
        let decomposed = "n\u{0303}a\u{0301} e\u{0300}"
        let ids = PiperPhonemeEncoder.encode(decomposed, phonemeIdMap: map, useNFC: true)
        XCTAssertEqual(ids, [77, 73, 77, 70, 77, 13, 77, 31, 77])
        XCTAssertEqual(PiperPhonemeEncoder.emptyEncodedCount(phonemeIdMap: map), 1)
        // Single-character text sentence must exceed emptyEncodedCount (3 > 1).
        let single = PiperPhonemeEncoder.encode("á", phonemeIdMap: map, useNFC: true)
        XCTAssertEqual(single, [77, 70, 77])
        XCTAssertGreaterThan(single.count, PiperPhonemeEncoder.emptyEncodedCount(phonemeIdMap: map))
        // Devanagari danda splits Hindi sentences cleanly.
        XCTAssertEqual(
            PiperPhonemeEncoder.splitSentences("नमस्ते। आज मौसम अच्छा है।"),
            ["नमस्ते।", "आज मौसम अच्छा है।"])
    }

    func testEncodeTokensInterleavesPadWithBOSAndEOS() {
        let map: [String: [Int]] = [
            "_": [0], "^": [1], "$": [2],
            "n": [10], "i": [20], "3": [30], "h": [40], "ao": [50]
        ]
        let ids = PiperPhonemeEncoder.encodeTokens(["n", "i", "3", "unknown", "h", "ao", "3"], phonemeIdMap: map)
        XCTAssertEqual(ids, [1, 0, 10, 0, 20, 0, 30, 0, 40, 0, 50, 0, 30, 0, 2])
    }

    func testMandarinPinyinSyllableSplittingAndDigitExpansion() {
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("nǐ"), ["n", "i", "3"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("hǎo"), ["h", "ao", "3"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("lǜ"), ["l", "v", "4"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("lüè"), ["l", "ue", "4"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("ài"), ["Ø", "ai", "4"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("ér"), ["Ø", "er", "2"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("ma"), ["m", "a", "5"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("zhī"), ["zh", "i", "1"])
        XCTAssertEqual(PiperPhonemeEncoder.splitPinyinSyllable("ńg"), ["Ø", "eng", "2"])
        XCTAssertEqual(PiperPhonemeEncoder.expandMandarinDigits("2026年"), "二零二六年")
        XCTAssertEqual(PiperPhonemeEncoder.splitSentences("你好！明天见。\n好吗？"), ["你好！", "明天见。", "好吗？"])
    }

    func testPCMClampingWAVHeaderAndWordMarks() {
        let samples: [Float] = [-2.0, -1.0, 0.0, 0.5, 1.0, 3.0, .nan, .infinity]
        let pcm = PiperPhonemeEncoder.clampToPCM16(samples)
        XCTAssertEqual(pcm, [-32767, -32767, 0, 16383, 32767, 32767, 0, 0])

        let wav = PiperPhonemeEncoder.encodeWAV(pcm16: pcm, sampleRate: 22050, channels: 1)
        XCTAssertEqual(wav.count, 44 + pcm.count * 2)
        XCTAssertEqual(String(data: wav.subdata(in: 0..<4), encoding: .ascii), "RIFF")
        XCTAssertEqual(String(data: wav.subdata(in: 8..<12), encoding: .ascii), "WAVE")
        XCTAssertEqual(String(data: wav.subdata(in: 36..<40), encoding: .ascii), "data")

        let marks = PiperPhonemeEncoder.estimateWordMarks(text: "Habari rafiki!", totalFrames: 22050)
        XCTAssertEqual(marks.count, 2)
        XCTAssertEqual(marks[0].startUTF16, 0)
        XCTAssertEqual(marks[0].lengthUTF16, 6)
        XCTAssertEqual(marks[0].frame, 0)
        XCTAssertEqual(marks[1].startUTF16, 7)
        XCTAssertEqual(marks[1].lengthUTF16, 6)
        XCTAssertGreaterThan(marks[1].frame, marks[0].frame)
        XCTAssertLessThan(marks[1].frame, 22050)

        let zhMarks = PiperPhonemeEncoder.estimateWordMarks(text: "明天我们在哪里见面？", totalFrames: 22050)
        XCTAssertEqual(zhMarks.count, 9)
        for index in 1..<zhMarks.count {
            XCTAssertGreaterThan(zhMarks[index].frame, zhMarks[index - 1].frame)
        }
    }

    func testPiperDurationSanityCapAndPhonemeCountEstimation() {
        let map: [String: [Int]] = ["^": [1], "$": [2], "_": [0], "a": [10]]
        let empty = PiperPhonemeEncoder.emptyEncodedCount(phonemeIdMap: map)
        XCTAssertEqual(empty, 3)
        // 5 phonemes with interleaved PAD -> 3 + 10 = 13 IDs
        XCTAssertEqual(
            PiperPhonemeEncoder.estimatePhonemeCount(encodedIdCount: 13, emptyIdsCount: empty, phonemeIdMap: map),
            5)
        // Minimum 3.5s base floor for short phrases at lengthScale 1.0
        XCTAssertEqual(
            PiperPhonemeEncoder.maxNeuralSentenceFrames(sampleRate: 22_050, phonemeCount: 3, effectiveLengthScale: 1.0),
            Int(22_050.0 * 3.5))
        // Longer phrase scales at 0.28s / phoneme
        XCTAssertEqual(
            PiperPhonemeEncoder.maxNeuralSentenceFrames(
                sampleRate: 22_050, phonemeCount: 40, effectiveLengthScale: 1.0),
            Int(22_050.0 * (40.0 * 0.28)))
        // Effective lengthScale clamped to [0.5, 2.5], total ceiling capped at 30.0s
        XCTAssertEqual(
            PiperPhonemeEncoder.maxNeuralSentenceFrames(
                sampleRate: 22_050, phonemeCount: 5, effectiveLengthScale: 0.1),
            Int(22_050.0 * 3.5 * 0.5))
        XCTAssertEqual(
            PiperPhonemeEncoder.maxNeuralSentenceFrames(
                sampleRate: 22_050, phonemeCount: 200, effectiveLengthScale: 2.5),
            22_050 * 30)
    }

    func testAbnormalTrailingRepetitionDetectsDroneAndPeriodicStutterOnly() {
        let rate = 22_050
        let phonemes = 8  // expectedSeconds = max(1.6, 1.12) = 1.6s

        // 1. Normal 1.5s speech decaying into trailing silence -> NOT flagged
        var normal = [Float](repeating: 0, count: rate * 3)
        for i in 0..<Int(Double(rate) * 1.4) {
            normal[i] = 0.25 * sin(Float(i) * 0.08)
        }
        XCTAssertFalse(
            PiperPhonemeEncoder.hasAbnormalTrailingRepetition(
                samples: normal, sampleRate: rate, phonemeCount: phonemes))

        // 2. Sustained flat monotone vowel drone for 3.2s past 1.6s expected duration -> FLAGGED
        let droneCount = Int(Double(rate) * 3.2)
        var drone = [Float](repeating: 0, count: droneCount)
        for i in 0..<droneCount {
            drone[i] = 0.22 * sin(Float(i) * 0.07)
        }
        XCTAssertTrue(
            PiperPhonemeEncoder.hasAbnormalTrailingRepetition(
                samples: drone, sampleRate: rate, phonemeCount: phonemes))

        // 3. Periodic 160ms stuttering bursts past expected duration -> FLAGGED
        let stutterCount = Int(Double(rate) * 3.6)
        var stutter = [Float](repeating: 0, count: stutterCount)
        let period = (rate * 160) / 1000
        let burst = (rate * 120) / 1000
        for i in 0..<stutterCount {
            let phase = i % period
            let env: Float = phase < burst ? 0.30 : 0.04
            stutter[i] = env * sin(Float(i) * 0.11)
        }
        XCTAssertTrue(
            PiperPhonemeEncoder.hasAbnormalTrailingRepetition(
                samples: stutter, sampleRate: rate, phonemeCount: phonemes))
    }

    func testSynthesizeSentenceWithGuardRetriesOnceDeterministicallyAndFailsClosed() throws {
        let rate = 22_050
        let base = NeuralInferenceParams(noiseScale: 0.667, lengthScale: 1.0, noiseW: 0.8)
        let normal = [Float](repeating: 0.1, count: rate)
        let runaway = [Float](repeating: 0.1, count: rate * 10)

        // Normal first attempt -> single call, no retry
        var seen: [NeuralInferenceParams] = []
        let ok = try PiperPhonemeEncoder.synthesizeSentenceWithGuard(
            sampleRate: rate, phonemeCount: 5, baseParams: base
        ) { params in
            seen.append(params)
            return normal
        }
        XCTAssertEqual(ok.count, normal.count)
        XCTAssertEqual(seen, [base])

        // Overrun on attempt 1 -> single deterministic retry (noiseScale = 0.333, noiseW = 0.0) succeeds
        seen.removeAll()
        let recovered = try PiperPhonemeEncoder.synthesizeSentenceWithGuard(
            sampleRate: rate, phonemeCount: 5, baseParams: base
        ) { params in
            seen.append(params)
            return seen.count == 1 ? runaway : normal
        }
        XCTAssertEqual(recovered.count, normal.count)
        XCTAssertEqual(
            seen,
            [
                base,
                NeuralInferenceParams(
                    noiseScale: PiperPhonemeEncoder.retryNoiseScale,
                    lengthScale: base.lengthScale,
                    noiseW: PiperPhonemeEncoder.retryNoiseW)
            ])

        // Persistent overrun on both attempts -> fails closed with durationBoundExceeded
        seen.removeAll()
        XCTAssertThrowsError(
            try PiperPhonemeEncoder.synthesizeSentenceWithGuard(
                sampleRate: rate, phonemeCount: 5, baseParams: base
            ) { params in
                seen.append(params)
                return runaway
            }
        ) { error in
            XCTAssertEqual(error as? PiperSynthesisGuardError, .durationBoundExceeded)
        }
        XCTAssertEqual(seen.count, 2)
    }
}
