import AVFoundation
import CryptoKit
import Foundation
import Network
import VipiCore
import XCTest
@testable import Vipi

/// Physical `arm64` iOS hardware verification for Vipi's disjoint Studio Voice (`studio-v1/`,
/// `.vpack` v2, `license_id = 7`) pronunciation subsystem:
/// 1. Real `NWListener` loopback `studio-v1/catalog-v1.json` + `.vpack` v2 download, zero
///    auth/cookie/`X-Vipi-*` headers, strict human/studio cross-isolation, disjoint disk
///    directories (`StudioVoicePacks` / `StudioVoiceBuckets`), real CoreAudio `OggOpusDecoder`
///    hardware decode to non-silent 24 kHz Float32 PCM, and full account erasure.
/// 2. Real mixed Human (v1) + Studio Voice (v2) `PronunciationPlaybackCyclePolicy` cycling,
///    honest `"Studio Voice"` labels via `PronunciationModeFormatter`, real `HumanSpeechStitcher`
///    arm64 stitching, and strict exclusion of `.studioVoice` from CC audio credits.
/// 3. Live production CDN probe against `https://voices.mambovipi.app/studio-v1/catalog-v1.json`:
///    downloads & CoreAudio-decodes a real published Studio Voice pack if HTTP 200, or verifies
///    clean non-fatal 404 resilience while the CDN upload is still in flight.
@MainActor final class StudioVoiceHardwareTests: XCTestCase {
    private struct CapturedHTTPRequest: Sendable {
        let method: String
        let path: String
        let headers: [String: String]
    }

    private final class StudioLoopbackServer: @unchecked Sendable {
        private let lock = NSLock()
        private let listener: NWListener
        private let queue = DispatchQueue(label: "co.fallsoft.vipi.test-studio-cdn")
        private var routes: [String: (Int, Data)] = [:]
        private var captured: [CapturedHTTPRequest] = []
        private var startContinuation: CheckedContinuation<UInt16, Error>?

        init() throws {
            let params = NWParameters.tcp
            params.requiredLocalEndpoint = NWEndpoint.hostPort(host: .ipv4(.loopback), port: .any)
            listener = try NWListener(using: params)
        }

        func setRoute(_ path: String, status: Int = 200, body: Data) {
            lock.lock()
            routes[path] = (status, body)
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
                        let port = self.listener.port?.rawValue ?? 0
                        self.lock.unlock()
                        if port > 0 { cont?.resume(returning: port) }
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
                listener.newConnectionHandler = { [weak self] conn in
                    self?.handle(conn)
                }
                listener.start(queue: queue)
            }
            return URL(string: "http://127.0.0.1:\(readyPort)")!
        }

        func stop() { listener.cancel() }

        private func handle(_ conn: NWConnection) {
            conn.start(queue: queue)
            receive(on: conn, buffer: Data())
        }

        private func receive(on conn: NWConnection, buffer: Data) {
            conn.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] data, _, isComplete, _ in
                guard let self else {
                    conn.cancel()
                    return
                }
                var acc = buffer
                if let data { acc.append(data) }
                let sep = Data("\r\n\r\n".utf8)
                if let range = acc.range(of: sep) {
                    let head = acc[..<range.lowerBound]
                    let req = self.parseRequest(head)
                    let route: (Int, Data)?
                    self.lock.lock()
                    if let req {
                        self.captured.append(req)
                        route = self.routes[req.path]
                    } else {
                        route = nil
                    }
                    self.lock.unlock()
                    let (status, body) = route ?? (404, Data("Not found".utf8))
                    let reason = status == 200 ? "OK" : "Not Found"
                    var response = Data(
                        "HTTP/1.1 \(status) \(reason)\r\nContent-Length: \(body.count)\r\nConnection: close\r\n\r\n"
                            .utf8)
                    response.append(body)
                    conn.send(content: response, completion: .contentProcessed { _ in conn.cancel() })
                    return
                }
                if isComplete {
                    conn.cancel()
                } else {
                    self.receive(on: conn, buffer: acc)
                }
            }
        }

        private func parseRequest(_ headerData: Data) -> CapturedHTTPRequest? {
            guard let text = String(data: headerData, encoding: .utf8) else { return nil }
            let lines = text.components(separatedBy: "\r\n")
            guard let first = lines.first else { return nil }
            let parts = first.split(separator: " ")
            guard parts.count >= 2 else { return nil }
            var headers: [String: String] = [:]
            for line in lines.dropFirst() {
                if let idx = line.firstIndex(of: ":") {
                    let k = line[..<idx].trimmingCharacters(in: .whitespaces)
                    let v = line[line.index(after: idx)...].trimmingCharacters(in: .whitespaces)
                    headers[k] = v
                }
            }
            return CapturedHTTPRequest(method: String(parts[0]), path: String(parts[1]), headers: headers)
        }
    }

    // MARK: - Fixture Builders (Real ffmpeg Ogg Opus audio bytes)

    private func loadRealOpusAudioClips() throws -> [String: Data] {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(bundle.url(forResource: "pronunciation-vectors-v1", withExtension: "json"))
        let root = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let arr = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        let entry = try XCTUnwrap(arr.first { ($0["name"] as? String) == "es_core_two_accents" })
        let hex = try XCTUnwrap(entry["vpack_hex"] as? String)
        let raw = hexToData(hex)
        let reader = try VpackReader.parse(raw)
        var clips: [String: Data] = [:]
        for key in ["cómo estás", "cómo", "estás", "cafetería"] {
            let term = try XCTUnwrap(reader.lookup(key), "Missing \(key) in canonical fixture")
            let first = try XCTUnwrap(term.clips.first)
            clips[key] = try reader.readClipAudioVerified(for: first)
        }
        return clips
    }

    private func hexToData(_ hex: String) -> Data {
        var bytes: [UInt8] = []
        bytes.reserveCapacity(hex.count / 2)
        var idx = hex.startIndex
        while idx < hex.endIndex {
            let next = hex.index(idx, offsetBy: 2)
            bytes.append(UInt8(hex[idx..<next], radix: 16) ?? 0)
            idx = next
        }
        return Data(bytes)
    }

    private func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private func appendLE16(_ data: inout Data, _ v: UInt16) {
        var le = v.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }

    private func appendLE32(_ data: inout Data, _ v: UInt32) {
        var le = v.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }

    private func appendLE64(_ data: inout Data, _ v: UInt64) {
        var le = v.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }

    private func buildVpackWithRealOpus(
        language: String,
        packKind: VpackPackKind,
        entries: [String: Data],
        accents: [String],
        version: UInt16 = 2,
        license: VpackLicense = .studioVoice,
        speakerPrefix: String = "StudioVoice"
    ) -> Data {
        var stringPool = Data()
        var interned: [String: (UInt32, UInt16)] = [:]
        func intern(_ s: String) -> (UInt32, UInt16) {
            if let existing = interned[s] { return existing }
            let raw = Data(s.utf8)
            let res = (UInt32(stringPool.count), UInt16(raw.count))
            stringPool.append(raw)
            interned[s] = res
            return res
        }

        let sourceLabel = license == .studioVoice ? "gemini_3_8_flash_tts" : "lingualibre"
        let (srcOff, srcLen) = intern(sourceLabel)
        let (urlOff, urlLen) = intern("https://mambovipi.app")
        let (slugOff, slugLen) = intern(sourceLabel)

        var speakerRecords = Data()
        for idx in accents.indices {
            let (nameOff, nameLen) = intern("\(speakerPrefix)_\(language)_\(idx)")
            appendLE32(&speakerRecords, nameOff)
            appendLE32(&speakerRecords, srcOff)
            appendLE32(&speakerRecords, urlOff)
            appendLE16(&speakerRecords, nameLen)
            appendLE16(&speakerRecords, srcLen)
            appendLE16(&speakerRecords, urlLen)
            appendLE16(&speakerRecords, 160)
            speakerRecords.append(license.rawValue)
            speakerRecords.append(1)
            appendLE16(&speakerRecords, 0)
        }

        let sorted = entries.map {
            (key: $0.key, hash: VpackBucketKey.termKeyHash64(language: language, canonicalKey: $0.key), audio: $0.value)
        }
        .sorted { $0.hash != $1.hash ? $0.hash < $1.hash : $0.key < $1.key }

        var termRecords = Data()
        var clipRecords = Data()
        var blobBytes = Data()
        var clipCursor: UInt32 = 0

        for item in sorted {
            let (keyOff, keyLen) = intern(item.key)
            appendLE64(&termRecords, item.hash)
            appendLE32(&termRecords, keyOff)
            appendLE16(&termRecords, keyLen)
            appendLE16(&termRecords, UInt16(accents.count))
            appendLE32(&termRecords, clipCursor)
            appendLE32(&termRecords, 0)
            appendLE16(&termRecords, 0)
            appendLE16(&termRecords, VpackTerm.flagSurface)
            appendLE32(&termRecords, 0)

            let isPhrase = item.key.contains(" ")
            for (spkIdx, accent) in accents.enumerated() {
                let audioOff = UInt32(blobBytes.count)
                blobBytes.append(item.audio)
                appendLE32(&clipRecords, audioOff)
                appendLE32(&clipRecords, UInt32(item.audio.count))
                appendLE32(&clipRecords, slugOff)
                appendLE16(&clipRecords, UInt16(spkIdx))
                appendLE16(&clipRecords, 420)
                appendLE16(&clipRecords, 15)
                appendLE16(&clipRecords, 400)
                appendLE16(&clipRecords, UInt16(bitPattern: Int16(-4096)))
                appendLE16(&clipRecords, 160)
                clipRecords.append(UInt8(slugLen))
                var flags: UInt8 = license == .studioVoice ? VpackClip.flagStudio : 0
                if spkIdx == 0 { flags |= VpackClip.flagAnchor }
                if isPhrase { flags |= VpackClip.flagPhrase }
                clipRecords.append(flags)
                var accentPadded = Array(accent.utf8.prefix(6))
                while accentPadded.count < 6 { accentPadded.append(0) }
                clipRecords.append(contentsOf: accentPadded)
                clipCursor += 1
            }
        }

        let termOff = UInt32(VpackReader.headerBytes)
        let clipOff = termOff + UInt32(termRecords.count)
        let speakerOff = clipOff + UInt32(clipRecords.count)
        let stringOff = speakerOff + UInt32(speakerRecords.count)
        let blobOff = stringOff + UInt32(stringPool.count)
        let totalBytes = blobOff + UInt32(blobBytes.count)

        var full = Data()
        full.reserveCapacity(Int(totalBytes))
        full.append(contentsOf: [0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A])
        appendLE16(&full, version)
        appendLE16(&full, packKind.rawValue)
        var langPadded = Array(language.utf8.prefix(8))
        while langPadded.count < 8 { langPadded.append(0) }
        full.append(contentsOf: langPadded)
        appendLE32(&full, 1)
        appendLE32(&full, UInt32(sorted.count))
        appendLE32(&full, clipCursor)
        appendLE32(&full, UInt32(accents.count))
        appendLE32(&full, termOff)
        appendLE32(&full, clipOff)
        appendLE32(&full, speakerOff)
        appendLE32(&full, stringOff)
        appendLE32(&full, blobOff)
        appendLE32(&full, totalBytes)
        appendLE32(&full, 0)
        full.append(termRecords)
        full.append(clipRecords)
        full.append(speakerRecords)
        full.append(stringPool)
        full.append(blobBytes)

        var crc = VpackCrc32c.update(0xFFFF_FFFF, data: full, offset: 0, length: 60)
        crc = VpackCrc32c.update(crc, data: full, offset: 64, length: full.count - 64)
        var finalCrc = VpackCrc32c.finalize(crc).littleEndian
        withUnsafeBytes(of: &finalCrc) { bytes in
            full.replaceSubrange(60..<64, with: bytes)
        }
        return full
    }

    private func assertNonSilentPCM(_ label: String, samples: [Float], sampleRate: Double) {
        XCTAssertEqual(sampleRate, 24_000, accuracy: 0.001)
        XCTAssertGreaterThanOrEqual(samples.count, 480, "Decoded PCM too short for \(label)")
        var peak: Float = 0
        var sumSq = 0.0
        for s in samples {
            XCTAssertTrue(s.isFinite, "Non-finite PCM sample in \(label)")
            let a = abs(s)
            if a > peak { peak = a }
            sumSq += Double(s) * Double(s)
        }
        let rms = sqrt(sumSq / Double(samples.count))
        XCTAssertGreaterThan(peak, 0.01, "Decoded PCM peak silent for \(label)")
        XCTAssertGreaterThan(rms, 0.002, "Decoded PCM RMS silent for \(label)")
        print(
            String(
                format: "VIPI_STUDIO_HW_PCM platform=ios label=%@ samples=%d rms=%.4f peak=%.4f",
                label, samples.count, rms, peak))
    }

    // MARK: - 1. Loopback CDN + Cross-Isolation + Hardware CoreAudio Decode + Account Erasure

    func testStudioVoiceLoopbackCdnCrossIsolationHardwareOpusDecodeAndAccountErasure() async throws {
        let realOpus = try loadRealOpusAudioClips()
        let studioCoreBytes = buildVpackWithRealOpus(
            language: "es",
            packKind: .core,
            entries: ["cafetería": try XCTUnwrap(realOpus["cafetería"])],
            accents: ["es-419", "es-ES"]
        )
        let humanV1Bytes = buildVpackWithRealOpus(
            language: "es",
            packKind: .core,
            entries: ["cafetería": try XCTUnwrap(realOpus["cafetería"])],
            accents: ["es-MX"],
            version: 1,
            license: .ccBy4_0,
            speakerPrefix: "HumanSpeaker"
        )
        let coreSha = sha256Hex(studioCoreBytes)
        let coreRelPath = "studio-v1/es/es-core-v1-\(coreSha.prefix(8)).vpack"

        let server = try StudioLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let catalogJSON = """
            {
              "schema_version": 1,
              "pack_kind": "studio_tts",
              "vpack_version": 2,
              "source_id": "gemini_3_8_flash_tts",
              "license_id": 7,
              "cdn_base_url": "\(baseURL.absoluteString)",
              "languages": [
                {
                  "lang": "es",
                  "pack_rev": 1,
                  "core_pack": {
                    "path": "\(coreRelPath)",
                    "bytes": \(studioCoreBytes.count),
                    "sha256": "\(coreSha)",
                    "terms": 1,
                    "clips": 2,
                    "speakers": 2
                  },
                  "buckets": {
                    "num_buckets": 64,
                    "url_template": "studio-v1/es/b/{bucket_hex}.vpack"
                  }
                }
              ]
            }
            """
        server.setRoute("/studio-v1/catalog-v1.json", body: Data(catalogJSON.utf8))
        server.setRoute("/\(coreRelPath)", body: studioCoreBytes)

        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-studio-hw-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.studio-hw.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: root)
        }

        let studioClient = PronunciationCdnClient.studio(baseURL: baseURL, allowLoopbackHTTP: true)
        let humanClientOnStudio = PronunciationCdnClient(
            baseURL: baseURL,
            allowLoopbackHTTP: true,
            catalogPath: PronunciationCatalogParser.studioCatalogPath,
            allowStudio: false
        )

        // Cross-isolation checks
        do {
            _ = try await humanClientOnStudio.fetchCatalog()
            XCTFail("Human client must refuse studio_tts catalog")
        } catch {
            // Expected refusal
        }
        XCTAssertThrowsError(try VpackReader.parse(studioCoreBytes))
        XCTAssertThrowsError(try VpackReader.parseStudio(humanV1Bytes))

        // Verify disjoint default storage paths
        let defaultStudioStorage = NativePronunciationStorage(allowStudio: true)
        let defaultHumanStorage = NativePronunciationStorage(allowStudio: false)
        XCTAssertTrue(try defaultStudioStorage.corePacksDirectory().lastPathComponent == "StudioVoicePacks")
        XCTAssertTrue(try defaultHumanStorage.corePacksDirectory().lastPathComponent == "PronunciationPacks")
        XCTAssertTrue(try defaultStudioStorage.bucketCacheDirectory().lastPathComponent == "StudioVoiceBuckets")

        // Isolated store download + verification + real CoreAudio arm64 decode
        let storage = NativePronunciationStorage(
            corePacksDirectory: root.appendingPathComponent("StudioVoicePacks", isDirectory: true),
            bucketCacheDirectory: root.appendingPathComponent("StudioVoiceBuckets", isDirectory: true),
            allowStudio: true
        )
        let studioWrapper = StudioVoiceStore(storage: storage, cdnClient: studioClient, defaults: defaults)
        let manifest = try await studioClient.fetchCatalog()
        XCTAssertTrue(manifest.isStudioCatalog)
        let entry = try XCTUnwrap(manifest.entry(for: "es"))
        let targetURL = try storage.corePackURL(for: "es")
        try FileManager.default.createDirectory(
            at: targetURL.deletingLastPathComponent(), withIntermediateDirectories: true)
        try await studioClient.downloadCorePack(
            relativePath: entry.corePack.path,
            to: targetURL,
            expectedBytes: entry.corePack.bytes,
            expectedSha256: entry.corePack.sha256,
            onProgress: { _ in }
        )

        let mapped = try Data(contentsOf: targetURL, options: .mappedIfSafe)
        let reader = try VpackReader.parseStudio(mapped)
        XCTAssertTrue(reader.isStudioPack)
        XCTAssertEqual(reader.header.version, 2)

        // Zero auth/cookie/X-Vipi headers on loopback CDN requests
        let reqs = server.recordedRequests()
        XCTAssertGreaterThanOrEqual(reqs.count, 2)
        for req in reqs {
            for key in req.headers.keys {
                let lower = key.lowercased()
                XCTAssertNotEqual(lower, "authorization")
                XCTAssertNotEqual(lower, "cookie")
                XCTAssertFalse(lower.hasPrefix("x-vipi"))
            }
        }

        // Real CoreAudio arm64 hardware Opus decode
        let term = try XCTUnwrap(reader.lookup("cafetería"))
        XCTAssertEqual(term.clips.count, 2)
        let clip = try XCTUnwrap(term.clips.first)
        let oggBytes = try reader.readClipAudioVerified(for: clip)
        let t0 = ProcessInfo.processInfo.systemUptime
        let pcm = try OggOpusDecoder.decode(oggBytes)
        let decodeMs = (ProcessInfo.processInfo.systemUptime - t0) * 1000.0
        assertNonSilentPCM("studio:cafetería", samples: pcm.samples, sampleRate: pcm.sampleRate)
        print(
            String(format: "VIPI_STUDIO_HW_OPUS_DECODE platform=ios bytes=%d decodeMs=%.2f", oggBytes.count, decodeMs))

        // Account deletion erasure wipes studio store cleanly
        XCTAssertTrue(FileManager.default.fileExists(atPath: targetURL.path))
        studioWrapper.resetForAccountDeletion()
        XCTAssertNil(studioWrapper.store.cachedLookupTerm(rawText: "cafetería", language: "es"))
    }

    // MARK: - 2. Mixed Human + Studio Voice Stitching, Cycling, Honest Labels & Attribution Isolation

    func testMixedHumanAndStudioVoiceStitchingCyclingHonestLabelsAndAttributionIsolation() async throws {
        let realOpus = try loadRealOpusAudioClips()
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-studio-mix-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.studio-mix.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: root)
        }

        let studioStorage = NativePronunciationStorage(
            corePacksDirectory: root.appendingPathComponent("StudioVoicePacks", isDirectory: true),
            bucketCacheDirectory: root.appendingPathComponent("StudioVoiceBuckets", isDirectory: true),
            allowStudio: true
        )
        let humanStorage = NativePronunciationStorage(
            corePacksDirectory: root.appendingPathComponent("PronunciationPacks", isDirectory: true),
            bucketCacheDirectory: root.appendingPathComponent("PronunciationBuckets", isDirectory: true),
            allowStudio: false
        )
        let loopback = URL(string: "http://127.0.0.1:1")!
        let studioStore = NativePronunciationStore(
            storage: studioStorage,
            cdnClient: .studio(baseURL: loopback, allowLoopbackHTTP: true),
            defaults: defaults
        )
        let humanStore = NativePronunciationStore(
            storage: humanStorage,
            cdnClient: PronunciationCdnClient(baseURL: loopback, allowLoopbackHTTP: true),
            defaults: defaults
        )
        humanStore.companionStudioStore = studioStore

        let humanEs = buildVpackWithRealOpus(
            language: "es",
            packKind: .core,
            entries: [
                "cómo": try XCTUnwrap(realOpus["cómo"]),
                "estás": try XCTUnwrap(realOpus["estás"]),
                "cafetería": try XCTUnwrap(realOpus["cafetería"])
            ],
            accents: ["es-MX"],
            version: 1,
            license: .ccBy4_0,
            speakerPrefix: "HumanSpeaker"
        )
        let studioEs = buildVpackWithRealOpus(
            language: "es",
            packKind: .core,
            entries: [
                "cómo estás": try XCTUnwrap(realOpus["cómo estás"]),
                "cómo": try XCTUnwrap(realOpus["cómo"]),
                "estás": try XCTUnwrap(realOpus["estás"]),
                "cafetería": try XCTUnwrap(realOpus["cafetería"])
            ],
            accents: ["es-419", "es-ES"]
        )
        let studioAf = buildVpackWithRealOpus(
            language: "af",
            packKind: .core,
            entries: ["dankie": try XCTUnwrap(realOpus["cafetería"])],
            accents: ["af", "af"]
        )

        try humanStore.installCorePackData(humanEs, language: "es")
        try studioStore.installCorePackData(studioEs, language: "es")
        try studioStore.installCorePackData(studioAf, language: "af")

        // Attribution isolation: Studio Voice MUST NEVER appear in open-license human attributions.
        let credits = await humanStore.loadAttributionEntries()
        XCTAssertFalse(credits.isEmpty)
        XCTAssertFalse(credits.contains { $0.license == .studioVoice })

        // Verify capabilities & full cycle for shared word "cafetería"
        let sharedCaps = humanStore.cachedCapabilities(for: [(text: "cafetería", language: "es")], hasNeuralTts: true)
        XCTAssertTrue(sharedCaps.hasHumanPhrase)
        XCTAssertTrue(sharedCaps.hasStudioPhrase)
        let decisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: sharedCaps)
        XCTAssertTrue(decisions.contains { $0.mode == .humanPhraseNormal })
        XCTAssertTrue(decisions.contains { $0.mode == .studioVoiceNormal })
        XCTAssertTrue(decisions.contains { $0.mode == .studioVoiceSlow })

        let studioNormal = try XCTUnwrap(decisions.first { $0.mode == .studioVoiceNormal })
        let studioSlow = try XCTUnwrap(decisions.first { $0.mode == .studioVoiceSlow })
        XCTAssertEqual(PronunciationModeFormatter.badgeText(for: studioNormal), "Studio Voice · es-419")
        XCTAssertEqual(PronunciationModeFormatter.badgeText(for: studioSlow), "Studio Voice · es-ES · Slow")
        XCTAssertEqual(studioSlow.playbackRate, 0.78, accuracy: 0.001)

        // Studio-only expansion word (`af`: "dankie") starts directly at Studio Voice
        // and `hasAnyCorePackInstalled` recognizes Studio-only languages without a human pack.
        XCTAssertFalse(humanStore.isCorePackInstalled(for: "af"))
        XCTAssertTrue(humanStore.hasAnyCorePackInstalled(for: "af"))
        XCTAssertTrue(humanStore.hasAnyCorePackInstalled(for: "es"))
        XCTAssertFalse(humanStore.hasAnyCorePackInstalled(for: "zu"))

        // Offline-only privacy toggle propagates immediately to companion Studio Voice store.
        XCTAssertFalse(studioStore.offlineOnly)
        humanStore.offlineOnly = true
        XCTAssertTrue(
            studioStore.offlineOnly,
            "Toggling offlineOnly on humanStore must immediately propagate to companion studioStore")
        humanStore.offlineOnly = false
        XCTAssertFalse(studioStore.offlineOnly)

        let afCaps = humanStore.cachedCapabilities(for: [(text: "dankie", language: "af")], hasNeuralTts: true)
        let afFirst = try XCTUnwrap(PronunciationPlaybackCyclePolicy.availableDecisions(for: afCaps).first)
        XCTAssertEqual(afFirst.mode, .studioVoiceNormal)
        XCTAssertEqual(PronunciationModeFormatter.badgeText(for: afFirst), "Studio Voice")

        // Real CoreAudio arm64 HumanSpeechStitcher rendering for Studio Voice normal & slow
        let phraseCaps = humanStore.cachedCapabilities(for: [(text: "cómo estás", language: "es")], hasNeuralTts: true)
        let phraseDecisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: phraseCaps)
        let phraseStudioNormal = try XCTUnwrap(phraseDecisions.first { $0.mode == .studioVoiceNormal })
        let phraseStudioSlow = try XCTUnwrap(phraseDecisions.first { $0.mode == .studioVoiceSlow })

        let renderedNormal = try await HumanSpeechStitcher.renderSpan(
            text: "cómo estás",
            language: "es",
            decision: phraseStudioNormal,
            store: humanStore,
            allowNetwork: false,
            ttsWordBridge: { _, _ in nil }
        )
        let normal = try XCTUnwrap(renderedNormal)
        XCTAssertGreaterThanOrEqual(normal.studioWordCount, 1)
        XCTAssertEqual(normal.humanWordCount, 0)
        XCTAssertTrue(
            normal.rendered.marks.allSatisfy { $0.source != "human_vpack" && $0.source != "piper_bridge" },
            "Stitched Studio Voice marks must never be labeled human_vpack or piper_bridge")
        let normalPcm = try XCTUnwrap(normal.rendered.pcm)
        assertNonSilentPCM(
            "stitched:studio:normal",
            samples: normalPcm.samples,
            sampleRate: normalPcm.sampleRate)

        let renderedSlow = try await HumanSpeechStitcher.renderSpan(
            text: "cómo estás",
            language: "es",
            decision: phraseStudioSlow,
            store: humanStore,
            allowNetwork: false,
            ttsWordBridge: { _, _ in nil }
        )
        let slow = try XCTUnwrap(renderedSlow)
        XCTAssertGreaterThanOrEqual(slow.studioWordCount, 1)
        let slowPcm = try XCTUnwrap(slow.rendered.pcm)
        assertNonSilentPCM(
            "stitched:studio:slow",
            samples: slowPcm.samples,
            sampleRate: slowPcm.sampleRate)
    }

    // MARK: - 3. Live Production Studio CDN Probe / Download & Hardware Decode

    func testLiveProductionStudioCdnProbeOrDownloadAndHardwareDecode() async throws {
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-live-studio-cdn-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        let client = PronunciationCdnClient.studio(requestTimeout: 60)
        let catalog: VpackCatalogManifest
        do {
            catalog = try await client.fetchCatalog()
        } catch PronunciationCdnError.httpStatus(404) {
            print("VIPI_STUDIO_LIVE_CDN platform=ios status=404_upload_in_progress")
            return
        }

        XCTAssertTrue(catalog.isStudioCatalog)
        XCTAssertGreaterThanOrEqual(
            catalog.orderedLanguages.count, 65, "Expected >= 65 languages in live studio catalog")

        // Live human v1/ catalog must remain 100% untouched and strictly non-studio.
        let humanClient = PronunciationCdnClient(requestTimeout: 60)
        let humanCatalog = try await humanClient.fetchCatalog()
        XCTAssertFalse(humanCatalog.isStudioCatalog)
        XCTAssertGreaterThanOrEqual(
            humanCatalog.orderedLanguages.count, 65, "Expected >= 65 languages in live human catalog")

        // Multi-language live studio-v1 Core + VBF1 Bloom + Stage 2 bucket + regional accent6 +
        // human-reader cross-rejection + CoreAudio arm64 Opus hardware decode.
        let targets: [(String, Set<String>)] = [
            ("af", ["af"]),
            ("ar", ["ar-001", "ar-EG"]),
            ("en", ["en-AU", "en-GB", "en-IN", "en-US"]),
            ("es", ["es-419", "es-ES"])
        ]
        var liveStudioEsData: Data?
        var liveStudioEsReader: VpackReader?
        var liveStudioEsBucketMultiAccentWord: String?

        for (lang, requiredAccents) in targets {
            let entry = try XCTUnwrap(
                catalog.entry(for: lang), "Missing language '\(lang)' in live studio-v1 catalog")
            let coreURL = workDir.appendingPathComponent("\(lang)-studio-core-v1.vpack")
            try await client.downloadCorePack(
                relativePath: entry.corePack.path,
                to: coreURL,
                expectedBytes: entry.corePack.bytes,
                expectedSha256: entry.corePack.sha256,
                onProgress: { _ in }
            )
            let coreData = try Data(contentsOf: coreURL, options: .mappedIfSafe)
            let coreReader = try VpackReader.parseStudio(coreData)
            XCTAssertTrue(coreReader.isStudioPack)
            XCTAssertEqual(coreReader.header.packKind, .core)
            XCTAssertThrowsError(
                try VpackReader.parse(coreData), "Human reader must reject live studio-v1/\(lang) core")

            let bloomSpec = try XCTUnwrap(entry.bloom, "Missing VBF1 bloom entry for live studio-v1/\(lang)")
            let bloomData = try await client.fetchBloomFilter(
                language: lang,
                relativePath: bloomSpec.path,
                expectedBytes: bloomSpec.bytes,
                expectedSha256: bloomSpec.sha256
            )
            let bloom = try VpackBloomFilter.parse(bloomData)

            let bucketHex: String
            if entry.buckets.numBuckets <= 256 {
                bucketHex = "00"
            } else if entry.buckets.numBuckets <= 4096 {
                bucketHex = "000"
            } else {
                bucketHex = "0000"
            }
            let bucketPath = try entry.buckets.resolveBucketPath(bucketHex: bucketHex)
            let bucketData = try await client.fetchBucket(
                language: lang, bucketHex: bucketHex, relativePath: bucketPath)
            let bucketReader = try VpackReader.parseStudio(bucketData)
            XCTAssertTrue(bucketReader.isStudioPack)
            XCTAssertEqual(bucketReader.header.packKind, .bucket)
            XCTAssertThrowsError(
                try VpackReader.parse(bucketData), "Human reader must reject live studio-v1/\(lang) bucket")

            let bucketKeys = extractTermKeys(from: bucketData, reader: bucketReader, limit: 60)
            let firstBucketKey = try XCTUnwrap(bucketKeys.first, "Expected non-empty bucket \(bucketHex) for \(lang)")
            XCTAssertTrue(
                bloom.mightContain(language: lang, canonicalKey: firstBucketKey),
                "Live VBF1 bloom for \(lang) must report mightContain=true for '\(firstBucketKey)'")

            var observedAccents = Set<String>()
            var decodedClip = false
            for key in bucketKeys {
                guard let term = bucketReader.lookup(key) else { continue }
                for clip in term.clips {
                    XCTAssertEqual(bucketReader.speaker(for: clip).license, .studioVoice)
                    if !clip.accentCode.isEmpty { observedAccents.insert(clip.accentCode) }
                    if !decodedClip {
                        let oggBytes = try bucketReader.readClipAudioVerified(for: clip)
                        let pcm = try OggOpusDecoder.decode(oggBytes)
                        assertNonSilentPCM(
                            "live_studio:\(lang):\(key):\(clip.accentCode)",
                            samples: pcm.samples,
                            sampleRate: pcm.sampleRate)
                        decodedClip = true
                    }
                }
            }
            XCTAssertTrue(decodedClip, "Expected decoded live clip for \(lang)")
            for reqAccent in requiredAccents {
                XCTAssertTrue(
                    observedAccents.contains(reqAccent),
                    "Expected accent '\(reqAccent)' in live studio-v1/\(lang) bucket \(bucketHex), saw \(observedAccents.sorted())"
                )
            }
            print(
                "VIPI_STUDIO_LIVE_CDN platform=ios status=200 lang=\(lang) "
                    + "coreTerms=\(coreReader.header.termCount) coreClips=\(coreReader.header.clipCount) "
                    + "bucket=\(bucketHex) bucketTerms=\(bucketReader.header.termCount) "
                    + "bloomBytes=\(bloomData.count) accents=\(observedAccents.sorted())")
            if lang == "es" {
                liveStudioEsData = coreData
                liveStudioEsReader = coreReader
                liveStudioEsBucketMultiAccentWord = bucketKeys.first { key in
                    guard coreReader.lookup(key) == nil, let bTerm = bucketReader.lookup(key) else {
                        return false
                    }
                    let accents = Set(bTerm.clips.map(\.accentCode).filter { !$0.isEmpty })
                    return accents.contains("es-419") && accents.contains("es-ES")
                }
            }
        }

        // Live Human (v1/es) + Studio (studio-v1/es) coexistence, Stage 2 live bucket regional
        // accent rotation, Open Licenses exclusion of license_id=7, and Studio Voice erasure.
        let humanEsEntry = try XCTUnwrap(humanCatalog.entry(for: "es"))
        let humanEsURL = workDir.appendingPathComponent("es-human-core-v1.vpack")
        try await humanClient.downloadCorePack(
            relativePath: humanEsEntry.corePack.path,
            to: humanEsURL,
            expectedBytes: humanEsEntry.corePack.bytes,
            expectedSha256: humanEsEntry.corePack.sha256,
            onProgress: { _ in }
        )
        let humanEsData = try Data(contentsOf: humanEsURL, options: .mappedIfSafe)
        let humanEsReader = try VpackReader.parse(humanEsData)
        XCTAssertFalse(humanEsReader.isStudioPack)
        let studioEsData = try XCTUnwrap(liveStudioEsData)
        let studioEsReader = try XCTUnwrap(liveStudioEsReader)
        let bucketWord = try XCTUnwrap(
            liveStudioEsBucketMultiAccentWord,
            "Expected at least one non-core word in live studio-v1/es bucket with both es-419 & es-ES")

        let sharedWord = try XCTUnwrap(
            extractTermKeys(from: humanEsData, reader: humanEsReader, limit: 500).first { key in
                studioEsReader.lookup(key) != nil
            },
            "Expected at least one shared Spanish word across live v1/es & studio-v1/es core packs")

        let suiteName = "co.fallsoft.vipi.live-studio.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { UserDefaults.standard.removePersistentDomain(forName: suiteName) }

        let studioPacksDir = workDir.appendingPathComponent("StudioVoicePacks", isDirectory: true)
        let studioBucketsDir = workDir.appendingPathComponent("StudioVoiceBuckets", isDirectory: true)
        let studioStorage = NativePronunciationStorage(
            corePacksDirectory: studioPacksDir,
            bucketCacheDirectory: studioBucketsDir,
            allowStudio: true
        )
        let humanStorage = NativePronunciationStorage(
            corePacksDirectory: workDir.appendingPathComponent("PronunciationPacks", isDirectory: true),
            bucketCacheDirectory: workDir.appendingPathComponent("PronunciationBuckets", isDirectory: true),
            allowStudio: false
        )
        let studioStore = NativePronunciationStore(
            storage: studioStorage, cdnClient: client, defaults: defaults)
        let humanStore = NativePronunciationStore(
            storage: humanStorage, cdnClient: humanClient, defaults: defaults)
        humanStore.companionStudioStore = studioStore

        try humanStore.installCorePackData(humanEsData, language: "es")
        try studioStore.installCorePackData(studioEsData, language: "es")

        let credits = await humanStore.loadAttributionEntries()
        XCTAssertFalse(credits.isEmpty, "Live human v1/es must produce open-license attributions")
        XCTAssertFalse(
            credits.contains { $0.license == .studioVoice },
            "Live Open Licenses must strictly exclude license_id=7 (.studioVoice)")

        // 1. Live Human + Studio Core coexistence on shared Spanish word
        let sharedCaps = humanStore.cachedCapabilities(
            for: [(text: sharedWord, language: "es")], hasNeuralTts: true)
        XCTAssertTrue(sharedCaps.hasHumanPhrase)
        XCTAssertTrue(sharedCaps.hasStudioPhrase)
        let sharedDecisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: sharedCaps)
        XCTAssertTrue(sharedDecisions.contains { $0.mode == .humanPhraseNormal })
        XCTAssertTrue(sharedDecisions.contains { $0.mode == .studioVoiceNormal })
        XCTAssertTrue(sharedDecisions.contains { $0.mode == .studioVoiceSlow })

        // 2. Live Stage 2 CDN privacy bucket lookup & regional accent rotation (es-419 / es-ES)
        let liveBucketMatch = await studioStore.lookupTerm(
            rawText: bucketWord, language: "es", allowNetwork: true)
        XCTAssertNotNil(
            liveBucketMatch,
            "Live Stage 2 studio-v1/es lookup must resolve '\(bucketWord)' over HTTPS")
        let bucketCaps = humanStore.cachedCapabilities(
            for: [(text: bucketWord, language: "es")], hasNeuralTts: true)
        XCTAssertTrue(bucketCaps.hasStudioPhrase)
        let bucketDecisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: bucketCaps)
        let studioNormal = try XCTUnwrap(bucketDecisions.first { $0.mode == .studioVoiceNormal })
        let studioSlow = try XCTUnwrap(bucketDecisions.first { $0.mode == .studioVoiceSlow })
        let rotatedAccents = Set([studioNormal.accentLabel, studioSlow.accentLabel].compactMap { $0 })
        XCTAssertEqual(
            rotatedAccents, Set(["es-419", "es-ES"]),
            "Live Stage 2 Studio Voice cycle on '\(bucketWord)' must rotate es-419 and es-ES accents")

        // 3. Account deletion wipes Stage 2 StudioVoiceBuckets + Blooms while preserving public
        //    offline Core Packs; explicit deleteCorePack wipes StudioVoicePacks too, leaving Human intact.
        studioStore.resetForAccountDeletion()
        XCTAssertNil(
            studioStore.cachedLookupTerm(rawText: bucketWord, language: "es"),
            "resetForAccountDeletion must wipe Stage 2 StudioVoiceBuckets")
        XCTAssertNotNil(humanStore.cachedLookupTerm(rawText: sharedWord, language: "es"))
        await studioStore.deleteCorePack(for: "es")
        XCTAssertNil(
            studioStore.cachedLookupTerm(rawText: sharedWord, language: "es"),
            "deleteCorePack must wipe Stage 1 StudioVoicePacks")
        XCTAssertNotNil(humanStore.cachedLookupTerm(rawText: sharedWord, language: "es"))
        print(
            "VIPI_STUDIO_LIVE_COEXIST platform=ios sharedWord=\(sharedWord) bucketWord=\(bucketWord) "
                + "rotatedAccents=\(rotatedAccents.sorted()) humanCredits=\(credits.count) erasure=verified")
    }

    // MARK: - 4. Live & Isolated Studio Phrases (studio-phrases-v1/) Verification & Erasure

    func testStudioPhrasesLiveCdnHighBitsRoutingV1V2CyclingAndLifecycleErasure() async throws {
        // Verify disjoint default storage directories (`StudioPhrasePacks` / `StudioPhraseBuckets`).
        let defaultPhraseStorage = NativePronunciationStorage(allowStudio: true, isStudioPhrases: true)
        XCTAssertEqual(try defaultPhraseStorage.corePacksDirectory().lastPathComponent, "StudioPhrasePacks")
        XCTAssertEqual(try defaultPhraseStorage.bucketCacheDirectory().lastPathComponent, "StudioPhraseBuckets")
        XCTAssertEqual(
            StudioPhrasesStore.catalogURLString,
            "https://voices.mambovipi.app/studio-phrases-v1/catalog-v1.json")

        // Verify 2...6 word eligibility gate excludes single words & long sentences.
        XCTAssertFalse(StudioPhrasesStore.isEligiblePhrase("hello", language: "en"))
        XCTAssertTrue(StudioPhrasesStore.isEligiblePhrase("Have you seen it?", language: "en"))
        XCTAssertFalse(
            StudioPhrasesStore.isEligiblePhrase("Can you think of something much better today?", language: "en"))

        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-live-phrases-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.live-phrases.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: workDir)
        }

        let phrasesClient = PronunciationCdnClient.studioPhrases(requestTimeout: 60)
        let catalog = try await phrasesClient.fetchCatalog()
        XCTAssertTrue(catalog.isStudioCatalog)
        XCTAssertTrue(catalog.isStudioPhrasesCatalog)
        XCTAssertEqual(catalog.orderedLanguages.count, 65)

        // Three-way isolation: human v1 and studio-v1 word clients must reject studio-phrases-v1.
        let humanOnPhrases = PronunciationCdnClient(
            catalogPath: PronunciationCatalogParser.studioPhrasesCatalogPath,
            allowStudio: false
        )
        do {
            _ = try await humanOnPhrases.fetchCatalog()
            XCTFail("Human v1 client must refuse studio-phrases-v1 catalog")
        } catch {
            XCTAssertEqual(error as? PronunciationCdnError, .invalidPayload)
        }
        let wordsOnPhrases = PronunciationCdnClient(
            catalogPath: PronunciationCatalogParser.studioPhrasesCatalogPath,
            allowStudio: true,
            isStudioPhrases: false
        )
        do {
            _ = try await wordsOnPhrases.fetchCatalog()
            XCTFail("Studio Words client must refuse studio-phrases-v1 catalog")
        } catch {
            XCTAssertEqual(error as? PronunciationCdnError, .invalidPayload)
        }

        let enEntry = try XCTUnwrap(catalog.entry(for: "en"))
        XCTAssertEqual(enEntry.buckets.numBuckets, 64)
        let bloomSpec = try XCTUnwrap(enEntry.bloom)
        let bloomData = try await phrasesClient.fetchBloomFilter(
            language: "en",
            relativePath: bloomSpec.path,
            expectedBytes: bloomSpec.bytes,
            expectedSha256: bloomSpec.sha256
        )
        let bloom = try VpackBloomFilter.parse(bloomData)

        let samplePhrase = "Have you seen it?"
        let normalizedKey = PronunciationTextNormalizer.normalize(samplePhrase, language: "en")
        XCTAssertEqual(normalizedKey, "have you seen it")
        XCTAssertTrue(bloom.mightContain(language: "en", canonicalKey: normalizedKey))

        let bucketHex = VpackBucketKey.bucketHex(
            language: "en", canonicalKey: normalizedKey, bucketCount: enEntry.buckets.numBuckets)
        let bucketPath = try enEntry.buckets.resolveBucketPath(bucketHex: bucketHex)
        let bucketData = try await phrasesClient.fetchBucket(
            language: "en", bucketHex: bucketHex, relativePath: bucketPath)
        let bucketReader = try VpackReader.parseStudio(bucketData)
        XCTAssertTrue(bucketReader.isStudioPack)
        XCTAssertEqual(bucketReader.header.packKind, .bucket)
        XCTAssertThrowsError(try VpackReader.parse(bucketData))
        let liveTerm = try XCTUnwrap(bucketReader.lookup(normalizedKey))
        XCTAssertEqual(liveTerm.clips.count, 2)
        for clip in liveTerm.clips {
            XCTAssertEqual(bucketReader.speaker(for: clip).license, .studioVoice)
            let ogg = try bucketReader.readClipAudioVerified(for: clip)
            let pcm = try OggOpusDecoder.decode(ogg)
            assertNonSilentPCM("live_phrases:en:\(clip.sourceSlug)", samples: pcm.samples, sampleRate: pcm.sampleRate)
        }

        // Isolated store wiring, v1 -> v2 cycling before word-by-word/TTS, Open Licenses exclusion,
        // and lifecycle wipe of StudioPhrasePacks + StudioPhraseBuckets.
        let phrasePacksDir = workDir.appendingPathComponent("StudioPhrasePacks", isDirectory: true)
        let phraseBucketsDir = workDir.appendingPathComponent("StudioPhraseBuckets", isDirectory: true)
        let phraseStorage = NativePronunciationStorage(
            corePacksDirectory: phrasePacksDir,
            bucketCacheDirectory: phraseBucketsDir,
            allowStudio: true,
            isStudioPhrases: true
        )
        let phraseWrapper = StudioPhrasesStore(
            storage: phraseStorage, cdnClient: phrasesClient, defaults: defaults)
        let humanStorage = NativePronunciationStorage(
            corePacksDirectory: workDir.appendingPathComponent("PronunciationPacks", isDirectory: true),
            bucketCacheDirectory: workDir.appendingPathComponent("PronunciationBuckets", isDirectory: true),
            allowStudio: false
        )
        let humanStore = NativePronunciationStore(
            storage: humanStorage,
            cdnClient: PronunciationCdnClient(baseURL: URL(string: "http://127.0.0.1:1")!, allowLoopbackHTTP: true),
            defaults: defaults
        )
        humanStore.companionStudioPhrasesStore = phraseWrapper.store

        let fetchedMatch = await humanStore.lookupTerm(rawText: samplePhrase, language: "en", allowNetwork: true)
        let match = try XCTUnwrap(fetchedMatch)
        XCTAssertEqual(match.allClips.count, 2)

        let caps = humanStore.cachedCapabilities(for: [(text: samplePhrase, language: "en")], hasNeuralTts: true)
        XCTAssertTrue(caps.hasStudioPhrase)
        let decisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: caps)
        XCTAssertEqual(decisions[0].mode, .studioVoiceNormal)
        XCTAssertEqual(decisions[1].mode, .studioVoiceSlow)
        XCTAssertTrue(decisions[0].usesWholePhraseClip)
        XCTAssertTrue(decisions[1].usesWholePhraseClip)
        XCTAssertTrue(decisions[1].preferAlternateAccent)
        XCTAssertNotEqual(decisions[0].speakerLabel, decisions[1].speakerLabel)

        let render1 = try XCTUnwrap(
            try await HumanSpeechStitcher.renderSpan(
                text: samplePhrase,
                language: "en",
                decision: decisions[0],
                store: humanStore,
                allowNetwork: false,
                ttsWordBridge: { _, _ in nil }
            ))
        let render2 = try XCTUnwrap(
            try await HumanSpeechStitcher.renderSpan(
                text: samplePhrase,
                language: "en",
                decision: decisions[1],
                store: humanStore,
                allowNetwork: false,
                ttsWordBridge: { _, _ in nil }
            ))
        XCTAssertNotEqual(render1.anchorSpeakerName, render2.anchorSpeakerName)
        assertNonSilentPCM(
            "live_phrases:render:v1",
            samples: try XCTUnwrap(render1.rendered.pcm).samples,
            sampleRate: render1.rendered.sampleRate)
        assertNonSilentPCM(
            "live_phrases:render:v2",
            samples: try XCTUnwrap(render2.rendered.pcm).samples,
            sampleRate: render2.rendered.sampleRate)

        let phraseCredits = await phraseWrapper.store.loadAttributionEntries()
        XCTAssertTrue(phraseCredits.isEmpty, "Open Licenses must strictly exclude license_id = 7")

        XCTAssertTrue(FileManager.default.fileExists(atPath: phraseBucketsDir.path))
        phraseWrapper.clearForAccountSwitch()
        XCTAssertFalse(FileManager.default.fileExists(atPath: phrasePacksDir.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: phraseBucketsDir.path))
        XCTAssertNil(phraseWrapper.store.cachedLookupTerm(rawText: samplePhrase, language: "en"))

        _ = try phraseStorage.storeVerifiedBucket(bucketData, language: "en", bucketHex: bucketHex)
        XCTAssertTrue(FileManager.default.fileExists(atPath: phraseBucketsDir.path))
        phraseWrapper.resetForAccountDeletion()
        XCTAssertFalse(FileManager.default.fileExists(atPath: phrasePacksDir.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: phraseBucketsDir.path))
        print(
            "VIPI_STUDIO_PHRASES_LIVE platform=ios phrase=\(normalizedKey) bucket=\(bucketHex) "
                + "v1=\(render1.anchorSpeakerName ?? "") v2=\(render2.anchorSpeakerName ?? "") erasure=verified")
    }

    private func extractTermKeys(from data: Data, reader: VpackReader, limit: Int) -> [String] {
        let termBase = Int(reader.header.termOffset)
        let strBase = Int(reader.header.stringOffset)
        let count = min(Int(reader.header.termCount), limit)
        var keys: [String] = []
        keys.reserveCapacity(count)
        for i in 0..<count {
            let off = termBase + i * VpackReader.termRecordBytes
            let keyOff = Int(
                UInt32(data[off + 8])
                    | (UInt32(data[off + 9]) << 8)
                    | (UInt32(data[off + 10]) << 16)
                    | (UInt32(data[off + 11]) << 24))
            let keyLen = Int(UInt16(data[off + 12]) | (UInt16(data[off + 13]) << 8))
            let slice = data.subdata(in: (strBase + keyOff)..<(strBase + keyOff + keyLen))
            if let key = String(data: slice, encoding: .utf8) { keys.append(key) }
        }
        return keys
    }
}
