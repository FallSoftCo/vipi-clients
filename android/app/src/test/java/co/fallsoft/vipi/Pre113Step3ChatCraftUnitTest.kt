package co.fallsoft.vipi

import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonPolicy
import co.fallsoft.vipi.chat.ActiveVoiceCallState
import co.fallsoft.vipi.chat.InChatCallPolicy
import co.fallsoft.vipi.chat.VoiceCallHostSurface
import co.fallsoft.vipi.chat.shouldRenderInlineBubbleErrorText
import co.fallsoft.vipi.immersion.VoiceBannerKind
import co.fallsoft.vipi.immersion.resolveVoiceBannerKind
import co.fallsoft.vipi.immersion.shouldShowFloatingNaturalVoicePill
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.speech.NeuralVoiceState
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying Step 3 of the Pre-1.1.3 UI/UX Craft Overhaul (Android):
 * 1. Active voice calls host directly inside the peer's real `FriendConversationScreen` with no
 *    duplicate chat view and zero redundant `"Chat"` button, plus a return strip when away.
 * 2. Sleek resting Chat Horizon height (`84–98dp`), pull-down expand bounds & snap physics, and
 *    soft vertical fade-out overlap constants.
 * 3. Floating `"Install natural voice"` pill resolution/dismissal kept outside bottom composers.
 * 4. Removal of bottom `"Hold for downtime"` bar in favor of quiet Horizon badges.
 * 5. Calm non-inline failed-send status beside bubbles with zero ugly inline bubble errors.
 */
class Pre113Step3ChatCraftUnitTest {
    private fun sourceFile(relPath: String): File {
        val candidates =
            listOf(
                File(relPath),
                File("app/$relPath"),
                File("android/app/$relPath"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relPath from ${File(".").absolutePath}")
    }

    @Test
    fun inChatCallPolicyRoutesActiveCallsIntoPeerChatAndReturnStripWhenAway() {
        val peer = UUID.randomUUID()
        val ringing =
            ActiveVoiceCallState(
                callId = "call-1",
                peer = peer,
                peerName = "Maya",
                sessionState = CallSessionState.INCOMING_RINGING,
            )
        val connecting = ringing.copy(sessionState = CallSessionState.CONNECTING)
        val connected =
            ringing.copy(
                sessionState = CallSessionState.CONNECTED,
                remoteAudioLevel = 0.35f,
            )
        val mutedLocal =
            connected.copy(
                muted = true,
                localAudioLevel = 0.50f,
                remoteAudioLevel = 0.01f,
            )
        val ended = ringing.copy(sessionState = CallSessionState.ENDED)

        assertNull(InChatCallPolicy.resolveHostSurface(null, isViewingPeerConversation = true))
        assertEquals(
            VoiceCallHostSurface.INCOMING_RINGING_OVERLAY,
            InChatCallPolicy.resolveHostSurface(ringing, isViewingPeerConversation = false),
        )
        assertEquals(
            VoiceCallHostSurface.IN_CHAT_STAGE,
            InChatCallPolicy.resolveHostSurface(connecting, isViewingPeerConversation = true),
        )
        assertEquals(
            VoiceCallHostSurface.IN_CHAT_STAGE,
            InChatCallPolicy.resolveHostSurface(connected, isViewingPeerConversation = true),
        )
        assertEquals(
            VoiceCallHostSurface.RETURN_STRIP,
            InChatCallPolicy.resolveHostSurface(connected, isViewingPeerConversation = false),
        )
        assertEquals(
            VoiceCallHostSurface.ENDED_OVERLAY,
            InChatCallPolicy.resolveHostSurface(ended, isViewingPeerConversation = true),
        )

        // Auto-route fires once per call transition into active non-ringing state.
        assertNull(InChatCallPolicy.shouldAutoRouteToPeerChat(null, ringing))
        assertEquals(peer, InChatCallPolicy.shouldAutoRouteToPeerChat(null, connecting))
        assertNull(InChatCallPolicy.shouldAutoRouteToPeerChat("call-1", connected))
        assertNull(InChatCallPolicy.shouldAutoRouteToPeerChat("call-1", ended))

        assertTrue(InChatCallPolicy.shouldShowInChatCallControls(connected, peer))
        assertFalse(InChatCallPolicy.shouldShowInChatCallControls(connected, UUID.randomUUID()))
        assertFalse(InChatCallPolicy.shouldShowInChatCallControls(ringing, peer))
        assertFalse(InChatCallPolicy.shouldShowInChatCallControls(ended, peer))

        assertTrue(InChatCallPolicy.isRemoteSpeaking(connected))
        assertTrue(InChatCallPolicy.isAnySpeaking(connected))
        assertFalse(InChatCallPolicy.isLocalSpeaking(mutedLocal))
        assertFalse(InChatCallPolicy.isAnySpeaking(mutedLocal))

        assertFalse(InChatCallPolicy.ACTIVE_CALL_HAS_CHAT_BUTTON)
        assertEquals(64, InChatCallPolicy.ACTIVE_CALL_CONTROL_SIZE_DP)
    }

    @Test
    fun chatHorizonRestingHeightBoundsPullToExpandAndOverlapFade() {
        val resting = ParticipantChatHorizonPolicy.RESTING_CONTENT_HEIGHT_PT
        val expanded = ParticipantChatHorizonPolicy.EXPANDED_CONTENT_HEIGHT_PT
        val callResting = ParticipantChatHorizonPolicy.CALL_RESTING_CONTENT_HEIGHT_PT
        assertTrue("Resting height $resting should be within 84..98dp", resting in 84f..98f)
        assertTrue("Expanded height must meaningfully exceed resting", expanded > resting + 120f)
        assertTrue(
            "Call resting height must sit between resting and expanded",
            callResting in resting..expanded,
        )
        assertTrue(ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP >= 18f)
        assertTrue(
            ParticipantChatHorizonPolicy.TIMELINE_TOP_FADE_DP >=
                ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP
        )

        assertEquals(resting, ParticipantChatHorizonPolicy.clampHeaderHeightPt(10f), 0.001f)
        assertEquals(expanded, ParticipantChatHorizonPolicy.clampHeaderHeightPt(999f), 0.001f)
        assertEquals(
            0f,
            ParticipantChatHorizonPolicy.expandFractionForHeight(resting),
            0.001f,
        )
        assertEquals(
            1f,
            ParticipantChatHorizonPolicy.expandFractionForHeight(expanded),
            0.001f,
        )
        assertEquals(
            0.5f,
            ParticipantChatHorizonPolicy.expandFractionForHeight((resting + expanded) / 2f),
            0.001f,
        )

        assertTrue(ParticipantChatHorizonPolicy.settleHeaderExpanded(0.1f, 600f))
        assertFalse(ParticipantChatHorizonPolicy.settleHeaderExpanded(0.9f, -600f))
        assertTrue(ParticipantChatHorizonPolicy.settleHeaderExpanded(0.4f, 0f))
        assertFalse(ParticipantChatHorizonPolicy.settleHeaderExpanded(0.2f, 0f))
        assertTrue(ParticipantChatHorizonPolicy.shouldUseSleepingZone(isInQuietHours = true))
        assertFalse(ParticipantChatHorizonPolicy.shouldUseSleepingZone(isInQuietHours = false))
    }

    @Test
    fun floatingNaturalVoicePillResolvesStatesAndRespectsDismissalAndOverlays() {
        assertNull(
            resolveVoiceBannerKind(
                downloadsEnabled = false,
                needsBetterVoice = true,
                catalogApproxMb = 45,
                neuralState = NeuralVoiceState.Idle,
            )
        )
        val download =
            resolveVoiceBannerKind(
                downloadsEnabled = true,
                needsBetterVoice = true,
                catalogApproxMb = 45,
                neuralState = NeuralVoiceState.Idle,
            )
        assertEquals(VoiceBannerKind.Download(45), download)

        val google =
            resolveVoiceBannerKind(
                downloadsEnabled = true,
                needsBetterVoice = true,
                catalogApproxMb = null,
                neuralState = NeuralVoiceState.Idle,
            )
        assertEquals(VoiceBannerKind.GoogleInstall, google)

        val downloading =
            resolveVoiceBannerKind(
                downloadsEnabled = true,
                needsBetterVoice = false,
                catalogApproxMb = 45,
                neuralState = NeuralVoiceState.Downloading(progress = 0.42f),
            )
        assertEquals(VoiceBannerKind.Downloading(42), downloading)

        assertTrue(
            shouldShowFloatingNaturalVoicePill(
                download,
                dismissed = false,
                suppressedByOverlay = false,
            )
        )
        assertFalse(
            shouldShowFloatingNaturalVoicePill(
                download,
                dismissed = true,
                suppressedByOverlay = false,
            )
        )
        assertFalse(
            shouldShowFloatingNaturalVoicePill(
                download,
                dismissed = false,
                suppressedByOverlay = true,
            )
        )
        // Active download stays gently visible even if prompt had been dismissed earlier.
        assertTrue(
            shouldShowFloatingNaturalVoicePill(
                downloading,
                dismissed = true,
                suppressedByOverlay = false,
            )
        )
        assertFalse(
            shouldShowFloatingNaturalVoicePill(
                downloading,
                dismissed = false,
                suppressedByOverlay = true,
            )
        )
    }

    @Test
    fun inlineBubbleErrorTextSuppressedWhenSideErrorIndicatorIsProvided() {
        assertFalse(shouldRenderInlineBubbleErrorText("failed", hasSideErrorIndicator = true))
        assertFalse(shouldRenderInlineBubbleErrorText("expired", hasSideErrorIndicator = true))
        assertFalse(shouldRenderInlineBubbleErrorText("cancelled", hasSideErrorIndicator = true))
        assertTrue(shouldRenderInlineBubbleErrorText("failed", hasSideErrorIndicator = false))
        assertFalse(shouldRenderInlineBubbleErrorText("delivered", hasSideErrorIndicator = false))
    }

    @Test
    fun sourceInvariantsGuardStep3Overhaul() {
        val callScreen = sourceFile("src/main/java/co/fallsoft/vipi/chat/CallScreen.kt").readText()
        assertFalse(callScreen.contains("CallLiveChatTranscriptPane"))
        assertFalse(callScreen.contains("call-live-chat-list"))
        assertFalse(callScreen.contains("call-quick-compose-input"))

        val callComponents =
            sourceFile("src/main/java/co/fallsoft/vipi/chat/CallScreenComponents.kt").readText()
        assertFalse(callComponents.contains("call-quick-chat-toggle"))
        assertFalse(callComponents.contains("label = \"Chat\""))

        val dmComposer =
            sourceFile("src/main/java/co/fallsoft/vipi/chat/FriendConversationComposer.kt")
                .readText()
        assertFalse(dmComposer.contains("ConversationVoiceUpgradeBanner"))
        assertFalse(dmComposer.contains("PeerQuietHoursWhisperPill"))

        val groupComposer =
            sourceFile("src/main/java/co/fallsoft/vipi/groups/GroupConversationComposer.kt")
                .readText()
        assertFalse(groupComposer.contains("ConversationVoiceUpgradeBanner"))

        val fullBubble =
            sourceFile("src/main/java/co/fallsoft/vipi/immersion/FullMessageBubble.kt").readText()
        assertFalse(fullBubble.contains("lookup_reading_unavailable"))
        assertFalse(fullBubble.contains("SpeechNoticeDedupe.bubbleFailureText"))
        assertFalse(fullBubble.contains("translation-failed-status"))

        val groupRow =
            sourceFile("src/main/java/co/fallsoft/vipi/groups/GroupMessageRow.kt").readText()
        assertTrue(groupRow.contains("FailedSendStatusIndicator"))
        assertTrue(groupRow.contains("hasSideErrorIndicator = true"))

        val dmRow =
            sourceFile("src/main/java/co/fallsoft/vipi/chat/FriendConversationRow.kt").readText()
        assertTrue(dmRow.contains("FailedSendStatusIndicator"))
        assertTrue(dmRow.contains("hasSideErrorIndicator = true"))
    }
}
