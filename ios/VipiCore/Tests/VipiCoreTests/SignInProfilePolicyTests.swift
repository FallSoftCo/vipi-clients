import Foundation
import VipiCore
import XCTest

private struct PolicySeededGenerator: RandomNumberGenerator {
    var state: UInt64
    mutating func next() -> UInt64 {
        state = state &* 6364136223846793005 &+ 1442695040888963407
        return state
    }
}

final class SignInProfilePolicyTests: XCTestCase {
    func testAuthMethodResolutionPrefersReportedMethodAndFallsBackToRequestedProvider() {
        XCTAssertEqual(
            SignInAuthMethod.resolve(reportedMethod: "AppleOAuth", requestedProvider: "authkit"),
            .apple)
        XCTAssertEqual(
            SignInAuthMethod.resolve(reportedMethod: nil, requestedProvider: "AppleOAuth"),
            .apple)
        XCTAssertEqual(
            SignInAuthMethod.resolve(reportedMethod: "UnknownFutureMethod", requestedProvider: "AppleOAuth"),
            .apple)
        XCTAssertEqual(
            SignInAuthMethod.resolve(reportedMethod: "GoogleOAuth", requestedProvider: "authkit"),
            .google)
        XCTAssertEqual(
            SignInAuthMethod.resolve(reportedMethod: "MagicAuth", requestedProvider: "authkit"),
            .email)
        XCTAssertEqual(
            SignInAuthMethod.resolve(reportedMethod: "Password", requestedProvider: nil),
            .email)
        XCTAssertEqual(
            SignInAuthMethod.resolve(reportedMethod: "Passkey", requestedProvider: nil),
            .email)
        XCTAssertNil(SignInAuthMethod.resolve(reportedMethod: nil, requestedProvider: nil))
        XCTAssertNil(SignInAuthMethod.resolve(reportedMethod: "SSO", requestedProvider: ""))
    }

    func testAutoProvisionPolicyAppliesStrictlyToAppleSignIn() {
        XCTAssertTrue(SignInProfilePolicy.shouldAutoProvisionProfile(method: .apple))
        XCTAssertFalse(SignInProfilePolicy.shouldAutoProvisionProfile(method: .google))
        XCTAssertFalse(SignInProfilePolicy.shouldAutoProvisionProfile(method: .email))
        XCTAssertFalse(SignInProfilePolicy.shouldAutoProvisionProfile(method: nil))
    }

    func testExtractDisplayNameHandlesFirstTimeAppleNamesAndInternationalScripts() {
        XCTAssertEqual(
            SignInProfilePolicy.extractDisplayName(firstName: "Jane", lastName: "Doe", fullName: nil),
            "Jane Doe")
        XCTAssertEqual(
            SignInProfilePolicy.extractDisplayName(firstName: "Jane", lastName: nil, fullName: nil),
            "Jane")
        XCTAssertEqual(
            SignInProfilePolicy.extractDisplayName(firstName: nil, lastName: "Doe", fullName: nil),
            "Doe")
        XCTAssertEqual(
            SignInProfilePolicy.extractDisplayName(firstName: nil, lastName: nil, fullName: "Jane Doe"),
            "Jane Doe")
        XCTAssertEqual(
            SignInProfilePolicy.extractDisplayName(firstName: "  José\n", lastName: "\tGarcía\u{0000} "),
            "José García")
        XCTAssertEqual(
            SignInProfilePolicy.extractDisplayName(firstName: "太郎", lastName: "山田"),
            "太郎 山田")
        XCTAssertEqual(
            SignInProfilePolicy.extractDisplayName(firstName: "أحمد", lastName: "علي"),
            "أحمد علي")
    }

    func testExtractDisplayNameRejectsBlankAndEmailOrPrivateRelayValues() {
        XCTAssertNil(
            SignInProfilePolicy.extractDisplayName(
                firstName: nil, lastName: nil, fullName: "abc123def@privaterelay.appleid.com"))
        XCTAssertNil(
            SignInProfilePolicy.extractDisplayName(
                firstName: "jane@example.com", lastName: nil, fullName: nil))
        XCTAssertNil(
            SignInProfilePolicy.extractDisplayName(firstName: "   ", lastName: "\n\t", fullName: "\u{0007}"))
    }

    func testSanitizeDisplayNameStripsAllUnicodeCategoryCScalars() {
        XCTAssertEqual(
            SignInProfilePolicy.sanitizeDisplayName("Jane\u{200E} \u{200D}Doe\u{F8FF}"),
            "Jane Doe")
        XCTAssertEqual(
            SignInProfilePolicy.sanitizeDisplayName("Alex\u{200C}\u{200F}"),
            "Alex")
        XCTAssertNil(SignInProfilePolicy.sanitizeDisplayName("\u{F8FF}\u{200D}\u{200E}"))
        XCTAssertEqual(
            SignInProfilePolicy.resolveAutomaticDisplayName(
                preferredName: "\u{F8FF}\u{200D}", generatedUsername: "calm_otter_48291"),
            "Calm Otter")
    }

    func testSanitizeDisplayNameBoundsLengthWithoutSplittingGraphemes() {
        let longASCII = String(repeating: "a", count: 100)
        let boundedASCII = SignInProfilePolicy.sanitizeDisplayName(longASCII)
        XCTAssertEqual(boundedASCII?.unicodeScalars.count, 80)

        // Each decomposed "e\u{0301}" is 1 Character and 2 Unicode scalars.
        let prefix = String(repeating: "a", count: 79)
        let combining = prefix + "e\u{0301}" + "z"
        let boundedUnicode = SignInProfilePolicy.sanitizeDisplayName(combining)
        XCTAssertEqual(boundedUnicode, prefix)
        XCTAssertLessThanOrEqual(boundedUnicode?.unicodeScalars.count ?? 0, 80)
    }

    func testResolveAutomaticDisplayNameCoversFirstTimeAndRepeatNilNameAppleSignIn() {
        XCTAssertEqual(
            SignInProfilePolicy.resolveAutomaticDisplayName(
                preferredName: "Jane Doe", generatedUsername: "calm_otter_48291"),
            "Jane Doe")
        XCTAssertEqual(
            SignInProfilePolicy.resolveAutomaticDisplayName(
                preferredName: nil, generatedUsername: "calm_otter_48291"),
            "Calm Otter")
        XCTAssertEqual(
            SignInProfilePolicy.resolveAutomaticDisplayName(
                preferredName: "xyz99@privaterelay.appleid.com", generatedUsername: "bright_finch_12345"),
            "Bright Finch")
        XCTAssertEqual(
            SignInProfilePolicy.fallbackDisplayName(forUsername: "x1"),
            SignInProfilePolicy.defaultFallbackDisplayName)
    }

    func testFallbackDisplayNameIsAlwaysValidForGeneratedHandles() {
        var rng = PolicySeededGenerator(state: 99)
        for _ in 0..<100 {
            let handle = HandleGenerator.generate(using: &rng)
            let displayName = SignInProfilePolicy.fallbackDisplayName(forUsername: handle)
            XCTAssertFalse(displayName.isEmpty)
            XCTAssertLessThanOrEqual(displayName.unicodeScalars.count, SignInProfilePolicy.maximumDisplayNameScalars)
            XCTAssertFalse(displayName.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) }))
            XCTAssertEqual(displayName.split(separator: " ").count, 2)
        }
    }
}
