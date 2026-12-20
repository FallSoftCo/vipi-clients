import AVFoundation
import CryptoKit
import Foundation
import Network
import VipiCore
import WebKit
import XCTest
@testable import Vipi

/// Comprehensive physical `arm64` hardware & integration test suite proving all P0/P1/P2 audit fixes:
/// - Broadcast DSP v3 (`100 ms / 180 ms`) shallow & deep onset preservation, release tail, SpeechMarks, `-18.5 dBFS` bridge
/// - CC-BY 4.0 §3(a) attribution compliance, `commons_studio` URL normalization, corpus slugs, 1,750-speaker scale
/// - Serial `URLSession` delegate queue (`maxConcurrentOperationCount == 1`) & zero retain-cycle deallocation
/// - Lock-protected `erasureGeneration` race immunity, `offlineOnly` immediate cancellation, `CancellationError` propagation
/// - `VoiceAudioHandoff` mutual exclusion + `CallAudioRouter.audioSessionActivatedByCallKit` + disk-to-RAM LRU coherency
/// - `ImmersionBrowserContentRules` trailing-dot FQDNs + `userinfo@` prefixes compiled live via WebKit DFA
@MainActor final class PronunciationAndBrowserAuditTests: XCTestCase {
    private final class LoopbackServer: @unchecked Sendable {
        private struct Route: Sendable {
            let status: Int
            let contentType: String
            let body: Data
            let delayMs: Int
        }

        private let lock = NSLock()
        private let listener: NWListener
        private let queue = DispatchQueue(label: "co.fallsoft.vipi.audit-cdn", attributes: .concurrent)
        private var routes: [String: Route] = [:]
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

        func start() async throws -> URL {
            let port: UInt16 = try await withCheckedThrowingContinuation { cont in
                lock.lock()
                startContinuation = cont
                lock.unlock()
                listener.stateUpdateHandler = { [weak self] state in
                    guard let self else { return }
                    switch state {
                    case .ready:
                        self.lock.lock()
                        let c = self.startContinuation
                        self.startContinuation = nil
                        let p = self.listener.port?.rawValue ?? 0
                        self.lock.unlock()
                        if p > 0 { c?.resume(returning: p) }
                    case .failed(let err):
                        self.lock.lock()
                        let c = self.startContinuation
                        self.startContinuation = nil
                        self.lock.unlock()
                        c?.resume(throwing: err)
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
                    let head = String(data: acc[..<range.lowerBound], encoding: .utf8) ?? ""
                    let first = head.components(separatedBy: "\r\n").first ?? ""
                    let parts = first.split(separator: " ")
                    let path = parts.count >= 2 ? String(parts[1]) : ""

                    self.lock.lock()
                    let route = self.routes[path]
                    self.lock.unlock()

                    let payload: Data
                    let delay: Int
                    if let route {
                        delay = route.delayMs
                        let h =
                            "HTTP/1.1 \(route.status) OK\r\nContent-Type: \(route.contentType)\r\n"
                            + "Content-Length: \(route.body.count)\r\nConnection: close\r\n\r\n"
                        var out = Data(h.utf8)
                        out.append(route.body)
                        payload = out
                    } else {
                        delay = 0
                        let body = Data("not found".utf8)
                        let h =
                            "HTTP/1.1 404 Not Found\r\nContent-Type: text/plain\r\n"
                            + "Content-Length: \(body.count)\r\nConnection: close\r\n\r\n"
                        var out = Data(h.utf8)
                        out.append(body)
                        payload = out
                    }
                    let send: @Sendable () -> Void = {
                        conn.send(content: payload, completion: .contentProcessed { _ in conn.cancel() })
                    }
                    if delay > 0 {
                        self.queue.asyncAfter(deadline: .now() + .milliseconds(delay), execute: send)
                    } else {
                        send()
                    }
                } else if isComplete || acc.count > 65_536 {
                    conn.cancel()
                } else {
                    self.receive(conn, buffer: acc)
                }
            }
        }
    }

    private final class StubVoiceURLProtocol: URLProtocol {
        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
        override func startLoading() {
            let body = Data("voice-bytes".utf8)
            let response = HTTPURLResponse(
                url: request.url!, statusCode: 200, httpVersion: "HTTP/1.1",
                headerFields: ["Content-Length": "\(body.count)"])!
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: body)
            client?.urlProtocolDidFinishLoading(self)
        }
        override func stopLoading() {}
    }

    private final class AudioHandoffPeer {}

    // MARK: - Fixture & .vpack Builder Helpers

    private func loadRealOpus456ms() throws -> Data {
        // Real 456.5 ms mono 48 kHz RFC 7845 libopus Ogg Opus fixture (ffmpeg 220 Hz sine, 12 kbps voip).
        let b64 =
            "T2dnUwACAAAAAAAAAAAcVtB3AAAAAChGHEQBE09wdXNIZWFkAQE4AYC7AAAAAABPZ2dTAAAAAAAAAAAAABxW0HcBAAAA7twvwgE+T3B1c1RhZ3MNAAAATGF2ZjYwLjE2LjEwMAEAAAAdAAAAZW5jb2Rlcj1MYXZjNjAuMzEuMTAyIGxpYm9wdXNPZ2dTAASYVQAAAAAAABxW0HcCAAAAWirngRc3IyMeHxwhIx8jGh0fGRcTEhgcFBISJ0iBfOgQ7NGaBIBUDw0EnRQ2BPEdSQ5sJZs+R0r+gn5+zcZE9J9i+jG3VwAQsFmmKgTJpkfzJ+BIpxkEIHrS6G/3UrnxDf9HNG77ukE5u9/FtOO7sTjTMJ4QOEibowOrRcG4pY5RNpbZf9fgkIbWxTH/Eu+Z/unMlM+IK9SgSJujA6tFvMqUVrGbPeWJxAk/zfi+UTZHtACKwymjSJujCzI33skzs4gxpnokSsD9JJxv3ZWXO42GVbj8wEibowsXYoy73HvKvExpFJAfYWZV6w7oy7FkWoBIm6MLJ2pV3mhkpFP+UgW5ILvix6PQVbm4BGuvbnWEGIBIm59nJqsq4a1S5g/18tmDK0uK+iuQ7zQDMi2bdVwyAJDxGkibowOskthGbUye0P+xVf26AbkEC8Z+Bsd/vT8G5klIm6MLMjeG+qWSiAQlti1wNIoVyn7mU9h5dk5Cbs0agxXrtEibowsXYozt+pXBDjtq7IJ7JwfqdnKXlFzPSJujCxdijO2q4BgyvB6/FhM8PO/5mwUi0Pq+g9hIm6MDa7+a4vj42TlfcI+EUmekoiIU7thwHrjq9jjwSJujA6tFvMqrIx+FyGDcb9m2XH9Soh9KskibowsyN4uwcK7FCMoZBXENoew6n6s8SJujCxdiJNsut3Fjkm+zq32ZeUibowsXYozsOPSHKeF8oIhZgEibowOrRcG4pYBF+RO3ffGwN2jfglYhkEibowOrRbzEURBzibx2YCLPdAtdd2YAkkczAvBIm6MLMjeG+qRFr/FdhnAK1KptUkibowsXYiP6AyINWI+JEBrxlEibowsXYpBc+gxG6gWwGsu/9EicMeIRa5rEaDNblmVYDdisQArTRrO1Allj8myov5S95m+6vmHsaA=="
        return try XCTUnwrap(Data(base64Encoded: b64))
    }

    private func loadFixtureOpusSample(termKey: String = "cómo") throws -> Data {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(bundle.url(forResource: "pronunciation-vectors-v1", withExtension: "json"))
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: url)) as? [String: Any])
        let fixtures = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        let entry = try XCTUnwrap(fixtures.first { ($0["name"] as? String) == "es_core_two_accents" })
        let hex = try XCTUnwrap(entry["vpack_hex"] as? String)
        let reader = try VpackReader.parse(hexToData(hex))
        let term = try XCTUnwrap(reader.lookup(termKey))
        return reader.readClipAudio(for: try XCTUnwrap(term.clips.first))
    }

    private func hexToData(_ hex: String) -> Data {
        var out: [UInt8] = []
        out.reserveCapacity(hex.count / 2)
        var i = hex.startIndex
        while i < hex.endIndex {
            let n = hex.index(i, offsetBy: 2)
            out.append(UInt8(hex[i..<n], radix: 16)!)
            i = n
        }
        return Data(out)
    }

    private struct BuilderSpeaker {
        let name: String
        let source: String
        let baseURL: String
        let license: VpackLicense
    }

    private struct BuilderTerm {
        let key: String
        let speakerIndex: Int
        let accent: String
        let isPhrase: Bool
        let durationMs: UInt16
        let vadStartMs: UInt16
        let vadEndMs: UInt16
    }

    private func buildCustomVpack(
        language: String,
        kind: VpackPackKind,
        speakers: [BuilderSpeaker],
        terms: [BuilderTerm],
        opusBytes: Data
    ) throws -> Data {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        var stringPool = Data()
        func addStr(_ s: String) -> (UInt32, Int) {
            let d = Data(s.utf8)
            let off = UInt32(stringPool.count)
            stringPool.append(d)
            return (off, d.count)
        }
        func putU16(_ d: inout Data, _ v: UInt16) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { d.append(contentsOf: $0) }
        }
        func putU32(_ d: inout Data, _ v: UInt32) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { d.append(contentsOf: $0) }
        }
        func putU64(_ d: inout Data, _ v: UInt64) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { d.append(contentsOf: $0) }
        }
        func putAscii(_ d: inout Data, _ s: String, len: Int) {
            let b = Array(s.utf8.prefix(len))
            d.append(contentsOf: b)
            if b.count < len { d.append(contentsOf: [UInt8](repeating: 0, count: len - b.count)) }
        }

        var speakerRecords = Data()
        for spk in speakers {
            let n = addStr(spk.name)
            let src = addStr(spk.source)
            let u = addStr(spk.baseURL)
            putU32(&speakerRecords, n.0)
            putU32(&speakerRecords, src.0)
            putU32(&speakerRecords, u.0)
            putU16(&speakerRecords, UInt16(n.1))
            putU16(&speakerRecords, UInt16(src.1))
            putU16(&speakerRecords, UInt16(u.1))
            putU16(&speakerRecords, 175)
            speakerRecords.append(spk.license.rawValue)
            speakerRecords.append(0)
            putU16(&speakerRecords, 0)
        }

        let slugRef = addStr("s")
        var grouped: [String: [BuilderTerm]] = [:]
        for t in terms { grouped[t.key, default: []].append(t) }
        let sorted = grouped.map { key, items in
            (key: key, hash: VpackBucketKey.termKeyHash64(language: baseLang, canonicalKey: key), items: items)
        }.sorted { $0.hash != $1.hash ? $0.hash < $1.hash : $0.key < $1.key }

        var clipRecords = Data()
        var termRecords = Data()
        var clipCount: UInt32 = 0
        for entry in sorted {
            let firstClip = clipCount
            for item in entry.items {
                putU32(&clipRecords, 0)
                putU32(&clipRecords, UInt32(opusBytes.count))
                putU32(&clipRecords, slugRef.0)
                putU16(&clipRecords, UInt16(item.speakerIndex))
                putU16(&clipRecords, item.durationMs)
                putU16(&clipRecords, item.vadStartMs)
                putU16(&clipRecords, item.vadEndMs)
                putU16(&clipRecords, UInt16(bitPattern: Int16(-4096)))
                putU16(&clipRecords, 175)
                clipRecords.append(UInt8(slugRef.1))
                let flags: UInt8 =
                    VpackClip.flagAnchor | VpackClip.flagStudio | (item.isPhrase ? VpackClip.flagPhrase : 0)
                clipRecords.append(flags)
                putAscii(&clipRecords, item.accent, len: 6)
                clipCount += 1
            }
            let kRef = addStr(entry.key)
            let mRef = addStr("\(entry.key)\u{1F}\u{1F}")
            putU64(&termRecords, entry.hash)
            putU32(&termRecords, kRef.0)
            putU16(&termRecords, UInt16(kRef.1))
            putU16(&termRecords, UInt16(entry.items.count))
            putU32(&termRecords, firstClip)
            putU32(&termRecords, mRef.0)
            putU16(&termRecords, UInt16(mRef.1))
            let tFlags: UInt16 =
                entry.items.contains(where: \.isPhrase) ? VpackTerm.flagPhrase : VpackTerm.flagSurface
            putU16(&termRecords, tFlags)
            putU32(&termRecords, 0)
        }

        let termOff = UInt32(VpackReader.headerBytes)
        let clipOff = termOff + UInt32(termRecords.count)
        let speakerOff = clipOff + UInt32(clipRecords.count)
        let stringOff = speakerOff + UInt32(speakerRecords.count)
        let blobOff = stringOff + UInt32(stringPool.count)
        let totalBytes = blobOff + UInt32(opusBytes.count)

        var header = Data([0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A])
        putU16(&header, VpackReader.formatVersion)
        putU16(&header, kind.rawValue)
        putAscii(&header, baseLang, len: 8)
        putU32(&header, 1)
        putU32(&header, UInt32(sorted.count))
        putU32(&header, clipCount)
        putU32(&header, UInt32(speakers.count))
        putU32(&header, termOff)
        putU32(&header, clipOff)
        putU32(&header, speakerOff)
        putU32(&header, stringOff)
        putU32(&header, blobOff)
        putU32(&header, totalBytes)
        putU32(&header, 0)

        var out = Data()
        out.reserveCapacity(Int(totalBytes))
        out.append(header)
        out.append(termRecords)
        out.append(clipRecords)
        out.append(speakerRecords)
        out.append(stringPool)
        out.append(opusBytes)

        var crc = VpackCrc32c.update(0xFFFF_FFFF, data: out, offset: 0, length: 60)
        crc = VpackCrc32c.update(
            crc, data: out, offset: VpackReader.headerBytes, length: out.count - VpackReader.headerBytes)
        var finalLE = VpackCrc32c.finalize(crc).littleEndian
        withUnsafeBytes(of: &finalLE) { out.replaceSubrange(60..<64, with: $0) }
        _ = try VpackReader.parse(out)
        return out
    }

    private func makeStore(
        baseURL: URL = PronunciationCdnClient.defaultBaseURL,
        allowLoopbackHTTP: Bool = false,
        maxBucketCacheBytes: Int64 = NativePronunciationStorage.defaultMaxBucketCacheBytes
    ) throws -> (store: NativePronunciationStore, root: URL, suite: String) {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-audit-\(UUID().uuidString)", isDirectory: true)
        let suite = "vipi.audit.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let storage = NativePronunciationStorage(
            corePacksDirectory: dir.appendingPathComponent("Packs", isDirectory: true),
            bucketCacheDirectory: dir.appendingPathComponent("Buckets", isDirectory: true),
            maxBucketCacheBytes: maxBucketCacheBytes
        )
        let client = PronunciationCdnClient(baseURL: baseURL, allowLoopbackHTTP: allowLoopbackHTTP)
        let store = NativePronunciationStore(
            storage: storage, cdnClient: client, defaults: defaults, networkCheck: { _ in true })
        return (store, dir, suite)
    }

    // MARK: - 1. Broadcast DSP v3 Onset, Release Tail, SpeechMarks & -18.5 dBFS Bridge Loudness

    func testBroadcastDSPv3ShallowAndDeepOnsetReleaseMarksAndBridgedLoudness() async throws {
        // Synthetic Broadcast DSP v3 waveform: 100 ms pre-roll silence, 320 ms unity speech (100..420 ms),
        // 180 ms decaying release tail (420..600 ms) -> total 600 ms @ 24 kHz = 14,400 samples.
        let sr = HumanSpeechStitcher.samplesPerMillisecond
        var waveform = [Float](repeating: 0, count: 600 * sr)
        for i in (100 * sr)..<(420 * sr) { waveform[i] = 0.8 }
        for i in (420 * sr)..<(600 * sr) { waveform[i] = 0.25 }

        // A. Deep stitched trim: prePad=25 ms (> 18 ms crossfade), postPad=45 ms.
        let deep = HumanSpeechStitcher.trimDecodedSamples(
            waveform,
            vadStartMs: 100,
            vadEndMs: 420,
            prePadMs: HumanSpeechStitcher.deepPrePadMs,
            postPadMs: HumanSpeechStitcher.deepPostPadMs
        )
        XCTAssertEqual(deep.leadingPadSamples, 25 * sr)
        XCTAssertEqual(deep.trailingPadSamples, 45 * sr)
        XCTAssertEqual(deep.vadStartSample, 25 * sr)
        XCTAssertEqual(deep.vadEndSample, (25 + 320) * sr)

        var deepOut = [Float](repeating: 0, count: deep.samples.count + 480)
        let deepFadeIn = HumanSpeechStitcher.boundedDeepFadeSamples(availablePadSamples: deep.leadingPadSamples)
        let deepFadeOut = HumanSpeechStitcher.boundedDeepFadeSamples(availablePadSamples: deep.trailingPadSamples)
        XCTAssertEqual(deepFadeIn, HumanSpeechStitcher.hannCrossfadeSamples)
        XCTAssertEqual(deepFadeOut, HumanSpeechStitcher.hannCrossfadeSamples)
        HumanSpeechStitcher.mixWithHannCrossfade(
            clip: deep.samples, into: &deepOut, at: 240, fadeInSamples: deepFadeIn, fadeOutSamples: deepFadeOut)
        // Exact onset sample at vadStart MUST be 100% unattenuated (0.8), AND release tail survives 27 ms past vadEnd!
        XCTAssertEqual(deepOut[240 + deep.vadStartSample], 0.8, accuracy: 0.0001, "Deep onset must NOT be clipped")
        XCTAssertEqual(
            deepOut[240 + deep.vadEndSample + 20 * sr], 0.25, accuracy: 0.0001,
            "Consonant release must survive unattenuated 20 ms past vadEnd")

        // B. Tight pre-roll (8 ms < 18 ms) bounds fade-in to 8 ms so onset is STILL 100% unattenuated!
        var tightWave = [Float](repeating: 0, count: 300 * sr)
        for i in (8 * sr)..<(200 * sr) { tightWave[i] = 0.75 }
        let tight = HumanSpeechStitcher.trimDecodedSamples(
            tightWave,
            vadStartMs: 8,
            vadEndMs: 200,
            prePadMs: HumanSpeechStitcher.deepPrePadMs,
            postPadMs: HumanSpeechStitcher.deepPostPadMs
        )
        XCTAssertEqual(tight.leadingPadSamples, 8 * sr)
        let tightFadeIn = HumanSpeechStitcher.boundedDeepFadeSamples(availablePadSamples: tight.leadingPadSamples)
        XCTAssertEqual(tightFadeIn, 8 * sr)
        var tightOut = [Float](repeating: 0, count: tight.samples.count)
        HumanSpeechStitcher.mixWithHannCrossfade(
            clip: tight.samples, into: &tightOut, at: 0, fadeInSamples: tightFadeIn, fadeOutSamples: deepFadeOut)
        XCTAssertEqual(tightOut[tight.vadStartSample], 0.75, accuracy: 0.0001)
        // Zero-pad falls back to 5 ms min edge fade.
        XCTAssertEqual(
            HumanSpeechStitcher.boundedDeepFadeSamples(availablePadSamples: 0),
            HumanSpeechStitcher.minEdgeFadeSamples)

        // C. Shallow whole-phrase trim: prePad=25 ms, postPad=65 ms, edge blend <= 5 ms!
        let shallow = HumanSpeechStitcher.trimDecodedSamples(
            waveform,
            vadStartMs: 100,
            vadEndMs: 420,
            prePadMs: HumanSpeechStitcher.wholePhrasePrePadMs,
            postPadMs: HumanSpeechStitcher.wholePhrasePostPadMs
        )
        XCTAssertEqual(shallow.leadingPadSamples, 25 * sr)
        XCTAssertEqual(shallow.trailingPadSamples, 65 * sr)
        let shallowFadeIn = HumanSpeechStitcher.boundedWholePhraseFadeSamples(
            availablePadSamples: shallow.leadingPadSamples, hasVadBounds: true, clipCount: shallow.samples.count)
        XCTAssertEqual(shallowFadeIn, HumanSpeechStitcher.wholePhraseMaxEdgeFadeSamples)
        XCTAssertEqual(
            HumanSpeechStitcher.boundedWholePhraseFadeSamples(
                availablePadSamples: 2 * sr, hasVadBounds: true, clipCount: shallow.samples.count),
            2 * sr)

        // D. End-to-end whole-phrase single-word SpeechMark anchored to [rebasedVadStart, rebasedVadEnd] over real Opus!
        let opus = try loadRealOpus456ms()
        let decodedFixture = try OggOpusDecoder.decode(opus)
        let totalFixtureMs = decodedFixture.samples.count / sr
        XCTAssertGreaterThanOrEqual(totalFixtureMs, 420)
        let vadStartMs = UInt16(100)
        let vadEndMs = UInt16(360)  // 260 ms >= 140 ms plausible minimum for "hola"
        let pack = try buildCustomVpack(
            language: "es",
            kind: .core,
            speakers: [
                BuilderSpeaker(
                    name: "Ana", source: "commons_studio",
                    baseURL: "https://commons.wikimedia.org/wiki/File:", license: .ccBySa4_0)
            ],
            terms: [
                BuilderTerm(
                    key: "hola", speakerIndex: 0, accent: "es-MX", isPhrase: true,
                    durationMs: UInt16(totalFixtureMs), vadStartMs: vadStartMs, vadEndMs: vadEndMs)
            ],
            opusBytes: opus
        )
        let (store, root, suite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(pack, language: "es")
        let phraseDecision = PronunciationCycleDecision(
            mode: .humanPhraseNormal, stepIndex: 0, totalSteps: 3, playbackRate: 1.0,
            usesWholePhraseClip: true, preferAlternateAccent: false,
            badgeKey: "human_phrase", accentLabel: "es-MX", speakerLabel: "Ana"
        )
        let renderedPhraseOpt = try await HumanSpeechStitcher.renderSpan(
            text: "hola", language: "es", decision: phraseDecision,
            store: store, allowNetwork: false, ttsWordBridge: { _, _ in nil })
        let renderedPhrase = try XCTUnwrap(renderedPhraseOpt)
        let singleMark = try XCTUnwrap(renderedPhrase.rendered.marks.first)
        let expectedPad = 12 * sr
        let expectedMarkStart = (expectedPad + HumanSpeechStitcher.wholePhrasePrePadMs * sr) * 4
        let expectedMarkEnd =
            (expectedPad + (HumanSpeechStitcher.wholePhrasePrePadMs + Int(vadEndMs - vadStartMs)) * sr) * 4
        XCTAssertEqual(singleMark.byteSampleOffset, expectedMarkStart)
        XCTAssertEqual(singleMark.endByteSampleOffset, expectedMarkEnd)
        // Confirm mark ends strictly before trailing release cushion (not stretched to full clip end).
        let fullClipEndByte = (expectedPad + (totalFixtureMs - 5) * sr) * 4
        XCTAssertLessThan(singleMark.endByteSampleOffset ?? Int.max, fullClipEndByte)

        // D2. Truncated 25 ms whole-phrase clip for "hola" on the 86.5 ms fixture is rejected cleanly.
        let shortOpus = try loadFixtureOpusSample(termKey: "cómo estás")
        let shortFixtureMs = try OggOpusDecoder.decode(shortOpus).samples.count / sr
        XCTAssertGreaterThanOrEqual(shortFixtureMs, 75)
        let corruptPack = try buildCustomVpack(
            language: "es",
            kind: .core,
            speakers: [
                BuilderSpeaker(
                    name: "Ana", source: "commons_studio",
                    baseURL: "https://commons.wikimedia.org/wiki/File:", license: .ccBySa4_0)
            ],
            terms: [
                BuilderTerm(
                    key: "hola", speakerIndex: 0, accent: "es-MX", isPhrase: true,
                    durationMs: UInt16(shortFixtureMs), vadStartMs: 30, vadEndMs: 55)
            ],
            opusBytes: shortOpus
        )
        let (corruptStore, corruptRoot, corruptSuite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: corruptSuite)
            try? FileManager.default.removeItem(at: corruptRoot)
        }
        try corruptStore.installCorePackData(corruptPack, language: "es")
        let corruptCaps = corruptStore.cachedCapabilities(for: [("hola", "es")])
        XCTAssertFalse(corruptCaps.hasHumanPhrase)
        XCTAssertEqual(corruptCaps.matchedHumanWordCount, 0)
        let rejectedPhrase = try await HumanSpeechStitcher.renderSpan(
            text: "hola", language: "es", decision: phraseDecision,
            store: corruptStore, allowNetwork: false, ttsWordBridge: { _, _ in nil })
        XCTAssertNil(rejectedPhrase)

        // E. Bridged TTS word loudness targets -18.5 dBFS RMS (Broadcast DSP v3 -16.0 LUFS parity).
        let rawTone = (0..<(240 * sr)).map { i in Float(0.35 * sin(2.0 * .pi * 220.0 * Double(i) / 24_000.0)) }
        let bridged = try HumanSpeechStitcher.prepareBridgedWordPCM(
            BufferedPCM(sampleRate: 24_000, channels: 1, samples: rawTone))
        var sumSq: Double = 0
        var active = 0
        for s in bridged where abs(s) >= 0.004 {
            sumSq += Double(s) * Double(s)
            active += 1
        }
        let rmsDbfs = 20.0 * log10(sqrt(sumSq / Double(max(1, active))))
        XCTAssertEqual(rmsDbfs, -18.5, accuracy: 0.6, "Bridged word RMS must match -18.5 dBFS (-16 LUFS parity)")
    }

    func testClipSpeechDurationPlausibilityGuardAndFallback() async throws {
        // Exact Android parity cases.
        XCTAssertFalse(
            HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "الجديدة", vadStartMs: 0, vadEndMs: 130))
        XCTAssertFalse(HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "الأزمة", vadStartMs: 0, vadEndMs: 20))
        XCTAssertFalse(
            HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "مَسْئُوْلِيَّة", vadStartMs: 0, vadEndMs: 160))
        XCTAssertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "جديدة", vadStartMs: 0, vadEndMs: 600))
        XCTAssertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "أين", vadStartMs: 0, vadEndMs: 400))
        XCTAssertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "تقع", vadStartMs: 0, vadEndMs: 410))
        XCTAssertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "no", vadStartMs: 0, vadEndMs: 120))
        XCTAssertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "الجديدة", vadStartMs: 0, vadEndMs: 0))
        // Tatweel (U+0640) excluded from base letter count: "جـديـدة" has 5 base letters -> min 175 ms.
        XCTAssertFalse(
            HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "جـديـدة", vadStartMs: 0, vadEndMs: 174))
        XCTAssertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible(token: "جـديـدة", vadStartMs: 0, vadEndMs: 175))

        let opus = try loadRealOpus456ms()
        let keyWhere = PronunciationTextNormalizer.normalize("أين", language: "ar")
        let keyLocated = PronunciationTextNormalizer.normalize("تقع", language: "ar")
        let keyNew = PronunciationTextNormalizer.normalize("الجديدة", language: "ar")
        let speakers = [
            BuilderSpeaker(
                name: "CorruptSpk", source: "wikipa",
                baseURL: "https://commons.wikimedia.org/", license: .ccBySa4_0),
            BuilderSpeaker(
                name: "HealthySpk", source: "lingua_libre",
                baseURL: "https://commons.wikimedia.org/", license: .ccBy4_0)
        ]

        // 1. Word-level stitching bridges corrupt 130 ms 'الجديدة' while keeping valid 'أين' and 'تقع'.
        let bridgePack = try buildCustomVpack(
            language: "ar",
            kind: .core,
            speakers: speakers,
            terms: [
                BuilderTerm(
                    key: keyWhere, speakerIndex: 0, accent: "ar-EG", isPhrase: false,
                    durationMs: 440, vadStartMs: 0, vadEndMs: 400),
                BuilderTerm(
                    key: keyLocated, speakerIndex: 0, accent: "ar-EG", isPhrase: false,
                    durationMs: 440, vadStartMs: 0, vadEndMs: 410),
                BuilderTerm(
                    key: keyNew, speakerIndex: 0, accent: "ar-EG", isPhrase: false,
                    durationMs: 310, vadStartMs: 0, vadEndMs: 130)
            ],
            opusBytes: opus
        )
        let (store1, root1, suite1) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite1)
            try? FileManager.default.removeItem(at: root1)
        }
        try store1.installCorePackData(bridgePack, language: "ar")
        let caps1 = store1.cachedCapabilities(for: [("أين تقع الجديدة", "ar")])
        XCTAssertEqual(caps1.totalWordCount, 3)
        XCTAssertEqual(caps1.matchedHumanWordCount, 2)

        actor BridgeRecorder {
            var tokens: [String] = []
            func record(_ t: String) { tokens.append(t) }
        }
        let recorder = BridgeRecorder()
        let wordDecision = PronunciationCycleDecision(
            mode: .humanWordsNormal, stepIndex: 0, totalSteps: 2, playbackRate: 1.0,
            usesWholePhraseClip: false, preferAlternateAccent: false,
            badgeKey: "human_words", accentLabel: "ar-EG", speakerLabel: "CorruptSpk"
        )
        let bridgedResult: StitchedHumanSpeech? = try await HumanSpeechStitcher.renderSpan(
            text: "أين تقع الجديدة", language: "ar", decision: wordDecision,
            store: store1, allowNetwork: false
        ) { token, _ in
            await recorder.record(token)
            let count = 220 * 24
            var tone = [Float](repeating: 0, count: count)
            for i in 0..<count {
                tone[i] = Float(0.25 * sin(2.0 * Double.pi * 220.0 * Double(i) / 24_000.0))
            }
            return BufferedPCM(sampleRate: 24_000, channels: 1, samples: tone)
        }
        let stitched = try XCTUnwrap(bridgedResult)
        XCTAssertEqual(stitched.humanWordCount, 2)
        XCTAssertEqual(stitched.bridgedWordCount, 1)
        let recorded = await recorder.tokens
        XCTAssertEqual(recorded, ["الجديدة"])

        // 2. When a term has both a corrupt 130 ms clip and a healthy 420 ms clip, stitcher picks the healthy one.
        let dualPack = try buildCustomVpack(
            language: "ar",
            kind: .core,
            speakers: speakers,
            terms: [
                BuilderTerm(
                    key: keyWhere, speakerIndex: 0, accent: "ar-EG", isPhrase: false,
                    durationMs: 440, vadStartMs: 0, vadEndMs: 400),
                BuilderTerm(
                    key: keyLocated, speakerIndex: 0, accent: "ar-EG", isPhrase: false,
                    durationMs: 440, vadStartMs: 0, vadEndMs: 410),
                BuilderTerm(
                    key: keyNew, speakerIndex: 0, accent: "ar-EG", isPhrase: false,
                    durationMs: 310, vadStartMs: 0, vadEndMs: 130),
                BuilderTerm(
                    key: keyNew, speakerIndex: 1, accent: "ar-DZ", isPhrase: false,
                    durationMs: 440, vadStartMs: 0, vadEndMs: 420)
            ],
            opusBytes: opus
        )
        let (store2, root2, suite2) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite2)
            try? FileManager.default.removeItem(at: root2)
        }
        try store2.installCorePackData(dualPack, language: "ar")
        let caps2 = store2.cachedCapabilities(for: [("أين تقع الجديدة", "ar")])
        XCTAssertEqual(caps2.matchedHumanWordCount, 3)
        let dualResult = try await HumanSpeechStitcher.renderSpan(
            text: "أين تقع الجديدة", language: "ar", decision: wordDecision,
            store: store2, allowNetwork: false, ttsWordBridge: { _, _ in nil })
        let dualStitched = try XCTUnwrap(dualResult)
        XCTAssertEqual(dualStitched.humanWordCount, 3)
        XCTAssertEqual(dualStitched.bridgedWordCount, 0)
    }

    // MARK: - 2. CC-BY 4.0 Attribution, commons_studio Normalization, Corpus Slugs & 1,750-Speaker Scale

    func testAttributionNormalizationSlugsUniqueIDsLedgerLinksAnd1750SpeakerScale() async throws {
        // 1. Broken commons_studio bare prefix normalizes cleanly while real File: links stay intact.
        XCTAssertEqual(
            PronunciationAttributionFormatter.normalizedBaseURL("https://commons.wikimedia.org/wiki/File:"),
            "https://commons.wikimedia.org/"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.normalizedBaseURL("http://commons.wikimedia.org/wiki/File: "),
            "https://commons.wikimedia.org/"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.normalizedBaseURL("https://commons.wikimedia.org/wiki/File:Es-hola.ogg"),
            "https://commons.wikimedia.org/wiki/File:Es-hola.ogg"
        )

        // 2. All ingestion corpus slugs map to clean user-facing labels.
        XCTAssertEqual(
            PronunciationAttributionFormatter.displaySource(
                source: "commons_studio", license: .ccBySa4_0, baseURL: "https://commons.wikimedia.org/"),
            "Wikimedia Commons"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.displaySource(
                source: "lingualibre_wikipa", license: .ccBy4_0, baseURL: "https://lingualibre.org"),
            "Lingua Libre / WikIPA"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.displaySource(
                source: "wiktionary_commons", license: .ccBySa3_0, baseURL: "https://commons.wikimedia.org/"),
            "Wiktionary / Wikimedia Commons"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.displaySource(
                source: "shtooka_swac", license: .ccBy2_0Fr, baseURL: "https://shtooka.net"),
            "Shtooka"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.displaySource(
                source: "common_voice", license: .cc0_1_0, baseURL: "https://commonvoice.mozilla.org"),
            "Mozilla Common Voice"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.displaySource(
                source: "cv_extracted", license: .ccBy4_0, baseURL: "https://huggingface.co/datasets/google/fleurs"),
            "Google FLEURS (Word-Extracted)"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.displaySource(
                source: "cv_extracted", license: .cc0_1_0, baseURL: "https://commonvoice.mozilla.org"),
            "Mozilla Common Voice (Word-Extracted)"
        )
        XCTAssertEqual(
            PronunciationAttributionFormatter.languageDisplayName(for: "es"),
            VipiLanguage.named("es").localizedName
        )

        // 3. Unique ForEach IDs include baseURL (zero duplicate IDs when same speaker appears across two URLs).
        let e1 = PronunciationAttributionEntry(
            language: "es", speakerName: "Ana", source: "commons_studio",
            license: .ccBy4_0, baseURL: "https://commons.wikimedia.org/wiki/File:")
        let e2 = PronunciationAttributionEntry(
            language: "es", speakerName: "Ana", source: "commons_studio",
            license: .ccBy4_0, baseURL: "https://lingualibre.org")
        XCTAssertEqual(e1.baseURL, "https://commons.wikimedia.org/")
        XCTAssertEqual(e1.licenseURL, "https://creativecommons.org/licenses/by/4.0/")
        XCTAssertNotEqual(e1.id, e2.id)

        // 4. Broadcast DSP v3 & forced-alignment disclosure present verbatim.
        let disclosure = PronunciationAudioCreditsView.modificationDisclosureText
        XCTAssertTrue(disclosure.contains("-16 LUFS"))
        XCTAssertTrue(disclosure.contains("48 kHz Ogg Opus"))
        XCTAssertTrue(disclosure.contains("forced alignment"))
        XCTAssertTrue(disclosure.contains("as-is without warranties"))

        // 5. Real 1,750-speaker .vpack parses & filters smoothly with 100% unique IDs!
        let opus = try loadFixtureOpusSample()
        let speakers = (0..<1_750).map { i in
            BuilderSpeaker(
                name: "Speaker_\(i)",
                source: i % 2 == 0 ? "commons_studio" : "cv_extracted",
                baseURL: i % 2 == 0
                    ? "https://commons.wikimedia.org/wiki/File:"
                    : "https://huggingface.co/datasets/google/fleurs",
                license: i % 2 == 0 ? .ccBySa4_0 : .ccBy4_0
            )
        }
        let bigPack = try buildCustomVpack(
            language: "es",
            kind: .core,
            speakers: speakers,
            terms: [
                BuilderTerm(
                    key: "hola", speakerIndex: 0, accent: "es-MX", isPhrase: false,
                    durationMs: 400, vadStartMs: 0, vadEndMs: 0)
            ],
            opusBytes: opus
        )
        let (store, root, suite) = try makeStore()
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try store.installCorePackData(bigPack, language: "es")

        let entries = await store.loadAttributionEntries()
        XCTAssertEqual(entries.count, 1_750)
        XCTAssertEqual(Set(entries.map(\.id)).count, 1_750, "Every speaker credit must have a unique ForEach ID")
        XCTAssertFalse(
            entries.contains { $0.baseURL.lowercased().hasSuffix("/wiki/file:") },
            "No attribution entry may retain the broken Wikimedia /wiki/File: prefix")

        let allGroups = PronunciationAudioCreditsView.filteredGroups(entries: entries, query: "")
        XCTAssertEqual(allGroups.count, 1)
        XCTAssertEqual(allGroups.first?.entries.count, 1_750)
        let filtered = PronunciationAudioCreditsView.filteredGroups(entries: entries, query: "Speaker_1749")
        XCTAssertEqual(filtered.first?.entries.count, 1)
        XCTAssertEqual(filtered.first?.entries.first?.displaySource, "Google FLEURS (Word-Extracted)")

        // 6. Per-installed-language VpackCatalogEntry.notices link resolution.
        let sha = SHA256.hash(data: bigPack).map { String(format: "%02x", $0) }.joined()
        let catalogJSON = """
            {
              "schema_version": 1,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [{
                "lang": "es",
                "pack_rev": 1,
                "core_pack": {"path": "v1/es/es-core-v1.vpack", "bytes": \(bigPack.count), "sha256": "\(sha)"},
                "buckets": {"num_buckets": 512},
                "notices": "v1/es/THIRD_PARTY_AUDIO_NOTICES.json"
              }]
            }
            """
        let manifest = try PronunciationCatalogParser.parse(Data(catalogJSON.utf8))
        store.cachedCatalog = (manifest, store.clock())
        let noticeLinks = store.installedLanguageNoticeLinks()
        XCTAssertEqual(noticeLinks.count, 1)
        XCTAssertEqual(
            noticeLinks.first?.url.absoluteString,
            "https://voices.mambovipi.app/v1/es/THIRD_PARTY_AUDIO_NOTICES.json")
    }

    // MARK: - 3. Serial URLSession Delegate Queue & Zero Retain Cycle Deallocation

    func testCdnClientSerialDelegateQueueAndZeroRetainCycleOnBothDownloaders() async throws {
        let server = try LoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }
        let opus = try loadFixtureOpusSample()
        let bucket = try buildCustomVpack(
            language: "es", kind: .bucket,
            speakers: [
                BuilderSpeaker(
                    name: "Ana", source: "lingualibre", baseURL: "https://lingualibre.org", license: .ccBy4_0)
            ],
            terms: [
                BuilderTerm(
                    key: "hola", speakerIndex: 0, accent: "es-MX", isPhrase: false,
                    durationMs: 400, vadStartMs: 0, vadEndMs: 0)
            ],
            opusBytes: opus
        )
        server.setRoute("/v1/es/b/01.vpack", body: bucket)

        weak var weakCdnClient: PronunciationCdnClient?
        do {
            let client = PronunciationCdnClient(baseURL: baseURL, allowLoopbackHTTP: true)
            weakCdnClient = client
            XCTAssertEqual(
                client.delegateQueueMaxConcurrentOperationCount, 1,
                "URLSession delegateQueue MUST be strictly serial (maxConcurrentOperationCount == 1)")
            let fetched = try await client.fetchBucket(language: "es", bucketHex: "01")
            XCTAssertEqual(fetched, bucket)
        }
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertNil(weakCdnClient, "PronunciationCdnClient must deallocate cleanly with zero URLSession retain cycle")

        // Also verify VerifiedVoiceDownloader deallocates cleanly after active URLSession creation!
        weak var weakVoiceDownloader: VerifiedVoiceDownloader?
        do {
            let config = URLSessionConfiguration.ephemeral
            config.protocolClasses = [StubVoiceURLProtocol.self]
            let downloader = VerifiedVoiceDownloader(configuration: config)
            weakVoiceDownloader = downloader
            let body = Data("voice-bytes".utf8)
            let sha = SHA256.hash(data: body).map { String(format: "%02x", $0) }.joined()
            let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("voice-rc-\(UUID().uuidString)")
            defer { try? FileManager.default.removeItem(at: tmp) }
            try await downloader.downloadFile(
                from: URL(string: "https://example.invalid/voice.onnx")!,
                to: tmp,
                expectedBytes: Int64(body.count),
                expectedSha256: sha,
                onBytes: { _ in }
            )
        }
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertNil(
            weakVoiceDownloader,
            "VerifiedVoiceDownloader must deallocate cleanly with zero URLSession retain cycle")
    }

    // MARK: - 4. Erasure Generation Race, offlineOnly Cancel, Cancelled-Tap Race, Audio Handoff & LRU Coherency

    func testErasureGenerationRaceOfflineOnlyCancelCancelledTapAndCacheCoherency() async throws {
        let server = try LoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let opus = try loadFixtureOpusSample()
        let spk = [
            BuilderSpeaker(name: "Ana", source: "lingualibre", baseURL: "https://lingualibre.org", license: .ccBy4_0)
        ]
        let bucketA = try buildCustomVpack(
            language: "es", kind: .bucket, speakers: spk,
            terms: [
                BuilderTerm(
                    key: "alfa", speakerIndex: 0, accent: "es-MX", isPhrase: false,
                    durationMs: 400, vadStartMs: 0, vadEndMs: 0)
            ],
            opusBytes: opus
        )
        let bucketB = try buildCustomVpack(
            language: "es", kind: .bucket, speakers: spk,
            terms: [
                BuilderTerm(
                    key: "beta", speakerIndex: 0, accent: "es-MX", isPhrase: false,
                    durationMs: 400, vadStartMs: 0, vadEndMs: 0)
            ],
            opusBytes: opus
        )
        let bloomBytes = VpackBloomFilter.build(
            language: "es", canonicalKeys: ["alfa", "beta"], bitCount: 2_048, hashCount: 7
        ).encode()

        // 1. Storage erasureGeneration aborts stale writes after clearTransientCache / clearAllBloomFilters / removeLanguageData.
        let (store, root, suite) = try makeStore(
            baseURL: baseURL, allowLoopbackHTTP: true, maxBucketCacheBytes: Int64(bucketA.count + 64))
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }

        let genBeforeClear = store.storage.currentErasureGeneration()
        store.storage.clearTransientCache()
        XCTAssertGreaterThan(store.storage.currentErasureGeneration(), genBeforeClear)
        XCTAssertThrowsError(
            try store.storage.storeVerifiedBucket(
                bucketA, language: "es", bucketHex: "01", expectedErasureGeneration: genBeforeClear)
        ) { err in
            XCTAssertTrue(err is CancellationError, "Stale write after clearTransientCache must abort")
        }
        XCTAssertTrue(store.storage.cachedBucketRelativePaths().isEmpty)

        let genBeforeBloomWipe = store.storage.currentErasureGeneration()
        store.storage.clearAllBloomFilters()
        XCTAssertThrowsError(
            try store.storage.storeBloomFilter(
                bloomBytes, language: "es", bucketCount: 512, expectedErasureGeneration: genBeforeBloomWipe)
        ) { err in
            XCTAssertTrue(err is CancellationError, "Stale Bloom write after clearAllBloomFilters must abort")
        }
        XCTAssertNil(store.storage.loadBloomFilter(language: "es"))

        // 2. Concurrent loopback fetch + clearTransientCache mid-flight leaves 0 disk & 0 RAM residue!
        server.setRoute("/v1/es/b/0a.vpack", body: bucketA, delayMs: 250)
        let raceFetch = Task { @MainActor in
            await store.fetchAndCacheBucket(language: "es", bucketHex: "0a")
        }
        try await Task.sleep(for: .milliseconds(50))
        store.clearTransientCache()
        let raceResult = await raceFetch.value
        XCTAssertNil(raceResult)
        XCTAssertTrue(store.storage.cachedBucketRelativePaths().isEmpty)
        XCTAssertTrue(store.bucketReaders.isEmpty)

        // 3. Flipping offlineOnly = true immediately cancels in-flight bucket fetch & blocks new fetches!
        server.setRoute("/v1/es/b/0b.vpack", body: bucketB, delayMs: 5_000)
        let t0 = ProcessInfo.processInfo.systemUptime
        let slowFetch = Task { @MainActor in
            await store.fetchAndCacheBucket(language: "es", bucketHex: "0b")
        }
        try await Task.sleep(for: .milliseconds(60))
        store.offlineOnly = true
        let cancelledByOffline = await slowFetch.value
        let elapsed = ProcessInfo.processInfo.systemUptime - t0
        XCTAssertNil(cancelledByOffline)
        XCTAssertLessThan(elapsed, 1.0, "offlineOnly = true must cancel in-flight fetches immediately")
        XCTAssertTrue(store.inFlightBucketFetches.isEmpty)
        let blockedOffline = await store.fetchAndCacheBucket(language: "es", bucketHex: "0b")
        XCTAssertNil(blockedOffline)
        store.offlineOnly = false

        // 4. Disk LRU eviction evicts matching RAM bucketReaders for strict cache coherency!
        server.setRoute("/v1/es/b/11.vpack", body: bucketA)
        server.setRoute("/v1/es/b/12.vpack", body: bucketB)
        let rA = await store.fetchAndCacheBucket(language: "es", bucketHex: "11")
        XCTAssertNotNil(rA)
        XCTAssertNotNil(store.bucketReaders["es:11"])
        let rB = await store.fetchAndCacheBucket(language: "es", bucketHex: "12")
        XCTAssertNotNil(rB)
        XCTAssertNotNil(store.bucketReaders["es:12"])
        XCTAssertNil(
            store.bucketReaders["es:11"],
            "Evicting bucket es/11.vpack from disk LRU must also evict es:11 from RAM bucketReaders")

        // 5. Cancelled-tap race: HumanSpeechStitcher rethrows CancellationError from ttsWordBridge (never returns nil!).
        let corePack = try buildCustomVpack(
            language: "es", kind: .core, speakers: spk,
            terms: [
                BuilderTerm(
                    key: "uno", speakerIndex: 0, accent: "es-MX", isPhrase: false,
                    durationMs: 400, vadStartMs: 0, vadEndMs: 0),
                BuilderTerm(
                    key: "dos", speakerIndex: 0, accent: "es-MX", isPhrase: false,
                    durationMs: 400, vadStartMs: 0, vadEndMs: 0)
            ],
            opusBytes: opus
        )
        try store.installCorePackData(corePack, language: "es")
        let wordsDecision = PronunciationCycleDecision(
            mode: .humanWordsNormal, stepIndex: 0, totalSteps: 3, playbackRate: 1.0,
            usesWholePhraseClip: false, preferAlternateAccent: false,
            badgeKey: "human_words", accentLabel: "es-MX", speakerLabel: "Ana"
        )
        let cancelStart = ProcessInfo.processInfo.systemUptime
        let renderTask = Task<StitchedHumanSpeech?, Error> {
            try await HumanSpeechStitcher.renderSpan(
                text: "uno dos tres", language: "es", decision: wordsDecision,
                store: store, allowNetwork: false,
                ttsWordBridge: { _, _ in
                    try await Task.sleep(for: .seconds(5))
                    return nil
                })
        }
        try await Task.sleep(for: .milliseconds(60))
        renderTask.cancel()
        do {
            _ = try await renderTask.value
            XCTFail("Cancelled ttsWordBridge must throw CancellationError, not return nil")
        } catch is CancellationError {
            XCTAssertLessThan(
                ProcessInfo.processInfo.systemUptime - cancelStart, 0.8,
                "Cancelled ttsWordBridge must propagate cancellation immediately")
        }

        // 6. VoiceAudioHandoff mutual exclusion & CallAudioRouter.audioSessionActivatedByCallKit!
        let speech = SpeechPlayback(pronunciationStore: store)
        defer { speech.close() }
        speech.prepare(source: "es", target: "es", warmups: ["es": "Hola."])
        let prepDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while speech.state == .preparing && ContinuousClock.now < prepDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }

        let peerA = AudioHandoffPeer()
        var peerAYielded = false
        VoiceAudioHandoff.claim(peerA) { peerAYielded = true }
        speech.cycleTap(message: "handoff-1", spans: [("uno dos", "es")])
        let playDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while speech.state != .playing && ContinuousClock.now < playDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertTrue(peerAYielded, "SpeechPlayback must yield prior VoiceAudioHandoff owner")

        // Claiming VoiceAudioHandoff from another peer stops SpeechPlayback immediately!
        let peerB = AudioHandoffPeer()
        VoiceAudioHandoff.claim(peerB) {}
        XCTAssertNil(speech.activeMessage, "VoiceAudioHandoff claim by another audio player must stop SpeechPlayback")
        VoiceAudioHandoff.release(peerB)

        // CallAudioRouter.audioSessionActivatedByCallKit stops BOTH VoiceAudioHandoff & SpeechPlayback!
        speech.cycleTap(message: "handoff-callkit", spans: [("uno dos", "es")])
        let playDeadline2 = ContinuousClock.now.advanced(by: .seconds(5))
        while speech.state != .playing && ContinuousClock.now < playDeadline2 {
            try await Task.sleep(for: .milliseconds(15))
        }
        let router = CallAudioRouter()
        router.audioSessionActivatedByCallKit(AVAudioSession.sharedInstance())
        XCTAssertNil(speech.activeMessage, "CallKit audioSessionActivated must immediately stop SpeechPlayback")
    }

    // MARK: - 5. ImmersionBrowserContentRules Trailing-Dot FQDNs + userinfo@ Live WebKit Compilation

    func testImmersionBrowserContentRulesCoversTrailingDotAndUserinfoAndCompilesLive() async throws {
        let patterns = ImmersionBrowserContentRules.urlFilterPatterns
        XCTAssertTrue(patterns.contains("^https?://localhost\\.[:/?#]"))
        XCTAssertTrue(patterns.contains("^https?://localhost\\.$"))
        XCTAssertTrue(patterns.contains("^https?://[^/?#]+\\.local\\.[:/?#]"))
        XCTAssertTrue(patterns.contains("^https?://[^/?#]+\\.internal\\.[:/?#]"))
        XCTAssertTrue(patterns.contains("^https?://[^/?#]+@localhost[:/?#]"))
        XCTAssertTrue(patterns.contains("^wss?://[^/?#]+@127\\.[0-9]+\\.[0-9]+\\.[0-9]+[:/?#]"))
        XCTAssertTrue(patterns.contains("^https?://[^/?#]+@\\[::1\\]"))
        XCTAssertTrue(patterns.contains("^https?://[^/?#]+@localhost\\.[:/?#]"))

        let store = try XCTUnwrap(WKContentRuleListStore.default())
        let compiled = try await store.compileContentRuleList(
            forIdentifier: "co.fallsoft.vipi.audit-rules-\(UUID().uuidString)",
            encodedContentRuleList: ImmersionBrowserContentRules.rulesJSON)
        XCTAssertNotNil(compiled, "Real WebKit DFA compiler must accept every v4 private-network content rule")
    }
}
