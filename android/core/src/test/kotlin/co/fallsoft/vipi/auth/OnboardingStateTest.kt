package co.fallsoft.vipi.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStateTest {
    @Test
    fun resolveParsesExactWireStatesAndFallsBackForLegacyServers() {
        assertEquals(OnboardingState.GUEST, OnboardingState.resolve("GUEST", isGuest = false))
        assertEquals(
            OnboardingState.IDENTITY_REQUIRED,
            OnboardingState.resolve("IDENTITY_REQUIRED", isGuest = false),
        )
        assertEquals(OnboardingState.ACTIVE, OnboardingState.resolve("ACTIVE", isGuest = true))
        assertEquals(OnboardingState.GUEST, OnboardingState.resolve(null, isGuest = true))
        assertEquals(OnboardingState.ACTIVE, OnboardingState.resolve(null, isGuest = false))
        assertEquals(OnboardingState.GUEST, OnboardingState.resolve("", isGuest = true))
        assertEquals(
            OnboardingState.ACTIVE,
            OnboardingState.resolve("unknown_future", isGuest = false),
        )

        assertTrue(OnboardingState.IDENTITY_REQUIRED.requiresIdentitySetup)
        assertFalse(OnboardingState.GUEST.requiresIdentitySetup)
        assertFalse(OnboardingState.ACTIVE.requiresIdentitySetup)
    }

    @Test
    fun prefillPrefersProviderNameAndFallsBackToReformattedHandle() {
        assertEquals(
            "Maya Lin",
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName = "  Maya   Lin ",
                suggestedHandle = "cedar_brook_48291",
            ),
        )
        assertEquals(
            "Cedar Brook",
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName = null,
                suggestedHandle = "cedar_brook_48291",
            ),
        )
        assertEquals(
            "Cedar Brook",
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName = "   ",
                suggestedHandle = "cedar_brook",
            ),
        )
        assertEquals(
            "Cedar Brook",
            IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName = "user@privaterelay.appleid.com",
                suggestedHandle = "@cedar_brook_99123",
            ),
        )
        assertEquals(
            "Vipi Member",
            IdentityOnboardingPolicy.displayNameFromHandle("g_123456"),
        )
    }

    @Test
    fun sanitizeDisplayNameRejectsEmailsAndBoundsCodePoints() {
        assertNull(IdentityOnboardingPolicy.sanitizeDisplayName("a@b.com"))
        assertNull(IdentityOnboardingPolicy.sanitizeDisplayName("\u0000\u200B  "))
        val eighty = "a".repeat(80)
        assertEquals(eighty, IdentityOnboardingPolicy.sanitizeDisplayName(eighty))
        val eightyOne = "a".repeat(81)
        assertEquals(80, IdentityOnboardingPolicy.sanitizeDisplayName(eightyOne)?.length)
        val emojiName = "🌟".repeat(81)
        val sanitizedEmoji = IdentityOnboardingPolicy.sanitizeDisplayName(emojiName)
        assertEquals(80, sanitizedEmoji?.codePointCount(0, sanitizedEmoji.length))
    }

    @Test
    fun validateDisplayNameEnforcesOneToEightyCodePoints() {
        assertEquals(
            DisplayNameValidation.Empty,
            IdentityOnboardingPolicy.validateDisplayName("   "),
        )
        assertEquals(
            DisplayNameValidation.Valid("Rjun Iyer"),
            IdentityOnboardingPolicy.validateDisplayName("  Rjun Iyer  "),
        )
        assertEquals(
            DisplayNameValidation.TooLong(81, 80),
            IdentityOnboardingPolicy.validateDisplayName("x".repeat(81)),
        )
        assertEquals(
            DisplayNameValidation.Valid("🌟".repeat(80)),
            IdentityOnboardingPolicy.validateDisplayName("🌟".repeat(80)),
        )
    }

    @Test
    fun usernameAvailabilityReasonParsesAllWireValues() {
        assertEquals(UsernameAvailabilityReason.OK, UsernameAvailabilityReason.fromWire("ok"))
        assertEquals(
            UsernameAvailabilityReason.INVALID,
            UsernameAvailabilityReason.fromWire("invalid"),
        )
        assertEquals(
            UsernameAvailabilityReason.RESERVED,
            UsernameAvailabilityReason.fromWire("reserved"),
        )
        assertEquals(UsernameAvailabilityReason.TAKEN, UsernameAvailabilityReason.fromWire("taken"))
        assertEquals(
            UsernameAvailabilityReason.INVALID,
            UsernameAvailabilityReason.fromWire("bogus"),
        )
    }

    @Test
    fun peerContactStaleTtlBoundaryIsExactlyTwentyFourHours() {
        val now = 1_700_100_000_000L
        val ttl = IdentityOnboardingPolicy.PEER_CONTACT_STALE_TTL_MS
        assertTrue(IdentityOnboardingPolicy.isPeerContactStale(null, now))
        assertTrue(IdentityOnboardingPolicy.isPeerContactStale(0L, now))
        assertFalse(IdentityOnboardingPolicy.isPeerContactStale(now - ttl + 1L, now))
        assertTrue(IdentityOnboardingPolicy.isPeerContactStale(now - ttl, now))
        assertTrue(IdentityOnboardingPolicy.isPeerContactStale(now - ttl - 5_000L, now))
    }

    @Test
    fun validPeerProfileRejectsMalformedUsernamesAndControlChars() {
        assertTrue(IdentityOnboardingPolicy.isValidPeerProfile("cedar_brook", "Cedar Brook"))
        assertFalse(IdentityOnboardingPolicy.isValidPeerProfile("1bad", "Name"))
        assertFalse(IdentityOnboardingPolicy.isValidPeerProfile("cedar_brook", "  "))
        assertFalse(IdentityOnboardingPolicy.isValidPeerProfile("cedar_brook", "Hi\u0007"))
        assertFalse(IdentityOnboardingPolicy.isValidPeerProfile("cedar_brook", "a".repeat(81)))
    }
}
