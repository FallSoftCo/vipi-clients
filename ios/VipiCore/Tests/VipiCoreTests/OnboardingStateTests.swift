import Foundation
import Testing
@testable import VipiCore

@Suite("OnboardingState & IdentityOnboardingPolicy")
struct OnboardingStateTests {
    @Test func resolveParsesExactWireStatesAndFallsBackForLegacyServers() {
        #expect(OnboardingState.resolve(raw: "GUEST", isGuest: false) == .guest)
        #expect(OnboardingState.resolve(raw: "IDENTITY_REQUIRED", isGuest: false) == .identityRequired)
        #expect(OnboardingState.resolve(raw: "ACTIVE", isGuest: true) == .active)
        #expect(OnboardingState.resolve(raw: nil, isGuest: true) == .guest)
        #expect(OnboardingState.resolve(raw: nil, isGuest: false) == .active)
        #expect(OnboardingState.resolve(raw: "", isGuest: true) == .guest)
        #expect(OnboardingState.resolve(raw: "unknown_future", isGuest: false) == .active)

        #expect(OnboardingState.identityRequired.requiresIdentitySetup)
        #expect(!OnboardingState.guest.requiresIdentitySetup)
        #expect(!OnboardingState.active.requiresIdentitySetup)
    }

    @Test func prefillPrefersProviderNameAndFallsBackToReformattedHandle() {
        #expect(
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName: "  Maya   Lin ",
                suggestedHandle: "cedar_brook_48291"
            ) == "Maya Lin"
        )
        #expect(
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName: nil,
                suggestedHandle: "cedar_brook_48291"
            ) == "Cedar Brook"
        )
        #expect(
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName: "   ",
                suggestedHandle: "cedar_brook"
            ) == "Cedar Brook"
        )
        #expect(
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName: "user@privaterelay.appleid.com",
                suggestedHandle: "@cedar_brook_99123"
            ) == "Cedar Brook"
        )
        #expect(IdentityOnboardingPolicy.displayNameFromHandle("g_123456") == "Vipi Member")
    }

    @Test func validateDisplayNameEnforcesOneToEightyScalars() {
        #expect(IdentityOnboardingPolicy.validateDisplayName("   ") == .empty)
        #expect(IdentityOnboardingPolicy.validateDisplayName("  Rjun Iyer  ") == .valid("Rjun Iyer"))
        #expect(
            IdentityOnboardingPolicy.validateDisplayName(String(repeating: "x", count: 81))
                == .tooLong(count: 81, max: 80)
        )
        let eightyEmoji = String(repeating: "🌟", count: 80)
        #expect(IdentityOnboardingPolicy.validateDisplayName(eightyEmoji) == .valid(eightyEmoji))
    }

    @Test func usernameAvailabilityDecodesAndNormalizesReasons() throws {
        let data = Data(#"{"available":false,"reason":"reserved"}"#.utf8)
        let decoded = try JSONDecoder().decode(UsernameAvailabilityResult.self, from: data)
        #expect(!decoded.available)
        #expect(decoded.reason == .reserved)
        #expect(UsernameAvailabilityReason.fromWire("ok") == .ok)
        #expect(UsernameAvailabilityReason.fromWire("taken") == .taken)
        #expect(UsernameAvailabilityReason.fromWire("unknown") == .invalid)
    }

    @Test func peerContactStaleTTLBoundaryIsExactlyTwentyFourHours() {
        let now: Int64 = 1_700_100_000_000
        let ttl = IdentityOnboardingPolicy.peerContactStaleTTLMs
        #expect(IdentityOnboardingPolicy.isPeerContactStale(lastFetchedAtMs: nil, nowMs: now))
        #expect(IdentityOnboardingPolicy.isPeerContactStale(lastFetchedAtMs: 0, nowMs: now))
        #expect(!IdentityOnboardingPolicy.isPeerContactStale(lastFetchedAtMs: now - ttl + 1, nowMs: now))
        #expect(IdentityOnboardingPolicy.isPeerContactStale(lastFetchedAtMs: now - ttl, nowMs: now))
        #expect(IdentityOnboardingPolicy.isPeerContactStale(lastFetchedAtMs: now - ttl - 5_000, nowMs: now))
    }

    @Test func validPeerProfileRejectsMalformedUsernamesAndControlChars() {
        #expect(IdentityOnboardingPolicy.isValidPeerProfile(username: "cedar_brook", displayName: "Cedar Brook"))
        #expect(!IdentityOnboardingPolicy.isValidPeerProfile(username: "1bad", displayName: "Name"))
        #expect(!IdentityOnboardingPolicy.isValidPeerProfile(username: "cedar_brook", displayName: "  "))
        #expect(!IdentityOnboardingPolicy.isValidPeerProfile(username: "cedar_brook", displayName: "Hi\u{07}"))
    }
}
