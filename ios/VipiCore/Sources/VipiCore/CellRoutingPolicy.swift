import Foundation

/// Pure, cross-platform validator for multi-region home-cell affinity URLs (`GET /v1/cell`).
///
/// Security invariants:
/// - Strictly HTTPS only, zero userinfo, default port 443 only (stripped), empty or single `/` path,
///   zero query/fragment/backslash/control/whitespace/percent-encoding, zero IP literals.
/// - For `https://api.mambovipi.app` or any single-label `<cell>.api.mambovipi.app` bootstrap URL,
///   only exact `api.mambovipi.app` or single-label DNS host
///   `^[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?\.api\.mambovipi\.app$` is allowed.
/// - For custom non-prod HTTPS bootstrap URLs, only an exact host match is allowed.
/// - Matches `android/core/src/main/kotlin/co/fallsoft/vipi/auth/CellRoutingPolicy.kt` against
///   canonical golden fixture `qa/protocol/cell-routing-vectors-v1.json`.
public enum CellRoutingPolicy {
    public static let defaultBootstrapBaseURL = "https://api.mambovipi.app"
    public static let apiHostSuffix = "api.mambovipi.app"
    public static let appGroupDefaultsKey = "pinnedHomeCellUrl"
    public static let jsonFieldHomePublicURL = "home_public_url"
    public static let pathCell = "/v1/cell"

    private static let prodSuffixDot = "." + apiHostSuffix
    private static let httpsPrefix = "https://"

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
        for scalar in host.unicodeScalars where scalar.value <= 0x20 || scalar.value == 0x7F {
            return false
        }
        let normalizedHost = host.lowercased()
        guard isValidNonIPHostSyntax(normalizedHost),
            let bootstrapHost = parseStrictHTTPSOriginHost(bootstrapBaseURL)
        else { return false }
        return isHostAllowedForBootstrap(normalizedHost, bootstrapHost: bootstrapHost)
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

    public static func isProdAPIHostFamily(_ host: String) -> Bool {
        if host == apiHostSuffix { return true }
        guard host.hasSuffix(prodSuffixDot) else { return false }
        let label = String(host.dropLast(prodSuffixDot.count))
        return isValidSingleCellLabel(label)
    }

    private static func isHostAllowedForBootstrap(_ candidateHost: String, bootstrapHost: String) -> Bool {
        if isProdAPIHostFamily(bootstrapHost) {
            return isProdAPIHostFamily(candidateHost)
        }
        return candidateHost == bootstrapHost
    }

    private static func isValidSingleCellLabel(_ label: String) -> Bool {
        let bytes = Array(label.utf8)
        guard !bytes.isEmpty, bytes.count <= 32 else { return false }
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
            if value <= 0x20 || value == 0x7F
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
            host != "localhost",
            !isIPv4Literal(host)
        else { return false }
        let labels = host.split(separator: ".", omittingEmptySubsequences: false)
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
        return true
    }

    private static func isIPv4Literal(_ host: String) -> Bool {
        let parts = host.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 4 else { return false }
        return parts.allSatisfy { part in
            !part.isEmpty && part.utf8.allSatisfy { $0 >= 0x30 && $0 <= 0x39 }
        }
    }

    private static func isASCIILowerAlphaNum(_ byte: UInt8) -> Bool {
        (byte >= 0x61 && byte <= 0x7A) || (byte >= 0x30 && byte <= 0x39)
    }
}
