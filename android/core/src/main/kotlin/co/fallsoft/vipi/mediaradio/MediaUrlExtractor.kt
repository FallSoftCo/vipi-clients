package co.fallsoft.vipi.mediaradio

/** User-configured music service preference stored in `"Me"` / Capability Atlas (`Layer 0`). */
enum class MusicProviderPreference(val wireName: String) {
    SPOTIFY("spotify"),
    APPLE_MUSIC("apple_music"),
    NONE("none");

    companion object {
        fun fromWire(raw: String?): MusicProviderPreference =
            entries.firstOrNull { it.wireName == raw } ?: NONE

        fun parseStrict(raw: String?): MusicProviderPreference? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/** Per-thread media queue partition (`YouTube` is NEVER mixed into [MUSIC]). */
enum class MediaQueueKind(val wireName: String) {
    MUSIC("music_queue"),
    YOUTUBE("youtube_queue");

    companion object {
        fun fromWire(raw: String?): MediaQueueKind? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Canonical link provider extracted by [MediaLinkExtractor]. */
enum class MediaLinkProvider(val wireName: String, val queueKind: MediaQueueKind) {
    SPOTIFY("spotify", MediaQueueKind.MUSIC),
    APPLE_MUSIC("apple_music", MediaQueueKind.MUSIC),
    YOUTUBE("youtube", MediaQueueKind.YOUTUBE);

    companion object {
        fun fromWire(raw: String?): MediaLinkProvider? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Deterministic security and structural rejection reasons returned by [MediaLinkExtractor]. */
enum class MediaUrlRejectionReason(val wireName: String) {
    EMPTY_OR_OVERSIZE("empty_or_oversize"),
    CONTROL_OR_WHITESPACE("control_or_whitespace"),
    UNSAFE_SCHEME("unsafe_scheme"),
    NON_HTTPS_SCHEME("non_https_scheme"),
    EMBEDDED_CREDENTIALS("embedded_credentials"),
    DISALLOWED_PORT("disallowed_port"),
    UNTRUSTED_HOST("untrusted_host"),
    UNSUPPORTED_RESOURCE_KIND("unsupported_resource_kind"),
    INVALID_TRACK_ID("invalid_track_id"),
    MISSING_SONG_ID("missing_song_id"),
    INVALID_VIDEO_ID("invalid_video_id"),
}

/** Validated, tracking-stripped media link assigned to a deterministic [MediaQueueKind]. */
data class ExtractedMediaLink(
    val provider: MediaLinkProvider,
    val queueKind: MediaQueueKind,
    val providerTrackId: String,
    val canonicalUrl: String,
    val storefront: String? = null,
    val startTimestampSec: Int? = null,
)

/** Outcome of inspecting a candidate URL or URI string. */
data class MediaLinkExtractionOutcome(
    val link: ExtractedMediaLink?,
    val rejectionReason: MediaUrlRejectionReason?,
) {
    val isAccepted: Boolean
        get() = link != null && rejectionReason == null
}

/**
 * Pure, zero-network URL/URI extractor for Spotify, Apple Music, and YouTube (`Layer 0`).
 *
 * Strips tracking parameters (`si`, `utm_*`, `nd`, `ls`, `app`, `at`, `ct`, `feature`, `pp`),
 * normalizes international Spotify paths (`/intl-es/track/...`) and `spotify:track:<22>` URIs,
 * extracts YouTube start offsets (`t=`), and rejects unsafe schemes, credentials, ports, IP hosts,
 * and SSRF/lookalike domains (`evil-youtube.com`, `spotify.com.evil.tld`).
 */
object MediaLinkExtractor {
    const val MAX_URL_UTF8_BYTES = 2_048
    const val MAX_EXTRACTED_LINKS_PER_MESSAGE = 16
    const val MAX_YOUTUBE_START_SEC = 86_400

    private val SPOTIFY_HOSTS = setOf("open.spotify.com", "play.spotify.com")
    private val APPLE_MUSIC_HOSTS = setOf("music.apple.com", "geo.music.apple.com")
    private val YOUTUBE_WEB_HOSTS =
        setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
    private val DANGEROUS_SCHEMES =
        setOf("javascript", "vbscript", "data", "file", "blob", "intent", "about", "chrome", "ftp")

    fun extract(rawInput: String): ExtractedMediaLink? = inspect(rawInput).link

    fun inspect(rawInput: String): MediaLinkExtractionOutcome {
        val trimmed = trimUnicodeWhitespace(rawInput)
        val utf8Len = trimmed.toByteArray(Charsets.UTF_8).size
        if (trimmed.isEmpty() || utf8Len > MAX_URL_UTF8_BYTES) {
            return reject(MediaUrlRejectionReason.EMPTY_OR_OVERSIZE)
        }
        if (containsDisallowedControlOrWhitespace(trimmed)) {
            return reject(MediaUrlRejectionReason.CONTROL_OR_WHITESPACE)
        }

        val colonIdx = trimmed.indexOf(':')
        if (colonIdx <= 0) {
            return reject(MediaUrlRejectionReason.UNSAFE_SCHEME)
        }
        val scheme = trimmed.substring(0, colonIdx).lowercase()
        if (scheme == "spotify") {
            return inspectSpotifyUri(trimmed.substring(colonIdx + 1))
        }
        if (scheme in DANGEROUS_SCHEMES) {
            return reject(MediaUrlRejectionReason.UNSAFE_SCHEME)
        }
        if (scheme == "http") {
            return if (trimmed.regionMatches(0, "http://", 0, 7, ignoreCase = true)) {
                reject(MediaUrlRejectionReason.NON_HTTPS_SCHEME)
            } else {
                reject(MediaUrlRejectionReason.UNSAFE_SCHEME)
            }
        }
        if (scheme != "https" || !trimmed.regionMatches(0, "https://", 0, 8, ignoreCase = true)) {
            return reject(MediaUrlRejectionReason.UNSAFE_SCHEME)
        }
        return inspectHttpsUrl(trimmed.substring(8))
    }

    /** Extracts deduplicated, validated media links from freeform message text in reading order. */
    fun extractAllFromMessage(text: String): List<ExtractedMediaLink> {
        if (text.isEmpty()) return emptyList()
        val results = ArrayList<ExtractedMediaLink>()
        val seenKeys = HashSet<String>()
        var idx = 0
        while (idx < text.length && results.size < MAX_EXTRACTED_LINKS_PER_MESSAGE) {
            while (idx < text.length && isTokenDelimiter(text[idx])) idx++
            val start = idx
            while (idx < text.length && !isTokenDelimiter(text[idx])) idx++
            if (start < idx) {
                val candidate = trimWrappingPunctuation(text.substring(start, idx))
                val extracted = extract(candidate)
                if (extracted != null) {
                    val key = "${extracted.provider.wireName}:${extracted.providerTrackId}"
                    if (seenKeys.add(key)) {
                        results.add(extracted)
                    }
                }
            }
        }
        return results
    }

    fun isValidSpotifyBase62Id(raw: String): Boolean =
        raw.length == 22 && raw.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }

    fun isValidAppleNumericId(raw: String): Boolean =
        raw.length in 6..18 && raw[0] in '1'..'9' && raw.all { it in '0'..'9' }

    fun isValidYouTubeVideoId(raw: String): Boolean =
        raw.length == 11 &&
            raw.all {
                it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-'
            }

    private fun inspectSpotifyUri(remainder: String): MediaLinkExtractionOutcome {
        if (
            remainder.isEmpty() ||
                remainder.any { it == '/' || it == '?' || it == '#' || it == '\\' || it == '@' }
        ) {
            return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        }
        val parts = remainder.split(':')
        val resourceKind = parts.firstOrNull()?.lowercase().orEmpty()
        if (resourceKind != "track") {
            return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        }
        if (parts.size != 2 || !isValidSpotifyBase62Id(parts[1])) {
            return reject(MediaUrlRejectionReason.INVALID_TRACK_ID)
        }
        val trackId = parts[1]
        return accept(
            ExtractedMediaLink(
                provider = MediaLinkProvider.SPOTIFY,
                queueKind = MediaQueueKind.MUSIC,
                providerTrackId = trackId,
                canonicalUrl = "https://open.spotify.com/track/$trackId",
            )
        )
    }

    private fun inspectHttpsUrl(afterScheme: String): MediaLinkExtractionOutcome {
        val beforeFragment = afterScheme.substringBefore('#')
        val qIdx = beforeFragment.indexOf('?')
        val authorityAndPath = if (qIdx >= 0) beforeFragment.substring(0, qIdx) else beforeFragment
        val rawQuery = if (qIdx >= 0) beforeFragment.substring(qIdx + 1) else null
        if ('\\' in authorityAndPath) {
            return reject(MediaUrlRejectionReason.UNTRUSTED_HOST)
        }
        val slashIdx = authorityAndPath.indexOf('/')
        val authority =
            if (slashIdx >= 0) authorityAndPath.substring(0, slashIdx) else authorityAndPath
        val rawPath = if (slashIdx >= 0) authorityAndPath.substring(slashIdx + 1) else ""
        if (authority.isEmpty()) return reject(MediaUrlRejectionReason.UNTRUSTED_HOST)
        if ('@' in authority) return reject(MediaUrlRejectionReason.EMBEDDED_CREDENTIALS)
        if ('[' in authority || ']' in authority) {
            return reject(MediaUrlRejectionReason.UNTRUSTED_HOST)
        }

        val colonIdx = authority.indexOf(':')
        val hostPart = if (colonIdx >= 0) authority.substring(0, colonIdx) else authority
        if (colonIdx >= 0 && authority.substring(colonIdx + 1) != "443") {
            return reject(MediaUrlRejectionReason.DISALLOWED_PORT)
        }
        val host = hostPart.lowercase()
        if (!isValidPublicHostname(host)) {
            return reject(MediaUrlRejectionReason.UNTRUSTED_HOST)
        }
        val segments = rawPath.split('/').filter { it.isNotEmpty() }
        if (segments.any { !isSafePathSegment(it) }) {
            return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        }
        val queryPairs = parseQueryPairs(rawQuery)

        return when {
            host in SPOTIFY_HOSTS -> inspectSpotifyHttps(segments)
            host in APPLE_MUSIC_HOSTS -> inspectAppleMusicHttps(segments, queryPairs)
            host in YOUTUBE_WEB_HOSTS -> inspectYouTubeWebHttps(host, segments, queryPairs)
            host == "youtu.be" -> inspectYouTubeShortHttps(segments, queryPairs)
            else -> reject(MediaUrlRejectionReason.UNTRUSTED_HOST)
        }
    }

    private fun inspectSpotifyHttps(segments: List<String>): MediaLinkExtractionOutcome {
        val trimmedSegments =
            if (segments.firstOrNull()?.let(::isSpotifyIntlSegment) == true) {
                segments.drop(1)
            } else {
                segments
            }
        if (trimmedSegments.isEmpty() || trimmedSegments[0].lowercase() != "track") {
            return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        }
        if (trimmedSegments.size != 2 || !isValidSpotifyBase62Id(trimmedSegments[1])) {
            return reject(MediaUrlRejectionReason.INVALID_TRACK_ID)
        }
        val trackId = trimmedSegments[1]
        return accept(
            ExtractedMediaLink(
                provider = MediaLinkProvider.SPOTIFY,
                queueKind = MediaQueueKind.MUSIC,
                providerTrackId = trackId,
                canonicalUrl = "https://open.spotify.com/track/$trackId",
            )
        )
    }

    private fun inspectAppleMusicHttps(
        segments: List<String>,
        queryPairs: List<Pair<String, String>>,
    ): MediaLinkExtractionOutcome {
        if (segments.size !in 3..4) {
            return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        }
        val storefront = segments[0].lowercase()
        if (storefront.length != 2 || !storefront.all { it in 'a'..'z' }) {
            return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        }
        val kind = segments[1].lowercase()
        val tailId = segments.last()
        val slugPath = if (segments.size == 4) "/${segments[2]}" else ""
        return when (kind) {
            "album" -> {
                if (!isValidAppleNumericId(tailId)) {
                    return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
                }
                val rawSongId = queryPairs.firstOrNull { it.first == "i" }?.second
                if (rawSongId.isNullOrEmpty()) {
                    return reject(MediaUrlRejectionReason.MISSING_SONG_ID)
                }
                if (!isValidAppleNumericId(rawSongId)) {
                    return reject(MediaUrlRejectionReason.INVALID_TRACK_ID)
                }
                accept(
                    ExtractedMediaLink(
                        provider = MediaLinkProvider.APPLE_MUSIC,
                        queueKind = MediaQueueKind.MUSIC,
                        providerTrackId = rawSongId,
                        canonicalUrl =
                            "https://music.apple.com/$storefront/album$slugPath/$tailId?i=$rawSongId",
                        storefront = storefront,
                    )
                )
            }
            "song" -> {
                if (!isValidAppleNumericId(tailId)) {
                    return reject(MediaUrlRejectionReason.INVALID_TRACK_ID)
                }
                accept(
                    ExtractedMediaLink(
                        provider = MediaLinkProvider.APPLE_MUSIC,
                        queueKind = MediaQueueKind.MUSIC,
                        providerTrackId = tailId,
                        canonicalUrl = "https://music.apple.com/$storefront/song$slugPath/$tailId",
                        storefront = storefront,
                    )
                )
            }
            else -> reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        }
    }

    private fun inspectYouTubeWebHttps(
        host: String,
        segments: List<String>,
        queryPairs: List<Pair<String, String>>,
    ): MediaLinkExtractionOutcome {
        val startSec = extractYouTubeStartSeconds(queryPairs)
        if (segments.size == 1 && segments[0].lowercase() == "watch") {
            val videoId = queryPairs.firstOrNull { it.first == "v" }?.second.orEmpty()
            if (!isValidYouTubeVideoId(videoId)) {
                return reject(MediaUrlRejectionReason.INVALID_VIDEO_ID)
            }
            return acceptYouTube(videoId, startSec)
        }
        val first = segments.firstOrNull()?.lowercase().orEmpty()
        if (
            host != "music.youtube.com" &&
                segments.size == 2 &&
                first in setOf("shorts", "embed", "live")
        ) {
            val videoId = segments[1]
            if (!isValidYouTubeVideoId(videoId)) {
                return reject(MediaUrlRejectionReason.INVALID_VIDEO_ID)
            }
            return acceptYouTube(videoId, startSec)
        }
        return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
    }

    private fun inspectYouTubeShortHttps(
        segments: List<String>,
        queryPairs: List<Pair<String, String>>,
    ): MediaLinkExtractionOutcome {
        if (segments.isEmpty()) return reject(MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND)
        if (segments.size != 1 || !isValidYouTubeVideoId(segments[0])) {
            return reject(MediaUrlRejectionReason.INVALID_VIDEO_ID)
        }
        return acceptYouTube(segments[0], extractYouTubeStartSeconds(queryPairs))
    }

    private fun acceptYouTube(videoId: String, startSec: Int?): MediaLinkExtractionOutcome {
        val suffix = if (startSec != null) "&t=${startSec}s" else ""
        return accept(
            ExtractedMediaLink(
                provider = MediaLinkProvider.YOUTUBE,
                queueKind = MediaQueueKind.YOUTUBE,
                providerTrackId = videoId,
                canonicalUrl = "https://www.youtube.com/watch?v=$videoId$suffix",
                startTimestampSec = startSec,
            )
        )
    }

    internal fun parseYouTubeTimestampSeconds(raw: String?): Int? {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return null
        val plainDigits = cleaned.removeSuffix("s")
        if (plainDigits.isNotEmpty() && plainDigits.all { it in '0'..'9' }) {
            val value = plainDigits.toLongOrNull() ?: return null
            return if (value in 1L..MAX_YOUTUBE_START_SEC.toLong()) value.toInt() else null
        }
        var total = 0L
        var numBuf = 0L
        var hasDigits = false
        var lastUnitRank = 0
        for (ch in cleaned) {
            if (ch in '0'..'9') {
                numBuf = (numBuf * 10L) + (ch - '0')
                if (numBuf > MAX_YOUTUBE_START_SEC) return null
                hasDigits = true
            } else {
                if (!hasDigits) return null
                val (rank, mult) =
                    when (ch) {
                        'h' -> 1 to 3_600L
                        'm' -> 2 to 60L
                        's' -> 3 to 1L
                        else -> return null
                    }
                if (rank <= lastUnitRank) return null
                total += numBuf * mult
                numBuf = 0L
                hasDigits = false
                lastUnitRank = rank
            }
        }
        if (hasDigits || lastUnitRank == 0) return null
        return if (total in 1L..MAX_YOUTUBE_START_SEC.toLong()) total.toInt() else null
    }

    private fun extractYouTubeStartSeconds(queryPairs: List<Pair<String, String>>): Int? {
        val raw =
            queryPairs.firstOrNull { it.first == "t" }?.second
                ?: queryPairs.firstOrNull { it.first == "start" }?.second
        return parseYouTubeTimestampSeconds(raw)
    }

    private fun isSpotifyIntlSegment(seg: String): Boolean {
        val lower = seg.lowercase()
        if (!lower.startsWith("intl-")) return false
        val rest = lower.removePrefix("intl-")
        val parts = rest.split('-')
        return (parts.size == 1 && parts[0].length == 2 && parts[0].all { it in 'a'..'z' }) ||
            (parts.size == 2 &&
                parts[0].length == 2 &&
                parts[1].length == 2 &&
                parts[0].all { it in 'a'..'z' } &&
                parts[1].all { it in 'a'..'z' })
    }

    private fun isValidPublicHostname(host: String): Boolean {
        if (host.isEmpty() || !host.contains('.') || host.startsWith('.') || host.endsWith('.')) {
            return false
        }
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
            return false
        }
        if (!host.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' }) {
            return false
        }
        val labels = host.split('.')
        if (labels.any { it.isEmpty() || it.startsWith('-') || it.endsWith('-') }) return false
        val tld = labels.last()
        return tld.any { it in 'a'..'z' }
    }

    private fun isSafePathSegment(seg: String): Boolean {
        if (seg == "." || seg == "..") return false
        val lower = seg.lowercase()
        if ("%2f" in lower || "%5c" in lower || "%00" in lower) return false
        return seg.all {
            it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in "-._~%:@!$&'()*+,;="
        }
    }

    internal fun parseQueryPairs(rawQuery: String?): List<Pair<String, String>> {
        if (rawQuery.isNullOrEmpty()) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        for (part in rawQuery.split('&')) {
            if (part.isEmpty()) continue
            val eqIdx = part.indexOf('=')
            val rawKey = if (eqIdx >= 0) part.substring(0, eqIdx) else part
            val rawVal = if (eqIdx >= 0) part.substring(eqIdx + 1) else ""
            out.add(percentDecodeSafe(rawKey) to percentDecodeSafe(rawVal))
        }
        return out
    }

    private fun percentDecodeSafe(raw: String): String {
        if ('%' !in raw) return raw
        val bytes = ByteArray(raw.length * 3)
        var bIdx = 0
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '%' && i + 2 < raw.length) {
                val hi = Character.digit(raw[i + 1], 16)
                val lo = Character.digit(raw[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    bytes[bIdx++] = ((hi shl 4) or lo).toByte()
                    i += 3
                    continue
                }
            }
            val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
            utf8.copyInto(bytes, bIdx)
            bIdx += utf8.size
            i++
        }
        return String(bytes, 0, bIdx, Charsets.UTF_8)
    }

    private fun containsDisallowedControlOrWhitespace(s: String): Boolean {
        var idx = 0
        while (idx < s.length) {
            val cp = s.codePointAt(idx)
            if (
                cp <= 0x20 ||
                    cp in 0x7F..0x9F ||
                    cp in 0x202A..0x202E ||
                    cp in 0x2066..0x2069 ||
                    Character.isWhitespace(cp) ||
                    Character.isSpaceChar(cp)
            ) {
                return true
            }
            idx += Character.charCount(cp)
        }
        return false
    }

    private fun trimUnicodeWhitespace(s: String): String {
        var start = 0
        while (start < s.length) {
            val cp = s.codePointAt(start)
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break
            start += Character.charCount(cp)
        }
        var end = s.length
        while (end > start) {
            val cp = s.codePointBefore(end)
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break
            end -= Character.charCount(cp)
        }
        return s.substring(start, end)
    }

    private fun isTokenDelimiter(ch: Char): Boolean =
        ch.isWhitespace() || ch == '"' || ch == '\'' || ch == '<' || ch == '>'

    private fun trimWrappingPunctuation(token: String): String {
        var s = token
        while (s.isNotEmpty() && (s.first() == '(' || s.first() == '[')) {
            s = s.substring(1)
        }
        while (s.isNotEmpty()) {
            val last = s.last()
            if (
                last in ".,;:!?]}" || (last == ')' && s.count { it == ')' } > s.count { it == '(' })
            ) {
                s = s.dropLast(1)
            } else {
                break
            }
        }
        return s
    }

    private fun accept(link: ExtractedMediaLink): MediaLinkExtractionOutcome =
        MediaLinkExtractionOutcome(link = link, rejectionReason = null)

    private fun reject(reason: MediaUrlRejectionReason): MediaLinkExtractionOutcome =
        MediaLinkExtractionOutcome(link = null, rejectionReason = reason)
}
