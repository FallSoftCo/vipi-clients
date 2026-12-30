package co.fallsoft.vipi.chat

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatGestureDiscoveryUnitTest {
    private class InMemoryGesturePrefs : GesturePrefsBackend {
        private val booleans = mutableMapOf<String, Boolean>()
        private val ints = mutableMapOf<String, Int>()

        override fun getBoolean(key: String, default: Boolean): Boolean = booleans[key] ?: default

        override fun putBoolean(key: String, value: Boolean) {
            booleans[key] = value
        }

        override fun getInt(key: String, default: Int): Int = ints[key] ?: default

        override fun putInt(key: String, value: Int) {
            ints[key] = value
        }

        override fun remove(key: String) {
            booleans.remove(key)
            ints.remove(key)
        }

        fun keyCount(): Int = booleans.size + ints.size
    }

    private fun message(
        outgoing: Boolean = false,
        text: String = "Hola",
        hasMediaOnlyPlaceholder: Boolean = false,
    ): ChatItem {
        val attachments =
            if (!hasMediaOnlyPlaceholder) emptyList()
            else
                listOf(
                    co.fallsoft.vipi.media.AttachmentManifest(
                        id = UUID.randomUUID(),
                        kind = co.fallsoft.vipi.media.AttachmentKind.PHOTO,
                        key = ByteArray(32) { 1 },
                        original =
                            co.fallsoft.vipi.media.MediaPart(
                                blobId = UUID.randomUUID(),
                                role = "original",
                                plaintextBytes = 128L,
                                ciphertextBytes = 144L,
                                ciphertextSHA256 = "0".repeat(64),
                            ),
                        thumbnail = null,
                        filename = "photo.jpg",
                        contentType = "image/jpeg",
                        width = 100,
                        height = 100,
                    )
                )
        return ChatItem(
            id = UUID.randomUUID(),
            peer = UUID.randomUUID(),
            text = if (hasMediaOnlyPlaceholder) "Photo" else text,
            createdAt = 1_700_000_000_000L,
            outgoing = outgoing,
            state = "delivered",
            cursor = "1",
            attachments = attachments,
        )
    }

    @Test
    fun progressiveStepsAdvanceInOrderAndRetirePermanently() {
        val prefs = InMemoryGesturePrefs()
        val coach = GestureDiscoveryCoach(prefs)

        assertEquals(GestureDiscoveryStep.TAP_TO_HEAR, coach.currentStep)

        coach.markLearnedTapToHear()
        assertEquals(GestureDiscoveryStep.HOLD_TO_PEEK, coach.currentStep)

        coach.beginHoldToRevealSession()
        coach.endHoldToRevealSession()
        assertEquals(GestureDiscoveryStep.PINCH_FOR_GRAMMAR, coach.currentStep)

        coach.markLearnedPinchForGrammar()
        assertNull(coach.currentStep)

        // Reloading from backend preserves permanent retirement.
        val reloaded = GestureDiscoveryCoach(prefs)
        assertNull(reloaded.currentStep)
        assertTrue(reloaded.learnedTapToHear)
        assertTrue(reloaded.learnedHoldToPeek)
        assertTrue(reloaded.learnedPinchForGrammar)
    }

    @Test
    fun outOfOrderPinchSkipsStepThreeAfterStepTwoCompletes() {
        val prefs = InMemoryGesturePrefs()
        val coach = GestureDiscoveryCoach(prefs)

        assertEquals(GestureDiscoveryStep.TAP_TO_HEAR, coach.currentStep)

        // User discovers pinch-for-grammar before tapping or holding.
        coach.markLearnedPinchForGrammar()
        assertEquals(GestureDiscoveryStep.TAP_TO_HEAR, coach.currentStep)

        coach.markLearnedTapToHear()
        assertEquals(GestureDiscoveryStep.HOLD_TO_PEEK, coach.currentStep)

        coach.markLearnedHoldToPeek()
        assertNull(coach.currentStep)
    }

    @Test
    fun longPressDisambiguationShowsForFirstThreeHoldsThenStops() {
        val prefs = InMemoryGesturePrefs()
        val coach = GestureDiscoveryCoach(prefs)

        // Hold 1
        assertTrue(coach.canShowHoldDisambiguation)
        coach.beginHoldToRevealSession()
        assertTrue(coach.shouldShowLongPressDisambiguation(revealing = true))
        assertFalse(coach.shouldShowLongPressDisambiguation(revealing = false))
        coach.endHoldToRevealSession()
        assertEquals(1, coach.holdDisambiguationShownCount)

        // Hold 2
        coach.beginHoldToRevealSession()
        assertTrue(coach.shouldShowLongPressDisambiguation(revealing = true))
        coach.endHoldToRevealSession()
        assertEquals(2, coach.holdDisambiguationShownCount)

        // Hold 3: MUST stay visible throughout the 3rd hold, then retire on release!
        coach.beginHoldToRevealSession()
        assertTrue(coach.shouldShowLongPressDisambiguation(revealing = true))
        coach.endHoldToRevealSession()
        assertEquals(3, coach.holdDisambiguationShownCount)

        // Hold 4+: permanently suppressed.
        assertFalse(coach.canShowHoldDisambiguation)
        coach.beginHoldToRevealSession()
        assertFalse(coach.shouldShowLongPressDisambiguation(revealing = true))
        coach.endHoldToRevealSession()
        assertEquals(3, coach.holdDisambiguationShownCount)

        // Re-instantiating from persisted backend keeps suppression.
        val reloaded = GestureDiscoveryCoach(prefs)
        assertEquals(3, reloaded.holdDisambiguationShownCount)
        assertFalse(reloaded.canShowHoldDisambiguation)
    }

    @Test
    fun longPressDisambiguationRequiresActiveTouchHoldSession() {
        val prefs = InMemoryGesturePrefs()
        val coach = GestureDiscoveryCoach(prefs)

        // Even with count == 0, revealing without beginHoldToRevealSession() must stay false
        // (covers same-language, untranslated, media-only, and TalkBack byTouch = false).
        assertEquals(0, coach.holdDisambiguationShownCount)
        assertFalse(coach.isDisambiguationActiveForCurrentHold)
        assertFalse(coach.shouldShowLongPressDisambiguation(revealing = true))
        assertFalse(coach.shouldShowLongPressDisambiguation(revealing = false))

        // Only true while an active touch hold session is open.
        coach.beginHoldToRevealSession()
        assertTrue(coach.shouldShowLongPressDisambiguation(revealing = true))
        coach.endHoldToRevealSession()
        assertFalse(coach.shouldShowLongPressDisambiguation(revealing = true))
        assertEquals(1, coach.holdDisambiguationShownCount)
    }

    @Test
    fun voiceWalkieAndCallMePingsAreNeverSelectedAsCoachTarget() {
        val voiceManifest =
            co.fallsoft.vipi.media.AttachmentManifest(
                id = UUID.randomUUID(),
                kind = co.fallsoft.vipi.media.AttachmentKind.VOICE,
                key = ByteArray(32) { 2 },
                original =
                    co.fallsoft.vipi.media.MediaPart(
                        blobId = UUID.randomUUID(),
                        role = "original",
                        plaintextBytes = 1024L,
                        ciphertextBytes = 1040L,
                        ciphertextSHA256 = "b".repeat(64),
                    ),
                thumbnail = null,
                filename = "walkie.m4a",
                contentType = "audio/mp4",
                durationMillis = 2_400L,
            )
        val foreignText = message(outgoing = false, text = "Salut")
        val voiceWalkie =
            ChatItem(
                id = UUID.randomUUID(),
                peer = foreignText.peer,
                text = "Voice walkie",
                createdAt = 1_700_000_001_000L,
                outgoing = false,
                state = "delivered",
                cursor = "2",
                attachments = listOf(voiceManifest),
            )
        val blankVoice =
            voiceWalkie.copy(id = UUID.randomUUID(), text = "  ", createdAt = 1_700_000_002_000L)
        val callMePing =
            ChatItem(
                id = UUID.randomUUID(),
                peer = foreignText.peer,
                text = "Call me now",
                createdAt = 1_700_000_003_000L,
                outgoing = false,
                state = "delivered",
                cursor = "3",
                features =
                    ChatFeatures(
                        callMe =
                            CallMePayload(
                                id = UUID.randomUUID().toString(),
                                action = CallMeAction.REQUEST,
                                urgency = CallMeUrgency.CASUAL,
                                window = CallMeWindow.WHEN_FREE,
                                delayMin = 0,
                                expiresAtMs = 1_700_003_600_000L,
                                topic = "free?",
                            )
                    ),
            )

        assertTrue(voiceWalkie.hasVoiceOnlyPlaceholder)
        assertTrue(voiceWalkie.hasMediaOnlyPlaceholder)
        assertTrue(blankVoice.hasVoiceOnlyPlaceholder)
        assertTrue(shouldBypassImmersionForCallMe(callMePing.features))
        assertEquals(
            foreignText.id,
            findLatestDirectGestureTooltipMessageId(
                messages = listOf(foreignText, voiceWalkie, blankVoice, callMePing),
                sourceLanguage = "en",
                targetLanguage = "fr",
                isMessageRequest = false,
                blocked = false,
            ),
        )
        assertNull(
            findLatestDirectGestureTooltipMessageId(
                messages = listOf(voiceWalkie, blankVoice, callMePing),
                sourceLanguage = "en",
                targetLanguage = "fr",
                isMessageRequest = false,
                blocked = false,
            )
        )
    }

    @Test
    fun stuckDeepImmersionTooltipNeverShowsEagerlyAndTriggersOnlyOnStuckSignals() {
        val tracker = DeepImmersionStuckTracker()
        val t0 = 1_000L

        // Never shown eagerly on chat open.
        tracker.syncObservation(eligible = true, nowMs = t0)
        assertFalse(
            tracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0,
            )
        )
        // Still hidden before linger threshold elapses.
        assertFalse(
            tracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS - 1L,
            )
        )
        // Shows after linger threshold with zero interaction.
        assertTrue(
            tracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS,
            )
        )
        // Blocked / compact / no toggle / no foreign message / shallow mode all suppress it.
        assertFalse(
            tracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = true,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS,
            )
        )
        assertFalse(
            tracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = true,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS,
            )
        )
        assertFalse(
            tracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = false,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS,
            )
        )
        assertFalse(
            tracker.shouldShow(
                deepModeActive = false,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS,
            )
        )
        assertFalse(
            tracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = false,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS,
            )
        )

        // Single tap counts as interaction (cancels linger trigger without showing immediately).
        val tapTracker = DeepImmersionStuckTracker()
        tapTracker.syncObservation(eligible = true, nowMs = t0)
        tapTracker.recordForeignTap()
        assertFalse(
            tapTracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS * 2L,
            )
        )
        assertNull(tapTracker.remainingLingerMs(eligible = true, nowMs = t0))

        // Second hesitant tap without revealing triggers the tooltip.
        tapTracker.recordForeignTap()
        assertTrue(
            tapTracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + 100L,
            )
        )
        // Successful long-press reveal suppresses it immediately.
        tapTracker.recordLongPressReveal()
        assertFalse(
            tapTracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS * 2L,
            )
        )

        // Replying suppresses the linger trigger, and explicit dismissal suppresses permanently.
        val replyTracker = DeepImmersionStuckTracker()
        replyTracker.syncObservation(eligible = true, nowMs = t0)
        replyTracker.recordReplySent()
        assertFalse(
            replyTracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS * 2L,
            )
        )
        val dismissedTracker = DeepImmersionStuckTracker()
        dismissedTracker.syncObservation(eligible = true, nowMs = t0)
        dismissedTracker.recordDismissed()
        assertFalse(
            dismissedTracker.shouldShow(
                deepModeActive = true,
                dismissed = false,
                blocked = false,
                isMessageRequest = false,
                compact = false,
                hasImmersionModeAction = true,
                hasVisibleForeignMessage = true,
                nowMs = t0 + DeepImmersionStuckTracker.STUCK_LINGER_MS * 2L,
            )
        )
    }

    @Test
    fun endingWithoutActiveHoldDoesNotConsumeDisambiguationCount() {
        val prefs = InMemoryGesturePrefs()
        val coach = GestureDiscoveryCoach(prefs)

        coach.endHoldToRevealSession()
        coach.endHoldToRevealSession()
        assertEquals(0, coach.holdDisambiguationShownCount)
        assertTrue(coach.canShowHoldDisambiguation)
    }

    @Test
    fun mutualExclusionDefersAnchoredTooltipWhileDeepImmersionOrOverlaysActive() {
        val coach = GestureDiscoveryCoach(InMemoryGesturePrefs())

        assertNull(
            coach.activeAnchoredStep(
                deepImmersionTooltipVisible = true,
                composing = false,
                voiceActive = false,
                revealing = false,
                hasEligibleForeignMessage = true,
            )
        )
        assertNull(
            coach.activeAnchoredStep(
                deepImmersionTooltipVisible = false,
                composing = true,
                voiceActive = false,
                revealing = false,
                hasEligibleForeignMessage = true,
            )
        )
        assertNull(
            coach.activeAnchoredStep(
                deepImmersionTooltipVisible = false,
                composing = false,
                voiceActive = true,
                revealing = false,
                hasEligibleForeignMessage = true,
            )
        )
        assertNull(
            coach.activeAnchoredStep(
                deepImmersionTooltipVisible = false,
                composing = false,
                voiceActive = false,
                revealing = true,
                hasEligibleForeignMessage = true,
            )
        )
        assertNull(
            coach.activeAnchoredStep(
                deepImmersionTooltipVisible = false,
                composing = false,
                voiceActive = false,
                revealing = false,
                hasEligibleForeignMessage = false,
            )
        )
        assertEquals(
            GestureDiscoveryStep.TAP_TO_HEAR,
            coach.activeAnchoredStep(
                deepImmersionTooltipVisible = false,
                composing = false,
                voiceActive = false,
                revealing = false,
                hasEligibleForeignMessage = true,
            ),
        )
    }

    @Test
    fun dismissPersistsAndResetAllWipesEverythingCleanly() {
        val prefs = InMemoryGesturePrefs()
        val coach = GestureDiscoveryCoach(prefs)

        coach.markLearnedTapToHear()
        coach.beginHoldToRevealSession()
        coach.endHoldToRevealSession()
        coach.dismiss()

        val afterDismiss = GestureDiscoveryCoach(prefs)
        assertTrue(afterDismiss.dismissed)
        assertNull(afterDismiss.currentStep)
        assertEquals(1, afterDismiss.holdDisambiguationShownCount)

        afterDismiss.resetAll()
        assertEquals(0, prefs.keyCount())
        val afterReset = GestureDiscoveryCoach(prefs)
        assertFalse(afterReset.dismissed)
        assertFalse(afterReset.learnedTapToHear)
        assertFalse(afterReset.learnedHoldToPeek)
        assertFalse(afterReset.learnedPinchForGrammar)
        assertEquals(0, afterReset.holdDisambiguationShownCount)
        assertEquals(GestureDiscoveryStep.TAP_TO_HEAR, afterReset.currentStep)
        assertTrue(afterReset.canShowHoldDisambiguation)
    }

    @Test
    fun caretOffsetIsSymmetricAcrossLtrAndRtlAndClampsSafely() {
        val width = 320f
        val inset = 42f
        val minEdge = 32f

        val ltrIncoming =
            computeTooltipCaretOffsetPx(width, inset, isRtl = false, outgoing = false, minEdge)
        val rtlIncoming =
            computeTooltipCaretOffsetPx(width, inset, isRtl = true, outgoing = false, minEdge)
        assertEquals(42f, ltrIncoming, 0.001f)
        assertEquals(width - 42f, rtlIncoming, 0.001f)
        assertEquals(width, ltrIncoming + rtlIncoming, 0.001f)

        val ltrOutgoing =
            computeTooltipCaretOffsetPx(width, inset, isRtl = false, outgoing = true, minEdge)
        val rtlOutgoing =
            computeTooltipCaretOffsetPx(width, inset, isRtl = true, outgoing = true, minEdge)
        assertEquals(width - 42f, ltrOutgoing, 0.001f)
        assertEquals(42f, rtlOutgoing, 0.001f)
        assertEquals(ltrIncoming, rtlOutgoing, 0.001f)

        // Clamps safely on narrow widths.
        assertEquals(
            32f,
            computeTooltipCaretOffsetPx(80f, 10f, isRtl = false, outgoing = false, minEdge),
            0.001f,
        )
        assertEquals(
            48f,
            computeTooltipCaretOffsetPx(80f, 10f, isRtl = true, outgoing = false, minEdge),
            0.001f,
        )
    }

    @Test
    fun eligibilityRequiresForeignLanguageAndSkipsOutgoingSelfMediaAndRequests() {
        val outgoing = message(outgoing = true)
        val incomingText = message(outgoing = false, text = "Bonjour")
        val incomingMediaOnly = message(outgoing = false, hasMediaOnlyPlaceholder = true)
        assertTrue(incomingMediaOnly.hasMediaOnlyPlaceholder)

        assertEquals(
            incomingText.id,
            findLatestDirectGestureTooltipMessageId(
                messages = listOf(outgoing, incomingText, incomingMediaOnly),
                sourceLanguage = "en",
                targetLanguage = "fr",
                isMessageRequest = false,
                blocked = false,
            ),
        )
        // Same-language chat (e.g., Me self-journal or en<->en) must NOT show foreign-gesture
        // tooltip.
        assertNull(
            findLatestDirectGestureTooltipMessageId(
                messages = listOf(incomingText),
                sourceLanguage = "en",
                targetLanguage = "EN",
                isMessageRequest = false,
                blocked = false,
            )
        )
        assertNull(
            findLatestDirectGestureTooltipMessageId(
                messages = listOf(incomingText),
                sourceLanguage = "en",
                targetLanguage = "fr",
                isMessageRequest = false,
                blocked = false,
                isSelfJournal = true,
            )
        )
        assertNull(
            findLatestDirectGestureTooltipMessageId(
                messages = listOf(incomingText),
                sourceLanguage = "en",
                targetLanguage = "fr",
                isMessageRequest = true,
                blocked = false,
            )
        )
        assertNull(
            findLatestDirectGestureTooltipMessageId(
                messages = listOf(incomingText),
                sourceLanguage = "en",
                targetLanguage = "fr",
                isMessageRequest = false,
                blocked = true,
            )
        )
    }
}
