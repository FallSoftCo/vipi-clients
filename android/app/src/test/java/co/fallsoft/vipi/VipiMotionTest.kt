package co.fallsoft.vipi

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import co.fallsoft.vipi.chat.SWIPE_ARM_THRESHOLD_DP
import co.fallsoft.vipi.chat.SWIPE_DISARM_THRESHOLD_DP
import co.fallsoft.vipi.chat.SWIPE_MAX_TRAVEL_DP
import co.fallsoft.vipi.chat.SWIPE_RESISTANCE_START_DP
import co.fallsoft.vipi.chat.TimelineDayEntry
import co.fallsoft.vipi.chat.TypingDotMotion
import co.fallsoft.vipi.chat.buildTimelineEntries
import co.fallsoft.vipi.chat.computeReactionPillOffset
import co.fallsoft.vipi.chat.dampedReplyTravelPx
import co.fallsoft.vipi.chat.nextSwipeArmedState
import co.fallsoft.vipi.chat.timelineItemIndexForId
import co.fallsoft.vipi.ui.VipiMotion
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VipiMotionTest {
    @Test
    fun motionTokensMatchUnifiedSpringAndTweenSpecs() {
        assertEquals(0.86f, VipiMotion.Snappy.dampingRatio, 0.0001f)
        assertEquals(685.4f, VipiMotion.Snappy.stiffness, 0.01f)
        assertEquals(0.90f, VipiMotion.Smooth.dampingRatio, 0.0001f)
        assertEquals(341.5f, VipiMotion.Smooth.stiffness, 0.01f)
        assertEquals(0.92f, VipiMotion.Gentle.dampingRatio, 0.0001f)
        assertEquals(203.9f, VipiMotion.Gentle.stiffness, 0.01f)
        assertEquals(0.68f, VipiMotion.BouncyMicro.dampingRatio, 0.0001f)
        assertEquals(503.6f, VipiMotion.BouncyMicro.stiffness, 0.01f)
        assertEquals(1.00f, VipiMotion.ExitFast.dampingRatio, 0.0001f)
        assertEquals(1218.5f, VipiMotion.ExitFast.stiffness, 0.01f)
        assertEquals(200, VipiMotion.InkCrossfade.durationMillis)
        assertEquals(120, VipiMotion.ReducedFade.durationMillis)
    }

    @Test
    fun reducedMotionAndPowerSaverDegradeSpecsDeterministically() {
        assertTrue(VipiMotion.shouldAnimate(systemMotion = true, powerSaveMode = false))
        assertFalse(VipiMotion.shouldAnimate(systemMotion = false, powerSaveMode = false))
        assertFalse(VipiMotion.shouldAnimate(systemMotion = true, powerSaveMode = true))

        assertTrue(VipiMotion.snappySpec<Float>(true) is SpringSpec)
        assertTrue(VipiMotion.snappySpec<Float>(false) is SnapSpec)
        assertTrue(VipiMotion.smoothSpec<Float>(false) is SnapSpec)
        assertTrue(VipiMotion.gentleSpec<Float>(false) is SnapSpec)
        assertTrue(VipiMotion.bouncyMicroSpec<Float>(false) is SnapSpec)
        assertTrue(VipiMotion.exitFastSpec<Float>(false) is SnapSpec)
        assertTrue(VipiMotion.smoothIntOffset(false) is SnapSpec)

        val enabledFade = VipiMotion.fadeSpec<Float>(true) as TweenSpec
        val disabledFade = VipiMotion.fadeSpec<Float>(false) as TweenSpec
        assertEquals(200, enabledFade.durationMillis)
        assertEquals(120, disabledFade.durationMillis)
    }

    @Test
    fun swipeReplyThresholdUsesRawLogicalDragWithHysteresisAndRubberBand() {
        val density = 3f // xxhdpi (480dpi)
        val resistStart = SWIPE_RESISTANCE_START_DP * density
        val maxTravel = SWIPE_MAX_TRAVEL_DP * density
        val armPx = SWIPE_ARM_THRESHOLD_DP * density
        val disarmPx = SWIPE_DISARM_THRESHOLD_DP * density

        // Below 56dp raw drag never arms.
        assertFalse(nextSwipeArmedState(armPx - 1f, false, false, armPx, disarmPx))
        // Exactly 56dp raw drag arms even though visual damped travel is < 56dp.
        val dampedAtArm = dampedReplyTravelPx(armPx, false, resistStart, maxTravel)
        assertTrue(dampedAtArm < armPx)
        assertTrue(dampedAtArm > resistStart)
        assertTrue(nextSwipeArmedState(armPx, false, false, armPx, disarmPx))

        // Hysteresis keeps armed between 52dp and 56dp, disarms below 52dp.
        assertTrue(nextSwipeArmedState(disarmPx, false, true, armPx, disarmPx))
        assertFalse(nextSwipeArmedState(disarmPx - 1f, false, true, armPx, disarmPx))

        // Unidirectional swipe-right reply: BOTH incoming and outgoing bubbles swipe positive only;
        // negative (swipe-left) drag is ignored so the Chat <-> Plans <-> Media pager owns it.
        val outgoingDamped = dampedReplyTravelPx(armPx, outgoing = true, resistStart, maxTravel)
        assertTrue(outgoingDamped > resistStart && outgoingDamped < armPx)
        assertTrue(nextSwipeArmedState(armPx, outgoing = true, false, armPx, disarmPx))
        assertFalse(nextSwipeArmedState(-armPx, outgoing = true, false, armPx, disarmPx))
        assertEquals(0f, dampedReplyTravelPx(-armPx, outgoing = true, resistStart, maxTravel), 0f)
        assertEquals(
            0f,
            dampedReplyTravelPx(-armPx, outgoing = false, resistStart, maxTravel),
            0f,
        )

        // Heavy drag asymptotically approaches and never exceeds 76dp cap.
        val hugeDrag = dampedReplyTravelPx(800f * density, false, resistStart, maxTravel)
        assertTrue(hugeDrag <= maxTravel)
        assertTrue(hugeDrag > resistStart)
    }

    @Test
    fun timelineEntriesGroupByCalendarDayAndComputeExactItemIndices() {
        val zone = ZoneId.of("America/New_York")
        fun epoch(year: Int, month: Int, day: Int, hour: Int, min: Int): Long =
            ZonedDateTime.of(year, month, day, hour, min, 0, 0, zone).toInstant().toEpochMilli()

        data class SampleMsg(val id: String, val ts: Long)

        assertTrue(
            buildTimelineEntries(emptyList<SampleMsg>(), { it.ts }, { it.id }, zone).isEmpty()
        )

        val msgs =
            listOf(
                SampleMsg("m1", epoch(2026, 12, 10, 23, 55)),
                SampleMsg("m2", epoch(2026, 12, 11, 0, 5)),
                SampleMsg("m3", epoch(2026, 12, 11, 14, 20)),
                SampleMsg("m4", epoch(2026, 12, 12, 9, 0)),
            )
        val entries = buildTimelineEntries(msgs, { it.ts }, { it.id }, zone)
        assertEquals(7, entries.size)
        assertEquals("day-2026-12-10", entries[0].stableKey)
        assertEquals(LocalDate.of(2026, 12, 10), (entries[0] as TimelineDayEntry.DayDivider).day)
        assertEquals("m1", entries[1].stableKey)
        assertEquals("day-2026-12-11", entries[2].stableKey)
        assertEquals("m2", entries[3].stableKey)
        assertEquals("m3", entries[4].stableKey)
        assertEquals("day-2026-12-12", entries[5].stableKey)
        assertEquals("m4", entries[6].stableKey)

        // Leading item count of 1 (e.g. "history-header") offsets LazyColumn indices accurately.
        assertEquals(2, timelineItemIndexForId(entries, "m1", leadingItemCount = 1))
        assertEquals(5, timelineItemIndexForId(entries, "m3", leadingItemCount = 1))
        assertEquals(7, timelineItemIndexForId(entries, "m4", leadingItemCount = 1))
        assertEquals(-1, timelineItemIndexForId(entries, "missing", leadingItemCount = 1))
    }

    @Test
    fun typingDotsRespectReducedMotionAndSinusoidalWaveBounds() {
        val reduced0 = TypingDotMotion.sample(0, 500f, motionEnabled = false)
        val reduced1 = TypingDotMotion.sample(1, 500f, motionEnabled = false)
        val reduced2 = TypingDotMotion.sample(2, 500f, motionEnabled = false)
        assertEquals(0.45f, reduced0.alpha, 0.001f)
        assertEquals(0.70f, reduced1.alpha, 0.001f)
        assertEquals(0.95f, reduced2.alpha, 0.001f)
        assertEquals(1f, reduced0.scale, 0.001f)
        assertEquals(0f, reduced0.translationYDp, 0.001f)

        // Peak of sine wave (phase = pi/2 -> t = 300ms for dot 0).
        val peak = TypingDotMotion.sample(0, 300f, motionEnabled = true)
        assertEquals(0.95f, peak.alpha, 0.01f)
        assertEquals(1.10f, peak.scale, 0.01f)
        assertEquals(-2.2f, peak.translationYDp, 0.01f)

        // Staggered dot 1 peaks 160ms later (at 460ms).
        val staggeredPeak = TypingDotMotion.sample(1, 460f, motionEnabled = true)
        assertEquals(0.95f, staggeredPeak.alpha, 0.01f)
        assertEquals(1.10f, staggeredPeak.scale, 0.01f)
        assertEquals(-2.2f, staggeredPeak.translationYDp, 0.01f)
    }

    @Test
    fun reactionPillOffsetPlacesAboveWhenRoomOrBelowWhenNearTop() {
        val host = Rect(0f, 0f, 1080f, 2000f)
        val above =
            computeReactionPillOffset(
                bubbleBounds = Rect(500f, 600f, 1020f, 740f),
                hostBounds = host,
                hostWidthPx = 1080,
                hostHeightPx = 2000,
                pillWidthPx = 800,
                pillHeightPx = 150,
                outgoing = true,
                marginPx = 36,
                gapPx = 24,
            )
        assertEquals(IntOffset(220, 426), above)

        // Near top edge: falls back cleanly below the bubble.
        val below =
            computeReactionPillOffset(
                bubbleBounds = Rect(60f, 100f, 600f, 240f),
                hostBounds = host,
                hostWidthPx = 1080,
                hostHeightPx = 2000,
                pillWidthPx = 800,
                pillHeightPx = 150,
                outgoing = false,
                marginPx = 36,
                gapPx = 24,
            )
        assertEquals(IntOffset(60, 264), below)
    }
}
