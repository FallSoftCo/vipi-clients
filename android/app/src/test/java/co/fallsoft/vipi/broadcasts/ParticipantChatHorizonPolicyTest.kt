package co.fallsoft.vipi.broadcasts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParticipantChatHorizonPolicyTest {
    private fun makeRecord(
        id: String,
        senderId: String,
        displayName: String,
        text: String,
        sentAtMs: Long,
    ): DecryptedBroadcastRecord =
        DecryptedBroadcastRecord(
            authenticatedSenderId = senderId,
            senderDisplayName = displayName,
            envelope =
                BroadcastInnerEnvelope(
                    broadcastId = id,
                    sentAtMs = sentAtMs,
                    expiresAtMs = sentAtMs + BroadcastsPolicy.DEFAULT_TTL_SECONDS * 1_000L,
                    audienceSubsetId = "circle.close",
                    keyEpoch = 1,
                    content = BroadcastInnerContent.StatusNote(text, null),
                ),
            receivedAtMs = sentAtMs,
            isSeen = false,
        )

    @Test
    fun filterDeckToParticipantsStrictlyExcludesOutsidersAndKeepsSelfAndThreadPeers() {
        val nowMs = 1_750_000_000_000L
        val selfId = "user-self"
        val peerInChat = "user-maya"
        val peerInGroup = "user-kenji"
        val outsider = "user-stranger"

        val fullDeck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records =
                    listOf(
                        makeRecord(
                            "00000000-0000-4000-8000-000000000001",
                            selfId,
                            "Me",
                            "Morning coffee",
                            nowMs - 10_000L,
                        ),
                        makeRecord(
                            "00000000-0000-4000-8000-000000000002",
                            peerInChat,
                            "Maya",
                            "Rain in Brooklyn",
                            nowMs - 20_000L,
                        ),
                        makeRecord(
                            "00000000-0000-4000-8000-000000000003",
                            peerInGroup,
                            "Kenji",
                            "Walk in Gion",
                            nowMs - 30_000L,
                        ),
                        makeRecord(
                            "00000000-0000-4000-8000-000000000004",
                            outsider,
                            "Stranger",
                            "Should NOT leak",
                            nowMs - 5_000L,
                        ),
                    ),
                nowMs = nowMs,
                localZoneId = "UTC",
                selfUserId = selfId,
            )
        assertEquals("Precondition: all 4 valid records enter deck", 4, fullDeck.cards.size)

        // 1:1 thread scoped strictly to self + Maya
        val dmScoped =
            ParticipantChatHorizonPolicy.filterDeckToParticipants(
                deck = fullDeck,
                allowedParticipantIds = setOf(peerInChat.uppercase()),
                selfUserId = selfId,
            )
        val dmSenders =
            dmScoped.cards
                .mapNotNull { DailyRitualMomentPolicy.senderIdForCard(it, selfUserId = null) }
                .toSet()
        assertEquals(setOf(selfId, peerInChat), dmSenders)
        assertFalse(outsider in dmSenders)
        assertFalse(peerInGroup in dmSenders)
        assertEquals(dmScoped.cards.size, dmScoped.horizonPreview.count)
        assertTrue(
            dmScoped.horizonPreview.topSenderOrbs.all {
                it.senderId != outsider && it.senderId != peerInGroup
            }
        )

        // Group thread scoped strictly to self + Maya + Kenji
        val groupScoped =
            ParticipantChatHorizonPolicy.filterDeckToParticipants(
                deck = fullDeck,
                allowedParticipantIds = setOf(peerInChat, peerInGroup),
                selfUserId = selfId,
            )
        val groupSenders =
            groupScoped.cards
                .mapNotNull { DailyRitualMomentPolicy.senderIdForCard(it, selfUserId = null) }
                .toSet()
        assertEquals(setOf(selfId, peerInChat, peerInGroup), groupSenders)
        assertFalse(outsider in groupSenders)
    }

    @Test
    fun placeForParticipantIsDeterministicAndHonorsExplicitPlaceOverride() {
        val inferredA = ParticipantChatHorizonPolicy.placeForParticipant("peer-abc-123")
        val inferredB = ParticipantChatHorizonPolicy.placeForParticipant("PEER-ABC-123")
        assertEquals(inferredA, inferredB)
        assertTrue(inferredA.contains('/'))

        val explicit =
            ParticipantChatHorizonPolicy.placeForParticipant(
                userId = "peer-abc-123",
                explicitPlaceId = "us/ny/nyc/brooklyn/williamsburg",
            )
        assertEquals("us/nyc/brooklyn/williamsburg", explicit)
        assertEquals(88f, ParticipantChatHorizonPolicy.FIXED_HEIGHT_PT, 0.001f)
        assertEquals(88f, ParticipantChatHorizonPolicy.RESTING_CONTENT_HEIGHT_PT, 0.001f)
        assertEquals(88f, ParticipantChatHorizonPolicy.HEADER_CONTENT_HEIGHT_PT, 0.001f)
        assertEquals(136f, ParticipantChatHorizonPolicy.CALL_RESTING_CONTENT_HEIGHT_PT, 0.001f)
        assertEquals(248f, ParticipantChatHorizonPolicy.EXPANDED_CONTENT_HEIGHT_PT, 0.001f)
        assertEquals(48f, ParticipantChatHorizonPolicy.HEADER_SCRIM_HEIGHT_PT, 0.001f)
        assertEquals(0.30f, ParticipantChatHorizonPolicy.HEADER_SCRIM_TOP_ALPHA, 0.001f)
        assertEquals(0.88f, ParticipantChatHorizonPolicy.HEADER_PILL_SURFACE_ALPHA, 0.001f)
        assertFalse(
            ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(hitFloatingChrome = true)
        )
        assertTrue(
            ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(hitFloatingChrome = false)
        )
        assertTrue(ParticipantChatHorizonPolicy.shouldRenderHeader(participantCount = 0))
        assertTrue(ParticipantChatHorizonPolicy.shouldRenderHeader(participantCount = 3))
    }
}
