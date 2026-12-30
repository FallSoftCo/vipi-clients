package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonForegroundBuildingPainter
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonSolarVisibilityPolicy
import co.fallsoft.vipi.horizon.HorizonTimezoneStop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit regression suite covering Checkpoint 4 Floor `+1` Postcards visual bugs:
 * - Single-time pill formatting (never duplicates `"Lauterbrunnen · 01:12 · 15:15"`),
 * - Full long-city postmark layout (never clips `"LAUTERBRUNNEN"` to `"LAUTERB"`),
 * - Non-overlapping promenade friend-pill vs speech-tail vertical geometry,
 * - Dark/dusk/multi-timezone status-bar polarity (`isDarkHorizonSky`),
 * - Solar band visibility (never paints the daytime sun disk inside a night peer's sky band),
 * - Widened cosine-feathered multi-biome slice transitions & night sky-glow suppression.
 */
class Checkpoint4Floor1PostcardsUnitTest {

    @Test
    fun singleTimeFormattingStripsEmbeddedClockAndNeverDuplicatesTime() {
        assertEquals(
            "Lauterbrunnen · 15:15",
            Floor1ChromePolicy.formatSinglePlaceAndClock("Lauterbrunnen · 01:12", 15 * 60 + 15),
        )
        assertEquals(
            "San Francisco · 18:30",
            Floor1ChromePolicy.formatSinglePlaceAndClock("San Francisco, 09:05", 18 * 60 + 30),
        )
        assertEquals(
            "Tokyo · 07:05",
            Floor1ChromePolicy.formatSinglePlaceAndClock("Tokyo", 7 * 60 + 5),
        )
        assertEquals(
            "Williamsburg · 00:05",
            Floor1ChromePolicy.formatSinglePlaceAndClock("Williamsburg 23:45", 5),
        )
        assertEquals(
            "Lauterbrunnen",
            Floor1ChromePolicy.stripEmbeddedClock("Lauterbrunnen · 01:12"),
        )
        assertEquals("Horizon", Floor1ChromePolicy.stripEmbeddedClock("01:12"))

        val parsed = SkeuomorphicPostcardGeometry.parsePostmark("Lauterbrunnen · 01:12 · 15:15")
        assertEquals("LAUTERBRUNNEN", parsed.city)
        assertEquals("01:12", parsed.localTime)
        assertEquals("LAUTERBRUNNEN · 01:12", parsed.stampDisplayLine)
    }

    @Test
    fun postmarkCityLayoutNeverClipsLongOrMultiWordCityNames() {
        val lauter = SkeuomorphicPostcardGeometry.layoutPostmarkCity("LAUTERBRUNNEN")
        assertEquals(listOf("LAUTERBRUNNEN"), lauter.lines)
        val estimatedLauterWidthDp =
            lauter.lines.single().length * (lauter.fontSizeSp * 0.60f + lauter.letterSpacingSp)
        assertTrue(
            "LAUTERBRUNNEN must fit cleanly inside the 50dp postmark inner label band, got $estimatedLauterWidthDp dp",
            estimatedLauterWidthDp <= 50f,
        )

        val sf = SkeuomorphicPostcardGeometry.layoutPostmarkCity("SAN FRANCISCO")
        assertEquals(listOf("SAN", "FRANCISCO"), sf.lines)
        assertFalse(sf.lines.joinToString(" ").contains("FRANCISC..."))

        val tokyo = SkeuomorphicPostcardGeometry.layoutPostmarkCity("TOKYO")
        assertEquals(listOf("TOKYO"), tokyo.lines)
        assertEquals(6.4f, tokyo.fontSizeSp, 0.01f)
    }

    @Test
    fun promenadeFriendPillClearsSpeechTailOnStandardAndCompactPhones() {
        val cases =
            listOf(
                Triple("360x780 compact MomentCard", 780f, 398f),
                Triple("390x844 standard MomentCard", 844f, 412f),
                Triple("412x915 Pixel 6 MomentCard", 915f, 418f),
                Triple("412x915 Pixel 6 StatusNoteCard", 915f, 310f),
            )
        for ((label, fullHeightPt, dockHeightWithoutTetherPt) in cases) {
            val stageHeightPt = Floor1ChromePolicy.resolveStageHeightPt(fullHeightPt)
            val pillBottomY = Floor1ChromePolicy.computePromenadePillBottomYPt(stageHeightPt)
            val bottomInsetPt = 24f + 14f
            val tetherTopY =
                fullHeightPt -
                    bottomInsetPt -
                    dockHeightWithoutTetherPt -
                    Floor1ChromePolicy.TETHER_HEIGHT_PT
            assertTrue(
                "$label: friend pill bottom ($pillBottomY) must sit cleanly above speech-tail top ($tetherTopY)",
                pillBottomY + Floor1ChromePolicy.MIN_PILL_CLEARANCE_PT <= tetherTopY,
            )
        }
    }

    @Test
    fun statusBarPolarityTurnsLightIconsOnForDarkDuskNightAndMultiTimezoneSkies() {
        assertTrue(
            Floor1ChromePolicy.isDarkHorizonSky(
                darkTheme = true,
                singleSkyZenithArgb = 0xFFD7E5E3L,
                singleSkyPhase = HorizonSkyPhase.DAYLIGHT,
                timezoneStops = emptyList(),
                localMinuteOfDay = 15 * 60 + 15,
            )
        )
        assertTrue(
            Floor1ChromePolicy.isDarkHorizonSky(
                darkTheme = false,
                singleSkyZenithArgb = 0xFF8C5368L,
                singleSkyPhase = HorizonSkyPhase.GOLDEN_HOUR,
                timezoneStops = emptyList(),
                localMinuteOfDay = 18 * 60,
            )
        )
        assertTrue(
            Floor1ChromePolicy.isDarkHorizonSky(
                darkTheme = false,
                singleSkyZenithArgb = 0xFF281F31L,
                singleSkyPhase = HorizonSkyPhase.TWILIGHT,
                timezoneStops = emptyList(),
                localMinuteOfDay = 23 * 60,
            )
        )
        assertFalse(
            Floor1ChromePolicy.isDarkHorizonSky(
                darkTheme = false,
                singleSkyZenithArgb = 0xFFD7E5E3L,
                singleSkyPhase = HorizonSkyPhase.DAYLIGHT,
                timezoneStops = emptyList(),
                localMinuteOfDay = 12 * 60,
            )
        )
        // Multi-timezone panorama with NYC at 15:15 and Lauterbrunnen at 21:15 MUST report dark.
        val multiStops =
            HorizonForegroundBuildingPainter.centeredCyclicTimezoneStops(
                explicitStops = emptyList(),
                distinctPlaces =
                    listOf("us/nyc/brooklyn/williamsburg", "ch/bernese_oberland/lauterbrunnen"),
            )
        assertTrue(
            Floor1ChromePolicy.isDarkHorizonSky(
                darkTheme = false,
                singleSkyZenithArgb = 0xFFD7E5E3L,
                singleSkyPhase = HorizonSkyPhase.DAYLIGHT,
                timezoneStops = multiStops,
                localMinuteOfDay = 15 * 60 + 15,
            )
        )
    }

    @Test
    fun daytimeSunDiskIsSuppressedInsidePeerNightSkyBandAndSeamlessFeatherIsWidened() {
        val stops =
            listOf(
                HorizonTimezoneStop(0.25f, -300, "Williamsburg"), // 15:15 local
                HorizonTimezoneStop(0.75f, 60, "Lauterbrunnen"), // 21:15 local (night!)
            )
        // Lamp positioned at x=0.75 (inside Lauterbrunnen's night sky) must NOT draw a sun!
        assertFalse(
            HorizonSolarVisibilityPolicy.shouldRenderSunDisk(
                isMoonLamp = false,
                lampXPt = 309f,
                canvasWidthPt = 412f,
                timezoneStops = stops,
                localMinuteOfDay = 15 * 60 + 15,
                worldCircumferencePt = 412f,
            )
        )
        // Lamp positioned at x=0.25 (inside Williamsburg's afternoon sky) draws normally.
        assertTrue(
            HorizonSolarVisibilityPolicy.shouldRenderSunDisk(
                isMoonLamp = false,
                lampXPt = 103f,
                canvasWidthPt = 412f,
                timezoneStops = stops,
                localMinuteOfDay = 15 * 60 + 15,
                worldCircumferencePt = 412f,
            )
        )
        // Widened multi-biome overlap window and night sky-glow suppression.
        val slice = HorizonFlattenedWorldPainter.computeMultiBiomeSliceWindow(1, 2, 1000f)
        assertTrue(slice.hasLeftFeather)
        assertTrue((slice.fadeInEndPx - slice.fadeInStartPx) >= 160f)

        val sunbeam =
            HorizonPackPrimitive.Path(
                d = "M248.0,0.0L416.0,0.0L500.0,232.0L318.0,232.0Z",
                fillHex = null,
                gradient =
                    co.fallsoft.vipi.horizon.HorizonPackGradient(
                        isRadial = false,
                        x0 = 330f,
                        y0 = 0f,
                        x1 = 410f,
                        y1 = 232f,
                        radius = 0f,
                        stops =
                            listOf(
                                co.fallsoft.vipi.horizon.HorizonPackGradStop(0f, "#FFE6BA", 0.1f),
                                co.fallsoft.vipi.horizon.HorizonPackGradStop(1f, "#FFE6BA", 0f),
                            ),
                    ),
                alpha = 1f,
            )
        assertTrue(HorizonFlattenedWorldPainter.isNightSuppressedSkyGlow("sky_haze", sunbeam))
        assertFalse(HorizonFlattenedWorldPainter.isNightSuppressedSkyGlow("far_horizon", sunbeam))
    }
}
