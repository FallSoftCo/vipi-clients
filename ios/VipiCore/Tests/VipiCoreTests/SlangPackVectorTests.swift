import CryptoKit
import Foundation
import XCTest
import zlib

@testable import VipiCore

final class SlangPackVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private struct VectorFile: Decodable {
        let schema: String
        let version: Int
        let fnv1a64Vectors: [FNVVector]
        let normalizationVectors: [NormVector]
        let packs: [String: PackVector]
        let pipelineCases: [PipelineCase]

        enum CodingKeys: String, CodingKey {
            case schema
            case version
            case fnv1a64Vectors = "fnv1a_64_vectors"
            case normalizationVectors = "normalization_vectors"
            case packs
            case pipelineCases = "pipeline_cases"
        }
    }

    private struct FNVVector: Decodable {
        let input: String
        let fnv1a64Hex: String

        enum CodingKeys: String, CodingKey {
            case input
            case fnv1a64Hex = "fnv1a_64_hex"
        }
    }

    private struct NormVector: Decodable {
        let id: String
        let lang: String
        let input: String
        let leadingWs: String
        let trailingWs: String
        let leadingLaughter: String
        let leadingPunct: String
        let coreRaw: String
        let coreNorm: String
        let coreAccentFolded: String
        let elongationCandidates: [String]
        let trailingPunct: String
        let trailingEmoji: String
        let polarity: String
        let wasCapitalized: Bool
        let fnv1a64CoreHex: String
        let sampleReattached: String?

        enum CodingKeys: String, CodingKey {
            case id
            case lang
            case input
            case leadingWs = "leading_ws"
            case trailingWs = "trailing_ws"
            case leadingLaughter = "leading_laughter"
            case leadingPunct = "leading_punct"
            case coreRaw = "core_raw"
            case coreNorm = "core_norm"
            case coreAccentFolded = "core_accent_folded"
            case elongationCandidates = "elongation_candidates"
            case trailingPunct = "trailing_punct"
            case trailingEmoji = "trailing_emoji"
            case polarity
            case wasCapitalized = "was_capitalized"
            case fnv1a64CoreHex = "fnv1a_64_core_hex"
            case sampleReattached = "sample_reattached"
        }
    }

    private struct PackVector: Decodable {
        let lang: String
        let base64: String
        let rawBytes: Int
        let rawSha256: String
        let payloadCRC32: String
        let sec1Count: Int
        let sec2Count: Int
        let sec3Count: Int

        enum CodingKeys: String, CodingKey {
            case lang
            case base64
            case rawBytes = "raw_bytes"
            case rawSha256 = "raw_sha256"
            case payloadCRC32 = "payload_crc32"
            case sec1Count = "sec1_count"
            case sec2Count = "sec2_count"
            case sec3Count = "sec3_count"
        }
    }

    private struct PipelineCase: Decodable {
        let id: String
        let kind: String
        let sourceLang: String
        let targetLang: String
        let input: String
        let expected: String?

        enum CodingKeys: String, CodingKey {
            case id
            case kind
            case sourceLang = "source_lang"
            case targetLang = "target_lang"
            case input
            case expected
        }
    }

    private func loadVectors() throws -> VectorFile {
        let url = Self.repoRoot.appendingPathComponent("qa/protocol/slang-norm-vectors-v1.json")
        let data = try Data(contentsOf: url)
        return try JSONDecoder().decode(VectorFile.self, from: data)
    }

    private static func hex64(_ value: UInt64) -> String {
        String(format: "0x%016llx", value)
    }

    private static func hex32(_ value: UInt32) -> String {
        String(format: "0x%08x", value)
    }

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    func testFNV1a64Vectors() throws {
        let file = try loadVectors()
        XCTAssertEqual(file.schema, "vipi-slang-norm-vectors-1")
        XCTAssertEqual(file.version, 1)
        XCTAssertGreaterThanOrEqual(file.fnv1a64Vectors.count, 7)

        for vec in file.fnv1a64Vectors {
            let actual = Self.hex64(SlangNormalizer.fnv1a64(vec.input))
            XCTAssertEqual(actual, vec.fnv1a64Hex, "FNV-1a mismatch for \(vec.input.debugDescription)")
        }
    }

    func testNormalizationVectors() throws {
        let file = try loadVectors()
        XCTAssertGreaterThanOrEqual(file.normalizationVectors.count, 40)

        for vec in file.normalizationVectors {
            let env = SlangNormalizer.normalizeForLookup(vec.input, lang: vec.lang)
            XCTAssertEqual(env.leadingWs, vec.leadingWs, "\(vec.id): leading_ws")
            XCTAssertEqual(env.trailingWs, vec.trailingWs, "\(vec.id): trailing_ws")
            XCTAssertEqual(env.leadingLaughter, vec.leadingLaughter, "\(vec.id): leading_laughter")
            XCTAssertEqual(env.leadingPunct, vec.leadingPunct, "\(vec.id): leading_punct")
            XCTAssertEqual(env.coreRaw, vec.coreRaw, "\(vec.id): core_raw")
            XCTAssertEqual(env.coreNorm, vec.coreNorm, "\(vec.id): core_norm")
            XCTAssertEqual(
                SlangNormalizer.foldAccents(env.coreNorm),
                vec.coreAccentFolded,
                "\(vec.id): core_accent_folded"
            )
            XCTAssertEqual(
                SlangNormalizer.elongationCandidates(env.coreNorm),
                vec.elongationCandidates,
                "\(vec.id): elongation_candidates"
            )
            XCTAssertEqual(env.trailingPunct, vec.trailingPunct, "\(vec.id): trailing_punct")
            XCTAssertEqual(env.trailingEmoji, vec.trailingEmoji, "\(vec.id): trailing_emoji")
            XCTAssertEqual(env.polarity, vec.polarity, "\(vec.id): polarity")
            XCTAssertEqual(env.wasCapitalized, vec.wasCapitalized, "\(vec.id): was_capitalized")
            XCTAssertEqual(
                Self.hex64(SlangNormalizer.fnv1a64(env.coreNorm)),
                vec.fnv1a64CoreHex,
                "\(vec.id): fnv1a_64_core_hex"
            )
            if let expectedReattached = vec.sampleReattached {
                let reattached = SlangNormalizer.reattachEnvelope(
                    env, replacement: "what's up", targetLang: "en"
                )
                XCTAssertEqual(reattached, expectedReattached, "\(vec.id): sample_reattached")
            }
        }
    }

    func testGoldenBinaryPacksAndCorruptionRejection() throws {
        let file = try loadVectors()
        let esSpec = try XCTUnwrap(file.packs["es"])
        let frSpec = try XCTUnwrap(file.packs["fr"])

        for spec in [esSpec, frSpec] {
            let data = try XCTUnwrap(Data(base64Encoded: spec.base64))
            XCTAssertEqual(data.count, spec.rawBytes, "\(spec.lang): raw_bytes")
            XCTAssertEqual(Self.sha256Hex(data), spec.rawSha256, "\(spec.lang): raw_sha256")
            let reader = try Vsl1PackReader(data: data)
            XCTAssertEqual(reader.lang, spec.lang)
            XCTAssertEqual(Self.hex32(reader.payloadCRC32), spec.payloadCRC32, "\(spec.lang): payload_crc32")
            XCTAssertEqual(reader.sec1Count, spec.sec1Count, "\(spec.lang): sec1_count")
            XCTAssertEqual(reader.sec2Count, spec.sec2Count, "\(spec.lang): sec2_count")
            XCTAssertEqual(reader.sec3Count, spec.sec3Count, "\(spec.lang): sec3_count")

            // Corrupted payload byte must fail CRC32 check.
            var corrupted = data
            corrupted[data.count - 1] ^= 0x01
            XCTAssertThrowsError(try Vsl1PackReader(data: corrupted)) { error in
                guard case Vsl1Error.crcMismatch = error else {
                    return XCTFail("Expected crcMismatch, got \(error)")
                }
            }

            // Corrupted magic must fail.
            var badMagic = data
            badMagic[0] = 0x58
            XCTAssertThrowsError(try Vsl1PackReader(data: badMagic)) { error in
                XCTAssertEqual(error as? Vsl1Error, .invalidMagic)
            }

            // Unsupported version must fail.
            var badVersion = data
            badVersion[4] = 2
            XCTAssertThrowsError(try Vsl1PackReader(data: badVersion)) { error in
                XCTAssertEqual(error as? Vsl1Error, .unsupportedVersion(2))
            }

            // Non-zero reserved header byte must fail.
            var badReserved = data
            badReserved[63] = 1
            XCTAssertThrowsError(try Vsl1PackReader(data: badReserved)) { error in
                XCTAssertEqual(error as? Vsl1Error, .nonZeroReservedHeader)
            }

            // Truncated header must fail.
            XCTAssertThrowsError(try Vsl1PackReader(data: data.prefix(32))) { error in
                XCTAssertEqual(error as? Vsl1Error, .tooShort(32))
            }
        }
    }

    func testPipelineCases() throws {
        let file = try loadVectors()
        XCTAssertEqual(file.pipelineCases.count, 23)

        var readers: [String: Vsl1PackReader] = [:]
        for (lang, spec) in file.packs {
            let data = try XCTUnwrap(Data(base64Encoded: spec.base64))
            readers[lang] = try Vsl1PackReader(data: data)
        }
        let provider: (String) -> Vsl1PackReader? = { readers[$0] }

        for tc in file.pipelineCases {
            switch tc.kind {
            case "sec1_direct", "two_hop_sec1_sec3", "sec3_direct":
                let result = SlangTranslationAugmenter.augment(
                    sourceLang: tc.sourceLang,
                    targetLang: tc.targetLang,
                    text: tc.input,
                    packProvider: provider
                )
                if let expected = tc.expected {
                    guard case .directBypass(let translated, _) = result else {
                        return XCTFail("\(tc.id): expected directBypass(\(expected)), got \(result)")
                    }
                    XCTAssertEqual(translated, expected, "\(tc.id)")
                } else {
                    XCTAssertEqual(result, .passthrough, "\(tc.id)")
                }
            case "sec2_rewrite":
                let pack = try XCTUnwrap(readers[tc.sourceLang])
                let (rewritten, matched) = pack.applyShorthandRewrites(text: tc.input, lang: tc.sourceLang)
                if let expected = tc.expected {
                    XCTAssertFalse(matched.isEmpty, "\(tc.id): expected match")
                    XCTAssertEqual(rewritten, expected, "\(tc.id)")
                } else {
                    XCTAssertTrue(matched.isEmpty, "\(tc.id): expected no match")
                    XCTAssertEqual(rewritten, tc.input, "\(tc.id)")
                }
            default:
                XCTFail("Unknown pipeline case kind: \(tc.kind)")
            }
        }
    }

    func testCanonicalLanguageAndCatalogAndLookupProvider() throws {
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("no"), "nb")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("nn-NO"), "nb")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("fil-PH"), "tl")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("zh-Hans"), "zh")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("cmn-Hans"), "zh")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("pt_BR"), "pt")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("iw"), "he")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("in-ID"), "id")
        XCTAssertEqual(SlangTranslationAugmenter.canonicalLanguage("es-MX"), "es")

        // Real bundled catalog must parse cleanly and match pinned pack count.
        let catalogURL = Self.repoRoot.appendingPathComponent("data/slang/slang-catalog-v1.json")
        let catalog = try XCTUnwrap(SlangCatalogParser.parseOrNil(try Data(contentsOf: catalogURL)))
        XCTAssertEqual(catalog.schema, "vipi-slang-cdn-catalog-1")
        XCTAssertEqual(catalog.packCount, catalog.packs.count)
        XCTAssertEqual(catalog.packs.count, 65)
        XCTAssertEqual(catalog.pack(for: "es")?.lang, "es")
        XCTAssertEqual(catalog.pack(for: "nb")?.lang, "nb")

        // Empty catalog must parse cleanly via inline JSON.
        let emptyJSON = """
            {"schema":"vipi-slang-cdn-catalog-1","pack_count":0,"total_gzip_bytes":0,"total_raw_bytes":0,"packs":[]}
            """
        let emptyCatalog = try XCTUnwrap(SlangCatalogParser.parseOrNil(Data(emptyJSON.utf8)))
        XCTAssertEqual(emptyCatalog.packCount, 0)
        XCTAssertTrue(emptyCatalog.packs.isEmpty)
        XCTAssertNil(emptyCatalog.pack(for: "es"))

        // Mismatched pack_count must be rejected.
        let mismatchJSON = """
            {"schema":"vipi-slang-cdn-catalog-1","pack_count":1,"total_gzip_bytes":0,"total_raw_bytes":0,"packs":[]}
            """
        XCTAssertNil(SlangCatalogParser.parseOrNil(Data(mismatchJSON.utf8)))

        // Reject traversal paths and malformed SHA-256.
        let badJSON = """
            {"schema":"vipi-slang-cdn-catalog-1","pack_count":1,"total_gzip_bytes":10,"total_raw_bytes":20,
            "packs":[{"lang":"es","remote_path":"slang-v1/../bad.vsl1.gz","raw_bytes":20,
            "raw_sha256":"\(String(repeating: "a", count: 64))","gzip_bytes":10,
            "gzip_sha256":"\(String(repeating: "b", count: 64))"}]}
            """
        XCTAssertNil(SlangCatalogParser.parseOrNil(Data(badJSON.utf8)))

        // Exercise mmap-backed SlangPackLookupProvider with LRU eviction and invalidation.
        let file = try loadVectors()
        let tmpDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-slang-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tmpDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tmpDir) }

        let esData = try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(file.packs["es"]).base64))
        let frData = try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(file.packs["fr"]).base64))
        try esData.write(to: tmpDir.appendingPathComponent("es.vsl1"))
        try frData.write(to: tmpDir.appendingPathComponent("fr.vsl1"))

        let provider = SlangPackLookupProvider(storageRoot: tmpDir, maxCachedPacks: 1)
        XCTAssertEqual(provider.reader(for: "es-MX")?.lang, "es")
        XCTAssertEqual(provider.reader(for: "fr-FR")?.lang, "fr")
        XCTAssertNil(provider.reader(for: "de"))
        provider.invalidate("de")
        provider.clearCache()
        XCTAssertEqual(provider.reader(for: "es")?.sec1Count, file.packs["es"]?.sec1Count)
    }

    func testURLAndEmailBoundaryGuardsAndWhitespaceShortCircuit() throws {
        let file = try loadVectors()
        let esData = try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(file.packs["es"]).base64))
        let frData = try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(file.packs["fr"]).base64))
        let esReader = try Vsl1PackReader(data: esData)
        let frReader = try Vsl1PackReader(data: frData)

        let ntpHost = esReader.applyShorthandRewrites(text: "Revisa pool.ntp.org por favor", lang: "es")
        XCTAssertTrue(ntpHost.matched.isEmpty)
        XCTAssertEqual(ntpHost.rewritten, "Revisa pool.ntp.org por favor")

        let mdrHost = frReader.applyShorthandRewrites(text: "Regarde www.mdr.de merci", lang: "fr")
        XCTAssertTrue(mdrHost.matched.isEmpty)
        XCTAssertEqual(mdrHost.rewritten, "Regarde www.mdr.de merci")

        let tktEmail = frReader.applyShorthandRewrites(text: "Écris à info@tkt.fr merci", lang: "fr")
        XCTAssertTrue(tktEmail.matched.isEmpty)
        XCTAssertEqual(tktEmail.rewritten, "Écris à info@tkt.fr merci")

        let sentenceEnd = frReader.applyShorthandRewrites(text: "tkt. j'arrive", lang: "fr")
        XCTAssertFalse(sentenceEnd.matched.isEmpty)
        XCTAssertEqual(sentenceEnd.rewritten, "ne t'inquiète pas. j'arrive")

        var providerCalled = false
        let ws = SlangTranslationAugmenter.augment(sourceLang: "es", targetLang: "en", text: "   \n\t  ") { _ in
            providerCalled = true
            return esReader
        }
        XCTAssertEqual(ws, .passthrough)
        XCTAssertFalse(providerCalled)
    }

    func testTurkishLocaleUpperFirstAndReattachment() {
        XCTAssertEqual(SlangNormalizer.localeUpperFirst("iyi günler", lang: "tr"), "İyi günler")
        XCTAssertEqual(SlangNormalizer.localeUpperFirst("ışık", lang: "tr"), "Işık")
        XCTAssertEqual(SlangNormalizer.localeUpperFirst("¿qué onda?", lang: "es"), "¿Qué onda?")
        let same = SlangTranslationAugmenter.augment(
            sourceLang: "es", targetLang: "es-MX", text: "no mames", packProvider: { _ in nil })
        XCTAssertEqual(same, .passthrough)
    }

    func testSlashAlternativesNeverLeakOnEnglishToLocalOrTwoHop() throws {
        struct RecordSpec {
            let key: String
            let primary: String
            let canon: String
            let gloss: String
        }

        func appendU16LE(_ v: UInt16, to buf: inout Data) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { buf.append(contentsOf: $0) }
        }
        func appendU32LE(_ v: UInt32, to buf: inout Data) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { buf.append(contentsOf: $0) }
        }
        func appendU64LE(_ v: UInt64, to buf: inout Data) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { buf.append(contentsOf: $0) }
        }
        func makeVsl1Pack(lang: String, sec1: [RecordSpec], sec3: [RecordSpec]) throws -> Vsl1PackReader {
            var pool = Data()
            func intern(_ s: String) -> (UInt32, UInt16) {
                let bytes = Data(s.utf8)
                let off = UInt32(pool.count)
                pool.append(bytes)
                return (off, UInt16(bytes.count))
            }
            func encodeSection(_ items: [RecordSpec]) -> Data {
                let sorted =
                    items
                    .map { (hash: SlangNormalizer.fnv1a64($0.key), spec: $0) }
                    .sorted { $0.hash < $1.hash }
                var out = Data()
                for entry in sorted {
                    let (kOff, kLen) = intern(entry.spec.key)
                    let (pOff, pLen) = intern(entry.spec.primary)
                    let (cOff, cLen) = intern(entry.spec.canon)
                    let (gOff, gLen) = intern(entry.spec.gloss)
                    appendU64LE(entry.hash, to: &out)
                    appendU32LE(kOff, to: &out)
                    appendU16LE(kLen, to: &out)
                    appendU16LE(0, to: &out)
                    appendU32LE(pOff, to: &out)
                    appendU16LE(pLen, to: &out)
                    appendU16LE(cLen, to: &out)
                    appendU32LE(cOff, to: &out)
                    appendU32LE(gOff, to: &out)
                    appendU16LE(gLen, to: &out)
                    appendU16LE(0, to: &out)
                }
                return out
            }
            let s1Data = encodeSection(sec1)
            let s3Data = encodeSection(sec3)
            let s1Off = UInt32(Vsl1PackReader.headerSize)
            let s2Off = s1Off + UInt32(s1Data.count)
            let s3Off = s2Off
            let poolOff = s3Off + UInt32(s3Data.count)

            var payload = Data()
            payload.append(s1Data)
            payload.append(s3Data)
            payload.append(pool)

            let crc = payload.withUnsafeBytes { raw -> UInt32 in
                let ptr = raw.bindMemory(to: Bytef.self).baseAddress
                return UInt32(crc32(0, ptr, uInt(raw.count)))
            }

            var header = Data()
            header.append(contentsOf: [0x56, 0x53, 0x4C, 0x31])  // "VSL1"
            appendU16LE(1, to: &header)  // version
            appendU16LE(0, to: &header)  // flags
            var langBytes = Array(lang.utf8.prefix(8))
            while langBytes.count < 8 { langBytes.append(0) }
            header.append(contentsOf: langBytes)
            appendU32LE(s1Off, to: &header)
            appendU32LE(UInt32(sec1.count), to: &header)
            appendU32LE(s2Off, to: &header)
            appendU32LE(0, to: &header)
            appendU32LE(s3Off, to: &header)
            appendU32LE(UInt32(sec3.count), to: &header)
            appendU32LE(poolOff, to: &header)
            appendU32LE(UInt32(pool.count), to: &header)
            appendU32LE(crc, to: &header)
            header.append(contentsOf: [UInt8](repeating: 0, count: 12))  // reserved zeros

            var full = Data()
            full.append(header)
            full.append(payload)
            return try Vsl1PackReader(data: full)
        }

        let esPack = try makeVsl1Pack(
            lang: "es",
            sec1: [
                RecordSpec(
                    key: "sin bronca",
                    primary: "no worries / all good",
                    canon: "no hay problema",
                    gloss: "casual reassurance"
                )
            ],
            sec3: []
        )
        let frPack = try makeVsl1Pack(
            lang: "fr",
            sec1: [],
            sec3: [
                RecordSpec(
                    key: "no worries",
                    primary: "pas de souci / t'inquiète",
                    canon: "",
                    gloss: ""
                )
            ]
        )
        let packs: [String: Vsl1PackReader] = ["es": esPack, "fr": frPack]

        // en -> fr must pick only the first clean phrase without leaking " / ".
        let enToFr = SlangTranslationAugmenter.augment(
            sourceLang: "en",
            targetLang: "fr",
            text: "no worries!",
            packProvider: { packs[$0] }
        )
        guard case .directBypass(let enToFrOut, _) = enToFr else {
            return XCTFail("Expected directBypass for en->fr, got \(enToFr)")
        }
        XCTAssertEqual(enToFrOut, "pas de souci!")
        XCTAssertFalse(enToFrOut.contains(" / "))

        // Two-hop es -> en -> fr must also strip " / " from destination primary.
        let esToFr = SlangTranslationAugmenter.augment(
            sourceLang: "es",
            targetLang: "fr",
            text: "sin bronca!",
            packProvider: { packs[$0] }
        )
        guard case .directBypass(let esToFrOut, let gloss) = esToFr else {
            return XCTFail("Expected directBypass for es->fr, got \(esToFr)")
        }
        XCTAssertEqual(esToFrOut, "pas de souci!")
        XCTAssertFalse(esToFrOut.contains(" / "))
        XCTAssertEqual(gloss, "casual reassurance")
    }
}
