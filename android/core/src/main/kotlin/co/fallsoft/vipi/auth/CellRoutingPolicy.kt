package co.fallsoft.vipi.auth

import java.util.Locale

/**
 * Pure, cross-platform validator for multi-region home-cell affinity URLs (`GET /v1/cell`).
 *
 * Security invariants:
 * - Strictly HTTPS only, zero userinfo, default port 443 only (stripped), empty or single `/` path,
 *   zero query/fragment/backslash/control/whitespace/percent-encoding, zero IP literals.
 * - For `https://api.mambovipi.app`, `https://mesh.api.mambovipi.app`, or any non-reserved
 *   single-label `<cell>.api.mambovipi.app` bootstrap URL, only exact `api.mambovipi.app` or a
 *   non-reserved, non-punycode single-label DNS host
 *   `^[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?\.api\.mambovipi\.app$` is allowed.
 * - Reserved non-prod/non-cell subdomains (e.g. `sandbox`, `staging`, `dev`, `internal`) are
 *   isolated and only allow exact host matches.
 * - Strictly printable ASCII (`0x21..0x7E`) prior to lowercasing prevents Unicode case-folding,
 *   IDNA homoglyph, and fullwidth-dot parser differentials.
 * - Matches `ios/VipiCore/Sources/VipiCore/CellRoutingPolicy.swift` against canonical golden
 *   fixture `qa/protocol/cell-routing-vectors-v1.json`.
 */
object CellRoutingPolicy {
    const val DEFAULT_BOOTSTRAP_BASE_URL = "https://api.mambovipi.app"
    const val MESH_BOOTSTRAP_BASE_URL = "https://mesh.api.mambovipi.app"
    const val API_HOST_SUFFIX = "api.mambovipi.app"
    const val MESH_BOOTSTRAP_HOST = "mesh.api.mambovipi.app"

    fun bootstrapBaseUrl(useMeshBootstrap: Boolean): String =
        if (useMeshBootstrap) MESH_BOOTSTRAP_BASE_URL else DEFAULT_BOOTSTRAP_BASE_URL

    const val RECORD_NAME = "home-cell-affinity"
    const val JSON_FIELD_HOME_PUBLIC_URL = "home_public_url"
    const val PATH_CELL = "/v1/cell"

    private val SINGLE_LABEL_PATTERN = Regex("^[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?$")
    private val IPV4_ATOM_PATTERN = Regex("^(\\d+|0x[0-9a-f]+)$")
    private val NUMERIC_ONLY_PATTERN = Regex("^\\d+$")
    private val PROD_SUFFIX_DOT = ".$API_HOST_SUFFIX"
    private const val HTTPS_PREFIX = "https://"
    private val RESERVED_NON_CELL_LABELS =
        setOf(
            "sandbox",
            "staging",
            "stage",
            "dev",
            "devel",
            "test",
            "testing",
            "qa",
            "preview",
            "canary",
            "demo",
            "beta",
            "alpha",
            "local",
            "localhost",
            "internal",
            "admin",
            "mail",
            "www",
            "docs",
            "status",
            "auth",
            "login",
            "cdn",
            "static",
            "assets",
            "ws",
            "media",
            "support",
            "blog",
            "mesh",
        )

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
        if (host.any { it.code < 0x21 || it.code > 0x7E }) return false
        val normalizedHost = host.lowercase(Locale.ROOT)
        if (!isValidNonIpHostSyntax(normalizedHost)) return false
        val bootstrapHost = parseStrictHttpsOriginHost(bootstrapBaseUrl) ?: return false
        return normalizedHost == bootstrapHost ||
            isHostAllowedForBootstrap(normalizedHost, bootstrapHost)
    }

    fun isProdApiHostFamily(host: String): Boolean {
        if (host == API_HOST_SUFFIX) return true
        if (!host.endsWith(PROD_SUFFIX_DOT)) return false
        val label = host.removeSuffix(PROD_SUFFIX_DOT)
        return label.isNotEmpty() &&
            !label.startsWith("xn--") &&
            label !in RESERVED_NON_CELL_LABELS &&
            SINGLE_LABEL_PATTERN.matches(label)
    }

    private fun isProdBootstrapHost(host: String): Boolean =
        host == MESH_BOOTSTRAP_HOST || isProdApiHostFamily(host)

    private fun isHostAllowedForBootstrap(candidateHost: String, bootstrapHost: String): Boolean =
        if (isProdBootstrapHost(bootstrapHost)) {
            isProdApiHostFamily(candidateHost)
        } else {
            candidateHost == bootstrapHost
        }

    private fun parseStrictHttpsOriginHost(raw: String?): String? {
        if (raw.isNullOrEmpty()) return null
        for (ch in raw) {
            val code = ch.code
            if (code < 0x21 || code > 0x7E || ch == '\\' || ch == '?' || ch == '#' || ch == '@') {
                return null
            }
        }
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.length <= HTTPS_PREFIX.length || !lower.startsWith(HTTPS_PREFIX)) {
            return null
        }
        val afterScheme = lower.substring(HTTPS_PREFIX.length)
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
        val host =
            if (colonIndex >= 0) {
                if (authority.indexOf(':', colonIndex + 1) >= 0) return null
                val port = authority.substring(colonIndex + 1)
                if (port != "443") return null
                authority.substring(0, colonIndex)
            } else {
                authority
            }
        if (host.isEmpty()) return null
        if (!isValidNonIpHostSyntax(host)) return null
        return host
    }

    private fun isValidNonIpHostSyntax(host: String): Boolean {
        if (host.length > 253 || host.startsWith('.') || host.endsWith('.')) return false
        if (host.contains("..") || host.contains('%') || host.contains('[') || host.contains(']')) {
            return false
        }
        if (host == "localhost") return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        if (labels.any { it.isEmpty() || it.length > 63 }) return false
        val tld = labels.last()
        if (NUMERIC_ONLY_PATTERN.matches(tld) || tld.startsWith("0x")) return false
        if (labels.all { IPV4_ATOM_PATTERN.matches(it) }) return false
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
