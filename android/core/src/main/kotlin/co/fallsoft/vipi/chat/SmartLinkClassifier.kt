package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.BilingualSearchMatcher
import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** Category buckets for Vipi's per-chat Smart Media & Link Drawer. */
enum class DrawerBucket(val wire: String) {
    MUSIC("music"),
    VIDEO("video"),
    SOCIAL("social"),
    PLACES("places"),
    ARTICLES("articles"),
    PHOTOS("photos"),
    VOICE("voice");

    val isLinkBucket: Boolean
        get() = this != PHOTOS && this != VOICE

    /** Articles & Web open in Vipi's Hybrid Immersion Browser; service links launch natively. */
    val opensInImmersionBrowser: Boolean
        get() = this == ARTICLES

    companion object {
        val displayOrder: List<DrawerBucket> =
            listOf(MUSIC, VIDEO, SOCIAL, PLACES, ARTICLES, PHOTOS, VOICE)

        fun fromWire(value: String?): DrawerBucket? = entries.firstOrNull {
            it.wire.equals(value, ignoreCase = true)
        }
    }
}

/** Deterministic local classification result for a validated public `https://` URL. */
data class ClassifiedLink(
    val url: String,
    val host: String,
    val bucket: DrawerBucket,
    val serviceLabel: String,
    val subtype: String? = null,
    val title: String,
    val hasSnapshotTitle: Boolean = false,
)

/**
 * Pure JVM deterministic local URL classifier, bare-URL extractor, and search matcher for Vipi's
 * per-chat Smart Media & Link Drawer. Zero network calls, zero Android dependencies.
 */
object SmartLinkClassifier {
    private val httpsUrlPattern = Regex("""https://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val whitespacePattern = Regex("""\s+""")
    private val coordinatesPattern = Regex("""^-?\d+(?:\.\d+)?\s*,\s*-?\d+(?:\.\d+)?$""")
    private val eventbriteTicketsSuffix = Regex("""-tickets-\d+$""", RegexOption.IGNORE_CASE)
    private val spotifyLocaleSegment =
        Regex("""^intl-[a-z]{2}(?:-[a-z]{2})?$""", RegexOption.IGNORE_CASE)
    private val twoLetterCountry = Regex("""^[a-z]{2}$""", RegexOption.IGNORE_CASE)

    private val reservedXSegments =
        setOf(
            "i",
            "home",
            "explore",
            "search",
            "hashtag",
            "intent",
            "share",
            "compose",
            "settings",
            "notifications",
            "messages",
            "login",
            "signup",
            "tos",
            "privacy",
            "about",
        )
    private val reservedInstagramSegments =
        setOf(
            "p",
            "reel",
            "reels",
            "stories",
            "explore",
            "accounts",
            "direct",
            "tv",
            "audio",
            "about",
            "legal",
            "developer",
        )
    private val reservedSoundCloudSegments =
        setOf(
            "discover",
            "stream",
            "search",
            "charts",
            "upload",
            "you",
            "messages",
            "notifications",
            "settings",
            "pages",
            "terms-of-use",
        )
    private val reservedTwitchSegments =
        setOf("directory", "videos", "clip", "downloads", "jobs", "turbo", "wallet", "settings")

    /**
     * Strict public `https://` allowlist rejecting hostile schemes, credentials, ports, and
     * local/private hosts.
     */
    fun isValidPublicHttpsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.any(Char::isISOControl)) return false
        val authority =
            trimmed
                .substringAfter("://", "")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
        if (authority.isEmpty() || '@' in authority) return false
        return ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(trimmed)
    }

    /**
     * Classifies [url] locally using host/path heuristics and optional sender-captured
     * [snapshotTitle] and [snapshotSiteName]. Returns `null` if [url] fails the URL policy.
     */
    fun classify(
        url: String,
        snapshotTitle: String? = null,
        snapshotSiteName: String? = null,
    ): ClassifiedLink? {
        val trimmedUrl = url.trim()
        if (!isValidPublicHttpsUrl(trimmedUrl)) return null
        val uri = runCatching { URI(trimmedUrl) }.getOrNull() ?: return null
        val rawHost = uri.host?.lowercase(Locale.ROOT) ?: return null
        val cleanHost = stripCommonSubdomain(rawHost)
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val query = parseQueryParams(uri.rawQuery)

        val cleanSnapshotTitle = cleanHeader(snapshotTitle, 160)
        val cleanSiteName = cleanHeader(snapshotSiteName, 64)
        val match =
            classifyMusic(rawHost, cleanHost, segments, query)
                ?: classifyVideo(rawHost, cleanHost, segments)
                ?: classifySocial(rawHost, cleanHost, segments)
                ?: classifyPlaces(rawHost, cleanHost, segments, query)
                ?: classifyArticle(cleanHost, segments, cleanSiteName)

        return ClassifiedLink(
            url = trimmedUrl,
            host = cleanHost,
            bucket = match.bucket,
            serviceLabel = match.serviceLabel,
            subtype = match.subtype,
            title = cleanSnapshotTitle ?: match.fallbackTitle,
            hasSnapshotTitle = cleanSnapshotTitle != null,
        )
    }

    /**
     * Extracts validated public `https://` URLs from [text], trimming punctuation & deduplicating.
     */
    fun extractPublicHttpsUrls(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        val results = mutableListOf<String>()
        for (match in httpsUrlPattern.findAll(text)) {
            val cleaned = trimTrailingUrlPunctuation(match.value)
            if (isValidPublicHttpsUrl(cleaned) && seen.add(canonicalDedupeKey(cleaned))) {
                results += cleaned
            }
        }
        return results
    }

    /** Extracts and classifies unique links combining optional snapshot and bare body URLs. */
    fun extractLinks(
        text: String,
        snapshotUrl: String? = null,
        snapshotTitle: String? = null,
        snapshotSiteName: String? = null,
        maxLinks: Int = 8,
    ): List<ClassifiedLink> {
        if (maxLinks <= 0) return emptyList()
        val seen = LinkedHashSet<String>()
        val results = mutableListOf<ClassifiedLink>()
        if (!snapshotUrl.isNullOrBlank()) {
            classify(snapshotUrl, snapshotTitle, snapshotSiteName)?.let { link ->
                if (seen.add(canonicalDedupeKey(link.url))) results += link
            }
        }
        for (bareUrl in extractPublicHttpsUrls(text)) {
            if (results.size >= maxLinks) break
            if (!seen.add(canonicalDedupeKey(bareUrl))) continue
            classify(bareUrl)?.let { results += it }
        }
        return results
    }

    /** Builds a compact non-URL caption excerpt (never stores full 32 KiB bodies). */
    fun surroundingSnippet(text: String, url: String, maxLength: Int = 120): String? {
        if (text.isBlank() || maxLength <= 0) return null
        val cleaned =
            httpsUrlPattern
                .replace(text.replace(url, " "), " ")
                .replace(whitespacePattern, " ")
                .trim()
        if (cleaned.isEmpty()) return null
        return if (cleaned.length <= maxLength) cleaned
        else cleaned.take(maxLength - 1).trimEnd() + "…"
    }

    /** Formats a media duration in milliseconds into `m:ss` (e.g. `42_000` -> `0:42`). */
    fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L) + 500L) / 1000L
        return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L)
    }

    /** Diacritic- and case-insensitive local search matching across all drawer card fields. */
    fun matchesQuery(
        query: String,
        title: String? = null,
        translatedTitle: String? = null,
        host: String? = null,
        serviceLabel: String? = null,
        subtype: String? = null,
        snippet: String? = null,
        senderName: String? = null,
        transcript: String? = null,
    ): Boolean =
        BilingualSearchMatcher.matches(
            query,
            listOf(
                title,
                translatedTitle,
                host,
                serviceLabel,
                subtype,
                snippet,
                senderName,
                transcript,
            ),
        )

    private data class BucketMatch(
        val bucket: DrawerBucket,
        val serviceLabel: String,
        val subtype: String?,
        val fallbackTitle: String,
    )

    private fun music(service: String, subtype: String?) =
        BucketMatch(DrawerBucket.MUSIC, service, subtype, joinServiceSubtype(service, subtype))

    private fun video(
        service: String,
        subtype: String?,
        fallback: String = joinServiceSubtype(service, subtype),
    ) = BucketMatch(DrawerBucket.VIDEO, service, subtype, fallback)

    private fun social(service: String, subtype: String?) =
        BucketMatch(DrawerBucket.SOCIAL, service, subtype, joinServiceSubtype(service, subtype))

    private fun place(service: String, subtype: String?) =
        BucketMatch(DrawerBucket.PLACES, service, subtype, joinServiceSubtype(service, subtype))

    private fun classifyMusic(
        rawHost: String,
        cleanHost: String,
        segments: List<String>,
        query: Map<String, String>,
    ): BucketMatch? {
        if (
            rawHost in setOf("open.spotify.com", "play.spotify.com", "spotify.link") ||
                cleanHost == "spotify.com"
        ) {
            val segs =
                if (segments.firstOrNull()?.let(spotifyLocaleSegment::matches) == true)
                    segments.drop(1)
                else segments
            val subtype =
                when (segs.firstOrNull()?.lowercase(Locale.ROOT)) {
                    "track" -> "Track"
                    "album" -> "Album"
                    "playlist" -> "Playlist"
                    "artist" -> "Artist"
                    "episode" -> "Episode"
                    "show" -> "Podcast"
                    else -> null
                }
            return music("Spotify", subtype)
        }
        if (rawHost == "music.apple.com") {
            val segs =
                if (segments.firstOrNull()?.let(twoLetterCountry::matches) == true) segments.drop(1)
                else segments
            val kind = segs.firstOrNull()?.lowercase(Locale.ROOT)
            val subtype =
                when {
                    kind == "song" || (kind == "album" && !query["i"].isNullOrBlank()) -> "Song"
                    kind == "album" -> "Album"
                    kind == "playlist" -> "Playlist"
                    kind == "artist" -> "Artist"
                    kind == "station" -> "Station"
                    else -> null
                }
            return music("Apple Music", subtype)
        }
        if (rawHost == "music.youtube.com") {
            val subtype =
                when (segments.firstOrNull()?.lowercase(Locale.ROOT)) {
                    "watch" -> "Track"
                    "playlist" -> "Playlist"
                    "channel" -> "Artist"
                    "browse" -> "Album"
                    else -> null
                }
            return music("YouTube Music", subtype)
        }
        if (matchesDomain(rawHost, "soundcloud.com")) {
            val lower = segments.map { it.lowercase(Locale.ROOT) }
            val subtype =
                when {
                    "sets" in lower -> "Playlist"
                    lower.size >= 2 && lower[0] !in reservedSoundCloudSegments -> "Track"
                    else -> null
                }
            return music("SoundCloud", subtype)
        }
        if (matchesDomain(rawHost, "bandcamp.com")) {
            val subtype =
                when (segments.firstOrNull()?.lowercase(Locale.ROOT)) {
                    "track" -> "Track"
                    "album" -> "Album"
                    else -> null
                }
            return music("Bandcamp", subtype)
        }
        if (matchesDomain(rawHost, "tidal.com")) {
            val lower = segments.map { it.lowercase(Locale.ROOT) }
            val subtype =
                when {
                    "track" in lower -> "Track"
                    "album" in lower -> "Album"
                    "playlist" in lower -> "Playlist"
                    "artist" in lower -> "Artist"
                    else -> null
                }
            return music("TIDAL", subtype)
        }
        return null
    }

    private fun classifyVideo(
        rawHost: String,
        cleanHost: String,
        segments: List<String>,
    ): BucketMatch? {
        if (cleanHost == "youtube.com" || cleanHost == "youtu.be") {
            val subtype =
                when (segments.firstOrNull()?.lowercase(Locale.ROOT)) {
                    "shorts" -> "Short"
                    "live" -> "Live"
                    "playlist" -> "Playlist"
                    else -> null
                }
            return video("YouTube", subtype)
        }
        if (matchesDomain(rawHost, "tiktok.com")) {
            val handle =
                segments
                    .firstOrNull()
                    ?.takeIf { it.startsWith('@') && it.length in 2..32 }
                    ?.let(::decodePart)
            return video("TikTok", handle)
        }
        if (matchesDomain(rawHost, "vimeo.com")) return video("Vimeo", null, "Vimeo")
        if (matchesDomain(rawHost, "twitch.tv")) {
            val first = segments.firstOrNull()?.lowercase(Locale.ROOT)
            val subtype =
                when {
                    rawHost == "clips.twitch.tv" || first == "clip" || "clip" in segments -> "Clip"
                    first == "videos" -> "Video"
                    first != null && first !in reservedTwitchSegments ->
                        decodePart(segments[0]).takeIf { it.isNotBlank() }?.take(32)
                    else -> null
                }
            return video("Twitch", subtype)
        }
        if (cleanHost == "instagram.com") {
            val first = segments.firstOrNull()?.lowercase(Locale.ROOT)
            val second = segments.getOrNull(1)?.lowercase(Locale.ROOT)
            if (first in setOf("reel", "reels") || second in setOf("reel", "reels")) {
                return video("Instagram", "Reel", "Instagram Reel")
            }
        }
        return null
    }

    private fun classifySocial(
        rawHost: String,
        cleanHost: String,
        segments: List<String>,
    ): BucketMatch? {
        if (cleanHost == "instagram.com") {
            val first = segments.firstOrNull()
            val firstLower = first?.lowercase(Locale.ROOT)
            val subtype =
                when {
                    firstLower == "p" -> "Post"
                    firstLower == "stories" ->
                        segments
                            .getOrNull(1)
                            ?.takeIf { it.isNotBlank() }
                            ?.let { "@${decodePart(it)}" } ?: "Story"
                    first != null && firstLower !in reservedInstagramSegments ->
                        "@${decodePart(first).removePrefix("@")}".take(33)
                    else -> null
                }
            return social("Instagram", subtype)
        }
        if (cleanHost == "x.com" || cleanHost == "twitter.com") {
            val first = segments.firstOrNull()
            val handle =
                first
                    ?.takeIf { it.lowercase(Locale.ROOT) !in reservedXSegments }
                    ?.let { decodePart(it).removePrefix("@").trim() }
                    ?.takeIf { it.isNotEmpty() && it.length <= 32 }
                    ?.let { "@$it" }
            return social("X", handle)
        }
        if (cleanHost == "threads.net" || cleanHost == "threads.com") {
            val handle =
                segments
                    .firstOrNull()
                    ?.takeIf { it.startsWith('@') && it.length in 2..33 }
                    ?.let(::decodePart)
            return social("Threads", handle)
        }
        if (matchesDomain(rawHost, "reddit.com") || cleanHost == "redd.it") {
            val first = segments.firstOrNull()?.lowercase(Locale.ROOT)
            val second = segments.getOrNull(1)?.let(::decodePart)?.takeIf { it.isNotBlank() }
            val subtype =
                when {
                    first == "r" && second != null -> "r/${second.take(40)}"
                    (first == "u" || first == "user") && second != null -> "u/${second.take(40)}"
                    else -> null
                }
            return social("Reddit", subtype)
        }
        if (cleanHost == "bsky.app") {
            val profile = segments.getOrNull(1)?.let(::decodePart)?.takeIf { it.isNotBlank() }
            val subtype =
                if (
                    segments.firstOrNull()?.equals("profile", true) == true &&
                        profile != null &&
                        !profile.startsWith("did:")
                ) {
                    "@${profile.removePrefix("@")}".take(48)
                } else null
            return social("Bluesky", subtype)
        }
        return null
    }

    private fun classifyPlaces(
        rawHost: String,
        cleanHost: String,
        segments: List<String>,
        query: Map<String, String>,
    ): BucketMatch? {
        val isGoogleMaps =
            rawHost == "maps.google.com" ||
                rawHost == "maps.app.goo.gl" ||
                ((cleanHost == "google.com" || cleanHost.startsWith("google.")) &&
                    segments.firstOrNull()?.equals("maps", ignoreCase = true) == true)
        if (isGoogleMaps) {
            val placeIdx = segments.indexOfFirst { it.equals("place", ignoreCase = true) }
            val placeName =
                (if (placeIdx >= 0) segments.getOrNull(placeIdx + 1) else null)?.let(
                    ::cleanPlaceName
                ) ?: (query["q"] ?: query["query"])?.let(::cleanPlaceName)
            return place("Google Maps", placeName)
        }
        if (rawHost == "maps.apple.com") {
            return place(
                "Apple Maps",
                (query["q"] ?: query["name"] ?: query["address"])?.let(::cleanPlaceName),
            )
        }
        if (matchesDomain(rawHost, "yelp.com")) {
            val idx = segments.indexOfFirst { it.equals("biz", ignoreCase = true) }
            return place(
                "Yelp",
                if (idx >= 0) segments.getOrNull(idx + 1)?.let(::humanizeSlug) else null,
            )
        }
        if (matchesDomain(rawHost, "opentable.com")) {
            val idx = segments.indexOfFirst { it.equals("r", ignoreCase = true) }
            return place(
                "OpenTable",
                if (idx >= 0) segments.getOrNull(idx + 1)?.let(::humanizeSlug) else null,
            )
        }
        if (matchesDomain(rawHost, "resy.com")) {
            val idx = segments.indexOfFirst { it.equals("cities", ignoreCase = true) }
            val venue =
                if (idx >= 0) {
                    val seg2 = segments.getOrNull(idx + 2)
                    val target =
                        if (seg2.equals("venues", true)) segments.getOrNull(idx + 3) else seg2
                    target?.let(::humanizeSlug)
                } else null
            return place("Resy", venue)
        }
        if (matchesDomain(rawHost, "airbnb.com")) {
            val subtype =
                when (segments.firstOrNull()?.lowercase(Locale.ROOT)) {
                    "rooms" -> "Stay"
                    "experiences" -> "Experience"
                    else -> null
                }
            return place("Airbnb", subtype)
        }
        if (matchesDomain(rawHost, "eventbrite.com")) {
            val idx = segments.indexOfFirst { it.equals("e", ignoreCase = true) }
            val name =
                if (idx >= 0) {
                    segments
                        .getOrNull(idx + 1)
                        ?.replace(eventbriteTicketsSuffix, "")
                        ?.let(::humanizeSlug)
                } else null
            return place("Eventbrite", name)
        }
        if (cleanHost == "lu.ma") return place("Luma", null)
        return null
    }

    private fun classifyArticle(
        cleanHost: String,
        segments: List<String>,
        snapshotSiteName: String?,
    ): BucketMatch {
        val service = snapshotSiteName ?: cleanHost
        val slug =
            segments
                .lastOrNull()
                ?.substringBeforeLast('.')
                ?.takeIf { it.length in 4..80 && it.any(Char::isLetter) && '-' in it }
                ?.let(::humanizeSlug)
        return BucketMatch(DrawerBucket.ARTICLES, service, null, slug ?: service)
    }

    private fun cleanHeader(value: String?, maxLen: Int): String? =
        value
            ?.replace(whitespacePattern, " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it.none(Char::isISOControl) }
            ?.take(maxLen)

    private fun matchesDomain(rawHost: String, domain: String): Boolean =
        rawHost == domain || rawHost.endsWith(".$domain")

    private fun stripCommonSubdomain(rawHost: String): String =
        when {
            rawHost.startsWith("www.") -> rawHost.removePrefix("www.")
            rawHost.startsWith("mobile.") -> rawHost.removePrefix("mobile.")
            rawHost.startsWith("m.") -> rawHost.removePrefix("m.")
            else -> rawHost
        }

    private fun joinServiceSubtype(service: String, subtype: String?): String =
        if (subtype.isNullOrBlank()) service else "$service · $subtype"

    private fun trimTrailingUrlPunctuation(raw: String): String {
        var link = raw.trimEnd('.', ',', '!', ';', ':')
        while (link.endsWith(')') && link.count { it == ')' } > link.count { it == '(' }) link =
            link.dropLast(1)
        while (link.endsWith(']') && link.count { it == ']' } > link.count { it == '[' }) link =
            link.dropLast(1)
        while (link.endsWith('}') && link.count { it == '}' } > link.count { it == '{' }) link =
            link.dropLast(1)
        return link.trimEnd('.', ',', '!', ';', ':')
    }

    private fun canonicalDedupeKey(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.rawPath.orEmpty().trimEnd('/')
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host$path$query"
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = decodePart(pair.substring(0, idx)).lowercase(Locale.ROOT)
            if (key.isNotEmpty() && key !in out) out[key] = decodePart(pair.substring(idx + 1))
        }
        return out
    }

    private fun decodePart(raw: String): String = runCatching {
        URLDecoder.decode(raw, "UTF-8")
    }
        .getOrDefault(raw)

    private fun cleanPlaceName(raw: String): String? {
        val cleaned = decodePart(raw).replace('+', ' ').replace(whitespacePattern, " ").trim()
        if (
            cleaned.isEmpty() ||
                cleaned.any(Char::isISOControl) ||
                coordinatesPattern.matches(cleaned)
        ) {
            return null
        }
        return cleaned.take(64)
    }

    private fun humanizeSlug(rawSlug: String): String? {
        val normalized =
            decodePart(rawSlug)
                .replace('-', ' ')
                .replace('_', ' ')
                .replace(whitespacePattern, " ")
                .trim()
        if (
            normalized.isEmpty() ||
                normalized.any(Char::isISOControl) ||
                normalized.all { it.isDigit() || it == ' ' }
        ) {
            return null
        }
        return normalized
            .split(' ')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { w ->
                w.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                }
            }
            .take(64)
            .takeIf { it.isNotBlank() }
    }
}
