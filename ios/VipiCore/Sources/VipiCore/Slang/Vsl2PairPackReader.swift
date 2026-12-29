import Foundation
import zlib

public enum Vsl2Error: Error, Equatable, Sendable {
    case tooShort(Int)
    case invalidMagic
    case unsupportedVersion(UInt16)
    case nonZeroReservedPackFlags(UInt16)
    case nonZeroReservedHeader
    case nonZeroReservedRecord(Int)
    case invalidLanguagePair(String, String)
    case overlappingTables
    case crcMismatch(expected: UInt32, actual: UInt32)
    case invalidBounds(String)
    case invalidUTF8
}

/// Decoded 32-byte entry from a bidirectional `VSL2` direct-pair binary pack.
public struct Vsl2Record: Sendable, Equatable {
    public static let flagAccentFoldSafe: UInt16 = 1 << 0
    public static let flagPolarityQuestion: UInt16 = 1 << 1
    public static let flagPolarityExclamation: UInt16 = 1 << 2
    public static let flagIsCulturalIdiom: UInt16 = 1 << 3
    public static let registerShift: UInt16 = 4
    public static let registerMask: UInt16 = 0x000F << registerShift
    public static let flagIsFoldedAlias: UInt16 = 1 << 8
    public static let flagDirectRefined: UInt16 = 1 << 9

    public let keyHash: UInt64
    public let key: String
    public let entryFlags: UInt16
    public let target: String
    public let gloss: String
    public let conceptId: UInt16

    public init(
        keyHash: UInt64,
        key: String,
        entryFlags: UInt16,
        target: String,
        gloss: String,
        conceptId: UInt16
    ) {
        self.keyHash = keyHash
        self.key = key
        self.entryFlags = entryFlags
        self.target = target
        self.gloss = gloss
        self.conceptId = conceptId
    }

    public var isAccentFoldSafe: Bool { (entryFlags & Self.flagAccentFoldSafe) != 0 }
    public var isFoldedAlias: Bool { (entryFlags & Self.flagIsFoldedAlias) != 0 }
    public var isCulturalIdiom: Bool { (entryFlags & Self.flagIsCulturalIdiom) != 0 }
    public var isDirectRefined: Bool { (entryFlags & Self.flagDirectRefined) != 0 }

    public var register: String {
        switch (entryFlags & Self.registerMask) >> Self.registerShift {
        case 1: return "slang"
        case 2: return "idiom"
        case 3: return "internet"
        case 4: return "polite"
        case 5: return "kinship"
        case 6: return "honorific"
        default: return "casual"
        }
    }
}

/// Zero-parse `mmap`-backed reader for Vipi's canonical little-endian `VSL2` bidirectional
/// direct-pair casual language packs (`A -> B` and `B -> A` over one shared UTF-8 string pool).
/// Header: 64 bytes (`<4sHH8s8sIIIIIII12s`), Record: 32 bytes (`<QIHHIHHIHH`).
/// CRC32: IEEE CRC32 over `data[64..<data.count]`.
public final class Vsl2PairPackReader: Sendable {
    public static let headerSize = 64
    public static let recordSize = 32
    public static let expectedVersion: UInt16 = 2
    public static let directionAB = 0
    public static let directionBA = 1
    public static let packFlagDirectRefined: UInt16 = 1 << 0
    public static let allowedPackFlags: UInt16 = packFlagDirectRefined
    private static let magic: (UInt8, UInt8, UInt8, UInt8) = (0x56, 0x53, 0x4C, 0x32)  // "VSL2"

    private let data: Data
    public let flags: UInt16
    public let langA: String
    public let langB: String
    public let payloadCRC32: UInt32
    private let abTable: (offset: Int, count: Int)
    private let baTable: (offset: Int, count: Int)
    private let poolOffset: Int
    private let poolBytes: Int

    public var pairId: String { "\(langA)-\(langB)" }
    public var abCount: Int { abTable.count }
    public var baCount: Int { baTable.count }

    public convenience init(contentsOf url: URL) throws {
        let mapped = try Data(contentsOf: url, options: .mappedIfSafe)
        try self.init(data: mapped)
    }

    public init(data: Data) throws {
        guard data.count >= Self.headerSize else {
            throw Vsl2Error.tooShort(data.count)
        }
        let header = try data.withUnsafeBytes {
            raw -> (
                flags: UInt16,
                langA: String,
                langB: String,
                ab: (Int, Int),
                ba: (Int, Int),
                poolOff: Int,
                poolBytes: Int,
                crc: UInt32
            ) in
            guard raw[0] == Self.magic.0, raw[1] == Self.magic.1,
                raw[2] == Self.magic.2, raw[3] == Self.magic.3
            else {
                throw Vsl2Error.invalidMagic
            }
            let version = Self.readU16LE(raw, at: 4)
            guard version == Self.expectedVersion else {
                throw Vsl2Error.unsupportedVersion(version)
            }
            let flags = Self.readU16LE(raw, at: 6)
            guard (flags & ~Self.allowedPackFlags) == 0 else {
                throw Vsl2Error.nonZeroReservedPackFlags(flags)
            }
            for idx in 52..<64 where raw[idx] != 0 {
                throw Vsl2Error.nonZeroReservedHeader
            }
            let langA = try Self.readPaddedLang(raw, start: 8)
            let langB = try Self.readPaddedLang(raw, start: 16)
            guard Self.isSafeLangCode(langA), Self.isSafeLangCode(langB), langA < langB else {
                throw Vsl2Error.invalidLanguagePair(langA, langB)
            }

            let ab = (Int(Self.readU32LE(raw, at: 24)), Int(Self.readU32LE(raw, at: 28)))
            let ba = (Int(Self.readU32LE(raw, at: 32)), Int(Self.readU32LE(raw, at: 36)))
            let poolOff = Int(Self.readU32LE(raw, at: 40))
            let poolBytes = Int(Self.readU32LE(raw, at: 44))
            let expectedCRC = Self.readU32LE(raw, at: 48)
            let actualCRC = Self.computeCRC32(raw, offset: Self.headerSize)
            guard actualCRC == expectedCRC else {
                throw Vsl2Error.crcMismatch(expected: expectedCRC, actual: actualCRC)
            }
            guard poolOff >= Self.headerSize, poolOff <= raw.count, poolBytes == raw.count - poolOff else {
                throw Vsl2Error.invalidBounds("string pool")
            }
            for (name, table) in [("ab", ab), ("ba", ba)] {
                let (off, cnt) = table
                guard off >= Self.headerSize, cnt >= 0, off <= poolOff,
                    cnt <= (poolOff - off) / Self.recordSize
                else {
                    throw Vsl2Error.invalidBounds(name)
                }
            }
            if ab.1 > 0 && ba.1 > 0 {
                let abEnd = ab.0 + ab.1 * Self.recordSize
                let baEnd = ba.0 + ba.1 * Self.recordSize
                guard abEnd <= ba.0 || baEnd <= ab.0 else {
                    throw Vsl2Error.overlappingTables
                }
            }
            return (flags, langA, langB, ab, ba, poolOff, poolBytes, expectedCRC)
        }
        self.data = data
        self.flags = header.flags
        self.langA = header.langA
        self.langB = header.langB
        self.abTable = header.ab
        self.baTable = header.ba
        self.poolOffset = header.poolOff
        self.poolBytes = header.poolBytes
        self.payloadCRC32 = header.crc
    }

    // MARK: - Direction & Binary Search Lookups

    public func direction(sourceLang: String, targetLang: String) -> Int? {
        let src = SlangTranslationAugmenter.canonicalLanguage(sourceLang)
        let dst = SlangTranslationAugmenter.canonicalLanguage(targetLang)
        if src == langA && dst == langB { return Self.directionAB }
        if src == langB && dst == langA { return Self.directionBA }
        return nil
    }

    private func tableBounds(_ direction: Int) -> (offset: Int, count: Int) {
        switch direction {
        case Self.directionAB: return abTable
        case Self.directionBA: return baTable
        default: return (0, 0)
        }
    }

    public func iterDirection(_ direction: Int) throws -> [Vsl2Record] {
        let (secOff, count) = tableBounds(direction)
        guard count > 0 else { return [] }
        return try data.withUnsafeBytes { raw in
            var out: [Vsl2Record] = []
            out.reserveCapacity(count)
            for idx in 0..<count {
                out.append(try decodeRecord(raw, at: secOff + idx * Self.recordSize, index: idx))
            }
            return out
        }
    }

    public func lookupExact(direction: Int, key: String) -> Vsl2Record? {
        let (secOff, count) = tableBounds(direction)
        guard count > 0 else { return nil }
        return key.utf8.withContiguousStorageIfAvailable { utf8 in
            lookupExactBytes(secOff: secOff, count: count, target: utf8)
        }
            ?? {
                let arr = Array(key.utf8)
                return arr.withUnsafeBufferPointer { buf in
                    lookupExactBytes(secOff: secOff, count: count, target: buf)
                }
            }()
    }

    private func lookupExactBytes(
        secOff: Int,
        count: Int,
        target: UnsafeBufferPointer<UInt8>
    ) -> Vsl2Record? {
        let targetHash = SlangNormalizer.fnv1a64(target)
        return data.withUnsafeBytes { raw in
            var lo = 0
            var hi = count - 1
            while lo <= hi {
                let mid = (lo + hi) >> 1
                let recOff = secOff + mid * Self.recordSize
                let recHash = Self.readU64LE(raw, at: recOff)
                if recHash < targetHash {
                    lo = mid + 1
                } else if recHash > targetHash {
                    hi = mid - 1
                } else {
                    let kOff = Int(Self.readU32LE(raw, at: recOff + 8))
                    let kLen = Int(Self.readU16LE(raw, at: recOff + 12))
                    guard kOff <= poolBytes, kLen <= poolBytes - kOff else { return nil }
                    let cmp = Self.compareBytes(raw, offset: poolOffset + kOff, length: kLen, against: target)
                    if cmp < 0 {
                        lo = mid + 1
                    } else if cmp > 0 {
                        hi = mid - 1
                    } else {
                        return try? decodeRecord(raw, at: recOff, index: mid)
                    }
                }
            }
            return nil
        }
    }

    public func lookupWithStages(direction: Int, env: SlangNormalizedEnvelope) -> Vsl2Record? {
        guard !env.coreNorm.isEmpty else { return nil }
        for cand in SlangNormalizer.elongationCandidates(env.coreNorm) {
            if env.polarity == "question" {
                if let rec = lookupExact(direction: direction, key: cand + "?") { return rec }
            } else if env.polarity == "exclamation" {
                if let rec = lookupExact(direction: direction, key: cand + "!") { return rec }
            }
            if let rec = lookupExact(direction: direction, key: cand) { return rec }
        }
        return nil
    }

    public func lookupDirect(
        text: String,
        sourceLang: String,
        targetLang: String
    ) -> (record: Vsl2Record, envelope: SlangNormalizedEnvelope)? {
        guard let dir = direction(sourceLang: sourceLang, targetLang: targetLang) else { return nil }
        let srcCanonical = SlangTranslationAugmenter.canonicalLanguage(sourceLang)
        let env = SlangNormalizer.normalizeForLookup(text, lang: srcCanonical)
        guard let rec = lookupWithStages(direction: dir, env: env) else { return nil }
        return (rec, env)
    }

    // MARK: - Low-Level Decoding

    private func decodeRecord(
        _ raw: UnsafeRawBufferPointer,
        at recOff: Int,
        index: Int
    ) throws -> Vsl2Record {
        let kHash = Self.readU64LE(raw, at: recOff)
        let kOff = Int(Self.readU32LE(raw, at: recOff + 8))
        let kLen = Int(Self.readU16LE(raw, at: recOff + 12))
        let entryFlags = Self.readU16LE(raw, at: recOff + 14)
        let tOff = Int(Self.readU32LE(raw, at: recOff + 16))
        let tLen = Int(Self.readU16LE(raw, at: recOff + 20))
        let gLen = Int(Self.readU16LE(raw, at: recOff + 22))
        let gOff = Int(Self.readU32LE(raw, at: recOff + 24))
        let conceptId = Self.readU16LE(raw, at: recOff + 28)
        let reserved = Self.readU16LE(raw, at: recOff + 30)
        guard reserved == 0 else {
            throw Vsl2Error.nonZeroReservedRecord(index)
        }
        let key = try readString(raw, offset: kOff, length: kLen)
        let target = try readString(raw, offset: tOff, length: tLen)
        let gloss = try readString(raw, offset: gOff, length: gLen)
        return Vsl2Record(
            keyHash: kHash,
            key: key,
            entryFlags: entryFlags,
            target: target,
            gloss: gloss,
            conceptId: conceptId
        )
    }

    private func readString(_ raw: UnsafeRawBufferPointer, offset: Int, length: Int) throws -> String {
        if length == 0 { return "" }
        guard offset <= poolBytes, length <= poolBytes - offset else {
            throw Vsl2Error.invalidBounds("record string")
        }
        let start = poolOffset + offset
        guard let str = String(bytes: raw[start..<(start + length)], encoding: .utf8) else {
            throw Vsl2Error.invalidUTF8
        }
        return str
    }

    private static func readPaddedLang(_ raw: UnsafeRawBufferPointer, start: Int) throws -> String {
        var end = start + 8
        while end > start && raw[end - 1] == 0 { end -= 1 }
        guard let lang = String(bytes: raw[start..<end], encoding: .utf8) else {
            throw Vsl2Error.invalidUTF8
        }
        return lang.lowercased()
    }

    private static func isSafeLangCode(_ code: String) -> Bool {
        guard (2...8).contains(code.count) else { return false }
        return code.utf8.allSatisfy { (0x61...0x7A).contains($0) }
    }

    private static func compareBytes(
        _ raw: UnsafeRawBufferPointer,
        offset: Int,
        length: Int,
        against target: UnsafeBufferPointer<UInt8>
    ) -> Int {
        let minLen = min(length, target.count)
        for i in 0..<minLen {
            let lhs = raw[offset + i]
            let rhs = target[i]
            if lhs != rhs { return lhs < rhs ? -1 : 1 }
        }
        if length == target.count { return 0 }
        return length < target.count ? -1 : 1
    }

    static func computeCRC32(_ raw: UnsafeRawBufferPointer, offset: Int) -> UInt32 {
        guard let base = raw.baseAddress?.advanced(by: offset) else { return 0 }
        var crc = zlib.crc32(0, nil, 0)
        var remaining = raw.count - offset
        var cursor = base.assumingMemoryBound(to: Bytef.self)
        let maxChunk = Int(UInt32.max / 2)
        while remaining > 0 {
            let chunk = min(remaining, maxChunk)
            crc = zlib.crc32(crc, cursor, uInt(chunk))
            cursor = cursor.advanced(by: chunk)
            remaining -= chunk
        }
        return UInt32(truncatingIfNeeded: crc)
    }

    private static func readU16LE(_ raw: UnsafeRawBufferPointer, at offset: Int) -> UInt16 {
        UInt16(raw[offset]) | (UInt16(raw[offset + 1]) << 8)
    }

    private static func readU32LE(_ raw: UnsafeRawBufferPointer, at offset: Int) -> UInt32 {
        UInt32(raw[offset])
            | (UInt32(raw[offset + 1]) << 8)
            | (UInt32(raw[offset + 2]) << 16)
            | (UInt32(raw[offset + 3]) << 24)
    }

    private static func readU64LE(_ raw: UnsafeRawBufferPointer, at offset: Int) -> UInt64 {
        let lo = UInt64(readU32LE(raw, at: offset))
        let hi = UInt64(readU32LE(raw, at: offset + 4))
        return lo | (hi << 32)
    }
}
