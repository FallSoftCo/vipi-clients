import AVFoundation
import CryptoKit
import Darwin
import Foundation
import Network
import VipiCore
import XCTest
@testable import Vipi

/// Real-hardware verification of Vipi's vendored `VipiBergamot.xcframework` (MPL-2.0 Bergamot +
/// Apache-2.0 CLD3 + BSD-3-Clause zstddeclib) alongside SPM Microsoft ONNX Runtime 1.20.0.
/// All synthesis writes exclusively to temporary WAV files — NEVER plays audible audio.
final class BergamotHardwareTests: XCTestCase {
    private static func physFootprintMiB() -> Double {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<integer_t>.size)
        let kr: kern_return_t = withUnsafeMutablePointer(to: &info) { ptr in
            ptr.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { intPtr in
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), intPtr, &count)
            }
        }
        guard kr == KERN_SUCCESS else { return -1 }
        return Double(info.phys_footprint) / (1024.0 * 1024.0)
    }

    func testLiveBunnyCdnDownloadAndRealArm64TranslationSwEsFrAndPivotAndUnload() async throws {
        XCTAssertTrue(BergamotNative.isSupported, "VipiBergamot must be supported on arm64 / arm64-simulator")
        #if !targetEnvironment(simulator)
        XCTAssertTrue(
            BergamotNative.hasDotProd,
            "ARMv8.2 SDOT (hw.optional.arm.FEAT_DotProd) patch must be active on physical Apple Silicon")
        #endif

        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-bergamot-hw-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempRoot) }

        let store = BergamotPackStore(
            baseURL: URL(string: BergamotCatalogParser.defaultCdnBaseUrl)!,
            storageRoot: tempRoot,
            allowLoopbackHTTP: false,
            requestTimeout: 60
        )
        let engine = BergamotTranslationEngine(
            store: store, maxLoadedModels: 2, workspaceMB: 96, idleUnloadDelay: .seconds(60))

        // 1. Live HTTPS catalog verification
        let catalog = try await store.fetchCatalog()
        XCTAssertEqual(catalog.languageCount, 64)
        XCTAssertEqual(catalog.packCount, 63)
        XCTAssertNotNil(catalog.language(for: "sw"))
        XCTAssertNotNil(catalog.language(for: "es"))
        XCTAssertNotNil(catalog.language(for: "fr"))
        XCTAssertNil(catalog.language(for: "ka"))

        let memBefore = Self.physFootprintMiB()

        // 2. Live HTTPS SHA-256-verified downloads + zstd decompression
        for code in ["sw", "es", "fr"] {
            XCTAssertFalse(store.isInstalled(code))
            try await store.ensureLanguageInstalled(code)
            XCTAssertTrue(store.isInstalled(code), "Pack \(code) should be installed after CDN download")
            let dirURL = tempRoot.appendingPathComponent(code, isDirectory: true)
            let values = try dirURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
            XCTAssertEqual(values.isExcludedFromBackup, true, "Pack \(code) must be excluded from iCloud backup")
        }

        // 3. Real arm64 neural translation: en -> sw & sw -> en (Swahili)
        let t0 = ContinuousClock.now
        let enToSwWater = try await engine.translate("I am drinking water now.", source: "en", target: "sw")
        let enToSwMorning = try await engine.translate(
            "Good morning! How are you doing today?", source: "en", target: "sw")
        let enToSwStation = try await engine.translate(
            "Where is the nearest train station?", source: "en", target: "sw")
        let swToEnWater = try await engine.translate("Ninakunywa maji sasa.", source: "sw", target: "en")
        let swToEnThanks = try await engine.translate("Asante sana kwa msaada wako.", source: "sw", target: "en")
        let swMs =
            Double(t0.duration(to: .now).components.seconds) * 1000.0
            + Double(t0.duration(to: .now).components.attoseconds) / 1e15

        XCTAssertTrue(enToSwWater.lowercased().contains("maji"), "Unexpected en->sw water: \(enToSwWater)")
        XCTAssertTrue(enToSwMorning.lowercased().contains("asubuhi"), "Unexpected en->sw morning: \(enToSwMorning)")
        XCTAssertFalse(enToSwStation.isEmpty)
        XCTAssertNotEqual(enToSwStation, "Where is the nearest train station?")
        XCTAssertTrue(swToEnWater.lowercased().contains("water"), "Unexpected sw->en water: \(swToEnWater)")
        XCTAssertTrue(swToEnThanks.lowercased().contains("thank"), "Unexpected sw->en thanks: \(swToEnThanks)")

        // 4. Real arm64 neural translation: en -> es & fr -> en & pivot es -> sw
        let enToEs = try await engine.translate(
            "Every message on this phone is translated completely offline without sending a single byte to the cloud.",
            source: "en", target: "es")
        let frToEn = try await engine.translate(
            "La traduction neuronale fonctionne entièrement hors ligne sur cet appareil.",
            source: "fr", target: "en")
        let esToSwPivot = try await engine.translate("Estoy bebiendo agua ahora.", source: "es", target: "sw")

        XCTAssertTrue(enToEs.lowercased().contains("nube"), "Unexpected en->es: \(enToEs)")
        XCTAssertTrue(frToEn.lowercased().contains("offline"), "Unexpected fr->en: \(frToEn)")
        XCTAssertTrue(esToSwPivot.lowercased().contains("maji"), "Unexpected es->sw pivot: \(esToSwPivot)")

        // 5. Literal guard verification (code span + URL + @handle preserved verbatim)
        let guarded = try await engine.translate(
            "Check `status` at https://vipi.app with @rafiki now.", source: "en", target: "sw")
        XCTAssertTrue(guarded.contains("`status`"), guarded)
        XCTAssertTrue(guarded.contains("https://vipi.app"), guarded)
        XCTAssertTrue(guarded.contains("@rafiki"), guarded)

        // 6. LRU-2 cap & full memory eviction verification
        let loadedBeforeEvict = await engine.loadedModelCount
        let memPeak = Self.physFootprintMiB()
        XCTAssertLessThanOrEqual(loadedBeforeEvict, 2, "LRU-2 cap must keep at most 2 models resident")
        XCTAssertGreaterThan(loadedBeforeEvict, 0)

        await engine.evictAll()
        let loadedAfterEvict = await engine.loadedModelCount
        let memAfter = Self.physFootprintMiB()
        XCTAssertEqual(loadedAfterEvict, 0)

        print(
            "[BergamotHardwareTests] PASS hasDotProd=\(BergamotNative.hasDotProd) "
                + "sw_5x_ms=\(String(format: "%.1f", swMs)) "
                + "en->sw='\(enToSwWater)' sw->en='\(swToEnWater)' "
                + "en->es='\(enToEs)' fr->en='\(frToEn)' es->sw='\(esToSwPivot)' "
                + "phys_mib(before=\(String(format: "%.1f", memBefore)), "
                + "peak=\(String(format: "%.1f", memPeak)), after=\(String(format: "%.1f", memAfter)))")
    }

    @MainActor func testRealCld3LanguageDetectionOnDevice() async throws {
        let detector = MessageLanguage()

        // Languages where Apple NLLanguageRecognizer is blind and CLD3 prevents misrouting
        let sw = try await detector.identify("Habari za asubuhi rafiki yangu, unaendeleaje leo?")
        XCTAssertEqual(sw, "sw")

        let tl = try await detector.identify("Magandang umaga kaibigan, kumusta ka na ngayon?")
        XCTAssertEqual(tl, "tl")

        let af = try await detector.identify("Goeie môre my vriend, hoe gaan dit vandag met jou?")
        XCTAssertEqual(af, "af")

        // Major languages
        let en = try await detector.identify("Good morning my friend, how are you today?")
        XCTAssertEqual(en, "en")
        let es = try await detector.identify("¡Buenos días amigo! ¿Cómo estás hoy?")
        XCTAssertEqual(es, "es")
        let fr = try await detector.identify("Bonjour mon ami, comment allez-vous aujourd'hui ?")
        XCTAssertEqual(fr, "fr")

        // Uyghur script heuristic
        let ug = try await detector.identify("ياخشىمۇسىز، بۈگۈن ھاۋا ناھايىتى ياخشى ئىكەن.")
        XCTAssertEqual(ug, "ug")

        // Romanized -Latn hypotheses (raw CLD3 + RomanizedScriptShield)
        let hiText = "Main kal shaam ko tumse milne aaunga, kya tum ghar par rahoge bhai?"
        let hiRaw = await detector.identifyRawHypotheses(hiText)
        XCTAssertTrue(
            hiRaw.contains(where: { $0.0 == "hi-Latn" && $0.1 >= 0.80 }),
            "Expected hi-Latn in CLD3 raw hypotheses: \(hiRaw)")
        let hiId = try await detector.identify(hiText)
        XCTAssertNil(hiId)

        let ruText = "Privet, kak tvoi dela? Chto novogo proishodit u tebya segodnya vecherom?"
        let ruRaw = await detector.identifyRawHypotheses(ruText)
        XCTAssertTrue(
            ruRaw.contains(where: { $0.0 == "ru-Latn" && $0.1 >= 0.80 }),
            "Expected ru-Latn in CLD3 raw hypotheses: \(ruRaw)")
        let ruId = try await detector.identify(ruText)
        XCTAssertNil(ruId)

        let elRaw = await detector.identifyRawHypotheses(
            "Kalimera file mou, ti kaneis simera? Pame gia kafe meta ti douleia?")
        XCTAssertTrue(
            elRaw.contains(where: { $0.0 == "el-Latn" && $0.1 >= 0.80 }),
            "Expected el-Latn in CLD3 raw hypotheses: \(elRaw)")
    }

    func testOnnxRuntimePiperSwahiliCoexistsWithVipiBergamotMuted() async throws {
        XCTAssertTrue(NeuralSpeech.isRuntimeAvailable, "SPM onnxruntime_objc must be linked in Vipi")
        XCTAssertTrue(BergamotNative.isSupported, "VipiBergamot must coexist with onnxruntime_objc")

        // Verify CLD3 executes right before ONNX Runtime initialization
        let cld = BergamotNative.identifyCLD3("Habari za asubuhi rafiki yangu", maxResults: 3)
        XCTAssertEqual(cld.first?.language, "sw")

        let swSpec = try XCTUnwrap(NeuralVoiceCatalog.shared.voice(for: "sw"))
        let voiceDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-ort-bergamot-coexist-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: voiceDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: voiceDir) }

        let storage = NeuralVoiceStorage(catalog: .shared, baseDirectory: voiceDir)
        if storage.installedFiles(for: "sw") == nil {
            let downloader = VerifiedVoiceDownloader()
            let onnxTmp = voiceDir.appendingPathComponent("sw.onnx.tmp")
            let cfgTmp = voiceDir.appendingPathComponent("sw.onnx.json.tmp")
            try await downloader.downloadFile(
                from: try XCTUnwrap(swSpec.onnxURL),
                to: onnxTmp,
                expectedBytes: swSpec.onnxBytes,
                expectedSha256: swSpec.onnxSha256,
                onBytes: { _ in }
            )
            try await downloader.downloadFile(
                from: try XCTUnwrap(swSpec.configURL),
                to: cfgTmp,
                expectedBytes: swSpec.configBytes,
                expectedSha256: swSpec.configSha256,
                onBytes: { _ in }
            )
            let targetDir = try storage.voiceDirectory(for: swSpec)
            try FileManager.default.createDirectory(at: targetDir, withIntermediateDirectories: true)
            try storage.publishVerifiedFile(
                from: onnxTmp, to: targetDir.appendingPathComponent(NeuralVoiceStorage.modelFileName))
            try storage.publishVerifiedFile(
                from: cfgTmp, to: targetDir.appendingPathComponent(NeuralVoiceStorage.configFileName))
            try storage.writeVerifiedMarker(for: swSpec, in: targetDir)
        }

        // Synthesize Swahili PCM directly to temp WAV file (100% muted — zero audio playback!)
        let synth = NeuralSpeech(storage: storage)
        defer { synth.clear() }
        let wavURL = voiceDir.appendingPathComponent("sw-coexist.wav")
        let rendered = try await synth.render("Habari za asubuhi!", language: "sw", to: wavURL)
        XCTAssertGreaterThan(rendered.milliseconds, 300.0)

        let audioFile = try AVAudioFile(forReading: wavURL)
        let frames = AVAudioFrameCount(audioFile.length)
        XCTAssertGreaterThan(frames, 4_000)
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: audioFile.processingFormat, frameCapacity: frames))
        try audioFile.read(into: buffer)
        let channel = try XCTUnwrap(buffer.floatChannelData?[0])
        var sumSq = 0.0
        for i in 0..<Int(buffer.frameLength) {
            let s = Double(channel[i])
            XCTAssertTrue(s.isFinite)
            sumSq += s * s
        }
        let rms = sqrt(sumSq / Double(buffer.frameLength))
        XCTAssertGreaterThan(rms, 0.001, "Expected non-silent Piper Swahili PCM audio")

        // Verify VipiBergamot CLD3 still works cleanly after ORT inference
        let cldAfter = BergamotNative.identifyCLD3("Asante sana kwa msaada wako, rafiki yangu.", maxResults: 3)
        XCTAssertEqual(cldAfter.first?.language, "sw")
        print(
            "[BergamotHardwareTests] ORT+Bergamot coexist PASS wav_frames=\(frames) "
                + "duration_ms=\(String(format: "%.1f", rendered.milliseconds)) "
                + "rms=\(String(format: "%.4f", rms))")
    }

    func testBergamotPackStoreRejectsInsecureUrlsTraversalAndSha256Tamper() async throws {
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-bergamot-sec-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempRoot) }

        let prodStore = BergamotPackStore(storageRoot: tempRoot, allowLoopbackHTTP: false)
        XCTAssertThrowsError(try prodStore.resolvedURL(relativePath: "../etc/passwd"))
        XCTAssertThrowsError(try prodStore.resolvedURL(relativePath: "https://evil.example/model.zst"))
        let httpURL = URL(string: "http://voices.mambovipi.app/models/bergamot/v1/catalog-v1.json")!
        let httpsURL = URL(string: "https://voices.mambovipi.app/models/bergamot/v1/catalog-v1.json")!
        XCTAssertFalse(prodStore.isAllowedURL(httpURL))
        XCTAssertTrue(prodStore.isAllowedURL(httpsURL))

        // Real loopback HTTP server returning tampered payload (wrong SHA-256)
        let listener = try NWListener(using: .tcp, on: .any)
        let queue = DispatchQueue(label: "co.fallsoft.vipi.bergamot-sec-test")
        let fakeSha = String(repeating: "a", count: 64)
        let tamperedBody = Data(repeating: 0x42, count: 64)
        final class OnceResume: @unchecked Sendable {
            private let lock = NSLock()
            private var done = false
            func tryAcquire() -> Bool {
                lock.withLock {
                    guard !done else { return false }
                    done = true
                    return true
                }
            }
        }
        let once = OnceResume()
        let port: UInt16 = try await withCheckedThrowingContinuation { cont in
            listener.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    if let p = listener.port?.rawValue, once.tryAcquire() {
                        cont.resume(returning: p)
                    }
                case .failed(let err):
                    if once.tryAcquire() {
                        cont.resume(throwing: err)
                    }
                default:
                    break
                }
            }
            listener.newConnectionHandler = { conn in
                conn.start(queue: queue)
                conn.receive(minimumIncompleteLength: 1, maximumLength: 8192) { data, _, _, _ in
                    let reqStr = String(decoding: data ?? Data(), as: UTF8.self)
                    let body: Data
                    let ctype: String
                    if reqStr.contains("catalog-v1.json") {
                        let p = listener.port?.rawValue ?? 0
                        let json = """
                            {
                              "schema": "vipi-bergamot-cdn-catalog-1",
                              "generated_at": "2026-12-17T00:00:00Z",
                              "cdn_base_url": "http://127.0.0.1:\(p)",
                              "cdn_prefix": "models/bergamot/v1",
                              "pivot_language": "en",
                              "languages": [{
                                "vipi_code": "sw", "name_en": "Swahili", "pack_name": "bergamot_sw",
                                "license": "CC-BY-4.0", "source_provider": "test",
                                "directions": {
                                  "en_to_xx": {
                                    "source": "en", "target": "sw", "version": "1", "architecture": "tiny", "license": "CC-BY-4.0",
                                    "files": [
                                      {"file_type": "model", "name": "m.bin", "path": "models/bergamot/v1/sw/en_to_xx/m.zst", "compressed_bytes": 64, "compressed_sha256": "\(fakeSha)", "decompressed_bytes": 64, "decompressed_sha256": "\(fakeSha)"},
                                      {"file_type": "vocab", "name": "v.spm", "path": "models/bergamot/v1/sw/en_to_xx/v.zst", "compressed_bytes": 64, "compressed_sha256": "\(fakeSha)", "decompressed_bytes": 64, "decompressed_sha256": "\(fakeSha)"}
                                    ]
                                  },
                                  "xx_to_en": {
                                    "source": "sw", "target": "en", "version": "1", "architecture": "tiny", "license": "CC-BY-4.0",
                                    "files": [
                                      {"file_type": "model", "name": "m.bin", "path": "models/bergamot/v1/sw/xx_to_en/m.zst", "compressed_bytes": 64, "compressed_sha256": "\(fakeSha)", "decompressed_bytes": 64, "decompressed_sha256": "\(fakeSha)"},
                                      {"file_type": "vocab", "name": "v.spm", "path": "models/bergamot/v1/sw/xx_to_en/v.zst", "compressed_bytes": 64, "compressed_sha256": "\(fakeSha)", "decompressed_bytes": 64, "decompressed_sha256": "\(fakeSha)"}
                                    ]
                                  }
                                }
                              }]
                            }
                            """
                        body = Data(json.utf8)
                        ctype = "application/json"
                    } else {
                        body = tamperedBody
                        ctype = "application/octet-stream"
                    }
                    let head =
                        "HTTP/1.1 200 OK\r\nContent-Type: \(ctype)\r\n"
                        + "Content-Length: \(body.count)\r\nConnection: close\r\n\r\n"
                    var wire = Data(head.utf8)
                    wire.append(body)
                    conn.send(content: wire, isComplete: true, completion: .contentProcessed { _ in conn.cancel() })
                }
            }
            listener.start(queue: queue)
        }
        defer { listener.cancel() }

        let localStore = BergamotPackStore(
            baseURL: URL(string: "http://127.0.0.1:\(port)")!,
            storageRoot: tempRoot,
            allowLoopbackHTTP: true
        )
        do {
            try await localStore.ensureLanguageInstalled("sw")
            XCTFail("Expected checksumMismatch on tampered payload")
        } catch let err as BergamotPackError {
            XCTAssertEqual(err, .checksumMismatch)
        }
        XCTAssertFalse(localStore.isInstalled("sw"))
        let leftover = try FileManager.default.contentsOfDirectory(atPath: tempRoot.path)
        XCTAssertTrue(leftover.isEmpty, "Failed download must leave zero partial files: \(leftover)")
    }
}
