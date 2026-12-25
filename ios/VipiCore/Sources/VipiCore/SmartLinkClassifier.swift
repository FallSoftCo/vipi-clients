import Foundation

/// Deterministic category bucket for the Per-Chat Smart Media & Link Drawer.
public enum DrawerBucket: String, CaseIterable, Codable, Hashable, Sendable {
    case music
    case video
    case social
    case places
    case articles
    case photos
    case voice
    case files

    public var isLinkBucket: Bool {
        switch self {
        case .music, .video, .social, .places, .articles:
            return true
        case .photos, .voice, .files:
            return false
        }
    }

    /// Articles & Web open inside Vipi's Hybrid Immersion Browser; dedicated
    /// service apps (Music, Video, Social, Places) launch via system openURL.
    public var opensInImmersionBrowser: Bool {
        self == .articles
    }
}

/// Pure, zero-network classification result for a validated public HTTPS link.
public struct SmartLinkClassification: Codable, Equatable, Hashable, Sendable {
    public let url: String
    public let host: String
    public let bucket: DrawerBucket
    public let serviceLabel: String
    public let subtype: String?
    public let title: String
    public let fallbackLabel: String

    public init(
        url: String,
        host: String,
        bucket: DrawerBucket,
        serviceLabel: String,
        subtype: String?,
        title: String,
        fallbackLabel: String
    ) {
        self.url = url
        self.host = host
        self.bucket = bucket
        self.serviceLabel = serviceLabel
        self.subtype = subtype
        self.title = title
        self.fallbackLabel = fallbackLabel
    }
}

/// Deterministic, Foundation-only local classifier and URL extractor for the
/// Smart Media & Link Drawer. Never performs network I/O.
public enum SmartLinkClassifier {
    public static let maxExtractedURLsPerMessage = 8
    private static let maxTextBytesForScan = 32_768
    private static let maxTitleChars = 160
    private static let maxSubtypeChars = 64

    /// Validates that a URL string is a safe public `https://` URL.
    /// Rejects non-HTTPS schemes (`http:`, `javascript:`, `file:`, `data:`),
    /// embedded credentials, non-443 ports, local/private suffixes, IPv6 literals,
    /// and raw numeric IPv4 addresses.
    public static func isValidPublicHttpsURL(_ rawURL: String) -> Bool {
        guard !rawURL.isEmpty,
            !rawURL.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) || $0 == " " }),
            ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(rawURL),
            let url = URL(string: rawURL),
            let host = url.host?.lowercased(),
            !host.hasPrefix("."),
            !host.contains(".."),
            host.utf8.allSatisfy({ ($0 >= 97 && $0 <= 122) || ($0 >= 48 && $0 <= 57) || $0 == 45 || $0 == 46 }),
            let tld = host.split(separator: ".").last,
            tld.contains(where: { $0.isLetter })
        else { return false }
        return true
    }

    public static func classify(
        url rawURL: String,
        snapshotTitle: String? = nil,
        snapshotSiteName: String? = nil
    ) -> SmartLinkClassification? {
        let trimmed = rawURL.trimmingCharacters(in: .whitespacesAndNewlines)
        guard isValidPublicHttpsURL(trimmed), let parsed = URL(string: trimmed) else { return nil }
        return classify(url: parsed, snapshotTitle: snapshotTitle, snapshotSiteName: snapshotSiteName)
    }

    public static func classify(
        url: URL,
        snapshotTitle: String? = nil,
        snapshotSiteName: String? = nil
    ) -> SmartLinkClassification? {
        let absolute = url.absoluteString
        guard isValidPublicHttpsURL(absolute), let rawHost = url.host?.lowercased() else { return nil }

        let displayHost = stripLeadingWWW(rawHost)
        let components = URLComponents(url: url, resolvingAgainstBaseURL: false)
        let pathSegments = url.path
            .split(separator: "/", omittingEmptySubsequences: true)
            .map(String.init)
        let queryItems = components?.queryItems ?? []

        let cleanTitle = sanitizeLabel(snapshotTitle, maxChars: maxTitleChars)
        let cleanSiteName = sanitizeLabel(snapshotSiteName, maxChars: 64)

        if let match = classifyMusic(host: rawHost, segments: pathSegments, queryItems: queryItems) {
            return buildResult(
                url: absolute,
                host: displayHost,
                bucket: .music,
                serviceLabel: match.service,
                subtype: match.subtype,
                snapshotTitle: cleanTitle)
        }

        if let match = classifyVideo(host: rawHost, segments: pathSegments) {
            return buildResult(
                url: absolute,
                host: displayHost,
                bucket: .video,
                serviceLabel: match.service,
                subtype: match.subtype,
                snapshotTitle: cleanTitle)
        }

        if let match = classifySocial(host: rawHost, segments: pathSegments) {
            return buildResult(
                url: absolute,
                host: displayHost,
                bucket: .social,
                serviceLabel: match.service,
                subtype: match.subtype,
                snapshotTitle: cleanTitle)
        }

        if let match = classifyPlaces(host: rawHost, segments: pathSegments, queryItems: queryItems) {
            return buildResult(
                url: absolute,
                host: displayHost,
                bucket: .places,
                serviceLabel: match.service,
                subtype: match.subtype,
                snapshotTitle: cleanTitle)
        }

        let serviceLabel = cleanSiteName ?? displayHost
        let fallback = serviceLabel
        let resolvedTitle = cleanTitle ?? fallback
        return SmartLinkClassification(
            url: absolute,
            host: displayHost,
            bucket: .articles,
            serviceLabel: serviceLabel,
            subtype: nil,
            title: resolvedTitle,
            fallbackLabel: fallback)
    }

    /// Extracts validated, deduplicated public `https://` URLs from freeform message text.
    /// Trims trailing sentence punctuation while preserving balanced parentheses inside URLs.
    public static func extractPublicURLs(from text: String) -> [String] {
        guard !text.isEmpty, text.utf8.count <= maxTextBytesForScan else { return [] }
        let lower = text.lowercased()
        guard lower.contains("https://") else { return [] }

        var results: [String] = []
        var seen = Set<String>()
        var searchStart = text.startIndex

        while results.count < maxExtractedURLsPerMessage,
            let schemeRange = text.range(
                of: "https://", options: [.caseInsensitive], range: searchStart..<text.endIndex)
        {
            var end = schemeRange.upperBound
            while end < text.endIndex {
                let ch = text[end]
                if ch.isWhitespace || ch.isNewline || ch == "\"" || ch == "'" || ch == "<" || ch == ">" {
                    break
                }
                end = text.index(after: end)
            }

            let rawToken = String(text[schemeRange.lowerBound..<end])
            let cleaned = trimTrailingDelimiters(rawToken)
            if isValidPublicHttpsURL(cleaned) {
                let dedupeKey = canonicalDedupeKey(cleaned)
                if seen.insert(dedupeKey).inserted {
                    results.append(cleaned)
                }
            }
            searchStart = end
        }
        return results
    }

    /// Canonical deduplication key for comparing two URLs from the same message.
    public static func canonicalDedupeKey(_ rawURL: String) -> String {
        guard let url = URL(string: rawURL), var components = URLComponents(url: url, resolvingAgainstBaseURL: false)
        else {
            return rawURL.lowercased()
        }
        components.scheme = components.scheme?.lowercased()
        components.host = components.host?.lowercased()
        if components.port == 443 { components.port = nil }
        let normalized = components.string ?? rawURL
        if normalized.hasSuffix("/"), components.path == "/", components.query == nil, components.fragment == nil {
            return String(normalized.dropLast())
        }
        return normalized
    }

    /// Deterministic multi-token local search matcher across title, host, service label, subtype, and snippet.
    public static func matches(
        query: String,
        title: String,
        host: String?,
        serviceLabel: String,
        subtype: String?,
        snippet: String?
    ) -> Bool {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return true }

        let foldedQuery = foldForSearch(trimmed)
        let tokens = foldedQuery.split(whereSeparator: { $0.isWhitespace }).map(String.init)
        guard !tokens.isEmpty else { return true }

        let haystack = foldForSearch(
            [title, host ?? "", serviceLabel, subtype ?? "", snippet ?? ""]
                .filter { !$0.isEmpty }
                .joined(separator: " "))
        return tokens.allSatisfy { haystack.contains($0) }
    }

    // MARK: - Bucket Rules

    private struct ServiceMatch {
        let service: String
        let subtype: String?
    }

    private static func classifyMusic(
        host: String,
        segments: [String],
        queryItems: [URLQueryItem]
    ) -> ServiceMatch? {
        if host == "open.spotify.com" || host == "play.spotify.com" || host == "spotify.link" {
            let trimmedSegments =
                segments.first?.lowercased().hasPrefix("intl-") == true
                ? Array(segments.dropFirst())
                : segments
            let kind = trimmedSegments.first?.lowercased()
            let subtype: String? =
                switch kind {
                case "track": "Track"
                case "album": "Album"
                case "playlist": "Playlist"
                case "artist": "Artist"
                case "episode": "Episode"
                case "show": "Show"
                default: nil
                }
            return ServiceMatch(service: "Spotify", subtype: subtype)
        }

        if host == "music.apple.com" {
            let lowered = segments.map { $0.lowercased() }
            let hasSongQuery = queryItems.contains { $0.name == "i" && !($0.value ?? "").isEmpty }
            let subtype: String?
            if lowered.contains("song") || (lowered.contains("album") && hasSongQuery) {
                subtype = "Track"
            } else if lowered.contains("album") {
                subtype = "Album"
            } else if lowered.contains("playlist") {
                subtype = "Playlist"
            } else if lowered.contains("artist") {
                subtype = "Artist"
            } else if lowered.contains("station") {
                subtype = "Station"
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "Apple Music", subtype: subtype)
        }

        if host == "music.youtube.com" {
            let first = segments.first?.lowercased()
            let subtype: String? =
                switch first {
                case "watch": "Track"
                case "playlist": "Playlist"
                case "channel": "Artist"
                case "browse": "Album"
                default: nil
                }
            return ServiceMatch(service: "YouTube Music", subtype: subtype)
        }

        if matchesDomain(host, "soundcloud.com") {
            let lowered = segments.map { $0.lowercased() }
            let subtype: String?
            if lowered.contains("sets") {
                subtype = "Playlist"
            } else if host == "on.soundcloud.com" || segments.count >= 2 {
                subtype = "Track"
            } else if segments.count == 1 {
                subtype = "Artist"
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "SoundCloud", subtype: subtype)
        }

        if matchesDomain(host, "bandcamp.com") {
            let first = segments.first?.lowercased()
            let subtype: String? =
                switch first {
                case "track": "Track"
                case "album": "Album"
                default: nil
                }
            return ServiceMatch(service: "Bandcamp", subtype: subtype)
        }

        if matchesDomain(host, "tidal.com") {
            let lowered = segments.map { $0.lowercased() }
            let subtype: String?
            if lowered.contains("track") {
                subtype = "Track"
            } else if lowered.contains("album") {
                subtype = "Album"
            } else if lowered.contains("playlist") {
                subtype = "Playlist"
            } else if lowered.contains("artist") {
                subtype = "Artist"
            } else if lowered.contains("mix") {
                subtype = "Mix"
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "TIDAL", subtype: subtype)
        }

        return nil
    }

    private static func classifyVideo(host: String, segments: [String]) -> ServiceMatch? {
        if host == "youtu.be" || (matchesDomain(host, "youtube.com") && host != "music.youtube.com") {
            let first = segments.first?.lowercased()
            let subtype: String?
            if first == "shorts" {
                subtype = "Short"
            } else if first == "live" {
                subtype = "Live"
            } else if first == "playlist" {
                subtype = "Playlist"
            } else if first == "watch" || (host == "youtu.be" && !segments.isEmpty) {
                subtype = "Video"
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "YouTube", subtype: subtype)
        }

        if matchesDomain(host, "tiktok.com") {
            let subtype: String?
            if segments.count >= 3, segments[1].lowercased() == "video" {
                subtype = "Video"
            } else if let first = segments.first, first.hasPrefix("@"), first.count > 1 {
                subtype = sanitizeLabel(first, maxChars: maxSubtypeChars)
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "TikTok", subtype: subtype)
        }

        if matchesDomain(host, "vimeo.com") {
            let isVideo = segments.first?.lowercased() == "video" || segments.first.flatMap(Int.init) != nil
            return ServiceMatch(service: "Vimeo", subtype: isVideo ? "Video" : nil)
        }

        if matchesDomain(host, "twitch.tv") {
            let lowered = segments.map { $0.lowercased() }
            let subtype: String?
            if host == "clips.twitch.tv" || lowered.contains("clip") {
                subtype = "Clip"
            } else if lowered.contains("videos") {
                subtype = "Video"
            } else if !segments.isEmpty {
                subtype = "Live"
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "Twitch", subtype: subtype)
        }

        if matchesDomain(host, "instagram.com"), let first = segments.first?.lowercased(),
            first == "reel" || first == "reels"
        {
            return ServiceMatch(service: "Instagram", subtype: "Reel")
        }

        return nil
    }

    private static func classifySocial(host: String, segments: [String]) -> ServiceMatch? {
        if matchesDomain(host, "instagram.com") {
            let reserved: Set<String> = ["explore", "accounts", "direct", "about", "developer", "legal", "tv"]
            let subtype: String?
            if let first = segments.first {
                let lowered = first.lowercased()
                if lowered == "p" {
                    subtype = "Post"
                } else if lowered == "stories", segments.count >= 2 {
                    subtype = formatHandle(segments[1])
                } else if !reserved.contains(lowered) {
                    subtype = formatHandle(first)
                } else {
                    subtype = nil
                }
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "Instagram", subtype: subtype)
        }

        if matchesDomain(host, "x.com") || matchesDomain(host, "twitter.com") {
            let reserved: Set<String> = [
                "i", "home", "search", "explore", "hashtag", "intent", "share", "messages", "settings", "compose"
            ]
            let subtype: String?
            if let first = segments.first, !reserved.contains(first.lowercased()) {
                subtype = formatHandle(first)
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "X", subtype: subtype)
        }

        if matchesDomain(host, "threads.net") || matchesDomain(host, "threads.com") {
            let handle = segments.first { $0.hasPrefix("@") && $0.count > 1 }
            return ServiceMatch(service: "Threads", subtype: handle.flatMap(formatHandle))
        }

        if matchesDomain(host, "reddit.com") || host == "redd.it" {
            let subtype: String?
            if segments.count >= 2, segments[0].lowercased() == "r" {
                subtype = sanitizeLabel("r/" + segments[1], maxChars: maxSubtypeChars)
            } else if segments.count >= 2, ["u", "user"].contains(segments[0].lowercased()) {
                subtype = sanitizeLabel("u/" + segments[1], maxChars: maxSubtypeChars)
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "Reddit", subtype: subtype)
        }

        if matchesDomain(host, "bsky.app") {
            let subtype: String?
            if segments.count >= 2, segments[0].lowercased() == "profile", !segments[1].hasPrefix("did:") {
                subtype = formatHandle(segments[1])
            } else if segments.contains(where: { $0.lowercased() == "post" }) {
                subtype = "Post"
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "Bluesky", subtype: subtype)
        }

        return nil
    }

    private static func classifyPlaces(
        host: String,
        segments: [String],
        queryItems: [URLQueryItem]
    ) -> ServiceMatch? {
        let isGoogleMapsHost =
            host == "maps.google.com"
            || host == "maps.app.goo.gl"
            || (isGoogleWebHost(host) && segments.first?.lowercased() == "maps")
        if isGoogleMapsHost {
            var place: String?
            if let placeIdx = segments.firstIndex(where: { $0.lowercased() == "place" }),
                placeIdx + 1 < segments.count
            {
                place = cleanPlaceSegment(segments[placeIdx + 1])
            } else if let query = queryValue(in: queryItems, keys: ["q", "query", "destination"]),
                !looksLikeCoordinates(query)
            {
                place = cleanPlaceSegment(query)
            }
            return ServiceMatch(service: "Google Maps", subtype: place)
        }

        if host == "maps.apple.com" {
            let place = queryValue(in: queryItems, keys: ["q", "name", "address"])
                .flatMap { looksLikeCoordinates($0) ? nil : cleanPlaceSegment($0) }
            return ServiceMatch(service: "Apple Maps", subtype: place)
        }

        if matchesDomain(host, "yelp.com") {
            let place: String?
            if let bizIdx = segments.firstIndex(where: { $0.lowercased() == "biz" }),
                bizIdx + 1 < segments.count
            {
                place = humanizeSlug(segments[bizIdx + 1])
            } else {
                place = nil
            }
            return ServiceMatch(service: "Yelp", subtype: place)
        }

        if matchesDomain(host, "opentable.com") {
            let place: String?
            if let idx = segments.firstIndex(where: { $0.lowercased() == "r" }), idx + 1 < segments.count {
                place = humanizeSlug(segments[idx + 1])
            } else {
                place = nil
            }
            return ServiceMatch(service: "OpenTable", subtype: place)
        }

        if matchesDomain(host, "resy.com") {
            let place: String?
            if let idx = segments.firstIndex(where: { $0.lowercased() == "venues" }), idx + 1 < segments.count {
                place = humanizeSlug(segments[idx + 1])
            } else {
                place = nil
            }
            return ServiceMatch(service: "Resy", subtype: place)
        }

        if matchesDomain(host, "airbnb.com") {
            let first = segments.first?.lowercased()
            let subtype: String?
            if first == "rooms" {
                subtype = "Stay"
            } else if first == "experiences" {
                subtype = "Experience"
            } else if first == "s", segments.count >= 2 {
                subtype = cleanPlaceSegment(segments[1].replacingOccurrences(of: "--", with: ", "))
            } else {
                subtype = nil
            }
            return ServiceMatch(service: "Airbnb", subtype: subtype)
        }

        if matchesDomain(host, "eventbrite.com") {
            let eventName: String?
            if let idx = segments.firstIndex(where: { $0.lowercased() == "e" }), idx + 1 < segments.count {
                let rawSlug = segments[idx + 1]
                let stripped = stripEventbriteTicketSuffix(rawSlug)
                eventName = humanizeSlug(stripped)
            } else {
                eventName = nil
            }
            return ServiceMatch(service: "Eventbrite", subtype: eventName)
        }

        if matchesDomain(host, "lu.ma") {
            let subtype = segments.isEmpty ? nil : "Event"
            return ServiceMatch(service: "Luma", subtype: subtype)
        }

        return nil
    }

    // MARK: - Helpers

    private static func buildResult(
        url: String,
        host: String,
        bucket: DrawerBucket,
        serviceLabel: String,
        subtype: String?,
        snapshotTitle: String?
    ) -> SmartLinkClassification {
        let fallback = subtype.map { "\(serviceLabel) · \($0)" } ?? serviceLabel
        let resolvedTitle = snapshotTitle ?? fallback
        return SmartLinkClassification(
            url: url,
            host: host,
            bucket: bucket,
            serviceLabel: serviceLabel,
            subtype: subtype,
            title: resolvedTitle,
            fallbackLabel: fallback)
    }

    private static func matchesDomain(_ host: String, _ domain: String) -> Bool {
        host == domain || host.hasSuffix("." + domain)
    }

    private static func isGoogleWebHost(_ host: String) -> Bool {
        host == "google.com" || host == "www.google.com" || host == "m.google.com"
    }

    private static func stripLeadingWWW(_ host: String) -> String {
        host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }

    private static func formatHandle(_ raw: String) -> String? {
        let stripped = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "@"))
        guard !stripped.isEmpty, stripped.count <= 48,
            !stripped.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) })
        else { return nil }
        return "@" + stripped
    }

    private static func queryValue(in items: [URLQueryItem], keys: [String]) -> String? {
        for key in keys {
            if let value = items.first(where: { $0.name.lowercased() == key })?.value,
                !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            {
                return value
            }
        }
        return nil
    }

    private static func cleanPlaceSegment(_ raw: String) -> String? {
        let plusReplaced = raw.replacingOccurrences(of: "+", with: " ")
        let decoded = plusReplaced.removingPercentEncoding ?? plusReplaced
        return sanitizeLabel(decoded, maxChars: maxSubtypeChars)
    }

    private static func humanizeSlug(_ raw: String) -> String? {
        let decoded = (raw.removingPercentEncoding ?? raw)
            .replacingOccurrences(of: "-", with: " ")
            .replacingOccurrences(of: "_", with: " ")
        guard let cleaned = sanitizeLabel(decoded, maxChars: maxSubtypeChars) else { return nil }
        let words = cleaned.split(separator: " ").map { word -> String in
            guard let first = word.first else { return "" }
            return first.uppercased() + word.dropFirst()
        }
        return sanitizeLabel(words.joined(separator: " "), maxChars: maxSubtypeChars)
    }

    private static func stripEventbriteTicketSuffix(_ slug: String) -> String {
        if let range = slug.range(of: "-tickets-", options: [.backwards, .caseInsensitive]) {
            return String(slug[..<range.lowerBound])
        }
        return slug
    }

    private static func looksLikeCoordinates(_ text: String) -> Bool {
        let parts = text.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
        guard parts.count == 2 else { return false }
        return Double(parts[0]) != nil && Double(parts[1]) != nil
    }

    private static func sanitizeLabel(_ raw: String?, maxChars: Int) -> String? {
        guard let raw else { return nil }
        let filtered = String(
            raw.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }
        )
        let collapsed =
            filtered
            .split(whereSeparator: { $0.isWhitespace })
            .joined(separator: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !collapsed.isEmpty else { return nil }
        if collapsed.count <= maxChars { return collapsed }
        return String(collapsed.prefix(maxChars - 1)).trimmingCharacters(in: .whitespaces) + "…"
    }

    private static func trimTrailingDelimiters(_ raw: String) -> String {
        var value = raw
        let simpleTrailing: Set<Character> = [".", ",", "!", "?", ";", ":"]
        while let last = value.last {
            if simpleTrailing.contains(last) {
                value.removeLast()
            } else if last == ")" {
                let opens = value.filter { $0 == "(" }.count
                let closes = value.filter { $0 == ")" }.count
                if closes > opens { value.removeLast() } else { break }
            } else if last == "]" {
                let opens = value.filter { $0 == "[" }.count
                let closes = value.filter { $0 == "]" }.count
                if closes > opens { value.removeLast() } else { break }
            } else if last == "}" {
                let opens = value.filter { $0 == "{" }.count
                let closes = value.filter { $0 == "}" }.count
                if closes > opens { value.removeLast() } else { break }
            } else {
                break
            }
        }
        return value
    }

    private static func foldForSearch(_ value: String) -> String {
        value.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: .current)
    }
}
