import CryptoKit
import Foundation

/// Typed outcome for pure-core validation and wire codec operations.
public enum BroadcastCodecResult<T: Sendable>: Sendable {
    case ok(T)
    case err(String)

    public var valueOrNil: T? {
        if case .ok(let v) = self { return v }
        return nil
    }

    public var errorOrNil: String? {
        if case .err(let code) = self { return code }
        return nil
    }
}

/// Strict pure-Swift JSON AST and parser supporting 64 KiB Base64 ciphertexts (`87,384` chars),
/// strict boolean vs integer distinction, duplicate-key rejection, and sorted-key canonical output.
public enum BroadcastJson: Equatable, Hashable, Sendable {
    case null
    case boolVal(Bool)
    case intVal(Int64)
    case doubleVal(Double)
    case strVal(String)
    case arrVal([BroadcastJson])
    case objVal([String: BroadcastJson])

    public static let maxJsonInputBytes = 524_288
    public static let maxStringBytes = 180_000
    public static let maxArrayItems = 1_024
    public static let maxObjectEntries = 1_024
    public static let maxNestingDepth = 24

    public func strictString() -> String? {
        if case .strVal(let s) = self { return s }
        return nil
    }

    public func strictBool() -> Bool? {
        if case .boolVal(let b) = self { return b }
        return nil
    }

    public func strictInt64() -> Int64? {
        if case .intVal(let n) = self { return n }
        return nil
    }

    public func strictInt() -> Int? {
        guard case .intVal(let n) = self,
            n >= Int64(Int32.min) && n <= Int64(Int32.max)
        else {
            return nil
        }
        return Int(n)
    }

    public func toCanonicalJson() -> String {
        switch self {
        case .null:
            return "null"
        case .boolVal(let b):
            return b ? "true" : "false"
        case .intVal(let n):
            return String(n)
        case .doubleVal(let d):
            return d.isFinite ? String(d) : "null"
        case .strVal(let s):
            return Self.escapeJsonString(s)
        case .arrVal(let items):
            return "[" + items.map { $0.toCanonicalJson() }.joined(separator: ",") + "]"
        case .objVal(let map):
            let sortedKeys = map.keys.sorted {
                $0.unicodeScalars.lexicographicallyPrecedes($1.unicodeScalars)
            }
            let pairs = sortedKeys.map { k in
                Self.escapeJsonString(k) + ":" + (map[k]?.toCanonicalJson() ?? "null")
            }
            return "{" + pairs.joined(separator: ",") + "}"
        }
    }

    public static func parse(_ raw: String) -> BroadcastJson? {
        let utf8 = Array(raw.utf8)
        guard !utf8.isEmpty && utf8.count <= maxJsonInputBytes else { return nil }
        var reader = StrictBroadcastJsonReader(bytes: utf8)
        return reader.parseRoot()
    }

    private static func escapeJsonString(_ raw: String) -> String {
        var out = "\""
        out.reserveCapacity(raw.utf8.count + 2)
        for scalar in raw.unicodeScalars {
            switch scalar.value {
            case 0x22: out += "\\\""
            case 0x5C: out += "\\\\"
            case 0x08: out += "\\b"
            case 0x0C: out += "\\f"
            case 0x0A: out += "\\n"
            case 0x0D: out += "\\r"
            case 0x09: out += "\\t"
            case 0x00...0x1F:
                out += String(format: "\\u%04x", scalar.value)
            default:
                out.unicodeScalars.append(scalar)
            }
        }
        out += "\""
        return out
    }
}

private struct StrictBroadcastJsonReader {
    let bytes: [UInt8]
    var pos: Int = 0

    mutating func parseRoot() -> BroadcastJson? {
        guard let v = parseValue(depth: 0) else { return nil }
        skipWs()
        return pos == bytes.count ? v : nil
    }

    mutating func skipWs() {
        while pos < bytes.count {
            let b = bytes[pos]
            if b == 0x20 || b == 0x09 || b == 0x0A || b == 0x0D {
                pos += 1
            } else {
                break
            }
        }
    }

    mutating func parseValue(depth: Int) -> BroadcastJson? {
        guard depth <= BroadcastJson.maxNestingDepth else { return nil }
        skipWs()
        guard pos < bytes.count else { return nil }
        switch bytes[pos] {
        case 0x7B:
            return parseObject(depth: depth + 1)
        case 0x5B:
            return parseArray(depth: depth + 1)
        case 0x22:
            return parseString().map(BroadcastJson.strVal)
        case 0x74:
            return matchLiteral([0x74, 0x72, 0x75, 0x65]) ? .boolVal(true) : nil
        case 0x66:
            return matchLiteral([0x66, 0x61, 0x6C, 0x73, 0x65]) ? .boolVal(false) : nil
        case 0x6E:
            return matchLiteral([0x6E, 0x75, 0x6C, 0x6C]) ? .null : nil
        default:
            return parseNumber()
        }
    }

    mutating func matchLiteral(_ expected: [UInt8]) -> Bool {
        guard pos + expected.count <= bytes.count else { return false }
        for i in 0..<expected.count where bytes[pos + i] != expected[i] {
            return false
        }
        pos += expected.count
        return true
    }

    mutating func parseObject(depth: Int) -> BroadcastJson? {
        pos += 1
        skipWs()
        var map: [String: BroadcastJson] = [:]
        if pos < bytes.count && bytes[pos] == 0x7D {
            pos += 1
            return .objVal(map)
        }
        while pos < bytes.count {
            if map.count >= BroadcastJson.maxObjectEntries { return nil }
            skipWs()
            guard let key = parseString(), map[key] == nil else { return nil }
            skipWs()
            guard pos < bytes.count && bytes[pos] == 0x3A else { return nil }
            pos += 1
            guard let val = parseValue(depth: depth) else { return nil }
            map[key] = val
            skipWs()
            guard pos < bytes.count else { return nil }
            if bytes[pos] == 0x2C {
                pos += 1
            } else if bytes[pos] == 0x7D {
                pos += 1
                return .objVal(map)
            } else {
                return nil
            }
        }
        return nil
    }

    mutating func parseArray(depth: Int) -> BroadcastJson? {
        pos += 1
        skipWs()
        var items: [BroadcastJson] = []
        if pos < bytes.count && bytes[pos] == 0x5D {
            pos += 1
            return .arrVal(items)
        }
        while pos < bytes.count {
            if items.count >= BroadcastJson.maxArrayItems { return nil }
            guard let item = parseValue(depth: depth) else { return nil }
            items.append(item)
            skipWs()
            guard pos < bytes.count else { return nil }
            if bytes[pos] == 0x2C {
                pos += 1
            } else if bytes[pos] == 0x5D {
                pos += 1
                return .arrVal(items)
            } else {
                return nil
            }
        }
        return nil
    }

    mutating func parseString() -> String? {
        guard pos < bytes.count && bytes[pos] == 0x22 else { return nil }
        pos += 1
        var utf16Units: [UInt16] = []
        var rawChunk: [UInt8] = []
        while pos < bytes.count {
            let b = bytes[pos]
            pos += 1
            if b == 0x22 {
                if !flushRawChunk(&rawChunk, into: &utf16Units) { return nil }
                return decodeValidatedUtf16(utf16Units)
            }
            if b == 0x5C {
                if !flushRawChunk(&rawChunk, into: &utf16Units) { return nil }
                if utf16Units.count >= BroadcastJson.maxStringBytes { return nil }
                if !parseEscape(into: &utf16Units) { return nil }
            } else {
                if b < 0x20 { return nil }
                rawChunk.append(b)
                if rawChunk.count + utf16Units.count > BroadcastJson.maxStringBytes * 4 {
                    return nil
                }
            }
        }
        return nil
    }

    private func flushRawChunk(_ chunk: inout [UInt8], into utf16Units: inout [UInt16]) -> Bool {
        if chunk.isEmpty { return true }
        guard let str = String(bytes: chunk, encoding: .utf8) else { return false }
        utf16Units.append(contentsOf: str.utf16)
        chunk.removeAll(keepingCapacity: true)
        return utf16Units.count <= BroadcastJson.maxStringBytes
    }

    private mutating func parseEscape(into utf16Units: inout [UInt16]) -> Bool {
        guard pos < bytes.count else { return false }
        let esc = bytes[pos]
        pos += 1
        switch esc {
        case 0x22, 0x5C, 0x2F:
            utf16Units.append(UInt16(esc))
            return true
        case 0x62:
            utf16Units.append(0x0008)
            return true
        case 0x66:
            utf16Units.append(0x000C)
            return true
        case 0x6E:
            utf16Units.append(0x000A)
            return true
        case 0x72:
            utf16Units.append(0x000D)
            return true
        case 0x74:
            utf16Units.append(0x0009)
            return true
        case 0x75:
            guard pos + 4 <= bytes.count,
                let hexStr = String(bytes: bytes[pos..<(pos + 4)], encoding: .ascii),
                let unit = UInt16(hexStr, radix: 16)
            else {
                return false
            }
            pos += 4
            utf16Units.append(unit)
            return true
        default:
            return false
        }
    }

    private func decodeValidatedUtf16(_ units: [UInt16]) -> String? {
        var idx = 0
        while idx < units.count {
            let u = units[idx]
            if u >= 0xD800 && u <= 0xDBFF {
                guard idx + 1 < units.count else { return nil }
                let low = units[idx + 1]
                guard low >= 0xDC00 && low <= 0xDFFF else { return nil }
                idx += 2
            } else if u >= 0xDC00 && u <= 0xDFFF {
                return nil
            } else {
                idx += 1
            }
        }
        return String(decoding: units, as: UTF16.self)
    }

    private mutating func consumeDigits() -> Int {
        let start = pos
        while pos < bytes.count && bytes[pos] >= 0x30 && bytes[pos] <= 0x39 {
            pos += 1
        }
        return pos - start
    }

    mutating func parseNumber() -> BroadcastJson? {
        let start = pos
        if bytes[pos] == 0x2D { pos += 1 }
        if consumeDigits() == 0 { return nil }
        var isFloat = false
        if pos < bytes.count && bytes[pos] == 0x2E {
            isFloat = true
            pos += 1
            if consumeDigits() == 0 { return nil }
        }
        if pos < bytes.count && (bytes[pos] == 0x65 || bytes[pos] == 0x45) {
            isFloat = true
            pos += 1
            if pos < bytes.count && (bytes[pos] == 0x2B || bytes[pos] == 0x2D) { pos += 1 }
            if consumeDigits() == 0 { return nil }
        }
        guard let token = String(bytes: bytes[start..<pos], encoding: .ascii) else { return nil }
        if isFloat {
            guard let d = Double(token), d.isFinite else { return nil }
            return .doubleVal(d)
        }
        guard let n = Int64(token) else { return nil }
        return .intVal(n)
    }
}

/// UAX #29 extended grapheme cluster counter, deterministic truncator, and single-line sanitizer.
public enum BroadcastGraphemes: Sendable {
    private static func isDisallowedControl(_ v: UInt32) -> Bool {
        if v <= 0x1F && v != 0x0A && v != 0x0D && v != 0x09 { return true }
        if v >= 0x7F && v <= 0x9F { return true }
        if v >= 0x202A && v <= 0x202E { return true }
        if v >= 0x2066 && v <= 0x2069 { return true }
        return false
    }

    public static func count(_ text: String) -> Int {
        text.count
    }

    public static func truncate(_ text: String, maxGraphemes: Int) -> String {
        if maxGraphemes <= 0 || text.isEmpty { return "" }
        if text.count <= maxGraphemes { return text }
        return String(text.prefix(maxGraphemes))
    }

    /// Replaces line breaks and tabs with spaces and strips disallowed control characters
    /// without trimming leading or trailing spaces so live typing preserves spaces between words.
    public static func sanitizeSingleLineDraft(_ raw: String) -> String {
        var scalars: [UnicodeScalar] = []
        scalars.reserveCapacity(raw.unicodeScalars.count)
        var prevCarriageReturn = false
        for sc in raw.unicodeScalars {
            let v = sc.value
            if v == 0x0A && prevCarriageReturn {
                prevCarriageReturn = false
                continue
            }
            prevCarriageReturn = (v == 0x0D)
            if v == 0x0A || v == 0x0D || v == 0x09 {
                scalars.append(" ")
            } else if isDisallowedControl(v) {
                continue
            } else {
                scalars.append(sc)
            }
        }
        var out = String.UnicodeScalarView()
        out.append(contentsOf: scalars)
        return String(out)
    }

    public static func sanitizeSingleLine(_ raw: String) -> String {
        var scalars: [UnicodeScalar] = []
        scalars.reserveCapacity(raw.unicodeScalars.count)
        var prevSpace = false
        for sc in raw.unicodeScalars {
            let v = sc.value
            if isDisallowedControl(v) { continue }
            let isWs =
                v == 0x0A || v == 0x0D || v == 0x09 || sc.properties.isWhitespace
            if isWs {
                if !prevSpace && !scalars.isEmpty {
                    scalars.append(" ")
                    prevSpace = true
                }
            } else {
                scalars.append(sc)
                prevSpace = false
            }
        }
        if scalars.last == " " {
            scalars.removeLast()
        }
        var out = String.UnicodeScalarView()
        out.append(contentsOf: scalars)
        return String(out)
    }
}

/// Canonical protocol constants, domain-separated `distributionHash` matching `vipi-backend`
/// (`723bb874`), TTL clamping, and strict Base64 / ISO-8601 helpers.
public enum BroadcastsPolicy: Sendable {
    public static let schemaVersion = 1
    public static let distributionHashDomainPrefix = "vipi-broadcast-dist-v1\0"
    public static let minTtlSeconds = 60
    public static let maxTtlSeconds = 86_400
    public static let defaultTtlSeconds = 86_400
    public static let maxWireRawTtlSeconds = 31_536_000
    public static let minCiphertextBytes = 32
    public static let maxCiphertextBytes = 65_536
    public static let minSealedHeaderBytes = 32
    public static let maxSealedHeaderBytes = 4_096
    public static let minCircleSlot = 0
    public static let maxCircleSlot = 63
    public static let maxDistributionIdLen = 128
    public static let maxKindSlugLen = 32
    public static let maxRecipients = 128
    public static let maxFetchLimit = 100
    public static let defaultFetchLimit = 50
    public static let maxAckBatch = 100
    public static let maxCursorLen = 512

    public static let minBroadcastTtlMs: Int64 = 60_000
    public static let maxBroadcastTtlMs: Int64 = 86_400_000
    public static let maxStatusNoteGraphemes = 60
    public static let maxCaptionGraphemes = 280
    public static let maxVoiceTranscriptGraphemes = 160
    public static let maxVoicePostcardDurationMs: Int64 = 60_000
    public static let maxVoiceWaveformSamples = 96
    public static let maxDmReplyStubBytes = 8_192

    public static let morningStartMin = 300
    public static let morningEndMin = 690
    public static let goodnightStartMin = 1_200
    public static let goodnightEndMin = 120
    public static let crossTzMinDeltaSeconds = 7_200
    public static let crossTzMaxAgeMs: Int64 = 21_600_000

    public static let horizonFreshMaxAgeMs: Int64 = 3_600_000
    public static let horizonWarmMaxAgeMs: Int64 = 21_600_000
    public static let horizonTopOrbLimit = 3

    public static let defaultWidgetItems = 4
    public static let maxWidgetItems = 8

    public static let maxParcelCards = 3
    public static let maxParcelCardSeconds = 60
    public static let maxParcelTotalSeconds = 60

    public static let ritualMilestones: [Int] = [10, 30, 100, 365]

    public static let localVaultKinds: Set<String> = [
        "broadcast-payload",
        "broadcast-circle-key",
        "ritual-keepsake",
        "broadcast-widget-snapshot",
        "parcel-unwrap-state"
    ]

    private static let hexDigits: [UInt8] = Array("0123456789abcdef".utf8)
    private static let senderLeakKeys: Set<String> = ["sender_id", "sender_device_id"]

    public static func sha256Hex(_ data: Data) -> String {
        let digest = SHA256.hash(data: data)
        var out: [UInt8] = []
        out.reserveCapacity(64)
        for b in digest {
            out.append(hexDigits[Int(b >> 4)])
            out.append(hexDigits[Int(b & 0x0F)])
        }
        return String(decoding: out, as: UTF8.self)
    }

    public static func sha256Hex(_ utf8Text: String) -> String {
        sha256Hex(Data(utf8Text.utf8))
    }

    /// Computes the exact `vipi-backend` (`723bb874`) `hash_distribution_id` 64-hex SHA-256 digest:
    /// `SHA-256("vipi-broadcast-dist-v1\0" + ("dist:<id>" | "slot:<slot>" | "default"))`.
    public static func distributionHash(
        distributionId: String?,
        circleSlot: Int? = nil
    ) -> String {
        let token: String
        if let distributionId {
            token = "dist:\(distributionId)"
        } else if let circleSlot {
            token = "slot:\(circleSlot)"
        } else {
            token = "default"
        }
        return sha256Hex(distributionHashDomainPrefix + token)
    }

    /// Clamps valid requested `ttlSeconds` (`1..31,536,000`) strictly into `[60, 86_400]`.
    public static func clampTtlSeconds(_ ttlSeconds: Int) -> Int? {
        guard ttlSeconds >= 1 && ttlSeconds <= maxWireRawTtlSeconds else { return nil }
        return min(maxTtlSeconds, max(minTtlSeconds, ttlSeconds))
    }

    public static func isValidKindSlug(_ raw: String) -> Bool {
        let bytes = Array(raw.utf8)
        guard let first = bytes.first, bytes.count <= maxKindSlugLen else { return false }
        guard first >= 0x61 && first <= 0x7A else { return false }
        return bytes.dropFirst().allSatisfy { b in
            (b >= 0x61 && b <= 0x7A) || (b >= 0x30 && b <= 0x39) || b == 0x5F
        }
    }

    public static func isValidDistributionId(_ raw: String) -> Bool {
        let bytes = Array(raw.utf8)
        guard !bytes.isEmpty && bytes.count <= maxDistributionIdLen else { return false }
        return bytes.allSatisfy { b in
            (b >= 0x41 && b <= 0x5A)
                || (b >= 0x61 && b <= 0x7A)
                || (b >= 0x30 && b <= 0x39)
                || b == 0x5F
                || b == 0x2E
                || b == 0x3A
                || b == 0x2D
        }
    }

    public static func isValidSha256Hex(_ raw: String) -> Bool {
        let bytes = Array(raw.utf8)
        return bytes.count == 64
            && bytes.allSatisfy { ($0 >= 0x30 && $0 <= 0x39) || ($0 >= 0x61 && $0 <= 0x66) }
    }

    public static func canonicalUuid(_ raw: String?) -> String? {
        guard let raw, raw.utf8.count == 36, let u = UUID(uuidString: raw) else { return nil }
        let lower = u.uuidString.lowercased()
        return raw.lowercased() == lower ? lower : nil
    }

    public static func isSenderLeakKey(_ key: String) -> Bool {
        senderLeakKeys.contains(key.lowercased())
    }

    public static func decodeStrictBase64(_ raw: String) -> Data? {
        let bytes = Array(raw.utf8)
        guard !bytes.isEmpty && bytes.count % 4 == 0 else { return nil }
        for (i, b) in bytes.enumerated() {
            let isB64 =
                (b >= 0x41 && b <= 0x5A)
                || (b >= 0x61 && b <= 0x7A)
                || (b >= 0x30 && b <= 0x39)
                || b == 0x2B
                || b == 0x2F
                || (b == 0x3D && i >= bytes.count - 2)
            if !isB64 { return nil }
        }
        if bytes[bytes.count - 2] == 0x3D && bytes[bytes.count - 1] != 0x3D { return nil }
        guard let decoded = Data(base64Encoded: raw),
            decoded.base64EncodedString() == raw
        else {
            return nil
        }
        return decoded
    }

    public static func encodeBase64(_ data: Data) -> String {
        data.base64EncodedString()
    }

    public static func parseIsoTimestampMs(_ raw: String) -> Int64? {
        guard !raw.isEmpty && raw.utf8.count <= 64 else { return nil }
        return parseRfc3339Ms(raw)
    }

    private static func parseRfc3339Ms(_ raw: String) -> Int64? {
        let chars = Array(raw.utf8)
        guard chars.count >= 20,
            chars[4] == 0x2D, chars[7] == 0x2D,
            chars[10] == 0x54 || chars[10] == 0x74,
            chars[13] == 0x3A, chars[16] == 0x3A
        else {
            return nil
        }
        guard let year = parseFixedInt(chars, 0, 4),
            let month = parseFixedInt(chars, 5, 2),
            let day = parseFixedInt(chars, 8, 2),
            let hour = parseFixedInt(chars, 11, 2),
            let minute = parseFixedInt(chars, 14, 2),
            let second = parseFixedInt(chars, 17, 2)
        else {
            return nil
        }
        guard (1...12).contains(month), (1...31).contains(day),
            (0...23).contains(hour), (0...59).contains(minute), (0...59).contains(second)
        else {
            return nil
        }
        var idx = 19
        var millis: Int64 = 0
        if idx < chars.count && chars[idx] == 0x2E {
            idx += 1
            let fracStart = idx
            while idx < chars.count && chars[idx] >= 0x30 && chars[idx] <= 0x39 { idx += 1 }
            let fracLen = idx - fracStart
            if fracLen == 0 || fracLen > 9 { return nil }
            var scale = 100
            for i in 0..<min(3, fracLen) {
                millis += Int64(chars[fracStart + i] - 0x30) * Int64(scale)
                scale /= 10
            }
        }
        guard let offsetSec = parseTzOffsetSeconds(chars, from: idx) else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let comps = DateComponents(
            year: year, month: month, day: day, hour: hour, minute: minute, second: second
        )
        guard let date = cal.date(from: comps) else { return nil }
        let check = cal.dateComponents([.year, .month, .day], from: date)
        guard check.year == year && check.month == month && check.day == day else { return nil }
        let utcSeconds = Int64(date.timeIntervalSince1970) - Int64(offsetSec)
        return utcSeconds * 1_000 + millis
    }

    private static func parseFixedInt(_ chars: [UInt8], _ start: Int, _ len: Int) -> Int? {
        guard start + len <= chars.count else { return nil }
        var acc = 0
        for i in start..<(start + len) {
            let b = chars[i]
            guard b >= 0x30 && b <= 0x39 else { return nil }
            acc = acc * 10 + Int(b - 0x30)
        }
        return acc
    }

    private static func parseTzOffsetSeconds(_ chars: [UInt8], from idx: Int) -> Int? {
        guard idx < chars.count else { return nil }
        if chars[idx] == 0x5A || chars[idx] == 0x7A {
            return idx + 1 == chars.count ? 0 : nil
        }
        let sign: Int
        if chars[idx] == 0x2B {
            sign = 1
        } else if chars[idx] == 0x2D {
            sign = -1
        } else {
            return nil
        }
        guard idx + 6 == chars.count, chars[idx + 3] == 0x3A,
            let oh = parseFixedInt(chars, idx + 1, 2),
            let om = parseFixedInt(chars, idx + 4, 2),
            oh <= 23 && om <= 59
        else {
            return nil
        }
        return sign * (oh * 3_600 + om * 60)
    }
}
