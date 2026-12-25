package co.fallsoft.vipi.mediaradio

/** Planned YouTube `watch_videos` solo-sequencing launch (`Layer 1`, zero API keys). */
data class YouTubeWatchVideosPlan(
    val startItemId: String,
    val videoIds: List<String>,
    val watchVideosUrl: String,
    val fallbackSingleVideoUrl: String,
    val followRedirectsAutomatically: Boolean = false,
    val cacheable: Boolean = false,
)

/**
 * Validated outcome of resolving YouTube's `303 Location` `TLGG...` anonymous playlist redirect.
 */
data class YouTubeRedirectResolution(
    val launchUrl: String,
    val tlggPlaylistId: String?,
    val usedFallback: Boolean,
    val cacheable: Boolean = false,
)

/**
 * Pure planner & redirect validator for YouTube solo sequencing (`Layer 1`).
 *
 * Slices up to [MAX_VIDEO_IDS] (`50`) validated 11-char IDs starting at the thread cursor, issues a
 * no-redirect request to `watch_videos?video_ids=...`, validates `TLGG...` redirects strictly on
 * allowlisted YouTube HTTPS hosts, enforces `cacheable == false`, and falls back to single-video
 * launch on any network/status/redirect anomaly.
 */
object YouTubeWatchVideosPlanner {
    const val MAX_VIDEO_IDS = 50
    const val WATCH_VIDEOS_PREFIX = "https://www.youtube.com/watch_videos?video_ids="
    private val ALLOWED_REDIRECT_HOSTS = setOf("www.youtube.com", "youtube.com", "m.youtube.com")
    private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)

    fun planFromQueue(
        youtubeQueue: List<MediaQueueItem>,
        cursorItemId: String? = null,
    ): YouTubeWatchVideosPlan? {
        val validItems = youtubeQueue.filter {
            it.link.queueKind == MediaQueueKind.YOUTUBE &&
                MediaLinkExtractor.isValidYouTubeVideoId(it.link.providerTrackId)
        }
        if (validItems.isEmpty()) return null
        val startIndex =
            cursorItemId?.let { target -> validItems.indexOfFirst { it.itemId == target } } ?: 0
        val effectiveStart = if (startIndex >= 0) startIndex else 0
        val slice = validItems.subList(effectiveStart, validItems.size).take(MAX_VIDEO_IDS)
        val startItem = slice.first()
        val videoIds = slice.map { it.link.providerTrackId }
        val startOffsetSuffix =
            startItem.link.startTimestampSec?.let { if (it > 0) "&t=${it}s" else "" }.orEmpty()
        return YouTubeWatchVideosPlan(
            startItemId = startItem.itemId,
            videoIds = videoIds,
            watchVideosUrl = WATCH_VIDEOS_PREFIX + videoIds.joinToString(","),
            fallbackSingleVideoUrl =
                "https://www.youtube.com/watch?v=${startItem.link.providerTrackId}$startOffsetSuffix",
            followRedirectsAutomatically = false,
            cacheable = false,
        )
    }

    fun resolveRedirectOrFallback(
        statusCode: Int?,
        locationHeader: String?,
        expectedFirstVideoId: String,
        fallbackSingleVideoUrl: String,
    ): YouTubeRedirectResolution {
        val fallback =
            YouTubeRedirectResolution(
                launchUrl = fallbackSingleVideoUrl,
                tlggPlaylistId = null,
                usedFallback = true,
                cacheable = false,
            )
        if (statusCode == null || statusCode !in REDIRECT_STATUS_CODES) return fallback
        val rawLoc = locationHeader?.trim().orEmpty()
        if (!rawLoc.regionMatches(0, "https://", 0, 8, ignoreCase = true)) return fallback
        if (rawLoc.any { it.isWhitespace() || it.isISOControl() }) return fallback

        val withoutScheme = rawLoc.substring(8).substringBefore('#')
        val qIdx = withoutScheme.indexOf('?')
        if (qIdx < 0) return fallback
        val hostAndPath = withoutScheme.substring(0, qIdx)
        val rawQuery = withoutScheme.substring(qIdx + 1)
        if ('@' in hostAndPath || '\\' in hostAndPath) return fallback

        val slashIdx = hostAndPath.indexOf('/')
        if (slashIdx < 0) return fallback
        val authority = hostAndPath.substring(0, slashIdx)
        val host =
            if (':' in authority) {
                if (authority.substringAfter(':') != "443") return fallback
                authority.substringBefore(':').lowercase()
            } else {
                authority.lowercase()
            }
        if (host !in ALLOWED_REDIRECT_HOSTS) return fallback
        val path = hostAndPath.substring(slashIdx)
        if (path != "/watch") return fallback

        val params = MediaLinkExtractor.parseQueryPairs(rawQuery)
        val videoId = params.firstOrNull { it.first == "v" }?.second.orEmpty()
        val listId = params.firstOrNull { it.first == "list" }?.second.orEmpty()
        if (
            !MediaLinkExtractor.isValidYouTubeVideoId(videoId) ||
                (MediaLinkExtractor.isValidYouTubeVideoId(expectedFirstVideoId) &&
                    videoId != expectedFirstVideoId) ||
                !isValidTlggListId(listId)
        ) {
            return fallback
        }
        return YouTubeRedirectResolution(
            launchUrl = "https://www.youtube.com/watch?v=$videoId&list=$listId",
            tlggPlaylistId = listId,
            usedFallback = false,
            cacheable = false,
        )
    }

    fun isValidTlggListId(raw: String): Boolean =
        raw.startsWith("TLGG") &&
            raw.length in 8..128 &&
            raw.all {
                it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-'
            }
}

/** Platform target for Layer 2 Apple Music `SystemMusicPlayer` planner. */
enum class ClientOsPlatform(val wireName: String) {
    IOS("ios"),
    ANDROID("android");

    companion object {
        fun fromWire(raw: String?): ClientOsPlatform? = entries.firstOrNull { it.wireName == raw }
    }
}

/**
 * Planned iOS `SystemMusicPlayer.shared` queue handoff & storefront equivalence decision (`Layer
 * 2`).
 */
data class AppleMusicQueuePlan(
    val supportedOnPlatform: Boolean,
    val songIds: List<String>,
    val needsFindEquivalents: Boolean,
    val shouldAppendTailLive: Boolean,
)

/**
 * Pure Layer 2 Apple Music planner (iOS `SystemMusicPlayer.shared` + `.findEquivalents`; skipped on
 * Android due to unmaintained Android MusicKit SDK).
 */
object AppleMusicQueuePlanner {
    fun planQueueHandoff(
        platform: ClientOsPlatform,
        userStorefront: String?,
        itemsFromCursor: List<MediaQueueItem>,
        threadId: String,
        activePlayingThreadId: String? = null,
        currentSystemEntryItemId: String? = null,
        allThreadMusicItemIds: Set<String> = emptySet(),
    ): AppleMusicQueuePlan {
        if (platform != ClientOsPlatform.IOS) {
            return AppleMusicQueuePlan(
                supportedOnPlatform = false,
                songIds = emptyList(),
                needsFindEquivalents = false,
                shouldAppendTailLive = false,
            )
        }
        val cleanUserSf = userStorefront?.trim()?.lowercase()?.takeIf { it.length == 2 }
        val appleItems = itemsFromCursor.filter {
            it.link.provider == MediaLinkProvider.APPLE_MUSIC &&
                MediaLinkExtractor.isValidAppleNumericId(it.link.providerTrackId)
        }
        val needsEquivalents =
            cleanUserSf == null ||
                appleItems.any { item ->
                    val itemSf = item.link.storefront?.lowercase()
                    itemSf == null || itemSf != cleanUserSf
                }
        val ownsActivePlayback =
            activePlayingThreadId != null &&
                activePlayingThreadId == threadId &&
                currentSystemEntryItemId != null &&
                currentSystemEntryItemId in allThreadMusicItemIds
        return AppleMusicQueuePlan(
            supportedOnPlatform = true,
            songIds = appleItems.map { it.link.providerTrackId },
            needsFindEquivalents = appleItems.isNotEmpty() && needsEquivalents,
            shouldAppendTailLive = ownsActivePlayback,
        )
    }
}

/** OAuth PKCE session health state for Spotify Non-Streaming SDA (`Layer 3`). */
enum class SpotifySessionState(val wireName: String) {
    ACTIVE("active"),
    RECONNECT_REQUIRED("reconnect_required"),
    NOT_CONNECTED("not_connected"),
}

/** Planned HTTP write step for reusable `"Vipi Radio"` Spotify playlist sync (`Layer 3`). */
data class SpotifyApiStep(
    val method: String,
    val path: String,
)

/** Outcome of planning a Spotify Non-Streaming SDA 100-track playlist handoff (`Layer 3`). */
data class SpotifyHandoffPlan(
    val sessionState: SpotifySessionState,
    val requiresInlineReconnectPrompt: Boolean,
    val trackUris: List<String>,
    val cursorTrackId: String?,
    val apiSteps: List<SpotifyApiStep>,
    val deepLinkUrl: String?,
    val usesRemotePlaybackWakeEndpoint: Boolean = false,
)

/**
 * Pure planner & policy guard for Spotify Non-Streaming SDA (`Layer 3`).
 *
 * Strictly forbids `streaming`, `app-remote-control`, and `user-modify-playback-state` scopes as
 * well as `/v1/me/player/play` or `/v1/me/player/queue` endpoints so Vipi never wakes remote
 * Spotify Connect speakers and remains legally classified as a Non-Streaming SDA.
 */
object SpotifyNonStreamingPlanner {
    const val MAX_PLAYLIST_WINDOW = 100
    const val DEFAULT_PLAYLIST_NAME = "Vipi Radio"
    const val REFRESH_TOKEN_MAX_AGE_MS = 180L * 24L * 60L * 60L * 1_000L
    const val PLACEHOLDER_NEW_PLAYLIST_ID = "{new_playlist_id}"

    val ALLOWED_NON_STREAMING_SCOPES: Set<String> =
        setOf(
            "playlist-read-private",
            "playlist-modify-private",
            "user-read-currently-playing",
        )

    val FORBIDDEN_STREAMING_SCOPES: Set<String> =
        setOf(
            "streaming",
            "app-remote-control",
            "user-modify-playback-state",
            "user-read-playback-state",
        )

    fun areScopesCompliant(requestedScopes: Collection<String>): Boolean {
        if (requestedScopes.isEmpty()) return false
        val normalized = requestedScopes.map { it.trim().lowercase() }
        return normalized.none { it in FORBIDDEN_STREAMING_SCOPES } &&
            normalized.all { it in ALLOWED_NON_STREAMING_SCOPES }
    }

    /**
     * Verifies that an outbound Spotify Web API call strictly adheres to Non-Streaming SDA bounds
     * (never invoking `/v1/me/player/play`, `/v1/me/player/queue`, or Connect transfer endpoints).
     */
    fun isAllowedNonStreamingEndpoint(method: String, path: String): Boolean {
        val upperMethod = method.trim().uppercase()
        val cleanPath = path.trim().substringBefore('?')
        if (cleanPath.startsWith("/v1/me/player")) {
            return upperMethod == "GET" && cleanPath == "/v1/me/player/currently-playing"
        }
        if (cleanPath == "/v1/me/playlists") {
            return upperMethod == "GET" || upperMethod == "POST"
        }
        if (cleanPath == "/v1/search") {
            return upperMethod == "GET"
        }
        val playlistItemsMatch =
            cleanPath.startsWith("/v1/playlists/") && cleanPath.endsWith("/items")
        if (playlistItemsMatch) {
            val mid = cleanPath.removePrefix("/v1/playlists/").removeSuffix("/items")
            return (mid == PLACEHOLDER_NEW_PLAYLIST_ID ||
                MediaLinkExtractor.isValidSpotifyBase62Id(mid)) &&
                upperMethod in setOf("GET", "POST", "PUT", "DELETE")
        }
        return false
    }

    fun evaluateSessionState(
        hasRefreshToken: Boolean,
        tokenIssuedAtMs: Long?,
        nowMs: Long,
        lastOAuthErrorCode: String? = null,
    ): SpotifySessionState {
        if (!hasRefreshToken || tokenIssuedAtMs == null) {
            return SpotifySessionState.NOT_CONNECTED
        }
        val err = lastOAuthErrorCode?.trim()?.lowercase()
        if (err == "invalid_grant" || err == "refresh_token_revoked") {
            return SpotifySessionState.RECONNECT_REQUIRED
        }
        if (nowMs - tokenIssuedAtMs >= REFRESH_TOKEN_MAX_AGE_MS) {
            return SpotifySessionState.RECONNECT_REQUIRED
        }
        return SpotifySessionState.ACTIVE
    }

    fun planHandoff(
        sessionState: SpotifySessionState,
        spotifyTrackIdsFromCursor: List<String>,
        existingVipiRadioPlaylistId: String? = null,
    ): SpotifyHandoffPlan {
        val validIds =
            spotifyTrackIdsFromCursor
                .filter(MediaLinkExtractor::isValidSpotifyBase62Id)
                .take(MAX_PLAYLIST_WINDOW)
        val cursorId = validIds.firstOrNull()

        if (sessionState == SpotifySessionState.RECONNECT_REQUIRED) {
            return SpotifyHandoffPlan(
                sessionState = sessionState,
                requiresInlineReconnectPrompt = true,
                trackUris = emptyList(),
                cursorTrackId = cursorId,
                apiSteps = emptyList(),
                deepLinkUrl = null,
                usesRemotePlaybackWakeEndpoint = false,
            )
        }
        if (sessionState == SpotifySessionState.NOT_CONNECTED || cursorId == null) {
            return SpotifyHandoffPlan(
                sessionState = sessionState,
                requiresInlineReconnectPrompt = false,
                trackUris = emptyList(),
                cursorTrackId = cursorId,
                apiSteps = emptyList(),
                deepLinkUrl = cursorId?.let { "https://open.spotify.com/track/$it" },
                usesRemotePlaybackWakeEndpoint = false,
            )
        }

        val cleanExistingPlaylist =
            existingVipiRadioPlaylistId?.takeIf(MediaLinkExtractor::isValidSpotifyBase62Id)
        val targetPlaylistId = cleanExistingPlaylist ?: PLACEHOLDER_NEW_PLAYLIST_ID
        val steps = ArrayList<SpotifyApiStep>(2)
        if (cleanExistingPlaylist == null) {
            steps.add(SpotifyApiStep(method = "POST", path = "/v1/me/playlists"))
        }
        steps.add(SpotifyApiStep(method = "PUT", path = "/v1/playlists/$targetPlaylistId/items"))

        return SpotifyHandoffPlan(
            sessionState = SpotifySessionState.ACTIVE,
            requiresInlineReconnectPrompt = false,
            trackUris = validIds.map { "spotify:track:$it" },
            cursorTrackId = cursorId,
            apiSteps = steps,
            deepLinkUrl =
                "https://open.spotify.com/track/$cursorId?context=spotify:playlist:$targetPlaylistId",
            usesRemotePlaybackWakeEndpoint = false,
        )
    }
}
