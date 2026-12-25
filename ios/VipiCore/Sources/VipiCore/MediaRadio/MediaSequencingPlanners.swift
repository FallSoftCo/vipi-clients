import Foundation

/// Planned YouTube `watch_videos` solo-sequencing launch (`Layer 1`, zero API keys).
public struct YouTubeWatchVideosPlan: Equatable, Hashable, Sendable {
    public let startItemId: String
    public let videoIds: [String]
    public let watchVideosUrl: String
    public let fallbackSingleVideoUrl: String
    public let followRedirectsAutomatically: Bool
    public let cacheable: Bool

    public init(
        startItemId: String,
        videoIds: [String],
        watchVideosUrl: String,
        fallbackSingleVideoUrl: String,
        followRedirectsAutomatically: Bool = false,
        cacheable: Bool = false
    ) {
        self.startItemId = startItemId
        self.videoIds = videoIds
        self.watchVideosUrl = watchVideosUrl
        self.fallbackSingleVideoUrl = fallbackSingleVideoUrl
        self.followRedirectsAutomatically = followRedirectsAutomatically
        self.cacheable = cacheable
    }
}

/// Validated outcome of resolving YouTube's `303 Location` `TLGG...` anonymous playlist redirect.
public struct YouTubeRedirectResolution: Equatable, Hashable, Sendable {
    public let launchUrl: String
    public let tlggPlaylistId: String?
    public let usedFallback: Bool
    public let cacheable: Bool

    public init(
        launchUrl: String,
        tlggPlaylistId: String?,
        usedFallback: Bool,
        cacheable: Bool = false
    ) {
        self.launchUrl = launchUrl
        self.tlggPlaylistId = tlggPlaylistId
        self.usedFallback = usedFallback
        self.cacheable = cacheable
    }
}

/// Pure planner & redirect validator for YouTube solo sequencing (`Layer 1`).
public enum YouTubeWatchVideosPlanner: Sendable {
    public static let maxVideoIds = 50
    public static let watchVideosPrefix = "https://www.youtube.com/watch_videos?video_ids="
    private static let allowedRedirectHosts: Set<String> = [
        "www.youtube.com",
        "youtube.com",
        "m.youtube.com"
    ]
    private static let redirectStatusCodes: Set<Int> = [301, 302, 303, 307, 308]

    public static func planFromQueue(
        youtubeQueue: [MediaQueueItem],
        cursorItemId: String? = nil
    ) -> YouTubeWatchVideosPlan? {
        let validItems = youtubeQueue.filter {
            $0.link.queueKind == .youtube
                && MediaLinkExtractor.isValidYouTubeVideoId($0.link.providerTrackId)
        }
        guard !validItems.isEmpty else { return nil }
        let matchedIdx = cursorItemId.flatMap { target in
            validItems.firstIndex(where: { $0.itemId == target })
        }
        let effectiveStart = matchedIdx ?? 0
        let slice = Array(validItems[effectiveStart...].prefix(maxVideoIds))
        let startItem = slice[0]
        let videoIds = slice.map(\.link.providerTrackId)
        let startOffsetSuffix: String
        if let sec = startItem.link.startTimestampSec, sec > 0 {
            startOffsetSuffix = "&t=\(sec)s"
        } else {
            startOffsetSuffix = ""
        }
        return YouTubeWatchVideosPlan(
            startItemId: startItem.itemId,
            videoIds: videoIds,
            watchVideosUrl: watchVideosPrefix + videoIds.joined(separator: ","),
            fallbackSingleVideoUrl:
                "https://www.youtube.com/watch?v=\(startItem.link.providerTrackId)\(startOffsetSuffix)",
            followRedirectsAutomatically: false,
            cacheable: false
        )
    }

    public static func resolveRedirectOrFallback(
        statusCode: Int?,
        locationHeader: String?,
        expectedFirstVideoId: String,
        fallbackSingleVideoUrl: String
    ) -> YouTubeRedirectResolution {
        let fallback = YouTubeRedirectResolution(
            launchUrl: fallbackSingleVideoUrl,
            tlggPlaylistId: nil,
            usedFallback: true,
            cacheable: false
        )
        guard let statusCode, redirectStatusCodes.contains(statusCode) else {
            return fallback
        }
        let rawLoc = locationHeader?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard rawLoc.lowercased().hasPrefix("https://") else {
            return fallback
        }
        if rawLoc.unicodeScalars.contains(where: {
            CharacterSet.whitespacesAndNewlines.contains($0) || CharacterSet.controlCharacters.contains($0)
        }) {
            return fallback
        }

        let afterScheme = String(rawLoc.dropFirst(8))
        let withoutFragment = String(
            afterScheme.split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false)[0]
        )
        guard let qIdx = withoutFragment.firstIndex(of: "?") else {
            return fallback
        }
        let hostAndPath = String(withoutFragment[..<qIdx])
        let rawQuery = String(withoutFragment[withoutFragment.index(after: qIdx)...])
        if hostAndPath.contains("@") || hostAndPath.contains("\\") {
            return fallback
        }
        guard let slashIdx = hostAndPath.firstIndex(of: "/") else {
            return fallback
        }
        let authority = String(hostAndPath[..<slashIdx])
        let host: String
        if let colonIdx = authority.firstIndex(of: ":") {
            if String(authority[authority.index(after: colonIdx)...]) != "443" {
                return fallback
            }
            host = authority[..<colonIdx].lowercased()
        } else {
            host = authority.lowercased()
        }
        guard allowedRedirectHosts.contains(host), String(hostAndPath[slashIdx...]) == "/watch" else {
            return fallback
        }

        let params = MediaLinkExtractor.parseQueryPairs(rawQuery)
        let videoId = params.first(where: { $0.0 == "v" })?.1 ?? ""
        let listId = params.first(where: { $0.0 == "list" })?.1 ?? ""
        if !MediaLinkExtractor.isValidYouTubeVideoId(videoId)
            || (MediaLinkExtractor.isValidYouTubeVideoId(expectedFirstVideoId) && videoId != expectedFirstVideoId)
            || !isValidTlggListId(listId)
        {
            return fallback
        }
        return YouTubeRedirectResolution(
            launchUrl: "https://www.youtube.com/watch?v=\(videoId)&list=\(listId)",
            tlggPlaylistId: listId,
            usedFallback: false,
            cacheable: false
        )
    }

    public static func isValidTlggListId(_ raw: String) -> Bool {
        guard raw.hasPrefix("TLGG"), (8...128).contains(raw.utf8.count) else {
            return false
        }
        return raw.utf8.allSatisfy { b in
            (b >= 65 && b <= 90)
                || (b >= 97 && b <= 122)
                || (b >= 48 && b <= 57)
                || b == 95
                || b == 45
        }
    }
}

/// Platform target for Layer 2 Apple Music `SystemMusicPlayer` planner.
public enum ClientOsPlatform: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case ios = "ios"
    case android = "android"

    public static func fromWire(_ raw: String?) -> ClientOsPlatform? {
        guard let raw else { return nil }
        return ClientOsPlatform(rawValue: raw)
    }
}

/// Planned iOS `SystemMusicPlayer.shared` queue handoff & storefront equivalence decision (`Layer 2`).
public struct AppleMusicQueuePlan: Equatable, Hashable, Sendable {
    public let supportedOnPlatform: Bool
    public let songIds: [String]
    public let needsFindEquivalents: Bool
    public let shouldAppendTailLive: Bool

    public init(
        supportedOnPlatform: Bool,
        songIds: [String],
        needsFindEquivalents: Bool,
        shouldAppendTailLive: Bool
    ) {
        self.supportedOnPlatform = supportedOnPlatform
        self.songIds = songIds
        self.needsFindEquivalents = needsFindEquivalents
        self.shouldAppendTailLive = shouldAppendTailLive
    }
}

/// Pure Layer 2 Apple Music planner (iOS `SystemMusicPlayer.shared` + `.findEquivalents`; skipped on
/// Android due to unmaintained Android MusicKit SDK).
public enum AppleMusicQueuePlanner: Sendable {
    public static func planQueueHandoff(
        platform: ClientOsPlatform,
        userStorefront: String?,
        itemsFromCursor: [MediaQueueItem],
        threadId: String,
        activePlayingThreadId: String? = nil,
        currentSystemEntryItemId: String? = nil,
        allThreadMusicItemIds: Set<String> = []
    ) -> AppleMusicQueuePlan {
        guard platform == .ios else {
            return AppleMusicQueuePlan(
                supportedOnPlatform: false,
                songIds: [],
                needsFindEquivalents: false,
                shouldAppendTailLive: false
            )
        }
        let trimmedSf = userStorefront?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let cleanUserSf = (trimmedSf?.utf8.count == 2) ? trimmedSf : nil
        let appleItems = itemsFromCursor.filter {
            $0.link.provider == .appleMusic
                && MediaLinkExtractor.isValidAppleNumericId($0.link.providerTrackId)
        }
        let needsEquivalents =
            cleanUserSf == nil
            || appleItems.contains { item in
                let itemSf = item.link.storefront?.lowercased()
                return itemSf == nil || itemSf != cleanUserSf
            }
        let ownsActivePlayback: Bool
        if let activePlayingThreadId,
            activePlayingThreadId == threadId,
            let currentSystemEntryItemId,
            allThreadMusicItemIds.contains(currentSystemEntryItemId)
        {
            ownsActivePlayback = true
        } else {
            ownsActivePlayback = false
        }
        return AppleMusicQueuePlan(
            supportedOnPlatform: true,
            songIds: appleItems.map(\.link.providerTrackId),
            needsFindEquivalents: !appleItems.isEmpty && needsEquivalents,
            shouldAppendTailLive: ownsActivePlayback
        )
    }
}

/// OAuth PKCE session health state for Spotify Non-Streaming SDA (`Layer 3`).
public enum SpotifySessionState: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case active = "active"
    case reconnectRequired = "reconnect_required"
    case notConnected = "not_connected"
}

/// Planned HTTP write step for reusable `"Vipi Radio"` Spotify playlist sync (`Layer 3`).
public struct SpotifyApiStep: Codable, Equatable, Hashable, Sendable {
    public let method: String
    public let path: String

    public init(method: String, path: String) {
        self.method = method
        self.path = path
    }
}

/// Outcome of planning a Spotify Non-Streaming SDA 100-track playlist handoff (`Layer 3`).
public struct SpotifyHandoffPlan: Equatable, Hashable, Sendable {
    public let sessionState: SpotifySessionState
    public let requiresInlineReconnectPrompt: Bool
    public let trackUris: [String]
    public let cursorTrackId: String?
    public let apiSteps: [SpotifyApiStep]
    public let deepLinkUrl: String?
    public let usesRemotePlaybackWakeEndpoint: Bool

    public init(
        sessionState: SpotifySessionState,
        requiresInlineReconnectPrompt: Bool,
        trackUris: [String],
        cursorTrackId: String?,
        apiSteps: [SpotifyApiStep],
        deepLinkUrl: String?,
        usesRemotePlaybackWakeEndpoint: Bool = false
    ) {
        self.sessionState = sessionState
        self.requiresInlineReconnectPrompt = requiresInlineReconnectPrompt
        self.trackUris = trackUris
        self.cursorTrackId = cursorTrackId
        self.apiSteps = apiSteps
        self.deepLinkUrl = deepLinkUrl
        self.usesRemotePlaybackWakeEndpoint = usesRemotePlaybackWakeEndpoint
    }
}

/// Pure planner & policy guard for Spotify Non-Streaming SDA (`Layer 3`).
public enum SpotifyNonStreamingPlanner: Sendable {
    public static let maxPlaylistWindow = 100
    public static let defaultPlaylistName = "Vipi Radio"
    public static let refreshTokenMaxAgeMs: Int64 = 180 * 24 * 60 * 60 * 1_000
    public static let placeholderNewPlaylistId = "{new_playlist_id}"

    public static let allowedNonStreamingScopes: Set<String> = [
        "playlist-read-private",
        "playlist-modify-private",
        "user-read-currently-playing"
    ]

    public static let forbiddenStreamingScopes: Set<String> = [
        "streaming",
        "app-remote-control",
        "user-modify-playback-state",
        "user-read-playback-state"
    ]

    public static func areScopesCompliant<S: Sequence>(_ requestedScopes: S) -> Bool where S.Element == String {
        let normalized = requestedScopes.map {
            $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        }
        guard !normalized.isEmpty else { return false }
        return !normalized.contains(where: { forbiddenStreamingScopes.contains($0) })
            && normalized.allSatisfy { allowedNonStreamingScopes.contains($0) }
    }

    public static func isAllowedNonStreamingEndpoint(method: String, path: String) -> Bool {
        let upperMethod = method.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        let cleanPath = String(
            path.trimmingCharacters(in: .whitespacesAndNewlines)
                .split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)[0]
        )
        if cleanPath.hasPrefix("/v1/me/player") {
            return upperMethod == "GET" && cleanPath == "/v1/me/player/currently-playing"
        }
        if cleanPath == "/v1/me/playlists" {
            return upperMethod == "GET" || upperMethod == "POST"
        }
        if cleanPath == "/v1/search" {
            return upperMethod == "GET"
        }
        if cleanPath.hasPrefix("/v1/playlists/") && cleanPath.hasSuffix("/items") {
            let start = cleanPath.index(cleanPath.startIndex, offsetBy: "/v1/playlists/".count)
            let end = cleanPath.index(cleanPath.endIndex, offsetBy: -"/items".count)
            guard start < end else { return false }
            let mid = String(cleanPath[start..<end])
            let validId = mid == placeholderNewPlaylistId || MediaLinkExtractor.isValidSpotifyBase62Id(mid)
            let allowedMethods: Set<String> = ["GET", "POST", "PUT", "DELETE"]
            return validId && allowedMethods.contains(upperMethod)
        }
        return false
    }

    public static func evaluateSessionState(
        hasRefreshToken: Bool,
        tokenIssuedAtMs: Int64?,
        nowMs: Int64,
        lastOAuthErrorCode: String? = nil
    ) -> SpotifySessionState {
        guard hasRefreshToken, let tokenIssuedAtMs else {
            return .notConnected
        }
        let err = lastOAuthErrorCode?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if err == "invalid_grant" || err == "refresh_token_revoked" {
            return .reconnectRequired
        }
        if nowMs - tokenIssuedAtMs >= refreshTokenMaxAgeMs {
            return .reconnectRequired
        }
        return .active
    }

    public static func planHandoff(
        sessionState: SpotifySessionState,
        spotifyTrackIdsFromCursor: [String],
        existingVipiRadioPlaylistId: String? = nil
    ) -> SpotifyHandoffPlan {
        let validIds = Array(
            spotifyTrackIdsFromCursor
                .filter(MediaLinkExtractor.isValidSpotifyBase62Id)
                .prefix(maxPlaylistWindow)
        )
        let cursorId = validIds.first

        if sessionState == .reconnectRequired {
            return SpotifyHandoffPlan(
                sessionState: sessionState,
                requiresInlineReconnectPrompt: true,
                trackUris: [],
                cursorTrackId: cursorId,
                apiSteps: [],
                deepLinkUrl: nil,
                usesRemotePlaybackWakeEndpoint: false
            )
        }
        guard sessionState == .active, let cursorId else {
            return SpotifyHandoffPlan(
                sessionState: sessionState,
                requiresInlineReconnectPrompt: false,
                trackUris: [],
                cursorTrackId: cursorId,
                apiSteps: [],
                deepLinkUrl: cursorId.map { "https://open.spotify.com/track/\($0)" },
                usesRemotePlaybackWakeEndpoint: false
            )
        }

        let cleanExisting: String?
        if let existingVipiRadioPlaylistId,
            MediaLinkExtractor.isValidSpotifyBase62Id(existingVipiRadioPlaylistId)
        {
            cleanExisting = existingVipiRadioPlaylistId
        } else {
            cleanExisting = nil
        }
        let targetPlaylistId = cleanExisting ?? placeholderNewPlaylistId
        var steps: [SpotifyApiStep] = []
        if cleanExisting == nil {
            steps.append(SpotifyApiStep(method: "POST", path: "/v1/me/playlists"))
        }
        steps.append(SpotifyApiStep(method: "PUT", path: "/v1/playlists/\(targetPlaylistId)/items"))

        return SpotifyHandoffPlan(
            sessionState: .active,
            requiresInlineReconnectPrompt: false,
            trackUris: validIds.map { "spotify:track:\($0)" },
            cursorTrackId: cursorId,
            apiSteps: steps,
            deepLinkUrl:
                "https://open.spotify.com/track/\(cursorId)?context=spotify:playlist:\(targetPlaylistId)",
            usesRemotePlaybackWakeEndpoint: false
        )
    }
}
