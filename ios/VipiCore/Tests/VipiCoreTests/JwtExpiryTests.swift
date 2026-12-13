import Foundation
import VipiCore
import XCTest

final class JwtExpiryTests: XCTestCase {
    private func makeJWT(payload: [String: Any]) throws -> String {
        let headerData = try JSONSerialization.data(withJSONObject: ["alg": "RS256", "typ": "JWT"])
        let payloadData = try JSONSerialization.data(withJSONObject: payload, options: [.sortedKeys])
        return "\(base64URL(headerData)).\(base64URL(payloadData)).signature"
    }

    private func base64URL(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    func testExpirationEpochSecondsExtractsNumericExpFromBase64URLJwt() throws {
        // Test different Base64URL padding lengths and non-alphanumeric URL-safe characters (- and _).
        let jwt = try makeJWT(payload: [
            "exp": 1_800_000_000,
            "sub": "user_>?>_test",
            "note": "subjects~with~chars???"
        ])
        XCTAssertEqual(JwtExpiry.expirationEpochSeconds(for: jwt), 1_800_000_000)

        let fractional = try makeJWT(payload: ["exp": 1_800_000_123.5])
        XCTAssertEqual(JwtExpiry.expirationEpochSeconds(for: fractional), 1_800_000_123.5)
    }

    func testNonJwtSyntheticAndMalformedTokensReturnFalse() throws {
        for opaque in ["token-1", "synthetic-access", "", "only.two", "a.b.c", "not!base64.not!base64.sig"] {
            XCTAssertNil(JwtExpiry.expirationEpochSeconds(for: opaque), "Unexpected exp for \(opaque)")
            XCTAssertFalse(JwtExpiry.isExpiredOrExpiringSoon(opaque))
        }

        let noExp = try makeJWT(payload: ["sub": "user_123"])
        XCTAssertNil(JwtExpiry.expirationEpochSeconds(for: noExp))
        XCTAssertFalse(JwtExpiry.isExpiredOrExpiringSoon(noExp))

        let stringExp = try makeJWT(payload: ["exp": "1800000000"])
        XCTAssertNil(JwtExpiry.expirationEpochSeconds(for: stringExp))
        XCTAssertFalse(JwtExpiry.isExpiredOrExpiringSoon(stringExp))

        let boolExp = try makeJWT(payload: ["exp": true])
        XCTAssertNil(JwtExpiry.expirationEpochSeconds(for: boolExp))
        XCTAssertFalse(JwtExpiry.isExpiredOrExpiringSoon(boolExp))
    }

    func testIsExpiredOrExpiringSoonChecksSkewBoundary() throws {
        let now = Date(timeIntervalSince1970: 1_800_000_000)

        let expired = try makeJWT(payload: ["exp": 1_799_999_999])
        XCTAssertTrue(JwtExpiry.isExpiredOrExpiringSoon(expired, now: now))

        let exactBoundary = try makeJWT(payload: ["exp": 1_800_000_090])
        XCTAssertTrue(JwtExpiry.isExpiredOrExpiringSoon(exactBoundary, now: now, skewSeconds: 90))

        let insideSkew = try makeJWT(payload: ["exp": 1_800_000_045])
        XCTAssertTrue(JwtExpiry.isExpiredOrExpiringSoon(insideSkew, now: now, skewSeconds: 90))

        let freshJustOutsideSkew = try makeJWT(payload: ["exp": 1_800_000_091])
        XCTAssertFalse(JwtExpiry.isExpiredOrExpiringSoon(freshJustOutsideSkew, now: now, skewSeconds: 90))

        let freshLongLived = try makeJWT(payload: ["exp": 1_800_003_600])
        XCTAssertFalse(JwtExpiry.isExpiredOrExpiringSoon(freshLongLived, now: now))
    }
}
