package co.fallsoft.vipi

import co.fallsoft.vipi.auth.GuestProtocol
import co.fallsoft.vipi.auth.IdentityOnboardingPolicy
import co.fallsoft.vipi.auth.OnboardingState
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.selectStaleContactCandidates
import co.fallsoft.vipi.chat.toLivingProfileData
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Fix456OnboardingAndProfileTest {
    private fun loadGuestVectors(): JSONObject {
        val candidates =
            listOf(
                File("../../qa/protocol/guest-vectors-v1.json"),
                File("../qa/protocol/guest-vectors-v1.json"),
                File("qa/protocol/guest-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull(File::exists)
                ?: error("Missing qa/protocol/guest-vectors-v1.json")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun guestVectorsIncludeOnboardingStatesAndNewEndpoints() {
        val vectors = loadGuestVectors()
        val states = vectors.getJSONArray("onboarding_states")
        val parsedStates = (0 until states.length()).map { states.getString(it) }.toSet()
        assertEquals(GuestProtocol.ONBOARDING_STATES, parsedStates)
        assertEquals(setOf("GUEST", "IDENTITY_REQUIRED", "ACTIVE"), parsedStates)

        val endpoints = vectors.getJSONObject("endpoints")
        assertEquals(
            GuestProtocol.PATH_COMPLETE_IDENTITY,
            endpoints.getJSONObject("complete_identity").getString("path"),
        )
        assertEquals(
            GuestProtocol.PATH_USERNAME_AVAILABILITY,
            endpoints.getJSONObject("username_availability").getString("path"),
        )
        assertEquals(
            GuestProtocol.PATH_UPDATE_PROFILE,
            endpoints.getJSONObject("update_profile").getString("path"),
        )
    }

    @Test
    fun chatProfileRoundTripsOnboardingStateWithLegacyFallback() {
        val id = UUID.randomUUID()
        val identityRequired =
            ChatProfile.parse(
                JSONObject()
                    .put("id", id.toString())
                    .put("username", "g_ab12cd34")
                    .put("display_name", "Guest")
                    .put("is_guest", false)
                    .put("onboarding_state", "IDENTITY_REQUIRED")
            )
        assertEquals(OnboardingState.IDENTITY_REQUIRED, identityRequired.onboardingState)
        assertTrue(identityRequired.onboardingState.requiresIdentitySetup)
        assertEquals("IDENTITY_REQUIRED", identityRequired.json().getString("onboarding_state"))

        val legacyGuest =
            ChatProfile.parse(
                JSONObject()
                    .put("id", id.toString())
                    .put("username", "g_ab12cd34")
                    .put("display_name", "Guest")
                    .put("is_guest", true)
            )
        assertEquals(OnboardingState.GUEST, legacyGuest.onboardingState)

        val legacyActive =
            ChatProfile.parse(
                JSONObject()
                    .put("id", id.toString())
                    .put("username", "maya_lin")
                    .put("display_name", "Maya Lin")
            )
        assertEquals(OnboardingState.ACTIVE, legacyActive.onboardingState)
        assertFalse(legacyActive.onboardingState.requiresIdentitySetup)
    }

    @Test
    fun staleContactSelectionRefreshesExpiredContactsAndExcludesFreshBlockedSelf() {
        val ownId = UUID.randomUUID()
        val freshPeer = UUID.randomUUID()
        val stalePeer = UUID.randomUUID()
        val missingTimestampPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val nowMs = 1_700_500_000_000L
        val ttl = IdentityOnboardingPolicy.PEER_CONTACT_STALE_TTL_MS

        val contacts =
            mapOf(
                ownId to ChatProfile(ownId, "self_user", "Self"),
                freshPeer to ChatProfile(freshPeer, "fresh_peer", "Fresh"),
                stalePeer to ChatProfile(stalePeer, "stale_peer", "Old Name"),
                missingTimestampPeer to ChatProfile(missingTimestampPeer, "missing_ts", "No TS"),
                blockedPeer to ChatProfile(blockedPeer, "blocked_peer", "Blocked"),
            )
        val fetchedAt =
            mapOf(
                freshPeer to (nowMs - ttl + 10_000L),
                stalePeer to (nowMs - ttl - 10_000L),
                blockedPeer to (nowMs - ttl - 10_000L),
            )
        val selected =
            selectStaleContactCandidates(
                threadPeers = listOf(freshPeer, stalePeer, ownId, blockedPeer),
                knownGroupPeers = listOf(missingTimestampPeer),
                ownAccountId = ownId,
                contacts = contacts,
                blockedPeers = setOf(blockedPeer),
                lookupAfterMs = emptyMap(),
                nowMs = 1_000L,
                contactFetchedAtMs = fetchedAt,
                staleWallClockNowMs = nowMs,
                limit = 10,
            )
        assertEquals(listOf(stalePeer, missingTimestampPeer), selected)
    }

    @Test
    fun livingProfileDataPreservesSharedIdentityFieldsAcrossModes() {
        val id = UUID.randomUUID()
        val profile =
            ChatProfile(
                id = id,
                username = "maya_lin",
                displayName = "Maya Lin",
                isGuest = false,
                onboardingState = OnboardingState.ACTIVE,
            )
        val living =
            profile.toLivingProfileData(
                placeLabel = "Williamsburg",
                rhythmLabel = "Studio",
                localTimeLabel = "9:41 AM",
                languagesSummary = "Japanese",
            )
        assertEquals(id, living.id)
        assertEquals("Maya Lin", living.displayName)
        assertEquals("maya_lin", living.username)
        assertEquals("Williamsburg", living.placeLabel)
        assertEquals("Studio", living.rhythmLabel)
        assertEquals("9:41 AM", living.localTimeLabel)
        assertEquals("Japanese", living.languagesSummary)
    }
}
