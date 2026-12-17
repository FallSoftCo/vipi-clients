import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// Recursive, strict Swift 6 `Sendable` JSON value used inside `VipiCollab` registers and items.
public enum CollabJsonValue: Equatable, Hashable, Sendable {
    case null
    case bool(Bool)
    case int(Int64)
    case double(Double)
    case string(String)
    case array([CollabJsonValue])
    case object([String: CollabJsonValue])

    public var boolValue: Bool? {
        if case .bool(let value) = self { return value }
        return nil
    }

    public static let maxStringUTF8Bytes = 4_096
    public static let maxArrayCount = 128
    public static let maxObjectKeys = 64
    public static let maxNestingDepth = 6

    public var intValue: Int64? {
        switch self {
        case .int(let value):
            return value
        case .double(let value):
            return Int64(exactly: value)
        default:
            return nil
        }
    }

    public func isValid(depth: Int = 0) -> Bool {
        guard depth <= Self.maxNestingDepth else { return false }
        switch self {
        case .null, .bool, .int:
            return true
        case .double(let value):
            return value.isFinite
        case .string(let value):
            return value.utf8.count <= Self.maxStringUTF8Bytes
        case .array(let elements):
            guard elements.count <= Self.maxArrayCount else { return false }
            return elements.allSatisfy { $0.isValid(depth: depth + 1) }
        case .object(let dict):
            guard dict.count <= Self.maxObjectKeys else { return false }
            return dict.allSatisfy { key, value in
                !key.isEmpty && key.utf8.count <= 64 && value.isValid(depth: depth + 1)
            }
        }
    }

    public var doubleValue: Double? {
        switch self {
        case .double(let value): return value
        case .int(let value): return Double(value)
        default: return nil
        }
    }

    public var stringValue: String? {
        if case .string(let value) = self { return value }
        return nil
    }

    public var arrayValue: [CollabJsonValue]? {
        if case .array(let value) = self { return value }
        return nil
    }

    public var objectValue: [String: CollabJsonValue]? {
        if case .object(let value) = self { return value }
        return nil
    }

    /// Deterministic canonical JSON representation (sorted object keys) for digests and tie-breaking.
    public var canonicalJSONString: String {
        switch self {
        case .null:
            return "null"
        case .bool(let value):
            return value ? "true" : "false"
        case .int(let value):
            return String(value)
        case .double(let value):
            return Self.formatCanonicalDouble(value)
        case .string(let value):
            return Self.escapeJSONString(value)
        case .array(let elements):
            return "[" + elements.map(\.canonicalJSONString).joined(separator: ",") + "]"
        case .object(let dict):
            let pairs = dict.keys.sorted { $0.unicodeScalars.lexicographicallyPrecedes($1.unicodeScalars) }.map { key in
                Self.escapeJSONString(key) + ":" + (dict[key]?.canonicalJSONString ?? "null")
            }
            return "{" + pairs.joined(separator: ",") + "}"
        }
    }

    private static func formatCanonicalDouble(_ value: Double) -> String {
        guard value.isFinite else { return "null" }
        if value == 0 { return "0" }
        if value.rounded(.towardZero) == value, abs(value) < 1e15, let exact = Int64(exactly: value) {
            return String(exact)
        }
        let raw = String(value)
        let plain: String
        if let eIndex = raw.firstIndex(where: { $0 == "e" || $0 == "E" }) {
            let negative = raw.hasPrefix("-")
            let mantissaStart = negative ? raw.index(after: raw.startIndex) : raw.startIndex
            let mantissa = String(raw[mantissaStart..<eIndex])
            let exp = Int(raw[raw.index(after: eIndex)...]) ?? 0
            let parts = mantissa.split(separator: ".", omittingEmptySubsequences: false)
            let intPart = String(parts[0])
            let fracPart = parts.count > 1 ? String(parts[1]) : ""
            let digits = intPart + fracPart
            let decimalPos = intPart.count + exp
            var unsigned: String
            if decimalPos <= 0 {
                unsigned = "0." + String(repeating: "0", count: -decimalPos) + digits
            } else if decimalPos >= digits.count {
                unsigned = digits + String(repeating: "0", count: decimalPos - digits.count)
            } else {
                let splitIdx = digits.index(digits.startIndex, offsetBy: decimalPos)
                unsigned = String(digits[..<splitIdx]) + "." + String(digits[splitIdx...])
            }
            if unsigned.contains(".") {
                while unsigned.last == "0" { unsigned.removeLast() }
                if unsigned.last == "." { unsigned.removeLast() }
            }
            while unsigned.count > 1, unsigned.first == "0",
                unsigned[unsigned.index(after: unsigned.startIndex)] != "."
            {
                unsigned.removeFirst()
            }
            plain = (negative && unsigned != "0") ? ("-" + unsigned) : unsigned
        } else {
            var trimmed = raw
            if trimmed.contains(".") {
                while trimmed.last == "0" { trimmed.removeLast() }
                if trimmed.last == "." { trimmed.removeLast() }
            }
            plain = trimmed == "-0" ? "0" : trimmed
        }
        return plain
    }

    private static func escapeJSONString(_ raw: String) -> String {
        var result = "\""
        result.reserveCapacity(raw.count + 2)
        for scalar in raw.unicodeScalars {
            switch scalar.value {
            case 0x22: result += "\\\""
            case 0x5C: result += "\\\\"
            case 0x08: result += "\\b"
            case 0x0C: result += "\\f"
            case 0x0A: result += "\\n"
            case 0x0D: result += "\\r"
            case 0x09: result += "\\t"
            case 0x00...0x1F:
                result += String(format: "\\u%04x", scalar.value)
            default:
                result.unicodeScalars.append(scalar)
            }
        }
        result += "\""
        return result
    }
}

extension CollabJsonValue: Codable {
    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let boolVal = try? container.decode(Bool.self) {
            self = .bool(boolVal)
        } else if let intVal = try? container.decode(Int64.self) {
            self = .int(intVal)
        } else if let doubleVal = try? container.decode(Double.self), doubleVal.isFinite {
            self = .double(doubleVal)
        } else if let stringVal = try? container.decode(String.self) {
            self = .string(stringVal)
        } else if let arrayVal = try? container.decode([CollabJsonValue].self) {
            self = .array(arrayVal)
        } else if let objectVal = try? container.decode([String: CollabJsonValue].self) {
            self = .object(objectVal)
        } else {
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Unsupported JSON value")
        }
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .null:
            try container.encodeNil()
        case .bool(let value):
            try container.encode(value)
        case .int(let value):
            try container.encode(value)
        case .double(let value):
            if value.isFinite {
                try container.encode(value)
            } else {
                try container.encodeNil()
            }
        case .string(let value):
            try container.encode(value)
        case .array(let value):
            try container.encode(value)
        case .object(let value):
            try container.encode(value)
        }
    }
}

/// Deterministic Hybrid Logical Clock (`"<epoch_ms>-<seq_4d>-<actor_8>"`) matching Android byte-for-byte.
public struct VipiCollabHLC: Equatable, Hashable, Comparable, Sendable, CustomStringConvertible {
    public let epochMs: Int64
    public let seq: Int
    public let actor: String

    public init?(epochMs: Int64, seq: Int, actor: String) {
        let normalizedActor = Self.normalizeActorTag(actor)
        guard epochMs >= 0, (0...9999).contains(seq), let normalizedActor else { return nil }
        self.epochMs = epochMs
        self.seq = seq
        self.actor = normalizedActor
    }

    public var rawValue: String {
        String(format: "%lld-%04d-%@", epochMs, seq, actor)
    }

    public var description: String { rawValue }

    public static func < (lhs: VipiCollabHLC, rhs: VipiCollabHLC) -> Bool {
        if lhs.epochMs != rhs.epochMs { return lhs.epochMs < rhs.epochMs }
        if lhs.seq != rhs.seq { return lhs.seq < rhs.seq }
        return lhs.actor < rhs.actor
    }

    public static func canonicalize(_ raw: String) -> String {
        parse(raw)?.rawValue ?? raw
    }

    public static func parse(_ raw: String) -> VipiCollabHLC? {
        let parts = raw.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 3,
            let epochMs = Int64(parts[0]), epochMs >= 0,
            parts[1].count == 4, parts[1].allSatisfy(\.isASCII), parts[1].allSatisfy(\.isNumber),
            let seq = Int(parts[1]), (0...9999).contains(seq),
            let actor = normalizeActorTag(String(parts[2]))
        else { return nil }
        return VipiCollabHLC(epochMs: epochMs, seq: seq, actor: actor)
    }

    public static func compare(_ lhs: String, _ rhs: String) -> ComparisonResult {
        if lhs == rhs { return .orderedSame }
        switch (parse(lhs), parse(rhs)) {
        case (let left?, let right?):
            if left < right { return .orderedAscending }
            if left > right { return .orderedDescending }
            return .orderedSame
        case (.some, .none):
            return .orderedDescending
        case (.none, .some):
            return .orderedAscending
        case (.none, .none):
            if lhs < rhs { return .orderedAscending }
            if lhs > rhs { return .orderedDescending }
            return .orderedSame
        }
    }

    /// Derives a canonical 8-character lowercase ASCII alphanumeric actor tag from a UUID or actor ID.
    public static func actorTag(from actorID: String) -> String {
        let filtered = actorID.lowercased().unicodeScalars.filter { scalar in
            (scalar.value >= 0x30 && scalar.value <= 0x39) || (scalar.value >= 0x61 && scalar.value <= 0x7A)
        }
        let prefix = String(String.UnicodeScalarView(filtered.prefix(8)))
        if prefix.count == 8 { return prefix }
        return prefix + String(repeating: "0", count: 8 - prefix.count)
    }

    public static func normalizeActorTag(_ raw: String) -> String? {
        let lower = raw.lowercased()
        guard (1...8).contains(lower.count),
            lower.unicodeScalars.allSatisfy({ scalar in
                (scalar.value >= 0x30 && scalar.value <= 0x39) || (scalar.value >= 0x61 && scalar.value <= 0x7A)
            })
        else { return nil }
        return lower
    }

    /// Maximum allowed future clock skew for incoming HLC timestamps (24 hours).
    public static let maxFutureSkewMs: Int64 = 86_400_000

    /// Clamps `raw`'s physical epoch component to `maxEpochMs` to prevent far-future HLC poisoning.
    public static func clampEpoch(_ raw: String, maxEpochMs: Int64) -> String {
        guard let parsed = parse(raw) else { return raw }
        if parsed.epochMs <= maxEpochMs { return parsed.rawValue }
        let clampedEpoch = max(0, maxEpochMs)
        return VipiCollabHLC(epochMs: clampedEpoch, seq: parsed.seq, actor: parsed.actor)?.rawValue ?? parsed.rawValue
    }

    /// Generates the next strictly monotonic HLC tick for `actorID`.
    public static func next(nowMs: Int64, last: VipiCollabHLC?, actorID: String) -> VipiCollabHLC {
        let safeNow = max(0, nowMs)
        let tag = actorTag(from: actorID)
        if let last, safeNow <= last.epochMs {
            if last.seq < 9999 {
                return VipiCollabHLC(epochMs: last.epochMs, seq: last.seq + 1, actor: tag)!
            }
            let nextEpoch = last.epochMs < Int64.max ? last.epochMs + 1 : last.epochMs
            return VipiCollabHLC(epochMs: nextEpoch, seq: 0, actor: tag)!
        }
        return VipiCollabHLC(epochMs: safeNow, seq: 0, actor: tag)!
    }
}

/// Pure base-62 fractional indexing (`0-9`, `A-Z`, `a-z`) for conflict-free item ordering.
public enum FractionalIndex: Sendable {
    public static let maxRankLength = 64
    private static let digits: [Character] = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz")
    private static let base = 62

    public static func initial() -> String { "a0" }

    public static func isValid(_ raw: String) -> Bool {
        guard !raw.isEmpty, raw.count <= maxRankLength else { return false }
        return raw.allSatisfy { digits.contains($0) }
    }

    private static func digitIndex(_ ch: Character) -> Int? {
        digits.firstIndex(of: ch)
    }

    /// Generates a rank strictly greater than `before` (if given) and strictly less than `after` (if given),
    /// always bounded to `maxRankLength` (64) base-62 characters.
    public static func between(_ before: String?, _ after: String?) -> String {
        switch (before, after) {
        case (nil, nil):
            return initial()
        case (let lhs?, nil):
            return generateAfter(lhs)
        case (nil, let rhs?):
            return generateBefore(rhs)
        case (let lhs?, let rhs?):
            guard lhs < rhs else { return generateAfter(lhs) }
            return generateMidpoint(lhs, rhs)
        }
    }

    private static func generateAfter(_ prev: String) -> String {
        let chars = Array(prev.prefix(maxRankLength))
        guard !chars.isEmpty else { return initial() }
        // Increment the last digit if room remains; otherwise append midpoint digit if under max length.
        if let lastIdx = digitIndex(chars[chars.count - 1]), lastIdx < base - 2 {
            var next = chars
            next[next.count - 1] = digits[lastIdx + 1]
            return String(next)
        }
        if chars.count < maxRankLength {
            return String(chars) + String(digits[base / 2])
        }
        // At max length: increment the rightmost digit below 'z' and truncate after it.
        var idx = chars.count - 1
        while idx >= 0 {
            if let val = digitIndex(chars[idx]), val < base - 1 {
                var next = Array(chars[...idx])
                next[idx] = digits[val + 1]
                return String(next)
            }
            idx -= 1
        }
        return String(chars)
    }

    private static func generateBefore(_ next: String) -> String {
        let chars = Array(next.prefix(maxRankLength))
        guard !chars.isEmpty else { return initial() }
        for idx in 0..<chars.count {
            let val = digitIndex(chars[idx]) ?? 0
            if val > 1 {
                let prefix = String(chars.prefix(idx))
                return prefix + String(digits[val / 2])
            }
            if val == 1 {
                let prefix = String(chars.prefix(idx))
                if idx + 2 <= maxRankLength {
                    return prefix + "0" + String(digits[base / 2])
                }
                return prefix + "0"
            }
        }
        // All leading digits are '0' (e.g. "00..." or "0"): drop one trailing '0' so result < next
        // while staying non-empty and <= maxRankLength; for bare "0", "0" is the minimum valid rank.
        if chars.count > 1 {
            return String(repeating: "0", count: chars.count - 1)
        }
        return "0"
    }

    private static func generateMidpoint(_ lhs: String, _ rhs: String) -> String {
        let a = Array(lhs.prefix(maxRankLength))
        let b = Array(rhs.prefix(maxRankLength))
        var result: [Character] = []
        var i = 0
        while result.count < maxRankLength {
            let digitA = i < a.count ? (digitIndex(a[i]) ?? 0) : 0
            let digitB = i < b.count ? (digitIndex(b[i]) ?? base) : base
            if i >= a.count && i < b.count && digitB == 0 {
                return result.isEmpty ? initial() : String(result.prefix(maxRankLength))
            }
            if digitB - digitA > 1 {
                let mid = (digitA + digitB) / 2
                result.append(digits[mid])
                return String(result)
            }
            if digitB - digitA == 1 {
                result.append(digits[digitA])
                // Now rhs is unbounded (base) for all subsequent positions.
                var j = i + 1
                while result.count < maxRankLength {
                    let nextA = j < a.count ? (digitIndex(a[j]) ?? 0) : 0
                    if nextA < base - 1 {
                        let mid = (nextA + base) / 2
                        result.append(digits[max(mid, nextA + 1)])
                        return String(result)
                    }
                    result.append(digits[nextA])
                    j += 1
                }
                return String(result)
            }
            // Equal at this position; continue walking.
            result.append(digits[digitA])
            i += 1
            if i >= a.count && i >= b.count {
                break
            }
        }
        return String(result.prefix(maxRankLength))
    }
}

public enum VipiCollabKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case tabSplit = "tab_split"
    case trip = "trip"
    case checklist = "checklist"
    case availability = "availability"
    case decision = "decision"
}

public enum VipiCollabOp: String, Codable, Equatable, Hashable, Sendable {
    case create = "create"
    case patch = "patch"
    case snapshot = "snapshot"
}

/// LWW scalar register (`{ "v": <json>, "hlc": "..." }`).
public struct CollabRegister: Codable, Equatable, Hashable, Sendable {
    public let v: CollabJsonValue
    public let hlc: String

    public init(v: CollabJsonValue, hlc: String) {
        self.v = v
        self.hlc = VipiCollabHLC.canonicalize(hlc)
    }

    private enum CodingKeys: String, CodingKey {
        case v, hlc
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        v = try c.decode(CollabJsonValue.self, forKey: .v)
        hlc = VipiCollabHLC.canonicalize(try c.decode(String.self, forKey: .hlc))
    }

    public var isValid: Bool {
        VipiCollabHLC.parse(hlc) != nil && v.isValid()
    }
}

/// Fractional-indexed tombstone item (`{ "rank": "...", "deleted": false, "hlc": "...", "data": {...} }`).
public struct CollabItem: Codable, Equatable, Hashable, Sendable {
    public let rank: String
    public let deleted: Bool
    public let hlc: String
    public let data: [String: CollabJsonValue]

    public init(rank: String, deleted: Bool = false, hlc: String, data: [String: CollabJsonValue] = [:]) {
        self.rank = rank
        self.deleted = deleted
        self.hlc = VipiCollabHLC.canonicalize(hlc)
        self.data = data
    }

    public var isValid: Bool {
        FractionalIndex.isValid(rank)
            && VipiCollabHLC.parse(hlc) != nil
            && data.count <= 64
            && data.allSatisfy { key, value in !key.isEmpty && key.utf8.count <= 64 && value.isValid() }
    }

    private enum CodingKeys: String, CodingKey {
        case rank, deleted, hlc, data
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        rank = try c.decode(String.self, forKey: .rank)
        deleted = (try? c.decode(Bool.self, forKey: .deleted)) ?? false
        hlc = VipiCollabHLC.canonicalize(try c.decode(String.self, forKey: .hlc))
        data = (try? c.decode([String: CollabJsonValue].self, forKey: .data)) ?? [:]
    }
}

/// Wire payload carried under `"collab_obj"` in 1:1 `ChatPayload` and Group `GroupCleartext`.
public struct VipiCollabPayload: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let maxTitleLength = 200
    public static let maxFieldsCount = 128
    public static let maxItemsCount = 256
    public static let maxActorsCount = 64
    public static let maxLargeGroupActorsCount = 500
    public static let maxSerializedBytes = 65_536

    public static func maxActorsCount(for kind: VipiCollabKind) -> Int {
        switch kind {
        case .availability, .decision:
            return maxLargeGroupActorsCount
        case .tabSplit, .trip, .checklist:
            return maxActorsCount
        }
    }

    public let version: Int
    public let id: String
    public let kind: VipiCollabKind
    public let op: VipiCollabOp
    public let hlc: String
    public let title: String?
    public let fields: [String: CollabRegister]
    public let items: [String: CollabItem]
    public let actorState: [String: [String: CollabRegister]]
    public let digest: String?

    public init(
        version: Int = VipiCollabPayload.currentVersion,
        id: String,
        kind: VipiCollabKind,
        op: VipiCollabOp,
        hlc: String,
        title: String? = nil,
        fields: [String: CollabRegister] = [:],
        items: [String: CollabItem] = [:],
        actorState: [String: [String: CollabRegister]] = [:],
        digest: String? = nil
    ) {
        self.version = version
        self.id = id.lowercased()
        self.kind = kind
        self.op = op
        self.hlc = VipiCollabHLC.canonicalize(hlc)
        self.title = title
        self.fields = fields
        self.items = items
        self.actorState = actorState
        self.digest = digest?.lowercased()
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case id
        case kind
        case op
        case hlc
        case title
        case fields
        case items
        case actorState = "actor_state"
        case digest
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decode(Int.self, forKey: .version)
        id = try c.decode(String.self, forKey: .id).lowercased()
        kind = try c.decode(VipiCollabKind.self, forKey: .kind)
        op = try c.decode(VipiCollabOp.self, forKey: .op)
        hlc = VipiCollabHLC.canonicalize(try c.decode(String.self, forKey: .hlc))
        title = try c.decodeIfPresent(String.self, forKey: .title)
        fields = (try? c.decode([String: CollabRegister].self, forKey: .fields)) ?? [:]
        items = (try? c.decode([String: CollabItem].self, forKey: .items)) ?? [:]
        actorState = (try? c.decode([String: [String: CollabRegister]].self, forKey: .actorState)) ?? [:]
        digest = try c.decodeIfPresent(String.self, forKey: .digest)?.lowercased()
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(version, forKey: .version)
        try c.encode(id, forKey: .id)
        try c.encode(kind, forKey: .kind)
        try c.encode(op, forKey: .op)
        try c.encode(hlc, forKey: .hlc)
        try c.encode(title ?? "", forKey: .title)
        try c.encode(fields, forKey: .fields)
        try c.encode(items, forKey: .items)
        try c.encode(actorState, forKey: .actorState)
        try c.encodeIfPresent(digest, forKey: .digest)
    }

    public func validated() -> VipiCollabPayload? {
        guard version == Self.currentVersion,
            let uuid = UUID(uuidString: id),
            VipiCollabHLC.parse(hlc) != nil,
            fields.count <= Self.maxFieldsCount,
            items.count <= Self.maxItemsCount,
            actorState.count <= Self.maxActorsCount(for: kind)
        else { return nil }

        let sanitizedTitle: String?
        if let title {
            let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
            guard trimmed.count <= Self.maxTitleLength,
                !trimmed.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) })
            else { return nil }
            sanitizedTitle = trimmed
        } else {
            sanitizedTitle = nil
        }

        if let digest {
            guard digest.count == 8,
                digest.unicodeScalars.allSatisfy({ s in
                    (s.value >= 0x30 && s.value <= 0x39) || (s.value >= 0x61 && s.value <= 0x66)
                })
            else { return nil }
        }

        var cleanFields: [String: CollabRegister] = [:]
        for (key, reg) in fields {
            guard !key.isEmpty, key.count <= 64, reg.isValid else { return nil }
            cleanFields[key] = reg
        }

        var cleanItems: [String: CollabItem] = [:]
        for (itemID, item) in items {
            guard !itemID.isEmpty, itemID.count <= 64, item.isValid else { return nil }
            cleanItems[itemID] = item
        }

        var cleanActors: [String: [String: CollabRegister]] = [:]
        for (actorID, entries) in actorState {
            let normalizedActor = actorID.lowercased()
            guard !normalizedActor.isEmpty, normalizedActor.count <= 64, entries.count <= 64 else { return nil }
            var cleanEntries: [String: CollabRegister] = [:]
            for (key, reg) in entries {
                guard !key.isEmpty, key.count <= 64, reg.isValid else { return nil }
                cleanEntries[key] = reg
            }
            cleanActors[normalizedActor] = cleanEntries
        }

        return VipiCollabPayload(
            version: version,
            id: uuid.uuidString.lowercased(),
            kind: kind,
            op: op,
            hlc: hlc,
            title: sanitizedTitle,
            fields: cleanFields,
            items: cleanItems,
            actorState: cleanActors,
            digest: digest
        )
    }
}

/// Fault-tolerant wire wrapper so malformed or future `collab_obj` JSON never breaks valid messages.
public struct EncodedCollabObject: Codable, Equatable, Sendable {
    public let value: VipiCollabPayload?

    public init(_ payload: VipiCollabPayload) {
        self.value = payload
    }

    public init(from decoder: Decoder) throws {
        self.value = try? VipiCollabPayload(from: decoder)
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Materialized encrypted CRDT object persisted in `MessageVault` under `kind = "collab-object"`.
public struct VipiCollabObject: Codable, Equatable, Hashable, Sendable {
    public let version: Int
    public let id: String
    public let kind: VipiCollabKind
    public var hlc: String
    public var title: String?
    public var fields: [String: CollabRegister]
    public var items: [String: CollabItem]
    public var actorState: [String: [String: CollabRegister]]
    public var digest: String
    public var updatedAtMs: Int64

    public init(
        version: Int = VipiCollabPayload.currentVersion,
        id: String,
        kind: VipiCollabKind,
        hlc: String,
        title: String? = nil,
        fields: [String: CollabRegister] = [:],
        items: [String: CollabItem] = [:],
        actorState: [String: [String: CollabRegister]] = [:],
        digest: String = "",
        updatedAtMs: Int64 = 0
    ) {
        self.version = version
        self.id = id.lowercased()
        self.kind = kind
        self.hlc = VipiCollabHLC.canonicalize(hlc)
        self.title = title
        self.fields = fields
        self.items = items
        self.actorState = actorState
        self.digest = digest
        self.updatedAtMs = updatedAtMs
        if self.digest.isEmpty {
            self.digest = VipiCollabReducer.computeDigest(for: self)
        }
    }

    /// Returns active (non-deleted) items sorted deterministically by fractional `rank`, then `itemID`.
    public func orderedActiveItems() -> [(id: String, item: CollabItem)] {
        items
            .filter { !$0.value.deleted }
            .sorted { lhs, rhs in
                if lhs.value.rank != rhs.value.rank {
                    return lhs.value.rank < rhs.value.rank
                }
                return lhs.key < rhs.key
            }
            .map { (id: $0.key, item: $0.value) }
    }

    /// Exports a full snapshot wire payload with freshly computed 8-hex digest.
    public func toSnapshotPayload(hlc overrideHlc: String? = nil) -> VipiCollabPayload {
        let computed = VipiCollabReducer.computeDigest(for: self)
        return VipiCollabPayload(
            version: version,
            id: id,
            kind: kind,
            op: .snapshot,
            hlc: overrideHlc ?? hlc,
            title: title,
            fields: fields,
            items: items,
            actorState: actorState,
            digest: computed
        )
    }
}

/// Deterministic, commutative, associative, and idempotent CRDT reducer for `VipiCollab`.
public enum VipiCollabReducer: Sendable {
    private static func scalarSort(_ lhs: String, _ rhs: String) -> Bool {
        lhs.unicodeScalars.lexicographicallyPrecedes(rhs.unicodeScalars)
    }

    private static func clampPayloadHLC(_ payload: VipiCollabPayload, nowMs: Int64) -> VipiCollabPayload {
        guard nowMs > 0 else { return payload }
        let (sum, overflow) = nowMs.addingReportingOverflow(VipiCollabHLC.maxFutureSkewMs)
        let maxEpochMs = overflow ? Int64.max : sum
        let clampedHlc = VipiCollabHLC.clampEpoch(payload.hlc, maxEpochMs: maxEpochMs)
        let clampedFields = payload.fields.mapValues { reg in
            CollabRegister(v: reg.v, hlc: VipiCollabHLC.clampEpoch(reg.hlc, maxEpochMs: maxEpochMs))
        }
        let clampedItems = payload.items.mapValues { item in
            CollabItem(
                rank: item.rank,
                deleted: item.deleted,
                hlc: VipiCollabHLC.clampEpoch(item.hlc, maxEpochMs: maxEpochMs),
                data: item.data
            )
        }
        let clampedActors = payload.actorState.mapValues { entries in
            entries.mapValues { reg in
                CollabRegister(v: reg.v, hlc: VipiCollabHLC.clampEpoch(reg.hlc, maxEpochMs: maxEpochMs))
            }
        }
        return VipiCollabPayload(
            version: payload.version,
            id: payload.id,
            kind: payload.kind,
            op: payload.op,
            hlc: clampedHlc,
            title: payload.title,
            fields: clampedFields,
            items: clampedItems,
            actorState: clampedActors,
            digest: payload.digest
        )
    }

    /// Merges an incoming `VipiCollabPayload` into an optional local `VipiCollabObject`.
    /// When `authenticatedSenderID` is provided, `actor_state` ownership is strictly enforced across
    /// ALL ops (`.create`, `.patch`, and `.snapshot`), and `tab_split` creator/creditor field
    /// authority prevents non-creditors from altering totals, shares, currency, or creditor identity.
    public static func merge(
        local: VipiCollabObject?,
        incoming rawIncoming: VipiCollabPayload,
        authenticatedSenderID: String? = nil,
        nowMs: Int64 = 0
    ) -> VipiCollabObject? {
        guard let validated = rawIncoming.validated() else { return local }
        let incoming = clampPayloadHLC(validated, nowMs: nowMs)
        if let local, (local.id != incoming.id || local.kind != incoming.kind) {
            return local
        }

        let normalizedAuthSender = authenticatedSenderID?.lowercased()
        let existingCreditor = local?.fields["creditor_id"]?.v.stringValue?.lowercased()
        if incoming.kind == .tabSplit {
            // Reject PATCH-before-CREATE for tab_split so attackers cannot seed a creditor-less stub.
            if local == nil, incoming.op == .patch {
                return nil
            }
            if local == nil {
                guard let claimedCreditor = incoming.fields["creditor_id"]?.v.stringValue?.lowercased(),
                    UUID(uuidString: claimedCreditor) != nil
                else { return nil }
                if let normalizedAuthSender, claimedCreditor != normalizedAuthSender {
                    return nil
                }
            }
        }
        let nonCreditorTabSplitMutation: Bool = {
            guard incoming.kind == .tabSplit, let normalizedAuthSender else { return false }
            if let existingCreditor {
                return normalizedAuthSender != existingCreditor
            }
            // Initial `.create`/`.snapshot` already verified `claimedCreditor == normalizedAuthSender` above.
            return local != nil
        }()

        let previousHlc = local?.hlc
        var merged =
            local
            ?? VipiCollabObject(
                version: incoming.version,
                id: incoming.id,
                kind: incoming.kind,
                hlc: incoming.hlc,
                title: nil,
                fields: [:],
                items: [:],
                actorState: [:],
                digest: "00000000",
                updatedAtMs: nowMs
            )

        // Advance object-level max HLC.
        if VipiCollabHLC.compare(incoming.hlc, merged.hlc) == .orderedDescending {
            merged.hlc = incoming.hlc
        }

        // LWW title merge unified strictly on `obj.hlc` (matches Android byte-for-byte).
        if !nonCreditorTabSplitMutation, let incomingTitle = incoming.title, !incomingTitle.isEmpty {
            let currentTitle = merged.title ?? ""
            if currentTitle.isEmpty {
                merged.title = incomingTitle
            } else if let previousHlc {
                let cmp = VipiCollabHLC.compare(incoming.hlc, previousHlc)
                if cmp == .orderedDescending
                    || (cmp == .orderedSame && incomingTitle >= currentTitle)
                {
                    merged.title = incomingTitle
                }
            } else {
                merged.title = incomingTitle
            }
        }

        // 1. LWW scalar registers (`fields`) & 2. Fractional-indexed tombstone items (`items`).
        if !nonCreditorTabSplitMutation {
            mergeFieldsAndItems(from: incoming, into: &merged)
        }

        // 3. Conflict-free per-actor registers (`actor_state`) with strict ownership & per-kind cap.
        mergeActorStates(from: incoming, into: &merged, normalizedAuthSender: normalizedAuthSender)

        merged.updatedAtMs = max(merged.updatedAtMs, nowMs)
        merged.digest = computeDigest(for: merged)
        guard let encoded = try? JSONEncoder().encode(merged),
            encoded.count <= VipiCollabPayload.maxSerializedBytes
        else {
            return local
        }
        return merged
    }

    private static func mergeFieldsAndItems(from incoming: VipiCollabPayload, into merged: inout VipiCollabObject) {
        for key in incoming.fields.keys.sorted(by: scalarSort) {
            guard let candidate = incoming.fields[key] else { continue }
            if let existing = merged.fields[key] {
                merged.fields[key] = mergeRegister(existing, candidate)
            } else if merged.fields.count < VipiCollabPayload.maxFieldsCount {
                merged.fields[key] = candidate
            }
        }
        for itemID in incoming.items.keys.sorted(by: scalarSort) {
            guard let candidate = incoming.items[itemID] else { continue }
            if let existing = merged.items[itemID] {
                merged.items[itemID] = mergeItem(existing, candidate)
            } else if merged.items.count < VipiCollabPayload.maxItemsCount {
                merged.items[itemID] = candidate
            }
        }
    }

    private static func mergeActorStates(
        from incoming: VipiCollabPayload,
        into merged: inout VipiCollabObject,
        normalizedAuthSender: String?
    ) {
        let maxActors = VipiCollabPayload.maxActorsCount(for: incoming.kind)
        for actorID in incoming.actorState.keys.sorted(by: scalarSort) {
            guard let incomingEntries = incoming.actorState[actorID] else { continue }
            let normalizedActor = actorID.lowercased()
            if let normalizedAuthSender, normalizedActor != normalizedAuthSender {
                continue
            }
            if merged.actorState[normalizedActor] == nil, merged.actorState.count >= maxActors {
                continue
            }
            var actorMap = merged.actorState[normalizedActor] ?? [:]
            for key in incomingEntries.keys.sorted(by: scalarSort) {
                guard let candidate = incomingEntries[key] else { continue }
                if let existing = actorMap[key] {
                    actorMap[key] = mergeRegister(existing, candidate)
                } else if actorMap.count < 64 {
                    actorMap[key] = candidate
                }
            }
            merged.actorState[normalizedActor] = actorMap
        }
    }

    public static func mergeRegister(_ lhs: CollabRegister, _ rhs: CollabRegister) -> CollabRegister {
        let cmp = VipiCollabHLC.compare(rhs.hlc, lhs.hlc)
        if cmp == .orderedDescending { return rhs }
        if cmp == .orderedAscending { return lhs }
        return rhs.v.canonicalJSONString >= lhs.v.canonicalJSONString ? rhs : lhs
    }

    public static func mergeItem(_ lhs: CollabItem, _ rhs: CollabItem) -> CollabItem {
        let cmp = VipiCollabHLC.compare(rhs.hlc, lhs.hlc)
        if cmp == .orderedDescending { return rhs }
        if cmp == .orderedAscending { return lhs }
        if rhs.deleted != lhs.deleted {
            return rhs.deleted ? rhs : lhs
        }
        if rhs.rank != lhs.rank {
            return rhs.rank > lhs.rank ? rhs : lhs
        }
        let lhsCanon = CollabJsonValue.object(lhs.data).canonicalJSONString
        let rhsCanon = CollabJsonValue.object(rhs.data).canonicalJSONString
        return rhsCanon >= lhsCanon ? rhs : lhs
    }

    /// Computes a deterministic 8-hex-character SHA-256 state digest matching Android `VipiCollabCore.computeDigest`
    /// byte-for-byte over canonical sorted CRDT state.
    public static func computeDigest(for object: VipiCollabObject) -> String {
        var canonical = ""
        canonical.reserveCapacity(256)
        canonical += "v\(object.version)\n"
        canonical += "\(object.id)\n"
        canonical += "\(object.kind.rawValue)\n"
        canonical += "\(object.title ?? "")\n"
        for key in object.fields.keys.sorted(by: scalarSort) {
            if let reg = object.fields[key] {
                let normHlc = VipiCollabHLC.canonicalize(reg.hlc)
                canonical += "F:\(key)=\(normHlc):\(reg.v.canonicalJSONString)\n"
            }
        }
        for itemID in object.items.keys.sorted(by: scalarSort) {
            if let item = object.items[itemID] {
                let dataCanon = CollabJsonValue.object(item.data).canonicalJSONString
                let deletedStr = item.deleted ? "true" : "false"
                let normHlc = VipiCollabHLC.canonicalize(item.hlc)
                canonical += "I:\(itemID)=\(normHlc):\(item.rank):\(deletedStr):\(dataCanon)\n"
            }
        }
        for actorID in object.actorState.keys.sorted(by: scalarSort) {
            if let entries = object.actorState[actorID] {
                for key in entries.keys.sorted(by: scalarSort) {
                    if let reg = entries[key] {
                        let normHlc = VipiCollabHLC.canonicalize(reg.hlc)
                        canonical += "A:\(actorID):\(key)=\(normHlc):\(reg.v.canonicalJSONString)\n"
                    }
                }
            }
        }
        return sha256Prefix8Hex(Data(canonical.utf8))
    }

    /// Builds a validated `VipiCollabPayload` with its computed 8-hex digest.
    public static func makePayload(
        id: String,
        kind: VipiCollabKind,
        op: VipiCollabOp,
        hlc: String,
        title: String? = nil,
        fields: [String: CollabRegister] = [:],
        items: [String: CollabItem] = [:],
        actorState: [String: [String: CollabRegister]] = [:]
    ) -> VipiCollabPayload {
        let tempObject = VipiCollabObject(
            id: id,
            kind: kind,
            hlc: hlc,
            title: title,
            fields: fields,
            items: items,
            actorState: actorState
        )
        return VipiCollabPayload(
            version: VipiCollabPayload.currentVersion,
            id: id,
            kind: kind,
            op: op,
            hlc: hlc,
            title: title,
            fields: fields,
            items: items,
            actorState: actorState,
            digest: computeDigest(for: tempObject)
        )
    }

    private static func sha256Prefix8Hex(_ data: Data) -> String {
        #if canImport(CryptoKit)
        let digest = SHA256.hash(data: data)
        return digest.prefix(4).map { String(format: "%02x", $0) }.joined()
        #else
        return pureSHA256Prefix8Hex(data)
        #endif
    }

    #if !canImport(CryptoKit)
    private static func pureSHA256Prefix8Hex(_ data: Data) -> String {
        let k: [UInt32] = [
            0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
            0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
            0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
            0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
        ]
        var bytes = [UInt8](data)
        let bitLen = UInt64(bytes.count) * 8
        bytes.append(0x80)
        while bytes.count % 64 != 56 { bytes.append(0) }
        for shift in stride(from: 56, through: 0, by: -8) {
            bytes.append(UInt8((bitLen >> UInt64(shift)) & 0xFF))
        }
        var h0: UInt32 = 0x6a09e667
        var h1: UInt32 = 0xbb67ae85
        var h2: UInt32 = 0x3c6ef372
        var h3: UInt32 = 0xa54ff53a
        var h4: UInt32 = 0x510e527f
        var h5: UInt32 = 0x9b05688c
        var h6: UInt32 = 0x1f83d9ab
        var h7: UInt32 = 0x5be0cd19
        func rotr(_ x: UInt32, _ n: UInt32) -> UInt32 { (x >> n) | (x << (32 - n)) }
        for chunkStart in stride(from: 0, to: bytes.count, by: 64) {
            var w = [UInt32](repeating: 0, count: 64)
            for i in 0..<16 {
                let base = chunkStart + i * 4
                w[i] =
                    (UInt32(bytes[base]) << 24) | (UInt32(bytes[base + 1]) << 16)
                    | (UInt32(bytes[base + 2]) << 8) | UInt32(bytes[base + 3])
            }
            for i in 16..<64 {
                let s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3)
                let s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10)
                w[i] = w[i - 16] &+ s0 &+ w[i - 7] &+ s1
            }
            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4
            var f = h5
            var g = h6
            var h = h7
            for i in 0..<64 {
                let s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25)
                let ch = (e & f) ^ ((~e) & g)
                let temp1 = h &+ s1 &+ ch &+ k[i] &+ w[i]
                let s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22)
                let maj = (a & b) ^ (a & c) ^ (b & c)
                let temp2 = s0 &+ maj
                h = g
                g = f
                f = e
                e = d &+ temp1
                d = c
                c = b
                b = a
                a = temp1 &+ temp2
            }
            h0 = h0 &+ a
            h1 = h1 &+ b
            h2 = h2 &+ c
            h3 = h3 &+ d
            h4 = h4 &+ e
            h5 = h5 &+ f
            h6 = h6 &+ g
            h7 = h7 &+ h
        }
        return String(format: "%08x", h0)
    }
    #endif
}
