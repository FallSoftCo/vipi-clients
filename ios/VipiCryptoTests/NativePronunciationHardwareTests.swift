import AVFoundation
import CryptoKit
import Foundation
import Network
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

/// Physical `arm64` hardware test suite for Vipi's Native Human Pronunciation engine:
/// 1. Real CoreAudio `AVAudioConverter(kAudioFormatOpus)` Ogg Opus decoding on canonical `.vpack` fixtures
/// 2. Anchor-speaker DSP word stitching (`18 ms` Hann crossfade, `-62 dBFS` room tone, punctuation pauses,
///    Piper/local TTS bridging, `±0 ms` karaoke `timedWords`, `AVAudioEngine` / `AVAudioUnitTimePitch` playback)
/// 3. Live loopback `NWListener` Stage 2 `k ≈ 100` privacy CDN fetch (zero identity headers, Bloom & offline gates,
///    CRC32C rejection, strict LRU eviction, HTTPS-only enforcement)
/// 4. Founder's 5-state 1-tap degrading playback cycle across `SpeechPlayback` & `LiveComposerLensController`
/// 5. Atomic privacy erasure on `AccountDeletion.eraseLocal` & `AuthenticationManager.signOutLocally` + notices ledger
@MainActor final class NativePronunciationHardwareTests: XCTestCase {
    private final class MutableClock: @unchecked Sendable {
        var now: TimeInterval
        init(_ now: TimeInterval) { self.now = now }
    }

    private struct CapturedHTTPRequest: Sendable {
        let method: String
        let path: String
        let headers: [String: String]
    }

    private final class LoopbackCdnServer: @unchecked Sendable {
        private struct RouteResponse: Sendable {
            let status: Int
            let contentType: String
            let body: Data
            let headers: [String: String]
            let delayMs: Int
        }

        private let lock = NSLock()
        private let listener: NWListener
        private let queue = DispatchQueue(label: "co.fallsoft.vipi.test-pronunciation-cdn")
        private var routes: [String: RouteResponse] = [:]
        private var captured: [CapturedHTTPRequest] = []
        private var startContinuation: CheckedContinuation<UInt16, Error>?
        private(set) var port: UInt16 = 0

        init() throws {
            let params = NWParameters.tcp
            params.requiredLocalEndpoint = NWEndpoint.hostPort(host: .ipv4(.loopback), port: .any)
            listener = try NWListener(using: params)
        }

        func setRoute(
            _ path: String,
            status: Int = 200,
            contentType: String = "application/octet-stream",
            body: Data,
            headers: [String: String] = [:],
            delayMs: Int = 0
        ) {
            lock.lock()
            routes[path] = RouteResponse(
                status: status, contentType: contentType, body: body, headers: headers, delayMs: delayMs)
            lock.unlock()
        }

        func recordedRequests() -> [CapturedHTTPRequest] {
            lock.lock()
            defer { lock.unlock() }
            return captured
        }

        func start() async throws -> URL {
            let readyPort: UInt16 = try await withCheckedThrowingContinuation { continuation in
                lock.lock()
                startContinuation = continuation
                lock.unlock()
                listener.stateUpdateHandler = { [weak self] state in
                    guard let self else { return }
                    switch state {
                    case .ready:
                        self.lock.lock()
                        let cont = self.startContinuation
                        self.startContinuation = nil
                        let p = self.listener.port?.rawValue ?? 0
                        self.port = p
                        self.lock.unlock()
                        if p > 0 {
                            cont?.resume(returning: p)
                        }
                    case .failed(let err):
                        self.lock.lock()
                        let cont = self.startContinuation
                        self.startContinuation = nil
                        self.lock.unlock()
                        cont?.resume(throwing: err)
                    default:
                        break
                    }
                }
                listener.newConnectionHandler = { [weak self] connection in
                    self?.handle(connection)
                }
                listener.start(queue: queue)
            }
            return URL(string: "http://127.0.0.1:\(readyPort)")!
        }

        func stop() {
            listener.cancel()
        }

        private func handle(_ connection: NWConnection) {
            connection.start(queue: queue)
            receiveRequest(on: connection, buffer: Data())
        }

        private func receiveRequest(on connection: NWConnection, buffer: Data) {
            connection.receive(minimumIncompleteLength: 1, maximumLength: 65_536) {
                [weak self] data, _, isComplete, _ in
                guard let self else {
                    connection.cancel()
                    return
                }
                var accumulated = buffer
                if let data { accumulated.append(data) }
                let delimiter = Data("\r\n\r\n".utf8)
                if let headerRange = accumulated.range(of: delimiter) {
                    let headerData = accumulated[..<headerRange.lowerBound]
                    let parsed = self.parseRequest(headerData)
                    let route: RouteResponse?
                    self.lock.lock()
                    if let parsed {
                        self.captured.append(parsed)
                        route = self.routes[parsed.path]
                    } else {
                        route = nil
                    }
                    self.lock.unlock()

                    let responseData: Data
                    let delayMs: Int
                    if let route {
                        delayMs = route.delayMs
                        let statusText = route.status == 200 ? "OK" : (route.status == 302 ? "Found" : "Error")
                        var extraHeaders = ""
                        for (k, v) in route.headers {
                            extraHeaders += "\(k): \(v)\r\n"
                        }
                        let head =
                            "HTTP/1.1 \(route.status) \(statusText)\r\n"
                            + "Content-Type: \(route.contentType)\r\n"
                            + "Content-Length: \(route.body.count)\r\n"
                            + extraHeaders
                            + "Connection: close\r\n\r\n"
                        var out = Data(head.utf8)
                        out.append(route.body)
                        responseData = out
                    } else {
                        delayMs = 0
                        let body = Data("not found".utf8)
                        let head =
                            "HTTP/1.1 404 Not Found\r\n"
                            + "Content-Type: text/plain\r\n"
                            + "Content-Length: \(body.count)\r\n"
                            + "Connection: close\r\n\r\n"
                        var out = Data(head.utf8)
                        out.append(body)
                        responseData = out
                    }
                    let payloadToSend = responseData
                    let sendResponse: @Sendable () -> Void = {
                        connection.send(
                            content: payloadToSend,
                            completion: .contentProcessed { _ in
                                connection.cancel()
                            })
                    }
                    if delayMs > 0 {
                        self.queue.asyncAfter(deadline: .now() + .milliseconds(delayMs), execute: sendResponse)
                    } else {
                        sendResponse()
                    }
                } else if isComplete || accumulated.count > 65_536 {
                    connection.cancel()
                } else {
                    self.receiveRequest(on: connection, buffer: accumulated)
                }
            }
        }

        private func parseRequest(_ headerData: Data) -> CapturedHTTPRequest? {
            guard let text = String(data: headerData, encoding: .utf8) else { return nil }
            let lines = text.components(separatedBy: "\r\n")
            guard let requestLine = lines.first else { return nil }
            let parts = requestLine.split(separator: " ")
            guard parts.count >= 2 else { return nil }
            let method = String(parts[0])
            let path = String(parts[1])
            var headers: [String: String] = [:]
            for line in lines.dropFirst() {
                guard let colon = line.firstIndex(of: ":") else { continue }
                let key = line[..<colon].trimmingCharacters(in: .whitespaces).lowercased()
                let value = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
                headers[key] = value
            }
            return CapturedHTTPRequest(method: method, path: path, headers: headers)
        }
    }

    // MARK: - Fixture Loaders

    private func loadVectorsRoot() throws -> [String: Any] {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(
            bundle.url(forResource: "pronunciation-vectors-v1", withExtension: "json"),
            "pronunciation-vectors-v1.json must be bundled in VipiCryptoTests resources"
        )
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func hexToData(_ hex: String) -> Data {
        var bytes: [UInt8] = []
        bytes.reserveCapacity(hex.count / 2)
        var idx = hex.startIndex
        while idx < hex.endIndex {
            let next = hex.index(idx, offsetBy: 2)
            bytes.append(UInt8(hex[idx..<next], radix: 16)!)
            idx = next
        }
        return Data(bytes)
    }

    private func loadValidFixture(named name: String) throws -> (data: Data, reader: VpackReader) {
        let root = try loadVectorsRoot()
        let fixtures = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        let entry = try XCTUnwrap(fixtures.first { ($0["name"] as? String) == name })
        let data = hexToData(try XCTUnwrap(entry["vpack_hex"] as? String))
        let reader = try VpackReader.parse(data)
        return (data, reader)
    }

    private func loadInvalidFixtureData(named name: String) throws -> Data {
        let root = try loadVectorsRoot()
        let fixtures = try XCTUnwrap(root["vpack_invalid_fixtures"] as? [[String: Any]])
        let entry = try XCTUnwrap(fixtures.first { ($0["name"] as? String) == name })
        return hexToData(try XCTUnwrap(entry["vpack_hex"] as? String))
    }

    private func makeIsolatedStore(
        baseURL: URL = PronunciationCdnClient.defaultBaseURL,
        allowLoopbackHTTP: Bool = false,
        maxBucketCacheBytes: Int64 = NativePronunciationStorage.defaultMaxBucketCacheBytes,
        parentDirectory: URL = FileManager.default.temporaryDirectory,
        clock: @escaping @MainActor () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) throws -> (store: NativePronunciationStore, root: URL, suiteName: String) {
        let root =
            parentDirectory
            .appendingPathComponent("vipi-pron-hw-\(UUID().uuidString)", isDirectory: true)
        let coreDir = root.appendingPathComponent("PronunciationPacks", isDirectory: true)
        let cacheDir = root.appendingPathComponent("PronunciationBuckets", isDirectory: true)
        let suite = "vipi.pron.hw.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let storage = NativePronunciationStorage(
            corePacksDirectory: coreDir,
            bucketCacheDirectory: cacheDir,
            maxBucketCacheBytes: maxBucketCacheBytes
        )
        let client = PronunciationCdnClient(baseURL: baseURL, allowLoopbackHTTP: allowLoopbackHTTP)
        let store = NativePronunciationStore(
            storage: storage, cdnClient: client, defaults: defaults, clock: clock)
        return (store, root, suite)
    }

    // MARK: - 1. Real CoreAudio arm64 Ogg Opus Decoding

    func testRealFfmpegOggOpusFixturesDecodeToNonSilent24kMonoPCMAndEnforceBounds() throws {
        let (_, esReader) = try loadValidFixture(named: "es_core_two_accents")
        let (_, arReader) = try loadValidFixture(named: "ar_bucket_single_term")

        var decodedClipCount = 0
        var totalDecodeMs = 0.0

        for (label, reader, keys) in [
            ("es_core_two_accents", esReader, ["cafetería", "cómo estás", "cómo", "estás"]),
            ("ar_bucket_single_term", arReader, ["نعم"])
        ] {
            for key in keys {
                let term = try XCTUnwrap(reader.lookup(key), "Missing \(key) in \(label)")
                for clip in term.clips {
                    let oggBytes = reader.readClipAudio(for: clip)
                    let start = ProcessInfo.processInfo.systemUptime
                    let pcm = try OggOpusDecoder.decode(oggBytes)
                    let elapsedMs = (ProcessInfo.processInfo.systemUptime - start) * 1000.0
                    totalDecodeMs += elapsedMs
                    decodedClipCount += 1

                    XCTAssertEqual(pcm.sampleRate, 24_000, accuracy: 0.001)
                    XCTAssertGreaterThanOrEqual(pcm.samples.count, 480, "Expected >= 20 ms decoded audio for \(key)")
                    XCTAssertLessThanOrEqual(pcm.samples.count, OggOpusDecoder.maxOutputSamples)

                    var peak: Float = 0
                    var sumSq: Double = 0
                    for sample in pcm.samples {
                        XCTAssertTrue(sample.isFinite, "Non-finite PCM sample in \(key)")
                        let absVal = abs(sample)
                        if absVal > peak { peak = absVal }
                        sumSq += Double(sample) * Double(sample)
                    }
                    let rms = sqrt(sumSq / Double(pcm.samples.count))
                    XCTAssertGreaterThan(peak, 0.02, "Decoded Opus audio must be non-silent for \(key)")
                    XCTAssertGreaterThan(rms, 0.005, "Decoded Opus RMS must be non-silent for \(key)")

                    print(
                        String(
                            format:
                                "VIPI_OPUS_HW_DECODE pack=%@ key=%@ accent=%@ bytes=%d samples=%d rms=%.4f peak=%.4f decode_ms=%.2f",
                            label, key, clip.accentCode, oggBytes.count, pcm.samples.count, rms, peak, elapsedMs
                        )
                    )
                }
            }
        }
        XCTAssertEqual(decodedClipCount, 7, "All 7 real ffmpeg-encoded Ogg Opus fixture clips must decode on hardware")
        print(
            String(
                format: "VIPI_OPUS_HW_SUMMARY clips=%d total_decode_ms=%.2f avg_decode_ms=%.2f",
                decodedClipCount, totalDecodeMs, totalDecodeMs / Double(decodedClipCount)
            )
        )

        // Malformed container & duration cap guards.
        XCTAssertThrowsError(try OggOpusDecoder.decode(Data())) { err in
            XCTAssertEqual(err as? OggOpusDecoderError, .emptyInput)
        }
        XCTAssertThrowsError(try OggOpusDecoder.decode(Data("NOPE01234567890123456789012345".utf8))) { err in
            XCTAssertEqual(err as? OggOpusDecoderError, .invalidOggMagic)
        }

        // 450 * 20 ms = 9.0 s > 8.0 s hard cap.
        let oversizedOgg = Self.makeSyntheticOggOpus(packetCount: 450, tocByte: 0x78)
        XCTAssertThrowsError(try OggOpusDecoder.decode(oversizedOgg)) { err in
            if case .durationLimitExceeded = err as? OggOpusDecoderError {
                // Expected hard ceiling enforcement.
            } else {
                XCTFail("Expected durationLimitExceeded, got \(err)")
            }
        }
    }

    // MARK: - 2. Anchor-Speaker DSP Word Stitching + Piper/TTS Bridge + AVAudioEngine Playback

    func testAnchorSpeakerDSPStitchingPausesRoomToneTimedWordsAndTimePitchPlayback() async throws {
        let (store, root, suite) = try makeIsolatedStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        let (esData, _) = try loadValidFixture(named: "es_core_two_accents")
        try store.installCorePackData(esData, language: "es")

        // Synthesize a genuine TTS fallback clip for rare missing word "amigo" using Apple/local voice.
        let utterance = "¡Cómo, estás cafetería amigo!"
        let normalDecision = PronunciationCycleDecision(
            mode: .humanWordsNormal, stepIndex: 1, totalSteps: 5, playbackRate: 1.0,
            usesWholePhraseClip: false, preferAlternateAccent: false,
            badgeKey: "human_words", accentLabel: "es-MX", speakerLabel: "Marreromarco"
        )
        let slowDecision = PronunciationCycleDecision(
            mode: .humanSlow, stepIndex: 2, totalSteps: 5, playbackRate: 0.78,
            usesWholePhraseClip: false, preferAlternateAccent: false,
            badgeKey: "human_slow", accentLabel: "es-MX", speakerLabel: "Marreromarco"
        )

        final class TokenRecorder: @unchecked Sendable {
            private let lock = NSLock()
            private var values: [String] = []
            func append(_ token: String) {
                lock.lock()
                values.append(token)
                lock.unlock()
            }
            var snapshot: [String] {
                lock.lock()
                defer { lock.unlock() }
                return values
            }
        }
        let bridgedRecorder = TokenRecorder()
        let bridgePCM: HumanSpeechStitcher.TTSWordBridge = { word, language in
            bridgedRecorder.append(word)
            // Render genuine synthesized voice PCM for the missing word.
            if let voice = try? await LocalVoice(language: language) {
                let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("bridge-\(UUID()).caf")
                defer { try? FileManager.default.removeItem(at: tmp) }
                if let rendered = try? await voice.renderToMemory(word, fallbackURL: tmp), let pcm = rendered.pcm {
                    return pcm
                }
            }
            // Deterministic 22_050 Hz tone fallback only if OS voice is absent on device.
            let sr = 22_050.0
            let count = Int(sr * 0.12)
            let tone = (0..<count).map { i in Float(0.2 * sin(2.0 * .pi * 220.0 * Double(i) / sr)) }
            return BufferedPCM(sampleRate: sr, channels: 1, samples: tone)
        }

        let stitchStart = ProcessInfo.processInfo.systemUptime
        let normalStitchedOpt = try await HumanSpeechStitcher.renderSpan(
            text: utterance, language: "es", decision: normalDecision,
            store: store, allowNetwork: false, ttsWordBridge: bridgePCM
        )
        let normalStitched = try XCTUnwrap(normalStitchedOpt)
        let stitchNormalMs = (ProcessInfo.processInfo.systemUptime - stitchStart) * 1000.0
        let slowStitchedOpt = try await HumanSpeechStitcher.renderSpan(
            text: utterance, language: "es", decision: slowDecision,
            store: store, allowNetwork: false, ttsWordBridge: bridgePCM
        )
        let slowStitched = try XCTUnwrap(slowStitchedOpt)

        XCTAssertEqual(normalStitched.humanWordCount, 3)
        XCTAssertEqual(normalStitched.bridgedWordCount, 1)
        XCTAssertEqual(normalStitched.anchorSpeakerName, "Marreromarco")
        XCTAssertEqual(normalStitched.accentCode, "es-MX")
        XCTAssertEqual(bridgedRecorder.snapshot.first?.lowercased(), "amigo")

        let normalPCM = try XCTUnwrap(normalStitched.rendered.pcm)
        let slowPCM = try XCTUnwrap(slowStitched.rendered.pcm)
        XCTAssertEqual(normalPCM.sampleRate, 24_000, accuracy: 0.001)
        XCTAssertEqual(normalPCM.channels, 1)

        // Verify sample-exact timedWords marks & exact punctuation gaps (140 ms comma, 65 ms standard; 240/180 ms slow).
        let expectedSpans = PronunciationTextNormalizer.tokenize(utterance, language: "es")
        XCTAssertEqual(normalStitched.rendered.marks.count, 4)
        XCTAssertEqual(slowStitched.rendered.marks.count, 4)
        for i in 0..<4 {
            let m = normalStitched.rendered.marks[i]
            XCTAssertEqual(m.start, expectedSpans[i].startUTF16)
            XCTAssertEqual(m.length, expectedSpans[i].endUTF16 - expectedSpans[i].startUTF16)
            XCTAssertEqual(m.source, i < 3 ? "human_vpack" : "piper_bridge")
        }

        let normalCommaGapFrames =
            (normalStitched.rendered.marks[1].byteSampleOffset
                - (normalStitched.rendered.marks[0].endByteSampleOffset ?? 0)) / 4
        let normalWordGapFrames =
            (normalStitched.rendered.marks[2].byteSampleOffset
                - (normalStitched.rendered.marks[1].endByteSampleOffset ?? 0)) / 4
        XCTAssertEqual(normalCommaGapFrames, 140 * 24, "Exact 140 ms comma pause at 24 kHz")
        XCTAssertEqual(normalWordGapFrames, 65 * 24, "Exact 65 ms normal word gap at 24 kHz")

        let slowCommaGapFrames =
            (slowStitched.rendered.marks[1].byteSampleOffset
                - (slowStitched.rendered.marks[0].endByteSampleOffset ?? 0)) / 4
        let slowWordGapFrames =
            (slowStitched.rendered.marks[2].byteSampleOffset
                - (slowStitched.rendered.marks[1].endByteSampleOffset ?? 0)) / 4
        XCTAssertEqual(slowCommaGapFrames, 240 * 24, "Exact 240 ms slow comma pause at 24 kHz")
        XCTAssertEqual(slowWordGapFrames, 180 * 24, "Exact 180 ms slow study gap at 24 kHz")

        // Verify -62 dBFS filtered room-tone floor inside the comma gap (not digital zero!).
        let gapStart = (normalStitched.rendered.marks[0].endByteSampleOffset ?? 0) / 4
        let gapEnd = normalStitched.rendered.marks[1].byteSampleOffset / 4
        let gapSlice = normalPCM.samples[gapStart..<gapEnd]
        var gapSq: Double = 0
        for s in gapSlice { gapSq += Double(s) * Double(s) }
        let gapRms = sqrt(gapSq / Double(gapSlice.count))
        let gapDbfs = 20.0 * log10(max(gapRms, 1e-12))
        XCTAssertGreaterThan(gapDbfs, -68.0, "Inter-word gap must carry subtle filtered room tone, not digital zero")
        XCTAssertLessThan(gapDbfs, -56.0, "Inter-word room tone must remain quiet around -62 dBFS")

        print(
            String(
                format: "VIPI_STITCH_HW stitch_ms=%.2f normal_samples=%d slow_samples=%d gap_dbfs=%.2f",
                stitchNormalMs, normalPCM.samples.count, slowPCM.samples.count, gapDbfs
            )
        )

        // Play stitched human audio through real SpeechPlayback AVAudioEngine + AVAudioUnitTimePitch at 1.0x & 0.78x.
        let testClock = MutableClock(500.0)
        let player = SpeechPlayback(pronunciationStore: store, clock: { testClock.now })
        defer { player.close() }
        player.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        try await waitForNativeVoicePreparation(player)

        // Step 0 (HUMAN_PHRASE_NORMAL 1.0x) on "¿Cómo estás?" -> Step 1 (HUMAN_WORDS_NORMAL 1.0x) -> Step 2 (HUMAN_SLOW 0.78x)
        let phrase = "¿Cómo estás?"
        player.cycleTap(message: "hw-stitch-msg", spans: [(phrase, "es")])
        XCTAssertEqual(player.activePronunciationDecision?.mode, .humanPhraseNormal)
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)
        try await waitForCompletion(of: "hw-stitch-msg", on: player)

        testClock.now = 502.0
        player.cycleTap(message: "hw-stitch-msg", spans: [(phrase, "es")])
        XCTAssertEqual(player.activePronunciationDecision?.mode, .humanWordsNormal)
        var rateAtNormal: Float?
        var centsAtNormal: Float?
        var wordsAtNormal = Set<String>()
        try await waitForCompletion(of: "hw-stitch-msg", on: player) {
            if player.state == .playing {
                rateAtNormal = rateAtNormal ?? player.activeTimePitchRate
                centsAtNormal = centsAtNormal ?? player.activeTimePitchCents
            }
            if let word = player.activeWord { wordsAtNormal.insert(word.text.lowercased()) }
        }
        XCTAssertEqual(try XCTUnwrap(rateAtNormal), 1.0, accuracy: 0.001)
        XCTAssertEqual(try XCTUnwrap(centsAtNormal), 0.0, accuracy: 0.001)
        XCTAssertFalse(wordsAtNormal.isEmpty, "Sample-exact timedWords must fire activeWord during human playback")

        testClock.now = 504.0
        player.cycleTap(message: "hw-stitch-msg", spans: [(phrase, "es")])
        XCTAssertEqual(player.activePronunciationDecision?.mode, .humanSlow)
        XCTAssertEqual(player.activePronunciationDecision?.preferAlternateAccent, true)
        XCTAssertEqual(player.activeRate, 0.78, accuracy: 0.001)
        var rateAtSlow: Float?
        var centsAtSlow: Float?
        try await waitForCompletion(of: "hw-stitch-msg", on: player) {
            if player.state == .playing {
                rateAtSlow = rateAtSlow ?? player.activeTimePitchRate
                centsAtSlow = centsAtSlow ?? player.activeTimePitchCents
            }
        }
        XCTAssertEqual(try XCTUnwrap(rateAtSlow), 0.78, accuracy: 0.001)
        XCTAssertEqual(try XCTUnwrap(centsAtSlow), 0.0, accuracy: 0.001)
    }

    // MARK: - 3. Live Loopback Stage 2 Privacy CDN Fetch, Zero Auth Headers, Bloom/Offline Gates & LRU Eviction

    func testLiveLoopbackStage2PrivacyBucketFetchZeroIdentityHeadersGatesCrcRejectionAndLRUEviction() async throws {
        let server = try LoopbackCdnServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let (arData, _) = try loadValidFixture(named: "ar_bucket_single_term")
        let corruptData = try loadInvalidFixtureData(named: "bad_crc32c")

        let bucketCount = 512
        let validKey = "نعم"
        let corruptKey = "فساد"
        let validHex = VpackBucketKey.bucketHex(language: "ar", canonicalKey: validKey, bucketCount: bucketCount)
        let corruptHex = VpackBucketKey.bucketHex(language: "ar", canonicalKey: corruptKey, bucketCount: bucketCount)
        XCTAssertNotEqual(validHex, corruptHex)

        server.setRoute("/v1/ar/b/\(validHex).vpack", body: arData)
        server.setRoute("/v1/ar/b/\(corruptHex).vpack", body: corruptData)

        let (store, root, suite) = try makeIsolatedStore(baseURL: baseURL, allowLoopbackHTTP: true)
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        store.setBucketCount(bucketCount, for: "ar")

        // Gate 1: Missing Bloom filter -> 0 network calls.
        let missNoBloom = await store.lookupTerm(rawText: "نَعَم", language: "ar")
        XCTAssertNil(missNoBloom)
        XCTAssertEqual(server.recordedRequests().count, 0, "Missing Bloom filter must send 0 network requests")

        // Install valid VBF1 Bloom filter containing only [validKey, corruptKey].
        let bloom = VpackBloomFilter.build(
            language: "ar", canonicalKeys: [validKey, corruptKey], bitCount: 2_048, hashCount: 7)
        try store.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: bucketCount)

        // Gate 2: Bloom miss -> 0 network calls.
        let missBloom = await store.lookupTerm(rawText: "لا", language: "ar")
        XCTAssertNil(missBloom)
        XCTAssertEqual(server.recordedRequests().count, 0, "Bloom negative must send 0 network requests")

        // Gate 3: "Offline pronunciations only" ON -> 0 network calls even on Bloom positive!
        store.offlineOnly = true
        let blockedOffline = await store.lookupTerm(rawText: "نَعَم", language: "ar")
        XCTAssertNil(blockedOffline)
        XCTAssertEqual(server.recordedRequests().count, 0, "Offline-only toggle must send 0 network requests")

        // Gate 4: Live Stage 2 fetch with ZERO identity headers + real Ogg Opus decode + LRU cache hit.
        store.offlineOnly = false
        let fetchedOpt = await store.lookupTerm(rawText: "نَعَم!", language: "ar")
        let fetched = try XCTUnwrap(fetchedOpt)
        XCTAssertEqual(fetched.stage, .bucketFetched)
        XCTAssertEqual(fetched.term.canonicalKey, validKey)
        XCTAssertEqual(server.recordedRequests().count, 1)

        let req = try XCTUnwrap(server.recordedRequests().first)
        XCTAssertEqual(req.method, "GET")
        XCTAssertEqual(req.path, "/v1/ar/b/\(validHex).vpack")
        for (headerKey, _) in req.headers {
            XCTAssertNotEqual(headerKey, "authorization", "CDN request must NEVER send Authorization header")
            XCTAssertNotEqual(headerKey, "cookie", "CDN request must NEVER send Cookie header")
            XCTAssertFalse(headerKey.hasPrefix("x-vipi-"), "CDN request must NEVER send X-Vipi-* header: \(headerKey)")
        }

        // Decode real fetched Arabic Ogg Opus clip on hardware.
        let fetchedAudio = fetched.reader.readClipAudio(for: try XCTUnwrap(fetched.term.clips.first))
        let decodedAr = try OggOpusDecoder.decode(fetchedAudio)
        XCTAssertEqual(decodedAr.sampleRate, 24_000, accuracy: 0.001)
        XCTAssertGreaterThan(decodedAr.samples.map(abs).max() ?? 0, 0.02)

        // Second lookup must hit Stage 2 local LRU cache with 0 additional network calls.
        let cachedHitOpt = await store.lookupTerm(rawText: "نَعَم", language: "ar")
        let cachedHit = try XCTUnwrap(cachedHitOpt)
        XCTAssertEqual(cachedHit.stage, .bucketCache)
        XCTAssertEqual(server.recordedRequests().count, 1, "Second lookup must hit local LRU with 0 network calls")

        // Gate 5: CRC-corrupted bucket is rejected and NEVER cached.
        let corruptRes = await store.lookupTerm(rawText: corruptKey, language: "ar")
        XCTAssertNil(corruptRes)
        XCTAssertEqual(server.recordedRequests().count, 2)
        XCTAssertFalse(
            store.storage.cachedBucketRelativePaths().contains("ar/\(corruptHex).vpack"),
            "CRC-corrupted bucket must never be persisted into LRU cache"
        )

        // Gate 6: Strict HTTPS-only check on production default client (`allowLoopbackHTTP == false`).
        let prodClient = PronunciationCdnClient(baseURL: baseURL, allowLoopbackHTTP: false)
        do {
            _ = try await prodClient.fetchBucket(language: "ar", bucketHex: validHex)
            XCTFail("Production CDN client must reject non-HTTPS URLs")
        } catch let error as PronunciationCdnError {
            XCTAssertEqual(error, .insecureURL)
        }

        // Gate 7: Deterministic LRU eviction strictly enforces byte cap.
        let bucketBytes = Int64(arData.count)
        let capBytes = bucketBytes * 2 + 64  // Fits 2 buckets, must evict oldest when 3rd arrives.
        let (lruStore, lruRoot, lruSuite) = try makeIsolatedStore(maxBucketCacheBytes: capBytes)
        defer {
            UserDefaults.standard.removePersistentDomain(forName: lruSuite)
            try? FileManager.default.removeItem(at: lruRoot)
        }
        _ = try lruStore.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "01")
        _ = try lruStore.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "02")
        // Touch bucket "01" so "02" becomes least recently used.
        XCTAssertNotNil(lruStore.storage.loadCachedBucket(language: "ar", bucketHex: "01"))
        _ = try lruStore.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "03")

        let remaining = lruStore.storage.cachedBucketRelativePaths()
        XCTAssertLessThanOrEqual(lruStore.storage.totalBucketCacheBytes(), capBytes)
        XCTAssertEqual(remaining, ["ar/01.vpack", "ar/03.vpack"], "LRU must evict least-recently-used bucket 02")
    }

    // MARK: - 4. Full 5-State 1-Tap Degrading Cycle (Bubble + LiveComposerLens)

    func testFiveStateDegradingCycleAcrossSpeechPlaybackAndLiveComposerLens() async throws {
        let (store, root, suite) = try makeIsolatedStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        let (esData, _) = try loadValidFixture(named: "es_core_two_accents")
        try store.installCorePackData(esData, language: "es")

        let testClock = MutableClock(1_000.0)
        let speech = SpeechPlayback(pronunciationStore: store, clock: { testClock.now })
        defer { speech.close() }
        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        try await waitForNativeVoicePreparation(speech)

        let spans = [(text: "¿Cómo estás?", language: "es")]
        let expectedModes: [(PronunciationPlaybackMode, Double, String)] = [
            (.humanPhraseNormal, 1.0, "Human · Mexico"),
            (.humanWordsNormal, 1.0, "Human · Mexico"),
            (.humanSlow, 0.78, "Human · Spain · Slow"),
            (.neuralTtsNormal, 1.0, "Neural"),
            (.neuralTtsSlow, 0.78, "Neural · Slow"),
            (.humanPhraseNormal, 1.0, "Human · Mexico")  // Wraps cleanly back to start!
        ]

        for (step, expected) in expectedModes.enumerated() {
            testClock.now += 0.5
            speech.cycleTap(message: "cycle-bubble", spans: spans)
            let decision = try XCTUnwrap(speech.activePronunciationDecision, "Missing decision at step \(step)")
            XCTAssertEqual(decision.mode, expected.0, "Mode mismatch at step \(step)")
            XCTAssertEqual(speech.activeRate, expected.1, accuracy: 0.001, "Rate mismatch at step \(step)")
            XCTAssertEqual(speech.transientModeMessageID, "cycle-bubble")
            XCTAssertEqual(speech.transientModeLabel, expected.2, "Badge label mismatch at step \(step)")
        }

        // Wait past 12s idle window -> resets cleanly to step 0 (HUMAN_PHRASE_NORMAL).
        speech.stop()
        testClock.now += 15.0
        speech.cycleTap(message: "cycle-bubble", spans: spans)
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanPhraseNormal)
        speech.stop()

        // Verify LiveComposerLensController drives the exact same 1-tap degrading cycle via `toggleSpeech()`.
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { _, _ in "¿Cómo estás?" }
        )
        defer { immersion.close() }
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)

        let lens = LiveComposerLensController()
        defer { lens.teardown() }
        lens.bind(immersion: immersion, speech: speech, speechScopeID: "hw-test", enabled: true)
        await lens.refreshPairReadiness()
        lens.handleTextChange("How are you?")
        let lensDeadline = ContinuousClock.now.advanced(by: .seconds(4))
        while !lens.lensVisible && ContinuousClock.now < lensDeadline {
            try await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertTrue(lens.lensVisible, "LiveComposerLens must enter immersed preview")
        XCTAssertTrue(lens.canSpeak)

        testClock.now += 1.0
        lens.toggleSpeech()
        XCTAssertEqual(speech.activeMessage, lens.composerSpeechID)
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanPhraseNormal)
        XCTAssertEqual(speech.transientModeMessageID, lens.composerSpeechID)

        testClock.now += 0.4
        lens.toggleSpeech()
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanWordsNormal)

        testClock.now += 0.4
        lens.toggleSpeech()
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanSlow)
        XCTAssertEqual(speech.activeRate, 0.78, accuracy: 0.001)
        speech.stop()
    }

    // MARK: - 5. Atomic Privacy Erasure (AccountDeletion + SignOut) & Attribution Registry

    private final class IsolatedReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        func authorizationStatus() async -> UNAuthorizationStatus { .authorized }
        func requestAlertAndSoundAuthorization() async throws -> Bool { true }
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    func testAtomicPrivacyErasureOnAccountDeletionAndSignOutAndAttributionRegistry() async throws {
        let appSupport = try FileManager.default.url(
            for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let (isolated, isoRoot, isoSuite) = try makeIsolatedStore(parentDirectory: appSupport)
        let isoDefaults = try XCTUnwrap(UserDefaults(suiteName: isoSuite))
        let (esData, _) = try loadValidFixture(named: "es_core_two_accents")
        let (arData, _) = try loadValidFixture(named: "ar_bucket_single_term")

        let savedKeychain = ["session", "pending-sign-in", "pending-identity-link"].map {
            ($0, try? KeychainStore.read(account: $0))
        }
        let savedGrant = try? NotificationAccess.grant()
        let savedDefaultsKeys = [
            "onboardingStep", "knownLanguage", "targetLanguage", "immersionMode", "guestMode",
            "full-message-gestures-v1-seen", "voiceNoteCaptionsEnabled", "invitationUsername",
            "pendingNotificationPreviews",
            AuthenticationManager.ephemeralNextSignInKey
        ]
        let savedDefaults: [(String, Any?)] = savedDefaultsKeys.map { ($0, UserDefaults.standard.object(forKey: $0)) }
        let savedSharedOfflineOnly = UserDefaults.standard.object(
            forKey: NativePronunciationStore.offlineOnlyDefaultsKey)

        try isolated.installCorePackData(esData, language: "es")
        let esBloom = VpackBloomFilter.build(
            language: "es", canonicalKeys: ["cafetería"], bitCount: 2_048, hashCount: 7)
        try isolated.installBloomFilterData(esBloom.encode(), language: "es", bucketCount: 512)
        let bloom = VpackBloomFilter.build(language: "ar", canonicalKeys: ["نعم"], bitCount: 2_048, hashCount: 7)
        try isolated.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: 512)
        _ = try isolated.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "1b9")

        defer {
            isoDefaults.removePersistentDomain(forName: isoSuite)
            try? FileManager.default.removeItem(at: isoRoot)
            for (key, data) in savedKeychain {
                if let data { try? KeychainStore.save(data, account: key) } else { KeychainStore.delete(account: key) }
            }
            if let savedGrant {
                try? NotificationAccess.authorize(savedGrant)
            } else {
                try? NotificationAccess.revoke()
            }
            for (key, value) in savedDefaults {
                if let value {
                    UserDefaults.standard.set(value, forKey: key)
                } else {
                    UserDefaults.standard.removeObject(forKey: key)
                }
            }
            if let savedSharedOfflineOnly {
                UserDefaults.standard.set(
                    savedSharedOfflineOnly, forKey: NativePronunciationStore.offlineOnlyDefaultsKey)
            } else {
                UserDefaults.standard.removeObject(forKey: NativePronunciationStore.offlineOnlyDefaultsKey)
            }
        }

        // Attribution registry must surface speakers & SPDX licenses from both Stage 1 and Stage 2 packs.
        let credits = isolated.loadedAttributionEntries()
        XCTAssertTrue(
            credits.contains {
                $0.speakerName == "Marreromarco" && $0.source == "Lingua Libre" && $0.licenseSPDX == "CC-BY-SA-4.0"
            },
            "Expected Lingua Libre attribution in \(credits)"
        )
        XCTAssertTrue(
            credits.contains {
                $0.speakerName == "Carmen_ES" && $0.source == "Common Voice" && $0.licenseSPDX == "CC0-1.0"
            },
            "Expected Common Voice attribution in \(credits)"
        )
        XCTAssertTrue(
            credits.contains {
                $0.speakerName == "Zinou2go" && $0.source == "Lingua Libre" && $0.licenseSPDX == "CC-BY-4.0"
            },
            "Expected Stage 2 Arabic bucket attribution in \(credits)"
        )

        let bucketRoot = try isolated.storage.bucketCacheDirectory()
        XCTAssertTrue(FileManager.default.fileExists(atPath: bucketRoot.path))
        XCTAssertFalse(isolated.storage.cachedBucketRelativePaths().isEmpty)

        // 1. AccountDeletion.eraseLocal must unconditionally wipe Stage 2 LRU buckets, Bloom filters,
        //    AND offlineOnly suite/in-memory state while leaving Stage 1 offline Core Packs intact.
        isolated.offlineOnly = true
        XCTAssertTrue(isoDefaults.bool(forKey: NativePronunciationStore.offlineOnlyDefaultsKey))
        let record = DeletionRecord(
            account: UUID(),
            userID: "user_pron_erase_\(UUID().uuidString)",
            secret: String(repeating: "x", count: 43),
            createdAt: Date(),
            phase: .requested
        )
        try await AccountDeletion.eraseLocal(
            record,
            reminderCenter: IsolatedReminderCenter(),
            pronunciationStore: isolated
        )
        XCTAssertFalse(isolated.offlineOnly, "AccountDeletion.eraseLocal must reset offlineOnly in memory")
        XCTAssertNil(
            isoDefaults.object(forKey: NativePronunciationStore.offlineOnlyDefaultsKey),
            "AccountDeletion.eraseLocal must remove offlineOnly key from the injected store's UserDefaults"
        )
        XCTAssertFalse(
            FileManager.default.fileExists(atPath: bucketRoot.path),
            "AccountDeletion.eraseLocal must wipe Stage 2 PronunciationBuckets cache"
        )
        XCTAssertNil(isolated.storage.loadBloomFilter(language: "ar"))
        XCTAssertNil(isolated.storage.loadBloomFilter(language: "es"))
        XCTAssertNotNil(
            isolated.storage.loadCorePack(language: "es"),
            "Stage 1 account-independent offline Core Pack must remain available"
        )

        // 2. AuthenticationManager.signOutLocally must wipe Stage 2 LRU buckets and any Bloom filter
        //    whose language has no installed Stage 1 Core Pack (while preserving installed Core Pack Blooms).
        try isolated.installBloomFilterData(esBloom.encode(), language: "es", bucketCount: 512)
        let orphanBloom = VpackBloomFilter.build(
            language: "zz", canonicalKeys: ["test"], bitCount: 2_048, hashCount: 7)
        try isolated.installBloomFilterData(orphanBloom.encode(), language: "zz", bucketCount: 512)
        try isolated.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: 512)
        _ = try isolated.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "1b9")
        XCTAssertTrue(FileManager.default.fileExists(atPath: bucketRoot.path))

        let auth = AuthenticationManager(
            qualificationKeychainRead: { _ in nil },
            qualificationKeychainSave: { _, _ in }
        )
        auth.signOutLocally(pronunciationStore: isolated)
        XCTAssertFalse(
            FileManager.default.fileExists(atPath: bucketRoot.path),
            "AuthenticationManager.signOutLocally must wipe Stage 2 PronunciationBuckets cache"
        )
        XCTAssertNil(
            isolated.storage.loadBloomFilter(language: "zz"),
            "signOutLocally must wipe Bloom filters without an installed Core Pack"
        )
        XCTAssertNil(
            isolated.storage.loadBloomFilter(language: "ar"),
            "signOutLocally must wipe Arabic Bloom filter when no Arabic Core Pack is installed"
        )
        XCTAssertNotNil(
            isolated.storage.loadBloomFilter(language: "es"),
            "signOutLocally must preserve Bloom filters for installed Stage 1 Core Packs"
        )
    }

    // MARK: - 6. Wave 4B Audit: Zero-Copy openVerified, PackKind Enforcement, Debounced LRU & Off-Main Attribution

    func testZeroCopyOpenVerifiedPackKindEnforcementAndDebouncedTouchBucket() async throws {
        let (store, root, suite) = try makeIsolatedStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        let (esCoreData, _) = try loadValidFixture(named: "es_core_two_accents")
        let (arBucketData, _) = try loadValidFixture(named: "ar_bucket_single_term")

        // Enforce packKind == .core on Core Pack install and .bucket on Bucket install.
        XCTAssertThrowsError(try store.storage.installVerifiedCorePackData(arBucketData, language: "ar")) { err in
            XCTAssertEqual(err as? VpackError, .invalidPackKind)
        }
        XCTAssertThrowsError(try store.storage.storeVerifiedBucket(esCoreData, language: "es", bucketHex: "01")) {
            err in
            XCTAssertEqual(err as? VpackError, .invalidPackKind)
        }

        // Valid installs + runtime zero-copy .mappedIfSafe openVerified loads.
        try store.installCorePackData(esCoreData, language: "es")
        let loadedCore = try XCTUnwrap(store.storage.loadCorePack(language: "es"))
        XCTAssertEqual(loadedCore.reader.header.packKind, .core)
        XCTAssertNotNil(loadedCore.reader.lookup("cafetería"))

        let storedBucket = try store.storage.storeVerifiedBucket(arBucketData, language: "ar", bucketHex: "1b9")
        XCTAssertEqual(storedBucket.header.packKind, .bucket)
        let loadedBucket = try XCTUnwrap(store.storage.loadCachedBucket(language: "ar", bucketHex: "1b9"))
        XCTAssertEqual(loadedBucket.header.packKind, .bucket)
        let term = try XCTUnwrap(loadedBucket.lookup("نعم"))
        let clip = try XCTUnwrap(term.clips.first)
        XCTAssertGreaterThan(try loadedBucket.readClipAudioVerified(for: clip).count, 4)

        // Debounced touchBucket updates in-memory LRU immediately without synchronous disk rewrite, then flushes off-Main.
        let lruFile = try store.storage.bucketCacheDirectory().appendingPathComponent("lru-index.json")
        let beforeFlushData = try Data(contentsOf: lruFile)
        store.storage.touchBucket(language: "ar", bucketHex: "1b9", bytes: Int64(arBucketData.count))
        let immediateAfterTouchData = try Data(contentsOf: lruFile)
        XCTAssertEqual(
            beforeFlushData, immediateAfterTouchData,
            "touchBucket must debounce off-Main instead of rewriting lru-index.json synchronously")
        try await Task.sleep(for: .milliseconds(700))
        let flushedAfterDebounceData = try Data(contentsOf: lruFile)
        XCTAssertNotEqual(
            beforeFlushData, flushedAfterDebounceData,
            "Debounced touchBucket must flush updated LRU sequence to disk asynchronously")

        // Off-Main attribution collection via openVerified returns speakers from both Core & Bucket packs.
        let credits = await store.loadAttributionEntries()
        XCTAssertTrue(credits.contains { $0.speakerName == "Marreromarco" })
        XCTAssertTrue(credits.contains { $0.speakerName == "Zinou2go" })
    }

    // MARK: - 7. Wave 4B Audit: Block All HTTP Redirects, Catalog Host Hijack, Byte Caps & NoticesView Scheme Allowlist

    func testCdnBlocksAllRedirectsCatalogHostHijackEnforcesByteCapsAndNoticesSchemeAllowlist() async throws {
        // 1. Aligned byte caps with Android & PronunciationCatalogParser (25 MB decimal).
        XCTAssertEqual(PronunciationCdnClient.maxCorePackBytes, PronunciationCatalogParser.maxCorePackBytes)
        XCTAssertEqual(PronunciationCdnClient.maxBucketBytes, 2 * 1024 * 1024)

        // 2. Catalog path traversal & host/query/fragment hijack rejection.
        let prodClient = PronunciationCdnClient(
            baseURL: URL(string: "https://voices.mambovipi.app")!, allowLoopbackHTTP: false)
        for badPath in [
            "https://evil.example/v1/es/core.vpack",
            "http://evil.example/v1/es/core.vpack",
            "//evil.example/v1/es/core.vpack",
            "v1/es/core.vpack?uid=123",
            "v1/es/core.vpack#frag",
            "../secret.vpack",
            "v1/es\\evil.vpack"
        ] {
            XCTAssertThrowsError(try prodClient.resolvedURL(relativePath: badPath), "Must reject \(badPath)") { err in
                XCTAssertEqual(err as? PronunciationCdnError, .insecureURL)
            }
        }
        XCTAssertFalse(prodClient.isAllowedURL(URL(string: "https://evil.example/v1/es/core.vpack")!))
        XCTAssertFalse(prodClient.isAllowedURL(URL(string: "https://voices.mambovipi.app:8443/v1/es/core.vpack")!))
        XCTAssertTrue(prodClient.isAllowedURL(URL(string: "https://voices.mambovipi.app/v1/es/core.vpack")!))
        XCTAssertTrue(prodClient.isAllowedURL(URL(string: "https://voices.mambovipi.app:443/v1/es/core.vpack")!))

        // 3. Live loopback HTTP server serving 302 redirect (both cross-origin AND same-origin) -> HARD REJECTED!
        let server = try LoopbackCdnServer()
        let baseURL = try await server.start()
        defer { server.stop() }
        let (arData, _) = try loadValidFixture(named: "ar_bucket_single_term")
        server.setRoute(
            "/v1/ar/b/01.vpack",
            status: 302,
            contentType: "text/plain",
            body: Data(),
            headers: ["Location": "https://evil.example/tracker.vpack"])
        server.setRoute(
            "/v1/ar/b/02.vpack",
            status: 302,
            contentType: "text/plain",
            body: Data(),
            headers: ["Location": "\(baseURL.absoluteString)/v1/ar/b/03.vpack"])
        server.setRoute("/v1/ar/b/03.vpack", body: arData)

        let loopbackClient = PronunciationCdnClient(baseURL: baseURL, allowLoopbackHTTP: true)
        for hex in ["01", "02"] {
            do {
                _ = try await loopbackClient.fetchBucket(language: "ar", bucketHex: hex)
                XCTFail("Redirect on bucket \(hex) must be hard-rejected")
            } catch let error as PronunciationCdnError {
                XCTAssertEqual(error, .insecureRedirect)
            }
        }
        XCTAssertFalse(
            server.recordedRequests().contains(where: { $0.path == "/v1/ar/b/03.vpack" }),
            "Client must NEVER follow HTTP redirects")

        // 4. NoticesView attribution URL scheme allowlist (`https`/`http` only).
        XCTAssertNotNil(NoticesView.allowedAttributionURL("https://lingualibre.org/wiki/Q1"))
        XCTAssertNotNil(NoticesView.allowedAttributionURL("http://example.org/license"))
        XCTAssertNil(NoticesView.allowedAttributionURL("javascript:alert(1)"))
        XCTAssertNil(NoticesView.allowedAttributionURL("tel:+15551234567"))
        XCTAssertNil(NoticesView.allowedAttributionURL("sms:+15551234567"))
        XCTAssertNil(NoticesView.allowedAttributionURL("file:///etc/passwd"))
        XCTAssertNil(NoticesView.allowedAttributionURL("co.fallsoft.vipi://auth/callback"))
        XCTAssertNil(NoticesView.allowedAttributionURL("data:text/html,<script>alert(1)</script>"))
    }

    // MARK: - 8. Wave 4B Audit: Genuinely Cancellable 1.8s Stage 2 Timeout & Rapid-Tap Cancellation

    func testStage2PrefetchTimeoutAndRapidTapCancellationUnblockImmediately() async throws {
        let server = try LoopbackCdnServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let (arData, _) = try loadValidFixture(named: "ar_bucket_single_term")
        let bucketCount = 512
        let key = "نعم"
        let hex = VpackBucketKey.bucketHex(language: "ar", canonicalKey: key, bucketCount: bucketCount)

        // Simulate a stalled CDN route taking 10 seconds to respond.
        server.setRoute("/v1/ar/b/\(hex).vpack", body: arData, delayMs: 10_000)

        let (store, root, suite) = try makeIsolatedStore(baseURL: baseURL, allowLoopbackHTTP: true)
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        let bloom = VpackBloomFilter.build(language: "ar", canonicalKeys: [key], bitCount: 2_048, hashCount: 7)
        try store.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: bucketCount)

        // 1. Timeout cancellation (0.4s budget vs 10s stalled server) MUST return promptly (< 1.5s), never 10s-15s!
        let timeoutStart = ProcessInfo.processInfo.systemUptime
        await store.prefetchStage2Buckets(for: [("نَعَم", "ar")], timeoutSeconds: 0.4)
        let timeoutElapsed = ProcessInfo.processInfo.systemUptime - timeoutStart
        XCTAssertLessThan(
            timeoutElapsed, 1.5,
            "prefetchStage2Buckets must cancel in-flight fetch at timeout (took \(timeoutElapsed)s)")

        // 2. Rapid-tap parent Task cancellation MUST unblock immediately (< 0.8s) even with a 5.0s timeout!
        let cancelStart = ProcessInfo.processInfo.systemUptime
        let prefetchTask = Task { @MainActor in
            await store.prefetchStage2Buckets(for: [("نَعَم", "ar")], timeoutSeconds: 5.0)
        }
        try await Task.sleep(for: .milliseconds(120))
        prefetchTask.cancel()
        await prefetchTask.value
        let cancelElapsed = ProcessInfo.processInfo.systemUptime - cancelStart
        XCTAssertLessThan(
            cancelElapsed, 0.8,
            "Rapid-tap cancellation must unblock prefetchStage2Buckets immediately (took \(cancelElapsed)s)")
    }

    // MARK: - 9. Production P1-2 & Test Audit P1-1: VipiCore Catalog Parser, Optional Bloom, Fail-Closed & TTL Reset

    func testCdnCatalogParserValidationOptionalBloomFailClosedUnpinnedAndTTLReset() async throws {
        let server = try LoopbackCdnServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let (esData, _) = try loadValidFixture(named: "es_core_two_accents")
        let esSha = SHA256.hash(data: esData).map { String(format: "%02x", $0) }.joined()
        let bloomBytes = VpackBloomFilter.build(
            language: "es", canonicalKeys: ["cafetería"], bitCount: 2_048, hashCount: 7
        ).encode()
        let bloomSha = SHA256.hash(data: bloomBytes).map { String(format: "%02x", $0) }.joined()

        server.setRoute("/v1/es/es-core-v1.vpack", body: esData)
        server.setRoute("/v1/es/bloom-v1.bin", body: bloomBytes)

        let client = PronunciationCdnClient(baseURL: baseURL, allowLoopbackHTTP: true)

        // 1. Valid catalog WITH optional bloom + valid catalog WITH bloom == null (omitted).
        let validCatalogWithBloom: [String: Any] = [
            "schema_version": 1,
            "cdn_base_url": baseURL.absoluteString,
            "languages": [
                [
                    "lang": "es",
                    "pack_rev": 1,
                    "core_pack": [
                        "path": "v1/es/es-core-v1.vpack",
                        "bytes": esData.count,
                        "sha256": esSha,
                        "terms": 4,
                        "clips": 6,
                        "speakers": 2
                    ],
                    "buckets": [
                        "num_buckets": 512,
                        "url_template": "v1/es/b/{bucket_hex}.vpack"
                    ],
                    "bloom": [
                        "path": "v1/es/bloom-v1.bin",
                        "bytes": bloomBytes.count,
                        "sha256": bloomSha
                    ]
                ],
                [
                    "lang": "de",
                    "pack_rev": 1,
                    "core_pack": [
                        "path": "v1/de/de-core-v1.vpack",
                        "bytes": esData.count,
                        "sha256": esSha
                    ],
                    "buckets": [
                        "num_buckets": 256
                    ],
                    "bloom": NSNull(),
                    "future_extra_key": "ignored_for_forward_compat"
                ]
            ]
        ]
        server.setRoute(
            "/v1/catalog-v1.json", contentType: "application/json",
            body: try JSONSerialization.data(withJSONObject: validCatalogWithBloom))

        let parsed = try await client.fetchCatalog()
        XCTAssertEqual(parsed.schemaVersion, 1)
        let esEntry = try XCTUnwrap(parsed.entry(for: "es-MX"))
        XCTAssertEqual(esEntry.buckets.numBuckets, 512)
        XCTAssertEqual(esEntry.bloom?.path, "v1/es/bloom-v1.bin")
        let deEntry = try XCTUnwrap(parsed.entry(for: "de"))
        XCTAssertNil(deEntry.bloom, "Catalog must accept bloom == null cleanly")
        XCTAssertEqual(deEntry.buckets.urlTemplate, "v1/de/b/{bucket_hex}.vpack")

        // 2. Direct fetchBloomFilter + downloadCorePack verification (checksum pass & mismatch fail).
        let fetchedBloom = try await client.fetchBloomFilter(
            language: "es", relativePath: "v1/es/bloom-v1.bin",
            expectedBytes: Int64(bloomBytes.count), expectedSha256: bloomSha)
        XCTAssertEqual(fetchedBloom, bloomBytes)

        let tmpPack = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-direct-core-\(UUID().uuidString).vpack")
        defer { try? FileManager.default.removeItem(at: tmpPack) }
        try await client.downloadCorePack(
            relativePath: "v1/es/es-core-v1.vpack", to: tmpPack,
            expectedBytes: Int64(esData.count), expectedSha256: esSha, onProgress: { _ in })
        XCTAssertEqual(try Data(contentsOf: tmpPack), esData)

        // Wrong SHA-256 or non-64-hex SHA-256 MUST fail closed!
        do {
            try await client.downloadCorePack(
                relativePath: "v1/es/es-core-v1.vpack", to: tmpPack,
                expectedBytes: Int64(esData.count), expectedSha256: String(repeating: "0", count: 64),
                onProgress: { _ in })
            XCTFail("Checksum mismatch must throw")
        } catch let err as PronunciationCdnError {
            XCTAssertEqual(err, .checksumMismatch)
        }
        do {
            try await client.downloadCorePack(
                relativePath: "v1/es/es-core-v1.vpack", to: tmpPack,
                expectedBytes: Int64(esData.count), expectedSha256: "not-a-valid-sha",
                onProgress: { _ in })
            XCTFail("Invalid SHA-256 format must throw")
        } catch let err as PronunciationCdnError {
            XCTAssertEqual(err, .invalidPayload)
        }

        // 3. Malicious / malformed catalogs rejected cleanly (NEVER SIGTRAP!).
        let invalidCatalogs: [(String, [String: Any], PronunciationCatalogError)] = [
            (
                "wrong_schema",
                ["schema_version": 2, "cdn_base_url": baseURL.absoluteString, "languages": []],
                .unsupportedSchemaVersion
            ),
            (
                "non_power_of_2_buckets",
                [
                    "schema_version": 1, "cdn_base_url": baseURL.absoluteString,
                    "languages": [
                        [
                            "lang": "es", "pack_rev": 1,
                            "core_pack": ["path": "v1/es/core.vpack", "bytes": 1024, "sha256": esSha],
                            "buckets": ["num_buckets": 300]
                        ]
                    ]
                ],
                .invalidBucketCount
            ),
            (
                "zero_buckets",
                [
                    "schema_version": 1, "cdn_base_url": baseURL.absoluteString,
                    "languages": [
                        [
                            "lang": "es", "pack_rev": 1,
                            "core_pack": ["path": "v1/es/core.vpack", "bytes": 1024, "sha256": esSha],
                            "buckets": ["num_buckets": 0]
                        ]
                    ]
                ],
                .invalidBucketCount
            ),
            (
                "bad_sha256",
                [
                    "schema_version": 1, "cdn_base_url": baseURL.absoluteString,
                    "languages": [
                        [
                            "lang": "es", "pack_rev": 1,
                            "core_pack": ["path": "v1/es/core.vpack", "bytes": 1024, "sha256": "xyz"],
                            "buckets": ["num_buckets": 512]
                        ]
                    ]
                ],
                .invalidSha256
            ),
            (
                "path_traversal",
                [
                    "schema_version": 1, "cdn_base_url": baseURL.absoluteString,
                    "languages": [
                        [
                            "lang": "es", "pack_rev": 1,
                            "core_pack": ["path": "../evil.vpack", "bytes": 1024, "sha256": esSha],
                            "buckets": ["num_buckets": 512]
                        ]
                    ]
                ],
                .unsafePath
            )
        ]
        for (label, payload, expectedErr) in invalidCatalogs {
            server.setRoute(
                "/v1/catalog-v1.json", contentType: "application/json",
                body: try JSONSerialization.data(withJSONObject: payload))
            do {
                _ = try await client.fetchCatalog()
                XCTFail("Malformed catalog \(label) must be rejected")
            } catch let err as PronunciationCatalogError {
                XCTAssertEqual(err, expectedErr, "Wrong error code for \(label)")
            }
        }

        // 4. NativePronunciationStore: setBucketCount guards against non-power-of-2, missing language fails closed
        //    with ZERO unpinned fallback request, optional bloom succeeds, TTL re-fetches, and reset clears cache!
        let catalogNoBloomEs: [String: Any] = [
            "schema_version": 1,
            "cdn_base_url": baseURL.absoluteString,
            "languages": [
                [
                    "lang": "es",
                    "pack_rev": 1,
                    "core_pack": [
                        "path": "v1/es/es-core-v1.vpack",
                        "bytes": esData.count,
                        "sha256": esSha
                    ],
                    "buckets": ["num_buckets": 512]
                ]
            ]
        ]
        server.setRoute(
            "/v1/catalog-v1.json", contentType: "application/json",
            body: try JSONSerialization.data(withJSONObject: catalogNoBloomEs))

        let clock = MutableClock(100.0)
        let (store, root, suite) = try makeIsolatedStore(
            baseURL: baseURL, allowLoopbackHTTP: true, clock: { clock.now })
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }

        // Non-power-of-2 bucket count must NEVER trap!
        store.setBucketCount(300, for: "es")
        store.setBucketCount(0, for: "es")
        XCTAssertEqual(store.bucketCount(for: "es"), NativePronunciationStore.defaultBucketCount)
        XCTAssertNil(store.cachedLookupTerm(rawText: "hola", language: "es"))

        // Language absent from catalog ("fr") MUST fail closed with explicit `.unavailable` state without synthesizing an unpinned URL!
        XCTAssertTrue(store.startCorePackDownload(language: "fr"))
        let frDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while store.corePackState(for: "fr") != .unavailable && ContinuousClock.now < frDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(store.corePackState(for: "fr"), .unavailable)
        XCTAssertTrue(store.hasCachedCatalog)
        XCTAssertFalse(
            server.recordedRequests().contains(where: { $0.path.contains("/fr/") }),
            "Missing language must fail closed and NEVER attempt an unpinned core pack download")

        // Language present in catalog with omitted `bloom` downloads & installs cleanly reusing cached catalog!
        let catalogFetchesBefore = server.recordedRequests().filter { $0.path == "/v1/catalog-v1.json" }.count
        XCTAssertTrue(store.startCorePackDownload(language: "es"))
        let esDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while ContinuousClock.now < esDeadline {
            if case .installed = store.corePackState(for: "es") { break }
            try await Task.sleep(for: .milliseconds(15))
        }
        guard case .installed(let termCount, _) = store.corePackState(for: "es") else {
            return XCTFail("Expected es core pack installed (got \(store.corePackState(for: "es")))")
        }
        XCTAssertGreaterThan(termCount, 0)
        let catalogFetchesWhileFresh = server.recordedRequests().filter { $0.path == "/v1/catalog-v1.json" }.count
        XCTAssertEqual(catalogFetchesWhileFresh, catalogFetchesBefore, "Fresh cachedCatalog must be reused within TTL")

        // Advance clock past TTL -> next download triggers fresh catalog fetch!
        clock.now += NativePronunciationStore.catalogCacheTTLSeconds + 10.0
        XCTAssertTrue(store.startCorePackDownload(language: "it"))
        let itDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while store.corePackState(for: "it") != .unavailable && ContinuousClock.now < itDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(store.corePackState(for: "it"), .unavailable)
        let catalogFetchesAfterTTL = server.recordedRequests().filter { $0.path == "/v1/catalog-v1.json" }.count
        XCTAssertEqual(catalogFetchesAfterTTL, catalogFetchesBefore + 1, "Expired cachedCatalog must refresh after TTL")

        // resetForAccountDeletion clears cachedCatalog cleanly!
        XCTAssertTrue(store.hasCachedCatalog)
        store.resetForAccountDeletion()
        XCTAssertFalse(store.hasCachedCatalog)
    }

    // MARK: - 10. Test Audit P2-3 & P2-4: Orphan .partial Sweep, Corrupt Self-Delete, Interruption Cadence Reset & Notices

    func testColdStartOrphanPartialSweepCorruptSelfDeleteAudioInterruptionCadenceResetAndNotices() async throws {
        let (store, root, suite) = try makeIsolatedStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        let (esData, _) = try loadValidFixture(named: "es_core_two_accents")
        let (arData, _) = try loadValidFixture(named: "ar_bucket_single_term")

        try store.installCorePackData(esData, language: "es")
        let bloom = VpackBloomFilter.build(language: "ar", canonicalKeys: ["نعم"], bitCount: 2_048, hashCount: 7)
        try store.installBloomFilterData(bloom.encode(), language: "ar", bucketCount: 512)
        _ = try store.storage.storeVerifiedBucket(arData, language: "ar", bucketHex: "1b9")

        // 1. Seed orphan .partial and .tmp-* files in BOTH PronunciationPacks and PronunciationBuckets -> swept cleanly!
        let coreDir = try store.storage.corePacksDirectory()
        let arBucketDir = try store.storage.bucketCacheDirectory().appendingPathComponent("ar", isDirectory: true)
        let orphans = [
            coreDir.appendingPathComponent(".es-core-v1.partial-deadbeef"),
            coreDir.appendingPathComponent("es-core-v1.vpack.tmp-12345"),
            arBucketDir.appendingPathComponent(".1b9.partial-cafebabe"),
            arBucketDir.appendingPathComponent("stale.tmp-999")
        ]
        for file in orphans {
            try Data("orphan".utf8).write(to: file)
            XCTAssertTrue(FileManager.default.fileExists(atPath: file.path))
        }
        let removedCount = store.storage.sweepOrphanTemporaryFiles()
        XCTAssertEqual(removedCount, orphans.count)
        for file in orphans {
            XCTAssertFalse(
                FileManager.default.fileExists(atPath: file.path), "Orphan \(file.lastPathComponent) must be swept")
        }
        // Valid packs remain intact after sweep!
        XCTAssertNotNil(store.storage.loadCorePack(language: "es"))
        XCTAssertNotNil(store.storage.loadCachedBucket(language: "ar", bucketHex: "1b9"))

        // 2. Corrupt on-disk .vpack & bloom files MUST auto-delete on load failure so user is never permanently stuck!
        let coreURL = try store.storage.corePackURL(for: "es")
        let bloomURL = try store.storage.bloomFilterURL(for: "ar")
        let bucketURL = try store.storage.bucketURL(language: "ar", bucketHex: "1b9")
        try Data("corrupted-vpack-bytes".utf8).write(to: coreURL)
        try Data("corrupted-bloom-bytes".utf8).write(to: bloomURL)
        try Data("corrupted-bucket-bytes".utf8).write(to: bucketURL)

        XCTAssertNil(store.storage.loadCorePack(language: "es"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: coreURL.path), "Corrupt core pack must self-delete")
        XCTAssertNil(store.storage.loadBloomFilter(language: "ar"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: bloomURL.path), "Corrupt bloom filter must self-delete")
        XCTAssertNil(store.storage.loadCachedBucket(language: "ar", bucketHex: "1b9"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: bucketURL.path), "Corrupt bucket must self-delete")

        // 3. Audio interruption & Bluetooth disconnect MUST stop playback AND reset cycle cadence to step 0!
        try store.installCorePackData(esData, language: "es")
        let testClock = MutableClock(2_000.0)
        let speech = SpeechPlayback(pronunciationStore: store, clock: { testClock.now })
        defer { speech.close() }
        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        try await waitForNativeVoicePreparation(speech)

        let spans = [(text: "¿Cómo estás?", language: "es")]
        // Tap 1 -> step 0 (humanPhraseNormal), then simulate phone call interruption (.began)!
        speech.cycleTap(message: "int-bubble", spans: spans)
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanPhraseNormal)
        NotificationCenter.default.post(
            name: AVAudioSession.interruptionNotification,
            object: nil,
            userInfo: [AVAudioSessionInterruptionTypeKey: AVAudioSession.InterruptionType.began.rawValue])
        let intDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while speech.activeMessage != nil && ContinuousClock.now < intDeadline {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNil(speech.activeMessage)
        // Very next tap within 0.5s MUST restart cleanly at step 0 (.humanPhraseNormal), NOT jump to step 1!
        testClock.now += 0.5
        speech.cycleTap(message: "int-bubble", spans: spans)
        XCTAssertEqual(
            speech.activePronunciationDecision?.mode, .humanPhraseNormal,
            "Audio interruption must reset cycle cadence back to step 0 (matching Android)")

        // Simulate Bluetooth headphone disconnect (.oldDeviceUnavailable) -> also resets cadence to step 0!
        NotificationCenter.default.post(
            name: AVAudioSession.routeChangeNotification,
            object: nil,
            userInfo: [
                AVAudioSessionRouteChangeReasonKey: AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue
            ])
        let btDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while speech.activeMessage != nil && ContinuousClock.now < btDeadline {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNil(speech.activeMessage)
        testClock.now += 0.5
        speech.cycleTap(message: "int-bubble", spans: spans)
        XCTAssertEqual(
            speech.activePronunciationDecision?.mode, .humanPhraseNormal,
            "Bluetooth disconnect must reset cycle cadence back to step 0 (matching Android)")
        speech.stop()

        // 4. NoticesView lists all required open-licensed human pronunciation audio sources & SPDX families!
        let notice = NoticesView.humanPronunciationAudioNoticeText
        for required in [
            "CC0", "CC-BY", "CC-BY-SA",
            "Lingua Libre", "Wikimedia Commons", "Wiktionary",
            "Shtooka", "Tatoeba", "Google FLEURS", "Mozilla Common Voice"
        ] {
            XCTAssertTrue(notice.contains(required), "NoticesView must list \(required)")
        }
    }

    // MARK: - Helpers

    private func waitForCompletion(
        of messageID: String,
        on player: SpeechPlayback,
        onPoll: (() -> Void)? = nil
    ) async throws {
        let deadline = ContinuousClock.now.advanced(by: .seconds(20))
        while player.activeMessage == messageID && ContinuousClock.now < deadline {
            onPoll?()
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNil(player.activeMessage, "Playback of \(messageID) did not finish in time")
        XCTAssertEqual(player.lastCompletion?.message, messageID)
        XCTAssertEqual(player.lastCompletion?.succeeded, true)
    }

    /// Builds a syntactically valid Ogg Opus byte stream with `packetCount` minimal 2-byte Opus frames
    /// to test `OggOpusDecoder`'s hard 8s / 192_000-sample output ceiling.
    private static func makeSyntheticOggOpus(packetCount: Int, tocByte: UInt8) -> Data {
        func makePage(headerType: UInt8, granule: Int64, serial: UInt32, seq: UInt32, packets: [Data]) -> Data {
            var segTable: [UInt8] = []
            var body = Data()
            for pkt in packets {
                var remaining = pkt.count
                while remaining >= 255 {
                    segTable.append(255)
                    remaining -= 255
                }
                segTable.append(UInt8(remaining))
                body.append(pkt)
            }
            var page = Data()
            page.append(contentsOf: [0x4F, 0x67, 0x67, 0x53])  // "OggS"
            page.append(0)  // version
            page.append(headerType)
            var g = UInt64(bitPattern: granule).littleEndian
            withUnsafeBytes(of: &g) { page.append(contentsOf: $0) }
            var s = serial.littleEndian
            withUnsafeBytes(of: &s) { page.append(contentsOf: $0) }
            var q = seq.littleEndian
            withUnsafeBytes(of: &q) { page.append(contentsOf: $0) }
            page.append(contentsOf: [0, 0, 0, 0])  // CRC placeholder (packet reader checks structure & bounds)
            page.append(UInt8(segTable.count))
            page.append(contentsOf: segTable)
            page.append(body)
            return page
        }

        var head = Data("OpusHead".utf8)
        head.append(contentsOf: [1, 1, 0x38, 0x01, 0x80, 0xBB, 0x00, 0x00, 0, 0, 0])
        var tags = Data("OpusTags".utf8)
        tags.append(contentsOf: [0, 0, 0, 0, 0, 0, 0, 0])

        var out = Data()
        out.append(makePage(headerType: 0x02, granule: 0, serial: 1, seq: 0, packets: [head]))
        out.append(makePage(headerType: 0x00, granule: 0, serial: 1, seq: 1, packets: [tags]))

        var seq: UInt32 = 2
        var remaining = packetCount
        var granule: Int64 = 0
        while remaining > 0 {
            let batch = min(remaining, 200)
            let pkts = Array(repeating: Data([tocByte, 0x00]), count: batch)
            remaining -= batch
            granule += Int64(batch) * 960
            let htype: UInt8 = remaining == 0 ? 0x04 : 0x00
            out.append(makePage(headerType: htype, granule: granule, serial: 1, seq: seq, packets: pkts))
            seq += 1
        }
        return out
    }
}
