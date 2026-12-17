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
}
