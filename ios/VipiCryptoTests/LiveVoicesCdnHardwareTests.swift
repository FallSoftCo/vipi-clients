import CryptoKit
import Foundation
import VipiCore
import XCTest
@testable import Vipi

/// Live production CDN (`https://voices.mambovipi.app`) real-hardware verification on physical
/// iOS arm64 device (100% muted — decodes real Ogg Opus clips in memory without speaker output).
///
/// Verifies:
/// 1. Live `v1/catalog-v1.json` parses via production `PronunciationCdnClient` (`schema_version=1`,
///    >= 65 languages, `pack_rev >= 2`, content-hashed URLs).
/// 2. Real SHA-256 + `VPACK` CRC32C + `VBF1` Bloom downloads for `es`, `tr`, `th`, `sw`.
/// 3. Wave 2A normalization & corpus hygiene: Turkish `'İzmir'` -> `'izmir'` & `'Irak'` -> `'ırak'`,
///    Thai zero ASCII-only junk terms across the entire live `th` pack.
/// 4. Real CoreAudio `OggOpusDecoder` hardware decode to non-silent 24 kHz mono PCM for all 4 packs.
final class LiveVoicesCdnHardwareTests: XCTestCase {
    private func extractAllCanonicalKeys(from vpackData: Data, reader: VpackReader) throws -> [String] {
        let termBase = Int(reader.header.termOffset)
        let strBase = Int(reader.header.stringOffset)
        var keys: [String] = []
        keys.reserveCapacity(reader.header.termCount)
        for i in 0..<reader.header.termCount {
            let recOff = termBase + i * VpackReader.termRecordBytes
            let keyOff = Int(
                UInt32(vpackData[recOff + 8])
                    | (UInt32(vpackData[recOff + 9]) << 8)
                    | (UInt32(vpackData[recOff + 10]) << 16)
                    | (UInt32(vpackData[recOff + 11]) << 24))
            let keyLen = Int(UInt16(vpackData[recOff + 12]) | (UInt16(vpackData[recOff + 13]) << 8))
            let slice = vpackData[(strBase + keyOff)..<(strBase + keyOff + keyLen)]
            let key = try XCTUnwrap(String(bytes: slice, encoding: .utf8), "Invalid UTF-8 key at \(i)")
            keys.append(key)
        }
        return keys
    }

    private func decodeAndAssertNonSilent(label: String, reader: VpackReader, term: VpackTerm) throws -> String {
        let clip = try XCTUnwrap(term.clips.first, "No clips for \(label)")
        let oggBytes = try reader.readClipAudioVerified(for: clip)
        let start = ProcessInfo.processInfo.systemUptime
        let pcm = try OggOpusDecoder.decode(oggBytes)
        let decodeMs = (ProcessInfo.processInfo.systemUptime - start) * 1000.0

        XCTAssertEqual(pcm.sampleRate, 24_000, accuracy: 0.001)
        XCTAssertGreaterThanOrEqual(pcm.samples.count, 480, "Decoded PCM too short for \(label)")
        XCTAssertLessThanOrEqual(pcm.samples.count, OggOpusDecoder.maxOutputSamples)

        var peak: Float = 0
        var sumSq = 0.0
        for sample in pcm.samples {
            XCTAssertTrue(sample.isFinite, "Non-finite PCM sample in \(label)")
            let a = abs(sample)
            if a > peak { peak = a }
            sumSq += Double(sample) * Double(sample)
        }
        let rms = sqrt(sumSq / Double(pcm.samples.count))
        XCTAssertGreaterThan(peak, 0.01, "Decoded PCM peak silent for \(label)")
        XCTAssertGreaterThan(rms, 0.002, "Decoded PCM RMS silent for \(label)")
        return String(
            format: "term=%@ key=%@ opusBytes=%d samples=%d rms=%.4f peak=%.4f decodeMs=%.2f",
            label, term.canonicalKey, oggBytes.count, pcm.samples.count, rms, peak, decodeMs)
    }

    func testLiveVoicesCdnPackRev2DownloadIntegrityWave2ALookupAndMutedOpusDecode() async throws {
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-live-voices-cdn-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        let client = PronunciationCdnClient(
            baseURL: PronunciationCdnClient.defaultBaseURL,
            allowLoopbackHTTP: false,
            requestTimeout: 60
        )
        let catalog = try await client.fetchCatalog()
        XCTAssertEqual(catalog.schemaVersion, 1)
        XCTAssertGreaterThanOrEqual(catalog.orderedLanguages.count, 65)
        print(
            "VIPI_LIVE_VOICES_CATALOG platform=ios schema=\(catalog.schemaVersion) "
                + "languages=\(catalog.orderedLanguages.count) base=\(catalog.cdnBaseUrl)")

        let coreHashRegex = try NSRegularExpression(
            pattern: "^v1/[a-z]{2,3}/[a-z]{2,3}-core-v1-[0-9a-f]{8}\\.vpack$")
        let bloomHashRegex = try NSRegularExpression(
            pattern: "^v1/[a-z]{2,3}/bloom-v1-[0-9a-f]{8}\\.bin$")

        for lang in ["es", "tr", "th", "sw"] {
            let entry = try XCTUnwrap(catalog.entry(for: lang), "Missing live catalog entry for \(lang)")
            XCTAssertGreaterThanOrEqual(entry.packRevision, 2, "Expected pack_rev >= 2 for \(lang)")
            XCTAssertNotNil(
                coreHashRegex.firstMatch(
                    in: entry.corePack.path,
                    range: NSRange(location: 0, length: entry.corePack.path.utf16.count)),
                "Expected content-hashed core pack path for \(lang): \(entry.corePack.path)")
            let bloomSpec = try XCTUnwrap(entry.bloom, "Missing Bloom spec for \(lang)")
            XCTAssertNotNil(
                bloomHashRegex.firstMatch(
                    in: bloomSpec.path,
                    range: NSRange(location: 0, length: bloomSpec.path.utf16.count)),
                "Expected content-hashed bloom path for \(lang): \(bloomSpec.path)")

            let packURL = workDir.appendingPathComponent("\(lang)-core-v1.vpack")
            try await client.downloadCorePack(
                relativePath: entry.corePack.path,
                to: packURL,
                expectedBytes: entry.corePack.bytes,
                expectedSha256: entry.corePack.sha256,
                onProgress: { _ in }
            )
            let mapped = try Data(contentsOf: packURL, options: .mappedIfSafe)
            let reader = try VpackReader.parse(mapped)
            XCTAssertEqual(reader.header.packKind, .core)
            XCTAssertEqual(reader.header.language, lang)
            XCTAssertEqual(reader.header.termCount, entry.corePack.terms)
            XCTAssertEqual(reader.header.clipCount, entry.corePack.clips)
            XCTAssertEqual(reader.header.speakerCount, entry.corePack.speakers)

            let bloomData = try await client.fetchBloomFilter(
                language: lang,
                relativePath: bloomSpec.path,
                expectedBytes: bloomSpec.bytes,
                expectedSha256: bloomSpec.sha256
            )
            let bloom = try VpackBloomFilter.parse(bloomData)
            XCTAssertGreaterThan(bloom.bitCount, 0)

            var receipts: [String] = []
            switch lang {
            case "es":
                let hola = try XCTUnwrap(reader.lookupWithFallback("¡Hola!"), "Missing 'hola' in live es pack")
                XCTAssertEqual(hola.canonicalKey, "hola")
                XCTAssertNotNil(reader.lookupWithFallback("agua"), "Missing 'agua' in live es pack")
                receipts.append(try decodeAndAssertNonSilent(label: "es:¡Hola!", reader: reader, term: hola))
            case "tr":
                let izmir = try XCTUnwrap(
                    reader.lookupWithFallback("İzmir"),
                    "Wave 2A Turkish dotted-I lookup 'İzmir' failed in live tr pack")
                XCTAssertEqual(izmir.canonicalKey, "izmir")
                let irak = try XCTUnwrap(
                    reader.lookupWithFallback("Irak"),
                    "Wave 2A Turkish dotless-I lookup 'Irak' failed in live tr pack")
                XCTAssertEqual(irak.canonicalKey, "ırak")
                receipts.append(try decodeAndAssertNonSilent(label: "tr:İzmir", reader: reader, term: izmir))
                receipts.append(try decodeAndAssertNonSilent(label: "tr:Irak", reader: reader, term: irak))
            case "th":
                let allKeys = try extractAllCanonicalKeys(from: mapped, reader: reader)
                XCTAssertEqual(allKeys.count, reader.header.termCount)
                let asciiJunk = allKeys.filter { key in key.unicodeScalars.allSatisfy { $0.isASCII } }
                XCTAssertEqual(
                    asciiJunk.count, 0,
                    "Expected zero ASCII-only junk terms in live th pack, found: \(asciiJunk.prefix(5))")
                let firstKey = try XCTUnwrap(allKeys.first)
                let firstThai = try XCTUnwrap(
                    reader.lookupWithFallback(firstKey), "Lookup failed for live Thai term \(firstKey)")
                receipts.append(
                    try decodeAndAssertNonSilent(label: "th:\(firstKey)", reader: reader, term: firstThai))
            case "sw":
                let jambo = try XCTUnwrap(reader.lookupWithFallback("Jambo!"), "Missing 'jambo' in live sw pack")
                XCTAssertEqual(jambo.canonicalKey, "jambo")
                XCTAssertNotNil(reader.lookupWithFallback("habari"), "Missing 'habari' in live sw pack")
                receipts.append(try decodeAndAssertNonSilent(label: "sw:Jambo!", reader: reader, term: jambo))
            default:
                break
            }

            print(
                "VIPI_LIVE_VOICES_CDN_RECEIPT platform=ios lang=\(lang) pack_rev=\(entry.packRevision) "
                    + "path=\(entry.corePack.path) sha256=\(entry.corePack.sha256.prefix(16)) "
                    + "terms=\(reader.header.termCount) bloomBytes=\(bloomData.count) "
                    + receipts.joined(separator: " | "))
        }
    }
}
