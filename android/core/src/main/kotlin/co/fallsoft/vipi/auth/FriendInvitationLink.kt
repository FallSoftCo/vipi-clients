package co.fallsoft.vipi.auth

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Legacy usernames are search hints. Join URLs carry opaque server-issued or group capabilities.
 */
object FriendInvitationLink {
    private const val MAX_INVITE_URL_LENGTH = 2048
    private const val MAX_INVITE_PATH_LENGTH = 160
    const val MAX_INVITER_NAME_LENGTH = 24
    private val tokenPattern = Regex("[A-Za-z0-9_-]{43}")
    private val allowedHttpsHosts = setOf("api.mambovipi.app", "mambovipi.app")

    private fun parseInvitePath(value: String): Pair<String, String>? {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_INVITE_URL_LENGTH) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (uri.rawUserInfo != null || uri.port != -1) return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val rawPath = uri.rawPath ?: return null
        if (rawPath.length > MAX_INVITE_PATH_LENGTH || rawPath.contains('%')) return null
        // Strip at most a single trailing slash (preserving double slashes as malformed).
        val normalizedPath =
            if (rawPath.length > 1 && rawPath.endsWith("/") && !rawPath.endsWith("//")) {
                rawPath.dropLast(1)
            } else {
                rawPath
            }
        val kind =
            when {
                scheme == "https" && host in allowedHttpsHosts -> "https"
                scheme == "co.fallsoft.vipi" && host == "invite" -> "scheme"
                else -> return null
            }
        return kind to normalizedPath
    }

    fun token(value: String): String? {
        val (kind, path) = parseInvitePath(value) ?: return null
        val prefix = if (kind == "https") "/invite/join/" else "/join/"
        if (!path.startsWith(prefix)) return null
        val candidate = path.removePrefix(prefix)
        return candidate.takeIf(tokenPattern::matches)
    }

    fun groupToken(value: String): String? {
        val (kind, path) = parseInvitePath(value) ?: return null
        val prefix = if (kind == "https") "/invite/group/" else "/group/"
        if (!path.startsWith(prefix)) return null
        val candidate = path.removePrefix(prefix)
        return candidate.takeIf(tokenPattern::matches)
    }

    /**
     * Returns true when [value] targets Vipi's invite namespace (`https://api.mambovipi.app/invite`
     * / `https://mambovipi.app/invite` or `co.fallsoft.vipi://invite`), even if its
     * path/token/username is truncated or malformed. Used to surface recoverable UI feedback
     * instead of silently dropping broken links.
     */
    fun isInviteUrl(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_INVITE_URL_LENGTH) return false
        val uri = runCatching { URI(trimmed) }.getOrNull()
        if (uri != null) {
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            val host = uri.host?.lowercase(Locale.ROOT)
            val rawPath = uri.rawPath.orEmpty()
            return when {
                scheme == "co.fallsoft.vipi" && host == "invite" -> true
                scheme == "https" &&
                    host in allowedHttpsHosts &&
                    (rawPath == "/invite" || rawPath.startsWith("/invite/")) -> true
                else -> false
            }
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        return lower.startsWith("co.fallsoft.vipi://invite") ||
            lower.startsWith("https://api.mambovipi.app/invite") ||
            lower.startsWith("https://mambovipi.app/invite")
    }

    fun groupUrl(token: String): String {
        require(tokenPattern.matches(token))
        return "https://api.mambovipi.app/invite/group/$token"
    }

    fun referrerToken(query: String): String? {
        if (query.length > 4096) return null
        val parameter = query.split('&').singleOrNull { it.substringBefore('=') == "vipi_invite" }
        return parameter?.substringAfter('=', "")?.takeIf(tokenPattern::matches)
    }

    fun referrerGroupToken(query: String): String? {
        if (query.length > 4096) return null
        val parameter =
            query.split('&').singleOrNull { it.substringBefore('=') == "vipi_group_invite" }
        return parameter?.substringAfter('=', "")?.takeIf(tokenPattern::matches)
    }

    private val names = Regex("[a-z][a-z0-9_]{2,23}")
    private val reserved =
        setOf(
            "vipi",
            "vbot",
            "bot",
            "admin",
            "administrator",
            "support",
            "security",
            "fallsoft",
            "mambovipi",
            "system",
            "join",
            "group",
        )

    fun username(value: String): String? {
        val (kind, path) = parseInvitePath(value) ?: return null
        val prefix = if (kind == "https") "/invite/" else "/"
        if (!path.startsWith(prefix)) return null
        val rawName = path.removePrefix(prefix)
        if (rawName.contains('/')) return null
        val name = rawName.lowercase(Locale.ROOT)
        return name.takeIf { names.matches(it) && it !in reserved }
    }

    /**
     * Extracts a zero-metadata inviter display-name hint from the URL `#from=` fragment (preferred,
     * never sent over HTTP) with a `?from=` query fallback. Control characters, newlines, and
     * leading/trailing whitespace are stripped, runs of whitespace collapse to a single space, and
     * the result is capped at [MAX_INVITER_NAME_LENGTH] Unicode code points.
     */
    fun inviterName(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_INVITE_URL_LENGTH) return null
        if (!isInviteUrl(trimmed) || parseInvitePath(trimmed) == null) return null
        if (token(trimmed) == null && groupToken(trimmed) == null && username(trimmed) == null) {
            return null
        }
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val rawFrom = extractParam(uri.rawFragment, "from") ?: extractParam(uri.rawQuery, "from")
        val decoded =
            rawFrom?.let {
                runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrNull()
            } ?: return null
        return sanitizeInviterName(decoded)
    }

    /**
     * Sanitizes an inviter name hint to single-line printable text capped at
     * [MAX_INVITER_NAME_LENGTH] Unicode code points.
     */
    fun sanitizeInviterName(raw: String?): String? {
        if (raw == null) return null
        val sb = StringBuilder(raw.length.coerceAtMost(MAX_INVITER_NAME_LENGTH * 2))
        var pendingSpace = false
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isLineOrControl =
                cp == '\n'.code ||
                    cp == '\r'.code ||
                    cp == '\t'.code ||
                    cp == 0x2028 ||
                    cp == 0x2029 ||
                    Character.isISOControl(cp) ||
                    Character.getType(cp) == Character.FORMAT.toInt()
            if (isLineOrControl) {
                if (sb.isNotEmpty()) pendingSpace = true
            } else if (Character.isWhitespace(cp)) {
                if (sb.isNotEmpty()) pendingSpace = true
            } else {
                if (pendingSpace) {
                    sb.append(' ')
                    pendingSpace = false
                }
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        val collapsed = sb.toString().trim()
        if (collapsed.isEmpty()) return null
        val count = collapsed.codePointCount(0, collapsed.length)
        return if (count <= MAX_INVITER_NAME_LENGTH) {
            collapsed
        } else {
            val endIndex = collapsed.offsetByCodePoints(0, MAX_INVITER_NAME_LENGTH)
            collapsed.substring(0, endIndex).trimEnd().takeIf(String::isNotEmpty)
        }
    }

    /**
     * Appends `#from=<url-encoded-name>` so receiving clients can greet the friend by name without
     * leaking any metadata to the server (HTTP fragments never leave the client).
     */
    fun appendInviterFragment(url: String, displayName: String?): String {
        val sanitized = sanitizeInviterName(displayName) ?: return url
        val base = url.substringBefore('#')
        val encoded =
            URLEncoder.encode(sanitized, StandardCharsets.UTF_8.name()).replace("+", "%20")
        return "$base#from=$encoded"
    }

    private fun extractParam(rawComponent: String?, key: String): String? {
        if (rawComponent.isNullOrEmpty()) return null
        return rawComponent
            .split('&')
            .firstOrNull { it.substringBefore('=') == key }
            ?.substringAfter('=', "")
            ?.takeIf(String::isNotEmpty)
    }
}
