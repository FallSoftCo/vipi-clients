import Foundation

/// Pure JWT expiration parser used to refresh access tokens proactively before
/// concurrent foreground or background requests fail with 401 bursts.
public enum JwtExpiry: Sendable {
    private struct Claims: Decodable {
        let exp: Double?
    }

    /// Extracts the numeric `exp` claim (Unix epoch seconds) from a Base64URL-encoded
    /// compact JWT payload without verifying signatures. Returns `nil` for opaque or
    /// malformed tokens.
    public static func expirationEpochSeconds(for token: String) -> TimeInterval? {
        let parts = token.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 3, !parts[0].isEmpty, !parts[1].isEmpty else {
            return nil
        }
        let payloadSegment = String(parts[1])
        guard
            payloadSegment.unicodeScalars.allSatisfy({
                ("A"..."Z").contains($0) || ("a"..."z").contains($0)
                    || ("0"..."9").contains($0) || $0 == "-" || $0 == "_"
            })
        else {
            return nil
        }
        var base64 =
            payloadSegment
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        guard remainder != 1 else {
            return nil
        }
        if remainder > 0 {
            base64 += String(repeating: "=", count: 4 - remainder)
        }
        guard let payloadData = Data(base64Encoded: base64),
            let claims = try? JSONDecoder().decode(Claims.self, from: payloadData),
            let exp = claims.exp,
            exp.isFinite
        else {
            return nil
        }
        return exp
    }

    /// Returns `true` when `token` is a JWT whose `exp` is already past or within
    /// `skewSeconds` of `now`. Always returns `false` for opaque non-JWT tokens.
    public static func isExpiredOrExpiringSoon(
        _ token: String,
        now: Date = Date(),
        skewSeconds: TimeInterval = 90
    ) -> Bool {
        guard let expiration = expirationEpochSeconds(for: token) else {
            return false
        }
        return now.timeIntervalSince1970 + skewSeconds >= expiration
    }
}
