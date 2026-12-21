import AVFoundation
import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class Rc6I17dSpeechPlaybackTests: XCTestCase {
    private final class MissingVoicePair: PreparedSpeechPair {
        let language: String
        init(language: String) { self.language = language }
        func prepare(warmups: [String: String]) async throws {
            throw LocalSpeechError.missingVoice(language)
        }
        func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech {
            throw LocalSpeechError.missingVoice(language)
        }
        func stop() {}
    }

    private final class ReadyPair: PreparedSpeechPair {
        let language: String
        var renderError: Error?
        private let audio: RenderedSpeech

        init(language: String, audio: RenderedSpeech, renderError: Error? = nil) {
            self.language = language
            self.audio = audio
            self.renderError = renderError
        }

        func supports(language: String) -> Bool {
            LocalLanguageCatalog.canonicalCode(language) == LocalLanguageCatalog.canonicalCode(self.language)
        }

        func prepare(warmups: [String: String]) async throws {}

        func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech {
            if let renderError { throw renderError }
            return audio
        }

        func stop() {}
    }

    private struct SecretCustomError: Error, CustomStringConvertible {
        let utterance: String
        var description: String { utterance }
    }

    private func makeIsolatedStore() throws -> (store: NativePronunciationStore, root: URL, suite: String) {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-rc6i17d-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let suite = "vipi.rc6i17d.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let storage = NativePronunciationStorage(
            corePacksDirectory: dir.appendingPathComponent("Packs", isDirectory: true),
            bucketCacheDirectory: dir.appendingPathComponent("Buckets", isDirectory: true))
        let store = NativePronunciationStore(storage: storage, defaults: defaults)
        return (store, dir, suite)
    }

    private func makeSyntheticSpeech(frames: Int = 4800, sampleRate: Double = 24_000) -> RenderedSpeech {
        let samples = (0..<frames).map { index -> Float in
            Float(sin(2.0 * Double.pi * 440.0 * Double(index) / sampleRate)) * 0.1
        }
        let pcm = BufferedPCM(sampleRate: sampleRate, channels: 1, samples: samples)
        let fakeURL = FileManager.default.temporaryDirectory.appendingPathComponent("rc6i17d-\(UUID().uuidString).caf")
        return RenderedSpeech(
            file: fakeURL,
            milliseconds: Double(frames) / sampleRate * 1000.0,
            sampleRate: sampleRate,
            channels: 1,
            pcm: pcm)
    }

    private func loadFixtureOpusSample() throws -> Data {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(bundle.url(forResource: "pronunciation-vectors-v1", withExtension: "json"))
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: url)) as? [String: Any])
        let fixtures = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        let entry = try XCTUnwrap(fixtures.first { ($0["name"] as? String) == "es_core_two_accents" })
        let hex = try XCTUnwrap(entry["vpack_hex"] as? String)
        let reader = try VpackReader.parse(hexToData(hex))
        let term = try XCTUnwrap(reader.lookup("cómo"))
        let clip = try XCTUnwrap(term.clips.first)
        return reader.readClipAudio(for: clip)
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

    private func buildCoreVpack(language: String, terms: [String], opusBytes: Data) throws -> Data {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        var stringPool = Data()
        func addString(_ text: String) -> (offset: UInt32, length: Int) {
            let utf8 = Data(text.utf8)
            let off = UInt32(stringPool.count)
            stringPool.append(utf8)
            return (off, utf8.count)
        }
        func appendU16(_ data: inout Data, _ v: UInt16) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
        }
        func appendU32(_ data: inout Data, _ v: UInt32) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
        }
        func appendU64(_ data: inout Data, _ v: UInt64) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
        }
        func appendAscii(_ data: inout Data, _ text: String, length: Int) {
            let bytes = Array(text.utf8.prefix(length))
            data.append(contentsOf: bytes)
            if bytes.count < length {
                data.append(contentsOf: [UInt8](repeating: 0, count: length - bytes.count))
            }
        }

        struct TermEntry {
            let key: String
            let hash: UInt64
        }
        let entries: [TermEntry] = terms.map { key in
            TermEntry(key: key, hash: VpackBucketKey.termKeyHash64(language: baseLang, canonicalKey: key))
        }
        let sorted = entries.sorted { lhs, rhs in
            if lhs.hash != rhs.hash { return lhs.hash < rhs.hash }
            return lhs.key < rhs.key
        }

        let srcRef = addString("Lingua Libre")
        let urlRef = addString("https://lingualibre.org")
        let nameRef = addString("Ana")
        var speakerRecords = Data()
        appendU32(&speakerRecords, nameRef.offset)
        appendU32(&speakerRecords, srcRef.offset)
        appendU32(&speakerRecords, urlRef.offset)
        appendU16(&speakerRecords, UInt16(nameRef.length))
        appendU16(&speakerRecords, UInt16(srcRef.length))
        appendU16(&speakerRecords, UInt16(urlRef.length))
        appendU16(&speakerRecords, 175)
        speakerRecords.append(VpackLicense.ccBySa4_0.rawValue)
        speakerRecords.append(0)
        appendU16(&speakerRecords, 0)

        let slugRef = addString("ll")
        var blobPool = Data()
        blobPool.append(opusBytes)

        var clipRecords = Data()
        var termRecords = Data()
        for (index, entry) in sorted.enumerated() {
            appendU32(&clipRecords, 0)
            appendU32(&clipRecords, UInt32(opusBytes.count))
            appendU32(&clipRecords, slugRef.offset)
            appendU16(&clipRecords, 0)
            appendU16(&clipRecords, 400)
            appendU16(&clipRecords, 0)
            appendU16(&clipRecords, 0)
            appendU16(&clipRecords, UInt16(bitPattern: Int16(-4096)))
            appendU16(&clipRecords, 175)
            clipRecords.append(UInt8(slugRef.length))
            clipRecords.append(VpackClip.flagAnchor | VpackClip.flagStudio)
            appendAscii(&clipRecords, "es-MX", length: 6)

            let keyRef = addString(entry.key)
            let metaRef = addString("\(entry.key)\u{1F}\u{1F}")
            appendU64(&termRecords, entry.hash)
            appendU32(&termRecords, keyRef.offset)
            appendU16(&termRecords, UInt16(keyRef.length))
            appendU16(&termRecords, 1)
            appendU32(&termRecords, UInt32(index))
            appendU32(&termRecords, metaRef.offset)
            appendU16(&termRecords, UInt16(metaRef.length))
            appendU16(&termRecords, VpackTerm.flagSurface)
            appendU32(&termRecords, 0)
        }

        let termOff = UInt32(VpackReader.headerBytes)
        let clipOff = termOff + UInt32(termRecords.count)
        let speakerOff = clipOff + UInt32(clipRecords.count)
        let stringOff = speakerOff + UInt32(speakerRecords.count)
        let blobOff = stringOff + UInt32(stringPool.count)
        let totalBytes = blobOff + UInt32(blobPool.count)

        var header = Data([0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A])
        appendU16(&header, VpackReader.formatVersion)
        appendU16(&header, VpackPackKind.core.rawValue)
        appendAscii(&header, baseLang, length: 8)
        appendU32(&header, 1)
        appendU32(&header, UInt32(sorted.count))
        appendU32(&header, UInt32(sorted.count))
        appendU32(&header, 1)
        appendU32(&header, termOff)
        appendU32(&header, clipOff)
        appendU32(&header, speakerOff)
        appendU32(&header, stringOff)
        appendU32(&header, blobOff)
        appendU32(&header, totalBytes)
        appendU32(&header, 0)

        var out = Data()
        out.reserveCapacity(Int(totalBytes))
        out.append(header)
        out.append(termRecords)
        out.append(clipRecords)
        out.append(speakerRecords)
        out.append(stringPool)
        out.append(blobPool)

        var crc = VpackCrc32c.update(0xFFFF_FFFF, data: out, offset: 0, length: 60)
        crc = VpackCrc32c.update(
            crc, data: out, offset: VpackReader.headerBytes, length: out.count - VpackReader.headerBytes)
        var crcLE = VpackCrc32c.finalize(crc).littleEndian
        withUnsafeBytes(of: &crcLE) { out.replaceSubrange(60..<64, with: $0) }
        _ = try VpackReader.parse(out)
        return out
    }

    private func waitUntil(timeout: Duration = .seconds(3), _ predicate: @MainActor () -> Bool) async -> Bool {
        let deadline = ContinuousClock.now.advanced(by: timeout)
        while !predicate() && ContinuousClock.now < deadline {
            try? await Task.sleep(for: .milliseconds(10))
        }
        return predicate()
    }

    // MARK: - 1. Human-only 4-term pack playing uncovered 15-word sentence

    func testHumanOnlyUncoveredSentenceSurfacesMissingVoiceErrorAndRetryPreservesIt() async throws {
        let opus = try loadFixtureOpusSample()
        let (store, root, suite) = try makeIsolatedStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(
            try buildCoreVpack(language: "es", terms: ["hola", "café", "agua", "adiós"], opusBytes: opus),
            language: "es")

        var factoryCalls = 0
        let speech = SpeechPlayback(
            pronunciationStore: store,
            pairFactory: { _, target, _ in
                factoryCalls += 1
                return MissingVoicePair(language: target)
            })
        defer { speech.close() }

        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola"])
        let ready = await waitUntil { speech.state == .ready }
        XCTAssertTrue(ready)
        XCTAssertNil(speech.activeSpeechPair)
        XCTAssertNil(speech.error)
        XCTAssertEqual(factoryCalls, 1)

        let uncovered15Words =
            "mañana viajaremos temprano hacia las montañas verdes donde vive nuestra querida familia durante el invierno"
        speech.cycleTap(message: "uncovered-es", spans: [(uncovered15Words, "es")])
        let finished = await waitUntil { speech.activeMessage == nil && speech.lastCompletion != nil }
        XCTAssertTrue(finished)
        XCTAssertEqual(speech.lastCompletion?.succeeded, false)
        XCTAssertTrue(speech.needsBetterVoice)
        let expected = SpeechPlayback.missingVoiceMessage(for: "es")
        XCTAssertEqual(speech.error, expected)
        XCTAssertNotEqual(speech.error, String(localized: "This message couldn’t play. Try again."))
        XCTAssertTrue(speech.error?.contains("Settings → Accessibility → Spoken Content → Voices") == true)

        // Explicit Retry while voice is still missing must NOT silently clear the actionable error.
        speech.retryVoices(source: "es", target: "es", warmups: ["es": "Hola"])
        let retried = await waitUntil { speech.state == .ready }
        XCTAssertTrue(retried)
        XCTAssertEqual(factoryCalls, 2)
        XCTAssertEqual(speech.error, expected)
        XCTAssertTrue(speech.needsBetterVoice)
    }

    // MARK: - 2. scheduleAudioChunk failure resets poisoned AVAudioEngine and sessionOwner

    func testScheduleAudioChunkFailureResetsPoisonedEngineSoNextTapSucceeds() throws {
        defer { SpeechPlayback.audioEngineStartForTesting = nil }
        let speech = SpeechPlayback()
        defer { speech.close() }
        let audio = makeSyntheticSpeech()
        VoiceAudioHandoff.claim(speech) { [weak speech] in speech?.stop() }

        SpeechPlayback.audioEngineStartForTesting = { _ in
            throw NSError(
                domain: NSOSStatusErrorDomain,
                code: -10851,
                userInfo: [NSLocalizedDescriptionKey: "secret-utterance-should-never-leak"])
        }

        XCTAssertThrowsError(
            try speech.scheduleAudioChunk(
                audio: audio,
                chunkLength: 4,
                textOffset: 0,
                spokenText: "Hola" as NSString,
                pauseBetweenSpans: false,
                pauseOffsets: [],
                selectedRate: 1.0,
                message: "poison-1",
                request: speech.epoch)
        ) { error in
            XCTAssertEqual((error as NSError).code, -10851)
        }

        XCTAssertNil(speech.engine, "Failed engine start must tear down cached AVAudioEngine")
        XCTAssertNil(speech.player)
        XCTAssertNil(speech.timePitch)
        XCTAssertNil(speech.engineFormat)
        XCTAssertNil(SpeechPlayback.sessionOwner, "Failed chunk scheduling must clear sessionOwner")

        // Next tap rebuilds a fresh real AVAudioEngine and succeeds cleanly.
        SpeechPlayback.audioEngineStartForTesting = nil
        VoiceAudioHandoff.claim(speech) { [weak speech] in speech?.stop() }
        XCTAssertNoThrow(
            try speech.scheduleAudioChunk(
                audio: audio,
                chunkLength: 4,
                textOffset: 0,
                spokenText: "Hola" as NSString,
                pauseBetweenSpans: false,
                pauseOffsets: [],
                selectedRate: 1.0,
                message: "poison-2",
                request: speech.epoch))
        XCTAssertNotNil(speech.engine)
        XCTAssertNotNil(speech.player)
        XCTAssertNotNil(speech.timePitch)
        XCTAssertNotNil(speech.engineFormat)
        XCTAssertTrue(SpeechPlayback.sessionOwner === speech)
        XCTAssertEqual(speech.state, .playing)
    }

    // MARK: - 3. Retry voices recovery after ready==true && preparedLanguages=={"es"} && error!=nil

    func testRetryVoicesRecoversInsteadOfEarlyReturningWhenReadyWithError() async throws {
        let (store, root, suite) = try makeIsolatedStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        let audio = makeSyntheticSpeech()
        var factoryCalls = 0
        let firstPair = ReadyPair(language: "es", audio: audio, renderError: LocalSpeechError.unavailable)
        let secondPair = ReadyPair(language: "es", audio: audio)
        let speech = SpeechPlayback(
            pronunciationStore: store,
            pairFactory: { _, _, _ in
                factoryCalls += 1
                return factoryCalls == 1 ? firstPair : secondPair
            })
        defer { speech.close() }

        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola"])
        let ready = await waitUntil { speech.state == .ready }
        XCTAssertTrue(ready)
        XCTAssertEqual(factoryCalls, 1)

        // Trigger a playback error while remaining ready with preparedLanguages == {"es"}.
        speech.cycleTap(message: "err-1", spans: [("Hola", "es")])
        let failed = await waitUntil { speech.activeMessage == nil && speech.error != nil }
        XCTAssertTrue(failed)
        XCTAssertEqual(speech.state, .ready)
        XCTAssertNotNil(speech.error)

        // Plain prepare() early-returns on matching preparedLanguages (reproducing the no-op).
        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola"])
        try await Task.sleep(for: .milliseconds(30))
        XCTAssertEqual(factoryCalls, 1)
        XCTAssertNotNil(speech.error)

        // retryVoices() must clear error, tear down & re-prepare, call pairFactory, and succeed.
        speech.retryVoices(source: "es", target: "es", warmups: ["es": "Hola"])
        let recovered = await waitUntil { speech.state == .ready && factoryCalls == 2 }
        XCTAssertTrue(recovered)
        XCTAssertNil(speech.error)
        XCTAssertTrue(speech.activeSpeechPair === secondPair)

        // Also confirm reloadVoice clears error and tears down sessionOwner/engine state.
        let fakeEngine = AVAudioEngine()
        speech.engine = fakeEngine
        speech.player = AVAudioPlayerNode()
        speech.timePitch = AVAudioUnitTimePitch()
        speech.engineFormat = AVAudioFormat(standardFormatWithSampleRate: 24_000, channels: 1)
        SpeechPlayback.sessionOwner = speech
        speech.reloadVoice(source: "es", target: "es", warmups: ["es": "Hola"])
        XCTAssertNil(speech.error)
        XCTAssertNil(speech.engine)
        XCTAssertNil(speech.player)
        XCTAssertNil(speech.timePitch)
        XCTAssertNil(speech.engineFormat)
        XCTAssertNil(SpeechPlayback.sessionOwner)
        let reloaded = await waitUntil { speech.state == .ready && factoryCalls == 3 }
        XCTAssertTrue(reloaded)
        XCTAssertNil(speech.error)
    }

    // MARK: - 4. Non-PII error formatter

    func testNonPIIErrorSummaryEmitsMetadataWithoutLeakingUtteranceText() {
        let nsError = NSError(
            domain: "co.fallsoft.vipi.test",
            code: -42,
            userInfo: [NSLocalizedDescriptionKey: "Hola secreto +15551234567 @alice"])
        let summary = SpeechPlayback.nonPIIErrorSummary(stage: "schedule_chunk", error: nsError)
        XCTAssertTrue(summary.contains("stage=schedule_chunk"))
        XCTAssertTrue(summary.contains("type=NSError"))
        XCTAssertTrue(summary.contains("domain=co.fallsoft.vipi.test"))
        XCTAssertTrue(summary.contains("code=-42"))
        for forbidden in ["Hola", "secreto", "15551234567", "@alice"] {
            XCTAssertFalse(summary.contains(forbidden), "Summary leaked PII token '\(forbidden)': \(summary)")
        }

        let custom = SecretCustomError(utterance: "Buenos dias mi amor token=eyJhbGci")
        let customSummary = SpeechPlayback.nonPIIErrorSummary(stage: "human_stitch", error: custom)
        XCTAssertTrue(customSummary.contains("stage=human_stitch"))
        XCTAssertTrue(customSummary.contains("type=SecretCustomError"))
        XCTAssertTrue(customSummary.contains("domain="))
        XCTAssertTrue(customSummary.contains("code="))
        for forbidden in ["Buenos", "amor", "token", "eyJhbGci"] {
            XCTAssertFalse(
                customSummary.contains(forbidden), "Summary leaked PII token '\(forbidden)': \(customSummary)")
        }
    }
}
