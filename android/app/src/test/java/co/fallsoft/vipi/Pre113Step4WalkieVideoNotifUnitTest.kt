package co.fallsoft.vipi

import co.fallsoft.vipi.chat.WalkieAudioMath
import co.fallsoft.vipi.chat.WalkieAutoplayDeduplicator
import co.fallsoft.vipi.chat.WalkieAutoplayPolicy
import co.fallsoft.vipi.chat.WalkieSwipeRowMath
import co.fallsoft.vipi.chat.formatAttachmentNotificationPreview
import co.fallsoft.vipi.groups.GroupWalkieInlineController
import co.fallsoft.vipi.groups.GroupWalkieInlinePolicy
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.VideoCirclePlaybackMath
import co.fallsoft.vipi.notifications.ConsolidatedNotificationTracker
import co.fallsoft.vipi.notifications.ConsolidatedVoiceNotificationPolicy
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.ExpressCaptureMode
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying Step 4 of the Pre-1.1.3 UI/UX Craft Overhaul (Android):
 * 1. Inline group pull-up Walkie directly inside the chat container (zero `ModalBottomSheet`).
 * 2. Inline circular video circle playback (`212.dp`, `CircleShape`, animated progress arc, fading
 *    center play overlay, bottom-rim duration pill — zero `"Video"` modal dialog).
 * 3. Dead-center swipe-to-record video circle preview geometry (never shifted by drag/insets).
 * 4. Single consolidated voice/walkie notification (no second caption alert, `setOnlyAlertOnce` on
 *    same-message updates) + incoming walkie autoplay vs regular voice-note tap-to-play.
 */
class Pre113Step4WalkieVideoNotifUnitTest {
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

    private fun fakeAttachment(
        kind: AttachmentKind,
        transcriptPreview: String? = null,
        transcriptLang: String? = null,
        durationMillis: Long? = 5_000L,
    ): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = kind,
            key = ByteArray(32) { 1 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 1024L,
                    ciphertextBytes = 1052L,
                    ciphertextSHA256 = "a".repeat(64),
                ),
            thumbnail = null,
            filename =
                when (kind) {
                    AttachmentKind.VOICE -> "voice.m4a"
                    AttachmentKind.VIDEO -> "circle.mp4"
                    AttachmentKind.PHOTO -> "photo.jpg"
                    AttachmentKind.FILE -> "doc.pdf"
                },
            contentType =
                when (kind) {
                    AttachmentKind.VOICE -> "audio/mp4"
                    AttachmentKind.VIDEO -> "video/mp4"
                    AttachmentKind.PHOTO -> "image/jpeg"
                    AttachmentKind.FILE -> "application/pdf"
                },
            durationMillis = durationMillis,
            transcriptPreview = transcriptPreview,
            transcriptLang = transcriptLang,
        )

    @Test
    fun inlineGroupWalkiePolicyAndZeroModalBottomSheet() {
        assertTrue(GroupWalkieInlinePolicy.shouldExpandOnDrag(-40f))
        assertFalse(GroupWalkieInlinePolicy.shouldExpandOnDrag(-10f))
        assertTrue(GroupWalkieInlinePolicy.shouldCollapseOnDrag(55f))
        assertFalse(GroupWalkieInlinePolicy.shouldCollapseOnDrag(20f))

        assertTrue(
            GroupWalkieInlinePolicy.shouldAutoCollapseAfterScroll(
                hasBeenVisible = true,
                isRecording = false,
                itemVisible = false,
                canScrollForward = true,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldAutoCollapseAfterScroll(
                hasBeenVisible = true,
                isRecording = true,
                itemVisible = false,
                canScrollForward = true,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldAutoCollapseAfterScroll(
                hasBeenVisible = false,
                isRecording = false,
                itemVisible = false,
                canScrollForward = true,
            )
        )

        assertEquals(
            "Tap or hold anywhere",
            GroupWalkieInlinePolicy.resolveSpeakerIndicator(
                isRecording = false,
                isEncrypting = false,
            ),
        )
        assertEquals(
            "Live · 0:04",
            GroupWalkieInlinePolicy.resolveSpeakerIndicator(
                isRecording = true,
                isEncrypting = false,
                elapsedMs = 4_300L,
            ),
        )
        assertEquals(
            "Live · 1:05",
            GroupWalkieInlinePolicy.resolveSpeakerIndicator(
                isRecording = true,
                isEncrypting = false,
                elapsedMs = 65_900L,
            ),
        )
        assertEquals(
            "Maya is talking",
            GroupWalkieInlinePolicy.resolveSpeakerIndicator(
                isRecording = false,
                isEncrypting = false,
                activeSpeakerName = "Maya",
            ),
        )
        assertEquals(
            "Sending…",
            GroupWalkieInlinePolicy.resolveSpeakerIndicator(
                isRecording = false,
                isEncrypting = true,
            ),
        )

        val walkieSource =
            sourceFile("src/main/java/co/fallsoft/vipi/groups/GroupWalkiePullUpSheet.kt")
                .readText() +
                "\n" +
                sourceFile("src/main/java/co/fallsoft/vipi/groups/GroupWalkieStudioViews.kt")
                    .readText()
        assertFalse(
            "Group Walkie must not use ModalBottomSheet",
            walkieSource.contains("ModalBottomSheet"),
        )
        assertFalse(
            "Recessed under-chat Walkie layer must have zero RoundedCornerShape edges",
            walkieSource.contains("RoundedCornerShape"),
        )
        assertFalse(
            "Recessed under-chat Walkie layer must have zero floating card BorderStroke",
            walkieSource.contains("BorderStroke") || walkieSource.contains(".border("),
        )
        assertFalse(
            "Group Walkie must not use a dark opaque modal drawer panel",
            walkieSource.contains("0xFF1F182B") ||
                walkieSource.contains("RoundedCornerShape(topStart"),
        )
        assertFalse(
            "Group Walkie must not render a drawer collapse chevron or handle",
            walkieSource.contains("KeyboardArrowDown") ||
                walkieSource.contains("group-walkie-collapse-handle"),
        )
        assertFalse(
            "Group Walkie must be whole-group only with zero individual member whisper chips",
            walkieSource.contains("WhisperTargetChip") ||
                walkieSource.contains("whisperMembers") ||
                walkieSource.contains("activeWhisperPeer") ||
                walkieSource.contains("\"Everyone\"") ||
                walkieSource.contains("LazyRow") ||
                walkieSource.contains("finishAndSendToDirect"),
        )
        assertFalse(
            "Full-width studio waveform must replace circular GroupWalkieRadioOrb",
            walkieSource.contains("GroupWalkieRadioOrb") ||
                walkieSource.contains("group-walkie-orb"),
        )
        assertTrue(walkieSource.contains("GroupWalkieUnderLayerSlot"))
        assertTrue(walkieSource.contains("GroupWalkieStudioStage"))
        assertTrue(walkieSource.contains("GroupWalkieStudioWaveform"))
        assertTrue(walkieSource.contains("recessedInnerShadow"))
        assertTrue(walkieSource.contains("drawStudioPlayheadNeedle"))
        assertTrue(walkieSource.contains("fontFeatureSettings = \"tnum\""))
        assertTrue(walkieSource.contains("0xFFEAE0D4"))
        assertTrue(walkieSource.contains("0xFF181317"))
        assertTrue(walkieSource.contains("group-walkie-inline-stage"))
        assertTrue(walkieSource.contains("group-walkie-banner"))
        assertTrue(walkieSource.contains("group-walkie-waveform"))
        assertTrue(walkieSource.contains("group-walkie-speaker-indicator"))
        assertTrue(walkieSource.contains("group-walkie-live-dot"))
        assertTrue(walkieSource.contains("group-walkie-timer"))
        assertTrue(walkieSource.contains("finishAndSendToGroup"))

        // Verify recessed reveal height transitions: collapsed 24dp lip -> live peel -> 98dp stage.
        assertEquals(
            GroupWalkieInlinePolicy.COLLAPSED_LIP_HEIGHT_DP,
            GroupWalkieInlinePolicy.resolveRevealHeightDp(
                expanded = false,
                isRecording = false,
                isEncrypting = false,
                isIncomingPlaying = false,
                pullUpTravelDp = 0f,
            ),
            0.001f,
        )
        val peeledDp =
            GroupWalkieInlinePolicy.resolveRevealHeightDp(
                expanded = false,
                isRecording = false,
                isEncrypting = false,
                isIncomingPlaying = false,
                pullUpTravelDp = 40f,
            )
        assertTrue(
            "Pulling up should progressively peel under-layer, got $peeledDp",
            peeledDp > GroupWalkieInlinePolicy.COLLAPSED_LIP_HEIGHT_DP &&
                peeledDp < GroupWalkieInlinePolicy.EXPANDED_HEIGHT_DP,
        )
        assertEquals(
            GroupWalkieInlinePolicy.EXPANDED_HEIGHT_DP,
            GroupWalkieInlinePolicy.resolveRevealHeightDp(
                expanded = true,
                isRecording = false,
                isEncrypting = false,
                isIncomingPlaying = false,
                pullUpTravelDp = 0f,
            ),
            0.001f,
        )
        assertEquals(
            GroupWalkieInlinePolicy.EXPANDED_HEIGHT_DP,
            GroupWalkieInlinePolicy.resolveRevealHeightDp(
                expanded = false,
                isRecording = true,
                isEncrypting = false,
                isIncomingPlaying = false,
                pullUpTravelDp = 0f,
            ),
            0.001f,
        )
        assertEquals(
            GroupWalkieInlinePolicy.EXPANDED_HEIGHT_DP,
            GroupWalkieInlinePolicy.resolveRevealHeightDp(
                expanded = false,
                isRecording = false,
                isEncrypting = false,
                isIncomingPlaying = true,
                pullUpTravelDp = 0f,
            ),
            0.001f,
        )
        assertTrue(
            "Expanded recessed bay height must sit in 92..104dp",
            GroupWalkieInlinePolicy.EXPANDED_HEIGHT_DP in 92f..104f,
        )

        val timelineSource =
            sourceFile("src/main/java/co/fallsoft/vipi/groups/GroupConversationTimeline.kt")
                .readText()
        assertFalse(
            "Group Walkie must NOT float inside LazyColumn items",
            timelineSource.contains("GROUP_WALKIE_INLINE_ITEM_KEY") ||
                timelineSource.contains("GroupWalkieInlineScrollSlot"),
        )
        assertTrue(timelineSource.contains("GroupWalkieUnderLayerSlot"))
        assertTrue(timelineSource.contains("rememberGroupWalkieScrollConnection"))
        assertTrue(timelineSource.contains("groupWalkiePullUpHoldPointer"))
        assertTrue(
            "GroupWalkieUnderLayerSlot must sit below the weighted timeline Box, anchored flush at bottom",
            timelineSource.indexOf("BottomAnchoredTimeline(") <
                timelineSource.indexOf("GroupWalkieUnderLayerSlot("),
        )

        val screenSource =
            sourceFile("src/main/java/co/fallsoft/vipi/groups/GroupConversationScreen.kt")
                .readText()
        assertFalse(
            "GroupConversationScreen must not dock GroupWalkiePullUpOverlay beneath composer",
            screenSource.contains("GroupWalkiePullUpOverlay"),
        )
        assertTrue(
            "Floating action rail must lift above revealed Walkie under-layer",
            screenSource.contains("walkieRevealHeightDp"),
        )
    }

    @Test
    fun groupWalkieBannerTapHoldAndPullUpHoldTransitions() {
        // Quick tap (< 240ms) latches hands-free recording; holding >= 240ms sends on release.
        assertTrue(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                startedHandsFree = false,
                releasedNormally = true,
                holdDurationMs = 120L,
            )
        )
        assertTrue(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                startedHandsFree = false,
                releasedNormally = true,
                holdDurationMs = GroupWalkieInlinePolicy.HANDS_FREE_TAP_MAX_MS - 1L,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                startedHandsFree = false,
                releasedNormally = true,
                holdDurationMs = GroupWalkieInlinePolicy.HANDS_FREE_TAP_MAX_MS,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                startedHandsFree = true,
                releasedNormally = true,
                holdDurationMs = 90L,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                startedHandsFree = false,
                releasedNormally = false,
                holdDurationMs = 90L,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                startedHandsFree = false,
                releasedNormally = true,
                holdDurationMs = -5L,
            )
        )

        // Pull-up-and-hold engages strictly when finger stays down past 44dp for >= 200ms.
        assertTrue(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullUpDistanceDp = GroupWalkieInlinePolicy.PULL_UP_HOLD_THRESHOLD_DP,
                holdElapsedMs = GroupWalkieInlinePolicy.PULL_UP_HOLD_DWELL_MS,
                isFingerDown = true,
                isAlreadyRecording = false,
                isEncrypting = false,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullUpDistanceDp = GroupWalkieInlinePolicy.PULL_UP_HOLD_THRESHOLD_DP - 0.5f,
                holdElapsedMs = GroupWalkieInlinePolicy.PULL_UP_HOLD_DWELL_MS,
                isFingerDown = true,
                isAlreadyRecording = false,
                isEncrypting = false,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullUpDistanceDp = 64f,
                holdElapsedMs = GroupWalkieInlinePolicy.PULL_UP_HOLD_DWELL_MS - 1L,
                isFingerDown = true,
                isAlreadyRecording = false,
                isEncrypting = false,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullUpDistanceDp = 64f,
                holdElapsedMs = 300L,
                isFingerDown = false,
                isAlreadyRecording = false,
                isEncrypting = false,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullUpDistanceDp = 64f,
                holdElapsedMs = 300L,
                isFingerDown = true,
                isAlreadyRecording = true,
                isEncrypting = false,
            )
        )
        assertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullUpDistanceDp = 64f,
                holdElapsedMs = 300L,
                isFingerDown = true,
                isAlreadyRecording = false,
                isEncrypting = true,
            )
        )

        // Controller tracks overscroll travel continuously even when banner expansion consumes
        // drag.
        val controller = GroupWalkieInlineController()
        var startedCount = 0
        val releases = mutableListOf<Boolean>()
        controller.attach(
            onPullUpStart = {
                startedCount++
                true
            },
            onPullUpRelease = { committed -> releases.add(committed) },
        )
        controller.onPointerDown()
        controller.recordBottomPullUpScroll(
            consumedY = -50f,
            availableY = 0f,
            canScrollForward = true,
            isBusy = false,
            holdThresholdPx = 115f,
            nowUptimeMs = 500L,
        )
        assertFalse(controller.pullUpEngagedAtBottom)
        assertNull(controller.pullUpCrossedThresholdAtMs)

        controller.recordBottomPullUpScroll(
            consumedY = 0f,
            availableY = -40f,
            canScrollForward = false,
            isBusy = false,
            holdThresholdPx = 115f,
            nowUptimeMs = 550L,
        )
        assertTrue(controller.pullUpEngagedAtBottom)
        assertEquals(40f, controller.pullUpTravelPx, 0.001f)
        assertNull(controller.pullUpCrossedThresholdAtMs)

        // Banner expansion absorbs next 80px into consumedY while still pulling up continuously.
        controller.recordBottomPullUpScroll(
            consumedY = -80f,
            availableY = 0f,
            canScrollForward = true,
            isBusy = false,
            holdThresholdPx = 115f,
            nowUptimeMs = 600L,
        )
        assertEquals(120f, controller.pullUpTravelPx, 0.001f)
        assertEquals(600L, controller.pullUpCrossedThresholdAtMs)

        // Pulling back downward disarms the dwell before engagement.
        controller.recordBottomPullUpScroll(
            consumedY = 0f,
            availableY = 60f,
            canScrollForward = false,
            isBusy = false,
            holdThresholdPx = 115f,
            nowUptimeMs = 650L,
        )
        assertEquals(60f, controller.pullUpTravelPx, 0.001f)
        assertNull(controller.pullUpCrossedThresholdAtMs)

        // Re-crossing commits and immediate pointer-up sends once.
        controller.recordBottomPullUpScroll(
            consumedY = 0f,
            availableY = -80f,
            canScrollForward = false,
            isBusy = false,
            holdThresholdPx = 115f,
            nowUptimeMs = 700L,
        )
        assertEquals(700L, controller.pullUpCrossedThresholdAtMs)
        assertTrue(controller.tryStartFromPullUpHold())
        assertTrue(controller.expanded)
        controller.pullUpHoldActive = true
        controller.onPointerUp(committed = true)
        assertEquals(1, startedCount)
        assertEquals(listOf(true), releases)
        assertFalse(controller.isFingerDown)
        assertFalse(controller.pullUpHoldActive)
        assertEquals(0f, controller.pullUpTravelPx, 0.001f)
        assertNull(controller.pullUpCrossedThresholdAtMs)

        // Cancelled release discards without double-firing on a later pointer up.
        controller.onPointerDown()
        assertTrue(controller.tryStartFromPullUpHold())
        controller.pullUpHoldActive = true
        controller.onPointerUp(committed = false)
        controller.onPointerUp(committed = true)
        assertEquals(listOf(true, false), releases)
        controller.detach()
    }

    @Test
    fun groupWalkieBannerWaveformNormalizesClampsAndScrollsAmplitudeHistory() {
        val count = GroupWalkieInlinePolicy.WAVEFORM_BAR_COUNT
        assertTrue("Expected high-density studio waveform >= 72 bars, got $count", count >= 72)
        val head = GroupWalkieInlinePolicy.playheadIndex
        assertTrue(
            "Playhead should sit inside the waveform ($head / $count)",
            head in 1 until count - 1,
        )

        val initial = GroupWalkieInlinePolicy.emptyAmplitudeHistory(count)
        assertEquals(count, initial.size)
        assertTrue(initial.all { it == 0f })

        val step1 = GroupWalkieInlinePolicy.appendAmplitudeHistory(initial, 0.8f, count)
        assertEquals(count, step1.size)
        assertEquals(0.8f, step1.last(), 0.001f)
        assertEquals(0f, step1[count - 2], 0.001f)

        val step2 = GroupWalkieInlinePolicy.appendAmplitudeHistory(step1, 1.8f, count)
        assertEquals(1.0f, step2.last(), 0.001f)
        assertEquals(0.8f, step2[count - 2], 0.001f)

        val step3 = GroupWalkieInlinePolicy.appendAmplitudeHistory(step2, Float.NaN, count)
        assertEquals(0.0f, step3.last(), 0.001f)
        assertEquals(1.0f, step3[count - 2], 0.001f)
        assertEquals(0.8f, step3[count - 3], 0.001f)

        val step4 = GroupWalkieInlinePolicy.appendAmplitudeHistory(step3, -0.4f, count)
        assertEquals(0.0f, step4.last(), 0.001f)

        // Recording bars flow right-to-left out of playheadIndex; slots ahead of playhead are 0f
        // (rendered as delicate dotted baseline ticks).
        val recBars =
            GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                history = step3,
                isRecording = true,
                isEncrypting = false,
                isIncomingPlaying = false,
                phaseRad = 0f,
                barCount = count,
            )
        assertEquals(count, recBars.size)
        assertTrue(recBars.all { it.isFinite() && it in 0.0f..1.0f })
        assertTrue(
            "Recorded hairlines up to playhead must stay in [0.05, 1.0]",
            recBars.take(head + 1).all { it in 0.05f..1.0f },
        )
        assertTrue(
            "Upcoming baseline slots ahead of playhead must be 0f",
            recBars.drop(head + 1).all { it == 0f },
        )
        assertTrue(recBars[head - 1] > recBars[0])
        assertTrue(recBars[head - 1] > recBars[head])

        // Idle bars stay whisper-calm; incoming & sending differ cleanly.
        val idleBars =
            GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                history = step3,
                isRecording = false,
                isEncrypting = false,
                isIncomingPlaying = false,
                phaseRad = 1.2f,
                barCount = count,
            )
        val incomingBars =
            GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                history = emptyList(),
                isRecording = false,
                isEncrypting = false,
                isIncomingPlaying = true,
                phaseRad = 1.2f,
                barCount = count,
            )
        val sendingBarsPhase0 =
            GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                history = emptyList(),
                isRecording = false,
                isEncrypting = true,
                isIncomingPlaying = false,
                phaseRad = 0f,
                barCount = count,
            )
        val sendingBarsPhase1 =
            GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                history = emptyList(),
                isRecording = false,
                isEncrypting = true,
                isIncomingPlaying = false,
                phaseRad = 1.8f,
                barCount = count,
            )
        assertTrue(idleBars.all { it in 0.045f..0.22f })
        assertTrue(incomingBars.all { it in 0.06f..0.84f })
        assertTrue(incomingBars.max() > idleBars.max())
        assertTrue(sendingBarsPhase0.all { it in 0.05f..0.44f })
        assertFalse(sendingBarsPhase0 == sendingBarsPhase1)
    }

    @Test
    fun inlineCircularVideoPlaybackMathAndZeroModalDialog() {
        assertEquals(212f, VideoCirclePlaybackMath.CIRCLE_DIAMETER_DP, 0.001f)
        assertEquals(0f, VideoCirclePlaybackMath.progressFraction(1_000L, 0L), 0.001f)
        assertEquals(0.5f, VideoCirclePlaybackMath.progressFraction(5_000L, 10_000L), 0.001f)
        assertEquals(1f, VideoCirclePlaybackMath.progressFraction(12_000L, 10_000L), 0.001f)
        assertEquals(180f, VideoCirclePlaybackMath.sweepAngleDegrees(5_000L, 10_000L), 0.001f)

        assertEquals(1f, VideoCirclePlaybackMath.centerPlayOverlayAlpha(false, false), 0.001f)
        assertEquals(0f, VideoCirclePlaybackMath.centerPlayOverlayAlpha(true, false), 0.001f)
        assertEquals(0f, VideoCirclePlaybackMath.centerPlayOverlayAlpha(false, true), 0.001f)

        assertEquals("0:05", VideoCirclePlaybackMath.formatDurationLabel(5_200L, 15_000L, true))
        assertEquals("0:15", VideoCirclePlaybackMath.formatDurationLabel(0L, 15_000L, false))
        assertEquals("0:00", VideoCirclePlaybackMath.formatDurationLabel(0L, 0L, false))

        val (wideSx, wideSy) = VideoCirclePlaybackMath.computeCenterCropScale(200, 200, 1280, 720)
        assertTrue(wideSx > 1f)
        assertEquals(1f, wideSy, 0.001f)
        val (tallSx, tallSy) = VideoCirclePlaybackMath.computeCenterCropScale(200, 200, 720, 1280)
        assertEquals(1f, tallSx, 0.001f)
        assertTrue(tallSy > 1f)

        val playbackSource =
            sourceFile("src/main/java/co/fallsoft/vipi/media/PrivateMediaPlayback.kt").readText()
        assertFalse(
            "PrivateMediaPlayback must never open a rectangular AlertDialog modal",
            playbackSource.contains("AlertDialog"),
        )
        assertTrue(playbackSource.contains("InlineCircularVideoPlayer"))
        assertTrue(playbackSource.contains("TextureView"))
        assertTrue(playbackSource.contains("CircleShape"))
        assertTrue(playbackSource.contains("drawArc"))
        assertTrue(playbackSource.contains("inline-video-circle"))

        val sharedMedia =
            sourceFile("src/main/java/co/fallsoft/vipi/chat/ConversationSharedMedia.kt").readText()
        assertTrue(sharedMedia.contains("InlineCircularVideoPlayer"))
        assertFalse(sharedMedia.contains("PrivateMediaPlayback("))
    }

    @Test
    fun swipeToRecordVideoCirclePreviewIsAlwaysDeadCenter() {
        val (ox1, oy1) =
            WalkieSwipeRowMath.resolveCenteredPreviewOffsetDp(
                logicalDragOffsetDp = 185,
                startInsetDp = 44f,
                endInsetDp = 0f,
            )
        assertEquals(0f, ox1, 0.001f)
        assertEquals(0f, oy1, 0.001f)

        val (ox2, oy2) =
            WalkieSwipeRowMath.resolveCenteredPreviewOffsetDp(
                logicalDragOffsetDp = -90,
                startInsetDp = 0f,
                endInsetDp = 32f,
            )
        assertEquals(0f, ox2, 0.001f)
        assertEquals(0f, oy2, 0.001f)

        val morph =
            WalkieSwipeRowMath.computeMorphingVisualState(
                phase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                logicalOffsetDp = 180,
                activeMode = ExpressCaptureMode.VIDEO_CIRCLE,
                audioLevel = 0.6f,
                elapsedMs = 3_200L,
                reduceMotion = false,
                displayName = "Maya Lin",
            )
        assertEquals(0f, morph.previewHorizontalOffsetDp, 0.001f)
        assertEquals(0f, morph.previewVerticalOffsetDp, 0.001f)

        val overlays =
            sourceFile("src/main/java/co/fallsoft/vipi/chat/WalkieSwipeChatRowOverlays.kt")
                .readText()
        assertFalse(
            "Video circle overlay must not offset horizontally by leadingOffsetDp",
            overlays.contains("leadingOffsetDp"),
        )
        assertFalse(
            "Video circle overlay must not align to CenterStart",
            overlays.contains("Alignment.CenterStart"),
        )
        assertTrue(overlays.contains("FullScreenCenteredVideoCircleOverlayHost"))
        assertTrue(overlays.contains("Alignment.Center"))

        val inbox = sourceFile("src/main/java/co/fallsoft/vipi/chat/ChatsInbox.kt").readText()
        assertTrue(inbox.contains("LocalVideoCircleOverlayHost"))
        assertTrue(inbox.contains("FullScreenCenteredVideoCircleOverlayHost"))
    }

    @Test
    fun singleConsolidatedVoiceNotificationReusesAlertIdAndSetsOnlyAlertOnce() {
        val voiceNoCaption = fakeAttachment(AttachmentKind.VOICE, transcriptPreview = null)
        val voiceWithCaption =
            fakeAttachment(
                AttachmentKind.VOICE,
                transcriptPreview = "Running five minutes late!",
                transcriptLang = "en",
            )

        assertEquals(
            "Voice message",
            formatAttachmentNotificationPreview(voiceNoCaption, { "Voice message" }, { it }),
        )
        val captionedPreview =
            formatAttachmentNotificationPreview(voiceWithCaption, { "Voice message" }, { it })
        assertTrue(captionedPreview!!.contains("Running five minutes late!"))
        assertNull(formatAttachmentNotificationPreview(null, { "Voice message" }, { it }))

        assertEquals(
            PushDelivery.ALERT_ID,
            ConsolidatedVoiceNotificationPolicy.resolveConsolidatedNotificationId(
                PushDelivery.ALERT_ID
            ),
        )
        assertFalse(ConsolidatedVoiceNotificationPolicy.shouldOnlyAlertOnce(null, "msg-1"))
        assertFalse(ConsolidatedVoiceNotificationPolicy.shouldOnlyAlertOnce("msg-1", "msg-2"))
        assertTrue(ConsolidatedVoiceNotificationPolicy.shouldOnlyAlertOnce("msg-1", "msg-1"))
        assertTrue(
            ConsolidatedVoiceNotificationPolicy.shouldSuppressDuplicateAlert(
                previousMessageId = "msg-1",
                nextMessageId = "msg-1",
                hasContentUpdate = false,
            )
        )
        assertFalse(
            ConsolidatedVoiceNotificationPolicy.shouldSuppressDuplicateAlert(
                previousMessageId = "msg-1",
                nextMessageId = "msg-1",
                hasContentUpdate = true,
            )
        )

        val tracker = ConsolidatedNotificationTracker()
        assertFalse(tracker.isSameMessageUpdate("vipi-message-a", "m1"))
        assertFalse(tracker.recordPosted("vipi-message-a", "m1"))
        assertTrue(tracker.isSameMessageUpdate("vipi-message-a", "m1"))
        assertTrue(tracker.recordPosted("vipi-message-a", "m1"))
        assertFalse(tracker.isSameMessageUpdate("vipi-message-a", "m2"))
        tracker.clearTag("vipi-message-a")
        assertFalse(tracker.isSameMessageUpdate("vipi-message-a", "m1"))

        val pushDelivery =
            sourceFile("src/main/java/co/fallsoft/vipi/notifications/PushDelivery.kt").readText()
        assertTrue(pushDelivery.contains("setOnlyAlertOnce(spec.onlyAlertOnce)"))
        assertTrue(pushDelivery.contains("FLAG_ONLY_ALERT_ONCE"))
        assertTrue(pushDelivery.contains("applyConsolidatedAlertFlags"))

        // Directly exercise PushDelivery alert flag computation + atomic repeat detection
        val flag = android.app.Notification.FLAG_ONLY_ALERT_ONCE
        val repeatTracker = ConsolidatedNotificationTracker()
        val firstIsRepeat = repeatTracker.recordPosted("vipi-tag-1", "msg-42")
        assertFalse(firstIsRepeat)
        assertEquals(0, PushDelivery.computeConsolidatedAlertFlags(0, firstIsRepeat))

        val secondIsRepeat = repeatTracker.recordPosted("vipi-tag-1", "msg-42")
        assertTrue(secondIsRepeat)
        assertEquals(flag, PushDelivery.computeConsolidatedAlertFlags(0, secondIsRepeat))

        val nextMsgIsRepeat = repeatTracker.recordPosted("vipi-tag-1", "msg-43")
        assertFalse(nextMsgIsRepeat)
        assertEquals(0, PushDelivery.computeConsolidatedAlertFlags(0, nextMsgIsRepeat))

        // Directly exercise PushDelivery Sanctuary gate snapshot (fails closed on blank/null peer)
        val nowMs = 1_000_000L
        assertTrue(
            PushDelivery.shouldAllowIncomingUnderSanctuarySnapshot(
                isActive = false,
                expiresAtMs = nowMs + 60_000L,
                vipIdsCsv = "vip-a",
                peerId = null,
                protectedStorageAvailable = true,
                nowMs = nowMs,
            )
        )
        assertFalse(
            "Active Sanctuary must suppress null peerId (fail-closed)",
            PushDelivery.shouldAllowIncomingUnderSanctuarySnapshot(
                isActive = true,
                expiresAtMs = nowMs + 60_000L,
                vipIdsCsv = "vip-a",
                peerId = null,
                protectedStorageAvailable = true,
                nowMs = nowMs,
            ),
        )
        assertFalse(
            "Active Sanctuary must suppress blank peerId (fail-closed)",
            PushDelivery.shouldAllowIncomingUnderSanctuarySnapshot(
                isActive = true,
                expiresAtMs = nowMs + 60_000L,
                vipIdsCsv = "vip-a",
                peerId = "   ",
                protectedStorageAvailable = true,
                nowMs = nowMs,
            ),
        )
        assertFalse(
            "Active Sanctuary must suppress non-VIP peer",
            PushDelivery.shouldAllowIncomingUnderSanctuarySnapshot(
                isActive = true,
                expiresAtMs = nowMs + 60_000L,
                vipIdsCsv = "vip-a,vip-b",
                peerId = "non-vip",
                protectedStorageAvailable = true,
                nowMs = nowMs,
            ),
        )
        assertTrue(
            "Active Sanctuary must allow VIP breakthrough case-insensitively",
            PushDelivery.shouldAllowIncomingUnderSanctuarySnapshot(
                isActive = true,
                expiresAtMs = nowMs + 60_000L,
                vipIdsCsv = "VIP-A,vip-b",
                peerId = "  vip-a ",
                protectedStorageAvailable = true,
                nowMs = nowMs,
            ),
        )
        assertTrue(
            "Expired Sanctuary must allow non-VIP peer",
            PushDelivery.shouldAllowIncomingUnderSanctuarySnapshot(
                isActive = true,
                expiresAtMs = nowMs - 1L,
                vipIdsCsv = "vip-a",
                peerId = "non-vip",
                protectedStorageAvailable = true,
                nowMs = nowMs,
            ),
        )
        assertTrue(
            "Direct Boot locked storage fails open to generic locked-screen alert",
            PushDelivery.shouldAllowIncomingUnderSanctuarySnapshot(
                isActive = true,
                expiresAtMs = nowMs + 60_000L,
                vipIdsCsv = "vip-a",
                peerId = "non-vip",
                protectedStorageAvailable = false,
                nowMs = nowMs,
            ),
        )
    }

    @Test
    fun walkieAutoplaysLiveInForegroundWhileRegularVoiceNotesStayTapToPlay() {
        val voice = fakeAttachment(AttachmentKind.VOICE)
        val video = fakeAttachment(AttachmentKind.VIDEO)
        val walkieId = UUID.randomUUID()
        val voiceNoteId = UUID.randomUUID()

        assertTrue(
            WalkieAutoplayPolicy.isWalkieVoiceMessage(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
            )
        )
        assertFalse(WalkieAutoplayPolicy.isWalkieVoiceMessage("Voice message", listOf(voice)))
        assertFalse(WalkieAutoplayPolicy.isWalkieVoiceMessage("", listOf(voice)))
        assertFalse(
            WalkieAutoplayPolicy.isWalkieVoiceMessage(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(video),
            )
        )

        // Incoming walkie in foreground autoplays when safe.
        assertTrue(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                text = WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                attachments = listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = false,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )
        // Regular voice message NEVER autoplays — remains tap-to-play.
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                text = "Voice message",
                attachments = listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = false,
                messageId = voiceNoteId,
                playedIds = emptySet(),
            )
        )
        // Active call, Sanctuary, silent, background, outgoing, blocked, request, or duplicate all
        // block autoplay.
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = true,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = false,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = true,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = false,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = true,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = false,
                isForeground = false,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = false,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = true,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = false,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = true,
                isBlocked = false,
                isSilent = false,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = true,
                isSilent = false,
                messageId = walkieId,
                playedIds = emptySet(),
            )
        )

        val dedup = WalkieAutoplayDeduplicator(maxEntries = 2)
        val id1 = UUID.randomUUID()
        val id2 = UUID.randomUUID()
        val id3 = UUID.randomUUID()
        assertTrue(dedup.markPlayed(id1))
        assertFalse(dedup.markPlayed(id1))
        assertTrue(dedup.hasPlayed(id1))
        assertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                listOf(voice),
                isOutgoing = false,
                isForeground = true,
                isVoiceCallActive = false,
                isSanctuaryBlocked = false,
                isMessageRequest = false,
                isBlocked = false,
                isSilent = false,
                messageId = id1,
                playedIds = dedup.snapshot(),
            )
        )
        assertTrue(dedup.markPlayed(id2))
        assertTrue(dedup.markPlayed(id3))
        assertFalse("Oldest evicted entry should be dropped cleanly", dedup.hasPlayed(id1))
    }
}
