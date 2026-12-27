package co.fallsoft.vipi.auth

import java.util.Locale

/**
 * Pure, cross-platform validator for multi-region home-cell affinity URLs (`GET /v1/cell`).
 *
 * Security invariants:
 * - Strictly HTTPS only, zero userinfo, default port 443 only (stripped), empty or single `/` path,
 *   zero query/fragment/backslash/control/whitespace/percent-encoding, zero IP literals.
 * - For `https://api.mambovipi.app` or any single-label `<cell>.api.mambovipi.app` bootstrap URL,
 *   only exact `api.mambovipi.app` or single-label DNS host
 *   `^[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?\.api\.mambovipi\.app$` is allowed.
 * - For custom non-prod HTTPS bootstrap URLs, only an exact host match is allowed.
 * - Matches `ios/VipiCore/Sources/VipiCore/CellRoutingPolicy.swift` against canonical golden
 *   fixture `qa/protocol/cell-routing-vectors-v1.json`.
 */
object CellRoutingPolicy {
    const val DEFAULT_BOOTSTRAP_BASE_URL = "https://api.mambovipi.app"
    const val API_HOST_SUFFIX = "api.mambovipi.app"
    const val RECORD_NAME = "home-cell-affinity"
    const val JSON_FIELD_HOME_PUBLIC_URL = "home_public_url"
    const val PATH_CELL = "/v1/cell"

    private val SINGLE_LABEL_PATTERN = Regex("^[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?$")
    private val IPV4_PATTERN = Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$")
    private val PROD_SUFFIX_DOT = ".$API_HOST_SUFFIX"
    private const val HTTPS_PREFIX = "https://"

    fun resolvePinnedHomeCellUrl(
        candidate: String?,
        bootstrapBaseUrl: String = DEFAULT_BOOTSTRAP_BASE_URL,
    ): String? {
        val candidateHost = parseStrictHttpsOriginHost(candidate) ?: return null
        val bootstrapHost = parseStrictHttpsOriginHost(bootstrapBaseUrl) ?: return null
        if (!isHostAllowedForBootstrap(candidateHost, bootstrapHost)) return null
        return "$HTTPS_PREFIX$candidateHost"
    }

    fun effectiveApiBaseUrl(
        bootstrapBaseUrl: String = DEFAULT_BOOTSTRAP_BASE_URL,
        pinnedHomeCellUrl: String?,
    ): String = resolvePinnedHomeCellUrl(pinnedHomeCellUrl, bootstrapBaseUrl) ?: bootstrapBaseUrl

    fun isTrustedApiHost(
        host: String?,
        bootstrapBaseUrl: String = DEFAULT_BOOTSTRAP_BASE_URL,
    ): Boolean {
        if (host.isNullOrEmpty()) return false
        if (host.any { it.code <= 0x20 || it.code == 0x7F }) return false
        val normalizedHost = host.lowercase(Locale.ROOT)
        if (!isValidNonIpHostSyntax(normalizedHost)) return false
        val bootstrapHost = parseStrictHttpsOriginHost(bootstrapBaseUrl) ?: return false
        return isHostAllowedForBootstrap(normalizedHost, bootstrapHost)
    }

    fun isProdApiHostFamily(host: String): Boolean {
        if (host == API_HOST_SUFFIX) return true
        if (!host.endsWith(PROD_SUFFIX_DOT)) return false
        val label = host.removeSuffix(PROD_SUFFIX_DOT)
        return label.isNotEmpty() && SINGLE_LABEL_PATTERN.matches(label)
    }

    private fun isHostAllowedForBootstrap(candidateHost: String, bootstrapHost: String): Boolean =
        if (isProdApiHostFamily(bootstrapHost)) {
            isProdApiHostFamily(candidateHost)
        } else {
            candidateHost == bootstrapHost
        }

    private fun parseStrictHttpsOriginHost(raw: String?): String? {
        if (raw.isNullOrEmpty()) return null
        for (ch in raw) {
            val code = ch.code
            if (code <= 0x20 || code == 0x7F || ch == '\\' || ch == '?' || ch == '#' || ch == '@') {
                return null
            }
        }
        if (raw.length <= HTTPS_PREFIX.length) return null
        if (!raw.regionMatches(0, HTTPS_PREFIX, 0, HTTPS_PREFIX.length, ignoreCase = true)) {
            return null
        }
        val afterScheme = raw.substring(HTTPS_PREFIX.length)
        val slashIndex = afterScheme.indexOf('/')
        val authority: String
        val path: String
        if (slashIndex >= 0) {
            authority = afterScheme.substring(0, slashIndex)
            path = afterScheme.substring(slashIndex)
        } else {
            authority = afterScheme
            path = ""
        }
        if (path.isNotEmpty() && path != "/") return null
        if (authority.isEmpty()) return null
        if (authority.contains('[') || authority.contains(']') || authority.contains('%')) {
            return null
        }
        val colonIndex = authority.indexOf(':')
        val rawHost =
            if (colonIndex >= 0) {
                if (authority.indexOf(':', colonIndex + 1) >= 0) return null
                val port = authority.substring(colonIndex + 1)
                if (port != "443") return null
                authority.substring(0, colonIndex)
            } else {
                authority
            }
        if (rawHost.isEmpty()) return null
        val host = rawHost.lowercase(Locale.ROOT)
        if (!isValidNonIpHostSyntax(host)) return null
        return host
    }

    private fun isValidNonIpHostSyntax(host: String): Boolean {
        if (host.length > 253 || host.startsWith('.') || host.endsWith('.')) return false
        if (host.contains("..") || host.contains('%') || host.contains('[') || host.contains(']')) {
            return false
        }
        if (host == "localhost" || IPV4_PATTERN.matches(host)) return false
        val labels = host.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 }) return false
        return labels.all { label ->
            val first = label.first()
            val last = label.last()
            isAsciiLowerAlphaNum(first) &&
                isAsciiLowerAlphaNum(last) &&
                label.all { isAsciiLowerAlphaNum(it) || it == '-' }
        }
    }

    private fun isAsciiLowerAlphaNum(ch: Char): Boolean = ch in 'a'..'z' || ch in '0'..'9'
}
