import AVFoundation
import CryptoKit
import Foundation
import UniformTypeIdentifiers
import VipiCore
import WebKit
import XCTest

@testable import Vipi

private final class I14CiphertextURLProtocol: URLProtocol {
    final class State: @unchecked Sendable {
        private let lock = NSLock()
        private var blobs: [String: Data] = [:]
        private var requested: [String] = []

        func configure(blobs: [String: Data]) {
            lock.withLock {
                self.blobs = blobs
                self.requested = []
            }
        }

        func reset() {
            lock.withLock {
                blobs.removeAll()
                requested.removeAll()
            }
        }

        func lookup(blobID: String) -> Data? {
            lock.withLock {
                requested.append(blobID)
                return blobs[blobID]
            }
        }

        func requestedIDs() -> [String] {
            lock.withLock { requested }
        }
    }

    static let state = State()

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let url = request.url else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }
        let parts = url.pathComponents
        if let mediaIdx = parts.firstIndex(of: "media"), mediaIdx + 2 < parts.count {
            let blobID = parts[mediaIdx + 1]
            let tail = parts[mediaIdx + 2]
            guard let bytes = Self.state.lookup(blobID: blobID) else {
                let notFound = HTTPURLResponse(
                    url: url, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil)!
                client?.urlProtocol(self, didReceive: notFound, cacheStoragePolicy: .notAllowed)
                client?.urlProtocolDidFinishLoading(self)
                return
            }
            let sha = SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined()
            if tail == "download" {
                let payload = try! JSONSerialization.data(withJSONObject: [
                    "id": blobID,
                    "ciphertext_bytes": bytes.count,
                    "ciphertext_sha256": sha,
                    "url": "https://cdn.test.invalid/blobs/\(blobID)"
                ])
                let resp = HTTPURLResponse(
                    url: url, statusCode: 200, httpVersion: "HTTP/1.1",
                    headerFields: ["Content-Type": "application/json"])!
                client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: payload)
                client?.urlProtocolDidFinishLoading(self)
                return
            }
        }
        if url.host == "cdn.test.invalid", let blobID = parts.last,
            let bytes = Self.state.lookup(blobID: blobID)
        {
            let resp = HTTPURLResponse(
                url: url, statusCode: 200, httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": "application/octet-stream"])!
            client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: bytes)
            client?.urlProtocolDidFinishLoading(self)
            return
        }
        let fail = HTTPURLResponse(url: url, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil)!
        client?.urlProtocol(self, didReceive: fail, cacheStoragePolicy: .notAllowed)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

final class I14MediaSpeechAndReaderTests: XCTestCase {
    private let sampleURL = URL(string: "https://en.wikipedia.org/wiki/Moon")!

    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(prefix)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private func makeValidSpeechInput(sampleCount: Int = 2_400) -> LocalSpeechPair.JoinedInput {
        let samples = (0..<sampleCount).map { i in Float(sin(Double(i) * 0.1) * 0.25) }
        let pcm = BufferedPCM(sampleRate: 24_000, channels: 1, samples: samples)
        let marks = [SpeechMark(start: 0, length: 4, byteSampleOffset: 0, source: "native_test")]
        let timing = RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"),
            milliseconds: Double(sampleCount) * 1000.0 / 24_000.0,
            sampleRate: 24_000,
            channels: 1,
            marks: marks,
            pcm: pcm)
        return LocalSpeechPair.JoinedInput(file: nil, timing: timing, textLength: 4)
    }

    private func decodeJSON(_ raw: String) throws -> [String: Any] {
        try XCTUnwrap(JSONSerialization.jsonObject(with: Data(raw.utf8)) as? [String: Any])
    }

    // MARK: - P1 #21: Reader translation error must never cache raw source text

    @MainActor
    func testReaderTranslationChunkFailureAndEmptyOutputNeverCacheRawSource() async throws {
        final class Counter: @unchecked Sendable {
            private let lock = NSLock()
            private var calls = 0
            private var failCalls = true

            func setFail(_ fail: Bool) { lock.withLock { failCalls = fail } }
            func next() -> (index: Int, shouldFail: Bool) {
                lock.withLock {
                    calls += 1
                    return (calls, failCalls)
                }
            }
            func total() -> Int { lock.withLock { calls } }
        }

        let counter = Counter()
        let firstSentence = String(repeating: "Alpha ", count: 180) + "end."
        let secondSentence = String(repeating: "Beta ", count: 220) + "finish."
        let longParagraph = firstSentence + " " + secondSentence
        XCTAssertGreaterThan(longParagraph.count, 1_600)

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            fullTranslationTimeout: .seconds(5),
            nativeTranslation: { text, _ in
                let call = counter.next()
                if text == "Empty Title" { return "   " }
                if call.shouldFail && text.contains("Beta") {
                    throw NSError(domain: "test.translate", code: 42)
                }
                return "ES(\(text.prefix(16)))"
            })
        let speech = SpeechPlayback()
        defer { speech.close() }
        let model = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .fullMessages)
        defer { model.teardown() }

        var outbound: [String] = []
        model.handlePageFinished(url: sampleURL, title: "Moon", canGoBack: false) { outbound.append($0) }
        let requestID = try XCTUnwrap(try decodeJSON(outbound[1])["requestId"] as? String)
        let paragraph = BrowserReaderParagraph(id: "p1", kind: .paragraph, text: longParagraph)
        let article = BrowserReaderArticle(
            requestId: requestID,
            title: "Empty Title",
            byline: "",
            siteName: "Wikipedia",
            url: sampleURL.absoluteString,
            isReaderable: true,
            paragraphs: [paragraph])
        model.handleInbound(.readerArticle(article)) { outbound.append($0) }

        let deadline = Date().addingTimeInterval(3)
        while (model.readerTask != nil || counter.total() < 2) && Date() < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }

        XCTAssertNil(model.readerTranslatedTitle, "Whitespace-only translation must NOT be stored")
        XCTAssertNil(
            model.readerParagraphTranslations["p1"],
            "Partial chunk failure must NOT fall back to caching raw source text")
        XCTAssertTrue(
            model.readerTextCache.isEmpty,
            "Untranslated or failed reader chunks must NEVER poison readerTextCache")
        XCTAssertEqual(
            model.activeReaderSpeechText(), "",
            "Untranslated reader text must never be returned for target-language TTS")
        speech.state = .ready
        XCTAssertFalse(model.canTapSpeak)

        // Calling toggleSpeech with nothing translated refuses wrong-language TTS, sets hint, and retries.
        counter.setFail(false)
        model.toggleSpeech(sendToPage: { _ in })
        XCTAssertNil(speech.activeMessage, "toggleSpeech must never speak untranslated source text as target language")
        XCTAssertEqual(model.readerFallbackHint, String(localized: "Translation isn’t available right now."))
        let retryDeadline = Date().addingTimeInterval(3)
        while model.readerParagraphTranslations["p1"] == nil && Date() < retryDeadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        let translated = try XCTUnwrap(model.readerParagraphTranslations["p1"])
        XCTAssertNotEqual(translated, longParagraph)
        XCTAssertTrue(translated.hasPrefix("ES("))
        XCTAssertEqual(model.activeReaderSpeechText(), translated)
        model.readerRevealingOriginal = true
        XCTAssertTrue(model.activeReaderSpeechText().contains("Empty Title"))
    }

    // MARK: - P1 #21: Reader extraction timeout and load-failure spinner clearing

    @MainActor
    func testReaderPreLoadTimeoutAndLoadFailureClearSpinner() async throws {
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            fullTranslationTimeout: .seconds(5),
            nativeTranslation: { text, _ in text })
        let speech = SpeechPlayback()
        defer { speech.close() }

        // 1. Pre-load timeout clears readerExtracting and falls back to Shallow cleanly.
        let timeoutModel = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental,
            readerExtractTimeout: .milliseconds(60),
            readerPageLoadTimeout: .milliseconds(80))
        defer { timeoutModel.teardown() }

        var outbound: [String] = []
        timeoutModel.selectMode(.reader) { outbound.append($0) }
        XCTAssertTrue(timeoutModel.readerExtracting)
        XCTAssertNotNil(timeoutModel.readerExtractTimeoutTask)

        let deadline = Date().addingTimeInterval(2)
        while timeoutModel.readerExtracting && Date() < deadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertFalse(timeoutModel.readerExtracting)
        XCTAssertEqual(timeoutModel.mode, .shallow)
        XCTAssertNotNil(timeoutModel.readerFallbackHint)

        // 2. Load failure via WKNavigationDelegate and nil content rules immediately clears spinner.
        let failModel = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental,
            readerExtractTimeout: .seconds(5),
            readerPageLoadTimeout: .seconds(10))
        defer { failModel.teardown() }
        let proxy = ImmersionWebViewProxy()
        let coordinator = ImmersionWKWebView.Coordinator(model: failModel, proxy: proxy) { _ in }
        let webView = WKWebView(frame: .zero, configuration: WKWebViewConfiguration())

        failModel.selectMode(.reader) { _ in }
        XCTAssertTrue(failModel.readerExtracting)
        coordinator.webView(
            webView,
            didFailProvisionalNavigation: nil,
            withError: URLError(.notConnectedToInternet))
        XCTAssertTrue(failModel.loadFailed)
        XCTAssertFalse(failModel.readerExtracting)
        XCTAssertNil(failModel.readerExtractTimeoutTask)

        // Tapping Reader after loadFailed must never re-arm an infinite spinner.
        failModel.selectMode(.reader) { _ in }
        XCTAssertFalse(failModel.readerExtracting)
        XCTAssertEqual(failModel.mode, .shallow)

        // Content rules load returning nil also routes through handleLoadFailure().
        let rulesModel = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental)
        defer { rulesModel.teardown() }
        let rulesCoordinator = ImmersionWKWebView.Coordinator(model: rulesModel, proxy: proxy) { _ in }
        rulesModel.selectMode(.reader) { _ in }
        XCTAssertTrue(rulesModel.readerExtracting)
        rulesCoordinator.attachContentRulesAndLoad(webView: webView, initialURL: sampleURL) { nil }
        let rulesDeadline = Date().addingTimeInterval(2)
        while !rulesModel.loadFailed && Date() < rulesDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertTrue(rulesModel.loadFailed)
        XCTAssertFalse(rulesModel.readerExtracting)
        XCTAssertEqual(rulesModel.estimatedProgress, 0)
    }

    // MARK: - P1 #21: LocalSpeechPair atomic write & corrupt cache self-heal

    @MainActor
    func testLocalSpeechPairDeletesCorruptCacheAndAtomicallyReplaces() async throws {
        let dir = try makeTempDir("vipi-i14-speech-cache")
        defer { try? FileManager.default.removeItem(at: dir) }
        let output = dir.appendingPathComponent("sample.caf")
        let metadata = output.appendingPathExtension("words.json")
        let spans = [(text: "hola", language: "es")]
        let validMarks = [SpeechMark(start: 0, length: 4, byteSampleOffset: 0, source: "native_test")]

        // 1. Corrupt audio + valid sidecar -> returns nil & deletes BOTH files.
        try Data("not-a-valid-caf-header".utf8).write(to: output)
        try JSONEncoder().encode(validMarks).write(to: metadata)
        XCTAssertNil(try LocalSpeechPair.readValidatedCache(output: output, metadata: metadata, spans: spans))
        XCTAssertFalse(FileManager.default.fileExists(atPath: output.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: metadata.path))

        // 2. Atomic replace over an existing corrupt .caf file succeeds and produces valid PCM.
        try Data("stale-corrupt-audio".utf8).write(to: output)
        let rendered = try LocalSpeechPair.join([makeValidSpeechInput()], to: output)
        XCTAssertEqual(rendered.sampleRate, 24_000)
        XCTAssertTrue(FileManager.default.fileExists(atPath: output.path))
        try JSONEncoder().encode(rendered.marks).write(to: metadata)

        let loaded = try XCTUnwrap(
            LocalSpeechPair.readValidatedCache(output: output, metadata: metadata, spans: spans))
        XCTAssertEqual(loaded.sampleRate, 24_000)
        XCTAssertGreaterThan(loaded.pcm?.samples.count ?? 0, 1_000)

        // 3. Valid audio + corrupt sidecar -> returns nil & deletes BOTH files.
        try Data("{corrupt-json".utf8).write(to: metadata)
        XCTAssertNil(try LocalSpeechPair.readValidatedCache(output: output, metadata: metadata, spans: spans))
        XCTAssertFalse(FileManager.default.fileExists(atPath: output.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: metadata.path))

        // 4. Orphan sidecar without audio -> returns nil & deletes sidecar.
        try JSONEncoder().encode(validMarks).write(to: metadata)
        XCTAssertNil(try LocalSpeechPair.readValidatedCache(output: output, metadata: metadata, spans: spans))
        XCTAssertFalse(FileManager.default.fileExists(atPath: metadata.path))

        // 5. Pre-cancelled Task throws CancellationError and preserves valid cached files.
        _ = try LocalSpeechPair.join([makeValidSpeechInput()], to: output)
        try JSONEncoder().encode(validMarks).write(to: metadata)
        var gate: CheckedContinuation<Void, Never>?
        let cancelTask = Task {
            await withCheckedContinuation { cont in
                gate = cont
            }
            return try LocalSpeechPair.readValidatedCache(output: output, metadata: metadata, spans: spans)
        }
        while gate == nil {
            await Task.yield()
        }
        cancelTask.cancel()
        gate?.resume()
        do {
            _ = try await cancelTask.value
            XCTFail("Expected CancellationError from cancelled readValidatedCache")
        } catch is CancellationError {
            // Expected.
        }
        XCTAssertTrue(FileManager.default.fileExists(atPath: output.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: metadata.path))

        // 6. Unreadable metadata (chmod 000 on non-root sandbox) rethrows OS error and preserves cache files.
        try FileManager.default.setAttributes([.posixPermissions: 0o000], ofItemAtPath: metadata.path)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: metadata.path) }
        XCTAssertThrowsError(try LocalSpeechPair.readValidatedCache(output: output, metadata: metadata, spans: spans))
        XCTAssertTrue(FileManager.default.fileExists(atPath: output.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: metadata.path))

        // 7. Failing join leaves no orphan joined-*.caf temp files.
        let badOutput = dir.appendingPathComponent("bad.caf")
        let badInput = LocalSpeechPair.JoinedInput(
            file: dir.appendingPathComponent("missing.caf"),
            timing: RenderedSpeech(
                file: dir.appendingPathComponent("missing.caf"),
                milliseconds: 100,
                sampleRate: 24_000,
                channels: 1),
            textLength: 4)
        XCTAssertThrowsError(try LocalSpeechPair.join([badInput], to: badOutput))
        let leftovers = (try FileManager.default.contentsOfDirectory(atPath: dir.path))
            .filter { $0.hasPrefix("joined-") }
        XCTAssertTrue(leftovers.isEmpty, "Failed join must clean up temp files: \(leftovers)")
    }

    // MARK: - P1 #21: NeuralSpeech corrupt pack self-heal cleanup

    @MainActor
    func testNeuralSpeechRemovesCorruptPacksAndPreservesOnCancelOrValidChecksum() async throws {
        let dir = try makeTempDir("vipi-i14-neural-heal")
        defer { try? FileManager.default.removeItem(at: dir) }

        let modelBytes = Data("valid-onnx-model-bytes-0123456789".utf8)
        let configBytes = Data(#"{"audio":{"sample_rate":22050},"phoneme_id_map":{}}"#.utf8)
        let spec = NeuralVoiceSpec(
            language: "es",
            id: "es_ES-test-medium",
            sampleRate: 22_050,
            onnxPath: "es/model.onnx",
            onnxBytes: Int64(modelBytes.count),
            onnxSha256: sha256Hex(modelBytes),
            configPath: "es/model.onnx.json",
            configBytes: Int64(configBytes.count),
            configSha256: sha256Hex(configBytes),
            license: "MIT")
        let storage = NeuralVoiceStorage(catalog: NeuralVoiceCatalog(voices: [spec]), baseDirectory: dir)
        let voiceStore = NeuralVoiceStore(storage: storage, networkCheck: { _ in false })

        func installFiles(model: Data, config: Data) throws -> (model: URL, config: URL, spec: NeuralVoiceSpec) {
            let voiceDir = try storage.ensureVoiceDirectory(for: spec)
            let modelURL = voiceDir.appendingPathComponent(NeuralVoiceStorage.modelFileName)
            let configURL = voiceDir.appendingPathComponent(NeuralVoiceStorage.configFileName)
            try model.write(to: modelURL, options: .atomic)
            try config.write(to: configURL, options: .atomic)
            try storage.writeVerifiedMarker(for: spec, in: voiceDir)
            return (modelURL, configURL, spec)
        }

        // 1. CancellationError never deletes installed pack.
        let intact = try installFiles(model: modelBytes, config: configBytes)
        XCTAssertTrue(storage.isInstalled("es"))
        XCTAssertFalse(
            NeuralSpeech.removeCorruptPackIfNeeded(
                installed: intact, stage: "config_read", error: CancellationError(), storage: storage))
        XCTAssertTrue(storage.isInstalled("es"))

        // 2. Transient errors on config_read, config_parse, and session with intact SHA-256 preserve valid pack.
        for stage in ["config_read", "config_parse", "session"] {
            XCTAssertFalse(
                NeuralSpeech.removeCorruptPackIfNeeded(
                    installed: intact,
                    stage: stage,
                    error: NSError(domain: NSPOSIXErrorDomain, code: Int(EMFILE)),
                    storage: storage),
                "Transient error at \(stage) with valid checksums must preserve pack")
            XCTAssertTrue(storage.isInstalled("es"))
        }

        // 3. Unreadable / non-regular path where verification cannot confirm mismatch preserves pack.
        let nonRegularDir = dir.appendingPathComponent("not-a-regular-file")
        try FileManager.default.createDirectory(at: nonRegularDir, withIntermediateDirectories: true)
        XCTAssertFalse(
            NeuralSpeech.removeCorruptPackIfNeeded(
                installed: (intact.model, nonRegularDir, spec),
                stage: "config_read",
                error: NSError(domain: NSPOSIXErrorDomain, code: Int(EIO)),
                storage: storage))
        XCTAssertTrue(storage.isInstalled("es"))

        // 4. Bit-flipped model (same byte length, bad SHA-256) self-heals and resets NeuralVoiceStore state.
        _ = voiceStore.startDownload(language: "es", allowCellular: false)
        let hydrateDeadline = Date().addingTimeInterval(2)
        while voiceStore.states["es"] != .installed && Date() < hydrateDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(voiceStore.states["es"], .installed)
        let revBeforeModelHeal = voiceStore.revision

        var flippedModel = modelBytes
        flippedModel[0] ^= 0xFF
        XCTAssertEqual(flippedModel.count, modelBytes.count)
        let corruptModel = try installFiles(model: flippedModel, config: configBytes)
        XCTAssertTrue(storage.isInstalled("es"))
        let modelResetExpectation = expectation(description: "store reset on corrupt model")
        XCTAssertTrue(
            NeuralSpeech.removeCorruptPackIfNeeded(
                installed: corruptModel,
                stage: "session",
                error: NSError(domain: "org.onnxruntime", code: 7),
                storage: storage,
                onPackRemoved: { lang in
                    voiceStore.markCorruptPackRemoved(language: lang)
                    modelResetExpectation.fulfill()
                }))
        await fulfillment(of: [modelResetExpectation], timeout: 2.0)
        XCTAssertFalse(storage.isInstalled("es"))
        XCTAssertEqual(voiceStore.states["es"], .idle)
        XCTAssertGreaterThan(voiceStore.revision, revBeforeModelHeal)

        // 5. Corrupt config (same byte length, invalid JSON, bad SHA-256) removes pack on config_parse.
        let badConfigBytes = Data(repeating: 0x7B, count: configBytes.count)
        XCTAssertEqual(badConfigBytes.count, configBytes.count)
        let corruptConfig = try installFiles(model: modelBytes, config: badConfigBytes)
        let corruptConfigDir = corruptConfig.config.deletingLastPathComponent()
        XCTAssertTrue(storage.isInstalled("es"))
        XCTAssertTrue(FileManager.default.fileExists(atPath: corruptConfigDir.path))
        XCTAssertTrue(
            NeuralSpeech.removeCorruptPackIfNeeded(
                installed: corruptConfig,
                stage: "config_parse",
                error: NSError(domain: "test.config", code: 2),
                storage: storage,
                onPackRemoved: { lang in voiceStore.markCorruptPackRemoved(language: lang) }))
        XCTAssertFalse(storage.isInstalled("es"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: corruptConfigDir.path))
    }

    // MARK: - P1 #22: OggOpusDecoder iteration and wall-clock caps

    func testOggOpusDecoderConversionLoopEnforcesIterationAndWallClockCaps() throws {
        // 1. Looping converter returning .haveData with 0 frames aborts cleanly at maxIterations.
        var loopCount = 0
        XCTAssertThrowsError(
            try OggOpusDecoder.runConversionLoop(hardDecodedLimit: 1_024, maxIterations: 7, maxWallSeconds: 10) { _ in
                loopCount += 1
                return (.haveData, 0)
            }
        ) { error in
            XCTAssertEqual(error as? OggOpusDecoderError, .decodeBudgetExceeded)
        }
        XCTAssertEqual(loopCount, 7)

        // 2. Advancing clock exceeding wall-clock budget aborts cleanly.
        var fakeTime: TimeInterval = 100.0
        XCTAssertThrowsError(
            try OggOpusDecoder.runConversionLoop(
                hardDecodedLimit: 1_024,
                maxIterations: 1_000,
                maxWallSeconds: 2.0,
                clock: { fakeTime }
            ) { _ in
                fakeTime += 2.5
                return (.haveData, 0)
            }
        ) { error in
            XCTAssertEqual(error as? OggOpusDecoderError, .decodeBudgetExceeded)
        }

        // 3. Normal stream emits exact PCM frames and exits on .endOfStream.
        var emitted = false
        let expected: [Float] = [0.1, -0.2, 0.3, -0.4]
        let decoded = try OggOpusDecoder.runConversionLoop(hardDecodedLimit: 16, maxIterations: 4, maxWallSeconds: 5) {
            appendFrames in
            if !emitted {
                emitted = true
                try expected.withUnsafeBufferPointer { buf in
                    try appendFrames(buf.baseAddress!, buf.count)
                }
                return (.haveData, expected.count)
            }
            return (.endOfStream, 0)
        }
        XCTAssertEqual(decoded, expected)
    }

    // MARK: - P1 #22: NativeMediaPicker copies video off MainActor with cancellation cleanup

    @MainActor
    func testNativeMediaPickerCopiesVideoOffMainActorAndCleansUpOnCancel() async throws {
        let dir = try makeTempDir("vipi-i14-picker")
        defer { try? FileManager.default.removeItem(at: dir) }
        let source = dir.appendingPathComponent("clip.mov")
        let payload = Data(repeating: 0x5A, count: 16_384)
        try payload.write(to: source)
        let stagingDir = try AttachmentRepository.mediaStagingDirectory()
        let stagingBefore = Set((try? FileManager.default.contentsOfDirectory(atPath: stagingDir.path)) ?? [])

        let picked = expectation(description: "video copied off main actor")
        final class Capture: @unchecked Sendable {
            private let lock = NSLock()
            var copiedOnMainThread: Bool?
            func record(onMain: Bool) { lock.withLock { copiedOnMainThread = onMain } }
        }
        let capture = Capture()
        var finishedResult: Result<ChosenMedia?, Error>?
        let picker = NativeMediaPicker(camera: false, photosOnly: false) { result in
            finishedResult = result
            picked.fulfill()
        }
        let coordinator = picker.makeCoordinator()
        coordinator.handlePickedVideoURL(source) { url in
            let onMain = Thread.isMainThread
            let media = try ChosenMedia.copy(url, kind: .video, type: .quickTimeMovie, copyChunkBytes: 4_096)
            capture.record(onMain: onMain)
            return media
        }
        await fulfillment(of: [picked], timeout: 3.0)
        let copied = try XCTUnwrap(finishedResult?.get())
        XCTAssertEqual(capture.copiedOnMainThread, false, "Video copy must execute off @MainActor")
        XCTAssertEqual(try Data(contentsOf: copied.url), payload)
        let attrs = try FileManager.default.attributesOfItem(atPath: copied.url.path)
        let perms = (attrs[.posixPermissions] as? NSNumber)?.intValue
        XCTAssertEqual(perms, 0o600, "Staged media copy must be owner-only 0o600")
        XCTAssertEqual(
            attrs[.protectionKey] as? FileProtectionType,
            .complete,
            "Staged media copy must carry FileProtectionType.complete")
        copied.discard()

        // Overlapping picks: task A cancelled by task B must NEVER clear B's handle or deliver stale A.
        let overlapDone = expectation(description: "second pick finished")
        let overlapAStarted = expectation(description: "pick A started")
        var deliveredPayload: Data?
        let overlapPicker = NativeMediaPicker(camera: false, photosOnly: false) { result in
            if case .success(let media) = result, let media {
                deliveredPayload = try? Data(contentsOf: media.url)
                media.discard()
                overlapDone.fulfill()
            } else {
                XCTFail("Expected second pick success, got \(result)")
            }
        }
        let payloadB = Data(repeating: 0x3C, count: 8_192)
        let sourceB = dir.appendingPathComponent("clipB.mov")
        try payloadB.write(to: sourceB)
        let overlapCoordinator = overlapPicker.makeCoordinator()
        overlapCoordinator.handlePickedVideoURL(source) { url in
            overlapAStarted.fulfill()
            Thread.sleep(forTimeInterval: 0.15)
            return try ChosenMedia.copy(url, kind: .video, type: .quickTimeMovie, copyChunkBytes: 4_096)
        }
        await fulfillment(of: [overlapAStarted], timeout: 2.0)
        overlapCoordinator.handlePickedVideoURL(sourceB) { url in
            try ChosenMedia.copy(url, kind: .video, type: .quickTimeMovie, copyChunkBytes: 4_096)
        }
        await fulfillment(of: [overlapDone], timeout: 3.0)
        XCTAssertEqual(deliveredPayload, payloadB)
        try await Task.sleep(for: .milliseconds(220))

        // dismantleUIViewController cancels an in-flight background copy and leaves no stray files.
        let dismantleStarted = expectation(description: "dismantle copy started")
        let dismantlePicker = NativeMediaPicker(camera: false, photosOnly: false) { result in
            XCTFail("Dismantled picker must not deliver late result: \(result)")
        }
        let dismantleCoordinator = dismantlePicker.makeCoordinator()
        dismantleCoordinator.handlePickedVideoURL(source) { url in
            dismantleStarted.fulfill()
            Thread.sleep(forTimeInterval: 0.15)
            return try ChosenMedia.copy(url, kind: .video, type: .quickTimeMovie, copyChunkBytes: 4_096)
        }
        await fulfillment(of: [dismantleStarted], timeout: 2.0)
        NativeMediaPicker.dismantleUIViewController(UIViewController(), coordinator: dismantleCoordinator)
        try await Task.sleep(for: .milliseconds(250))

        // Empty rejection leaves no file in staging.
        let emptyFile = dir.appendingPathComponent("empty.mov")
        try Data().write(to: emptyFile)
        XCTAssertThrowsError(try ChosenMedia.copy(emptyFile, kind: .video, type: .quickTimeMovie))
        let stagingAfter = Set((try? FileManager.default.contentsOfDirectory(atPath: stagingDir.path)) ?? [])
        XCTAssertEqual(stagingAfter, stagingBefore, "Cancelled/rejected copies must leave zero staging leaks")
    }

    // MARK: - P2: SpeechPlayback bounded progress-aware scheduled-queue wait

    @MainActor
    func testSpeechPlaybackWaitForScheduledSlotIsBoundedAndResumesWhenDrained() async throws {
        let speech = SpeechPlayback()
        defer { speech.close() }
        speech.scheduled = [UUID(), UUID(), UUID()]

        // 1. Frozen sample time (zero progress) times out promptly.
        let start = ContinuousClock().now
        let timedOut = try await speech.waitForScheduledSlot(
            maxInFlight: 3, timeout: .milliseconds(80), sampleTimeProvider: { 100 })
        let elapsed = ContinuousClock().now - start
        XCTAssertFalse(timedOut, "Unresponsive audio callback must time out instead of hanging forever")
        XCTAssertLessThan(elapsed, .seconds(2))

        // 2. Advancing sampleTime keeps a slow-rate chunk alive past `timeout` until drained.
        var simulatedSample: Int64 = 0
        let advancingDrain = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(160))
            speech.scheduled.removeFirst()
        }
        let progressed = try await speech.waitForScheduledSlot(
            maxInFlight: 3,
            timeout: .milliseconds(80),
            sampleTimeProvider: {
                simulatedSample += 480
                return simulatedSample
            })
        await advancingDrain.value
        XCTAssertTrue(progressed, "Forward sample progress must reset the zero-progress watchdog")

        // 3. Epoch change cancels wait promptly.
        speech.scheduled = [UUID(), UUID(), UUID()]
        let originalEpoch = speech.epoch
        let bumpTask = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(30))
            speech.epoch += 1
        }
        do {
            _ = try await speech.waitForScheduledSlot(
                maxInFlight: 3, timeout: .seconds(2), expectedEpoch: originalEpoch)
            XCTFail("Expected CancellationError when epoch advances")
        } catch is CancellationError {
            // Expected.
        }
        await bumpTask.value
    }

    // MARK: - P2: Terminal 400 error codes prevent 72-hour retry loops

    @MainActor
    func testTerminalSendStateMatchesBackendBadEnvelopeCodes() {
        let terminalCodes = [
            "invalid_media_references",
            "clock_ahead",
            "invalid_chat_features",
            "invalid_urgency"
        ]
        for code in terminalCodes {
            let err400 = ServiceFailure(status: 400, code: code)
            XCTAssertEqual(ChatSession.terminalSendState(err400), "failed", "400 \(code) must be terminal")
            XCTAssertEqual(ChatSession.terminalDraftState(err400), "failed", "400 \(code) draft must be terminal")
            XCTAssertFalse(ChatSession.isTransientSyncError(err400), "400 \(code) must not be transient")

            let err503 = ServiceFailure(status: 503, code: code)
            XCTAssertNil(ChatSession.terminalSendState(err503), "503 \(code) must stay retryable")
        }
    }

    // MARK: - P2: Corrupt same-size cached ciphertext self-heals via re-download

    func testAttachmentRepositorySelfHealsCorruptSameSizeCachedCiphertext() async throws {
        let dir = try makeTempDir("vipi-i14-media-heal")
        defer { try? FileManager.default.removeItem(at: dir) }
        let account = UUID()
        let repo = try AttachmentRepository(account: account, directory: dir)
        let crypto = MediaCryptography.shared

        let plaintext = Data("hello encrypted attachment bytes!".utf8)
        let plainURL = dir.appendingPathComponent("note.txt")
        try plaintext.write(to: plainURL)
        let key = Data((0..<32).map { UInt8($0 + 1) })
        let attachmentID = UUID().uuidString.lowercased()
        let (part, sealedURL) = try await crypto.seal(
            source: plainURL, directory: dir, key: key, attachment: attachmentID, role: "original")
        let validCipherBytes = try Data(contentsOf: sealedURL)
        let manifest = AttachmentManifest(
            version: 1, id: attachmentID, kind: .voice, key: key,
            original: part, thumbnail: nil, filename: "note.m4a", contentType: "audio/mp4",
            width: nil, height: nil, durationMillis: 1_000)

        // Seed cache with same-size bit-flipped ciphertext.
        var corruptBytes = validCipherBytes
        corruptBytes[corruptBytes.count - 1] ^= 0xAA
        XCTAssertEqual(corruptBytes.count, part.ciphertextBytes)
        try corruptBytes.write(to: repo.ciphertext(part))

        I14CiphertextURLProtocol.state.configure(blobs: [part.blobID: validCipherBytes])
        defer { I14CiphertextURLProtocol.state.reset() }
        let transport = try CiphertextTransport(
            endpoint: URL(string: "https://media.test.invalid")!,
            protocolClasses: [I14CiphertextURLProtocol.self]
        ) { _ in "tok" }
        let device = DeviceCredential(id: UUID(), secret: "secret-1234567890")

        let opened = try await repo.open(manifest, thumbnail: false, bytes: transport, device: device)
        XCTAssertEqual(try Data(contentsOf: opened), plaintext)
        XCTAssertTrue(
            I14CiphertextURLProtocol.state.requestedIDs().contains(part.blobID),
            "Corrupt same-size cached ciphertext must be purged and re-downloaded")
        XCTAssertEqual(try Data(contentsOf: repo.ciphertext(part)), validCipherBytes)
    }

    // MARK: - Optional P2: Re-entrant consumeSignIn must not clobber busy

    @MainActor
    func testReentrantConsumeSignInDoesNotClearBusyWhileExchangeInFlight() async throws {
        final class MemoryKeychain: @unchecked Sendable {
            private let lock = NSLock()
            private var store: [String: Data] = [:]
            func save(_ data: Data, for key: String) { lock.withLock { store[key] = data } }
            func read(_ key: String) -> Data? { lock.withLock { store[key] } }
        }
        let mem = MemoryKeychain()
        let auth = AuthenticationManager(
            qualificationKeychainRead: { mem.read($0) },
            qualificationKeychainSave: { mem.save($0, for: $1) })
        let pending = try JSONEncoder().encode(
            PendingSignIn(
                state: "state123",
                verifier: "verifier123",
                createdAt: Date(),
                expectedUser: nil,
                authority: .fallsoftVipiProduction))
        // Persist in real Keychain only for the duration of this test (consumeSignIn reads KeychainStore directly).
        try KeychainStore.save(pending, account: "pending-sign-in")
        defer { KeychainStore.delete(account: "pending-sign-in") }

        let enteredExchange = expectation(description: "entered exchange")
        var releaseExchange: CheckedContinuation<Void, Never>?
        auth.qualificationCodeExchange = { _, _, authority in
            enteredExchange.fulfill()
            await withCheckedContinuation { cont in
                releaseExchange = cont
            }
            return VipiSession(
                userID: "user_reentrant_test",
                accessToken: "acc-1",
                refreshToken: "ref-1",
                authority: authority)
        }
        auth.setAuthBusy(true)
        let callback = URL(string: "co.fallsoft.vipi://auth/callback?state=state123&code=code123")!
        let first = Task { @MainActor in
            await auth.complete(callback)
        }
        await fulfillment(of: [enteredExchange], timeout: 2.0)
        XCTAssertTrue(auth.busy)

        // Second re-entrant callback while exchange is suspended must NOT clear `busy` or set an error.
        await auth.complete(callback)
        XCTAssertTrue(auth.busy, "Re-entrant consumeSignIn must not clear busy while first exchange is in flight")
        XCTAssertNil(auth.errorMessage)

        releaseExchange?.resume()
        await first.value
        XCTAssertFalse(auth.busy)
    }
}
