import Foundation

/// User-configured music service preference stored in `"Me"` / Capability Atlas (`Layer 0`).
public enum MusicProviderPreference: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case spotify = "spotify"
    case appleMusic = "apple_music"
    case none = "none"

    public static func fromWire(_ raw: String?) -> MusicProviderPreference {
        guard let raw, let parsed = MusicProviderPreference(rawValue: raw) else { return .none }
        return parsed
    }

    public static func parseStrict(_ raw: String?) -> MusicProviderPreference? {
        guard let raw else { return nil }
        return MusicProviderPreference(rawValue: raw)
    }
}

/// Per-thread media queue partition (`YouTube` is NEVER mixed into `.music`).
public enum MediaQueueKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case music = "music_queue"
    case youtube = "youtube_queue"

    public static func fromWire(_ raw: String?) -> MediaQueueKind? {
        guard let raw else { return nil }
        return MediaQueueKind(rawValue: raw)
    }
}

/// Canonical link provider extracted by `MediaLinkExtractor`.
public enum MediaLinkProvider: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case spotify = "spotify"
    case appleMusic = "apple_music"
    case youtube = "youtube"

    public var queueKind: MediaQueueKind {
        switch self {
        case .spotify, .appleMusic:
            return .music
        case .youtube:
            return .youtube
        }
    }

    public static func fromWire(_ raw: String?) -> MediaLinkProvider? {
        guard let raw else { return nil }
        return MediaLinkProvider(rawValue: raw)
    }
}

/// Deterministic security and structural rejection reasons returned by `MediaLinkExtractor`.
public enum MediaUrlRejectionReason: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case emptyOrOversize = "empty_or_oversize"
    case controlOrWhitespace = "control_or_whitespace"
    case unsafeScheme = "unsafe_scheme"
    case nonHttpsScheme = "non_https_scheme"
    case embeddedCredentials = "embedded_credentials"
    case disallowedPort = "disallowed_port"
    case untrustedHost = "untrusted_host"
    case unsupportedResourceKind = "unsupported_resource_kind"
    case invalidTrackId = "invalid_track_id"
    case missingSongId = "missing_song_id"
    case invalidVideoId = "invalid_video_id"
}

/// Validated, tracking-stripped media link assigned to a deterministic `MediaQueueKind`.
public struct ExtractedMediaLink: Codable, Equatable, Hashable, Sendable {
    public let provider: MediaLinkProvider
    public let queueKind: MediaQueueKind
    public let providerTrackId: String
    public let canonicalUrl: String
    public let storefront: String?
    public let startTimestampSec: Int?

    public init(
        provider: MediaLinkProvider,
        queueKind: MediaQueueKind,
        providerTrackId: String,
        canonicalUrl: String,
        storefront: String? = nil,
        startTimestampSec: Int? = nil
    ) {
        self.provider = provider
        self.queueKind = queueKind
        self.providerTrackId = providerTrackId
        self.canonicalUrl = canonicalUrl
        self.storefront = storefront
        self.startTimestampSec = startTimestampSec
    }
}

/// Outcome of inspecting a candidate URL or URI string.
public struct MediaLinkExtractionOutcome: Equatable, Hashable, Sendable {
    public let link: ExtractedMediaLink?
    public let rejectionReason: MediaUrlRejectionReason?

    public init(link: ExtractedMediaLink?, rejectionReason: MediaUrlRejectionReason?) {
        self.link = link
        self.rejectionReason = rejectionReason
    }

    public var isAccepted: Bool { link != nil && rejectionReason == nil }
}

/// Pure, zero-network URL/URI extractor for Spotify, Apple Music, and YouTube (`Layer 0`).
public enum MediaLinkExtractor: Sendable {
    public static let maxUrlUtf8Bytes = 2_048
    public static let maxExtractedLinksPerMessage = 16
    public static let maxYouTubeStartSec = 86_400

    private static let spotifyHosts: Set<String> = ["open.spotify.com", "play.spotify.com"]
    private static let appleMusicHosts: Set<String> = ["music.apple.com", "geo.music.apple.com"]
    private static let youtubeWebHosts: Set<String> = [
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com"
    ]
    private static let dangerousSchemes: Set<String> = [
        "javascript", "vbscript", "data", "file", "blob", "intent", "about", "chrome", "ftp"
    ]

    public static func extract(_ rawInput: String) -> ExtractedMediaLink? {
        inspect(rawInput).link
    }

    public static func inspect(_ rawInput: String) -> MediaLinkExtractionOutcome {
        let trimmed = rawInput.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed.utf8.count > maxUrlUtf8Bytes {
            return reject(.emptyOrOversize)
        }
        if containsDisallowedControlOrWhitespace(trimmed) {
            return reject(.controlOrWhitespace)
        }
        guard let colonIdx = trimmed.firstIndex(of: ":"), colonIdx > trimmed.startIndex else {
            return reject(.unsafeScheme)
        }
        let scheme = trimmed[..<colonIdx].lowercased()
        if scheme == "spotify" {
            return inspectSpotifyUri(String(trimmed[trimmed.index(after: colonIdx)...]))
        }
        if dangerousSchemes.contains(scheme) { return reject(.unsafeScheme) }
        if scheme == "http" {
            return trimmed.lowercased().hasPrefix("http://")
                ? reject(.nonHttpsScheme) : reject(.unsafeScheme)
        }
        guard scheme == "https", trimmed.lowercased().hasPrefix("https://") else {
            return reject(.unsafeScheme)
        }
        return inspectHttpsUrl(String(trimmed.dropFirst(8)))
    }

    /// Extracts deduplicated, validated media links from freeform message text in reading order.
    public static func extractAllFromMessage(_ text: String) -> [ExtractedMediaLink] {
        guard !text.isEmpty else { return [] }
        var results: [ExtractedMediaLink] = []
        var seenKeys = Set<String>()
        var idx = text.startIndex
        while idx < text.endIndex && results.count < maxExtractedLinksPerMessage {
            while idx < text.endIndex && isTokenDelimiter(text[idx]) { idx = text.index(after: idx) }
            let start = idx
            while idx < text.endIndex && !isTokenDelimiter(text[idx]) { idx = text.index(after: idx) }
            if start < idx {
                let candidate = trimWrappingPunctuation(String(text[start..<idx]))
                if let extracted = extract(candidate) {
                    let key = "\(extracted.provider.rawValue):\(extracted.providerTrackId)"
                    if seenKeys.insert(key).inserted { results.append(extracted) }
                }
            }
        }
        return results
    }

    public static func isValidSpotifyBase62Id(_ raw: String) -> Bool {
        raw.utf8.count == 22
            && raw.utf8.allSatisfy { ($0 >= 65 && $0 <= 90) || ($0 >= 97 && $0 <= 122) || ($0 >= 48 && $0 <= 57) }
    }

    public static func isValidAppleNumericId(_ raw: String) -> Bool {
        let bytes = Array(raw.utf8)
        guard (6...18).contains(bytes.count), bytes[0] >= 49, bytes[0] <= 57 else { return false }
        return bytes.allSatisfy { $0 >= 48 && $0 <= 57 }
    }

    public static func isValidYouTubeVideoId(_ raw: String) -> Bool {
        raw.utf8.count == 11
            && raw.utf8.allSatisfy { b in
                (b >= 65 && b <= 90) || (b >= 97 && b <= 122) || (b >= 48 && b <= 57) || b == 95 || b == 45
            }
    }

    private static func inspectSpotifyUri(_ remainder: String) -> MediaLinkExtractionOutcome {
        let forbidden: Set<Character> = ["/", "?", "#", "\\", "@"]
        if remainder.isEmpty || remainder.contains(where: { forbidden.contains($0) }) {
            return reject(.unsupportedResourceKind)
        }
        let parts = remainder.split(separator: ":", omittingEmptySubsequences: false).map(String.init)
        guard parts.first?.lowercased() == "track" else { return reject(.unsupportedResourceKind) }
        guard parts.count == 2, isValidSpotifyBase62Id(parts[1]) else { return reject(.invalidTrackId) }
        let trackId = parts[1]
        return accept(
            ExtractedMediaLink(
                provider: .spotify,
                queueKind: .music,
                providerTrackId: trackId,
                canonicalUrl: "https://open.spotify.com/track/\(trackId)"
            )
        )
    }

    private static func inspectHttpsUrl(_ afterScheme: String) -> MediaLinkExtractionOutcome {
        let beforeFragment = afterScheme.split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false)[0]
        let querySplit = beforeFragment.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)
        let authorityAndPath = String(querySplit[0])
        let rawQuery: String? = querySplit.count > 1 ? String(querySplit[1]) : nil
        if authorityAndPath.contains("\\") { return reject(.untrustedHost) }

        let authority: String
        let rawPath: String
        if let slashIdx = authorityAndPath.firstIndex(of: "/") {
            authority = String(authorityAndPath[..<slashIdx])
            rawPath = String(authorityAndPath[authorityAndPath.index(after: slashIdx)...])
        } else {
            authority = authorityAndPath
            rawPath = ""
        }
        if authority.isEmpty || authority.contains("[") || authority.contains("]") {
            return reject(.untrustedHost)
        }
        if authority.contains("@") { return reject(.embeddedCredentials) }

        let hostPart: String
        if let colonIdx = authority.firstIndex(of: ":") {
            if String(authority[authority.index(after: colonIdx)...]) != "443" {
                return reject(.disallowedPort)
            }
            hostPart = String(authority[..<colonIdx])
        } else {
            hostPart = authority
        }
        let host = hostPart.lowercased()
        guard isValidPublicHostname(host) else { return reject(.untrustedHost) }
        let segments = rawPath.split(separator: "/", omittingEmptySubsequences: true).map(String.init)
        if segments.contains(where: { !isSafePathSegment($0) }) {
            return reject(.unsupportedResourceKind)
        }
        let queryPairs = parseQueryPairs(rawQuery)
        if spotifyHosts.contains(host) { return inspectSpotifyHttps(segments) }
        if appleMusicHosts.contains(host) {
            return inspectAppleMusicHttps(segments, queryPairs: queryPairs)
        }
        if youtubeWebHosts.contains(host) {
            return inspectYouTubeWebHttps(host: host, segments: segments, queryPairs: queryPairs)
        }
        if host == "youtu.be" { return inspectYouTubeShortHttps(segments, queryPairs: queryPairs) }
        return reject(.untrustedHost)
    }

    private static func inspectSpotifyHttps(_ segments: [String]) -> MediaLinkExtractionOutcome {
        let trimmed =
            (segments.first.map(isSpotifyIntlSegment) == true) ? Array(segments.dropFirst()) : segments
        guard trimmed.first?.lowercased() == "track" else { return reject(.unsupportedResourceKind) }
        guard trimmed.count == 2, isValidSpotifyBase62Id(trimmed[1]) else {
            return reject(.invalidTrackId)
        }
        let trackId = trimmed[1]
        return accept(
            ExtractedMediaLink(
                provider: .spotify,
                queueKind: .music,
                providerTrackId: trackId,
                canonicalUrl: "https://open.spotify.com/track/\(trackId)"
            )
        )
    }

    private static func inspectAppleMusicHttps(
        _ segments: [String],
        queryPairs: [(String, String)]
    ) -> MediaLinkExtractionOutcome {
        guard (3...4).contains(segments.count) else { return reject(.unsupportedResourceKind) }
        let storefront = segments[0].lowercased()
        guard storefront.utf8.count == 2, storefront.utf8.allSatisfy({ $0 >= 97 && $0 <= 122 }) else {
            return reject(.unsupportedResourceKind)
        }
        let kind = segments[1].lowercased()
        let tailId = segments[segments.count - 1]
        let slugPath = segments.count == 4 ? "/\(segments[2])" : ""
        switch kind {
        case "album":
            guard isValidAppleNumericId(tailId) else { return reject(.unsupportedResourceKind) }
            guard let rawSongId = queryPairs.first(where: { $0.0 == "i" })?.1, !rawSongId.isEmpty else {
                return reject(.missingSongId)
            }
            guard isValidAppleNumericId(rawSongId) else { return reject(.invalidTrackId) }
            return accept(
                ExtractedMediaLink(
                    provider: .appleMusic,
                    queueKind: .music,
                    providerTrackId: rawSongId,
                    canonicalUrl: "https://music.apple.com/\(storefront)/album\(slugPath)/\(tailId)?i=\(rawSongId)",
                    storefront: storefront
                )
            )
        case "song":
            guard isValidAppleNumericId(tailId) else { return reject(.invalidTrackId) }
            return accept(
                ExtractedMediaLink(
                    provider: .appleMusic,
                    queueKind: .music,
                    providerTrackId: tailId,
                    canonicalUrl: "https://music.apple.com/\(storefront)/song\(slugPath)/\(tailId)",
                    storefront: storefront
                )
            )
        default:
            return reject(.unsupportedResourceKind)
        }
    }

    private static func inspectYouTubeWebHttps(
        host: String,
        segments: [String],
        queryPairs: [(String, String)]
    ) -> MediaLinkExtractionOutcome {
        let startSec = extractYouTubeStartSeconds(queryPairs)
        if segments.count == 1 && segments[0].lowercased() == "watch" {
            let videoId = queryPairs.first(where: { $0.0 == "v" })?.1 ?? ""
            guard isValidYouTubeVideoId(videoId) else { return reject(.invalidVideoId) }
            return acceptYouTube(videoId: videoId, startSec: startSec)
        }
        let first = segments.first?.lowercased() ?? ""
        if host != "music.youtube.com" && segments.count == 2 && ["shorts", "embed", "live"].contains(first) {
            guard isValidYouTubeVideoId(segments[1]) else { return reject(.invalidVideoId) }
            return acceptYouTube(videoId: segments[1], startSec: startSec)
        }
        return reject(.unsupportedResourceKind)
    }

    private static func inspectYouTubeShortHttps(
        _ segments: [String],
        queryPairs: [(String, String)]
    ) -> MediaLinkExtractionOutcome {
        if segments.isEmpty { return reject(.unsupportedResourceKind) }
        guard segments.count == 1, isValidYouTubeVideoId(segments[0]) else {
            return reject(.invalidVideoId)
        }
        return acceptYouTube(videoId: segments[0], startSec: extractYouTubeStartSeconds(queryPairs))
    }

    private static func acceptYouTube(videoId: String, startSec: Int?) -> MediaLinkExtractionOutcome {
        let suffix = startSec.map { "&t=\($0)s" } ?? ""
        return accept(
            ExtractedMediaLink(
                provider: .youtube,
                queueKind: .youtube,
                providerTrackId: videoId,
                canonicalUrl: "https://www.youtube.com/watch?v=\(videoId)\(suffix)",
                startTimestampSec: startSec
            )
        )
    }

    public static func parseYouTubeTimestampSeconds(_ raw: String?) -> Int? {
        guard let raw else { return nil }
        let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !cleaned.isEmpty else { return nil }
        let plainDigits = cleaned.hasSuffix("s") ? String(cleaned.dropLast()) : cleaned
        if !plainDigits.isEmpty && plainDigits.utf8.allSatisfy({ $0 >= 48 && $0 <= 57 }) {
            guard let val = Int64(plainDigits), (1...Int64(maxYouTubeStartSec)).contains(val) else {
                return nil
            }
            return Int(val)
        }
        var total: Int64 = 0
        var numBuf: Int64 = 0
        var hasDigits = false
        var lastUnitRank = 0
        for byte in cleaned.utf8 {
            if byte >= 48 && byte <= 57 {
                numBuf = (numBuf * 10) + Int64(byte - 48)
                if numBuf > Int64(maxYouTubeStartSec) { return nil }
                hasDigits = true
            } else {
                guard hasDigits else { return nil }
                let (rank, mult): (Int, Int64)
                switch byte {
                case 104: (rank, mult) = (1, 3_600)
                case 109: (rank, mult) = (2, 60)
                case 115: (rank, mult) = (3, 1)
                default: return nil
                }
                if rank <= lastUnitRank { return nil }
                total += numBuf * mult
                numBuf = 0
                hasDigits = false
                lastUnitRank = rank
            }
        }
        if hasDigits || lastUnitRank == 0 { return nil }
        return (1...Int64(maxYouTubeStartSec)).contains(total) ? Int(total) : nil
    }

    private static func extractYouTubeStartSeconds(_ queryPairs: [(String, String)]) -> Int? {
        let raw =
            queryPairs.first(where: { $0.0 == "t" })?.1
            ?? queryPairs.first(where: { $0.0 == "start" })?.1
        return parseYouTubeTimestampSeconds(raw)
    }

    private static func isSpotifyIntlSegment(_ seg: String) -> Bool {
        let lower = seg.lowercased()
        guard lower.hasPrefix("intl-") else { return false }
        let parts = lower.dropFirst(5).split(separator: "-", omittingEmptySubsequences: false)
        return (1...2).contains(parts.count)
            && parts.allSatisfy { $0.utf8.count == 2 && $0.utf8.allSatisfy { $0 >= 97 && $0 <= 122 } }
    }

    private static func isValidPublicHostname(_ host: String) -> Bool {
        if host.isEmpty || !host.contains(".") || host.hasPrefix(".") || host.hasSuffix(".") {
            return false
        }
        if host == "localhost" || host.hasSuffix(".local") || host.hasSuffix(".internal") {
            return false
        }
        guard host.utf8.allSatisfy({ ($0 >= 97 && $0 <= 122) || ($0 >= 48 && $0 <= 57) || $0 == 45 || $0 == 46 })
        else { return false }
        let labels = host.split(separator: ".", omittingEmptySubsequences: false)
        if labels.contains(where: { $0.isEmpty || $0.hasPrefix("-") || $0.hasSuffix("-") }) { return false }
        return labels.last?.utf8.contains(where: { $0 >= 97 && $0 <= 122 }) == true
    }

    private static func isSafePathSegment(_ seg: String) -> Bool {
        if seg == "." || seg == ".." { return false }
        let lower = seg.lowercased()
        if lower.contains("%2f") || lower.contains("%5c") || lower.contains("%00") { return false }
        let extras = Set("-._~%:@!$&'()*+,;=".utf8)
        return seg.utf8.allSatisfy { b in
            (b >= 65 && b <= 90) || (b >= 97 && b <= 122) || (b >= 48 && b <= 57) || extras.contains(b)
        }
    }

    static func parseQueryPairs(_ rawQuery: String?) -> [(String, String)] {
        guard let rawQuery, !rawQuery.isEmpty else { return [] }
        return rawQuery.split(separator: "&", omittingEmptySubsequences: true).map { part in
            if let eqIdx = part.firstIndex(of: "=") {
                return (
                    percentDecodeSafe(String(part[..<eqIdx])),
                    percentDecodeSafe(String(part[part.index(after: eqIdx)...]))
                )
            }
            return (percentDecodeSafe(String(part)), "")
        }
    }

    private static func percentDecodeSafe(_ raw: String) -> String {
        guard raw.contains("%") else { return raw }
        let src = Array(raw.utf8)
        var out: [UInt8] = []
        out.reserveCapacity(src.count)
        var i = 0
        while i < src.count {
            if src[i] == 37 && i + 2 < src.count,
                let hi = hexNibble(src[i + 1]),
                let lo = hexNibble(src[i + 2])
            {
                out.append((hi << 4) | lo)
                i += 3
            } else {
                out.append(src[i])
                i += 1
            }
        }
        return String(decoding: out, as: UTF8.self)
    }

    private static func hexNibble(_ byte: UInt8) -> UInt8? {
        switch byte {
        case 48...57: return byte - 48
        case 65...70: return byte - 55
        case 97...102: return byte - 87
        default: return nil
        }
    }

    private static func containsDisallowedControlOrWhitespace(_ s: String) -> Bool {
        s.unicodeScalars.contains { scalar in
            let v = scalar.value
            return v <= 0x20
                || (0x7F...0x9F).contains(v)
                || (0x202A...0x202E).contains(v)
                || (0x2066...0x2069).contains(v)
                || CharacterSet.whitespacesAndNewlines.contains(scalar)
        }
    }

    private static func isTokenDelimiter(_ ch: Character) -> Bool {
        ch.isWhitespace || ch.isNewline || ch == "\"" || ch == "'" || ch == "<" || ch == ">"
    }

    private static func trimWrappingPunctuation(_ token: String) -> String {
        var s = token
        while let first = s.first, first == "(" || first == "[" { s.removeFirst() }
        let trailingSet: Set<Character> = [".", ",", ";", ":", "!", "?", "]", "}"]
        while let last = s.last {
            let openParens = s.filter { $0 == "(" }.count
            let closeParens = s.filter { $0 == ")" }.count
            if trailingSet.contains(last) || (last == ")" && closeParens > openParens) {
                s.removeLast()
            } else {
                break
            }
        }
        return s
    }

    private static func accept(_ link: ExtractedMediaLink) -> MediaLinkExtractionOutcome {
        MediaLinkExtractionOutcome(link: link, rejectionReason: nil)
    }

    private static func reject(_ reason: MediaUrlRejectionReason) -> MediaLinkExtractionOutcome {
        MediaLinkExtractionOutcome(link: nil, rejectionReason: reason)
    }
}
