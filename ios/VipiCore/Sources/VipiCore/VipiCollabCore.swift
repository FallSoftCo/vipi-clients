import Foundation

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
            if VipiCollabReducer.scalarSort(lhs, rhs) { return .orderedAscending }
            if VipiCollabReducer.scalarSort(rhs, lhs) { return .orderedDescending }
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

    /// Clamps `raw`'s physical epoch component to `maxEpochMs` and resets `seq = 0` to prevent
    /// far-future HLC poisoning from outranking honest ticks at `maxEpochMs`.
    public static func clampEpoch(_ raw: String, maxEpochMs: Int64) -> String {
        guard let parsed = parse(raw) else { return raw }
        if parsed.epochMs <= maxEpochMs { return parsed.rawValue }
        let clampedEpoch = max(0, maxEpochMs)
        return VipiCollabHLC(epochMs: clampedEpoch, seq: 0, actor: parsed.actor)?.rawValue ?? parsed.rawValue
    }

    /// Generates the next strictly monotonic HLC tick for `actorID`, saturating at `(Int64.max, 9999)`.
    public static func next(nowMs: Int64, last: VipiCollabHLC?, actorID: String) -> VipiCollabHLC {
        let safeNow = max(0, nowMs)
        let tag = actorTag(from: actorID)
        if let last, safeNow <= last.epochMs {
            if last.seq < 9999 {
                return VipiCollabHLC(epochMs: last.epochMs, seq: last.seq + 1, actor: tag)!
            }
            if last.epochMs < Int64.max {
                return VipiCollabHLC(epochMs: last.epochMs + 1, seq: 0, actor: tag)!
            }
            return VipiCollabHLC(epochMs: Int64.max, seq: 9999, actor: tag)!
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

    private static func isDisallowedTitleControl(_ scalar: Unicode.Scalar) -> Bool {
        let value = scalar.value
        return value <= 0x1F || (0x7F...0x9F).contains(value)
            || (0x202A...0x202E).contains(value) || (0x2066...0x2069).contains(value)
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
                !trimmed.unicodeScalars.contains(where: Self.isDisallowedTitleControl)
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

    /// Returns active (non-deleted) items sorted deterministically by fractional `rank`, then `itemID`
    /// in Unicode scalar order.
    public func orderedActiveItems() -> [(id: String, item: CollabItem)] {
        items
            .filter { !$0.value.deleted }
            .sorted { lhs, rhs in
                if lhs.value.rank != rhs.value.rank {
                    return VipiCollabReducer.scalarSort(lhs.value.rank, rhs.value.rank)
                }
                return VipiCollabReducer.scalarSort(lhs.key, rhs.key)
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
