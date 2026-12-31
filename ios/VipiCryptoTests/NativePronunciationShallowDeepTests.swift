import AVFoundation
import CryptoKit
import Foundation
import Network
import SwiftUI
import UIKit
import VipiCore
import XCTest
@testable import Vipi

/// Comprehensive physical `arm64` hardware & integration test suite proving EVERY Shallow & Deep
/// Pronunciation audit fix (P0-1..P0-5, P1-2..P1-5, P1-7) over real `.vpack` fixtures, real
/// `OggOpusDecoder`, real `NaturalLanguage.NLTokenizer`, real loopback HTTP, real `AVAudioEngine`,
/// and real UIKit hit-testing.
@MainActor final class NativePronunciationShallowDeepTests: XCTestCase {
    private final class MutableClock: @unchecked Sendable {
        var now: TimeInterval
        init(_ now: TimeInterval) { self.now = now }
    }

    private final class TestLoopbackServer: @unchecked Sendable {
        private struct Route: Sendable {
            let status: Int
            let contentType: String
            let body: Data
            let delayMs: Int
        }

        private let lock = NSLock()
        private let listener: NWListener
        private let queue = DispatchQueue(label: "co.fallsoft.vipi.test-sd-cdn", attributes: .concurrent)
        private var routes: [String: Route] = [:]
        private var requests: [String] = []
        private var startContinuation: CheckedContinuation<UInt16, Error>?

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
            delayMs: Int = 0
        ) {
            lock.lock()
            routes[path] = Route(status: status, contentType: contentType, body: body, delayMs: delayMs)
            lock.unlock()
        }

        func recordedPaths() -> [String] {
            lock.lock()
            defer { lock.unlock() }
            return requests
        }

        func start() async throws -> URL {
            let port: UInt16 = try await withCheckedThrowingContinuation { continuation in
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
                        self.lock.unlock()
                        if p > 0 { cont?.resume(returning: p) }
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
                listener.newConnectionHandler = { [weak self] conn in self?.handle(conn) }
                listener.start(queue: queue)
            }
            return URL(string: "http://127.0.0.1:\(port)")!
        }

        func stop() { listener.cancel() }

        private func handle(_ conn: NWConnection) {
            conn.start(queue: queue)
            receive(conn, buffer: Data())
        }

        private func receive(_ conn: NWConnection, buffer: Data) {
            conn.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] data, _, isComplete, _ in
                guard let self else {
                    conn.cancel()
                    return
                }
                var acc = buffer
                if let data { acc.append(data) }
                let sep = Data("\r\n\r\n".utf8)
                if let range = acc.range(of: sep) {
                    let headText = String(data: acc[..<range.lowerBound], encoding: .utf8) ?? ""
                    let firstLine = headText.components(separatedBy: "\r\n").first ?? ""
                    let parts = firstLine.split(separator: " ")
                    let path = parts.count >= 2 ? String(parts[1]) : ""

                    self.lock.lock()
                    self.requests.append(path)
                    let route = self.routes[path]
                    self.lock.unlock()

                    let resp: Data
                    let delay: Int
                    if let route {
                        delay = route.delayMs
                        let statusText = route.status == 200 ? "OK" : "Error"
                        let h =
                            "HTTP/1.1 \(route.status) \(statusText)\r\n"
                            + "Content-Type: \(route.contentType)\r\n"
                            + "Content-Length: \(route.body.count)\r\n"
                            + "Connection: close\r\n\r\n"
                        var out = Data(h.utf8)
                        out.append(route.body)
                        resp = out
                    } else {
                        delay = 0
                        let body = Data("not found".utf8)
                        let h =
                            "HTTP/1.1 404 Not Found\r\nContent-Type: text/plain\r\n"
                            + "Content-Length: \(body.count)\r\nConnection: close\r\n\r\n"
                        var out = Data(h.utf8)
                        out.append(body)
                        resp = out
                    }
                    let sendBlock: @Sendable () -> Void = {
                        conn.send(content: resp, completion: .contentProcessed { _ in conn.cancel() })
                    }
                    if delay > 0 {
                        self.queue.asyncAfter(deadline: .now() + .milliseconds(delay), execute: sendBlock)
                    } else {
                        sendBlock()
                    }
                } else if isComplete || acc.count > 65_536 {
                    conn.cancel()
                } else {
                    self.receive(conn, buffer: acc)
                }
            }
        }
    }

    private final class MissingVoiceSpeechPair: PreparedSpeechPair {
        private let language: String
        init(language: String) { self.language = language }
        func prepare(warmups: [String: String]) async throws {
            throw LocalSpeechError.missingVoice(language)
        }
        func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech {
            throw LocalSpeechError.missingVoice(language)
        }
        func stop() {}
    }

    // MARK: - Real .vpack Builder Over Real ffmpeg Ogg Opus Fixture Audio

    private func loadFixtureOpusSample() throws -> Data {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(bundle.url(forResource: "pronunciation-vectors-v1", withExtension: "json"))
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: url)) as? [String: Any])
        let fixtures = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        let entry = try XCTUnwrap(fixtures.first { ($0["name"] as? String) == "es_core_two_accents" })
        let hex = try XCTUnwrap(entry["vpack_hex"] as? String)
        let data = hexToData(hex)
        let reader = try VpackReader.parse(data)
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

    /// Builds a 100% genuine CRC32C-verified `VPK1` binary pack (`.core` or `.bucket`) carrying
    /// real ffmpeg-encoded Ogg Opus clips for arbitrary canonical terms.
    private func buildVpack(
        language: String,
        kind: VpackPackKind,
        terms: [(key: String, accent: String, speaker: String, isPhrase: Bool)],
        opusBytes: Data
    ) throws -> Data {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        var stringPool = Data()
        func addString(_ text: String) -> (offset: UInt32, length: Int) {
            let utf8 = Data(text.utf8)
            let off = UInt32(stringPool.count)
            stringPool.append(utf8)
            return (off, utf8.count)
        }

        var speakerIndexByName: [String: Int] = [:]
        var speakerOrder: [String] = []
        for item in terms {
            if speakerIndexByName[item.speaker] == nil {
                speakerIndexByName[item.speaker] = speakerOrder.count
                speakerOrder.append(item.speaker)
            }
        }
        if speakerOrder.isEmpty {
            speakerIndexByName["AnchorSpeaker"] = 0
            speakerOrder.append("AnchorSpeaker")
        }

        // Group clips by canonical key and sort terms by unsigned key_hash64 ascending.
        struct TermEntry {
            let key: String
            let hash: UInt64
            let items: [(key: String, accent: String, speaker: String, isPhrase: Bool)]
        }
        var grouped: [String: [(key: String, accent: String, speaker: String, isPhrase: Bool)]] = [:]
        for item in terms {
            grouped[item.key, default: []].append(item)
        }
        let sortedTerms = grouped.map { key, items in
            TermEntry(
                key: key,
                hash: VpackBucketKey.termKeyHash64(language: baseLang, canonicalKey: key),
                items: items
            )
        }.sorted { lhs, rhs in
            if lhs.hash != rhs.hash { return lhs.hash < rhs.hash }
            return lhs.key < rhs.key
        }

        var speakerRecords = Data()
        let srcRef = addString("Lingua Libre")
        let urlRef = addString("https://lingualibre.org")
        for name in speakerOrder {
            let nameRef = addString(name)
            appendLeU32(&speakerRecords, nameRef.offset)
            appendLeU32(&speakerRecords, srcRef.offset)
            appendLeU32(&speakerRecords, urlRef.offset)
            appendLeU16(&speakerRecords, UInt16(nameRef.length))
            appendLeU16(&speakerRecords, UInt16(srcRef.length))
            appendLeU16(&speakerRecords, UInt16(urlRef.length))
            appendLeU16(&speakerRecords, 175)  // f0MedianHz
            speakerRecords.append(VpackLicense.ccBySa4_0.rawValue)
            speakerRecords.append(0)  // timbreClass
            appendLeU16(&speakerRecords, 0)  // reserved
        }

        let slugRef = addString("ll")
        var blobPool = Data()
        let sharedAudioOffset = UInt32(blobPool.count)
        blobPool.append(opusBytes)

        var clipRecords = Data()
        var termRecords = Data()
        var clipCount: UInt32 = 0

        for entry in sortedTerms {
            let firstClip = clipCount
            for item in entry.items {
                appendLeU32(&clipRecords, sharedAudioOffset)
                appendLeU32(&clipRecords, UInt32(opusBytes.count))
                appendLeU32(&clipRecords, slugRef.offset)
                appendLeU16(&clipRecords, UInt16(speakerIndexByName[item.speaker] ?? 0))
                appendLeU16(&clipRecords, 400)  // durationMs
                appendLeU16(&clipRecords, 0)  // vadStartMs
                appendLeU16(&clipRecords, 0)  // vadEndMs (0 keeps full decoded buffer)
                appendLeU16(&clipRecords, UInt16(bitPattern: Int16(-4096)))  // -16 LUFS Q8
                appendLeU16(&clipRecords, 175)  // f0MedianHz
                clipRecords.append(UInt8(slugRef.length))
                let flags: UInt8 =
                    VpackClip.flagAnchor | VpackClip.flagStudio | (item.isPhrase ? VpackClip.flagPhrase : 0)
                clipRecords.append(flags)
                appendFixedAscii(&clipRecords, item.accent, length: 6)
                clipCount += 1
            }

            let keyRef = addString(entry.key)
            let metaRef = addString("\(entry.key)\u{1F}\u{1F}")
            appendLeU64(&termRecords, entry.hash)
            appendLeU32(&termRecords, keyRef.offset)
            appendLeU16(&termRecords, UInt16(keyRef.length))
            appendLeU16(&termRecords, UInt16(entry.items.count))
            appendLeU32(&termRecords, firstClip)
            appendLeU32(&termRecords, metaRef.offset)
            appendLeU16(&termRecords, UInt16(metaRef.length))
            let tFlags: UInt16 =
                entry.items.contains(where: \.isPhrase) ? VpackTerm.flagPhrase : VpackTerm.flagSurface
            appendLeU16(&termRecords, tFlags)
            appendLeU32(&termRecords, 0)
        }

        let termOff = UInt32(VpackReader.headerBytes)
        let clipOff = termOff + UInt32(termRecords.count)
        let speakerOff = clipOff + UInt32(clipRecords.count)
        let stringOff = speakerOff + UInt32(speakerRecords.count)
        let blobOff = stringOff + UInt32(stringPool.count)
        let totalBytes = blobOff + UInt32(blobPool.count)

        var header = Data()
        header.append(contentsOf: [0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A])  // "VPK1\r\n\x1A\n"
        appendLeU16(&header, VpackReader.formatVersion)
        appendLeU16(&header, kind.rawValue)
        appendFixedAscii(&header, baseLang, length: 8)
        appendLeU32(&header, 1)  // packRev
        appendLeU32(&header, UInt32(sortedTerms.count))
        appendLeU32(&header, clipCount)
        appendLeU32(&header, UInt32(speakerOrder.count))
        appendLeU32(&header, termOff)
        appendLeU32(&header, clipOff)
        appendLeU32(&header, speakerOff)
        appendLeU32(&header, stringOff)
        appendLeU32(&header, blobOff)
        appendLeU32(&header, totalBytes)
        appendLeU32(&header, 0)  // CRC32C placeholder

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
        let finalCrc = VpackCrc32c.finalize(crc)
        var crcLE = finalCrc.littleEndian
        withUnsafeBytes(of: &crcLE) { raw in
            out.replaceSubrange(60..<64, with: raw)
        }
        _ = try VpackReader.parse(out)
        return out
    }

    private func appendLeU16(_ data: inout Data, _ v: UInt16) {
        var le = v.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }

    private func appendLeU32(_ data: inout Data, _ v: UInt32) {
        var le = v.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }

    private func appendLeU64(_ data: inout Data, _ v: UInt64) {
        var le = v.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }

    private func appendFixedAscii(_ data: inout Data, _ text: String, length: Int) {
        let bytes = Array(text.utf8.prefix(length))
        data.append(contentsOf: bytes)
        if bytes.count < length {
            data.append(contentsOf: [UInt8](repeating: 0, count: length - bytes.count))
        }
    }

    private func makeStore(
        baseURL: URL = PronunciationCdnClient.defaultBaseURL,
        allowLoopbackHTTP: Bool = false,
        root: URL? = nil,
        clock: @escaping @MainActor () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        networkCheck: (@Sendable (Bool) async -> Bool)? = nil
    ) throws -> (store: NativePronunciationStore, root: URL, suite: String) {
        let dir =
            root
            ?? FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-pron-sd-\(UUID().uuidString)", isDirectory: true)
        let suite = "vipi.pron.sd.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let storage = NativePronunciationStorage(
            corePacksDirectory: dir.appendingPathComponent("Packs", isDirectory: true),
            bucketCacheDirectory: dir.appendingPathComponent("Buckets", isDirectory: true)
        )
        let client = PronunciationCdnClient(baseURL: baseURL, allowLoopbackHTTP: allowLoopbackHTTP)
        let store = NativePronunciationStore(
            storage: storage, cdnClient: client, defaults: defaults, clock: clock, networkCheck: networkCheck)
        return (store, dir, suite)
    }

    // MARK: - P0-1: Auto-Download Wi-Fi Gate, offlineOnly, Deduplication & Safe Failure Swallow

    func testP0_1_AutoDownloadTriggersRespectOfflineOnlyDeduplicateAndSwallowErrors() async throws {
        let server = try TestLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let opus = try loadFixtureOpusSample()
        let esCore = try buildVpack(
            language: "es", kind: .core, terms: [("hola", "es-MX", "Ana", false)], opusBytes: opus)
        let esSha = SHA256.hash(data: esCore).map { String(format: "%02x", $0) }.joined()
        let catalog: [String: Any] = [
            "schema_version": 1,
            "cdn_base_url": baseURL.absoluteString,
            "languages": [
                [
                    "lang": "es",
                    "pack_rev": 1,
                    "core_pack": ["path": "v1/es/es-core-v1.vpack", "bytes": esCore.count, "sha256": esSha],
                    "buckets": ["num_buckets": 512]
                ]
            ]
        ]
        server.setRoute(
            "/v1/catalog-v1.json", contentType: "application/json",
            body: try JSONSerialization.data(withJSONObject: catalog))
        server.setRoute("/v1/es/es-core-v1.vpack", body: esCore, delayMs: 80)

        // 1. Cellular-only device blocks Wi-Fi-only auto-download cleanly without `.failed` state or HTTP traffic.
        let (cellStore, cellRoot, cellSuite) = try makeStore(
            baseURL: baseURL, allowLoopbackHTTP: true, networkCheck: { allowCellular in allowCellular })
        defer {
            UserDefaults.standard.removePersistentDomain(forName: cellSuite)
            try? FileManager.default.removeItem(at: cellRoot)
        }
        XCTAssertTrue(cellStore.startCorePackDownload(for: "es", allowCellular: false))
        let cellDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while cellStore.corePackState(for: "es") != .idle && ContinuousClock.now < cellDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(cellStore.corePackState(for: "es"), .idle)
        XCTAssertTrue(server.recordedPaths().isEmpty, "Wi-Fi-only auto-download must not hit CDN on cellular")

        // 2. offlineOnly == true blocks automatic trigger immediately with 0 requests.
        let (store, root, suite) = try makeStore(
            baseURL: baseURL, allowLoopbackHTTP: true, networkCheck: { _ in true })
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        store.offlineOnly = true
        XCTAssertFalse(store.startCorePackDownload(for: "es", allowCellular: false))
        XCTAssertTrue(server.recordedPaths().isEmpty)

        // 3. LanguageSwitchDownloadCoordinator triggers auto-download cleanly and deduplicates in-flight/installed!
        store.offlineOnly = false
        let coordinator = LanguageSwitchDownloadCoordinator(pronunciationStore: store)
        coordinator.request(languages: ["en"], source: "en", target: "es")
        // Second concurrent call deduplicates without spawning a duplicate HTTP fetch.
        XCTAssertTrue(store.startCorePackDownload(for: "es", allowCellular: false))

        let installDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while !store.isCorePackInstalled(for: "es") && ContinuousClock.now < installDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertTrue(store.isCorePackInstalled(for: "es"))
        XCTAssertEqual(server.recordedPaths().filter { $0 == "/v1/es/es-core-v1.vpack" }.count, 1)
        // Once installed, auto-download returns false and does zero extra work.
        XCTAssertFalse(store.startCorePackDownload(for: "es", allowCellular: false))
        coordinator.cancel()

        // 4. Transient HTTP 500 during automatic download safely swallows failure (stays `.idle`, never `.failed`).
        server.setRoute("/v1/catalog-v1.json", status: 500, contentType: "text/plain", body: Data("err".utf8))
        let (failStore, failRoot, failSuite) = try makeStore(
            baseURL: baseURL, allowLoopbackHTTP: true, networkCheck: { _ in true })
        defer {
            UserDefaults.standard.removePersistentDomain(forName: failSuite)
            try? FileManager.default.removeItem(at: failRoot)
        }
        XCTAssertTrue(failStore.startCorePackDownload(for: "de", allowCellular: false))
        let failDeadline = ContinuousClock.now.advanced(by: .seconds(3))
        while failStore.corePackState(for: "de") != .idle && ContinuousClock.now < failDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(failStore.corePackState(for: "de"), .idle)
    }

    // MARK: - P0-2: Strict Exact-Before-Fallback Pedagogy Guard

    func testP0_2_StrictExactBeforeFallbackPedagogyNeverPlaysWrongWord() async throws {
        let server = try TestLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let opus = try loadFixtureOpusSample()
        let (store, root, suite) = try makeStore(baseURL: baseURL, allowLoopbackHTTP: true)
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }

        // Install Stage 1 Core Packs containing ONLY the dangerous false-friend words!
        try store.installCorePackData(
            try buildVpack(
                language: "es", kind: .core,
                terms: [("ano", "es-MX", "WrongES", false), ("hablo", "es-MX", "WrongES", false)],
                opusBytes: opus),
            language: "es")
        try store.installCorePackData(
            try buildVpack(
                language: "sw", kind: .core,
                terms: [("kula", "sw-KE", "WrongSW", false)],
                opusBytes: opus),
            language: "sw")
        try store.installCorePackData(
            try buildVpack(
                language: "ar", kind: .core,
                terms: [("كتاب", "ar-EG", "WrongAR", false)],
                opusBytes: opus),
            language: "ar")

        // Without Stage 2, accented / prefixed / definite-article forms MUST NEVER match the false-friend!
        XCTAssertNil(store.cachedLookupTerm(rawText: "año", language: "es"), "año must NEVER play ano")
        XCTAssertNil(store.cachedLookupTerm(rawText: "habló", language: "es"), "habló must NEVER play hablo")
        XCTAssertNil(store.cachedLookupTerm(rawText: "ninakula", language: "sw"), "ninakula must NEVER play kula")
        XCTAssertNil(store.cachedLookupTerm(rawText: "الكتاب", language: "ar"), "الكتاب must NEVER play كتاب")

        // Exact words still match cleanly!
        XCTAssertEqual(store.cachedLookupTerm(rawText: "ano", language: "es")?.term.canonicalKey, "ano")
        XCTAssertEqual(store.cachedLookupTerm(rawText: "hablo", language: "es")?.term.canonicalKey, "hablo")

        // Now serve exact `"año"`, `"habló"`, `"ninakula"`, `"الكتاب"` in Stage 2 -> Stage 1 MUST NOT shadow them!
        let cases: [(lang: String, exact: String, speaker: String)] = [
            ("es", "año", "ExactES"),
            ("es", "habló", "ExactES"),
            ("sw", "ninakula", "ExactSW"),
            ("ar", "الكتاب", "ExactAR")
        ]
        for lang in ["es", "sw", "ar"] {
            let langKeys = cases.filter { $0.lang == lang }.map(\.exact)
            let bloom = VpackBloomFilter.build(language: lang, canonicalKeys: langKeys, bitCount: 2_048, hashCount: 7)
            try store.installBloomFilterData(bloom.encode(), language: lang, bucketCount: 512)
        }
        for c in cases {
            let hex = VpackBucketKey.bucketHex(language: c.lang, canonicalKey: c.exact, bucketCount: 512)
            let bucket = try buildVpack(
                language: c.lang, kind: .bucket, terms: [(c.exact, "\(c.lang)-XX", c.speaker, false)], opusBytes: opus)
            server.setRoute("/v1/\(c.lang)/b/\(hex).vpack", body: bucket)
            let matchOpt = await store.lookupTerm(rawText: c.exact, language: c.lang, allowNetwork: true)
            let match = try XCTUnwrap(matchOpt, "Stage 2 exact key \(c.exact) must resolve cleanly")
            XCTAssertEqual(match.term.canonicalKey, c.exact)
            XCTAssertEqual(match.stage, .bucketFetched)
        }
    }

    // MARK: - P0-3: Zero Silent Word Deletion + 65%/100% Coverage Policy + Shallow Browser Target-Only

    func testP0_3_ZeroSilentWordDeletionAnd65PercentCoveragePolicy() async throws {
        let opus = try loadFixtureOpusSample()
        let (store, root, suite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(
            try buildVpack(
                language: "es", kind: .core,
                terms: [
                    ("uno", "es-MX", "Ana", false),
                    ("dos", "es-MX", "Ana", false),
                    ("tres", "es-MX", "Ana", false),
                    ("cuatro", "es-MX", "Ana", false),
                    ("cinco", "es-MX", "Ana", false)
                ],
                opusBytes: opus),
            language: "es")

        let wordsDecision = PronunciationCycleDecision(
            mode: .humanWordsNormal, stepIndex: 0, totalSteps: 4, playbackRate: 1.0,
            usesWholePhraseClip: false, preferAlternateAccent: false,
            badgeKey: "human_words", accentLabel: "es-MX", speakerLabel: "Ana"
        )

        // 1. 5/6 matched (83% >= 65%), missing 6th word with failing/empty TTS bridge -> MUST abort (`nil`), ZERO dropped words!
        let nilBridge: HumanSpeechStitcher.TTSWordBridge = { _, _ in nil }
        let emptyBridge: HumanSpeechStitcher.TTSWordBridge = { _, _ in
            BufferedPCM(sampleRate: 24_000, channels: 1, samples: [])
        }
        let abortedNil = try await HumanSpeechStitcher.renderSpan(
            text: "uno dos tres cuatro cinco seis", language: "es", decision: wordsDecision,
            store: store, allowNetwork: false, ttsWordBridge: nilBridge)
        XCTAssertNil(abortedNil, "Must abort stitching instead of silently dropping word 'seis'")
        let abortedEmpty = try await HumanSpeechStitcher.renderSpan(
            text: "uno dos tres cuatro cinco seis", language: "es", decision: wordsDecision,
            store: store, allowNetwork: false, ttsWordBridge: emptyBridge)
        XCTAssertNil(abortedEmpty, "Must abort stitching when TTS bridge returns empty PCM")

        // 2. Working TTS bridge resolves 6/6 cleanly with 5 human + 1 bridged and 6 marks!
        let toneBridge: HumanSpeechStitcher.TTSWordBridge = { _, _ in
            let samples = (0..<2400).map { i in Float(0.2 * sin(2.0 * .pi * 220.0 * Double(i) / 24_000.0)) }
            return BufferedPCM(sampleRate: 24_000, channels: 1, samples: samples)
        }
        let okStitchedOpt = try await HumanSpeechStitcher.renderSpan(
            text: "uno dos tres cuatro cinco seis", language: "es", decision: wordsDecision,
            store: store, allowNetwork: false, ttsWordBridge: toneBridge)
        let okStitched = try XCTUnwrap(okStitchedOpt)
        XCTAssertEqual(okStitched.humanWordCount, 5)
        XCTAssertEqual(okStitched.bridgedWordCount, 1)
        XCTAssertEqual(okStitched.rendered.marks.count, 6)

        // 3. 100% coverage required for <= 2 words (1/2 = 50% -> MUST NOT stitch!).
        let twoWordCaps = store.cachedCapabilities(for: [("uno seis", "es")], hasNeuralTts: true)
        XCTAssertFalse(PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(for: twoWordCaps))
        XCTAssertEqual(
            PronunciationPlaybackCyclePolicy.availableDecisions(for: twoWordCaps).first?.mode,
            .neuralTtsNormal)
        let abortedTwoWord = try await HumanSpeechStitcher.renderSpan(
            text: "uno seis", language: "es", decision: wordsDecision,
            store: store, allowNetwork: false, ttsWordBridge: toneBridge)
        XCTAssertNil(abortedTwoWord, "2-word utterance with only 1/2 human must not stitch")

        // 4. >= 65% coverage required for >= 3 words: 3/5 (60%) fails, 4/5 (80%) passes!
        let lowRatioCaps = store.cachedCapabilities(for: [("uno dos tres seis siete", "es")], hasNeuralTts: true)
        XCTAssertFalse(PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(for: lowRatioCaps))
        let lowRatioOpt = try await HumanSpeechStitcher.renderSpan(
            text: "uno dos tres seis siete", language: "es", decision: wordsDecision,
            store: store, allowNetwork: false, ttsWordBridge: toneBridge)
        XCTAssertNil(lowRatioOpt)

        let highRatioCaps = store.cachedCapabilities(for: [("uno dos tres cuatro seis", "es")], hasNeuralTts: true)
        XCTAssertTrue(PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(for: highRatioCaps))
        let stitchedHigh = try await HumanSpeechStitcher.renderSpan(
            text: "uno dos tres cuatro seis", language: "es", decision: wordsDecision,
            store: store, allowNetwork: false, ttsWordBridge: toneBridge)
        XCTAssertNotNil(stitchedHigh)
    }

    func testP0_3_ShallowBrowserExtractsOnlyTranslatedTargetSpans() async throws {
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            fullTranslationTimeout: .seconds(5),
            nativeTranslation: { text, _ in
                switch text.lowercased() {
                case "coffee": return "café"
                case "book": return "libro"
                case "the": return "la"
                default: return text
                }
            })
        let speech = SpeechPlayback()
        defer { speech.close() }
        let model = ImmersionBrowserModel(
            initialURL: URL(string: "https://en.wikipedia.org/wiki/Coffee")!,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental)
        defer { model.teardown() }

        // Translate two Shallow browser segments so highlights are recorded.
        let batch = await model.translateShallowBatch(segments: [
            BrowserSegment(id: "s1", text: "Today I drank coffee.", kind: "textNode"),
            BrowserSegment(id: "s2", text: "I read a book at the blank desk.", kind: "textNode")
        ])
        XCTAssertEqual(batch.count, 2)

        // 1. Shallow JS extractor script targets ONLY CSS Highlight / .vipi-immersed-word spans!
        let script = ImmersionBrowserModel.shallowSpeechExtractionScript(requestId: "req-1")
        XCTAssertTrue(script.contains("vipi-shallow-word"))
        XCTAssertTrue(script.contains(".vipi-immersed-word"))

        // 2. Delimited target-only payload from JS extractor preserves exact target spans cleanly.
        let delimited = model.extractShallowTargetSpans(
            from: "\(ImmersionBrowserModel.shallowSpanDelimiter)café\(ImmersionBrowserModel.shallowSpanDelimiter)libro")
        XCTAssertEqual(delimited.map(\.text), ["café", "libro"])
        XCTAssertEqual(delimited.map(\.language), ["es", "es"])

        // 3. Raw mixed English + Spanish DOM text isolates ONLY translated Spanish words (ZERO English!).
        let filtered = model.extractShallowTargetSpans(
            from: "Today I drank café and read a libro at the blank desk.")
        XCTAssertEqual(filtered.map(\.text), ["café", "libro"])
        XCTAssertFalse(filtered.map(\.text).contains("Today"))
        XCTAssertFalse(filtered.map(\.text).contains("blank"))

        // 4. Untranslated native English paragraph with zero translated spans yields empty list (0 Spanish TTS!).
        let untranslated = model.extractShallowTargetSpans(from: "Welcome to Wikipedia, the free encyclopedia.")
        XCTAssertTrue(untranslated.isEmpty)
    }

    // MARK: - P0-4: Partial-Match Stage 2 Upgrade, Parallel Prefetch & Cold Offline Disk Cache

    func testP0_4_PartialMatchParallelStage2UpgradeAndColdOfflineDiskBucketCache() async throws {
        let server = try TestLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let opus = try loadFixtureOpusSample()
        let bucketCount = 512

        // Part A: 6-word Deep sentence (5 in Stage 1, 1 missing in Stage 2).
        let stage1Words = ["uno", "dos", "tres", "cuatro", "cinco"]
        let stage2Words = ["estrella", "montaña", "océano", "jardín", "camino", "puente"]
        let (store, root, suite) = try makeStore(baseURL: baseURL, allowLoopbackHTTP: true)
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(
            try buildVpack(
                language: "es", kind: .core,
                terms: stage1Words.map { ($0, "es-MX", "Ana", false) },
                opusBytes: opus),
            language: "es")

        let bloom = VpackBloomFilter.build(language: "es", canonicalKeys: stage2Words, bitCount: 4_096, hashCount: 7)
        try store.installBloomFilterData(bloom.encode(), language: "es", bucketCount: bucketCount)

        // Serve 6 distinct Stage 2 buckets each delayed by 220 ms to prove parallel prefetch!
        for word in stage2Words {
            let hex = VpackBucketKey.bucketHex(language: "es", canonicalKey: word, bucketCount: bucketCount)
            let bucket = try buildVpack(
                language: "es", kind: .bucket, terms: [(word, "es-MX", "Ana", false)], opusBytes: opus)
            server.setRoute("/v1/es/b/\(hex).vpack", body: bucket, delayMs: 220)
        }

        // Verify partial-match 5/6 sentence triggers Stage 2 upgrade EVEN THOUGH initialDecision.mode == .humanWordsNormal!
        let speech = SpeechPlayback(pronunciationStore: store)
        defer { speech.close() }
        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        try await waitForNativeVoicePreparation(speech)

        let sixWordSpans = [(text: "uno dos tres cuatro cinco estrella", language: "es")]
        let initial = try XCTUnwrap(
            speech.resolveNextPlaybackDecision(targetID: "partial-6", spans: sixWordSpans, autoplay: false))
        XCTAssertEqual(initial.mode, .humanWordsNormal)
        XCTAssertTrue(
            speech.willAttemptStage2Upgrade(initialDecision: initial, spans: sixWordSpans, autoplay: false),
            "5/6 partial-match Deep sentence must trigger Stage 2 fetch for the 6th word")

        _ = await speech.resolveStage2UpgradeIfAvailable(
            initialDecision: initial, spans: sixWordSpans, autoplay: false)
        XCTAssertNotNil(
            store.cachedLookupTerm(rawText: "estrella", language: "es"),
            "6th word 'estrella' must now be cached locally after Stage 2 upgrade")

        // Part B: Parallel Stage 2 prefetch of 5 remaining 220 ms-delayed buckets finishes well under serial 1100 ms!
        let parallelSentence = [(text: "montaña océano jardín camino puente", language: "es")]
        let t0 = ProcessInfo.processInfo.systemUptime
        await store.prefetchStage2Buckets(for: parallelSentence, timeoutSeconds: 1.8)
        let elapsed = ProcessInfo.processInfo.systemUptime - t0
        for word in ["montaña", "océano", "jardín", "camino", "puente"] {
            XCTAssertNotNil(store.cachedLookupTerm(rawText: word, language: "es"), "Missing prefetched \(word)")
        }
        XCTAssertLessThan(
            elapsed, 0.95,
            "Parallel prefetch of 5x220ms buckets must beat serial ~1.1s (took \(elapsed)s)")

        // Part C: Cold launch while OFFLINE hits already-cached Stage 2 disk buckets IMMEDIATELY with ZERO "Neural" flash!
        let requestsBeforeCold = server.recordedPaths().count
        let (coldStore, _, coldSuite) = try makeStore(
            baseURL: baseURL, allowLoopbackHTTP: true, root: root)
        defer { UserDefaults.standard.removePersistentDomain(forName: coldSuite) }
        coldStore.offlineOnly = true

        // Cold store has empty RAM bucketReaders; disk bucket for "estrella" must hit synchronously via openVerified!
        let coldMatch = try XCTUnwrap(coldStore.cachedLookupTerm(rawText: "estrella", language: "es"))
        XCTAssertEqual(coldMatch.stage, .bucketCache)
        XCTAssertEqual(coldMatch.term.canonicalKey, "estrella")

        let coldSpeech = SpeechPlayback(pronunciationStore: coldStore)
        defer { coldSpeech.close() }
        coldSpeech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        try await waitForNativeVoicePreparation(coldSpeech)
        coldSpeech.cycleTap(message: "cold-offline-stage2", spans: [("estrella", "es")])
        XCTAssertEqual(coldSpeech.activePronunciationDecision?.mode, .humanPhraseNormal)
        XCTAssertEqual(
            coldSpeech.activePronunciationDecision?.accentLabel, "es-MX",
            "Cold offline Stage 2 hit must preserve regional accent variant immediately with ZERO Neural flash")
        XCTAssertEqual(server.recordedPaths().count, requestsBeforeCold, "Offline cold hit must send 0 HTTP requests")
        coldSpeech.stop()
    }

    // MARK: - P0-5: Preserve Bloom Across clearTransientCache() & Lazy Bloom Re-Hydration

    func testP0_5_BloomPreservedAcrossClearTransientCacheAndLazyBloomRehydration() async throws {
        let server = try TestLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let opus = try loadFixtureOpusSample()
        let bucketCount = 512
        let coreData = try buildVpack(
            language: "es", kind: .core, terms: [("hola", "es-MX", "Ana", false)], opusBytes: opus)
        let coreSha = SHA256.hash(data: coreData).map { String(format: "%02x", $0) }.joined()
        let stage2Word = "luciérnaga"
        let stage2Hex = VpackBucketKey.bucketHex(language: "es", canonicalKey: stage2Word, bucketCount: bucketCount)
        let stage2Bucket = try buildVpack(
            language: "es", kind: .bucket, terms: [(stage2Word, "es-MX", "Ana", false)], opusBytes: opus)
        let bloomBytes = VpackBloomFilter.build(
            language: "es", canonicalKeys: [stage2Word], bitCount: 2_048, hashCount: 7
        ).encode()
        let bloomSha = SHA256.hash(data: bloomBytes).map { String(format: "%02x", $0) }.joined()

        let catalog: [String: Any] = [
            "schema_version": 1,
            "cdn_base_url": baseURL.absoluteString,
            "languages": [
                [
                    "lang": "es",
                    "pack_rev": 1,
                    "core_pack": ["path": "v1/es/es-core-v1.vpack", "bytes": coreData.count, "sha256": coreSha],
                    "buckets": ["num_buckets": bucketCount, "url_template": "v1/es/b/{bucket_hex}.vpack"],
                    "bloom": ["path": "v1/es/bloom-v1.bin", "bytes": bloomBytes.count, "sha256": bloomSha]
                ]
            ]
        ]
        server.setRoute(
            "/v1/catalog-v1.json", contentType: "application/json",
            body: try JSONSerialization.data(withJSONObject: catalog))
        server.setRoute("/v1/es/bloom-v1.bin", body: bloomBytes)
        server.setRoute("/v1/es/b/\(stage2Hex).vpack", body: stage2Bucket)

        let clock = MutableClock(100.0)
        let (store, root, suite) = try makeStore(
            baseURL: baseURL, allowLoopbackHTTP: true, clock: { clock.now })
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(coreData, language: "es")
        try store.installBloomFilterData(bloomBytes, language: "es", bucketCount: bucketCount)
        _ = try store.storage.storeVerifiedBucket(stage2Bucket, language: "es", bucketHex: stage2Hex)

        // 1. clearTransientCache() wipes Stage 2 buckets while PRESERVING installed language's bloom-v1.bin!
        store.clearTransientCache()
        XCTAssertTrue(store.storage.cachedBucketRelativePaths().isEmpty)
        XCTAssertNotNil(
            store.storage.loadBloomFilter(language: "es"),
            "clearTransientCache must preserve bloom-v1.bin for installed Core Pack languages")

        // 2. Delete bloom-v1.bin on disk while Core Pack stays installed -> lazy Bloom re-hydration restores Stage 2!
        let bloomURL = try store.storage.bloomFilterURL(for: "es")
        try FileManager.default.removeItem(at: bloomURL)
        XCTAssertNil(store.storage.loadBloomFilter(language: "es"))

        // Use a fresh store instance (cold RAM) over the same directory where Core Pack exists but Bloom is missing.
        let (rehydrateStore, _, rehydrateSuite) = try makeStore(
            baseURL: baseURL, allowLoopbackHTTP: true, root: root, clock: { clock.now })
        defer { UserDefaults.standard.removePersistentDomain(forName: rehydrateSuite) }
        XCTAssertTrue(rehydrateStore.isCorePackInstalled(for: "es"))
        XCTAssertNil(rehydrateStore.storage.loadBloomFilter(language: "es"))

        let resolvedOpt = await rehydrateStore.lookupTerm(rawText: stage2Word, language: "es", allowNetwork: true)
        let resolved = try XCTUnwrap(resolvedOpt, "Lazy Bloom re-hydration must restore Stage 2 lookup automatically")
        XCTAssertEqual(resolved.term.canonicalKey, stage2Word)
        XCTAssertEqual(resolved.stage, .bucketFetched)
        XCTAssertNotNil(
            rehydrateStore.storage.loadBloomFilter(language: "es"),
            "Re-hydrated bloom-v1.bin must be persisted back to disk")
        XCTAssertTrue(server.recordedPaths().contains("/v1/es/bloom-v1.bin"))
    }

    // MARK: - P1-2: CJK (ja, zh) & Thai (th) NLTokenizer + French Elisions & Hyphenated Compounds

    func testP1_2_CJKAndThaiNLTokenizerAndCompoundElisionFallback() async throws {
        // 1. Real NaturalLanguage NLTokenizer word segmentation on unspaced ja, zh, th sentences!
        let jaSpans = PronunciationTokenizer.tokenize("今日はいい天気です", language: "ja")
        XCTAssertGreaterThanOrEqual(
            jaSpans.count, 3, "Japanese must segment into multiple words: \(jaSpans.map(\.token))")

        let zhSpans = PronunciationTokenizer.tokenize("今天天气很好", language: "zh")
        XCTAssertGreaterThanOrEqual(
            zhSpans.count, 3, "Chinese must segment into multiple words: \(zhSpans.map(\.token))")

        let thSpans = PronunciationTokenizer.tokenize("สวัสดีครับผม", language: "th")
        XCTAssertGreaterThanOrEqual(thSpans.count, 2, "Thai must segment into multiple words: \(thSpans.map(\.token))")

        let opus = try loadFixtureOpusSample()
        let (store, root, suite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }

        // Install real Japanese Core Pack matching the exact NLTokenizer segments and stitch them!
        try store.installCorePackData(
            try buildVpack(
                language: "ja", kind: .core,
                terms: jaSpans.map { ($0.canonicalKey, "ja-JP", "Kenji", false) },
                opusBytes: opus),
            language: "ja")
        let jaCaps = store.cachedCapabilities(for: [("今日はいい天気です", "ja")], hasNeuralTts: true)
        XCTAssertEqual(jaCaps.totalWordCount, jaSpans.count)
        XCTAssertEqual(jaCaps.matchedHumanWordCount, jaSpans.count)
        let jaDecision = try XCTUnwrap(PronunciationPlaybackCyclePolicy.availableDecisions(for: jaCaps).first)
        XCTAssertEqual(jaDecision.mode, .humanWordsNormal)
        let jaStitchedOpt = try await HumanSpeechStitcher.renderSpan(
            text: "今日はいい天気です", language: "ja", decision: jaDecision,
            store: store, allowNetwork: false, ttsWordBridge: { _, _ in nil })
        let jaStitched = try XCTUnwrap(jaStitchedOpt)
        XCTAssertEqual(jaStitched.humanWordCount, jaSpans.count)
        XCTAssertEqual(jaStitched.bridgedWordCount, 0)

        // 2. French elisions ("l'eau", "d'accord") & hyphenated compounds ("rendez-vous") fallback sequentially!
        try store.installCorePackData(
            try buildVpack(
                language: "fr", kind: .core,
                terms: [
                    ("le", "fr-FR", "Claire", false),
                    ("eau", "fr-FR", "Claire", false),
                    ("de", "fr-FR", "Claire", false),
                    ("accord", "fr-FR", "Claire", false),
                    ("rendez", "fr-FR", "Claire", false),
                    ("vous", "fr-FR", "Claire", false)
                ],
                opusBytes: opus),
            language: "fr")

        for token in ["l'eau", "d'accord", "rendez-vous"] {
            let caps = store.cachedCapabilities(for: [(token, "fr")], hasNeuralTts: true)
            XCTAssertEqual(caps.totalWordCount, 1, "Compound \(token) is 1 token")
            XCTAssertEqual(caps.matchedHumanWordCount, 1, "Compound \(token) must match via splitCompoundFallback")
            let decision = try XCTUnwrap(PronunciationPlaybackCyclePolicy.availableDecisions(for: caps).first)
            XCTAssertEqual(decision.mode, .humanWordsNormal)
            let stitchedOpt = try await HumanSpeechStitcher.renderSpan(
                text: token, language: "fr", decision: decision,
                store: store, allowNetwork: false, ttsWordBridge: { _, _ in nil })
            let stitched = try XCTUnwrap(stitchedOpt)
            XCTAssertEqual(stitched.humanWordCount, 1)
            XCTAssertEqual(stitched.rendered.marks.count, 1)
            XCTAssertGreaterThan(stitched.rendered.pcm?.samples.count ?? 0, 1_000)
        }

        // If one part of "l'avion" ("avion") is missing and TTS bridge fails -> MUST abort (never speak "le" alone!).
        let frDecision = PronunciationCycleDecision(
            mode: .humanWordsNormal, stepIndex: 0, totalSteps: 3, playbackRate: 1.0,
            usesWholePhraseClip: false, preferAlternateAccent: false,
            badgeKey: "human_words", accentLabel: "fr-FR", speakerLabel: "Claire")
        let abortedElision = try await HumanSpeechStitcher.renderSpan(
            text: "l'avion", language: "fr", decision: frDecision,
            store: store, allowNetwork: false, ttsWordBridge: { _, _ in nil })
        XCTAssertNil(abortedElision, "Partial elision must abort cleanly rather than dropping the stem word")
    }

    // MARK: - P1-3: Installed Human Pack Works Even When System/Neural TTS Voice Is Unavailable

    func testP1_3_InstalledHumanPackWorksWhenSystemTTSVoiceMissing() async throws {
        let opus = try loadFixtureOpusSample()
        let (store, root, suite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }

        // 1. Without a Human Pack, missing TTS voice still marks SpeechPlayback `.unavailable`.
        let noPackSpeech = SpeechPlayback(
            pronunciationStore: store,
            pairFactory: { _, target, _ in MissingVoiceSpeechPair(language: target) })
        defer { noPackSpeech.close() }
        noPackSpeech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        let unavailDeadline = ContinuousClock.now.advanced(by: .seconds(3))
        while noPackSpeech.state == .preparing && ContinuousClock.now < unavailDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(noPackSpeech.state, .unavailable)

        // 2. With an installed Human Pack, missing TTS voice stays `.ready` and plays real audio on hardware!
        try store.installCorePackData(
            try buildVpack(
                language: "es", kind: .core,
                terms: [
                    ("café", "es-MX", "Ana", true),
                    ("café", "es-ES", "Carlos", true)
                ],
                opusBytes: opus),
            language: "es")

        let clock = MutableClock(200.0)
        let humanOnlySpeech = SpeechPlayback(
            pronunciationStore: store,
            clock: { clock.now },
            pairFactory: { _, target, _ in MissingVoiceSpeechPair(language: target) })
        defer { humanOnlySpeech.close() }
        humanOnlySpeech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        let readyDeadline = ContinuousClock.now.advanced(by: .seconds(3))
        while humanOnlySpeech.state == .preparing && ContinuousClock.now < readyDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(humanOnlySpeech.state, .ready, "Installed Human Pack must unlock audio without OS/neural TTS")
        XCTAssertFalse(humanOnlySpeech.hasNeuralTtsVoice)
        XCTAssertNil(humanOnlySpeech.error)

        // Tap 1 (1.0x Human) -> plays to completion!
        humanOnlySpeech.cycleTap(message: "human-only-1", spans: [("café", "es")])
        XCTAssertEqual(humanOnlySpeech.activePronunciationDecision?.mode, .humanPhraseNormal)
        let playDeadline = ContinuousClock.now.advanced(by: .seconds(10))
        while humanOnlySpeech.activeMessage == "human-only-1" && ContinuousClock.now < playDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(humanOnlySpeech.lastCompletion?.succeeded, true)

        // Tap 2 (0.78x Slow Human) -> wraps cleanly back to Human without Neural steps!
        clock.now += 1.0
        humanOnlySpeech.cycleTap(message: "human-only-1", spans: [("café", "es")])
        XCTAssertEqual(humanOnlySpeech.activePronunciationDecision?.mode, .humanSlow)
        clock.now += 1.0
        humanOnlySpeech.cycleTap(message: "human-only-1", spans: [("café", "es")])
        XCTAssertEqual(
            humanOnlySpeech.activePronunciationDecision?.mode, .humanPhraseNormal,
            "Human-only mode without TTS wraps cleanly from Slow back to Normal")
        humanOnlySpeech.stop()
    }

    // MARK: - P1-4: Content-Scoped targetID in LiveComposerLens & ImmersionBrowser

    func testP1_4_ContentScopedTargetIDInLiveComposerLensAndImmersionBrowser() async throws {
        let opus = try loadFixtureOpusSample()
        let (store, root, suite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(
            try buildVpack(
                language: "es", kind: .core,
                terms: [("café", "es-MX", "Ana", true), ("agua", "es-MX", "Ana", true)],
                opusBytes: opus),
            language: "es")

        let clock = MutableClock(300.0)
        let speech = SpeechPlayback(pronunciationStore: store, clock: { clock.now })
        defer { speech.close() }
        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        try await waitForNativeVoicePreparation(speech)

        // 1. LiveComposerLens: editing draft within 1s changes targetID so Tap 1 ALWAYS starts at Normal!
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in text == "Coffee" ? "café" : "agua" })
        defer { immersion.close() }
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)

        let lens = LiveComposerLensController()
        defer { lens.teardown() }
        lens.bind(immersion: immersion, speech: speech, speechScopeID: "scope-p1-4", enabled: true)
        await lens.refreshPairReadiness()

        lens.handleTextChange("Coffee")
        let d1 = ContinuousClock.now.advanced(by: .seconds(4))
        while !lens.lensVisible && ContinuousClock.now < d1 { try await Task.sleep(for: .milliseconds(20)) }
        let idForCoffee = lens.composerSpeechID

        lens.toggleSpeech()
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanPhraseNormal)
        clock.now += 0.5
        lens.toggleSpeech()
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanSlow)

        // Edit draft within 0.5s (well inside 12s window) -> new content-scoped ID -> Tap 1 MUST be Normal!
        clock.now += 0.5
        lens.handleTextChange("Water")
        let d2 = ContinuousClock.now.advanced(by: .seconds(4))
        while !lens.lensVisible && ContinuousClock.now < d2 { try await Task.sleep(for: .milliseconds(20)) }
        let idForWater = lens.composerSpeechID
        XCTAssertNotEqual(idForCoffee, idForWater)

        lens.toggleSpeech()
        XCTAssertEqual(
            speech.activePronunciationDecision?.mode, .humanPhraseNormal,
            "Editing a draft within 12s must start at Tap 1 Normal, never Slow")
        speech.stop()

        // 2. ImmersionBrowserModel: changing visible Shallow/Reader text within 1s starts cleanly at Tap 1 Normal!
        let browser = ImmersionBrowserModel(
            initialURL: URL(string: "https://example.org")!,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental)
        defer { browser.teardown() }

        browser.toggleSpeech(sendToPage: { _ in })
        let req1 = try XCTUnwrap(browser.pendingSpeechRequestID)
        browser.handleInbound(
            .speechText(
                requestId: req1,
                text: "\(ImmersionBrowserModel.shallowSpanDelimiter)café",
                segmentCount: 1)
        ) { _ in }
        let browserID1 = browser.activeSpeechMessageID
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanPhraseNormal)
        speech.stop()

        clock.now += 0.5
        browser.toggleSpeech(sendToPage: { _ in })
        let req2 = try XCTUnwrap(browser.pendingSpeechRequestID)
        browser.handleInbound(
            .speechText(
                requestId: req2,
                text: "\(ImmersionBrowserModel.shallowSpanDelimiter)agua",
                segmentCount: 1)
        ) { _ in }
        let browserID2 = browser.activeSpeechMessageID
        XCTAssertNotEqual(browserID1, browserID2)
        XCTAssertEqual(
            speech.activePronunciationDecision?.mode, .humanPhraseNormal,
            "New visible browser text within 12s must start at Tap 1 Normal, never Slow")
        speech.stop()
    }

    // MARK: - P1-5: Unavailable Catalog State & Full Delete Wipe (Core + Bloom + Buckets)

    func testP1_5_CatalogUnavailableStateAndDeleteCorePackWipesBucketsAndBloom() async throws {
        let server = try TestLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let opus = try loadFixtureOpusSample()
        let esCore = try buildVpack(
            language: "es", kind: .core, terms: [("hola", "es-MX", "Ana", false)], opusBytes: opus)
        let esSha = SHA256.hash(data: esCore).map { String(format: "%02x", $0) }.joined()
        let catalog: [String: Any] = [
            "schema_version": 1,
            "cdn_base_url": baseURL.absoluteString,
            "languages": [
                [
                    "lang": "es",
                    "pack_rev": 1,
                    "core_pack": ["path": "v1/es/es-core-v1.vpack", "bytes": esCore.count, "sha256": esSha],
                    "buckets": ["num_buckets": 512]
                ]
            ]
        ]
        server.setRoute(
            "/v1/catalog-v1.json", contentType: "application/json",
            body: try JSONSerialization.data(withJSONObject: catalog))

        let (store, root, suite) = try makeStore(baseURL: baseURL, allowLoopbackHTTP: true)
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }

        // 1. Catalog probe marks absent language `.unavailable` with clean coming-soon copy (not network error!).
        await store.refreshCatalogAvailability(for: "fr")
        XCTAssertEqual(store.corePackState(for: "fr"), .unavailable)
        let summary = HumanPronunciationSettingsSection.summaryText(for: .unavailable, name: "French")
        XCTAssertTrue(summary.localizedCaseInsensitiveContains("coming soon"))
        XCTAssertFalse(summary.localizedCaseInsensitiveContains("connection"))

        // 2. deleteCorePack(for: "es") wipes es Core Pack, es Bloom, buckets/es/, AND in-memory readers (keeps "ar"!).
        try store.installCorePackData(esCore, language: "es")
        let esBloom = VpackBloomFilter.build(language: "es", canonicalKeys: ["estrella"], bitCount: 2_048, hashCount: 7)
        try store.installBloomFilterData(esBloom.encode(), language: "es", bucketCount: 512)
        let esBucket = try buildVpack(
            language: "es", kind: .bucket, terms: [("estrella", "es-MX", "Ana", false)], opusBytes: opus)
        let esHex = VpackBucketKey.bucketHex(language: "es", canonicalKey: "estrella", bucketCount: 512)
        _ = try store.storage.storeVerifiedBucket(esBucket, language: "es", bucketHex: esHex)
        let arBucket = try buildVpack(
            language: "ar", kind: .bucket, terms: [("نعم", "ar-EG", "Omar", false)], opusBytes: opus)
        _ = try store.storage.storeVerifiedBucket(arBucket, language: "ar", bucketHex: "01")

        // Warm in-memory bucket reader for "es" too.
        XCTAssertNotNil(store.cachedLookupTerm(rawText: "estrella", language: "es"))

        await store.deleteCorePack(for: "es")
        XCTAssertEqual(store.corePackState(for: "es"), .idle)
        XCTAssertFalse(store.isCorePackInstalled(for: "es"))
        XCTAssertNil(store.storage.loadCorePack(language: "es"))
        XCTAssertNil(store.storage.loadBloomFilter(language: "es"))
        XCTAssertNil(store.cachedLookupTerm(rawText: "estrella", language: "es"))
        XCTAssertFalse(store.storage.cachedBucketRelativePaths().contains { $0.hasPrefix("es/") })
        XCTAssertTrue(
            store.storage.cachedBucketRelativePaths().contains("ar/01.vpack"),
            "Deleting Spanish pack must not delete Arabic cached buckets")
    }

    // MARK: - P1-7: Multi-Word Shallow Bubble Per-Word Tap Hit-Testing

    func testP1_7_MultiWordShallowBubblePerWordTapHitTesting() async throws {
        let suite = "vipi-p1-7-shallow-tap-\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }

        let reading = ChatReadingState(defaults: defaults)
        let playbackOwner = UUID()
        var activations: [(id: String, spans: [String], wordID: Int?)] = []
        reading.bindPlayback(owner: playbackOwner) { identity, audio in
            activations.append((identity.messageID, audio?.spans.map(\.text) ?? [], audio?.wordID))
        }
        defer { reading.unbindPlayback(owner: playbackOwner) }

        let original = "I want bread and water please"
        let nsOriginal = original as NSString
        let breadRange = nsOriginal.range(of: "bread")
        let waterRange = nsOriginal.range(of: "water")
        let panID = breadRange.location
        let aguaID = waterRange.location
        let result = ImmersionPresentation.complete(
            ImmersionResult(
                original: original,
                translation: "I want pan and agua please",
                spans: [
                    ImmersionSpan(
                        range: breadRange, original: "bread", translated: "pan",
                        targetRange: NSRange(location: 7, length: 3)),
                    ImmersionSpan(
                        range: waterRange, original: "water", translated: "agua",
                        targetRange: NSRange(location: 15, length: 4))
                ]
            )
        )
        let identity = ImmersionRequestIdentity(
            messageID: "shallow-multi-1", text: original, source: "en", target: "es",
            inputLanguage: "en", generation: UUID())
        let face = ImmersionTextFace(scope: UUID(), message: identity.messageID, mode: .incremental)

        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let previous = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        window.frame = scene.coordinateSpace.bounds
        let host = UIHostingController(
            rootView: ImmersionBubble(
                result: result, sourceLanguage: "en", targetLanguage: "es",
                messageID: identity.messageID, embedded: true, originalMessage: original,
                reading: reading, identity: identity, incremental: true, transitionFace: face
            )
            .frame(maxWidth: 340)
            .padding(24)
        )
        window.rootViewController = host
        window.makeKeyAndVisible()
        defer {
            window.rootViewController = nil
            window.isHidden = true
            previous?.makeKeyAndVisible()
        }

        func findTextView(_ view: UIView) -> ImmersionNativeTextView? {
            if let tv = view as? ImmersionNativeTextView { return tv }
            for child in view.subviews { if let found = findTextView(child) { return found } }
            return nil
        }

        let deadline = ContinuousClock.now.advanced(by: .seconds(3))
        var textView: ImmersionNativeTextView?
        while ContinuousClock.now < deadline {
            host.view.layoutIfNeeded()
            if let tv = findTextView(host.view), tv.bounds.width > 10, tv.attributedText.length > 0 {
                textView = tv
                break
            }
            try await Task.sleep(for: .milliseconds(15))
        }
        let tv = try XCTUnwrap(textView, "ImmersionNativeTextView must mount inside ImmersionBubble")
        tv.layoutManager.ensureLayout(for: tv.textContainer)

        // Find exact window-space centers for Word 0 ("pan"), Word 1 ("agua"), and plain text ("I want").
        var wordPoints: [Int: CGPoint] = [:]
        var plainPoint: CGPoint?
        let fullRange = NSRange(location: 0, length: tv.attributedText.length)
        tv.attributedText.enumerateAttributes(in: fullRange) { attrs, range, _ in
            let glyphs = tv.layoutManager.glyphRange(forCharacterRange: range, actualCharacterRange: nil)
            let localRect = tv.layoutManager.boundingRect(forGlyphRange: glyphs, in: tv.textContainer)
                .offsetBy(dx: tv.textContainerInset.left, dy: tv.textContainerInset.top)
            let center = tv.convert(CGPoint(x: localRect.midX, y: localRect.midY), to: window)
            if let wordID = attrs[NSAttributedString.Key("co.fallsoft.vipi.word-id")] as? Int {
                wordPoints[wordID] = center
            } else if plainPoint == nil, range.length >= 2 {
                plainPoint = center
            }
        }
        let panPoint = try XCTUnwrap(wordPoints[panID], "Must locate rendered rect for 1st word 'pan'")
        let aguaPoint = try XCTUnwrap(wordPoints[aguaID], "Must locate rendered rect for 2nd word 'agua'")
        let nonWordPoint = try XCTUnwrap(plainPoint, "Must locate rendered rect for plain text")

        // Ensure bubble frame is registered at window coordinates before tapping.
        try await Task.sleep(for: .milliseconds(50))

        // 1. Sighted tap on 2nd highlighted word ("agua") speaks ONLY "agua" (wordID == aguaID)!
        reading.tap(at: aguaPoint)
        XCTAssertEqual(activations.count, 1)
        XCTAssertEqual(activations.last?.spans, ["agua"])
        XCTAssertEqual(activations.last?.wordID, aguaID)

        // 2. Sighted tap on 1st highlighted word ("pan") speaks ONLY "pan" (wordID == panID)!
        reading.tap(at: panPoint)
        XCTAssertEqual(activations.count, 2)
        XCTAssertEqual(activations.last?.spans, ["pan"])
        XCTAssertEqual(activations.last?.wordID, panID)

        // 3. Sighted tap elsewhere on the bubble speaks the FULL bubble's replaced words ("pan", "agua")!
        reading.tap(at: nonWordPoint)
        XCTAssertEqual(activations.count, 3)
        XCTAssertEqual(activations.last?.spans, ["pan", "agua"])
        XCTAssertNil(activations.last?.wordID)

        // 4. Independent per-word cycle on SpeechPlayback: tapping Word 0 then Word 1 starts Word 1 at Normal!
        let opus = try loadFixtureOpusSample()
        let (store, root, storeSuite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: storeSuite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(
            try buildVpack(
                language: "es", kind: .core,
                terms: [("pan", "es-MX", "Ana", true), ("agua", "es-MX", "Ana", true)],
                opusBytes: opus),
            language: "es")
        let clock = MutableClock(400.0)
        let speech = SpeechPlayback(pronunciationStore: store, clock: { clock.now })
        defer { speech.close() }
        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        try await waitForNativeVoicePreparation(speech)

        speech.cycleTap(message: "shallow-multi-1", spans: [("pan", "es")], wordID: 0)
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanPhraseNormal)
        clock.now += 0.4
        speech.cycleTap(message: "shallow-multi-1", spans: [("agua", "es")], wordID: 1)
        XCTAssertEqual(
            speech.activePronunciationDecision?.mode, .humanPhraseNormal,
            "Tapping 2nd word in same Shallow bubble must start at Tap 1 Normal, not Slow")
        clock.now += 0.4
        speech.cycleTap(message: "shallow-multi-1", spans: [("agua", "es")], wordID: 1)
        XCTAssertEqual(speech.activePronunciationDecision?.mode, .humanSlow)
        speech.stop()
    }
}
