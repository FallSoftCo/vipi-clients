import Foundation
import zlib

public enum Vsl1Error: Error, Equatable, Sendable {
    case tooShort(Int)
    case invalidMagic
    case unsupportedVersion(UInt16)
    case nonZeroReservedHeader
    case crcMismatch(expected: UInt32, actual: UInt32)
    case invalidBounds(String)
    case invalidUTF8
}

/// Decoded entry from a `VSL1` binary pack.
public struct Vsl1Record: Sendable, Equatable {
    public static let flagAccentFoldSafe: UInt16 = 1 << 0
    public static let flagPolarityQuestion: UInt16 = 1 << 1
    public static let flagPolarityExclamation: UInt16 = 1 << 2
    public static let flagClauseOpenerOnly: UInt16 = 1 << 3
    public static let registerShift: UInt16 = 4
    public static let registerMask: UInt16 = 0x000F << registerShift
    public static let flagIsFoldedAlias: UInt16 = 1 << 8

    public let keyHash: UInt64
    public let key: String
    public let entryFlags: UInt16
    public let primary: String
    public let canon: String
    public let gloss: String

    public init(keyHash: UInt64, key: String, entryFlags: UInt16, primary: String, canon: String, gloss: String) {
        self.keyHash = keyHash
        self.key = key
        self.entryFlags = entryFlags
        self.primary = primary
        self.canon = canon
        self.gloss = gloss
    }

    public var isAccentFoldSafe: Bool { (entryFlags & Self.flagAccentFoldSafe) != 0 }
    public var isFoldedAlias: Bool { (entryFlags & Self.flagIsFoldedAlias) != 0 }
    public var isClauseOpenerOnly: Bool { (entryFlags & Self.flagClauseOpenerOnly) != 0 }

    public var register: String {
        switch (entryFlags & Self.registerMask) >> Self.registerShift {
        case 1: return "slang"
        case 2: return "idiom"
        case 3: return "internet"
        case 4: return "polite"
        default: return "casual"
        }
    }
}

/// Zero-parse `mmap`-backed reader for Vipi's canonical little-endian `VSL1` slang/idiom packs.
/// Header: 64 bytes (`<4sHH8sIIIIIIIII12s`), Record: 36 bytes (`<QIHHIHHIIHH`).
/// CRC32: IEEE CRC32 over `data[64..<data.count]`.
public final class Vsl1PackReader: Sendable {
    public static let headerSize = 64
    public static let recordSize = 36
    public static let expectedVersion: UInt16 = 1
    private static let magic: (UInt8, UInt8, UInt8, UInt8) = (0x56, 0x53, 0x4C, 0x31)  // "VSL1"

    private let data: Data
    public let flags: UInt16
    public let lang: String
    public let payloadCRC32: UInt32
    private let sec1: (offset: Int, count: Int)
    private let sec2: (offset: Int, count: Int)
    private let sec3: (offset: Int, count: Int)
    private let poolOffset: Int
    private let poolBytes: Int

    public var sec1Count: Int { sec1.count }
    public var sec2Count: Int { sec2.count }
    public var sec3Count: Int { sec3.count }

    public convenience init(contentsOf url: URL) throws {
        let mapped = try Data(contentsOf: url, options: .mappedIfSafe)
        try self.init(data: mapped)
    }

    public init(data: Data) throws {
        guard data.count >= Self.headerSize else {
            throw Vsl1Error.tooShort(data.count)
        }
        let header = try data.withUnsafeBytes {
            raw -> (
                flags: UInt16,
                lang: String,
                sec1: (Int, Int),
                sec2: (Int, Int),
                sec3: (Int, Int),
                poolOff: Int,
                poolBytes: Int,
                crc: UInt32
            ) in
            guard raw[0] == Self.magic.0, raw[1] == Self.magic.1,
                raw[2] == Self.magic.2, raw[3] == Self.magic.3
            else {
                throw Vsl1Error.invalidMagic
            }
            let version = Self.readU16LE(raw, at: 4)
            guard version == Self.expectedVersion else {
                throw Vsl1Error.unsupportedVersion(version)
            }
            let flags = Self.readU16LE(raw, at: 6)
            for idx in 52..<64 where raw[idx] != 0 {
                throw Vsl1Error.nonZeroReservedHeader
            }
            var langEnd = 16
            while langEnd > 8 && raw[langEnd - 1] == 0 { langEnd -= 1 }
            guard let lang = String(bytes: raw[8..<langEnd], encoding: .utf8) else {
                throw Vsl1Error.invalidUTF8
            }
            let s1 = (Int(Self.readU32LE(raw, at: 16)), Int(Self.readU32LE(raw, at: 20)))
            let s2 = (Int(Self.readU32LE(raw, at: 24)), Int(Self.readU32LE(raw, at: 28)))
            let s3 = (Int(Self.readU32LE(raw, at: 32)), Int(Self.readU32LE(raw, at: 36)))
            let poolOff = Int(Self.readU32LE(raw, at: 40))
            let poolBytes = Int(Self.readU32LE(raw, at: 44))
            let expectedCRC = Self.readU32LE(raw, at: 48)
            let actualCRC = Self.computeCRC32(raw, offset: Self.headerSize)
            guard actualCRC == expectedCRC else {
                throw Vsl1Error.crcMismatch(expected: expectedCRC, actual: actualCRC)
            }
            guard poolOff >= Self.headerSize, poolOff <= raw.count, poolBytes == raw.count - poolOff else {
                throw Vsl1Error.invalidBounds("string pool")
            }
            for (name, sec) in [("sec1", s1), ("sec2", s2), ("sec3", s3)] {
                let (off, cnt) = sec
                guard off >= Self.headerSize, cnt >= 0, off <= poolOff,
                    cnt <= (poolOff - off) / Self.recordSize
                else {
                    throw Vsl1Error.invalidBounds(name)
                }
            }
            return (flags, lang, s1, s2, s3, poolOff, poolBytes, expectedCRC)
        }
        self.data = data
        self.flags = header.flags
        self.lang = header.lang
        self.sec1 = header.sec1
        self.sec2 = header.sec2
        self.sec3 = header.sec3
        self.poolOffset = header.poolOff
        self.poolBytes = header.poolBytes
        self.payloadCRC32 = header.crc
    }

    // MARK: - Section & Binary Search Lookups

    private func sectionBounds(_ section: Int) -> (offset: Int, count: Int) {
        switch section {
        case 1: return sec1
        case 2: return sec2
        case 3: return sec3
        default: return (0, 0)
        }
    }

    public func lookupExact(section: Int, key: String) -> Vsl1Record? {
        let (secOff, count) = sectionBounds(section)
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

    private func lookupExactBytes(secOff: Int, count: Int, target: UnsafeBufferPointer<UInt8>) -> Vsl1Record? {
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
                        return decodeRecord(raw, at: recOff)
                    }
                }
            }
            return nil
        }
    }

    public func lookupWithStages(section: Int, env: SlangNormalizedEnvelope) -> Vsl1Record? {
        guard !env.coreNorm.isEmpty else { return nil }
        for cand in SlangNormalizer.elongationCandidates(env.coreNorm) {
            if env.polarity == "question" {
                if let rec = lookupExact(section: section, key: cand + "?") { return rec }
            } else if env.polarity == "exclamation" {
                if let rec = lookupExact(section: section, key: cand + "!") { return rec }
            }
            if let rec = lookupExact(section: section, key: cand) { return rec }
        }
        return nil
    }

    /// Sec 1 whole-utterance lookup (exact polarity -> neutral -> elongation -> baked folded alias).
    public func lookupWholeUtterance(
        text: String,
        lang overrideLang: String? = nil
    ) -> (record: Vsl1Record, envelope: SlangNormalizedEnvelope)? {
        let env = SlangNormalizer.normalizeForLookup(text, lang: overrideLang ?? self.lang)
        guard let rec = lookupWithStages(section: 1, env: env) else { return nil }
        return (rec, env)
    }

    /// Sec 3 English-to-local lookup, optionally preserving an explicit polarity hint from Sec 1.
    public func lookupEnglishToLocal(
        enText: String,
        polarity: String? = nil
    ) -> (record: Vsl1Record, envelope: SlangNormalizedEnvelope)? {
        let rawEnv = SlangNormalizer.normalizeForLookup(enText, lang: "en")
        let env: SlangNormalizedEnvelope
        if let polarity, polarity != rawEnv.polarity {
            env = SlangNormalizedEnvelope(
                original: rawEnv.original,
                leadingWs: rawEnv.leadingWs,
                trailingWs: rawEnv.trailingWs,
                leadingLaughter: rawEnv.leadingLaughter,
                leadingPunct: rawEnv.leadingPunct,
                coreRaw: rawEnv.coreRaw,
                coreNorm: rawEnv.coreNorm,
                trailingPunct: rawEnv.trailingPunct,
                trailingEmoji: rawEnv.trailingEmoji,
                polarity: polarity,
                wasCapitalized: rawEnv.wasCapitalized
            )
        } else {
            env = rawEnv
        }
        guard let rec = lookupWithStages(section: 3, env: env) else { return nil }
        return (rec, env)
    }

    /// Sec 2 unambiguous shorthand & clause-opener rewrites pre-NMT (preserves laughter tokens).
    public func applyShorthandRewrites(
        text: String,
        lang overrideLang: String? = nil
    ) -> (rewritten: String, matched: [Vsl1Record]) {
        guard sec2.count > 0 else { return (text, []) }
        let srcLang = overrideLang ?? self.lang
        let scalars = Array(text.unicodeScalars)
        let n = scalars.count
        var lEnd = 0
        while lEnd < n && SlangNormalizer.isWhitespace(scalars[lEnd]) { lEnd += 1 }
        var rStart = n
        while rStart > lEnd && SlangNormalizer.isWhitespace(scalars[rStart - 1]) { rStart -= 1 }
        let trimmed = Array(scalars[lEnd..<rStart])
        let (bodyScalars, emojiScalars) = SlangNormalizer.peelTrailingEmoji(trimmed)
        let (leadPunct, coreScalars, trailPunct, polarity) = SlangNormalizer.peelPunctuationPolarity(bodyScalars)
        guard !coreScalars.isEmpty else { return (text, []) }

        let env = SlangNormalizedEnvelope(
            original: text,
            leadingWs: String(String.UnicodeScalarView(scalars[..<lEnd])),
            trailingWs: String(String.UnicodeScalarView(scalars[rStart...])),
            leadingLaughter: "",
            leadingPunct: String(String.UnicodeScalarView(leadPunct)),
            coreRaw: String(String.UnicodeScalarView(coreScalars)),
            coreNorm: "",
            trailingPunct: String(String.UnicodeScalarView(trailPunct)),
            trailingEmoji: String(String.UnicodeScalarView(emojiScalars)),
            polarity: polarity,
            wasCapitalized: SlangNormalizer.detectCapitalization(coreScalars)
        )

        let spans = Self.tokenSpans(in: coreScalars)
        guard !spans.isEmpty else { return (text, []) }

        var matched: [Vsl1Record] = []
        var prefixOut = ""
        var startIdx = 0
        var coreRestStart = 0
        if spans.count >= 2 {
            for tokCount in stride(from: min(6, spans.count), through: 2, by: -1) {
                if spans[..<tokCount].contains(where: { Self.isEmbeddedInIdentifierOrURL($0, in: coreScalars) }) {
                    continue
                }
                let endPos = spans[tokCount - 1].upperBound
                let candRaw = String(String.UnicodeScalarView(coreScalars[..<endPos]))
                let candNorm = SlangNormalizer.foldScript(
                    SlangNormalizer.unifyQuotesAndLower(candRaw, lang: srcLang)
                )
                if let rec = lookupExact(section: 2, key: candNorm) {
                    prefixOut = rec.canon.isEmpty ? rec.primary : rec.canon
                    matched.append(rec)
                    startIdx = tokCount
                    coreRestStart = endPos
                    break
                }
            }
        }

        var out = prefixOut
        var cursor = coreRestStart
        for idx in startIdx..<spans.count {
            let sp = spans[idx]
            if sp.lowerBound > cursor {
                out.append(contentsOf: String(String.UnicodeScalarView(coreScalars[cursor..<sp.lowerBound])))
            }
            let tokRaw = String(String.UnicodeScalarView(coreScalars[sp]))
            let tokNorm = SlangNormalizer.foldScript(
                SlangNormalizer.unifyQuotesAndLower(tokRaw, lang: srcLang)
            )
            if !Self.isEmbeddedInIdentifierOrURL(sp, in: coreScalars),
                let rec = lookupExact(section: 2, key: tokNorm), (!rec.isClauseOpenerOnly || idx == 0)
            {
                out.append(contentsOf: rec.canon.isEmpty ? rec.primary : rec.canon)
                matched.append(rec)
            } else {
                out.append(contentsOf: tokRaw)
            }
            cursor = sp.upperBound
        }
        if cursor < coreScalars.count {
            out.append(contentsOf: String(String.UnicodeScalarView(coreScalars[cursor...])))
        }
        guard !matched.isEmpty else { return (text, []) }
        let final = SlangNormalizer.reattachEnvelope(env, replacement: out, targetLang: srcLang, keepLeadingPunct: true)
        return (final, matched)
    }

    // MARK: - Low-Level Decoding

    private static let tokenBoundaryScalars: Set<UInt32> = [
        0x2C, 0x2E, 0x3B, 0x3A, 0x21, 0x3F, 0xBF, 0xA1, 0x28, 0x29, 0x5B, 0x5D, 0x7B, 0x7D,
        0x22, 0x27, 0xAB, 0xBB, 0x201C, 0x201D, 0x2018, 0x2019, 0x2014, 0x2013, 0x2026,
        0x061F, 0xFF1F, 0xFF01
    ]

    private static func isEmbeddedInIdentifierOrURL(_ span: Range<Int>, in scalars: [Unicode.Scalar]) -> Bool {
        let start = span.lowerBound
        let end = span.upperBound
        // Preceded by '.', '/', '@', '_', or '-' attached to a non-whitespace scalar.
        if start >= 2, !SlangNormalizer.isWhitespace(scalars[start - 2]) {
            let prev = scalars[start - 1].value
            if prev == 0x2E || prev == 0x2F || prev == 0x40 || prev == 0x5F || prev == 0x2D {
                return true
            }
        }
        // Followed by '.' + non-whitespace (e.g. ntp.org, mdr.de, idk.com).
        if end + 1 < scalars.count, scalars[end].value == 0x2E,
            !SlangNormalizer.isWhitespace(scalars[end + 1])
        {
            return true
        }
        // Followed by '://'.
        if end + 2 < scalars.count,
            scalars[end].value == 0x3A,
            scalars[end + 1].value == 0x2F,
            scalars[end + 2].value == 0x2F
        {
            return true
        }
        // Followed by '@' or '/' attached to a non-whitespace scalar.
        if end + 1 < scalars.count, !SlangNormalizer.isWhitespace(scalars[end + 1]) {
            let next = scalars[end].value
            if next == 0x40 || next == 0x2F {
                return true
            }
        }
        return false
    }

    private static func tokenSpans(in scalars: [Unicode.Scalar]) -> [Range<Int>] {
        var spans: [Range<Int>] = []
        var i = 0
        while i < scalars.count {
            while i < scalars.count
                && (SlangNormalizer.isWhitespace(scalars[i]) || tokenBoundaryScalars.contains(scalars[i].value))
            {
                i += 1
            }
            let start = i
            while i < scalars.count
                && !SlangNormalizer.isWhitespace(scalars[i])
                && !tokenBoundaryScalars.contains(scalars[i].value)
            {
                i += 1
            }
            if i > start { spans.append(start..<i) }
        }
        return spans
    }

    private func decodeRecord(_ raw: UnsafeRawBufferPointer, at recOff: Int) -> Vsl1Record? {
        // Record layout `<QIHHIHHIIHH`: c_len (22) precedes c_off (24).
        let kHash = Self.readU64LE(raw, at: recOff)
        let kOff = Int(Self.readU32LE(raw, at: recOff + 8))
        let kLen = Int(Self.readU16LE(raw, at: recOff + 12))
        let entryFlags = Self.readU16LE(raw, at: recOff + 14)
        let pOff = Int(Self.readU32LE(raw, at: recOff + 16))
        let pLen = Int(Self.readU16LE(raw, at: recOff + 20))
        let cLen = Int(Self.readU16LE(raw, at: recOff + 22))
        let cOff = Int(Self.readU32LE(raw, at: recOff + 24))
        let gOff = Int(Self.readU32LE(raw, at: recOff + 28))
        let gLen = Int(Self.readU16LE(raw, at: recOff + 32))
        guard let key = readString(raw, offset: kOff, length: kLen),
            let primary = readString(raw, offset: pOff, length: pLen),
            let canon = readString(raw, offset: cOff, length: cLen),
            let gloss = readString(raw, offset: gOff, length: gLen)
        else { return nil }
        return Vsl1Record(
            keyHash: kHash, key: key, entryFlags: entryFlags, primary: primary, canon: canon, gloss: gloss)
    }

    private func readString(_ raw: UnsafeRawBufferPointer, offset: Int, length: Int) -> String? {
        if length == 0 { return "" }
        guard offset <= poolBytes, length <= poolBytes - offset else { return nil }
        let start = poolOffset + offset
        return String(bytes: raw[start..<(start + length)], encoding: .utf8)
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

    private static func computeCRC32(_ raw: UnsafeRawBufferPointer, offset: Int) -> UInt32 {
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
