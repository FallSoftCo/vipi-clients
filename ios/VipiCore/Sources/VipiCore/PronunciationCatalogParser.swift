import Foundation

/// Structured validation error codes for `v1/catalog-v1.json`, identical across Swift & Kotlin.
public enum PronunciationCatalogError: Error, Sendable, Equatable, Hashable {
    case payloadTooLarge
    case invalidJSON
    case unsupportedSchemaVersion
    case invalidCdnBaseUrl
    case invalidLanguage
    case duplicateLanguage
    case invalidPackRevision
    case unsafePath
    case invalidSha256
    case invalidSize
    case invalidBucketCount

    public var wireCode: String {
        switch self {
        case .payloadTooLarge: return "payload_too_large"
        case .invalidJSON: return "invalid_json"
        case .unsupportedSchemaVersion: return "unsupported_schema_version"
        case .invalidCdnBaseUrl: return "invalid_cdn_base_url"
        case .invalidLanguage: return "invalid_language"
        case .duplicateLanguage: return "duplicate_language"
        case .invalidPackRevision: return "invalid_pack_revision"
        case .unsafePath: return "unsafe_path"
        case .invalidSha256: return "invalid_sha256"
        case .invalidSize: return "invalid_size"
        case .invalidBucketCount: return "invalid_bucket_count"
        }
    }
}

/// Validated Stage 1 Core Pack specification inside `v1/catalog-v1.json`.
public struct VpackCatalogCorePack: Sendable, Equatable, Hashable {
    public let path: String
    public let bytes: Int64
    public let sha256: String
    public let terms: Int
    public let clips: Int
    public let speakers: Int
    public let headerCrc32c: String?

    public init(
        path: String,
        bytes: Int64,
        sha256: String,
        terms: Int = 0,
        clips: Int = 0,
        speakers: Int = 0,
        headerCrc32c: String? = nil
    ) {
        self.path = path
        self.bytes = bytes
        self.sha256 = sha256
        self.terms = terms
        self.clips = clips
        self.speakers = speakers
        self.headerCrc32c = headerCrc32c
    }
}

/// Validated Stage 2 `k ≈ 100` privacy-bucket specification inside `v1/catalog-v1.json`.
public struct VpackCatalogBuckets: Sendable, Equatable, Hashable {
    public let numBuckets: Int
    public let urlTemplate: String
    public let emittedBuckets: Int?
    public let terms: Int?
    public let clips: Int?
    public let totalBytes: Int64?

    public init(
        numBuckets: Int,
        urlTemplate: String,
        emittedBuckets: Int? = nil,
        terms: Int? = nil,
        clips: Int? = nil,
        totalBytes: Int64? = nil
    ) {
        self.numBuckets = numBuckets
        self.urlTemplate = urlTemplate
        self.emittedBuckets = emittedBuckets
        self.terms = terms
        self.clips = clips
        self.totalBytes = totalBytes
    }

    /// Substitutes a validated lowercase hex bucket ID (`^[0-9a-f]{2,4}$`) into `urlTemplate`.
    public func resolveBucketPath(bucketHex: String) throws -> String {
        let normalized = bucketHex.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard PronunciationCatalogParser.isValidBucketHex(normalized) else {
            throw PronunciationCatalogError.unsafePath
        }
        return try PronunciationCatalogParser.sanitizeRelativePath(
            urlTemplate.replacingOccurrences(of: "{bucket_hex}", with: normalized)
        )
    }
}

/// Validated optional Stage 2 `VBF1` Bloom filter specification inside `v1/catalog-v1.json`.
public struct VpackCatalogBloom: Sendable, Equatable, Hashable {
    public let path: String
    public let bytes: Int64
    public let sha256: String

    public init(path: String, bytes: Int64, sha256: String) {
        self.path = path
        self.bytes = bytes
        self.sha256 = sha256
    }
}

/// Validated per-language manifest entry inside `v1/catalog-v1.json`.
public struct VpackCatalogEntry: Sendable, Equatable, Hashable {
    public let language: String
    public let packRevision: UInt32
    public let corePack: VpackCatalogCorePack
    public let buckets: VpackCatalogBuckets
    public let bloom: VpackCatalogBloom?
    public let notices: String?

    public init(
        language: String,
        packRevision: UInt32,
        corePack: VpackCatalogCorePack,
        buckets: VpackCatalogBuckets,
        bloom: VpackCatalogBloom? = nil,
        notices: String? = nil
    ) {
        self.language = language
        self.packRevision = packRevision
        self.corePack = corePack
        self.buckets = buckets
        self.bloom = bloom
        self.notices = notices
    }
}

/// Validated multi-language `v1/catalog-v1.json` manifest shared across iOS & Android.
public struct VpackCatalogManifest: Sendable, Equatable, Hashable {
    public let schemaVersion: Int
    public let cdnBaseUrl: String
    public let generatedAt: String?
    public let languages: [String: VpackCatalogEntry]
    public let orderedLanguages: [VpackCatalogEntry]
    public let packKind: String?
    public let vpackVersion: Int
    public let sourceId: String?
    public let licenseId: Int?

    public init(
        schemaVersion: Int,
        cdnBaseUrl: String,
        generatedAt: String? = nil,
        languages: [String: VpackCatalogEntry],
        orderedLanguages: [VpackCatalogEntry],
        packKind: String? = nil,
        vpackVersion: Int = Int(VpackReader.formatVersion),
        sourceId: String? = nil,
        licenseId: Int? = nil
    ) {
        self.schemaVersion = schemaVersion
        self.cdnBaseUrl = cdnBaseUrl
        self.generatedAt = generatedAt
        self.languages = languages
        self.orderedLanguages = orderedLanguages
        self.packKind = packKind
        self.vpackVersion = vpackVersion
        self.sourceId = sourceId
        self.licenseId = licenseId
    }

    /// `true` only for disjoint Studio Voice catalogs (`studio_tts`, `.vpack` v2, license 7).
    public var isStudioCatalog: Bool {
        packKind == PronunciationCatalogParser.studioPackKind
            && vpackVersion == Int(VpackReader.studioFormatVersion)
            && licenseId == Int(VpackLicense.studioVoice.rawValue)
    }

    /// `true` only for disjoint Studio Phrases catalogs (`studio-phrases-v1/`, `studio_tts`, `.vpack` v2, license 7).
    public var isStudioPhrasesCatalog: Bool {
        isStudioCatalog
            && !orderedLanguages.isEmpty
            && orderedLanguages.allSatisfy { entry in
                entry.corePack.path.hasPrefix(PronunciationCatalogParser.studioPhrasesPathPrefix)
                    && entry.buckets.urlTemplate.hasPrefix(PronunciationCatalogParser.studioPhrasesPathPrefix)
                    && (entry.bloom == nil
                        || entry.bloom!.path.hasPrefix(PronunciationCatalogParser.studioPhrasesPathPrefix))
            }
    }

    /// Looks up a language entry using canonical primary language subtag (e.g. `"es-MX"` -> `"es"`).
    public func entry(for language: String) -> VpackCatalogEntry? {
        let code = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard PronunciationCatalogParser.isSafeLanguageCode(code) else { return nil }
        return languages[code]
    }
}

/// Pure Swift fail-closed parser & validator for `v1/catalog-v1.json`.
///
/// Security & parity invariants:
/// - Enforces `schema_version == 1` and hard `512 KiB` catalog byte budget.
/// - Decodes via strict `CollabJsonValue` so JSON booleans/floats are never coerced to integers.
/// - Requires `num_buckets` strictly power-of-2 in `1...65536` (prevents `SIGTRAP` traps).
/// - Requires 64-hex `sha256` and strict byte bounds on `core_pack` and optional `bloom`.
/// - Rejects relative paths containing `..`, leading/trailing `/`, schemes, colons, backslashes,
///   queries, fragments, or disallowed characters.
/// - Treats `bloom` as optional (`null` or omitted) and defaults omitted/null `buckets.url_template`
///   to `"v1/{lang}/b/{bucket_hex}.vpack"`.
/// - Ignores unknown extra JSON fields for forward compatibility.
public enum PronunciationCatalogParser: Sendable {
    public static let schemaVersion = 1
    public static let defaultCatalogPath = "v1/catalog-v1.json"
    public static let studioCatalogPath = "studio-v1/catalog-v1.json"
    public static let studioPhrasesCatalogPath = "studio-phrases-v1/catalog-v1.json"
    public static let studioPhrasesPathPrefix = "studio-phrases-v1/"
    public static let studioPackKind = "studio_tts"
    public static let defaultCdnBaseUrl = "https://voices.mambovipi.app"
    public static let studioPhrasesCatalogUrl = "\(defaultCdnBaseUrl)/\(studioPhrasesCatalogPath)"
    public static let maxCatalogBytes = 512 * 1024
    public static let minCorePackBytes: Int64 = 64
    public static let maxCorePackBytes: Int64 = 25_000_000
    public static let minBloomBytes: Int64 = 16
    public static let maxBloomBytes: Int64 = 4 * 1024 * 1024
    public static let maxPackRevision: Int64 = 0xFFFF_FFFF
    public static let maxCountMetadata: Int64 = 10_000_000

    public static func isSafeLanguageCode(_ code: String) -> Bool {
        let bytes = Array(code.utf8)
        guard (2...8).contains(bytes.count) else { return false }
        return bytes.allSatisfy { (0x61...0x7A).contains($0) }
    }

    public static func isValidSha256Hex(_ value: String) -> Bool {
        let bytes = Array(value.utf8)
        guard bytes.count == 64 else { return false }
        return bytes.allSatisfy { (0x30...0x39).contains($0) || (0x61...0x66).contains($0) }
    }

    public static func isValidBucketHex(_ value: String) -> Bool {
        let bytes = Array(value.utf8)
        guard (2...4).contains(bytes.count) else { return false }
        return bytes.allSatisfy { (0x30...0x39).contains($0) || (0x61...0x66).contains($0) }
    }

    public static func isValidBucketCount(_ count: Int) -> Bool {
        VpackBucketKey.isValidBucketCount(count)
    }

    public static func defaultBucketUrlTemplate(language: String) -> String {
        "v1/\(language)/b/{bucket_hex}.vpack"
    }

    public static func parse(_ data: Data, allowLoopbackHTTP: Bool = false) throws -> VpackCatalogManifest {
        guard data.count <= maxCatalogBytes else {
            throw PronunciationCatalogError.payloadTooLarge
        }
        guard !data.isEmpty, String(data: data, encoding: .utf8) != nil else {
            throw PronunciationCatalogError.invalidJSON
        }
        guard let decoded = try? JSONDecoder().decode(CollabJsonValue.self, from: data),
            case .object(let root) = decoded
        else {
            throw PronunciationCatalogError.invalidJSON
        }
        return try parseRootObject(root, allowLoopbackHTTP: allowLoopbackHTTP)
    }

    public static func parse(_ jsonText: String, allowLoopbackHTTP: Bool = false) throws -> VpackCatalogManifest {
        try parse(Data(jsonText.utf8), allowLoopbackHTTP: allowLoopbackHTTP)
    }

    public static func sanitizeRelativePath(_ path: String, allowTemplateBraces: Bool = false) throws -> String {
        let trimmed = path.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
            !trimmed.hasPrefix("/"),
            !trimmed.hasSuffix("/"),
            !trimmed.contains(".."),
            !trimmed.contains("\\"),
            !trimmed.contains("?"),
            !trimmed.contains("#"),
            !trimmed.contains("://"),
            !trimmed.contains("//"),
            !trimmed.contains(":")
        else {
            throw PronunciationCatalogError.unsafePath
        }
        for b in trimmed.utf8 {
            let allowed =
                (0x61...0x7A).contains(b)
                || (0x41...0x5A).contains(b)
                || (0x30...0x39).contains(b)
                || b == 0x2E  // .
                || b == 0x5F  // _
                || b == 0x2D  // -
                || b == 0x2F  // /
                || (allowTemplateBraces && (b == 0x7B || b == 0x7D))
            if !allowed {
                throw PronunciationCatalogError.unsafePath
            }
        }
        let segments = trimmed.split(separator: "/", omittingEmptySubsequences: false)
        for segment in segments {
            if segment.isEmpty || segment == "." || segment == ".." {
                throw PronunciationCatalogError.unsafePath
            }
        }
        return trimmed
    }

    private static func parseRootObject(
        _ root: [String: CollabJsonValue],
        allowLoopbackHTTP: Bool
    ) throws -> VpackCatalogManifest {
        let version = try requireExactInt64(root, key: "schema_version")
        guard version == Int64(schemaVersion) else {
            throw PronunciationCatalogError.unsupportedSchemaVersion
        }

        let cdnBaseUrl = try parseCdnBaseUrl(root["cdn_base_url"], allowLoopbackHTTP: allowLoopbackHTTP)
        let generatedAt = try parseOptionalString(root["generated_at"])
        let packKind = try parseOptionalString(root["pack_kind"])
        let sourceId = try parseOptionalString(root["source_id"])
        let vpackVersion =
            try parseOptionalInt(root["vpack_version"], min: 1, max: 16)
            ?? Int(VpackReader.formatVersion)
        let licenseId = try parseOptionalInt(root["license_id"], min: 0, max: 255)

        guard case .array(let items) = root["languages"] else {
            throw PronunciationCatalogError.invalidJSON
        }

        var byLang: [String: VpackCatalogEntry] = [:]
        byLang.reserveCapacity(items.count)
        var ordered: [VpackCatalogEntry] = []
        ordered.reserveCapacity(items.count)

        for item in items {
            guard case .object(let entryObj) = item else {
                throw PronunciationCatalogError.invalidJSON
            }
            let entry = try parseLanguageEntry(entryObj)
            if byLang[entry.language] != nil {
                throw PronunciationCatalogError.duplicateLanguage
            }
            byLang[entry.language] = entry
            ordered.append(entry)
        }

        return VpackCatalogManifest(
            schemaVersion: schemaVersion,
            cdnBaseUrl: cdnBaseUrl,
            generatedAt: generatedAt,
            languages: byLang,
            orderedLanguages: ordered,
            packKind: packKind,
            vpackVersion: vpackVersion,
            sourceId: sourceId,
            licenseId: licenseId
        )
    }

    private static func parseLanguageEntry(_ obj: [String: CollabJsonValue]) throws -> VpackCatalogEntry {
        let rawLang = try requireString(obj, key: "lang")
        let lang = rawLang.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard isSafeLanguageCode(lang) else {
            throw PronunciationCatalogError.invalidLanguage
        }

        let packRevision: UInt32
        if let rawRev = obj["pack_rev"] {
            switch rawRev {
            case .null:
                packRevision = 1
            case .int(let rev):
                guard rev >= 1 && rev <= maxPackRevision else {
                    throw PronunciationCatalogError.invalidPackRevision
                }
                packRevision = UInt32(rev)
            default:
                throw PronunciationCatalogError.invalidJSON
            }
        } else {
            packRevision = 1
        }

        guard case .object(let coreObj) = obj["core_pack"] else {
            throw PronunciationCatalogError.invalidJSON
        }
        let corePath = try sanitizeRelativePath(try requireString(coreObj, key: "path"))
        let coreBytes = try requireExactInt64(coreObj, key: "bytes")
        guard coreBytes >= minCorePackBytes && coreBytes <= maxCorePackBytes else {
            throw PronunciationCatalogError.invalidSize
        }
        let coreSha = try requireString(coreObj, key: "sha256")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
        guard isValidSha256Hex(coreSha) else {
            throw PronunciationCatalogError.invalidSha256
        }
        let coreSpec = VpackCatalogCorePack(
            path: corePath,
            bytes: coreBytes,
            sha256: coreSha,
            terms: try parseOptionalCountInt(coreObj["terms"]) ?? 0,
            clips: try parseOptionalCountInt(coreObj["clips"]) ?? 0,
            speakers: try parseOptionalCountInt(coreObj["speakers"]) ?? 0,
            headerCrc32c: try parseOptionalString(coreObj["header_crc32c"])
        )

        guard case .object(let bucketsObj) = obj["buckets"] else {
            throw PronunciationCatalogError.invalidJSON
        }
        let numBuckets64 = try requireExactInt64(bucketsObj, key: "num_buckets")
        guard numBuckets64 >= 1 && numBuckets64 <= Int64(VpackBucketKey.maxBucketCount),
            isValidBucketCount(Int(numBuckets64))
        else {
            throw PronunciationCatalogError.invalidBucketCount
        }
        let rawTemplate = try parseOptionalString(bucketsObj["url_template"])
        let urlTemplate: String
        if let rawTemplate {
            let clean = try sanitizeRelativePath(rawTemplate, allowTemplateBraces: true)
            guard clean.contains("{bucket_hex}") else {
                throw PronunciationCatalogError.unsafePath
            }
            _ = try sanitizeRelativePath(clean.replacingOccurrences(of: "{bucket_hex}", with: "00"))
            urlTemplate = clean
        } else {
            urlTemplate = defaultBucketUrlTemplate(language: lang)
        }
        let bucketsSpec = VpackCatalogBuckets(
            numBuckets: Int(numBuckets64),
            urlTemplate: urlTemplate,
            emittedBuckets: try parseOptionalCountInt(bucketsObj["emitted_buckets"]),
            terms: try parseOptionalCountInt(bucketsObj["terms"]),
            clips: try parseOptionalCountInt(bucketsObj["clips"]),
            totalBytes: try parseOptionalNonNegInt64(bucketsObj["total_bytes"])
        )

        let bloomSpec: VpackCatalogBloom?
        if let rawBloom = obj["bloom"] {
            switch rawBloom {
            case .null:
                bloomSpec = nil
            case .object(let bObj):
                let bPath = try sanitizeRelativePath(try requireString(bObj, key: "path"))
                let bBytes = try requireExactInt64(bObj, key: "bytes")
                guard bBytes >= minBloomBytes && bBytes <= maxBloomBytes else {
                    throw PronunciationCatalogError.invalidSize
                }
                let bSha = try requireString(bObj, key: "sha256")
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .lowercased()
                guard isValidSha256Hex(bSha) else {
                    throw PronunciationCatalogError.invalidSha256
                }
                bloomSpec = VpackCatalogBloom(path: bPath, bytes: bBytes, sha256: bSha)
            default:
                throw PronunciationCatalogError.invalidJSON
            }
        } else {
            bloomSpec = nil
        }

        let notices = try parseOptionalString(obj["notices"]).map { try sanitizeRelativePath($0) }

        return VpackCatalogEntry(
            language: lang,
            packRevision: packRevision,
            corePack: coreSpec,
            buckets: bucketsSpec,
            bloom: bloomSpec,
            notices: notices
        )
    }

    private static func parseCdnBaseUrl(
        _ value: CollabJsonValue?,
        allowLoopbackHTTP: Bool
    ) throws -> String {
        let raw: String
        if let value {
            switch value {
            case .null:
                raw = defaultCdnBaseUrl
            case .string(let s):
                raw = s
            default:
                throw PronunciationCatalogError.invalidCdnBaseUrl
            }
        } else {
            raw = defaultCdnBaseUrl
        }
        var trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        guard !trimmed.isEmpty,
            !trimmed.contains("?"),
            !trimmed.contains("#"),
            !trimmed.contains("@"),
            !trimmed.utf8.contains(where: { $0 <= 0x20 || $0 == 0x7F })
        else {
            throw PronunciationCatalogError.invalidCdnBaseUrl
        }
        let lower = trimmed.lowercased()
        let afterScheme: String
        if lower.hasPrefix("https://") {
            afterScheme = String(trimmed.dropFirst("https://".count))
        } else if allowLoopbackHTTP && lower.hasPrefix("http://") {
            let rest = String(trimmed.dropFirst("http://".count))
            let hostPort = String(rest.split(separator: "/", maxSplits: 1).first ?? "")
            let lowerHostPort = hostPort.lowercased()
            let isLoopback =
                hostPort == "127.0.0.1"
                || hostPort.hasPrefix("127.0.0.1:")
                || lowerHostPort == "localhost"
                || lowerHostPort.hasPrefix("localhost:")
                || hostPort == "[::1]"
                || hostPort.hasPrefix("[::1]:")
            guard isLoopback else {
                throw PronunciationCatalogError.invalidCdnBaseUrl
            }
            afterScheme = rest
        } else {
            throw PronunciationCatalogError.invalidCdnBaseUrl
        }
        let host = String(afterScheme.split(separator: "/", maxSplits: 1).first ?? "")
        guard !host.isEmpty && !afterScheme.contains("..") else {
            throw PronunciationCatalogError.invalidCdnBaseUrl
        }
        return trimmed
    }

    private static func requireString(_ obj: [String: CollabJsonValue], key: String) throws -> String {
        guard case .string(let value) = obj[key] else {
            throw PronunciationCatalogError.invalidJSON
        }
        return value
    }

    private static func parseOptionalString(_ value: CollabJsonValue?) throws -> String? {
        guard let value else { return nil }
        switch value {
        case .null: return nil
        case .string(let s): return s
        default: throw PronunciationCatalogError.invalidJSON
        }
    }

    private static func requireExactInt64(_ obj: [String: CollabJsonValue], key: String) throws -> Int64 {
        guard case .int(let value) = obj[key] else {
            throw PronunciationCatalogError.invalidJSON
        }
        return value
    }

    private static func parseOptionalCountInt(_ value: CollabJsonValue?) throws -> Int? {
        guard let value else { return nil }
        switch value {
        case .null: return nil
        case .int(let v):
            guard v >= 0 && v <= maxCountMetadata else {
                throw PronunciationCatalogError.invalidJSON
            }
            return Int(v)
        default:
            throw PronunciationCatalogError.invalidJSON
        }
    }

    private static func parseOptionalInt(
        _ value: CollabJsonValue?,
        min: Int64,
        max: Int64
    ) throws -> Int? {
        guard let value else { return nil }
        switch value {
        case .null: return nil
        case .int(let v):
            guard v >= min && v <= max else {
                throw PronunciationCatalogError.invalidJSON
            }
            return Int(v)
        default:
            throw PronunciationCatalogError.invalidJSON
        }
    }

    private static func parseOptionalNonNegInt64(_ value: CollabJsonValue?) throws -> Int64? {
        guard let value else { return nil }
        switch value {
        case .null: return nil
        case .int(let v):
            guard v >= 0 else {
                throw PronunciationCatalogError.invalidJSON
            }
            return v
        default:
            throw PronunciationCatalogError.invalidJSON
        }
    }
}
