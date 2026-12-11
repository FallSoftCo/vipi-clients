import AVFoundation
import CryptoKit
import Foundation
import VipiCore
import XCTest
@testable import Vipi

private final class MockNeuralVoiceURLProtocol: URLProtocol, @unchecked Sendable {
    private static let lock = NSLock()
    private nonisolated(unsafe) static var handler: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data, URL?))?

    static func setHandler(_ next: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data, URL?))?) {
        lock.lock()
        handler = next
        lock.unlock()
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        Self.lock.lock()
        let active = Self.handler
        Self.lock.unlock()
        guard let active else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }
        do {
            let (response, data, redirectURL) = try active(request)
            if let redirectURL {
                var redirected = request
                redirected.url = redirectURL
                client?.urlProtocol(self, wasRedirectedTo: redirected, redirectResponse: response)
                return
            }
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            if !data.isEmpty {
                client?.urlProtocol(self, didLoad: data)
            }
            client?.urlProtocolDidFinishLoading(self)
        } catch {
            client?.urlProtocol(self, didFailWithError: error)
        }
    }

    override func stopLoading() {}
}

final class NeuralSpeechTests: XCTestCase {
    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    func testBundledNeuralVoiceCatalogLoadsSwahiliAndCanonicalCodes() {
        XCTAssertTrue(NeuralSpeech.isRuntimeAvailable, "onnxruntime-objc should be linked in Vipi")
        let catalog = NeuralVoiceCatalog.shared
        XCTAssertGreaterThanOrEqual(catalog.all.count, 52)
        let swahili = catalog.voice(for: "sw")
        XCTAssertNotNil(swahili)
        XCTAssertEqual(swahili?.id, "sw_CD-lanfrica-medium")
        XCTAssertEqual(swahili?.onnxURL?.scheme, "https")
        XCTAssertEqual(swahili?.configURL?.scheme, "https")
        XCTAssertEqual(catalog.voice(for: "nb")?.language, "no")
        XCTAssertEqual(catalog.voice(for: "en_US")?.language, "en")
        for code in ["zh", "hi", "tr", "hr", "gl", "ht", "be", "eo", "ga", "ka", "mk", "mt"] {
            XCTAssertNotNil(catalog.voice(for: code), "Missing neural voice for \(code)")
        }
    }

    func testCatalogParsesCustomBaseURLAndRejectsInsecureEntries() throws {
        let sha = String(repeating: "a", count: 64)
        let validJSON = """
            {
              "version": 1,
              "defaultBaseUrl": "https://huggingface.co/rhasspy/piper-voices/resolve/main/",
              "voices": [
                {
                  "language": "sw",
                  "id": "sw_CD-lanfrica-medium",
                  "espeakVoice": "sw",
                  "sampleRate": 22050,
                  "speakerId": 2,
                  "baseUrl": "https://mirror.example.com/voices",
                  "onnxPath": "sw/model.onnx",
                  "onnxBytes": 63221984,
                  "onnxSha256": "\(sha)",
                  "configPath": "sw/model.onnx.json",
                  "configBytes": 6135,
                  "configSha256": "\(sha)",
                  "license": "CC-BY 4.0"
                }
              ]
            }
            """
        let catalog = try NeuralVoiceCatalog.load(from: Data(validJSON.utf8))
        let spec = try XCTUnwrap(catalog.voice(for: "sw-KE"))
        XCTAssertEqual(spec.speakerId, 2)
        XCTAssertEqual(spec.onnxURL?.absoluteString, "https://mirror.example.com/voices/sw/model.onnx")
        XCTAssertEqual(spec.configURL?.absoluteString, "https://mirror.example.com/voices/sw/model.onnx.json")
        XCTAssertEqual(spec.totalBytes, 63_228_119)
        XCTAssertEqual(spec.approximateMegabytes, 63)

        let insecureJSON = validJSON.replacingOccurrences(
            of: "https://mirror.example.com", with: "http://mirror.example.com")
        XCTAssertThrowsError(try NeuralVoiceCatalog.load(from: Data(insecureJSON.utf8)))
    }

    @MainActor
    func testVerifiedDownloadPublishesAtomicallyAndRejectsDowngradeOrCorruption() async throws {
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-neural-store-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
        defer {
            MockNeuralVoiceURLProtocol.setHandler(nil)
            try? FileManager.default.removeItem(at: tempRoot)
        }

        let modelBytes = Data("fake-onnx-model-bytes-for-test".utf8)
        let configJSON =
            #"{"audio":{"sample_rate":22050},"espeak":{"voice":"sw"},"#
            + #""phoneme_id_map":{"_":[0],"^":[1],"$":[2],"a":[14]}}"#
        let configBytes = Data(configJSON.utf8)
        let spec = NeuralVoiceSpec(
            language: "sw",
            id: "sw_CD-test-medium",
            espeakVoice: "sw",
            sampleRate: 22050,
            onnxPath: "sw/model.onnx",
            onnxBytes: Int64(modelBytes.count),
            onnxSha256: Self.sha256Hex(modelBytes),
            configPath: "sw/model.onnx.json",
            configBytes: Int64(configBytes.count),
            configSha256: Self.sha256Hex(configBytes),
            license: "CC-BY 4.0")
        let catalog = NeuralVoiceCatalog(voices: [spec])
        let storage = NeuralVoiceStorage(catalog: catalog, baseDirectory: tempRoot)

        let sessionConfig = URLSessionConfiguration.ephemeral
        sessionConfig.protocolClasses = [MockNeuralVoiceURLProtocol.self]
        let downloader = VerifiedVoiceDownloader(configuration: sessionConfig)

        // 1. HTTPS -> HTTP downgrade redirect must be rejected.
        let badTemp = tempRoot.appendingPathComponent("downgrade.partial")
        MockNeuralVoiceURLProtocol.setHandler { request in
            let response = HTTPURLResponse(
                url: request.url!, statusCode: 302, httpVersion: nil,
                headerFields: ["Location": "http://insecure.example.com/model.onnx"])!
            return (response, Data(), URL(string: "http://insecure.example.com/model.onnx"))
        }
        do {
            try await downloader.downloadFile(
                from: try XCTUnwrap(spec.onnxURL),
                to: badTemp,
                expectedBytes: spec.onnxBytes,
                expectedSha256: spec.onnxSha256,
                onBytes: { _ in })
            XCTFail("Expected non-HTTPS redirect to be rejected")
        } catch let error as NeuralVoiceStoreError {
            XCTAssertEqual(error, .nonHTTPSRedirect)
        }

        // 2. Oversized stream must be aborted mid-transfer.
        let oversizedTemp = tempRoot.appendingPathComponent("oversized.partial")
        MockNeuralVoiceURLProtocol.setHandler { request in
            let response = HTTPURLResponse(url: request.url!, statusCode: 200, httpVersion: nil, headerFields: nil)!
            return (response, modelBytes + Data("extra".utf8), nil)
        }
        do {
            try await downloader.downloadFile(
                from: try XCTUnwrap(spec.onnxURL),
                to: oversizedTemp,
                expectedBytes: spec.onnxBytes,
                expectedSha256: spec.onnxSha256,
                onBytes: { _ in })
            XCTFail("Expected oversized download to fail")
        } catch let error as NeuralVoiceStoreError {
            XCTAssertEqual(error, .sizeExceeded(expected: spec.onnxBytes))
        }

        // 3. Valid HTTPS download installs, sets isExcludedFromBackup, and removes cleanly.
        MockNeuralVoiceURLProtocol.setHandler { request in
            let response = HTTPURLResponse(url: request.url!, statusCode: 200, httpVersion: nil, headerFields: nil)!
            if request.url?.path.hasSuffix(".json") == true {
                return (response, configBytes, nil)
            }
            return (response, modelBytes, nil)
        }
        let store = NeuralVoiceStore(
            storage: storage,
            downloader: downloader,
            networkCheck: { _ in true },
            onEvictVoice: { _ in })
        XCTAssertTrue(store.startDownload(language: "sw", allowCellular: true))
        let deadline = Date().addingTimeInterval(5)
        while store.state(for: "sw") != .installed && Date() < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertEqual(store.state(for: "sw"), .installed)
        XCTAssertTrue(storage.isInstalled("sw"))
        let voiceDir = try storage.voiceDirectory(for: spec)
        let values = try voiceDir.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(values.isExcludedFromBackup, true)

        await store.remove(language: "sw")
        XCTAssertFalse(storage.isInstalled("sw"))
        XCTAssertEqual(store.state(for: "sw"), .idle)
    }

    @MainActor
    func testLocalVoicePriorityPrefersInstalledNeuralThenAppleThenBundled() throws {
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-neural-priority-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempRoot) }

        let modelBytes = Data("onnx-bytes".utf8)
        let configJSON =
            #"{"audio":{"sample_rate":22050},"espeak":{"voice":"sw"},"phoneme_id_map":{"a":[1]}}"#
        let configBytes = Data(configJSON.utf8)
        let swSpec = NeuralVoiceSpec(
            language: "sw",
            id: "sw_CD-lanfrica-medium",
            espeakVoice: "sw",
            sampleRate: 22050,
            onnxPath: "sw/sw_CD/lanfrica/medium/sw_CD-lanfrica-medium.onnx",
            onnxBytes: Int64(modelBytes.count),
            onnxSha256: Self.sha256Hex(modelBytes),
            configPath: "sw/sw_CD/lanfrica/medium/sw_CD-lanfrica-medium.onnx.json",
            configBytes: Int64(configBytes.count),
            configSha256: Self.sha256Hex(configBytes),
            license: "CC-BY 4.0")
        let storage = NeuralVoiceStorage(catalog: NeuralVoiceCatalog(voices: [swSpec]), baseDirectory: tempRoot)

        // Without neural pack installed, Swahili falls back to bundled eSpeak-NG.
        let fallbackVoice = try LocalVoice(
            language: "sw", available: [], neuralStorage: storage, neuralRuntimeAvailable: true)
        XCTAssertEqual(fallbackVoice.qualityTier, .bundledFallback)
        XCTAssertTrue(fallbackVoice.usingBundledFallback)
        XCTAssertTrue(fallbackVoice.needsBetterVoice)

        // Install verified Swahili neural pack: Priority 1 selects neural voice.
        let dir = try storage.ensureVoiceDirectory(for: swSpec)
        try modelBytes.write(to: dir.appendingPathComponent(NeuralVoiceStorage.modelFileName))
        try configBytes.write(to: dir.appendingPathComponent(NeuralVoiceStorage.configFileName))
        try storage.writeVerifiedMarker(for: swSpec, in: dir)

        let neuralVoice = try LocalVoice(
            language: "sw", available: [], neuralStorage: storage, neuralRuntimeAvailable: true)
        XCTAssertEqual(neuralVoice.qualityTier, .neural)
        XCTAssertEqual(neuralVoice.identifier, "neural-vits-sw_CD-lanfrica-medium")
        XCTAssertFalse(neuralVoice.usingBundledFallback)
        XCTAssertFalse(neuralVoice.needsBetterVoice)
    }

    func testMandarinPinyinPhonemizerProducesValidTokenSequences() throws {
        guard let reader = FullSentenceReadings.chineseReader else {
            throw XCTSkip("Bundled chinese-ordinary.json unavailable in this test host")
        }
        let phonemeMap: [String: [Int]] = [
            "_": [0], "^": [1], "$": [2],
            "n": [10], "i": [11], "3": [12], "h": [13], "ao": [14], "！": [15],
            "m": [16], "ing": [17], "2": [18], "t": [19], "ian": [20], "1": [21],
            "j": [22], "4": [23], "。": [24]
        ]
        let sentences = PiperPhonemizer.pinyinSentences(
            readings: reader, text: "你好！明天见。", phonemeIdMap: phonemeMap)
        XCTAssertEqual(sentences.count, 2)
        XCTAssertEqual(sentences[0], ["n", "i", "3", "h", "ao", "3", "！"])
        XCTAssertEqual(sentences[1], ["m", "ing", "2", "t", "ian", "1", "j", "ian", "4", "。"])
    }

    func testBundledEspeakPhonemizerProducesIPAForSwahiliAndEnglish() async throws {
        let swahili = try await BundledSpeech.shared.phonemize("Habari! Karibu.", voice: "sw")
        XCTAssertEqual(swahili.count, 2)
        XCTAssertTrue(swahili[0].hasSuffix("!"))
        XCTAssertTrue(swahili[1].hasSuffix("."))
        let english = try await BundledSpeech.shared.phonemize("Hello, world?", voice: "en")
        XCTAssertEqual(english.count, 1)
        XCTAssertTrue(english[0].contains(","))
        XCTAssertTrue(english[0].hasSuffix("?"))
    }
}
