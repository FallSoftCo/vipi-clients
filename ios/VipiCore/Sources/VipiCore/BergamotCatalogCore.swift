import Foundation

/// A single compressed/decompressed artifact inside a bidirectional Bergamot language pack.
public struct BergamotFileSpec: Codable, Equatable, Sendable {
    public let fileType: String
    public let name: String
    public let path: String
    public let compressedBytes: Int64
    public let compressedSha256: String
    public let decompressedBytes: Int64
    public let decompressedSha256: String

    enum CodingKeys: String, CodingKey {
        case fileType = "file_type"
        case name
        case path
        case compressedBytes = "compressed_bytes"
        case compressedSha256 = "compressed_sha256"
        case decompressedBytes = "decompressed_bytes"
        case decompressedSha256 = "decompressed_sha256"
    }

    public init(
        fileType: String,
        name: String,
        path: String,
        compressedBytes: Int64,
        compressedSha256: String,
        decompressedBytes: Int64,
        decompressedSha256: String
    ) {
        self.fileType = fileType
        self.name = name
        self.path = path
        self.compressedBytes = compressedBytes
        self.compressedSha256 = compressedSha256
        self.decompressedBytes = decompressedBytes
        self.decompressedSha256 = decompressedSha256
    }
}

/// One translation direction (`en -> xx` or `xx -> en`) inside a Bergamot pack.
public struct BergamotDirectionSpec: Codable, Equatable, Sendable {
    public let source: String
    public let target: String
    public let version: String
    public let architecture: String
    public let license: String
    public let files: [BergamotFileSpec]

    public var modelFile: BergamotFileSpec? {
        files.first { $0.fileType == "model" }
    }

    public var lexFile: BergamotFileSpec? {
        files.first { $0.fileType == "lex" }
    }

    public var srcVocabFile: BergamotFileSpec? {
        files.first { $0.fileType == "srcvocab" } ?? files.first { $0.fileType == "vocab" }
    }

    public var trgVocabFile: BergamotFileSpec? {
        files.first { $0.fileType == "trgvocab" } ?? files.first { $0.fileType == "vocab" }
    }

    public init(
        source: String,
        target: String,
        version: String,
        architecture: String,
        license: String,
        files: [BergamotFileSpec]
    ) {
        self.source = source
        self.target = target
        self.version = version
        self.architecture = architecture
        self.license = license
        self.files = files
    }
}

/// Metadata for a bidirectional `en <-> xx` Bergamot translation pack.
public struct BergamotLanguageSpec: Equatable, Sendable {
    public let vipiCode: String
    public let nameEn: String
    public let packName: String
    public let license: String
    public let sourceProvider: String
    public let compressedBytes: Int64
    public let decompressedBytes: Int64
    public let enToXx: BergamotDirectionSpec
    public let xxToEn: BergamotDirectionSpec

    public var allFiles: [BergamotFileSpec] {
        enToXx.files + xxToEn.files
    }

    public func direction(enToXx isEnToXx: Bool) -> BergamotDirectionSpec {
        isEnToXx ? enToXx : xxToEn
    }
}

/// Parsed, strictly validated Bergamot CDN catalog (`models/bergamot/v1/catalog-v1.json`).
public struct BergamotCdnCatalog: Equatable, Sendable {
    public let schema: String
    public let generatedAt: String
    public let cdnBaseUrl: String
    public let cdnPrefix: String
    public let pivotLanguage: String
    public let languageCount: Int
    public let packCount: Int
    public let languages: [String: BergamotLanguageSpec]

    public func language(for code: String) -> BergamotLanguageSpec? {
        languages[RomanizedScriptShield.canonicalBase(code)]
    }
}

public enum BergamotCatalogError: Error, Equatable, Sendable {
    case invalidJSON
    case unsupportedSchema(String)
    case insecureBaseURL
    case invalidPrefix(String)
    case invalidLanguageCode(String)
    case duplicateLanguage(String)
    case invalidDirection(String)
    case invalidFile(String)
}

/// Pure Foundation parser, canonical catalog, and literal/layout guard for Vipi's 64 verified
/// Bergamot languages (56 Mozilla MPL-2.0 packs + 7 Helsinki-NLP OPUS-MT CC-BY-4.0 packs + `en` pivot).
public enum BergamotCatalogParser {
    public static let schema = "vipi-bergamot-cdn-catalog-1"
    public static let defaultCdnBaseUrl = "https://voices.mambovipi.app"
    public static let defaultCdnPrefix = "models/bergamot/v1"
    public static let maxCatalogBytes: Int64 = 2 * 1024 * 1024
    public static let maxCompressedFileBytes: Int64 = 128 * 1024 * 1024
    public static let maxDecompressedFileBytes: Int64 = 160 * 1024 * 1024

    /// Exact 63 non-English canonical Vipi codes with verified bidirectional `en <-> xx` Bergamot packs.
    public static let supportedPackCodes: Set<String> = [
        "af", "ar", "az", "be", "bg", "bn", "bs", "ca", "cs", "cy",
        "da", "de", "el", "eo", "es", "et", "eu", "fa", "fi", "fr",
        "ga", "gl", "gu", "he", "hi", "hr", "ht", "hu", "id", "is",
        "it", "ja", "kn", "ko", "lt", "lv", "mk", "ml", "mr", "ms",
        "mt", "nl", "no", "pl", "pt", "ro", "ru", "sk", "sl", "sq",
        "sr", "sv", "sw", "ta", "te", "th", "tl", "tr", "ug", "uk",
        "ur", "vi", "zh"
    ]

    /// All 64 verified Bergamot languages (63 bidirectional packs + `en` pivot).
    public static let supportedLanguages: Set<String> = supportedPackCodes.union(["en"])

    public static func supportsPair(source: String, target: String) -> Bool {
        let s = RomanizedScriptShield.canonicalBase(source)
        let t = RomanizedScriptShield.canonicalBase(target)
        return s != t && supportedLanguages.contains(s) && supportedLanguages.contains(t)
    }

    public static func requiredPacks(source: String, target: String) -> [String] {
        let s = RomanizedScriptShield.canonicalBase(source)
        let t = RomanizedScriptShield.canonicalBase(target)
        guard s != t, supportedLanguages.contains(s), supportedLanguages.contains(t) else { return [] }
        var needed: [String] = []
        if s != "en" { needed.append(s) }
        if t != "en" && t != s { needed.append(t) }
        return needed
    }

    public static func isValidSha256Hex(_ value: String) -> Bool {
        guard value.count == 64 else { return false }
        return value.utf8.allSatisfy { b in
            (b >= 48 && b <= 57) || (b >= 97 && b <= 102)
        }
    }

    public static func isSafeLanguageCode(_ code: String) -> Bool {
        guard (2...3).contains(code.count) else { return false }
        return code.utf8.allSatisfy { $0 >= 97 && $0 <= 122 }
    }

    public static func isSafeFileName(_ name: String) -> Bool {
        guard !name.isEmpty, name.count <= 128, !name.hasPrefix("."), !name.contains(".."),
            !name.contains("/"), !name.contains("\\")
        else { return false }
        return name.utf8.allSatisfy { b in
            (b >= 48 && b <= 57) || (b >= 65 && b <= 90) || (b >= 97 && b <= 122) || b == 45 || b == 46 || b == 95
        }
    }

    public static func isSafeRelativePath(_ path: String, prefix: String) -> Bool {
        guard path.hasPrefix(prefix + "/"), !path.contains("://"), !path.contains("//"),
            !path.contains(".."), !path.contains("?"), !path.contains("#"), !path.contains("\\"),
            path.hasSuffix(".zst")
        else { return false }
        return path.utf8.allSatisfy { b in b >= 33 && b <= 126 }
    }

    public static func parse(_ data: Data, allowLoopbackHTTP: Bool = false) throws -> BergamotCdnCatalog {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw BergamotCatalogError.invalidJSON
        }
        guard let schemaValue = root["schema"] as? String, schemaValue == schema else {
            throw BergamotCatalogError.unsupportedSchema(String(describing: root["schema"]))
        }
        guard let rawBase = root["cdn_base_url"] as? String else {
            throw BergamotCatalogError.insecureBaseURL
        }
        let baseStr = rawBase.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(
            in: CharacterSet(charactersIn: "/"))
        guard let baseURL = URL(string: baseStr), isAllowedBaseURL(baseURL, allowLoopbackHTTP: allowLoopbackHTTP)
        else {
            throw BergamotCatalogError.insecureBaseURL
        }
        guard let prefix = root["cdn_prefix"] as? String, prefix == defaultCdnPrefix else {
            throw BergamotCatalogError.invalidPrefix(String(describing: root["cdn_prefix"]))
        }
        let pivot = (root["pivot_language"] as? String) ?? "en"
        guard pivot == "en" else {
            throw BergamotCatalogError.invalidLanguageCode(pivot)
        }
        let generatedAt = (root["generated_at"] as? String) ?? ""
        guard let langArray = root["languages"] as? [[String: Any]], !langArray.isEmpty else {
            throw BergamotCatalogError.invalidJSON
        }

        var map: [String: BergamotLanguageSpec] = [:]
        map.reserveCapacity(langArray.count)
        for item in langArray {
            let spec = try parseLanguage(item, prefix: prefix)
            if map[spec.vipiCode] != nil {
                throw BergamotCatalogError.duplicateLanguage(spec.vipiCode)
            }
            map[spec.vipiCode] = spec
        }
        return BergamotCdnCatalog(
            schema: schemaValue,
            generatedAt: generatedAt,
            cdnBaseUrl: baseStr,
            cdnPrefix: prefix,
            pivotLanguage: pivot,
            languageCount: map.count + 1,
            packCount: map.count,
            languages: map
        )
    }

    private static func isAllowedBaseURL(_ url: URL, allowLoopbackHTTP: Bool) -> Bool {
        guard let scheme = url.scheme?.lowercased(), let host = url.host?.lowercased(), !host.isEmpty,
            url.user == nil, url.password == nil
        else { return false }
        if scheme == "https" { return true }
        if allowLoopbackHTTP && scheme == "http" {
            return host == "127.0.0.1" || host == "localhost" || host == "::1"
        }
        return false
    }

    private static func parseLanguage(_ item: [String: Any], prefix: String) throws -> BergamotLanguageSpec {
        guard let rawCode = item["vipi_code"] as? String else {
            throw BergamotCatalogError.invalidLanguageCode("")
        }
        let code = rawCode.lowercased()
        guard isSafeLanguageCode(code), code != "en" else {
            throw BergamotCatalogError.invalidLanguageCode(rawCode)
        }
        guard let nameEn = item["name_en"] as? String, !nameEn.isEmpty,
            let packName = item["pack_name"] as? String, !packName.isEmpty,
            let license = item["license"] as? String, !license.isEmpty,
            let dirs = item["directions"] as? [String: Any],
            let enToXxObj = dirs["en_to_xx"] as? [String: Any],
            let xxToEnObj = dirs["xx_to_en"] as? [String: Any]
        else {
            throw BergamotCatalogError.invalidDirection(code)
        }
        let enToXx = try parseDirection(enToXxObj, expectedSource: "en", expectedTarget: code, prefix: prefix)
        let xxToEn = try parseDirection(xxToEnObj, expectedSource: code, expectedTarget: "en", prefix: prefix)
        let compBytes = (enToXx.files + xxToEn.files).reduce(Int64(0)) { $0 + $1.compressedBytes }
        let rawBytes = (enToXx.files + xxToEn.files).reduce(Int64(0)) { $0 + $1.decompressedBytes }
        let provider = (item["source_provider"] as? String) ?? license
        return BergamotLanguageSpec(
            vipiCode: code,
            nameEn: nameEn,
            packName: packName,
            license: license,
            sourceProvider: provider,
            compressedBytes: compBytes,
            decompressedBytes: rawBytes,
            enToXx: enToXx,
            xxToEn: xxToEn
        )
    }

    private static func parseDirection(
        _ obj: [String: Any],
        expectedSource: String,
        expectedTarget: String,
        prefix: String
    ) throws -> BergamotDirectionSpec {
        guard let rawSrc = obj["source"] as? String,
            let rawDst = obj["target"] as? String,
            RomanizedScriptShield.canonicalBase(rawSrc) == expectedSource,
            RomanizedScriptShield.canonicalBase(rawDst) == expectedTarget,
            let version = obj["version"] as? String, !version.isEmpty,
            let arch = obj["architecture"] as? String, !arch.isEmpty,
            let rawFiles = obj["files"] as? [[String: Any]], !rawFiles.isEmpty
        else {
            throw BergamotCatalogError.invalidDirection("\(expectedSource)->\(expectedTarget)")
        }
        let src = RomanizedScriptShield.canonicalBase(rawSrc)
        let dst = RomanizedScriptShield.canonicalBase(rawDst)
        let license = (obj["license"] as? String) ?? "MPL-2.0"
        var files: [BergamotFileSpec] = []
        files.reserveCapacity(rawFiles.count)
        for fobj in rawFiles {
            files.append(try parseFile(fobj, prefix: prefix))
        }
        let spec = BergamotDirectionSpec(
            source: src,
            target: dst,
            version: version,
            architecture: arch,
            license: license,
            files: files
        )
        guard spec.modelFile != nil, spec.srcVocabFile != nil, spec.trgVocabFile != nil else {
            throw BergamotCatalogError.invalidDirection("\(expectedSource)->\(expectedTarget)")
        }
        return spec
    }

    private static func parseFile(_ obj: [String: Any], prefix: String) throws -> BergamotFileSpec {
        guard let fileType = obj["file_type"] as? String,
            ["model", "vocab", "srcvocab", "trgvocab", "lex"].contains(fileType),
            let name = obj["name"] as? String, isSafeFileName(name),
            let path = obj["path"] as? String, isSafeRelativePath(path, prefix: prefix),
            let compBytes = int64Value(obj["compressed_bytes"]),
            compBytes > 0, compBytes <= maxCompressedFileBytes,
            let rawBytes = int64Value(obj["decompressed_bytes"]),
            rawBytes > 0, rawBytes <= maxDecompressedFileBytes,
            let compSha = (obj["compressed_sha256"] as? String)?.lowercased(), isValidSha256Hex(compSha),
            let rawSha = (obj["decompressed_sha256"] as? String)?.lowercased(), isValidSha256Hex(rawSha)
        else {
            throw BergamotCatalogError.invalidFile(String(describing: obj["name"]))
        }
        return BergamotFileSpec(
            fileType: fileType,
            name: name,
            path: path,
            compressedBytes: compBytes,
            compressedSha256: compSha,
            decompressedBytes: rawBytes,
            decompressedSha256: rawSha
        )
    }

    private static func int64Value(_ raw: Any?) -> Int64? {
        if let n = raw as? NSNumber {
            if CFGetTypeID(n) == CFBooleanGetTypeID() { return nil }
            return n.int64Value
        }
        return nil
    }
}

/// Masked placeholder token and original verbatim literal preserved across NMT.
public struct BergamotMaskedPlaceholder: Equatable, Sendable {
    public let token: String
    public let original: String

    public init(token: String, original: String) {
        self.token = token
        self.original = original
    }
}

public struct BergamotMaskedText: Equatable, Sendable {
    public let masked: String
    public let placeholders: [BergamotMaskedPlaceholder]
}

public struct BergamotLineSegment: Equatable, Sendable {
    public let prefixWhitespace: String
    public let core: String
    public let suffixWhitespace: String
    public let lineBreakAfter: String
    public let needsTranslation: Bool
}

/// Protects fenced code blocks, inline code spans, URLs, `@handles`, and multi-line whitespace
/// layout around raw SentencePiece / Marian NMT calls (matching Android's `BergamotTextGuard`).
public enum BergamotTextGuard {
    private static let fencedCodeRegex = try! NSRegularExpression(pattern: #"```[\s\S]*?```"#)
    private static let inlineCodeRegex = try! NSRegularExpression(pattern: #"`[^`\r\n]+`"#)
    private static let urlRegex = try! NSRegularExpression(
        pattern: #"https?://[\x21\x23-\x26\x28-\x3B\x3D\x3F-\x7E]+"#, options: [.caseInsensitive])
    private static let handleRegex = try! NSRegularExpression(pattern: #"(?<![A-Za-z0-9_])@[A-Za-z0-9_]+"#)
    private static let existingTokenRegex = try! NSRegularExpression(
        pattern: #"V(?:COD|URL|USR|TAG)\d+V"#, options: [.caseInsensitive])
    private static let tokenPartsRegex = try! NSRegularExpression(pattern: #"^([A-Z]+)(\d+)([A-Z]+)$"#)
    private static let trailingURLPunct: Set<Character> = [".", ",", "!", "?", ";", ":", ")", "]", "}"]

    public static func maskLiterals(_ text: String) -> BergamotMaskedText {
        var placeholders: [BergamotMaskedPlaceholder] = []
        var usedTokens: Set<String> = []
        let fullRange = NSRange(text.startIndex..<text.endIndex, in: text)
        for match in existingTokenRegex.matches(in: text, range: fullRange) {
            if let r = Range(match.range, in: text) {
                usedTokens.insert(String(text[r]).uppercased())
            }
        }
        var nextIndex: [String: Int] = [:]

        func allocate(prefix: String, original: String) -> String {
            var idx = nextIndex[prefix] ?? 0
            while true {
                let candidate = "\(prefix)\(idx)V"
                idx += 1
                if !usedTokens.contains(candidate) {
                    nextIndex[prefix] = idx
                    usedTokens.insert(candidate)
                    placeholders.append(.init(token: candidate, original: original))
                    return candidate
                }
            }
        }

        func replaceAll(_ input: String, regex: NSRegularExpression, transform: (String) -> String) -> String {
            let matches = regex.matches(in: input, range: NSRange(input.startIndex..<input.endIndex, in: input))
            guard !matches.isEmpty else { return input }
            var out = ""
            out.reserveCapacity(input.count)
            var cursor = input.startIndex
            for match in matches {
                guard let r = Range(match.range, in: input) else { continue }
                out.append(contentsOf: input[cursor..<r.lowerBound])
                out.append(contentsOf: transform(String(input[r])))
                cursor = r.upperBound
            }
            out.append(contentsOf: input[cursor..<input.endIndex])
            return out
        }

        var working = replaceAll(text, regex: fencedCodeRegex) { allocate(prefix: "VCOD", original: $0) }
        working = replaceAll(working, regex: inlineCodeRegex) { allocate(prefix: "VCOD", original: $0) }
        working = replaceAll(working, regex: urlRegex) { raw in
            let (url, trailing) = splitTrailingURLPunctuation(raw)
            if url.count <= "https://".count { return raw }
            return allocate(prefix: "VURL", original: url) + trailing
        }
        working = replaceAll(working, regex: handleRegex) { allocate(prefix: "VUSR", original: $0) }
        return BergamotMaskedText(masked: working, placeholders: placeholders)
    }

    /// Masks URLs, code blocks, and `@handles` around an on-device translation call, skipping
    /// literal-only lines and preserving the original text if a placeholder token is garbled.
    /// Never falls back to translating raw unmasked text.
    public static func translatePreservingLiterals(
        _ text: String,
        isolation: isolated (any Actor)? = #isolation,
        translateSegment: (String) async throws -> String
    ) async throws -> String {
        let masked = maskLiterals(text)
        let segments = splitPreservingLayout(masked.masked, placeholders: masked.placeholders)
        return try await translatePreservingLiterals(
            text, masked: masked, segments: segments, isolation: isolation, translateSegment: translateSegment)
    }

    public static func translatePreservingLiterals(
        _ text: String,
        masked: BergamotMaskedText,
        segments: [BergamotLineSegment],
        isolation: isolated (any Actor)? = #isolation,
        translateSegment: (String) async throws -> String
    ) async throws -> String {
        if segments.allSatisfy({ !$0.needsTranslation }) {
            return text
        }
        var translatedCores: [String] = []
        translatedCores.reserveCapacity(segments.count)
        for seg in segments {
            try Task.checkCancellation()
            if seg.needsTranslation {
                let rawOut = try await translateSegment(seg.core)
                translatedCores.append(rawOut.trimmingCharacters(in: .whitespacesAndNewlines))
            } else {
                translatedCores.append(seg.core)
            }
        }
        let reassembled = reassemble(segments: segments, translatedCores: translatedCores)
        if masked.placeholders.isEmpty {
            return reassembled
        }
        // Preserve original literals safely when a placeholder token is garbled; never translate raw unmasked text.
        return restoreLiterals(reassembled, placeholders: masked.placeholders) ?? text
    }

    public static func splitPreservingLayout(
        _ maskedText: String,
        placeholders: [BergamotMaskedPlaceholder]
    ) -> [BergamotLineSegment] {
        var segments: [BergamotLineSegment] = []
        let tokenSet = Set(placeholders.map(\.token))
        var cursor = maskedText.startIndex
        while true {
            var lineEnd = cursor
            while lineEnd < maskedText.endIndex && maskedText[lineEnd] != "\n" && maskedText[lineEnd] != "\r" {
                lineEnd = maskedText.index(after: lineEnd)
            }
            let line = String(maskedText[cursor..<lineEnd])
            let lineBreak: String
            if lineEnd >= maskedText.endIndex {
                lineBreak = ""
            } else if maskedText[lineEnd] == "\r" {
                let afterCR = maskedText.index(after: lineEnd)
                if afterCR < maskedText.endIndex && maskedText[afterCR] == "\n" {
                    lineBreak = "\r\n"
                } else {
                    lineBreak = "\r"
                }
            } else {
                lineBreak = "\n"
            }

            var lead = line.startIndex
            while lead < line.endIndex && (line[lead] == " " || line[lead] == "\t") {
                lead = line.index(after: lead)
            }
            var trail = line.endIndex
            while trail > lead {
                let prev = line.index(before: trail)
                if line[prev] == " " || line[prev] == "\t" {
                    trail = prev
                } else {
                    break
                }
            }
            let prefix = String(line[..<lead])
            let core = String(line[lead..<trail])
            let suffix = String(line[trail...])
            let needsTranslation = !core.isEmpty && containsTranslatableLetter(core, tokenSet: tokenSet)
            segments.append(
                BergamotLineSegment(
                    prefixWhitespace: prefix,
                    core: core,
                    suffixWhitespace: suffix,
                    lineBreakAfter: lineBreak,
                    needsTranslation: needsTranslation
                ))
            if lineBreak.isEmpty { break }
            cursor = maskedText.index(lineEnd, offsetBy: lineBreak.count)
        }
        return segments
    }

    public static func reassemble(
        segments: [BergamotLineSegment],
        translatedCores: [String]
    ) -> String {
        precondition(segments.count == translatedCores.count)
        var out = ""
        for idx in segments.indices {
            let seg = segments[idx]
            out.append(seg.prefixWhitespace)
            out.append(translatedCores[idx])
            out.append(seg.suffixWhitespace)
            out.append(seg.lineBreakAfter)
        }
        return out
    }

    public static func restoreLiterals(
        _ text: String,
        placeholders: [BergamotMaskedPlaceholder]
    ) -> String? {
        guard !placeholders.isEmpty else { return text }
        var indexed: [String: [Range<String.Index>]] = [:]
        let nsRange = NSRange(text.startIndex..<text.endIndex, in: text)
        for match in existingTokenRegex.matches(in: text, range: nsRange) {
            guard let r = Range(match.range, in: text) else { continue }
            let key = String(text[r]).uppercased()
            indexed[key, default: []].append(r)
        }

        var hits: [(Range<String.Index>, String)] = []
        hits.reserveCapacity(placeholders.count)
        for p in placeholders {
            guard let range = findUniqueToken(in: text, token: p.token, indexed: indexed) else {
                return nil
            }
            hits.append((range, p.original))
        }
        hits.sort { $0.0.lowerBound < $1.0.lowerBound }
        for i in 1..<hits.count where hits[i].0.lowerBound < hits[i - 1].0.upperBound {
            return nil
        }
        var out = ""
        out.reserveCapacity(text.count)
        var cursor = text.startIndex
        for (range, original) in hits {
            out.append(contentsOf: text[cursor..<range.lowerBound])
            out.append(original)
            cursor = range.upperBound
        }
        out.append(contentsOf: text[cursor..<text.endIndex])
        return out
    }

    private static func findUniqueToken(
        in text: String,
        token: String,
        indexed: [String: [Range<String.Index>]]
    ) -> Range<String.Index>? {
        if let candidates = indexed[token.uppercased()] {
            if candidates.count == 1 { return candidates[0] }
            let exact = candidates.filter { String(text[$0]) == token }
            return exact.count == 1 ? exact[0] : nil
        }
        let tokenRange = NSRange(token.startIndex..<token.endIndex, in: token)
        guard let parts = tokenPartsRegex.firstMatch(in: token, range: tokenRange),
            let p1 = Range(parts.range(at: 1), in: token),
            let p2 = Range(parts.range(at: 2), in: token),
            let p3 = Range(parts.range(at: 3), in: token)
        else { return nil }
        let pattern =
            "\\b\(NSRegularExpression.escapedPattern(for: String(token[p1])))\\s*"
            + "\(String(token[p2]))\\s*\(NSRegularExpression.escapedPattern(for: String(token[p3])))\\b"
        guard let loose = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else { return nil }
        let matches = loose.matches(in: text, range: NSRange(text.startIndex..<text.endIndex, in: text))
        guard matches.count == 1, let r = Range(matches[0].range, in: text) else { return nil }
        return r
    }

    private static func splitTrailingURLPunctuation(_ raw: String) -> (String, String) {
        var openP = 0
        var closeP = 0
        var openB = 0
        var closeB = 0
        var openC = 0
        var closeC = 0
        for ch in raw {
            switch ch {
            case "(": openP += 1
            case ")": closeP += 1
            case "[": openB += 1
            case "]": closeB += 1
            case "{": openC += 1
            case "}": closeC += 1
            default: break
            }
        }
        var end = raw.endIndex
        while end > raw.startIndex {
            let prev = raw.index(before: end)
            let ch = raw[prev]
            guard trailingURLPunct.contains(ch) else { break }
            if ch == ")" {
                if openP >= closeP { break }
                closeP -= 1
            } else if ch == "]" {
                if openB >= closeB { break }
                closeB -= 1
            } else if ch == "}" {
                if openC >= closeC { break }
                closeC -= 1
            }
            end = prev
        }
        return (String(raw[..<end]), String(raw[end...]))
    }

    private static func containsTranslatableLetter(_ core: String, tokenSet: Set<String>) -> Bool {
        if tokenSet.isEmpty || !core.contains("V") {
            return core.unicodeScalars.contains { CharacterSet.letters.contains($0) }
        }
        let matches = existingTokenRegex.matches(in: core, range: NSRange(core.startIndex..<core.endIndex, in: core))
        var stripped = ""
        var cursor = core.startIndex
        for match in matches {
            guard let r = Range(match.range, in: core) else { continue }
            stripped.append(contentsOf: core[cursor..<r.lowerBound])
            let val = String(core[r])
            stripped.append(tokenSet.contains(val) ? " " : val)
            cursor = r.upperBound
        }
        stripped.append(contentsOf: core[cursor..<core.endIndex])
        return stripped.unicodeScalars.contains { CharacterSet.letters.contains($0) }
    }
}
