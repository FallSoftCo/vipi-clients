import CryptoKit
import Foundation
import Network
import os
import VipiCore
import XCTest

@testable import Vipi

private final class PronV3LoopbackServer: @unchecked Sendable {
    private let listener: NWListener
    private let queue = DispatchQueue(label: "co.fallsoft.vipi.pron-v3-loopback")
    private let state = OSAllocatedUnfairLock(initialState: State())

    private struct State {
        var routes: [String: Data] = [:]
        var started = false
        var connections: [NWConnection] = []
    }

    init(routes: [String: Data]) throws {
        listener = try NWListener(using: .tcp, on: .any)
        state.withLock { $0.routes = routes }
    }

    func setRoute(_ path: String, body: Data) {
        state.withLock { $0.routes[path] = body }
    }

    func start() async throws -> URL {
        let port: UInt16 = try await withCheckedThrowingContinuation { cont in
            listener.stateUpdateHandler = { [weak self] st in
                guard let self else { return }
                switch st {
                case .ready:
                    let go = self.state.withLock { s -> Bool in
                        guard !s.started else { return false }
                        s.started = true
                        return true
                    }
                    if go, let p = self.listener.port?.rawValue { cont.resume(returning: p) }
                case .failed(let err):
                    let go = self.state.withLock { s -> Bool in
                        guard !s.started else { return false }
                        s.started = true
                        return true
                    }
                    if go { cont.resume(throwing: err) }
                default: break
                }
            }
            listener.newConnectionHandler = { [weak self] conn in self?.handle(conn) }
            listener.start(queue: queue)
        }
        return URL(string: "http://127.0.0.1:\(port)")!
    }

    func stop() {
        let conns = state.withLock { s -> [NWConnection] in
            let all = s.connections
            s.connections.removeAll()
            return all
        }
        for c in conns { c.cancel() }
        listener.cancel()
    }

    private func handle(_ conn: NWConnection) {
        state.withLock { $0.connections.append(conn) }
        conn.start(queue: queue)
        conn.receive(minimumIncompleteLength: 1, maximumLength: 8192) { [weak self] data, _, _, _ in
            guard let self, let data, let req = String(data: data, encoding: .utf8) else {
                conn.cancel()
                return
            }
            let path =
                req.split(separator: "\r\n").first?.split(separator: " ").dropFirst().first.map(String.init) ?? ""
            let body = self.state.withLock { $0.routes[path] }
            let resp: Data
            if let body {
                let head =
                    "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: \(body.count)\r\nConnection: close\r\n\r\n"
                resp = Data(head.utf8) + body
            } else {
                resp = Data("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".utf8)
            }
            conn.send(content: resp, completion: .contentProcessed { _ in conn.cancel() })
        }
    }
}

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

        let missingShaPack = DualHeadPackFiles(
            id: "v1", modelURL: modelURL, tokensURL: tokensURL,
            expectedSha256: nil, expectedBytes: 4)
        XCTAssertFalse(PronunciationDualHeadOnnx.verifyPackFile(missingShaPack))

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

        // Verify single-pass encodeRaw (Head-D 64-dim clip_embed) + real Head-C ONNX on Apple Silicon
        let rawPass = try await runner.encodeRaw(
            samples: wav,
            sampleRate: 16_000,
            packOverride: pack,
            nowMs: 200_000
        )
        XCTAssertGreaterThan(rawPass.logProbs.count, 15)
        XCTAssertEqual(rawPass.logProbs.count, rawPass.rawProsody.count)
        XCTAssertEqual(rawPass.clipEmbed.count, rawPass.logProbs.count)
        XCTAssertEqual(rawPass.clipEmbed.first?.count, PronunciationV3Core.headDEmbedDim)

        let packDir = pack.modelURL.deletingLastPathComponent()
        let headCFileExists = FileManager.default.fileExists(
            atPath: packDir.appendingPathComponent("headc.onnx").path)
        let hcPack = PronunciationHeadCOnnx.installedPack(in: packDir)
        if headCFileExists {
            XCTAssertNotNil(hcPack, "Staged headc.onnx pack must load when present alongside model.onnx")
        }
        if let hcPack {
            let tid = rawPass.tokenToID["a"] ?? 1
            let batch = PronunciationV3Core.buildHeadCFeatures(
                logProbs: rawPass.logProbs,
                prosody: rawPass.rawProsody,
                clipEmbed: rawPass.clipEmbed,
                xRms: rawPass.xRms,
                targetGroups: [[tid]],
                wordInitialFlags: [true]
            )
            let hcRunner = PronunciationHeadCOnnx()
            let scores = try await hcRunner.score(batch: batch, packOverride: hcPack, nowMs: 200_000)
            let unwrapped = try XCTUnwrap(scores)
            XCTAssertEqual(unwrapped.phoneAccuracy.count, 1)
            XCTAssertGreaterThanOrEqual(unwrapped.phoneAccuracy[0], 0.0)
            XCTAssertLessThanOrEqual(unwrapped.phoneAccuracy[0], 2.0)
            XCTAssertGreaterThanOrEqual(unwrapped.sentenceTotal, 0.0)
            XCTAssertLessThanOrEqual(unwrapped.sentenceTotal, 10.0)

            // Fail-closed NSE & tampered SHA-256 guards
            let blockedNse = try await hcRunner.score(
                batch: batch, isNotificationServiceExtension: true, packOverride: hcPack)
            XCTAssertNil(blockedNse)
            let badPack = HeadCPackFiles(
                id: hcPack.id, modelURL: hcPack.modelURL,
                expectedSha256: String(repeating: "0", count: 64), expectedBytes: hcPack.expectedBytes
            )
            let blockedTamper = try await hcRunner.score(batch: batch, packOverride: badPack)
            XCTAssertNil(blockedTamper)
            hcRunner.clear()
        }
    }

    @MainActor
    func testPackStoreAtomicInstallTamperKillAndWipe() async throws {
        func sha256Hex(_ data: Data) -> String {
            SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
        }

        let tokensData = Data("<blk>\na\nɾ\nr\n".utf8)
        let headCData = Data(repeating: 0x43, count: 64)
        let modelData = Data(repeating: 0x4D, count: 128)
        var tamperedModel = modelData
        tamperedModel[0] ^= 0xFF

        let spec = PronunciationPackStore.UniversalV3Spec(
            id: "test-dualhead-v3",
            headCID: "test-headc-v3",
            dualHeadPath: "dualhead.onnx",
            dualHeadBytes: Int64(modelData.count),
            dualHeadSha256: sha256Hex(modelData),
            headCPath: "headc.onnx",
            headCBytes: Int64(headCData.count),
            headCSha256: sha256Hex(headCData),
            tokensPath: "tokens.txt",
            tokensBytes: Int64(tokensData.count),
            tokensSha256: sha256Hex(tokensData)
        )

        let server = try PronV3LoopbackServer(routes: [
            "/pron-v3/tokens.txt": tokensData,
            "/pron-v3/headc.onnx": headCData,
            "/pron-v3/dualhead.onnx": tamperedModel
        ])
        defer { server.stop() }
        let rootURL = try await server.start()
        let baseURL = rootURL.appendingPathComponent("pron-v3")

        let tmpRoot = FileManager.default.temporaryDirectory.appendingPathComponent(
            "pron-pack-store-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tmpRoot) }

        let store = PronunciationPackStore(
            baseURL: baseURL, storageRoot: tmpRoot, spec: spec, allowLoopbackHTTP: true)

        // 1. 1-byte tampered payload must fail closed with zero published or leftover files
        do {
            _ = try await store.ensureInstalled(allowCellular: true)
            XCTFail("Expected tampered model download to throw")
        } catch {
            // Expected
        }
        XCTAssertFalse(store.isInstalled)
        XCTAssertFalse(PronunciationPackStore.checkInstalled(in: tmpRoot, spec: spec))
        let afterTamper = (try? FileManager.default.contentsOfDirectory(atPath: tmpRoot.path)) ?? []
        XCTAssertTrue(afterTamper.isEmpty, "Tampered install must leave zero files: \(afterTamper)")

        // 2. Valid 3-file loopback download publishes atomically and verifies both ONNX packs
        server.setRoute("/pron-v3/dualhead.onnx", body: modelData)
        let installed = try await store.ensureInstalled(allowCellular: true)
        XCTAssertTrue(installed)
        XCTAssertTrue(store.isInstalled)
        XCTAssertTrue(PronunciationPackStore.checkInstalled(in: tmpRoot, spec: spec))
        let dhPack = try XCTUnwrap(PronunciationDualHeadOnnx.installedPack(in: tmpRoot))
        XCTAssertTrue(PronunciationDualHeadOnnx.verifyPackFile(dhPack))
        let hcPack = try XCTUnwrap(PronunciationHeadCOnnx.installedPack(in: tmpRoot))
        XCTAssertTrue(PronunciationHeadCOnnx.verifyPackFile(hcPack))

        // 3. Account deletion wipe removes all files with zero residue
        store.resetForAccountDeletion()
        XCTAssertFalse(store.isInstalled)
        XCTAssertFalse(FileManager.default.fileExists(atPath: tmpRoot.path))
    }
}
