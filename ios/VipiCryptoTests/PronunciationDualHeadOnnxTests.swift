import Foundation
import VipiCore
import XCTest

@testable import Vipi

final class PronunciationDualHeadOnnxTests: XCTestCase {
    func testBlocksLoadInExtensionAndRejectsCorruptPack() async throws {
        let wav = [Float](repeating: 0.1, count: 1600)
        let runner = PronunciationDualHeadOnnx()

        // 1. Hard NSE block
        do {
            _ = try await runner.analyze(samples: wav, isNotificationServiceExtension: true)
            XCTFail("Expected NSE load block")
        } catch let error as DualHeadPronunciationError {
            XCTAssertEqual(error, .blockedInExtension)
        }

        // 2. Tampered SHA-256 rejected before ONNX Runtime load
        let tmpDir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "dualhead-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tmpDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tmpDir) }

        let modelURL = tmpDir.appendingPathComponent("model.onnx")
        let tokensURL = tmpDir.appendingPathComponent("tokens.txt")
        try Data([1, 2, 3, 4]).write(to: modelURL)
        try "<blk>\na\nb\n".write(to: tokensURL, atomically: true, encoding: .utf8)

        let actualSha = try XCTUnwrap(PronunciationDualHeadOnnx.computeSha256Hex(url: modelURL))
        let goodPack = DualHeadPackFiles(
            id: "v1", modelURL: modelURL, tokensURL: tokensURL,
            expectedSha256: actualSha, expectedBytes: 4)
        XCTAssertTrue(PronunciationDualHeadOnnx.verifyPackFile(goodPack))

        let badShaPack = DualHeadPackFiles(
            id: "v1", modelURL: modelURL, tokensURL: tokensURL,
            expectedSha256: String(repeating: "0", count: 64), expectedBytes: 4)
        XCTAssertFalse(PronunciationDualHeadOnnx.verifyPackFile(badShaPack))

        do {
            _ = try await runner.analyze(
                samples: wav,
                isNotificationServiceExtension: false,
                packOverride: badShaPack
            )
            XCTFail("Expected corruptPack error")
        } catch let error as DualHeadPronunciationError {
            XCTAssertEqual(error, .corruptPack)
        }
    }

    func testParsesBothSingleColumnAndKaldiTokenIdFormats() {
        XCTAssertEqual(
            PronunciationDualHeadOnnx.parseTokens("<blk> 0\na 1\ntʃ 40\ndʱ 9\n"),
            ["<blk>", "a", "tʃ", "dʱ"]
        )
        XCTAssertEqual(
            PronunciationDualHeadOnnx.parseTokens("<blk>\na\nb\n"),
            ["<blk>", "a", "b"]
        )
    }

    func testDecodesProsodyHeadAndFusesVietnameseCreakyNgaContrast() throws {
        let creakyFrame = PronunciationDualHeadOnnx.decodeProsodyFrame([0.25, 0.5, -1.0, 3.0, -1.0, 4.0])
        XCTAssertEqual(creakyFrame.pitchSemitones, 3.0, accuracy: 1e-4)
        XCTAssertEqual(creakyFrame.pitchSlopeSemitones, 3.0, accuracy: 1e-4)
        XCTAssertGreaterThan(creakyFrame.creakyProb, 0.95)
        XCTAssertGreaterThan(creakyFrame.voicedProb, 0.95)

        let modalFrame = PronunciationDualHeadOnnx.decodeProsodyFrame([0.25, 0.5, 3.0, -2.0, -2.0, 4.0])
        XCTAssertGreaterThan(modalFrame.modalProb, 0.95)
        XCTAssertLessThan(modalFrame.creakyProb, 0.05)

        let tokens = ["<blk>", "m", "a"]
        let tokenToID = ["<blk>": 0, "m": 1, "a": 2]
        let logProbs: [[Double]] = [
            [-3.0, -0.05, -4.0],
            [-3.0, -0.05, -4.0],
            [-3.0, -4.0, -0.05],
            [-3.0, -4.0, -0.05]
        ]
        let nativeNgaSig = try XCTUnwrap(
            NativeClipSignatureCore.Signature(
                language: "vi",
                dialect: "vi-VN",
                phraseKey: "mã",
                ipaTokens: ["m", "a"],
                phoneBaselineLogProbs: [-0.2, -0.2],
                relativeDurationRatios: [1.0, 1.0],
                syllablePitchChao: [3.0, 5.0],
                phonationFlags: [.modal, .creaky]
            )
        )

        let creakyResult = PronunciationDualHeadOnnx.buildAnalysisResult(
            modelID: "vipi-pron-dualhead-v2",
            tokens: tokens,
            tokenToID: tokenToID,
            logProbs: logProbs,
            prosodyFrames: [modalFrame, modalFrame, creakyFrame, creakyFrame],
            inferenceMs: 11.4,
            targetTokens: ["m", "a"],
            nativeSignature: nativeNgaSig,
            toneSensitive: true,
            lengthSensitive: false
        )
        XCTAssertEqual(creakyResult.greedyIpaTokens, ["m", "a"])
        XCTAssertEqual(creakyResult.alignedPhones.count, 2)
        XCTAssertEqual(creakyResult.alignedPhones[0].verdict, .clear)
        XCTAssertEqual(creakyResult.alignedPhones[1].verdict, .clear)
        XCTAssertFalse(creakyResult.consumesImmersionQuota)

        let modalResult = PronunciationDualHeadOnnx.buildAnalysisResult(
            modelID: "vipi-pron-dualhead-v2",
            tokens: tokens,
            tokenToID: tokenToID,
            logProbs: logProbs,
            prosodyFrames: [modalFrame, modalFrame, modalFrame, modalFrame],
            inferenceMs: 11.4,
            targetTokens: ["m", "a"],
            nativeSignature: nativeNgaSig,
            toneSensitive: true,
            lengthSensitive: false
        )
        XCTAssertEqual(modalResult.alignedPhones[1].verdict, .checkPhonation)
    }

    func testRealOnnxRuntimeInferenceWhenPackProvisioned() async throws {
        // Exercises real onnxruntime_objc + 85-dim frontend + Head-A/Head-B on physical iPhone SE
        // whenever a verified Dual-Head ONNX pack is staged in Documents/dualhead-test-pack.
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
        let candidateDirs = [
            docs?.appendingPathComponent("dualhead-test-pack", isDirectory: true),
            PronunciationDualHeadOnnx.packDirectory()
        ].compactMap { $0 }
        guard let pack = candidateDirs.compactMap({ PronunciationDualHeadOnnx.installedPack(in: $0) }).first else {
            return
        }
        XCTAssertTrue(PronunciationDualHeadOnnx.isRuntimeAvailable)

        // Generate 0.5s rising harmonic tone (115 -> 160 Hz, clean single-octave fundamental)
        let sr = 16_000.0
        let n = 8_000
        let dur = Double(n) / sr
        let wav: [Float] = (0..<n).map { i in
            let t = Double(i) / sr
            let phase = 2.0 * Double.pi * (115.0 * t + 0.5 * 45.0 / dur * t * t)
            let sig = 0.35 * sin(phase) + 0.20 * sin(2.0 * phase) + 0.12 * sin(3.0 * phase)
            let env = min(1.0, min(Double(i) / 320.0, Double(n - 1 - i) / 320.0))
            return Float(sig * env)
        }

        let runner = PronunciationDualHeadOnnx()
        let result = try await runner.analyze(
            samples: wav,
            sampleRate: 16_000,
            targetTokens: ["a"],
            toneSensitive: true,
            packOverride: pack,
            nowMs: 100_000
        )
        XCTAssertGreaterThan(result.frameCount, 15)
        XCTAssertGreaterThan(result.vocabSize, 50)
        XCTAssertEqual(result.alignedPhones.count, 1)
        XCTAssertGreaterThan(result.meanVoicedProb, 0.5)
        XCTAssertGreaterThan(result.pitchSlopeSemitones, 1.5, "Rising tone should yield positive Head-B pitch slope")
        XCTAssertFalse(result.consumesImmersionQuota)

        // Verify 60s idle eviction guard
        let keptEarly = await runner.evictIfIdle(nowMs: 130_000)
        XCTAssertFalse(keptEarly)
        let evictedAfter60s = await runner.evictIfIdle(nowMs: 160_000)
        XCTAssertTrue(evictedAfter60s)
    }
}
