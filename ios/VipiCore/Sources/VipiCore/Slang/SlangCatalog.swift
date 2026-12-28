import Foundation

/// Pinned CDN metadata for one compiled `.vsl1.gz` slang/idiom pack.
public struct SlangPackSpec: Codable, Equatable, Sendable {
    public let lang: String
    public let languageName: String?
    public let remotePath: String
    public let rawBytes: Int64
    public let rawSha256: String
    public let gzipBytes: Int64
    public let gzipSha256: String
    public let sec1Count: Int?
    public let sec2Count: Int?
    public let sec3Count: Int?
    public let payloadCRC32: String?

    public init(
        lang: String,
        languageName: String? = nil,
        remotePath: String,
        rawBytes: Int64,
        rawSha256: String,
        gzipBytes: Int64,
        gzipSha256: String,
        sec1Count: Int? = nil,
        sec2Count: Int? = nil,
        sec3Count: Int? = nil,
        payloadCRC32: String? = nil
    ) {
        self.lang = lang
        self.languageName = languageName
        self.remotePath = remotePath
        self.rawBytes = rawBytes
        self.rawSha256 = rawSha256
        self.gzipBytes = gzipBytes
        self.gzipSha256 = gzipSha256
        self.sec1Count = sec1Count
        self.sec2Count = sec2Count
        self.sec3Count = sec3Count
        self.payloadCRC32 = payloadCRC32
    }

    enum CodingKeys: String, CodingKey {
        case lang
        case languageName = "language_name"
        case remotePath = "remote_path"
        case path
        case rawBytes = "raw_bytes"
        case rawSha256 = "raw_sha256"
        case gzipBytes = "gzip_bytes"
        case gzipSha256 = "gzip_sha256"
        case sec1Count = "sec1_count"
        case sec2Count = "sec2_count"
        case sec3Count = "sec3_count"
        case payloadCRC32 = "payload_crc32"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.lang = try c.decode(String.self, forKey: .lang).lowercased()
        self.languageName = try c.decodeIfPresent(String.self, forKey: .languageName)
        if let rp = try c.decodeIfPresent(String.self, forKey: .remotePath), !rp.isEmpty {
            self.remotePath = rp
        } else {
            self.remotePath = try c.decode(String.self, forKey: .path)
        }
        self.rawBytes = try c.decode(Int64.self, forKey: .rawBytes)
        self.rawSha256 = try c.decode(String.self, forKey: .rawSha256)
        self.gzipBytes = try c.decode(Int64.self, forKey: .gzipBytes)
        self.gzipSha256 = try c.decode(String.self, forKey: .gzipSha256)
        self.sec1Count = try c.decodeIfPresent(Int.self, forKey: .sec1Count)
        self.sec2Count = try c.decodeIfPresent(Int.self, forKey: .sec2Count)
        self.sec3Count = try c.decodeIfPresent(Int.self, forKey: .sec3Count)
        self.payloadCRC32 = try c.decodeIfPresent(String.self, forKey: .payloadCRC32)
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(lang, forKey: .lang)
        try c.encodeIfPresent(languageName, forKey: .languageName)
        try c.encode(remotePath, forKey: .remotePath)
        try c.encode(remotePath, forKey: .path)
        try c.encode(rawBytes, forKey: .rawBytes)
        try c.encode(rawSha256, forKey: .rawSha256)
        try c.encode(gzipBytes, forKey: .gzipBytes)
        try c.encode(gzipSha256, forKey: .gzipSha256)
        try c.encodeIfPresent(sec1Count, forKey: .sec1Count)
        try c.encodeIfPresent(sec2Count, forKey: .sec2Count)
        try c.encodeIfPresent(sec3Count, forKey: .sec3Count)
        try c.encodeIfPresent(payloadCRC32, forKey: .payloadCRC32)
    }
}

/// Bundled CDN catalog (`vipi-slang-cdn-catalog-1`) pinning SHA-256 and byte lengths for every pack.
public struct SlangCatalog: Codable, Equatable, Sendable {
    public let schema: String
    public let generatedAt: String?
    public let packCount: Int
    public let totalGzipBytes: Int64
    public let totalRawBytes: Int64
    public let packs: [SlangPackSpec]

    public init(
        schema: String,
        generatedAt: String? = nil,
        packCount: Int,
        totalGzipBytes: Int64,
        totalRawBytes: Int64,
        packs: [SlangPackSpec]
    ) {
        self.schema = schema
        self.generatedAt = generatedAt
        self.packCount = packCount
        self.totalGzipBytes = totalGzipBytes
        self.totalRawBytes = totalRawBytes
        self.packs = packs
    }

    enum CodingKeys: String, CodingKey {
        case schema
        case generatedAt = "generated_at"
        case packCount = "pack_count"
        case totalGzipBytes = "total_gzip_bytes"
        case totalRawBytes = "total_raw_bytes"
        case packs
    }

    public func pack(for language: String) -> SlangPackSpec? {
        let key = SlangTranslationAugmenter.canonicalLanguage(language)
        guard !key.isEmpty else { return nil }
        return packs.first { $0.lang == key }
    }
}

public enum SlangCatalogParser {
    public static let expectedSchema = "vipi-slang-cdn-catalog-1"
    public static let defaultCdnBaseURL = "https://voices.mambovipi.app/"
    public static let maxCatalogBytes: Int64 = 512 * 1024
    public static let maxRawPackBytes: Int64 = 32 * 1024 * 1024

    /// Parses and validates `slang-catalog-v1.json`. Returns `nil` cleanly for invalid or missing data.
    public static func parseOrNil(_ data: Data) -> SlangCatalog? {
        guard !data.isEmpty, Int64(data.count) <= maxCatalogBytes else { return nil }
        guard let catalog = try? JSONDecoder().decode(SlangCatalog.self, from: data),
            catalog.schema == expectedSchema,
            catalog.packCount == catalog.packs.count
        else { return nil }
        var seen = Set<String>()
        for pack in catalog.packs {
            guard isSafeLang(pack.lang),
                seen.insert(pack.lang).inserted,
                isSafeRelativePath(pack.remotePath),
                pack.rawBytes > 0, pack.rawBytes <= maxRawPackBytes,
                pack.gzipBytes > 0, pack.gzipBytes <= pack.rawBytes,
                isHexSHA256(pack.rawSha256),
                isHexSHA256(pack.gzipSha256)
            else { return nil }
        }
        return catalog
    }

    private static func isSafeLang(_ code: String) -> Bool {
        guard (2...8).contains(code.count) else { return false }
        return code.utf8.allSatisfy { b in
            (0x61...0x7A).contains(b) || (0x30...0x39).contains(b) || b == 0x2D
        }
    }

    private static func isSafeRelativePath(_ path: String) -> Bool {
        guard !path.isEmpty, !path.hasPrefix("/"),
            !path.contains(".."), !path.contains("//"),
            !path.contains("://"), !path.contains("\\"),
            !path.contains("?"), !path.contains("#"),
            path.hasPrefix("slang-v1/"), path.hasSuffix(".vsl1.gz")
        else { return false }
        return true
    }

    private static func isHexSHA256(_ value: String) -> Bool {
        value.count == 64
            && value.utf8.allSatisfy { b in
                (0x30...0x39).contains(b) || (0x61...0x66).contains(b) || (0x41...0x46).contains(b)
            }
    }
}
