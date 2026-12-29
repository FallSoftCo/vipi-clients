import Foundation
import XCTest

@testable import VipiCore

final class PronunciationAcousticFeatureVectorsTests: XCTestCase {
    private struct FixtureRoot: Decodable {
        let version: Int
        let sampleRate: Int
        let featureDim: Int
        let fbankBins: Int
        let cases: [FixtureCase]

        private enum CodingKeys: String, CodingKey {
            case version
            case sampleRate = "sample_rate"
            case featureDim = "feature_dim"
            case fbankBins = "fbank_bins"
            case cases
        }
    }

    private struct FixtureCase: Decodable {
        let id: String
        let generator: String
        let numSamples: Int
        let expectedFrames: Int
        let fbankMean: Double
        let fbankStd: Double
        let sampledFrames: [SampledFrame]

        private enum CodingKeys: String, CodingKey {
            case id
            case generator
            case numSamples = "num_samples"
            case expectedFrames = "expected_frames"
            case fbankMean = "fbank_mean"
            case fbankStd = "fbank_std"
            case sampledFrames = "sampled_frames"
        }
    }

    private struct SampledFrame: Decodable {
        let frameIndex: Int
        let fbank80: [Double]
        let prosody5: [Double]

        private enum CodingKeys: String, CodingKey {
            case frameIndex = "frame_index"
            case fbank80 = "fbank_80"
            case prosody5 = "prosody_5"
        }
    }

    private func loadFixture() throws -> FixtureRoot {
        let thisFile = URL(fileURLWithPath: #filePath)
        let repoRoot =
            thisFile
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let fixtureURL = repoRoot.appendingPathComponent("qa/protocol/pronunciation-features-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try JSONDecoder().decode(FixtureRoot.self, from: data)
    }

    private func generateWaveform(generator: String, numSamples: Int) -> [Float] {
        let sr = 16_000.0
        switch generator {
        case "rising_chirp_180_250_hz":
            let dur = Double(numSamples) / sr
            return (0..<numSamples).map { i in
                let t = Double(i) / sr
                let phase = 2.0 * Double.pi * (180.0 * t + 0.5 * 70.0 / dur * t * t)
                let sig =
                    0.35 * sin(phase) + 0.22 * sin(2.0 * phase) + 0.14 * sin(3.0 * phase)
                    + 0.08 * sin(4.0 * phase)
                let env = min(1.0, min(Double(i) / 320.0, Double(numSamples - 1 - i) / 320.0))
                return Float(sig * env)
            }
        case "steady_harmonics_220_hz":
            return (0..<numSamples).map { i in
                let t = Double(i) / sr
                let sig =
                    0.30 * sin(2.0 * Double.pi * 220.0 * t)
                    + 0.25 * sin(2.0 * Double.pi * 440.0 * t + 0.3)
                    + 0.18 * sin(2.0 * Double.pi * 660.0 * t + 0.7)
                    + 0.12 * sin(2.0 * Double.pi * 1100.0 * t)
                    + 0.06 * sin(2.0 * Double.pi * 2420.0 * t)
                let env = min(1.0, min(Double(i) / 240.0, Double(numSamples - 1 - i) / 240.0))
                return Float(sig * env)
            }
        case "zero_pcm":
            return [Float](repeating: 0, count: numSamples)
        default:
            XCTFail("Unknown generator: \(generator)")
            return []
        }
    }

    func testMatchesCanonicalTrainingFeatureVectors() throws {
        let root = try loadFixture()
        XCTAssertEqual(root.cases.count, 3)

        for item in root.cases {
            let wav = generateWaveform(generator: item.generator, numSamples: item.numSamples)
            let mat = PronunciationAcousticFeatureCore.extract85Dim(samples16k: wav)
            XCTAssertEqual(mat.frames, item.expectedFrames, "Frame count mismatch for \(item.id)")
            XCTAssertEqual(mat.featureDim, 85)

            var sum = 0.0
            let count = mat.frames * 80
            for f in 0..<mat.frames {
                for b in 0..<80 { sum += Double(mat.valueAt(frame: f, dim: b)) }
            }
            let mean = sum / Double(count)
            var sq = 0.0
            for f in 0..<mat.frames {
                for b in 0..<80 {
                    let d = Double(mat.valueAt(frame: f, dim: b)) - mean
                    sq += d * d
                }
            }
            let std = sqrt(sq / Double(count))
            XCTAssertEqual(mean, item.fbankMean, accuracy: 0.03, "\(item.id) fbank_mean")
            XCTAssertEqual(std, item.fbankStd, accuracy: 0.03, "\(item.id) fbank_std")

            for sf in item.sampledFrames {
                for b in 0..<80 {
                    XCTAssertEqual(
                        Double(mat.valueAt(frame: sf.frameIndex, dim: b)),
                        sf.fbank80[b],
                        accuracy: 0.05,
                        "\(item.id) f=\(sf.frameIndex) bin=\(b)"
                    )
                }
                for p in 0..<5 {
                    XCTAssertEqual(
                        Double(mat.valueAt(frame: sf.frameIndex, dim: 80 + p)),
                        sf.prosody5[p],
                        accuracy: 0.03,
                        "\(item.id) f=\(sf.frameIndex) pros=\(p)"
                    )
                }
            }
        }
    }

    func testResamples48kAudioTo16kCleanly() {
        let sr48 = 48_000
        let input = (0..<(sr48 / 2)).map { i in Float(sin(2.0 * Double.pi * 220.0 * Double(i) / Double(sr48))) }
        let resampled = PronunciationAcousticFeatureCore.resampleTo16k(samples: input, sourceSampleRate: sr48)
        XCTAssertEqual(resampled.count, 8_000)
        let mat = PronunciationAcousticFeatureCore.extract85Dim(samples16k: resampled)
        XCTAssertEqual(mat.frames, 50)
        XCTAssertGreaterThan(mat.valueAt(frame: 25, dim: 82), 0.9)
    }
}
