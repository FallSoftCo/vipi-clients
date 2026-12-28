package co.fallsoft.vipi.app

import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineException
import co.fallsoft.vipi.etiquette.LocalRoutineExceptionKind
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterEtiquetteWizardUnitTest {
    @Test
    fun allFourStoryBeatsNavigateForwardBackwardAndJumpCleanly() {
        assertEquals(4, EtiquetteStoryBeat.entries.size)
        assertEquals(EtiquetteStoryBeat.SUN_AND_MOON, EtiquetteStoryBeat.fromIndex(0))
        assertEquals(EtiquetteStoryBeat.QUIET_HOLDS, EtiquetteStoryBeat.fromIndex(1))
        assertEquals(EtiquetteStoryBeat.WHO_CAN_KNOCK, EtiquetteStoryBeat.fromIndex(2))
        assertEquals(EtiquetteStoryBeat.HORIZON_PREVIEW, EtiquetteStoryBeat.fromIndex(3))
        // Out-of-bounds falls back safely to beat 0
        assertEquals(EtiquetteStoryBeat.SUN_AND_MOON, EtiquetteStoryBeat.fromIndex(-1))
        assertEquals(EtiquetteStoryBeat.SUN_AND_MOON, EtiquetteStoryBeat.fromIndex(99))

        assertEquals(EtiquetteStoryBeat.SUN_AND_MOON, EtiquetteStoryBeat.SUN_AND_MOON.previous())
        assertEquals(EtiquetteStoryBeat.QUIET_HOLDS, EtiquetteStoryBeat.SUN_AND_MOON.next())
        assertEquals(EtiquetteStoryBeat.WHO_CAN_KNOCK, EtiquetteStoryBeat.QUIET_HOLDS.next())
        assertEquals(EtiquetteStoryBeat.HORIZON_PREVIEW, EtiquetteStoryBeat.WHO_CAN_KNOCK.next())
        assertEquals(EtiquetteStoryBeat.HORIZON_PREVIEW, EtiquetteStoryBeat.HORIZON_PREVIEW.next())
        assertEquals(
            EtiquetteStoryBeat.WHO_CAN_KNOCK,
            EtiquetteStoryBeat.HORIZON_PREVIEW.previous(),
        )
    }

    @Test
    fun celestialArcMinuteClampingAndSnappingWrapCleanly() {
        assertEquals(0, CelestialRhythmMath.clampMinuteOfDay(0))
        assertEquals(0, CelestialRhythmMath.clampMinuteOfDay(1440))
        assertEquals(15, CelestialRhythmMath.clampMinuteOfDay(1455))
        assertEquals(1425, CelestialRhythmMath.clampMinuteOfDay(-15))
        assertEquals(1439, CelestialRhythmMath.clampMinuteOfDay(-1))

        assertEquals(0, CelestialRhythmMath.snapMinute(6, stepMinutes = 15))
        assertEquals(15, CelestialRhythmMath.snapMinute(8, stepMinutes = 15))
        assertEquals(0, CelestialRhythmMath.snapMinute(1439, stepMinutes = 15))
        assertEquals(1425, CelestialRhythmMath.snapMinute(-14, stepMinutes = 15))
    }

    @Test
    fun celestialArcGeometryAndSkyBlendFollowSunMoonPath() {
        assertEquals(180f, CelestialRhythmMath.minuteToArcAngleDeg(0), 0.01f)
        assertEquals(90f, CelestialRhythmMath.minuteToArcAngleDeg(720), 0.01f)
        assertEquals(0.125f, CelestialRhythmMath.minuteToArcAngleDeg(1439), 0.05f)
        // Modular 24h wrap: 1440 wraps cleanly back to midnight (0 -> 180°)
        assertEquals(180f, CelestialRhythmMath.minuteToArcAngleDeg(1440), 0.01f)

        assertEquals(0f, CelestialRhythmMath.arcFractionFromOffset(-10f, 0f), 0.01f)
        assertEquals(0f, CelestialRhythmMath.arcFractionFromOffset(-10f, 5f), 0.01f)
        assertEquals(0.5f, CelestialRhythmMath.arcFractionFromOffset(0f, -10f), 0.01f)
        assertEquals(1f, CelestialRhythmMath.arcFractionFromOffset(10f, 0f), 0.01f)
        assertEquals(1f, CelestialRhythmMath.arcFractionFromOffset(10f, 5f), 0.01f)

        assertEquals(0f, CelestialRhythmMath.skyBlendForMinute(2 * 60), 0.01f)
        assertEquals(1f, CelestialRhythmMath.skyBlendForMinute(12 * 60), 0.01f)
        val dawn = CelestialRhythmMath.skyBlendForMinute(6 * 60 + 30)
        assertTrue("Expected partial dawn blend, got $dawn", dawn > 0.2f && dawn < 0.8f)
        val dusk = CelestialRhythmMath.skyBlendForMinute(19 * 60 + 30)
        assertTrue("Expected partial dusk blend, got $dusk", dusk > 0.2f && dusk < 0.8f)
        assertEquals(0f, CelestialRhythmMath.skyBlendForMinute(23 * 60), 0.01f)
    }

    @Test
    fun quietWindowDurationAndContainmentHandleOvernightAndDaytime() {
        assertEquals(8 * 60, CelestialRhythmMath.quietDurationMinutes(23 * 60, 7 * 60))
        assertTrue(CelestialRhythmMath.isMinuteInQuietWindow(23 * 60 + 30, 23 * 60, 7 * 60))
        assertTrue(CelestialRhythmMath.isMinuteInQuietWindow(3 * 60, 23 * 60, 7 * 60))
        assertFalse(CelestialRhythmMath.isMinuteInQuietWindow(12 * 60, 23 * 60, 7 * 60))
        assertFalse(CelestialRhythmMath.isMinuteInQuietWindow(7 * 60, 23 * 60, 7 * 60))

        // Same-day quiet window
        assertEquals(2 * 60, CelestialRhythmMath.quietDurationMinutes(13 * 60, 15 * 60))
        assertTrue(CelestialRhythmMath.isMinuteInQuietWindow(14 * 60, 13 * 60, 15 * 60))
        assertFalse(CelestialRhythmMath.isMinuteInQuietWindow(16 * 60, 13 * 60, 15 * 60))

        // Equal start/end means inactive
        assertFalse(CelestialRhythmMath.isMinuteInQuietWindow(12 * 60, 8 * 60, 8 * 60))
    }

    @Test
    fun scheduleRoundTripPreservesNonDowntimeBlocksAndAppliesHorizonRhythm() {
        val focusBlock =
            LocalRoutineBlock(
                id = "focus",
                kind = RoutineWindowKind.FOCUS,
                zone = VipiTownZone.WORK,
                vibe = VipiTownVibe.FOCUS,
                days = WeekdayMask.WEEKDAYS,
                startMin = 9 * 60,
                endMin = 12 * 60,
            )
        val pause =
            LocalRoutineException(
                kind = LocalRoutineExceptionKind.PAUSE_ROUTINE,
                zone = VipiTownZone.HOME,
                vibe = VipiTownVibe.AROUND,
                expiresAtMs = 1_900_000_000_000L,
            )
        val built =
            CelestialRhythmMath.buildRoutineSchedule(
                existingBlocks = listOf(focusBlock),
                sleepStartMin = 22 * 60 + 45,
                wakeMin = 6 * 60 + 30,
                downtimeEnabled = true,
                shareRoutineHint = false,
                serverQuietWindowEnabled = true,
                exception = pause,
                tz = "America/New_York",
            )
        assertEquals("America/New_York", built.tz)
        assertFalse(built.shareRoutineHint)
        assertTrue(built.serverQuietWindowEnabled)
        assertEquals(pause, built.exception)
        assertEquals(2, built.blocks.size)
        assertNotNull(built.blocks.firstOrNull { it.kind == RoutineWindowKind.FOCUS })
        val downtime = built.blocks.first { it.kind == RoutineWindowKind.DOWNTIME }
        assertEquals(22 * 60 + 45, downtime.startMin)
        assertEquals(6 * 60 + 30, downtime.endMin)

        // Hydrate into wizard state and round-trip back
        val baseHorizon = MeHorizonRhythmConfig(slowerWeekends = false, gentleFriendChimes = false)
        val state = EtiquetteWizardState()
        state.hydrate(schedule = built, urgentKnock = true, horizonRhythm = baseHorizon)
        assertTrue(state.loaded)
        assertEquals(22 * 60 + 45, state.sleepMin)
        assertEquals(6 * 60 + 30, state.wakeMin)
        assertTrue(state.urgentKnockEnabled)
        assertFalse(state.slowerWeekends)
        assertFalse(state.gentleFriendChimes)

        state.wakeMin = 7 * 60 + 15
        state.sleepMin = 23 * 60 + 30
        state.slowerWeekends = true
        state.gentleFriendChimes = true
        val reBuilt = state.toSchedule("America/New_York")
        val updatedDt = reBuilt.blocks.first { it.kind == RoutineWindowKind.DOWNTIME }
        assertEquals(23 * 60 + 30, updatedDt.startMin)
        assertEquals(7 * 60 + 15, updatedDt.endMin)

        val projectedHorizon =
            CelestialRhythmMath.applyToHorizonRhythm(
                base = baseHorizon,
                wakeMin = state.wakeMin,
                sleepMin = state.sleepMin,
                slowerWeekends = state.slowerWeekends,
                gentleFriendChimes = state.gentleFriendChimes,
            )
        assertEquals(7 * 60 + 15, projectedHorizon.wakeMinuteOfDay)
        assertEquals(23 * 60 + 30, projectedHorizon.sleepStartMinute)
        assertTrue(projectedHorizon.slowerWeekends)
        assertTrue(projectedHorizon.gentleFriendChimes)
    }

    @Test
    fun formatMinuteProducesReadableClockStrings() {
        assertEquals("07:15", CelestialRhythmMath.formatMinute(7 * 60 + 15, Locale.US, true))
        assertEquals("7:15 AM", CelestialRhythmMath.formatMinute(7 * 60 + 15, Locale.US, false))
        assertEquals("11:30 PM", CelestialRhythmMath.formatMinute(23 * 60 + 30, Locale.US, false))
    }

    @Test
    fun celestialArcDragClampsRightEdgeTo1425AndMirrorsRtlWithoutWrapping() {
        // Dragging to/beyond right edge must stay at 1425 (23:45), never wrap back to 0 (midnight)
        assertEquals(
            CelestialRhythmMath.MAX_ARC_DRAG_MIN,
            CelestialRhythmMath.snapMinuteClamped(1440, stepMinutes = 15),
        )
        assertEquals(
            CelestialRhythmMath.MAX_ARC_DRAG_MIN,
            CelestialRhythmMath.snapMinuteClamped(1439, stepMinutes = 15),
        )
        assertEquals(
            CelestialRhythmMath.MAX_ARC_DRAG_MIN,
            CelestialRhythmMath.snapMinuteClamped(1432, stepMinutes = 15),
        )
        assertEquals(0, CelestialRhythmMath.snapMinuteClamped(-20, stepMinutes = 15))
        assertEquals(720, CelestialRhythmMath.snapMinuteClamped(722, stepMinutes = 15))

        // Ellipse-normalized RTL mirroring flips horizontal drag direction cleanly
        assertEquals(0f, CelestialRhythmMath.arcFractionFromOffset(1f, 0f, isRtl = true), 0.01f)
        assertEquals(1f, CelestialRhythmMath.arcFractionFromOffset(-1f, 0f, isRtl = true), 0.01f)
        assertEquals(0.5f, CelestialRhythmMath.arcFractionFromOffset(0f, -1f, isRtl = true), 0.01f)
        val ltr = CelestialRhythmMath.arcFractionFromOffset(0.7f, -0.7f, isRtl = false)
        val rtl = CelestialRhythmMath.arcFractionFromOffset(-0.7f, -0.7f, isRtl = true)
        assertEquals(ltr, rtl, 0.001f)
    }

    @Test
    fun inviteLinkAppendsUrlEncodedFromFragmentCleanly() {
        val url =
            FriendInvitationLink.appendInviterFragment(
                "https://api.mambovipi.app/invite/join/abc123",
                "Maya Lin",
            )
        assertTrue("Expected #from= fragment in $url", url.contains("#from=Maya%20Lin"))
    }
}
