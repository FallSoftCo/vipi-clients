package co.fallsoft.vipi.auth

import java.net.URI
import java.util.Locale

/**
 * Legacy usernames are search hints. Join URLs carry opaque server-issued or group capabilities.
 */
object FriendInvitationLink {
    private val tokenPattern = Regex("[A-Za-z0-9_-]{43}")
    private val joinUrl =
        Regex("(?i:https://api[.]mambovipi[.]app)/invite/join/([A-Za-z0-9_-]{43})")
    private val groupJoinUrl =
        Regex(
            "(?:(?i:https://api[.]mambovipi[.]app)/invite/group/|(?i:co[.]fallsoft[.]vipi://invite/group/))([A-Za-z0-9_-]{43})"
        )

    fun token(value: String): String? = joinUrl.matchEntire(value)?.groupValues?.get(1)

    fun groupToken(value: String): String? = groupJoinUrl.matchEntire(value)?.groupValues?.get(1)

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
        )

    fun username(value: String): String? = runCatching {
        if (value.length > 160) return null
        val uri = URI(value)
        if (
            uri.rawUserInfo != null ||
                uri.port != -1 ||
                uri.rawQuery != null ||
                uri.rawFragment != null
        )
            return null
        val prefix =
            when {
                uri.scheme.equals("https", ignoreCase = true) &&
                    uri.host.equals("api.mambovipi.app", ignoreCase = true) -> "/invite/"
                uri.scheme.equals("co.fallsoft.vipi", ignoreCase = true) &&
                    uri.host.equals("invite", ignoreCase = true) -> "/"
                else -> return null
            }
        val path = uri.rawPath ?: return null
        if (!path.startsWith(prefix)) return null
        val name = path.removePrefix(prefix).lowercase(Locale.ROOT)
        name.takeIf { names.matches(it) && it !in reserved }
    }
        .getOrNull()
}
