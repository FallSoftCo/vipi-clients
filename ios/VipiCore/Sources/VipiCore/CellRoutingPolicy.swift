import Foundation

/// Pure, cross-platform validator for multi-region home-cell affinity URLs (`GET /v1/cell`).
///
/// Security invariants:
/// - Strictly HTTPS only, zero userinfo, default port 443 only (stripped), empty or single `/` path,
///   zero query/fragment/backslash/control/whitespace/percent-encoding, zero IP literals.
/// - For `https://api.mambovipi.app`, `https://mesh.api.mambovipi.app`, or any non-reserved
///   single-label `<cell>.api.mambovipi.app` bootstrap URL, only exact `api.mambovipi.app` or a
///   non-reserved, non-punycode single-label DNS host
///   `^[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?\.api\.mambovipi\.app$` is allowed.
/// - Reserved non-prod/non-cell subdomains (e.g. `sandbox`, `staging`, `dev`, `internal`) are
///   isolated and only allow exact host matches.
/// - Strictly printable ASCII (`0x21..0x7E`) prior to lowercasing prevents Unicode case-folding,
///   IDNA homoglyph, and fullwidth-dot parser differentials.
/// - Matches `android/core/src/main/kotlin/co/fallsoft/vipi/auth/CellRoutingPolicy.kt` against
///   canonical golden fixture `qa/protocol/cell-routing-vectors-v1.json`.
public enum CellRoutingPolicy {
    public static let defaultBootstrapBaseURL = "https://api.mambovipi.app"
    public static let meshBootstrapBaseURL = "https://mesh.api.mambovipi.app"
    public static let apiHostSuffix = "api.mambovipi.app"
    public static let meshBootstrapHost = "mesh.api.mambovipi.app"

    public static func bootstrapBaseURL(useMeshBootstrap: Bool) -> String {
        useMeshBootstrap ? meshBootstrapBaseURL : defaultBootstrapBaseURL
    }
    public static let appGroupDefaultsKey = "pinnedHomeCellUrl"
    public static let jsonFieldHomePublicURL = "home_public_url"
    public static let headerHomeCellURL = "X-Vipi-Home-Cell-Url"
    public static let errorCodeCellMoved = "cell_moved"
    public static let pathCell = "/v1/cell"

    private static let prodSuffixDot = "." + apiHostSuffix
    private static let httpsPrefix = "https://"
    private static let reservedNonCellLabels: Set<String> = [
        "sandbox", "staging", "stage", "dev", "devel", "test", "testing", "qa",
        "preview", "canary", "demo", "beta", "alpha", "local", "localhost",
        "internal", "admin", "mail", "www", "docs", "status", "auth", "login",
        "cdn", "static", "assets", "ws", "media", "support", "blog", "mesh"
    ]

    public static func resolvePinnedHomeCellURL(
        candidate: String?,
        bootstrapBaseURL: String = defaultBootstrapBaseURL
    ) -> String? {
        guard let candidateHost = parseStrictHTTPSOriginHost(candidate),
            let bootstrapHost = parseStrictHTTPSOriginHost(bootstrapBaseURL),
            isHostAllowedForBootstrap(candidateHost, bootstrapHost: bootstrapHost)
        else { return nil }
        return httpsPrefix + candidateHost
    }

    public static func effectiveAPIBaseURL(
        bootstrapBaseURL: String = defaultBootstrapBaseURL,
        pinnedHomeCellURL: String?
    ) -> String {
        resolvePinnedHomeCellURL(candidate: pinnedHomeCellURL, bootstrapBaseURL: bootstrapBaseURL)
            ?? bootstrapBaseURL
    }

    public static func isTrustedAPIHost(
        _ host: String?,
        bootstrapBaseURL: String = defaultBootstrapBaseURL
    ) -> Bool {
        guard let host, !host.isEmpty else { return false }
        for scalar in host.unicodeScalars where scalar.value < 0x21 || scalar.value > 0x7E {
            return false
        }
        let normalizedHost = host.lowercased()
        guard isValidNonIPHostSyntax(normalizedHost),
            let bootstrapHost = parseStrictHTTPSOriginHost(bootstrapBaseURL)
        else { return false }
        return normalizedHost == bootstrapHost
            || isHostAllowedForBootstrap(normalizedHost, bootstrapHost: bootstrapHost)
    }

    public static func parseHomePublicURL(
        fromCellResponseData data: Data,
        bootstrapBaseURL: String = defaultBootstrapBaseURL
    ) -> String? {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            let rawCandidate = object[jsonFieldHomePublicURL] as? String
        else { return nil }
        return resolvePinnedHomeCellURL(candidate: rawCandidate, bootstrapBaseURL: bootstrapBaseURL)
    }

    /// Extracts and strictly validates a relocated home-cell origin from an `HTTP 421` response.
    /// Prefers `X-Vipi-Home-Cell-Url` when present and non-blank (failing closed if untrusted),
    /// otherwise accepts JSON `home_public_url` only when `error == "cell_moved"`.
    public static func resolveCellMovedURL(
        headerValue: String?,
        errorCode: String?,
        bodyHomePublicURL: String?,
        bootstrapBaseURL: String = defaultBootstrapBaseURL
    ) -> String? {
        if let rawHeader = headerValue?.trimmingCharacters(in: .whitespacesAndNewlines),
            !rawHeader.isEmpty
        {
            return resolvePinnedHomeCellURL(
                candidate: rawHeader,
                bootstrapBaseURL: bootstrapBaseURL
            )
        }
        guard errorCode == errorCodeCellMoved else { return nil }
        return resolvePinnedHomeCellURL(
            candidate: bodyHomePublicURL,
            bootstrapBaseURL: bootstrapBaseURL
        )
    }

    public static func isProdAPIHostFamily(_ host: String) -> Bool {
        if host == apiHostSuffix { return true }
        guard host.hasSuffix(prodSuffixDot) else { return false }
        let label = String(host.dropLast(prodSuffixDot.count))
        return isValidSingleCellLabel(label)
    }

    private static func isProdBootstrapHost(_ host: String) -> Bool {
        host == meshBootstrapHost || isProdAPIHostFamily(host)
    }

    private static func isHostAllowedForBootstrap(_ candidateHost: String, bootstrapHost: String) -> Bool {
        if isProdBootstrapHost(bootstrapHost) {
            return isProdAPIHostFamily(candidateHost)
        }
        return candidateHost == bootstrapHost
    }

    private static func isValidSingleCellLabel(_ label: String) -> Bool {
        let bytes = Array(label.utf8)
        guard !bytes.isEmpty, bytes.count <= 32 else { return false }
        guard !label.hasPrefix("xn--"), !reservedNonCellLabels.contains(label) else { return false }
        guard isASCIILowerAlphaNum(bytes[0]), isASCIILowerAlphaNum(bytes[bytes.count - 1]) else {
            return false
        }
        for byte in bytes where !isASCIILowerAlphaNum(byte) && byte != 0x2D {
            return false
        }
        return true
    }

    private static func parseStrictHTTPSOriginHost(_ raw: String?) -> String? {
        guard let raw, !raw.isEmpty else { return nil }
        for scalar in raw.unicodeScalars {
            let value = scalar.value
            if value < 0x21 || value > 0x7E
                || value == 0x5C  // '\'
                || value == 0x3F  // '?'
                || value == 0x23  // '#'
                || value == 0x40  // '@'
            {
                return nil
            }
        }
        let lower = raw.lowercased()
        guard lower.count > httpsPrefix.count, lower.hasPrefix(httpsPrefix) else { return nil }
        let afterScheme = String(lower.dropFirst(httpsPrefix.count))
        let authority: String
        let path: String
        if let slashIdx = afterScheme.firstIndex(of: "/") {
            authority = String(afterScheme[..<slashIdx])
            path = String(afterScheme[slashIdx...])
        } else {
            authority = afterScheme
            path = ""
        }
        guard path.isEmpty || path == "/" else { return nil }
        guard !authority.isEmpty,
            !authority.contains("["),
            !authority.contains("]"),
            !authority.contains("%")
        else { return nil }
        let host: String
        if let colonIdx = authority.firstIndex(of: ":") {
            let afterColon = authority[authority.index(after: colonIdx)...]
            guard !afterColon.contains(":"), afterColon == "443" else { return nil }
            host = String(authority[..<colonIdx])
        } else {
            host = authority
        }
        guard !host.isEmpty, isValidNonIPHostSyntax(host) else { return nil }
        return host
    }

    private static func isValidNonIPHostSyntax(_ host: String) -> Bool {
        guard host.utf8.count <= 253,
            !host.hasPrefix("."),
            !host.hasSuffix("."),
            !host.contains(".."),
            !host.contains("%"),
            !host.contains("["),
            !host.contains("]"),
            host != "localhost"
        else { return false }
        let labels = host.split(separator: ".", omittingEmptySubsequences: false)
        guard labels.count >= 2 else { return false }
        for label in labels {
            let bytes = Array(label.utf8)
            guard !bytes.isEmpty, bytes.count <= 63 else { return false }
            guard isASCIILowerAlphaNum(bytes[0]), isASCIILowerAlphaNum(bytes[bytes.count - 1]) else {
                return false
            }
            for byte in bytes where !isASCIILowerAlphaNum(byte) && byte != 0x2D {
                return false
            }
        }
        if let tld = labels.last, isAllASCIIDigits(tld) || tld.hasPrefix("0x") {
            return false
        }
        if labels.allSatisfy(isIPv4Atom) {
            return false
        }
        return true
    }

    private static func isAllASCIIDigits(_ value: Substring) -> Bool {
        !value.isEmpty && value.utf8.allSatisfy { $0 >= 0x30 && $0 <= 0x39 }
    }

    private static func isIPv4Atom(_ label: Substring) -> Bool {
        if isAllASCIIDigits(label) { return true }
        guard label.hasPrefix("0x") else { return false }
        let hex = label.utf8.dropFirst(2)
        return !hex.isEmpty
            && hex.allSatisfy {
                ($0 >= 0x30 && $0 <= 0x39) || ($0 >= 0x61 && $0 <= 0x66)
            }
    }

    private static func isASCIILowerAlphaNum(_ byte: UInt8) -> Bool {
        (byte >= 0x61 && byte <= 0x7A) || (byte >= 0x30 && byte <= 0x39)
    }
}
