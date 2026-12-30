package co.fallsoft.vipi.broadcasts

import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.horizon.DiegeticRitualObjectKind
import co.fallsoft.vipi.horizon.DiegeticRitualTimeOfDay
import co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 6 verification suite covering:
 * 1. Complete removal of `Floor0ContextualRitualStrip` corporate text banners and
 *    `DailyRitualModalSheet` modal drawers across Floors `0`, `+0.5`, and `+1`.
 * 2. Diegetic Horizon ritual object time-of-day mapping (dawn / day / dusk / night), cross-midnight
 *    moment keys, lamp collision avoidance, circular hit-testing, once-per-window publish gating,
 *    and persisted `BroadcastsLocalStore` completion toggle + erasure cleanup.
 * 3. Skeuomorphic illustrated postcard geometry (perforated stamp notches, circular postmark
 *    city/time parsing, wavy cancellation lines, deterministic cotton fibers, Light/Dark stationery
 *    contrast) and strictly zero public aggregate reaction counts.
 */
class Step6DiegeticRitualAndPostcardUnitTest {

    @Test
    fun ritualModalSheetAndTextBannerStripAreRemovedFromProductionSources() {
        val repoAndroid = findAndroidRootDir()
        assertFalse(
            "Floor0ContextualRitualStrip.kt must be deleted",
            File(
                    repoAndroid,
                    "app/src/main/java/co/fallsoft/vipi/broadcasts/Floor0ContextualRitualStrip.kt",
                )
                .exists(),
        )
        val checkedFiles =
            listOf(
                "app/src/main/java/co/fallsoft/vipi/broadcasts/DailyRitualCanvas.kt",
                "app/src/main/java/co/fallsoft/vipi/broadcasts/Floor1BroadcastsScreen.kt",
                "app/src/main/java/co/fallsoft/vipi/broadcasts/Floor1BroadcastsCards.kt",
                "app/src/main/java/co/fallsoft/vipi/broadcasts/ParticipantChatHorizonBanner.kt",
                "app/src/main/java/co/fallsoft/vipi/app/SpatialShellRoot.kt",
            )
        for (rel in checkedFiles) {
            val file = File(repoAndroid, rel)
            assertTrue("Missing expected source $rel", file.isFile)
            val content = file.readText(Charsets.UTF_8)
            assertFalse(
                "$rel must not use ModalBottomSheet for Daily Rituals",
                content.contains("DailyRitualModalSheet"),
            )
            assertFalse(
                "$rel must not mount Floor0ContextualRitualStrip",
                content.contains("Floor0ContextualRitualStrip"),
            )
            assertFalse(
                "$rel must not contain corporate 'Light a lantern' text banner copy",
                content.contains("Light a lantern", ignoreCase = true),
            )
        }
        val dailyCanvas =
            File(
                    repoAndroid,
                    "app/src/main/java/co/fallsoft/vipi/broadcasts/DailyRitualCanvas.kt",
                )
                .readText(Charsets.UTF_8)
        assertFalse(
            "DailyRitualCanvas.kt must not import ModalBottomSheet",
            dailyCanvas.contains("ModalBottomSheet"),
        )
    }

    @Test
    fun diegeticObjectMappingCoversDawnDayDuskNightAndCrossMidnightBuckets() {
        assertEquals(
            DiegeticRitualTimeOfDay.DAWN,
            HorizonDiegeticRitualPolicy.timeOfDayForMinute(420),
        )
        assertEquals(
            DiegeticRitualObjectKind.RISING_SUN_KETTLE,
            HorizonDiegeticRitualPolicy.objectKindForTimeOfDay(DiegeticRitualTimeOfDay.DAWN),
        )
        assertEquals(
            "sunrise_bloom",
            HorizonDiegeticRitualPolicy.sceneIdFor(DiegeticRitualTimeOfDay.DAWN),
        )
        assertEquals(
            "morning",
            HorizonDiegeticRitualPolicy.ritualKindWireFor(DiegeticRitualTimeOfDay.DAWN),
        )

        assertEquals(
            DiegeticRitualTimeOfDay.DAY,
            HorizonDiegeticRitualPolicy.timeOfDayForMinute(840),
        )
        assertEquals(
            DiegeticRitualObjectKind.WIND_CHIME_KITE,
            HorizonDiegeticRitualPolicy.objectKindForTimeOfDay(DiegeticRitualTimeOfDay.DAY),
        )
        assertEquals(
            "gentle_rain",
            HorizonDiegeticRitualPolicy.sceneIdFor(DiegeticRitualTimeOfDay.DAY),
        )

        assertEquals(
            DiegeticRitualTimeOfDay.DUSK,
            HorizonDiegeticRitualPolicy.timeOfDayForMinute(1_080),
        )
        assertEquals(
            DiegeticRitualObjectKind.PAPER_LANTERN,
            HorizonDiegeticRitualPolicy.objectKindForTimeOfDay(DiegeticRitualTimeOfDay.DUSK),
        )
        assertEquals(
            "paper_lanterns",
            HorizonDiegeticRitualPolicy.sceneIdFor(DiegeticRitualTimeOfDay.DUSK),
        )

        assertEquals(
            DiegeticRitualTimeOfDay.NIGHT,
            HorizonDiegeticRitualPolicy.timeOfDayForMinute(1_260),
        )
        assertEquals(
            DiegeticRitualTimeOfDay.NIGHT,
            HorizonDiegeticRitualPolicy.timeOfDayForMinute(90),
        )
        assertEquals(
            "goodnight",
            HorizonDiegeticRitualPolicy.ritualKindWireFor(DiegeticRitualTimeOfDay.NIGHT),
        )

        val eveningKey = HorizonDiegeticRitualPolicy.momentKeyFor("2026-12-29", 21 * 60)
        val afterMidnightKey = HorizonDiegeticRitualPolicy.momentKeyFor("2026-12-30", 1 * 60 + 30)
        assertEquals("2026-12-29:goodnight_lantern", eveningKey)
        assertEquals(eveningKey, afterMidnightKey)
        assertEquals(
            "2026-12-30:morning_sunrise",
            HorizonDiegeticRitualPolicy.momentKeyFor("2026-12-30", 7 * 60),
        )
    }

    @Test
    fun diegeticObjectHitTestingAvoidsLampEnforces48dpTargetAndGatesDuplicatePublishes() {
        val layoutLtr =
            HorizonDiegeticRitualPolicy.resolveObjectLayout(
                localMinuteOfDay = 21 * 60,
                canvasWidthPt = 390f,
                canvasHeightPt = 160f,
                expandFraction = 0.2f,
                isRtl = false,
                isLit = false,
                lampCenterXPt = 304f, // collides with primary right pocket (~304pt)
            )
        assertTrue(
            "Object must shift away from solar lamp to avoid collision",
            abs(layoutLtr.centerXPt - 304f) >= 100f,
        )
        assertTrue(
            "Hit target radius must be >= 24pt (48dp diameter)",
            layoutLtr.hitRadiusPt >= HorizonDiegeticRitualPolicy.MIN_HIT_RADIUS_PT,
        )
        assertTrue(
            HorizonDiegeticRitualPolicy.hitTest(layoutLtr, layoutLtr.centerXPt, layoutLtr.centerYPt)
        )
        assertTrue(
            HorizonDiegeticRitualPolicy.hitTest(
                layoutLtr,
                layoutLtr.centerXPt + layoutLtr.hitRadiusPt - 1f,
                layoutLtr.centerYPt,
            )
        )
        assertFalse(
            HorizonDiegeticRitualPolicy.hitTest(
                layoutLtr,
                layoutLtr.centerXPt + layoutLtr.hitRadiusPt + 2f,
                layoutLtr.centerYPt,
            )
        )
        assertFalse(HorizonDiegeticRitualPolicy.hitTest(layoutLtr, Float.NaN, layoutLtr.centerYPt))
        assertFalse(
            HorizonDiegeticRitualPolicy.hitTest(
                layoutLtr,
                layoutLtr.centerXPt,
                Float.POSITIVE_INFINITY,
            )
        )

        // First tap lights and publishes once; tapping off dims locally without publishing;
        // re-lighting an already-published window glows locally without spamming friends.
        val firstLit =
            HorizonDiegeticRitualPolicy.toggleActivation(
                currentlyLit = false,
                alreadyPublishedForWindow = false,
                localDateIso = "2026-12-29",
                localMinuteOfDay = 21 * 60,
            )
        assertTrue(firstLit.nextLit)
        assertTrue(firstLit.shouldPublish)

        val dim =
            HorizonDiegeticRitualPolicy.toggleActivation(
                currentlyLit = true,
                alreadyPublishedForWindow = true,
                localDateIso = "2026-12-29",
                localMinuteOfDay = 21 * 60,
            )
        assertFalse(dim.nextLit)
        assertFalse(dim.shouldPublish)

        val relit =
            HorizonDiegeticRitualPolicy.toggleActivation(
                currentlyLit = false,
                alreadyPublishedForWindow = true,
                localDateIso = "2026-12-29",
                localMinuteOfDay = 21 * 60,
            )
        assertTrue(relit.nextLit)
        assertFalse(relit.shouldPublish)
    }

    @Test
    fun broadcastsLocalStorePersistsDiegeticCompletionToggleAndWipesOnAccountErasure() {
        val tempRoot = Files.createTempDirectory("vipi-step6-ritual-store").toFile()
        try {
            val key = "2026-12-29:goodnight_lantern"
            val store =
                BroadcastsLocalStore(
                    noBackupFilesDir = tempRoot,
                    prefs = null,
                    selfUserId = "self-1",
                    zoneIdProvider = { ZoneId.of("UTC") },
                )
            assertFalse(store.isRitualWindowCompleted(key))
            assertTrue(store.toggleRitualWindowCompleted(key))
            assertTrue(store.isRitualWindowCompleted(key))
            store.flushPendingWrites()

            val reloaded =
                BroadcastsLocalStore(
                    noBackupFilesDir = tempRoot,
                    prefs = null,
                    selfUserId = "self-1",
                    zoneIdProvider = { ZoneId.of("UTC") },
                )
            assertTrue(reloaded.isRitualWindowCompleted(key))
            assertFalse(reloaded.toggleRitualWindowCompleted(key))
            assertFalse(reloaded.isRitualWindowCompleted(key))

            reloaded.markRitualWindowCompleted(key)
            reloaded.flushPendingWrites()
            BroadcastsLocalStore.clearForAccountDeletion(tempRoot, null)
            assertFalse(store.isRitualWindowCompleted(key))
            assertFalse(reloaded.isRitualWindowCompleted(key))
            assertFalse(File(tempRoot, "broadcasts/ritual-completion.json").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun skeuomorphicPostcardGeometryStampPostmarkAndFibersAreDeterministicAndLightDarkSafe() {
        val tokyo = SkeuomorphicPostcardGeometry.parsePostmark("Tokyo · 14:20")
        assertEquals("TOKYO", tokyo.city)
        assertEquals("14:20", tokyo.localTime)
        assertEquals("TOKYO · 14:20", tokyo.stampDisplayLine)

        val fallback = SkeuomorphicPostcardGeometry.parsePostmark("Kyoto", fallbackClock = "22:15")
        assertEquals("KYOTO", fallback.city)
        assertEquals("22:15", fallback.localTime)

        val notches = SkeuomorphicPostcardGeometry.computeStampNotchCenters(52f, 62f, pitch = 8f)
        assertTrue("Expected scalloped stamp notches on all 4 edges", notches.size >= 16)
        assertTrue(notches.any { it.second == 0f })
        assertTrue(notches.any { it.second == 62f })
        assertTrue(notches.any { it.first == 0f })
        assertTrue(notches.any { it.first == 52f })
        assertTrue(
            SkeuomorphicPostcardGeometry.computeStampNotchCenters(Float.NaN, 40f, 8f).isEmpty()
        )

        val waves =
            SkeuomorphicPostcardGeometry.computeCancellationWaves(
                startX = 44f,
                startY = 18f,
                width = 48f,
                lineCount = 4,
            )
        assertEquals(4, waves.size)
        assertTrue(waves.all { it.size == 19 })
        assertTrue(waves.first().first().first == 44f)
        assertTrue(waves.first().last().first == 92f)

        val fibersA = SkeuomorphicPostcardGeometry.computeCottonFibers("card-alpha")
        val fibersA2 = SkeuomorphicPostcardGeometry.computeCottonFibers("card-alpha")
        val fibersB = SkeuomorphicPostcardGeometry.computeCottonFibers("card-beta")
        assertEquals(fibersA, fibersA2)
        assertNotEquals(fibersA, fibersB)
        assertTrue(
            fibersA.all { (p0, p1) ->
                p0.first in 0f..1f &&
                    p0.second in 0f..1f &&
                    p1.first in 0f..1f &&
                    p1.second in 0f..1f
            }
        )

        val light = SkeuomorphicPostcardGeometry.paletteFor(isDark = false)
        val dark = SkeuomorphicPostcardGeometry.paletteFor(isDark = true)
        assertTrue("Light stationery must be warm ivory paper", light.paperTop.luminance() > 0.85f)
        assertTrue("Light stationery sepia ink must be dark", light.ink.luminance() < 0.06f)
        assertTrue("Dark stationery must be cozy dark parchment", dark.paperTop.luminance() < 0.06f)
        assertTrue("Dark stationery cream ink must be bright", dark.ink.luminance() > 0.82f)
    }

    @Test
    fun postcardReactionsAreStrictlyPrivateWithZeroPublicAggregateCounts() {
        var state = PostcardPrivateReactionState()
        assertFalse(state.publicCountsVisible)
        assertNull(state.selectedGlyph)

        state = state.toggle("♥")
        assertEquals("♥", state.selectedGlyph)
        assertFalse(state.publicCountsVisible)

        state = state.toggle("unknown-glyph")
        assertEquals("♥", state.selectedGlyph)

        state = state.toggle("♥")
        assertNull(state.selectedGlyph)

        val repoAndroid = findAndroidRootDir()
        val cardsSource =
            File(
                    repoAndroid,
                    "app/src/main/java/co/fallsoft/vipi/broadcasts/Floor1BroadcastsCards.kt",
                )
                .readText(Charsets.UTF_8)
        assertFalse(
            "Floor1BroadcastsCards.kt must never render public reaction counts",
            cardsSource.contains("reactionCount", ignoreCase = true),
        )
        assertFalse(
            "Floor1BroadcastsCards.kt must never reference ❤️ 3 style counts",
            Regex("""[♥❤🔥☕🏮]\s*\d""").containsMatchIn(cardsSource),
        )
        assertTrue(cardsSource.contains("PostcardPrivateReactionState"))
        assertTrue(cardsSource.contains("SkeuomorphicPostcardSurface"))
        assertTrue(cardsSource.contains("PostcardStampAndPostmark"))

        // Authentic physical vintage airmail postcard invariants (#47).
        assertTrue(
            "Physical cardstock corner radius must stay sharp (<= 3.dp)",
            SkeuomorphicPostcardGeometry.CARD_CORNER_RADIUS_DP <= 3f,
        )
        val tiltA = SkeuomorphicPostcardGeometry.resolveOrganicTiltDegrees("card-alpha")
        val tiltA2 = SkeuomorphicPostcardGeometry.resolveOrganicTiltDegrees("card-alpha")
        assertEquals(tiltA, tiltA2, 0.0001f)
        assertTrue(
            "Resting postcard tilt must stay subtle and non-zero",
            kotlin.math.abs(tiltA) in 0.1f..SkeuomorphicPostcardGeometry.MAX_ORGANIC_TILT_DEGREES,
        )
        assertTrue(SkeuomorphicPostcardGeometry.computeAirmailStripeCount(400f, 300f, 14f) >= 20)

        val chromeSource =
            File(
                    repoAndroid,
                    "app/src/main/java/co/fallsoft/vipi/broadcasts/SkeuomorphicPostcardChrome.kt",
                )
                .readText(Charsets.UTF_8)
        assertTrue(chromeSource.contains("airmailCrimson"))
        assertTrue(chromeSource.contains("airmailIndigo"))
        assertTrue(chromeSource.contains("paperBevelHighlight"))
        assertTrue(chromeSource.contains("paperThicknessEdge"))
        assertFalse(
            "SkeuomorphicPostcardChrome must not use rounded SaaS card corners",
            Regex("""RoundedCornerShape\((?:10|16|20|24)\.dp\)""").containsMatchIn(chromeSource),
        )
        assertFalse(
            "Floor1BroadcastsCards must remove corporate FROM micro-label",
            cardsSource.contains("""text = "FROM""""),
        )
        assertFalse(
            "Floor1BroadcastsCards must not use pill-shaped reply textbox",
            cardsSource.contains("RoundedCornerShape(999.dp)"),
        )
        assertTrue(cardsSource.contains("""text = "POST CARD""""))
        assertTrue(cardsSource.contains("postcard-vertical-divider"))
        assertTrue(cardsSource.contains("postcard-ruled-reply-line"))
    }

    private fun findAndroidRootDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            if (File(dir, "app/src/main/java/co/fallsoft/vipi").isDirectory) return dir
            if (File(dir, "android/app/src/main/java/co/fallsoft/vipi").isDirectory) {
                return File(dir, "android")
            }
            dir = dir.parentFile
        }
        return File("android")
    }
}
