import CryptoKit
import Foundation

/// Castagnoli CRC32C (`0x82F63B78` reflected polynomial).
public enum VpackCrc32c: Sendable {
    private static let table: [UInt32] = {
        var tbl = [UInt32](repeating: 0, count: 256)
        for i in 0..<256 {
            var crc = UInt32(i)
            for _ in 0..<8 {
                if (crc & 1) != 0 {
                    crc = (crc >> 1) ^ 0x82F6_3B78
                } else {
                    crc >>= 1
                }
            }
            tbl[i] = crc
        }
        return tbl
    }()

    public static func compute(_ data: Data) -> UInt32 {
        finalize(update(0xFFFF_FFFF, data: data, offset: 0, length: data.count))
    }

    public static func update(_ crcInit: UInt32, data: Data, offset: Int, length: Int) -> UInt32 {
        guard length > 0 else { return crcInit }
        var crc = crcInit
        data.withUnsafeBytes { raw in
            let ptr = raw.bindMemory(to: UInt8.self)
            let end = offset + length
            var i = offset
            while i < end {
                let idx = Int((crc ^ UInt32(ptr[i])) & 0xFF)
                crc = table[idx] ^ (crc >> 8)
                i += 1
            }
        }
        return crc
    }

    public static func finalize(_ crc: UInt32) -> UInt32 {
        crc ^ 0xFFFF_FFFF
    }
}

/// Deterministic `k ≈ 100` CDN privacy bucket routing and SHA-256 `key_hash64` derivation.
public enum VpackBucketKey: Sendable {
    public static let minBucketCount = 64
    public static let maxBucketCount = 65_536

    /// Big-endian unsigned 64-bit integer from `SHA-256(canonicalLang + ":" + canonicalKey)[0..7]`.
    public static func termKeyHash64(language: String, canonicalKey: String) -> UInt64 {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let digest = Array(SHA256.hash(data: Data("\(baseLang):\(canonicalKey)".utf8)))
        return vpackReadBeU64(digest, offset: 0)
    }

    /// Recommends a power-of-2 bucket count in `[64, 65536]` targeting `~targetK` terms/bucket.
    public static func recommendedBucketCount(catalogTermCount: Int, targetK: Int = 100) -> Int {
        guard targetK > 0 && catalogTermCount > 0 else { return minBucketCount }
        let target = max(minBucketCount, (catalogTermCount + targetK / 2) / targetK)
        if target >= maxBucketCount { return maxBucketCount }
        var lo = minBucketCount
        while lo * 2 <= target {
            lo *= 2
        }
        let hi = lo * 2
        return (hi <= maxBucketCount && (hi - target) <= (target - lo)) ? hi : lo
    }

    /// Returns true iff `bucketCount` is a power of 2 in `1...maxBucketCount`.
    public static func isValidBucketCount(_ bucketCount: Int) -> Bool {
        bucketCount >= 1 && bucketCount <= maxBucketCount && (bucketCount & (bucketCount - 1)) == 0
    }

    private static func safeBucketCount(_ bucketCount: Int) -> Int {
        isValidBucketCount(bucketCount) ? bucketCount : minBucketCount
    }

    /// Strict throwing bucket index that rejects non-power-of-2 or out-of-range `bucketCount`
    /// without trapping (`SIGTRAP`).
    public static func validatedBucketIndex(
        language: String,
        canonicalKey: String,
        bucketCount: Int
    ) throws -> Int {
        guard isValidBucketCount(bucketCount) else {
            throw PronunciationCatalogError.invalidBucketCount
        }
        return computeBucketIndex(language: language, canonicalKey: canonicalKey, bucketCount: bucketCount)
    }

    /// Strict throwing lowercase zero-padded hex bucket ID.
    public static func validatedBucketHex(
        language: String,
        canonicalKey: String,
        bucketCount: Int
    ) throws -> String {
        let idx = try validatedBucketIndex(
            language: language,
            canonicalKey: canonicalKey,
            bucketCount: bucketCount
        )
        return formatBucketHex(index: idx, bucketCount: bucketCount)
    }

    /// Strict throwing canonical unauthenticated CDN object path for Stage 2 `k ≈ 100` buckets.
    public static func validatedBucketPath(
        language: String,
        canonicalKey: String,
        bucketCount: Int
    ) throws -> String {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let hex = try validatedBucketHex(
            language: baseLang,
            canonicalKey: canonicalKey,
            bucketCount: bucketCount
        )
        return "v1/\(baseLang)/b/\(hex).vpack"
    }

    /// Deterministic bucket index from the top `log2(bucketCount)` bits of `termKeyHash64`.
    /// Never traps on untrusted `bucketCount`; falls back safely to `minBucketCount` if invalid.
    public static func bucketIndex(language: String, canonicalKey: String, bucketCount: Int) -> Int {
        computeBucketIndex(
            language: language,
            canonicalKey: canonicalKey,
            bucketCount: safeBucketCount(bucketCount)
        )
    }

    /// Lowercase zero-padded hex bucket ID (minimum 2 hex digits).
    public static func bucketHex(language: String, canonicalKey: String, bucketCount: Int) -> String {
        let safeCount = safeBucketCount(bucketCount)
        let idx = computeBucketIndex(language: language, canonicalKey: canonicalKey, bucketCount: safeCount)
        return formatBucketHex(index: idx, bucketCount: safeCount)
    }

    /// Canonical unauthenticated CDN object path for Stage 2 `k ≈ 100` buckets.
    public static func bucketPath(language: String, canonicalKey: String, bucketCount: Int) -> String {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let hex = bucketHex(language: baseLang, canonicalKey: canonicalKey, bucketCount: bucketCount)
        return "v1/\(baseLang)/b/\(hex).vpack"
    }

    private static func computeBucketIndex(
        language: String,
        canonicalKey: String,
        bucketCount: Int
    ) -> Int {
        if bucketCount == 1 { return 0 }
        let bits = Int.bitWidth - (bucketCount - 1).leadingZeroBitCount
        let hash = termKeyHash64(language: language, canonicalKey: canonicalKey)
        return Int(hash >> (64 - bits))
    }

    private static func formatBucketHex(index: Int, bucketCount: Int) -> String {
        let bits = bucketCount > 1 ? (Int.bitWidth - (bucketCount - 1).leadingZeroBitCount) : 1
        let width = max(2, (bits + 3) / 4)
        let raw = String(index, radix: 16)
        if raw.count >= width { return raw }
        return String(repeating: "0", count: width - raw.count) + raw
    }
}

/// Deterministic SHA-256 double-hashing Bloom filter (`VBF1` binary container).
public struct VpackBloomFilter: Sendable, Equatable {
    public static let headerBytes = 16
    public static let version: UInt8 = 1
    public static let minBitCount = 64
    public static let maxBitCount = 64_000_000
    public static let maxHashCount = 16

    public let bitCount: Int
    public let hashCount: Int
    private let bits: Data

    private init(bitCount: Int, hashCount: Int, bits: Data) {
        self.bitCount = bitCount
        self.hashCount = hashCount
        self.bits = bits
    }

    public func mightContain(language: String, canonicalKey: String) -> Bool {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let digest = Array(SHA256.hash(data: Data("\(baseLang):\(canonicalKey)".utf8)))
        let h1 = vpackReadBeU64(digest, offset: 0)
        let h2 = vpackReadBeU64(digest, offset: 8) | 1
        let m = UInt64(bitCount)
        for i in 0..<hashCount {
            let pos = Int((h1 &+ UInt64(i) &* h2) % m)
            if ((bits[pos >> 3] >> (pos & 7)) & 1) == 0 {
                return false
            }
        }
        return true
    }

    public func encode() -> Data {
        var out = Data(count: Self.headerBytes + bits.count)
        out[0] = 0x56
        out[1] = 0x42
        out[2] = 0x46
        out[3] = 0x31
        out[4] = Self.version
        out[5] = UInt8(hashCount)
        out[6] = 0
        out[7] = 0
        vpackWriteLeU32(&out, offset: 8, value: UInt32(bitCount))
        out.replaceSubrange(Self.headerBytes..<out.count, with: bits)
        var crc = VpackCrc32c.update(0xFFFF_FFFF, data: out, offset: 0, length: 12)
        crc = VpackCrc32c.update(crc, data: out, offset: Self.headerBytes, length: bits.count)
        vpackWriteLeU32(&out, offset: 12, value: VpackCrc32c.finalize(crc))
        return out
    }

    public static func build(language: String, canonicalKeys: [String], bitCount: Int, hashCount: Int)
        -> VpackBloomFilter
    {
        precondition(bitCount >= minBitCount && bitCount <= maxBitCount)
        precondition(hashCount >= 1 && hashCount <= maxHashCount)
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        var bits = Data(count: (bitCount + 7) >> 3)
        let m = UInt64(bitCount)
        for key in canonicalKeys {
            let digest = Array(SHA256.hash(data: Data("\(baseLang):\(key)".utf8)))
            let h1 = vpackReadBeU64(digest, offset: 0)
            let h2 = vpackReadBeU64(digest, offset: 8) | 1
            for i in 0..<hashCount {
                let pos = Int((h1 &+ UInt64(i) &* h2) % m)
                bits[pos >> 3] |= UInt8(1 << (pos & 7))
            }
        }
        return VpackBloomFilter(bitCount: bitCount, hashCount: hashCount, bits: bits)
    }

    public static func parse(_ rawData: Data) throws -> VpackBloomFilter {
        let data = Data(rawData)
        guard data.count >= headerBytes else { throw VpackError.truncated }
        guard data[0] == 0x56, data[1] == 0x42, data[2] == 0x46, data[3] == 0x31 else {
            throw VpackError.invalidMagic
        }
        guard data[4] == version else { throw VpackError.unsupportedVersion }
        let hashCount = Int(data[5])
        let reserved = vpackReadLeU16(data, offset: 6)
        guard hashCount >= 1 && hashCount <= maxHashCount && reserved == 0 else {
            throw VpackError.invalidSectionLayout
        }
        let bitCountU32 = vpackReadLeU32(data, offset: 8)
        guard bitCountU32 >= UInt32(minBitCount) && bitCountU32 <= UInt32(maxBitCount) else {
            throw VpackError.limitExceeded
        }
        let bitCount = Int(bitCountU32)
        let expectedBytes = headerBytes + ((bitCount + 7) >> 3)
        guard data.count == expectedBytes else { throw VpackError.sizeMismatch }

        let expectedCrc = vpackReadLeU32(data, offset: 12)
        var crc = VpackCrc32c.update(0xFFFF_FFFF, data: data, offset: 0, length: 12)
        crc = VpackCrc32c.update(crc, data: data, offset: headerBytes, length: data.count - headerBytes)
        guard VpackCrc32c.finalize(crc) == expectedCrc else { throw VpackError.checksumMismatch }

        return VpackBloomFilter(bitCount: bitCount, hashCount: hashCount, bits: Data(data[headerBytes...]))
    }
}

func vpackReadLeU16(_ data: Data, offset: Int) -> UInt16 {
    let i = data.startIndex + offset
    return UInt16(data[i]) | (UInt16(data[i + 1]) << 8)
}

func vpackReadLeU32(_ data: Data, offset: Int) -> UInt32 {
    let i = data.startIndex + offset
    return UInt32(data[i])
        | (UInt32(data[i + 1]) << 8)
        | (UInt32(data[i + 2]) << 16)
        | (UInt32(data[i + 3]) << 24)
}

func vpackReadLeU64(_ data: Data, offset: Int) -> UInt64 {
    let i = data.startIndex + offset
    return UInt64(data[i])
        | (UInt64(data[i + 1]) << 8)
        | (UInt64(data[i + 2]) << 16)
        | (UInt64(data[i + 3]) << 24)
        | (UInt64(data[i + 4]) << 32)
        | (UInt64(data[i + 5]) << 40)
        | (UInt64(data[i + 6]) << 48)
        | (UInt64(data[i + 7]) << 56)
}

func vpackReadBeU64(_ bytes: [UInt8], offset: Int) -> UInt64 {
    (UInt64(bytes[offset]) << 56)
        | (UInt64(bytes[offset + 1]) << 48)
        | (UInt64(bytes[offset + 2]) << 40)
        | (UInt64(bytes[offset + 3]) << 32)
        | (UInt64(bytes[offset + 4]) << 24)
        | (UInt64(bytes[offset + 5]) << 16)
        | (UInt64(bytes[offset + 6]) << 8)
        | UInt64(bytes[offset + 7])
}

func vpackWriteLeU32(_ data: inout Data, offset: Int, value: UInt32) {
    data[offset] = UInt8(value & 0xFF)
    data[offset + 1] = UInt8((value >> 8) & 0xFF)
    data[offset + 2] = UInt8((value >> 16) & 0xFF)
    data[offset + 3] = UInt8((value >> 24) & 0xFF)
}
