import Foundation

/// Pinned CDN metadata for one compiled bidirectional `.vsl2.gz` direct-pair casual pack.
public struct SlangPairPackSpec: Codable, Equatable, Sendable {
    public let pair: String
    public let langA: String
    public let langB: String
    public let langAName: String?
    public let langBName: String?
    public let tier: Int
    public let remotePath: String
    public let rawBytes: Int64
    public let rawSha256: String
    public let gzipBytes: Int64
    public let gzipSha256: String
    public let abCount: Int
    public let baCount: Int
    public let culturalAbCount: Int
    public let culturalBaCount: Int
    public let refinedAbCount: Int
    public let refinedBaCount: Int
    public let payloadCRC32: String?

    public init(
        pair: String,
        langA: String,
        langB: String,
        langAName: String? = nil,
        langBName: String? = nil,
        tier: Int = 1,
        remotePath: String,
        rawBytes: Int64,
        rawSha256: String,
        gzipBytes: Int64,
        gzipSha256: String,
        abCount: Int = 0,
        baCount: Int = 0,
        culturalAbCount: Int = 0,
        culturalBaCount: Int = 0,
        refinedAbCount: Int = 0,
        refinedBaCount: Int = 0,
        payloadCRC32: String? = nil
    ) {
        self.pair = pair
        self.langA = langA
        self.langB = langB
        self.langAName = langAName
        self.langBName = langBName
        self.tier = tier
        self.remotePath = remotePath
        self.rawBytes = rawBytes
        self.rawSha256 = rawSha256
        self.gzipBytes = gzipBytes
        self.gzipSha256 = gzipSha256
        self.abCount = abCount
        self.baCount = baCount
        self.culturalAbCount = culturalAbCount
        self.culturalBaCount = culturalBaCount
        self.refinedAbCount = refinedAbCount
        self.refinedBaCount = refinedBaCount
        self.payloadCRC32 = payloadCRC32
    }

    enum CodingKeys: String, CodingKey {
        case pair
        case langA = "lang_a"
        case langB = "lang_b"
        case langAName = "lang_a_name"
        case langBName = "lang_b_name"
        case tier
        case remotePath = "remote_path"
        case path
        case rawBytes = "raw_bytes"
        case rawSha256 = "raw_sha256"
        case gzipBytes = "gzip_bytes"
        case gzipSha256 = "gzip_sha256"
        case abCount = "ab_count"
        case baCount = "ba_count"
        case culturalAbCount = "cultural_ab_count"
        case culturalBaCount = "cultural_ba_count"
        case refinedAbCount = "refined_ab_count"
        case refinedBaCount = "refined_ba_count"
        case payloadCRC32 = "payload_crc32"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.pair = try c.decode(String.self, forKey: .pair).lowercased()
        self.langA = try c.decode(String.self, forKey: .langA).lowercased()
        self.langB = try c.decode(String.self, forKey: .langB).lowercased()
        self.langAName = try c.decodeIfPresent(String.self, forKey: .langAName)
        self.langBName = try c.decodeIfPresent(String.self, forKey: .langBName)
        self.tier = try c.decodeIfPresent(Int.self, forKey: .tier) ?? 1
        if let rp = try c.decodeIfPresent(String.self, forKey: .remotePath), !rp.isEmpty {
            self.remotePath = rp
        } else {
            self.remotePath = try c.decode(String.self, forKey: .path)
        }
        self.rawBytes = try c.decode(Int64.self, forKey: .rawBytes)
        self.rawSha256 = try c.decode(String.self, forKey: .rawSha256)
        self.gzipBytes = try c.decode(Int64.self, forKey: .gzipBytes)
        self.gzipSha256 = try c.decode(String.self, forKey: .gzipSha256)
        self.abCount = try c.decodeIfPresent(Int.self, forKey: .abCount) ?? 0
        self.baCount = try c.decodeIfPresent(Int.self, forKey: .baCount) ?? 0
        self.culturalAbCount = try c.decodeIfPresent(Int.self, forKey: .culturalAbCount) ?? 0
        self.culturalBaCount = try c.decodeIfPresent(Int.self, forKey: .culturalBaCount) ?? 0
        self.refinedAbCount = try c.decodeIfPresent(Int.self, forKey: .refinedAbCount) ?? 0
        self.refinedBaCount = try c.decodeIfPresent(Int.self, forKey: .refinedBaCount) ?? 0
        self.payloadCRC32 = try c.decodeIfPresent(String.self, forKey: .payloadCRC32)
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(pair, forKey: .pair)
        try c.encode(langA, forKey: .langA)
        try c.encode(langB, forKey: .langB)
        try c.encodeIfPresent(langAName, forKey: .langAName)
        try c.encodeIfPresent(langBName, forKey: .langBName)
        try c.encode(tier, forKey: .tier)
        try c.encode(remotePath, forKey: .remotePath)
        try c.encode(remotePath, forKey: .path)
        try c.encode(rawBytes, forKey: .rawBytes)
        try c.encode(rawSha256, forKey: .rawSha256)
        try c.encode(gzipBytes, forKey: .gzipBytes)
        try c.encode(gzipSha256, forKey: .gzipSha256)
        try c.encode(abCount, forKey: .abCount)
        try c.encode(baCount, forKey: .baCount)
        try c.encode(culturalAbCount, forKey: .culturalAbCount)
        try c.encode(culturalBaCount, forKey: .culturalBaCount)
        try c.encode(refinedAbCount, forKey: .refinedAbCount)
        try c.encode(refinedBaCount, forKey: .refinedBaCount)
        try c.encodeIfPresent(payloadCRC32, forKey: .payloadCRC32)
    }
}

/// Bundled CDN catalog (`vipi-slang-pair-cdn-catalog-2`) pinning SHA-256 and sizes for direct pairs.
public struct SlangPairCatalog: Codable, Equatable, Sendable {
    public let schema: String
    public let version: Int
    public let generatedAt: String?
    public let pairCount: Int
    public let directionCount: Int
    public let totalGzipBytes: Int64
    public let totalRawBytes: Int64
    public let pairs: [SlangPairPackSpec]
    private let pairsByKey: [String: SlangPairPackSpec]

    public init(
        schema: String,
        version: Int = 2,
        generatedAt: String? = nil,
        pairCount: Int,
        directionCount: Int,
        totalGzipBytes: Int64,
        totalRawBytes: Int64,
        pairs: [SlangPairPackSpec]
    ) {
        self.schema = schema
        self.version = version
        self.generatedAt = generatedAt
        self.pairCount = pairCount
        self.directionCount = directionCount
        self.totalGzipBytes = totalGzipBytes
        self.totalRawBytes = totalRawBytes
        self.pairs = pairs
        self.pairsByKey = Dictionary(
            pairs.map { ($0.pair, $0) },
            uniquingKeysWith: { first, _ in first }
        )
    }

    enum CodingKeys: String, CodingKey {
        case schema
        case version
        case generatedAt = "generated_at"
        case pairCount = "pair_count"
        case directionCount = "direction_count"
        case totalGzipBytes = "total_gzip_bytes"
        case totalRawBytes = "total_raw_bytes"
        case pairs
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let schema = try c.decode(String.self, forKey: .schema)
        let version = try c.decode(Int.self, forKey: .version)
        let generatedAt = try c.decodeIfPresent(String.self, forKey: .generatedAt)
        let pairCount = try c.decode(Int.self, forKey: .pairCount)
        let directionCount = try c.decode(Int.self, forKey: .directionCount)
        let totalGzipBytes = try c.decode(Int64.self, forKey: .totalGzipBytes)
        let totalRawBytes = try c.decode(Int64.self, forKey: .totalRawBytes)
        let pairs = try c.decode([SlangPairPackSpec].self, forKey: .pairs)
        self.schema = schema
        self.version = version
        self.generatedAt = generatedAt
        self.pairCount = pairCount
        self.directionCount = directionCount
        self.totalGzipBytes = totalGzipBytes
        self.totalRawBytes = totalRawBytes
        self.pairs = pairs
        var index: [String: SlangPairPackSpec] = [:]
        index.reserveCapacity(pairs.count)
        for spec in pairs where index[spec.pair] == nil {
            index[spec.pair] = spec
        }
        self.pairsByKey = index
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(schema, forKey: .schema)
        try c.encode(version, forKey: .version)
        try c.encodeIfPresent(generatedAt, forKey: .generatedAt)
        try c.encode(pairCount, forKey: .pairCount)
        try c.encode(directionCount, forKey: .directionCount)
        try c.encode(totalGzipBytes, forKey: .totalGzipBytes)
        try c.encode(totalRawBytes, forKey: .totalRawBytes)
        try c.encode(pairs, forKey: .pairs)
    }

    /// Looks up a pair pack spec in O(1) time by canonical unordered language pair.
    public func pack(for lang1: String, and lang2: String) -> SlangPairPackSpec? {
        guard let key = SlangPairCatalogParser.canonicalPairId(lang1, lang2) else { return nil }
        return pairsByKey[key]
    }
}

public enum SlangPairCatalogParser {
    public static let expectedSchema = "vipi-slang-pair-cdn-catalog-2"
    public static let defaultCdnBaseURL = SlangCatalogParser.defaultCdnBaseURL
    public static let maxCatalogBytes: Int64 = 4 * 1024 * 1024
    public static let maxRawPairBytes: Int64 = 8 * 1024 * 1024

    public static func canonicalPairLangs(_ lang1: String, _ lang2: String) -> (String, String)? {
        let a = SlangTranslationAugmenter.canonicalLanguage(lang1)
        let b = SlangTranslationAugmenter.canonicalLanguage(lang2)
        guard isSafeLang(a), isSafeLang(b), a != b else { return nil }
        return a < b ? (a, b) : (b, a)
    }

    public static func canonicalPairId(_ lang1: String, _ lang2: String) -> String? {
        guard let (a, b) = canonicalPairLangs(lang1, lang2) else { return nil }
        return "\(a)-\(b)"
    }

    /// Parses and strictly validates `pairs-catalog-v2.json`. Returns `nil` for invalid input.
    public static func parseOrNil(_ data: Data) -> SlangPairCatalog? {
        guard !data.isEmpty, Int64(data.count) <= maxCatalogBytes else { return nil }
        guard let catalog = try? JSONDecoder().decode(SlangPairCatalog.self, from: data),
            catalog.schema == expectedSchema,
            catalog.version == 2,
            catalog.pairCount == catalog.pairs.count,
            catalog.directionCount == catalog.pairCount * 2
        else { return nil }
        var seen = Set<String>()
        for spec in catalog.pairs {
            guard isSafeLang(spec.langA),
                isSafeLang(spec.langB),
                spec.langA < spec.langB,
                spec.pair == "\(spec.langA)-\(spec.langB)",
                seen.insert(spec.pair).inserted,
                isSafeRelativePath(spec.remotePath, pair: spec.pair),
                spec.rawBytes > 0, spec.rawBytes <= maxRawPairBytes,
                spec.gzipBytes > 0, spec.gzipBytes <= spec.rawBytes,
                isHexSHA256(spec.rawSha256),
                isHexSHA256(spec.gzipSha256)
            else { return nil }
        }
        return catalog
    }

    private static func isSafeLang(_ code: String) -> Bool {
        guard (2...8).contains(code.count) else { return false }
        return code.utf8.allSatisfy { (0x61...0x7A).contains($0) }
    }

    private static func isSafeRelativePath(_ path: String, pair: String) -> Bool {
        let prefix = "pairs/\(pair)/pair-\(pair)-v2-"
        let suffix = ".vsl2.gz"
        guard path.count == prefix.count + 8 + suffix.count,
            path.hasPrefix(prefix),
            path.hasSuffix(suffix)
        else { return false }
        let digestStart = path.index(path.startIndex, offsetBy: prefix.count)
        let digestEnd = path.index(path.endIndex, offsetBy: -suffix.count)
        return path[digestStart..<digestEnd].utf8.allSatisfy { isLowerHex($0) }
    }

    private static func isHexSHA256(_ value: String) -> Bool {
        value.count == 64 && value.utf8.allSatisfy { isLowerHex($0) }
    }

    private static func isLowerHex(_ byte: UInt8) -> Bool {
        (0x30...0x39).contains(byte) || (0x61...0x66).contains(byte)
    }
}
