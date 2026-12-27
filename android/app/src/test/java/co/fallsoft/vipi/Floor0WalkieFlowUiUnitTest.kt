package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ThreadRightwardFlowController
import co.fallsoft.vipi.chat.ThreadRightwardFlowUiState
import co.fallsoft.vipi.chat.WalkieRowHapticCue
import co.fallsoft.vipi.chat.WalkieSwipeRowController
import co.fallsoft.vipi.chat.WalkieSwipeRowMath
import co.fallsoft.vipi.chat.WalkieSwipeRowUiState
import co.fallsoft.vipi.mediaradio.E2eeTrackMetadata
import co.fallsoft.vipi.mediaradio.LiveRadioPresenceBeacon
import co.fallsoft.vipi.mediaradio.MediaLinkProvider
import co.fallsoft.vipi.mediaradio.MediaPeerTrust
import co.fallsoft.vipi.mediaradio.MusicProviderPreference
import co.fallsoft.vipi.mediaradio.SpotifyNonStreamingPlanner
import co.fallsoft.vipi.mediaradio.SpotifySessionState
import co.fallsoft.vipi.mediaradio.ThreadMessageMediaInput
import co.fallsoft.vipi.walkieflow.ChatRowReleaseKind
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.ExpressCaptureMode
import co.fallsoft.vipi.walkieflow.SwipeDirectionLock
import co.fallsoft.vipi.walkieflow.ThreadFlowPane
import co.fallsoft.vipi.walkieflow.ThreadGestureOutcomeKind
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
import co.fallsoft.vipi.walkieflow.WalkieFlowSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Floor0WalkieFlowUiUnitTest {

    @Test
    fun callMeTapConfirmSettleAndPullPastIntoWalkieControllerFlow() {
        val session = WalkieFlowSessionState()
        val controller = WalkieSwipeRowController(session)
        val uiState =
            WalkieSwipeRowUiState(
                threadId = "peer-maya",
                displayName = "Maya Chen",
                supportsCallMe = true,
            )
        val cfg = uiState.toSwipeConfig(isRtl = false, reduceMotion = false)

        // 1. Partial swipe < 52dp -> CALL_ME_PEEK -> dismissed noop (0dp)
        assertTrue(
            controller.onDragBegan(cfg, startXInRowDp = 64, rowWidthDp = 390, nowMs = 1_000L)
        )
        assertNull(controller.onDragDelta(cfg, rawDxDp = 40, rawDyDp = 0, nowMs = 1_050L))
        assertEquals(ChatRowSwipePhase.CALL_ME_PEEK, controller.gestureState.phase)
        assertEquals(
            ChatRowReleaseKind.DISMISSED_NOOP,
            controller.onDragEnded(cfg, nowMs = 1_100L).kind,
        )
        assertEquals(0, controller.settledLogicalOffsetDp)

        // 2. Swipe 52..115dp -> CALL_ME_ARMED -> settles open at +92dp (NEVER auto-fires or
        // records!)
        assertTrue(
            controller.onDragBegan(cfg, startXInRowDp = 64, rowWidthDp = 390, nowMs = 2_000L)
        )
        assertEquals(
            WalkieRowHapticCue.CALL_ME_ARM,
            controller.onDragDelta(cfg, rawDxDp = 76, rawDyDp = 0, nowMs = 2_050L),
        )
        assertEquals(ChatRowSwipePhase.CALL_ME_ARMED, controller.gestureState.phase)
        assertNull(controller.activeCaptureFor("peer-maya"))
        val settled = controller.onDragEnded(cfg, nowMs = 2_100L)
        assertEquals(ChatRowReleaseKind.SETTLED_CALL_ME_OPEN, settled.kind)
        assertEquals(92, settled.settledLogicalOffsetDp)
        assertEquals(92, controller.settledLogicalOffsetDp)
        assertNull(controller.activeCaptureFor("peer-maya"))

        // 3. Continue pulling right from settled +92dp tray past 116dp -> Walkie PTT starts!
        assertTrue(
            controller.onDragBegan(cfg, startXInRowDp = 120, rowWidthDp = 390, nowMs = 3_000L)
        )
        assertEquals(
            WalkieRowHapticCue.WALKIE_START,
            controller.onDragDelta(cfg, rawDxDp = 32, rawDyDp = 0, nowMs = 3_050L),
        )
        assertEquals(ChatRowSwipePhase.EXPRESS_WALKIE_PTT, controller.gestureState.phase)
        assertEquals(ExpressCaptureMode.WALKIE_PTT, controller.activeCaptureFor("peer-maya")?.mode)

        // 4. Pull back below hysteresis (88dp) -> EXPRESS_CANCEL_ZONE (NEVER drops back to
        // CALL_ME_ARMED!)
        assertEquals(
            WalkieRowHapticCue.CANCEL_ZONE_WARN,
            controller.onDragDelta(cfg, rawDxDp = -10, rawDyDp = 0, nowMs = 3_200L),
        )
        assertEquals(ChatRowSwipePhase.EXPRESS_CANCEL_ZONE, controller.gestureState.phase)
        val cancelled = controller.onDragEnded(cfg, nowMs = 3_400L)
        assertEquals(ChatRowReleaseKind.CANCELLED_IN_CANCEL_ZONE, cancelled.kind)
        assertEquals(0, cancelled.settledLogicalOffsetDp)
        assertNull(controller.activeCaptureFor("peer-maya"))
    }

    @Test
    fun leadingSwipeWalkiePttHysteresisCancelAndEscalationTo15sVideoCircle() {
        val session = WalkieFlowSessionState()
        val controller = WalkieSwipeRowController(session)
        val uiState =
            WalkieSwipeRowUiState(
                threadId = "peer-maya",
                displayName = "Maya Lin",
                captionsEnabled = true,
                captionLanguageTag = "en",
                supportsCallMe = false,
            )
        val config = uiState.toSwipeConfig(isRtl = false, reduceMotion = false)

        assertTrue(
            controller.onDragBegan(config, startXInRowDp = 64, rowWidthDp = 390, nowMs = 1_000L)
        )

        // Below 48dp Walkie detent: peek only, no active recording.
        assertNull(controller.onDragDelta(config, rawDxDp = 28, rawDyDp = 2, nowMs = 1_040L))
        assertEquals(ChatRowSwipePhase.EXPRESS_PEEK, controller.gestureState.phase)
        assertNull(controller.activeCaptureFor("peer-maya"))

        // Cross 48dp Walkie PTT detent: starts active capture + emits WALKIE_START haptic + Horizon
        // ripple.
        val walkieCue = controller.onDragDelta(config, rawDxDp = 52, rawDyDp = 2, nowMs = 1_100L)
        assertEquals(WalkieRowHapticCue.WALKIE_START, walkieCue)
        assertEquals(ChatRowSwipePhase.EXPRESS_WALKIE_PTT, controller.gestureState.phase)
        assertEquals(ExpressCaptureMode.WALKIE_PTT, controller.activeCaptureFor("peer-maya")?.mode)
        assertEquals(1, session.activeHorizonRipples(1_200L).size)
        assertFalse(session.activeHorizonRipples(1_200L).first().leaksContentPreview)

        // Slide back to 34dp (>= 32dp hysteresis): remains in Walkie PTT.
        assertNull(controller.onDragDelta(config, rawDxDp = 34, rawDyDp = 2, nowMs = 1_300L))
        assertEquals(ChatRowSwipePhase.EXPRESS_WALKIE_PTT, controller.gestureState.phase)

        // Drop to 31dp (< 32dp hysteresis): enters cancel zone + emits CANCEL_ZONE_WARN.
        val cancelCue = controller.onDragDelta(config, rawDxDp = 31, rawDyDp = 2, nowMs = 1_400L)
        assertEquals(WalkieRowHapticCue.CANCEL_ZONE_WARN, cancelCue)
        assertEquals(ChatRowSwipePhase.EXPRESS_CANCEL_ZONE, controller.gestureState.phase)
        assertTrue(controller.gestureState.isInCancelZone)

        // Release inside cancel zone cancels capture cleanly with zero ledger commits.
        val cancelled = controller.onDragEnded(config, nowMs = 2_000L)
        assertEquals(ChatRowReleaseKind.CANCELLED_IN_CANCEL_ZONE, cancelled.kind)
        assertEquals(0, cancelled.settledLogicalOffsetDp)
        assertNull(session.activeCapture)
        assertTrue(session.committedCaptures().isEmpty())
        assertTrue(session.activeHorizonRipples(2_000L).isEmpty())

        // Second gesture: Walkie -> deep pull (>= 132dp) Video Circle escalation + live transcript
        // + commit.
        assertTrue(
            controller.onDragBegan(config, startXInRowDp = 70, rowWidthDp = 390, nowMs = 3_000L)
        )
        controller.onDragDelta(config, rawDxDp = 56, rawDyDp = 0, nowMs = 3_050L)
        assertTrue(session.updateLiveTranscript("peer-maya", "  See   you at the cafe! \n "))

        val videoCue = controller.onDragDelta(config, rawDxDp = 136, rawDyDp = 4, nowMs = 3_200L)
        assertEquals(WalkieRowHapticCue.VIDEO_CIRCLE_LOCK, videoCue)
        assertEquals(ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE, controller.gestureState.phase)
        assertEquals(
            ExpressCaptureMode.VIDEO_CIRCLE,
            controller.activeCaptureFor("peer-maya")?.mode,
        )

        // Hysteresis hold at 88dp stays Video Circle; 87dp enters cancel zone; 132dp re-locks Video
        // Circle.
        controller.onDragDelta(config, rawDxDp = 88, rawDyDp = 4, nowMs = 3_500L)
        assertEquals(ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE, controller.gestureState.phase)
        assertEquals(
            WalkieRowHapticCue.CANCEL_ZONE_WARN,
            controller.onDragDelta(config, rawDxDp = 87, rawDyDp = 4, nowMs = 3_600L),
        )
        assertEquals(ChatRowSwipePhase.EXPRESS_CANCEL_ZONE, controller.gestureState.phase)
        assertEquals(
            WalkieRowHapticCue.VIDEO_CIRCLE_LOCK,
            controller.onDragDelta(config, rawDxDp = 132, rawDyDp = 4, nowMs = 3_700L),
        )

        val committed = controller.onDragEnded(config, nowMs = 6_450L)
        assertEquals(ChatRowReleaseKind.COMMITTED_VIDEO_CIRCLE, committed.kind)
        val payload = committed.committedCapture
        assertNotNull(payload)
        assertEquals("peer-maya", payload!!.recipientThreadId)
        assertEquals(ExpressCaptureMode.VIDEO_CIRCLE, payload.mode)
        assertEquals(3_400L, payload.durationMs)
        assertEquals(15_000L, payload.maxAllowedDurationMs)
        assertEquals("1:1", payload.videoCropSpec?.aspectRatio)
        assertEquals("circle", payload.videoCropSpec?.cropMask)
        assertEquals(360, payload.videoCropSpec?.frameDimensionPx)
        assertEquals("See you at the cafe!", payload.captions.transcriptPreview)
    }

    @Test
    fun hardCapAutoCommitEnforces15sVideoCircleAnd30sWalkiePttCeilings() {
        val controller = WalkieSwipeRowController()
        val uiState =
            WalkieSwipeRowUiState(
                threadId = "peer-kenji",
                displayName = "Kenji Sato",
                supportsCallMe = false,
            )
        val config = uiState.toSwipeConfig(isRtl = false, reduceMotion = false)

        // Video Circle auto-commits strictly at 15,000 ms even while held.
        controller.onDragBegan(config, startXInRowDp = 80, rowWidthDp = 390, nowMs = 10_000L)
        controller.onDragDelta(config, rawDxDp = 140, rawDyDp = 0, nowMs = 10_100L)
        assertNull(controller.onTimerTick(config, nowMs = 25_099L))
        assertEquals(1, controller.activeCountdownFor("peer-kenji")?.remainingSecondsCeil)

        val autoVideo = controller.onTimerTick(config, nowMs = 25_100L)
        assertNotNull(autoVideo)
        assertEquals(ChatRowReleaseKind.COMMITTED_VIDEO_CIRCLE, autoVideo!!.kind)
        assertEquals(15_000L, autoVideo.committedCapture?.durationMs)
        assertFalse(controller.isDragging)
        assertEquals(0, controller.currentLogicalOffsetDp())

        // Walkie PTT auto-commits strictly at 30,000 ms with iOS App Group <30s sound
        // compatibility.
        controller.onDragBegan(config, startXInRowDp = 80, rowWidthDp = 390, nowMs = 30_000L)
        controller.onDragDelta(config, rawDxDp = 60, rawDyDp = 0, nowMs = 30_050L)
        assertNull(controller.onTimerTick(config, nowMs = 60_049L))
        val autoWalkie = controller.onTimerTick(config, nowMs = 60_050L)
        assertNotNull(autoWalkie)
        assertEquals(ChatRowReleaseKind.COMMITTED_WALKIE_PTT, autoWalkie!!.kind)
        assertEquals(30_000L, autoWalkie.committedCapture?.durationMs)
        assertTrue(autoWalkie.committedCapture!!.appGroupSoundCompatible)
    }

    @Test
    fun systemBackEdgeGuardAndRtlMirroringProtect20DpLeadingInsetInLtrAndRtl() {
        val controller = WalkieSwipeRowController()
        val uiState =
            WalkieSwipeRowUiState(
                threadId = "peer-noor",
                displayName = "Noor",
                supportsCallMe = false,
            )
        val ltrConfig = uiState.toSwipeConfig(isRtl = false, reduceMotion = false)
        val rtlConfig = uiState.toSwipeConfig(isRtl = true, reduceMotion = false)

        // LTR: startX = 19 (< 20dp) rejected for system back; startX = 20 accepted!
        controller.onDragBegan(ltrConfig, startXInRowDp = 19, rowWidthDp = 375, nowMs = 100L)
        controller.onDragDelta(ltrConfig, rawDxDp = 65, rawDyDp = 0, nowMs = 140L)
        assertEquals(SwipeDirectionLock.SYSTEM_EDGE_REJECTED, controller.gestureState.directionLock)
        assertNull(controller.activeCaptureFor("peer-noor"))
        controller.onDragCancelled("peer-noor")

        controller.onDragBegan(ltrConfig, startXInRowDp = 20, rowWidthDp = 375, nowMs = 200L)
        controller.onDragDelta(ltrConfig, rawDxDp = 65, rawDyDp = 0, nowMs = 240L)
        assertEquals(SwipeDirectionLock.EXPRESS, controller.gestureState.directionLock)
        controller.onDragCancelled("peer-noor")

        // RTL: rowWidth = 375 -> startX = 356 (375 - 356 = 19 < 20dp) rejected; startX = 355
        // accepted!
        controller.onDragBegan(rtlConfig, startXInRowDp = 356, rowWidthDp = 375, nowMs = 300L)
        controller.onDragDelta(rtlConfig, rawDxDp = -65, rawDyDp = 0, nowMs = 340L)
        assertEquals(SwipeDirectionLock.SYSTEM_EDGE_REJECTED, controller.gestureState.directionLock)
        controller.onDragCancelled("peer-noor")

        // RTL leading swipe is negative rawDxDp (-65dp -> +65dp logical Express, -65dp visual).
        controller.onDragBegan(rtlConfig, startXInRowDp = 355, rowWidthDp = 375, nowMs = 400L)
        controller.onDragDelta(rtlConfig, rawDxDp = -65, rawDyDp = 0, nowMs = 450L)
        assertEquals(ChatRowSwipePhase.EXPRESS_WALKIE_PTT, controller.gestureState.phase)
        assertEquals(65, controller.currentLogicalOffsetDp())
        assertEquals(-65, controller.currentVisualTranslationDp(isRtl = true))
        val rtlWalkie = controller.onDragEnded(rtlConfig, nowMs = 1_100L)
        assertEquals(ChatRowReleaseKind.COMMITTED_WALKIE_PTT, rtlWalkie.kind)

        // RTL trailing swipe is positive rawDxDp (+90dp -> -90dp logical Triage, settles open at
        // +148dp visual).
        controller.onDragBegan(rtlConfig, startXInRowDp = 200, rowWidthDp = 375, nowMs = 1_500L)
        val triageCue = controller.onDragDelta(rtlConfig, rawDxDp = 90, rawDyDp = 0, nowMs = 1_560L)
        assertEquals(WalkieRowHapticCue.TRIAGE_ARM, triageCue)
        val triageSettled = controller.onDragEnded(rtlConfig, nowMs = 1_600L)
        assertEquals(ChatRowReleaseKind.SETTLED_TRIAGE_OPEN, triageSettled.kind)
        assertEquals(-WalkieFlowPolicy.TRIAGE_TRAY_WIDTH_DP, controller.settledLogicalOffsetDp)
        assertEquals(
            WalkieFlowPolicy.TRIAGE_TRAY_WIDTH_DP,
            controller.currentVisualTranslationDp(isRtl = true),
        )
        assertEquals(
            listOf(
                TriageActionKind.PIN,
                TriageActionKind.UNREAD,
                TriageActionKind.MUTE,
                TriageActionKind.ARCHIVE,
            ),
            triageSettled.revealedTriageActions,
        )
    }

    @Test
    fun rapidFireWalkieAcrossThreePinnedRowsNeverCrossRoutesAndGuestBlocksExpress() {
        val sharedSession = WalkieFlowSessionState()
        val rowA = WalkieSwipeRowController(sharedSession)
        val rowB = WalkieSwipeRowController(sharedSession)
        val rowGuest = WalkieSwipeRowController(sharedSession)

        val cfgA =
            WalkieSwipeRowUiState("maya", "Maya", supportsCallMe = false)
                .toSwipeConfig(false, false)
        val cfgB =
            WalkieSwipeRowUiState("sofia", "Sofia", supportsCallMe = false)
                .toSwipeConfig(false, false)
        val cfgGuest =
            WalkieSwipeRowUiState("guest-1", "Guest", isTrusted = false, isGuest = true)
                .toSwipeConfig(false, true)

        // Start Walkie on Maya, then immediately start Walkie on Sofia 900ms later without
        // releasing Maya.
        rowA.onDragBegan(cfgA, startXInRowDp = 80, rowWidthDp = 390, nowMs = 1_000L)
        rowA.onDragDelta(cfgA, rawDxDp = 64, rawDyDp = 0, nowMs = 1_050L)
        assertEquals("maya", sharedSession.activeCapture?.boundThreadId)

        rowB.onDragBegan(cfgB, startXInRowDp = 80, rowWidthDp = 390, nowMs = 1_950L)
        rowB.onDragDelta(cfgB, rawDxDp = 64, rawDyDp = 0, nowMs = 2_000L)
        assertEquals("sofia", sharedSession.activeCapture?.boundThreadId)
        assertEquals(1, sharedSession.committedCaptures().size)
        assertEquals("maya", sharedSession.committedCaptures().first().recipientThreadId)
        assertEquals(950L, sharedSession.committedCaptures().first().durationMs)

        val commitSofia = rowB.onDragEnded(cfgB, nowMs = 2_700L)
        assertEquals(ChatRowReleaseKind.COMMITTED_WALKIE_PTT, commitSofia.kind)
        assertEquals("sofia", commitSofia.committedCapture?.recipientThreadId)
        assertEquals(2, sharedSession.committedCaptures().size)

        // Guest row rejects Express and suppresses haptics under Reduce Motion while allowing 76dp
        // guest triage.
        rowGuest.onDragBegan(cfgGuest, startXInRowDp = 80, rowWidthDp = 390, nowMs = 3_000L)
        assertNull(rowGuest.onDragDelta(cfgGuest, rawDxDp = 90, rawDyDp = 0, nowMs = 3_050L))
        assertEquals(ChatRowSwipePhase.REJECTED_UNTRUSTED, rowGuest.gestureState.phase)
        rowGuest.onDragEnded(cfgGuest, nowMs = 3_500L)

        rowGuest.onDragBegan(cfgGuest, startXInRowDp = 120, rowWidthDp = 390, nowMs = 4_000L)
        assertNull(rowGuest.onDragDelta(cfgGuest, rawDxDp = -50, rawDyDp = 0, nowMs = 4_050L))
        val guestTriage = rowGuest.onDragEnded(cfgGuest, nowMs = 4_100L)
        assertEquals(ChatRowReleaseKind.SETTLED_TRIAGE_OPEN, guestTriage.kind)
        assertEquals(
            -WalkieFlowPolicy.TRIAGE_GUEST_TRAY_WIDTH_DP,
            guestTriage.settledLogicalOffsetDp,
        )
        assertEquals(
            listOf(TriageActionKind.UNREAD, TriageActionKind.MUTE),
            guestTriage.revealedTriageActions,
        )

        // Waveform math freezes temporal oscillation under Reduce Motion while scaling with
        // audioLevel.
        val quietReduced =
            WalkieSwipeRowMath.computeWaveformBars(100L, audioLevel = 0.1f, reduceMotion = true)
        val quietReducedLater =
            WalkieSwipeRowMath.computeWaveformBars(950L, audioLevel = 0.1f, reduceMotion = true)
        val loudReduced =
            WalkieSwipeRowMath.computeWaveformBars(100L, audioLevel = 0.9f, reduceMotion = true)
        assertEquals(quietReduced, quietReducedLater)
        assertTrue(loudReduced.average() > quietReduced.average())
    }

    @Test
    fun threadRightwardFlowEnforcesOsBackEdgeGuardBubbleDetentAndMediaRadioHandoffs() {
        val session = WalkieFlowSessionState()
        val flow = ThreadRightwardFlowController(threadId = "thread-paris", sessionState = session)

        // 1. OS Leading-Edge Pop-Back allowed ONLY on CHAT (<= 8% LTR, >= 92% RTL).
        assertTrue(flow.shouldAllowSystemBackPop(isRtl = false, touchStartXFraction = 0.05))
        assertFalse(flow.shouldAllowSystemBackPop(isRtl = false, touchStartXFraction = 0.12))
        assertTrue(flow.shouldAllowSystemBackPop(isRtl = true, touchStartXFraction = 0.95))
        val popRes =
            flow.evaluateAndCommitHorizontalSwipe(
                isRtl = false,
                touchStartXFraction = 0.04,
                rawDxDp = 85,
                rawDyDp = 2,
                velocityXDpPerSec = 400,
                reduceMotion = false,
            )
        assertEquals(ThreadGestureOutcomeKind.SYSTEM_BACK_POP_TO_CHAT_LIST, popRes.outcome)
        assertTrue(popRes.allowsSystemBackPop)
        assertEquals(ThreadFlowPane.CHAT, flow.activePane)

        // 2. Bubble swipe-to-reply detent on CHAT: arms at 56dp, holds at 52dp, disarms at 51dp,
        // max 76dp.
        flow.onBubbleDragStep(
            "msg-1",
            rawDxDp = 40,
            rawDyDp = 2,
            isRtl = false,
            reduceMotion = false,
        )
        assertFalse(flow.isBubbleReplyArmed)
        val armStep =
            flow.onBubbleDragStep(
                "msg-1",
                rawDxDp = 58,
                rawDyDp = 2,
                isRtl = false,
                reduceMotion = false,
            )
        assertTrue(flow.isBubbleReplyArmed)
        assertTrue(armStep.emitsHapticTick)
        flow.onBubbleDragStep(
            "msg-1",
            rawDxDp = 53,
            rawDyDp = 2,
            isRtl = false,
            reduceMotion = false,
        )
        assertTrue(flow.isBubbleReplyArmed)
        flow.onBubbleDragStep(
            "msg-1",
            rawDxDp = 51,
            rawDyDp = 2,
            isRtl = false,
            reduceMotion = false,
        )
        assertFalse(flow.isBubbleReplyArmed)
        flow.onBubbleDragStep(
            "msg-1",
            rawDxDp = 160,
            rawDyDp = 2,
            isRtl = false,
            reduceMotion = false,
        )
        assertEquals(WalkieFlowPolicy.BUBBLE_REPLY_MAX_DP, flow.activeBubbleReplyOffsetDp)
        assertEquals("msg-1", flow.onBubbleDragRelease(nowMs = 1_000L))
        assertEquals("msg-1", flow.composerDraft.replyToMessageId)

        // Bubble forward swipe < 120dp is guarded; >= 120dp escapes to PLANS_AND_PLAY!
        val guarded =
            flow.onBubbleDragStep(
                "msg-2",
                rawDxDp = -95,
                rawDyDp = 4,
                isRtl = false,
                reduceMotion = false,
            )
        assertEquals(ThreadGestureOutcomeKind.BUBBLE_DETENT_GUARDED, guarded.outcome)
        assertEquals(ThreadFlowPane.CHAT, flow.activePane)
        val escaped =
            flow.onBubbleDragStep(
                "msg-2",
                rawDxDp = -125,
                rawDyDp = 4,
                isRtl = false,
                reduceMotion = false,
            )
        assertEquals(ThreadGestureOutcomeKind.STEP_PANE_FORWARD, escaped.outcome)
        assertEquals(ThreadFlowPane.PLANS_AND_PLAY, flow.activePane)

        // 3. On PLANS_AND_PLAY (+1), leading-edge swipe does NOT pop to Chat List — steps back or
        // forward!
        assertFalse(flow.shouldAllowSystemBackPop(isRtl = false, touchStartXFraction = 0.03))
        val toMedia =
            flow.evaluateAndCommitHorizontalSwipe(
                isRtl = false,
                touchStartXFraction = 0.50,
                rawDxDp = -30,
                rawDyDp = 2,
                velocityXDpPerSec = -620,
                reduceMotion = false,
            )
        assertEquals(ThreadGestureOutcomeKind.STEP_PANE_FORWARD, toMedia.outcome)
        assertEquals(ThreadFlowPane.MEDIA_RADIO_CAPSULES, flow.activePane)

        val edgeBackFromMedia =
            flow.evaluateAndCommitHorizontalSwipe(
                isRtl = false,
                touchStartXFraction = 0.02,
                rawDxDp = 84,
                rawDyDp = 0,
                velocityXDpPerSec = 500,
                reduceMotion = true,
            )
        assertEquals(ThreadGestureOutcomeKind.STEP_PANE_BACKWARD, edgeBackFromMedia.outcome)
        assertFalse(edgeBackFromMedia.allowsSystemBackPop)
        assertEquals(120, edgeBackFromMedia.transitionDurationMs)
        assertEquals(ThreadFlowPane.PLANS_AND_PLAY, flow.activePane)
        assertTrue(flow.stepBackOnePaneOrCloseSheet(reduceMotion = true))
        assertEquals(ThreadFlowPane.CHAT, flow.activePane)

        // 4. 3-row '+' sheet sparkle cap & target pane routing.
        val plus =
            flow.plusSheetCatalog(
                isTrustedThread = true,
                newlyUnlockedSparkleTileIds = setOf("photo_video", "trip_planner", "time_capsule"),
            )
        assertTrue(plus.isAllowed)
        assertEquals(3, plus.rows.size)
        assertEquals(12, plus.totalTileCount)
        assertEquals(2, plus.activeSparkleCount)
        val capsuleTile = plus.rows[2].tiles.first { it.id == "time_capsule" }
        flow.selectPlusTile(capsuleTile, reduceMotion = false)
        assertEquals(ThreadFlowPane.MEDIA_RADIO_CAPSULES, flow.activePane)

        // 5. Live MediaRadio Queue derivation, Live Radio Tune-In, Spotify Non-Streaming SDA &
        // YouTube TLGG plan.
        val track1Id = "4uLU6hMCjMI75M1A2tKUQC"
        val track2Id = "0VjIjW4GlUZAMYd2vXMi3b"
        val uiState =
            ThreadRightwardFlowUiState(
                threadId = "thread-paris",
                selfUserId = "self-user",
                threadTitle = "Paris Crew",
                musicProvider = MusicProviderPreference.SPOTIFY,
                spotifySessionState = SpotifySessionState.ACTIVE,
                existingVipiRadioPlaylistId = "37i9dQZF1DXcBWIGoYBM5M",
                nowMs = 50_000L,
                messagesForMediaQueue =
                    listOf(
                        ThreadMessageMediaInput(
                            messageId = "m1",
                            createdAtMs = 10_000L,
                            senderUserId = "maya",
                            bodyText =
                                "Listen https://open.spotify.com/track/$track1Id?si=tracking and https://youtu.be/dQw4w9WgXcQ",
                            metadataByTrackIndex =
                                mapOf(
                                    0 to
                                        E2eeTrackMetadata(
                                            isrc = "USRC17607839",
                                            title = "Daylight",
                                            artist = "Maya",
                                        )
                                ),
                        ),
                        ThreadMessageMediaInput(
                            messageId = "m2",
                            createdAtMs = 20_000L,
                            senderUserId = "kenji",
                            bodyText = "Next up spotify:track:$track2Id",
                        ),
                    ),
                radioBeacons =
                    listOf(
                        LiveRadioPresenceBeacon(
                            threadId = "thread-paris",
                            userId = "maya",
                            displayName = "Maya",
                            isListening = true,
                            inThreadRadio = true,
                            queueItemId = "m2:0",
                            provider = MediaLinkProvider.SPOTIFY,
                            providerTrackId = track2Id,
                            trackTitle = "Midnight Drive",
                            emittedAtMs = 45_000L,
                        ),
                        LiveRadioPresenceBeacon(
                            threadId = "thread-paris",
                            userId = "blocked-peer",
                            displayName = "Mallory",
                            isListening = true,
                            inThreadRadio = true,
                            queueItemId = "m1:0",
                            emittedAtMs = 48_000L,
                        ),
                    ),
                peerTrustByUserId =
                    mapOf(
                        "maya" to MediaPeerTrust(isTrusted = true, isBlocked = false),
                        "blocked-peer" to MediaPeerTrust(isTrusted = true, isBlocked = true),
                    ),
            )

        val queues = flow.deriveMediaQueues(uiState)
        assertEquals(2, queues.musicQueue.size)
        assertEquals(1, queues.youtubeQueue.size)
        val presence = flow.deriveLiveRadioPresence(uiState, queues)
        assertEquals(1, presence.activeCount)
        assertEquals("Maya", presence.leadListenerName)

        val tuneIn = flow.tuneInLiveRadio(uiState, queues, presence)
        assertNotNull(tuneIn)
        assertEquals("m2:0", tuneIn!!.targetItemId)
        assertEquals(0L, tuneIn.cursor.positionMs)
        assertEquals(tuneIn.cursor, flow.musicCursor)

        val musicPlay = flow.playMusicFromHere(uiState, queues, "m1:0")
        assertNotNull(musicPlay)
        val (musicRes, spotifyPlan, _) = musicPlay!!
        assertEquals(musicRes.cursor, flow.musicCursor)
        assertNotNull(spotifyPlan)
        assertFalse(spotifyPlan!!.usesRemotePlaybackWakeEndpoint)
        assertTrue(
            spotifyPlan.apiSteps.all {
                SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint(it.method, it.path)
            }
        )

        val ytPlay = flow.playYouTubeFromHere(uiState, queues, "m1:1")
        assertNotNull(ytPlay)
        assertFalse(ytPlay!!.second!!.cacheable)
        assertFalse(ytPlay.second!!.followRedirectsAutomatically)
        assertEquals(listOf("dQw4w9WgXcQ"), ytPlay.second!!.videoIds)

        // Atomic local wipe on AccountDeletion leaves zero residual state.
        session.wipeForAccountDeletion()
        assertTrue(session.isCompletelyClean)
    }

    @Test
    fun morphingCircleGeometryPulsesAvatarOnWalkieAndExpandsTo172DpWithZeroVerticalReflow() {
        val idle =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.IDLE,
                logicalOffsetDp = 0,
                activeMode = null,
                audioLevel = 0.8f,
                elapsedMs = 500L,
                reduceMotion = false,
                displayName = "Maya Lin",
            )
        assertFalse(idle.showWalkieAvatarPulse)
        assertFalse(idle.showMorphingVideoCircle)
        assertEquals(0f, idle.morphFraction, 0.001f)
        assertEquals(52f, idle.circleDiameterDp, 0.001f)
        assertEquals(0, idle.verticalLayoutHeightDeltaDp)
        assertEquals("Maya", idle.recipientFirstName)
        assertEquals("ML", idle.recipientInitials)

        val walkieLoud =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
                logicalOffsetDp = 64,
                activeMode = ExpressCaptureMode.WALKIE_PTT,
                audioLevel = 0.88f,
                elapsedMs = 200L,
                reduceMotion = false,
                displayName = "Maya Lin",
            )
        val walkieQuiet =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
                logicalOffsetDp = 64,
                activeMode = ExpressCaptureMode.WALKIE_PTT,
                audioLevel = 0.12f,
                elapsedMs = 200L,
                reduceMotion = false,
                displayName = "Maya Lin",
            )
        assertTrue(walkieLoud.showWalkieAvatarPulse)
        assertFalse(walkieLoud.showMorphingVideoCircle)
        assertTrue(walkieLoud.avatarPulseScale > walkieQuiet.avatarPulseScale)
        assertTrue(walkieLoud.avatarPulseAlpha > walkieQuiet.avatarPulseAlpha)
        assertEquals(0, walkieLoud.verticalLayoutHeightDeltaDp)

        val walkieReducedA =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
                logicalOffsetDp = 64,
                activeMode = ExpressCaptureMode.WALKIE_PTT,
                audioLevel = 0.8f,
                elapsedMs = 100L,
                reduceMotion = true,
                displayName = "Maya Lin",
            )
        val walkieReducedB =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
                logicalOffsetDp = 64,
                activeMode = ExpressCaptureMode.WALKIE_PTT,
                audioLevel = 0.8f,
                elapsedMs = 850L,
                reduceMotion = true,
                displayName = "Maya Lin",
            )
        assertEquals(walkieReducedA.avatarPulseScale, walkieReducedB.avatarPulseScale, 0.0001f)

        val preBloom =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
                logicalOffsetDp = 112,
                activeMode = ExpressCaptureMode.WALKIE_PTT,
                audioLevel = 0.7f,
                elapsedMs = 1_200L,
                reduceMotion = false,
                displayName = "Maya Lin",
            )
        assertTrue(preBloom.showMorphingVideoCircle)
        assertTrue(preBloom.morphFraction in 0.10f..0.38f)
        assertTrue(preBloom.circleDiameterDp in 60f..110f)
        assertEquals(0, preBloom.verticalLayoutHeightDeltaDp)

        val fullVideo =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                logicalOffsetDp = 150,
                activeMode = ExpressCaptureMode.VIDEO_CIRCLE,
                audioLevel = 0.7f,
                elapsedMs = 4_000L,
                reduceMotion = false,
                displayName = "Maya Lin",
            )
        assertTrue(fullVideo.showMorphingVideoCircle)
        assertFalse(fullVideo.showWalkieAvatarPulse)
        assertEquals(1.0f, fullVideo.morphFraction, 0.001f)
        assertEquals(172f, fullVideo.circleDiameterDp, 0.001f)
        assertEquals(0, fullVideo.verticalLayoutHeightDeltaDp)

        val cancelShrink =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_CANCEL_ZONE,
                logicalOffsetDp = 60,
                activeMode = ExpressCaptureMode.VIDEO_CIRCLE,
                audioLevel = 0.5f,
                elapsedMs = 4_500L,
                reduceMotion = false,
                displayName = "Maya Lin",
            )
        assertTrue(cancelShrink.morphFraction in 0.10f..0.34f)
        assertTrue(cancelShrink.circleDiameterDp < 100f)
        assertEquals(0, cancelShrink.verticalLayoutHeightDeltaDp)
    }

    @Test
    fun horizonPainterResolvesShardedScenesLazilyAndFallsBackCleanlyOnMissingShard() {
        val store = co.fallsoft.vipi.horizon.HorizonPlaceSceneStore.DEFAULT
        store.clearCache()
        assertTrue(store.cachedShardIds().isEmpty())

        for (shard02Id in
            listOf(
                "us/nyc/brooklyn/dumbo",
                "us/nyc/manhattan/soho",
                "us/nyc/manhattan/west_village",
                "us/nyc/queens/astoria",
                "us/portland",
                "us/or/portland",
            )) {
            val scene =
                co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter.resolvePlaceScene(
                    shard02Id,
                    store,
                )
            org.junit.Assert.assertNotNull("Expected shard-02 scene for $shard02Id", scene)
            assertTrue(scene!!.totalPrimitives() > 50)
        }
        assertTrue("shard-02" in store.cachedShardIds())
        assertTrue(store.cachedShardIds().size <= 3)

        val brokenStore =
            co.fallsoft.vipi.horizon.HorizonPlaceSceneStore(
                manifest = store.manifest,
                resourceLoader = { null },
            )
        org.junit.Assert.assertNull(
            co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter.resolvePlaceScene(
                "us/nyc/brooklyn/dumbo",
                brokenStore,
            )
        )
        org.junit.Assert.assertNotNull(
            co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(
                "us/nyc/brooklyn/dumbo"
            )
        )
    }
}
