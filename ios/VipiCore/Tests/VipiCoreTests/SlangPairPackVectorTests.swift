import CryptoKit
import Foundation
import XCTest

@testable import VipiCore

final class SlangPairPackVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private struct PairVectorFile: Decodable {
        let schema: String
        let version: Int
        let packs: [String: PairPackVector]
        let directLookupCases: [DirectLookupCase]

        enum CodingKeys: String, CodingKey {
            case schema
            case version
            case packs
            case directLookupCases = "direct_lookup_cases"
        }
    }

    private struct PairPackVector: Decodable {
        let pair: String
        let langA: String
        let langB: String
        let base64: String
        let rawBytes: Int
        let rawSha256: String
        let payloadCRC32: String
        let abCount: Int
        let baCount: Int

        enum CodingKeys: String, CodingKey {
            case pair
            case langA = "lang_a"
            case langB = "lang_b"
            case base64
            case rawBytes = "raw_bytes"
            case rawSha256 = "raw_sha256"
            case payloadCRC32 = "payload_crc32"
            case abCount = "ab_count"
            case baCount = "ba_count"
        }
    }

    private struct DirectLookupCase: Decodable {
        let id: String
        let pair: String
        let sourceLang: String
        let targetLang: String
        let input: String
        let expected: String?
        let expectedCultural: Bool

        enum CodingKeys: String, CodingKey {
            case id
            case pair
            case sourceLang = "source_lang"
            case targetLang = "target_lang"
            case input
            case expected
            case expectedCultural = "expected_cultural"
        }
    }

    private struct Vsl1VectorFile: Decodable {
        let packs: [String: Vsl1PackVector]
    }

    private struct Vsl1PackVector: Decodable {
        let base64: String
    }

    private func loadPairVectors() throws -> PairVectorFile {
        let url = Self.repoRoot.appendingPathComponent("qa/protocol/slang-pair-vectors-v2.json")
        let data = try Data(contentsOf: url)
        return try JSONDecoder().decode(PairVectorFile.self, from: data)
    }

    private func loadVsl1Vectors() throws -> Vsl1VectorFile {
        let url = Self.repoRoot.appendingPathComponent("qa/protocol/slang-norm-vectors-v1.json")
        let data = try Data(contentsOf: url)
        return try JSONDecoder().decode(Vsl1VectorFile.self, from: data)
    }

    private static func hex32(_ value: UInt32) -> String {
        String(format: "0x%08x", value)
    }

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    func testGoldenVsl2BinaryPacksAndCorruptionRejection() throws {
        let file = try loadPairVectors()
        XCTAssertEqual(file.schema, "vipi-slang-pair-vectors-2")
        XCTAssertEqual(file.version, 2)
        XCTAssertEqual(Set(file.packs.keys), Set(["ja-ko", "hi-ta", "es-pt", "ar-tr"]))

        for (pairId, spec) in file.packs {
            let data = try XCTUnwrap(Data(base64Encoded: spec.base64))
            XCTAssertEqual(data.count, spec.rawBytes, "\(pairId): raw_bytes")
            XCTAssertEqual(Self.sha256Hex(data), spec.rawSha256, "\(pairId): raw_sha256")

            let reader = try Vsl2PairPackReader(data: data)
            XCTAssertEqual(reader.pairId, pairId)
            XCTAssertEqual(reader.langA, spec.langA)
            XCTAssertEqual(reader.langB, spec.langB)
            XCTAssertEqual(reader.abCount, spec.abCount)
            XCTAssertEqual(reader.baCount, spec.baCount)
            XCTAssertEqual(Self.hex32(reader.payloadCRC32), spec.payloadCRC32)

            for dir in [Vsl2PairPackReader.directionAB, Vsl2PairPackReader.directionBA] {
                for rec in try reader.iterDirection(dir) {
                    XCTAssertEqual(reader.lookupExact(direction: dir, key: rec.key), rec)
                }
            }

            if pairId == "ja-ko" || pairId == "hi-ta" {
                XCTAssertFalse(try reader.iterDirection(0).contains { $0.isFoldedAlias })
                XCTAssertFalse(try reader.iterDirection(1).contains { $0.isFoldedAlias })
            }

            // Corrupted payload -> CRC32 mismatch
            var badCrc = data
            badCrc[badCrc.count - 1] ^= 0xFF
            XCTAssertThrowsError(try Vsl2PairPackReader(data: badCrc)) { error in
                guard case Vsl2Error.crcMismatch = error else {
                    return XCTFail("Expected crcMismatch, got \(error)")
                }
            }

            // Bad magic
            var badMagic = data
            badMagic[3] = 0x31
            XCTAssertThrowsError(try Vsl2PairPackReader(data: badMagic)) { error in
                XCTAssertEqual(error as? Vsl2Error, .invalidMagic)
            }

            // Unsupported version
            var badVersion = data
            badVersion[4] = 9
            XCTAssertThrowsError(try Vsl2PairPackReader(data: badVersion)) { error in
                XCTAssertEqual(error as? Vsl2Error, .unsupportedVersion(9))
            }

            // Non-zero reserved byte
            var badReserved = data
            badReserved[60] = 1
            XCTAssertThrowsError(try Vsl2PairPackReader(data: badReserved)) { error in
                XCTAssertEqual(error as? Vsl2Error, .nonZeroReservedHeader)
            }

            // Non-canonical swapped language pair (langA >= langB)
            var swapped = data
            for i in 0..<8 {
                let tmp = swapped[8 + i]
                swapped[8 + i] = swapped[16 + i]
                swapped[16 + i] = tmp
            }
            XCTAssertThrowsError(try Vsl2PairPackReader(data: swapped)) { error in
                guard case Vsl2Error.invalidLanguagePair = error else {
                    return XCTFail("Expected invalidLanguagePair, got \(error)")
                }
            }

            // Reserved pack-level header flag bit (bit 1) must fail
            var badPackFlags = data
            badPackFlags[6] = 0x03
            XCTAssertThrowsError(try Vsl2PairPackReader(data: badPackFlags)) { error in
                XCTAssertEqual(error as? Vsl2Error, .nonZeroReservedPackFlags(0x0003))
            }

            // Interior-NUL garbage in langA must fail
            var badInteriorNul = data
            badInteriorNul[12] = 0x78
            XCTAssertThrowsError(try Vsl2PairPackReader(data: badInteriorNul)) { error in
                guard case Vsl2Error.invalidLanguagePair = error else {
                    return XCTFail("Expected invalidLanguagePair, got \(error)")
                }
            }

            // Overlapping ab/ba byte ranges must fail (point ba_off to ab_off)
            var overlapping = data
            for i in 0..<4 {
                overlapping[32 + i] = overlapping[24 + i]
            }
            XCTAssertThrowsError(try Vsl2PairPackReader(data: overlapping)) { error in
                XCTAssertEqual(error as? Vsl2Error, .overlappingTables)
            }

            // Non-zero reserved bytes in a single record must throw `.nonZeroReservedRecord(0)`
            var badRecReserved = data
            badRecReserved[Vsl2PairPackReader.headerSize + 30] = 1
            let patchedResCRC = badRecReserved.withUnsafeBytes {
                Vsl2PairPackReader.computeCRC32($0, offset: Vsl2PairPackReader.headerSize)
            }
            badRecReserved[48] = UInt8(patchedResCRC & 0xFF)
            badRecReserved[49] = UInt8((patchedResCRC >> 8) & 0xFF)
            badRecReserved[50] = UInt8((patchedResCRC >> 16) & 0xFF)
            badRecReserved[51] = UInt8((patchedResCRC >> 24) & 0xFF)
            let badRecReader = try Vsl2PairPackReader(data: badRecReserved)
            XCTAssertThrowsError(try badRecReader.iterDirection(Vsl2PairPackReader.directionAB)) { error in
                XCTAssertEqual(error as? Vsl2Error, .nonZeroReservedRecord(0))
            }

            // Invalid UTF-8 in a record string must throw `.invalidUTF8`
            var badUtf8 = data
            let poolOff =
                Int(data[40]) | (Int(data[41]) << 8) | (Int(data[42]) << 16) | (Int(data[43]) << 24)
            let firstKeyOff =
                Int(data[Vsl2PairPackReader.headerSize + 8])
                | (Int(data[Vsl2PairPackReader.headerSize + 9]) << 8)
                | (Int(data[Vsl2PairPackReader.headerSize + 10]) << 16)
                | (Int(data[Vsl2PairPackReader.headerSize + 11]) << 24)
            badUtf8[poolOff + firstKeyOff] = 0xFF
            let patchedUtf8CRC = badUtf8.withUnsafeBytes {
                Vsl2PairPackReader.computeCRC32($0, offset: Vsl2PairPackReader.headerSize)
            }
            badUtf8[48] = UInt8(patchedUtf8CRC & 0xFF)
            badUtf8[49] = UInt8((patchedUtf8CRC >> 8) & 0xFF)
            badUtf8[50] = UInt8((patchedUtf8CRC >> 16) & 0xFF)
            badUtf8[51] = UInt8((patchedUtf8CRC >> 24) & 0xFF)
            let badUtf8Reader = try Vsl2PairPackReader(data: badUtf8)
            XCTAssertThrowsError(try badUtf8Reader.iterDirection(Vsl2PairPackReader.directionAB)) { error in
                XCTAssertEqual(error as? Vsl2Error, .invalidUTF8)
            }

            // Truncated header
            XCTAssertThrowsError(try Vsl2PairPackReader(data: data.prefix(32))) { error in
                XCTAssertEqual(error as? Vsl2Error, .tooShort(32))
            }
        }
    }

    func testDirectLookupCasesAndVsl1Fallback() throws {
        let file = try loadPairVectors()
        var readers: [String: Vsl2PairPackReader] = [:]
        for (pairId, spec) in file.packs {
            let data = try XCTUnwrap(Data(base64Encoded: spec.base64))
            readers[pairId] = try Vsl2PairPackReader(data: data)
        }
        let pairProvider: (String, String) -> Vsl2PairPackReader? = { a, b in readers["\(a)-\(b)"] }

        XCTAssertGreaterThanOrEqual(file.directLookupCases.count, 19)
        for tc in file.directLookupCases {
            let actual = SlangTranslationAugmenter.augment(
                sourceLang: tc.sourceLang,
                targetLang: tc.targetLang,
                text: tc.input,
                pairPackProvider: pairProvider,
                packProvider: { _ in nil }
            )
            if let expected = tc.expected {
                guard case let .directBypass(translated, _) = actual else {
                    return XCTFail("\(tc.id): expected directBypass, got \(actual)")
                }
                XCTAssertEqual(translated, expected, tc.id)
                let pairKey = try XCTUnwrap(SlangPairCatalogParser.canonicalPairId(tc.sourceLang, tc.targetLang))
                let hit = try XCTUnwrap(
                    readers[pairKey]?.lookupDirect(
                        text: tc.input, sourceLang: tc.sourceLang, targetLang: tc.targetLang))
                XCTAssertEqual(hit.record.isCulturalIdiom, tc.expectedCultural, tc.id)
            } else {
                XCTAssertEqual(actual, .passthrough, tc.id)
            }
        }

        // Verify genuine VSL2 -> VSL1 two-hop and Sec 2 fallback when VSL2 is absent or misses
        let v1File = try loadVsl1Vectors()
        let esV1 = try Vsl1PackReader(
            data: try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(v1File.packs["es"]?.base64)))
        )
        let frV1 = try Vsl1PackReader(
            data: try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(v1File.packs["fr"]?.base64)))
        )
        let v1Provider: (String) -> Vsl1PackReader? = { ["es": esV1, "fr": frV1][$0] }

        // es -> fr is NOT installed in VSL2 `readers`, so augmenter falls back to VSL1 two-hop
        let fallbackTwoHop = SlangTranslationAugmenter.augment(
            sourceLang: "es",
            targetLang: "fr",
            text: "no mames",
            pairPackProvider: pairProvider,
            packProvider: v1Provider
        )
        XCTAssertEqual(fallbackTwoHop, .directBypass("pas question", gloss: "disbelief"))

        // es -> pt IS installed in VSL2 `readers`, and VSL2 miss falls back to VSL1 Sec 2 rewrite
        let fallbackSec2 = SlangTranslationAugmenter.augment(
            sourceLang: "es",
            targetLang: "pt",
            text: "ntp, nos vemos",
            pairPackProvider: pairProvider,
            packProvider: v1Provider
        )
        XCTAssertEqual(fallbackSec2, .canonicalizedForNMT("no te preocupes, nos vemos"))

        // Verify LRU mmap lookup provider with temp directory
        let tmpDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-vsl2-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tmpDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tmpDir) }

        let jaKoData = try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(file.packs["ja-ko"]?.base64)))
        try jaKoData.write(to: tmpDir.appendingPathComponent("ja-ko.vsl2"))
        let provider = SlangPairPackLookupProvider(storageRoot: tmpDir, maxCachedPacks: 2)
        let loaded = try XCTUnwrap(provider.reader(for: "ko-KR", and: "ja-JP"))
        XCTAssertEqual(loaded.pairId, "ja-ko")
        XCTAssertNil(provider.reader(for: "de", and: "nl"))
    }

    func testPairCatalogParserValidation() throws {
        let shaA = String(repeating: "a", count: 64)
        let shaB = String(repeating: "b", count: 64)
        let json = """
            {
              "schema": "vipi-slang-pair-cdn-catalog-2",
              "version": 2,
              "generated_at": "2026-12-29T00:00:00Z",
              "pair_count": 1,
              "direction_count": 2,
              "total_gzip_bytes": 280000,
              "total_raw_bytes": 680000,
              "pairs": [
                {
                  "pair": "hi-ta",
                  "lang_a": "hi",
                  "lang_b": "ta",
                  "lang_a_name": "Hindi",
                  "lang_b_name": "Tamil",
                  "tier": 1,
                  "remote_path": "pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
                  "raw_bytes": 680000,
                  "raw_sha256": "\(shaA)",
                  "gzip_bytes": 280000,
                  "gzip_sha256": "\(shaB)",
                  "ab_count": 5250,
                  "ba_count": 5260,
                  "cultural_ab_count": 210,
                  "cultural_ba_count": 215,
                  "refined_ab_count": 620,
                  "refined_ba_count": 635,
                  "payload_crc32": "0x12345678"
                }
              ]
            }
            """
        let catalog = try XCTUnwrap(SlangPairCatalogParser.parseOrNil(Data(json.utf8)))
        XCTAssertEqual(catalog.pairCount, 1)
        XCTAssertEqual(catalog.pack(for: "ta-IN", and: "hi-IN")?.pair, "hi-ta")

        let badOrder = json.replacingOccurrences(of: "\"pair\": \"hi-ta\"", with: "\"pair\": \"ta-hi\"")
            .replacingOccurrences(of: "\"lang_a\": \"hi\"", with: "\"lang_a\": \"ta\"")
            .replacingOccurrences(of: "\"lang_b\": \"ta\"", with: "\"lang_b\": \"hi\"")
        XCTAssertNil(SlangPairCatalogParser.parseOrNil(Data(badOrder.utf8)))

        let badPath = json.replacingOccurrences(
            of: "pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
            with: "pairs/hi-ta/../evil.vsl2.gz"
        )
        XCTAssertNil(SlangPairCatalogParser.parseOrNil(Data(badPath.utf8)))

        let badDigest = json.replacingOccurrences(
            of: "pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
            with: "pairs/hi-ta/pair-hi-ta-v2-ABCD1234.vsl2.gz"
        )
        XCTAssertNil(SlangPairCatalogParser.parseOrNil(Data(badDigest.utf8)))

        let badExtraSlash = json.replacingOccurrences(
            of: "pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
            with: "pairs/hi-ta/pair-hi-ta-v2-abcd/ef01.vsl2.gz"
        )
        XCTAssertNil(SlangPairCatalogParser.parseOrNil(Data(badExtraSlash.utf8)))

        let badUpperSha = json.replacingOccurrences(of: shaA, with: shaA.uppercased())
        XCTAssertNil(SlangPairCatalogParser.parseOrNil(Data(badUpperSha.utf8)))

        let badDirectionCount = json.replacingOccurrences(
            of: "\"direction_count\": 2",
            with: "\"direction_count\": 3"
        )
        XCTAssertNil(SlangPairCatalogParser.parseOrNil(Data(badDirectionCount.utf8)))
    }

    func testRealRepoPairsCatalogV2ContainsAll300Tier1ThroughTier3Pairs() throws {
        let url = Self.repoRoot.appendingPathComponent("data/slang/pairs-catalog-v2.json")
        let data = try Data(contentsOf: url)
        let catalog = try XCTUnwrap(SlangPairCatalogParser.parseOrNil(data))
        XCTAssertGreaterThanOrEqual(catalog.pairCount, 300)
        XCTAssertEqual(catalog.directionCount, catalog.pairCount * 2)

        let probes = [
            ("ja", "ko"), ("hi", "ta"), ("ml", "ta"), ("es", "pt"),
            ("ar", "tr"), ("id", "ms"), ("de", "nl"), ("ru", "uk"),
            ("bn", "ta"), ("id", "tl"), ("es", "nl"), ("de", "el"),
            ("ar", "he"), ("fa", "tr"), ("cs", "sk"), ("et", "fi"),
            ("ar", "sw"), ("ar", "ml"), ("cy", "ga"), ("fr", "ht"),
            ("ka", "ru"), ("ug", "zh"), ("el", "tr"), ("af", "nl"),
            ("be", "uk"), ("is", "nb"), ("sw", "zh")
        ]
        for (a, b) in probes {
            let fwd = try XCTUnwrap(catalog.pack(for: a, and: b), "Missing \(a)-\(b)")
            let rev = try XCTUnwrap(catalog.pack(for: b, and: a), "Missing reverse \(b)-\(a)")
            XCTAssertEqual(fwd, rev)
            XCTAssertGreaterThanOrEqual(fwd.abCount, 5000)
            XCTAssertGreaterThanOrEqual(fwd.baCount, 5000)
            XCTAssertGreaterThanOrEqual(fwd.culturalAbCount, 150)
            XCTAssertGreaterThanOrEqual(fwd.culturalBaCount, 150)
        }
    }
}
