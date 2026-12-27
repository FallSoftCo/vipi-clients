package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.InboxTopAnchorState
import co.fallsoft.vipi.chat.resolveCallMeBubbleText
import co.fallsoft.vipi.chat.shouldBypassImmersionForCallMe
import co.fallsoft.vipi.chat.shouldScrollInboxToTopOnPrepend
import co.fallsoft.vipi.mebot.shouldShowMeReturnToChatsPill
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinalThreeGoDefectsRegressionTest {
    @Test
    fun defect1_meSpaceExposesReturnToChatsPillEvenWhenProfileHeaderIsProvided() {
        // Root cause regression: when profileHeaderContent != null, MeSpaceEditorialTopBar is
        // hidden; the floating "<- Chats" pill MUST remain visible whenever onReturnToChats is set.
        assertTrue(
            shouldShowMeReturnToChatsPill(
                hasProfileHeader = true,
                hasReturnCallback = true,
                showingWizard = false,
            )
        )
        assertFalse(
            shouldShowMeReturnToChatsPill(
                hasProfileHeader = false,
                hasReturnCallback = true,
                showingWizard = false,
            )
        )
        assertFalse(
            shouldShowMeReturnToChatsPill(
                hasProfileHeader = true,
                hasReturnCallback = false,
                showingWizard = false,
            )
        )
        assertFalse(
            shouldShowMeReturnToChatsPill(
                hasProfileHeader = true,
                hasReturnCallback = true,
                showingWizard = true,
            )
        )
    }

    @Test
    fun defect2_hoistedTopAnchorRecoversPromotedOneToOneThreadAcrossChatNavigation() {
        val anchor = InboxTopAnchorState()
        val homeKey = listOf("user-android", "groups-v2", "ALL", false)
        val groupKey = "group-prod-reverify-qa"
        val peerKey = "peer-vipi-qa-ios"

        // 1. User sits at top of Floor 0 All with Prod Reverify QA on top.
        anchor.syncResetKey(homeKey, atZeroZero = true)
        anchor.previousTopKey = groupKey
        anchor.pinnedAtTop = true

        // 2. User opens Vipi QA iOS (ChatsInbox leaves composition), exchanges 1:1 messages at
        // 4:26-4:27 AM so Vipi QA iOS promotes above Prod Reverify QA, then presses Back.
        // Compose's LazyListState stayed anchored onto Prod Reverify QA (now shifted down, so
        // atZeroZero == false on re-entry).
        anchor.syncResetKey(homeKey, atZeroZero = false)
        assertTrue(anchor.pinnedAtTop)
        assertEquals(groupKey, anchor.previousTopKey)
        assertTrue(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = anchor.previousTopKey,
                currentTopKey = peerKey,
                previousTopStillPresent = true,
                pinnedAtTop = anchor.pinnedAtTop,
                scrollInProgress = false,
                searchActive = false,
            )
        )

        // 3. When user genuinely scrolled down before leaving Home, returning does not hijack.
        anchor.pinnedAtTop = false
        assertFalse(
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = anchor.previousTopKey,
                currentTopKey = peerKey,
                previousTopStillPresent = true,
                pinnedAtTop = anchor.pinnedAtTop,
                scrollInProgress = false,
                searchActive = false,
            )
        )

        // 4. Switching filter tab or account resets anchor cleanly to live (0, 0) state.
        val unreadKey = listOf("user-android", "groups-v2", "UNREAD", false)
        anchor.syncResetKey(unreadKey, atZeroZero = false)
        assertFalse(anchor.pinnedAtTop)
        assertNull(anchor.previousTopKey)
    }

    @Test
    fun defect3_callMeMessagesBypassImmersionAndRenderCleanLocalizedSummary() {
        val nowMs = 1_766_827_600_000L
        val payload =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.WHEN_FREE,
                urgency = CallMeUrgency.CASUAL,
                topic = null,
                nowMs = nowMs,
                id = UUID.randomUUID().toString(),
            )
        assertTrue(shouldBypassImmersionForCallMe(ChatFeatures(callMe = payload)))
        assertFalse(shouldBypassImmersionForCallMe(ChatFeatures()))
        assertFalse(shouldBypassImmersionForCallMe(null))

        val rendered =
            resolveCallMeBubbleText(
                payload = payload,
                baseCallMeLabel = "Call me · %1\$s",
                windowLabel = "When free",
            )
        assertEquals("📞 Call me · When free", rendered)
        assertFalse(rendered.contains("Cuando", ignoreCase = true))

        val withTopic =
            resolveCallMeBubbleText(
                payload = payload.copy(topic = "quick sync"),
                baseCallMeLabel = "Call me · %1\$s",
                windowLabel = "When free",
            )
        assertEquals("📞 Call me · When free — quick sync", withTopic)
    }
}
