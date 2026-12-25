package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonArchitectureCatalog
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonStructureId
import co.fallsoft.vipi.horizon.PromenadeFriendArchetype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests verifying all architectural artwork recipes, low sight-line promenade geometry,
 * strolling walk poses, twilight starfield rules, and Sanctuary glow dimming invariants.
 */
class HorizonArchitectureArtworkUnitTest {

    @Test
    fun allTenArchetypesHaveGroundedShadowsLightSpillAndCraftedRecipes() {
        for (id in HorizonStructureId.entries) {
            val recipe = HorizonArchitectureCatalog.recipeFor(id)
            assertEquals(id, recipe.structureId)
            assertTrue("Expected ground shadow for $id", recipe.hasGroundContactShadow)
            assertTrue("Expected light spill for $id", recipe.hasLightSpill)
            assertTrue(
                "Expected sanctuary glow dimming factor in (0.2..0.6) for $id",
                recipe.dimmedSanctuaryGlowFactor in 0.2f..0.6f,
            )
        }

        val cafe = HorizonArchitectureCatalog.recipeFor(HorizonStructureId.CAFE_BAKERY)
        assertTrue(cafe.hasAwningScallops)
        assertTrue(cafe.hasChimneySmoke)
        assertTrue(cafe.windowPaneCount >= 4)

        val park = HorizonArchitectureCatalog.recipeFor(HorizonStructureId.PARK)
        assertTrue(park.foliageClusterCount >= HorizonArchitectureCatalog.MIN_PARK_CANOPY_PUFFS)
        assertEquals(0, park.windowPaneCount)
    }

    @Test
    fun parkCanopyContainsMultiTierDappledPuffsNeverFlatLollipop() {
        val puffs = HorizonArchitectureCatalog.parkCanopyPuffs()
        assertTrue(puffs.size >= HorizonArchitectureCatalog.MIN_PARK_CANOPY_PUFFS)
        val tiers = puffs.map { it.tier }.toSet()
        assertEquals(setOf(0, 1, 2), tiers)
        assertTrue(
            "Both oak and birch canopies need sunlit tier-2 highlights",
            puffs.count { it.tier == 2 } >= 2,
        )
    }

    @Test
    fun awningScallopsSubdivideSpanWithoutGapsOrOverlaps() {
        val segs =
            HorizonArchitectureCatalog.awningScallopCenters(
                left = 10f,
                right = 110f,
                scallopCount = 5,
            )
        assertEquals(5, segs.size)
        assertEquals(10f, segs.first().first, 0.001f)
        assertEquals(110f, segs.last().second, 0.001f)
        for (i in 0 until segs.lastIndex) {
            assertEquals(segs[i].second, segs[i + 1].first, 0.001f)
        }
    }

    @Test
    fun atmosphereShowsStarsStrictlyInTwilightAndDawnAndRaysInSunPhases() {
        val daylight =
            HorizonArchitectureCatalog.atmosphereFor(
                HorizonSkyPhase.DAYLIGHT,
                darkTheme = false,
                aloneTimeActive = false,
            )
        assertTrue(daylight.stars.isEmpty())
        assertTrue(daylight.showSunRays)
        assertFalse(daylight.showMoonSparkles)

        val golden =
            HorizonArchitectureCatalog.atmosphereFor(
                HorizonSkyPhase.GOLDEN_HOUR,
                darkTheme = false,
                aloneTimeActive = false,
            )
        assertTrue(golden.stars.isEmpty())
        assertTrue(golden.showSunRays)
        assertTrue(golden.blooms.size >= 4)

        val twilight =
            HorizonArchitectureCatalog.atmosphereFor(
                HorizonSkyPhase.TWILIGHT,
                darkTheme = false,
                aloneTimeActive = false,
            )
        assertTrue(twilight.stars.size >= 8)
        assertFalse(twilight.showSunRays)
        assertTrue(twilight.showMoonSparkles)

        val dawn =
            HorizonArchitectureCatalog.atmosphereFor(
                HorizonSkyPhase.DAWN,
                darkTheme = false,
                aloneTimeActive = false,
            )
        assertTrue(dawn.stars.isNotEmpty())
        assertTrue(dawn.showSunRays)

        val sanctuary =
            HorizonArchitectureCatalog.atmosphereFor(
                HorizonSkyPhase.GOLDEN_HOUR,
                darkTheme = false,
                aloneTimeActive = true,
            )
        assertTrue(sanctuary.blooms.first().alpha < golden.blooms.first().alpha)
    }

    @Test
    fun windowGlowDimsCalmlyDuringAloneTimeSanctuary() {
        val normalWash =
            HorizonSceneGeometry.resolveSkyWash(
                17 * 60 + 30,
                darkTheme = false,
                aloneTimeActive = false,
                activeRitualWindow = false,
            )
        val sanctuaryWash =
            HorizonSceneGeometry.resolveSkyWash(
                17 * 60 + 30,
                darkTheme = false,
                aloneTimeActive = true,
                activeRitualWindow = false,
            )
        val cafe = HorizonArchitectureCatalog.recipeFor(HorizonStructureId.CAFE_BAKERY)
        val normalGlow = HorizonArchitectureCatalog.resolvedWindowGlowAlpha(1.0f, cafe, normalWash)
        val quietGlow =
            HorizonArchitectureCatalog.resolvedWindowGlowAlpha(1.0f, cafe, sanctuaryWash)
        assertTrue(
            "Expected sanctuary glow ($quietGlow) < normal ($normalGlow)",
            quietGlow < normalGlow * 0.6f,
        )
    }

    @Test
    fun promenadeMetricsUnfoldContinuouslyFromDenseGroundStripToExpandedParallax() {
        val resting =
            HorizonArchitectureCatalog.promenadeMetrics(canvasHeightPt = 116f, expandFraction = 0f)
        val expanded =
            HorizonArchitectureCatalog.promenadeMetrics(canvasHeightPt = 640f, expandFraction = 1f)
        assertTrue(
            "Resting sky fraction should pack ground promenade densely",
            resting.skyHeightFraction >= 0.78f,
        )
        assertTrue(
            "Expanded camera should open more sky space",
            expanded.skyHeightFraction < resting.skyHeightFraction,
        )
        assertTrue(
            "Buildings should scale up smoothly on unfold",
            expanded.buildingScaleMultiplier > resting.buildingScaleMultiplier,
        )
        assertTrue(
            "Characters should grow larger on unfold",
            expanded.characterHeightPt > resting.characterHeightPt * 2f,
        )
        assertEquals(2, resting.streetLampFracs.size)
        assertEquals(3, expanded.streetLampFracs.size)
    }

    @Test
    fun promenadeWalkPoseStrollsSmoothlyAndFreezesWhenReduceMotionEnabled() {
        val still =
            HorizonArchitectureCatalog.computeWalkPose(
                "maya",
                expandFraction = 1f,
                ambientPhase = 0.25f,
                reduceMotion = true,
            )
        assertEquals(0f, still.xOffsetPt, 0.001f)
        assertEquals(0f, still.bobYPt, 0.001f)
        assertEquals(0f, still.stridePhase, 0.001f)

        val movingA =
            HorizonArchitectureCatalog.computeWalkPose(
                "maya",
                expandFraction = 1f,
                ambientPhase = 0.12f,
                reduceMotion = false,
            )
        val movingB =
            HorizonArchitectureCatalog.computeWalkPose(
                "maya",
                expandFraction = 1f,
                ambientPhase = 0.62f,
                reduceMotion = false,
            )
        assertTrue(
            "Expected friend to stroll horizontally over time",
            movingA.xOffsetPt != movingB.xOffsetPt,
        )
        assertTrue("Expected negative upward walking bob", movingA.bobYPt <= 0f)
    }

    @Test
    fun promenadeFriendArchetypeCyclesFourAnimalsSafely() {
        assertEquals(PromenadeFriendArchetype.FOX, PromenadeFriendArchetype.fromSlot(0))
        assertEquals(PromenadeFriendArchetype.BEAR, PromenadeFriendArchetype.fromSlot(1))
        assertEquals(PromenadeFriendArchetype.CAT, PromenadeFriendArchetype.fromSlot(2))
        assertEquals(PromenadeFriendArchetype.OWL, PromenadeFriendArchetype.fromSlot(3))
        assertEquals(PromenadeFriendArchetype.FOX, PromenadeFriendArchetype.fromSlot(4))
        assertEquals(PromenadeFriendArchetype.OWL, PromenadeFriendArchetype.fromSlot(-1))
    }
}
