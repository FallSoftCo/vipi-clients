package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeEveningAnchor
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeMorningVibe
import co.fallsoft.vipi.mebot.MeRoutineSlotKind
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonForegroundBuildingPlannerTest {
    @Test
    fun dignifiedWidthsStayReadableEvenWithTenLotsAndClearHeadroom() {
        val tenSlots =
            listOf(
                HorizonActiveBuildingSlot(
                    slotId = "self",
                    explicitBuildingId = "home_craftsman_bungalow",
                    placeId = "us/nyc/brooklyn/williamsburg",
                    isSelf = true,
                )
            ) +
                (1..9).map { i ->
                    HorizonActiveBuildingSlot(
                        slotId = "peer_$i",
                        structureWire = if (i % 2 == 0) "cafe_bakery" else "library",
                        placeId =
                            when (i % 3) {
                                0 -> "us/nyc/brooklyn/williamsburg"
                                1 -> "jp/kyoto/higashiyama/gion"
                                else -> "gb/london"
                            },
                        occupantPeerIds = listOf("peer-$i"),
                    )
                }

        // Floor +0.5/+1 expanded: every building keeps dignified ~118-132pt width (NEVER squeezed
        // onto 1 screen!)
        val expanded =
            HorizonForegroundBuildingPlanner.plan(
                HorizonForegroundBuildingInput(
                    canvasWidthPt = 390f,
                    canvasHeightPt = 480f,
                    promenadeFootYPt = 408f,
                    characterHeightPt = 64f,
                    expandFraction = 1f,
                    primaryLocalMinuteOfDay = 1080,
                    primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                    reservesTopBroadcastBand = true,
                    slots = tenSlots,
                )
            )
        assertEquals(10, expanded.totalLotCount)
        assertTrue(
            "10 dignified lots must span well beyond a single 390pt viewport: circ=${expanded.worldCircumferencePt}",
            expanded.worldCircumferencePt > 900f,
        )
        assertTrue(expanded.placements.isNotEmpty())
        for (p in expanded.placements) {
            assertEquals("Must sit flush on promenadeFootYPt", 408f, p.baselineYPt, 0.01f)
            assertEquals(p.baselineYPt - p.visualHeightPt, p.topYPt, 0.01f)
            assertTrue("Top Y ${p.topYPt} must clear broadcast band", p.topYPt >= 136f)
            assertTrue(
                "Expanded width must be dignified (~118-132pt), got ${p.targetWidthPt}",
                p.targetWidthPt in 118f..132f,
            )
        }
        assertNotNull(expanded.selfPlacement)

        // Floor 0 / slim Chat Horizon (92pt): buildings stay readable & never clip above sky margin
        val slim92 =
            HorizonForegroundBuildingPlanner.plan(
                HorizonForegroundBuildingInput(
                    canvasWidthPt = 390f,
                    canvasHeightPt = 92f,
                    promenadeFootYPt = 76f,
                    characterHeightPt = 34f,
                    expandFraction = 0f,
                    primaryLocalMinuteOfDay = 540,
                    primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                    slots = tenSlots,
                )
            )
        assertTrue(slim92.placements.isNotEmpty())
        for (p in slim92.placements) {
            assertEquals(76f, p.baselineYPt, 0.01f)
            assertTrue("Slim roof topY=${p.topYPt} must stay >= 5pt", p.topYPt >= 5f)
            assertTrue(
                "Slim width must stay readable (>= 64pt), got ${p.targetWidthPt}",
                p.targetWidthPt >= 64f,
            )
        }
    }

    @Test
    fun seamless360WrapAroundPanWrapsBothPositiveAndNegativeOffsetsWithoutSeamJump() {
        val slots =
            listOf(
                HorizonActiveBuildingSlot(
                    slotId = "self",
                    explicitBuildingId = "home_parisian_haussmann_flat",
                    placeId = "fr/paris",
                    isSelf = true,
                ),
                HorizonActiveBuildingSlot(
                    slotId = "a",
                    structureWire = "cafe_bakery",
                    placeId = "gb/london",
                    occupantPeerIds = listOf("peer-a"),
                ),
                HorizonActiveBuildingSlot(
                    slotId = "b",
                    structureWire = "library",
                    placeId = "jp/kyoto/higashiyama/gion",
                    occupantPeerIds = listOf("peer-b"),
                ),
                HorizonActiveBuildingSlot(
                    slotId = "c",
                    structureWire = "park",
                    placeId = "us/nyc/brooklyn/williamsburg",
                    occupantPeerIds = listOf("peer-c"),
                ),
                HorizonActiveBuildingSlot(
                    slotId = "d",
                    structureWire = "office",
                    placeId = "mx/cdmx/roma_norte",
                    occupantPeerIds = listOf("peer-d"),
                ),
            )
        val baseInput =
            HorizonForegroundBuildingInput(
                canvasWidthPt = 390f,
                canvasHeightPt = 320f,
                promenadeFootYPt = 272f,
                characterHeightPt = 58f,
                expandFraction = 1f,
                primaryLocalMinuteOfDay = 960,
                primaryPlaceId = "fr/paris",
                panOffsetPt = 0f,
                sessionSeed = 42L,
                slots = slots,
            )
        val atZero = HorizonForegroundBuildingPlanner.plan(baseInput)
        val circ = atZero.worldCircumferencePt
        assertTrue(circ > 500f)

        val atFullLoop = HorizonForegroundBuildingPlanner.plan(baseInput.copy(panOffsetPt = circ))
        assertEquals(0f, atFullLoop.wrappedPanOffsetPt, 0.05f)
        assertEquals(
            atZero.placements.map { it.slotId },
            atFullLoop.placements.map { it.slotId },
        )
        atZero.placements.zip(atFullLoop.placements).forEach { (p0, p1) ->
            assertEquals(
                "Full 360 loop must align identically for ${p0.slotId}",
                p0.centerXPt,
                p1.centerXPt,
                0.05f,
            )
        }

        // Negative pan wraps seamlessly past zero to the last lot
        val negPan = -48f
        val atNeg = HorizonForegroundBuildingPlanner.plan(baseInput.copy(panOffsetPt = negPan))
        assertEquals(circ - 48f, atNeg.wrappedPanOffsetPt, 0.05f)
        val atEquivalentPos =
            HorizonForegroundBuildingPlanner.plan(baseInput.copy(panOffsetPt = circ - 48f))
        assertEquals(
            atNeg.placements.map { it.slotId to it.centerXPt },
            atEquivalentPos.placements.map { it.slotId to it.centerXPt },
        )
        assertEquals(42f, HorizonForegroundBuildingPlanner.positiveMod(-358f, 400f), 0.001f)
    }

    @Test
    fun unrankedDeterministicOrderingGroupsColocatedFriendsAndShufflesBySeed() {
        val rawSlots =
            listOf(
                HorizonActiveBuildingSlot(
                    slotId = "self",
                    placeId = "us/nyc/brooklyn/williamsburg",
                    isSelf = true,
                ),
                HorizonActiveBuildingSlot(slotId = "p1", placeId = "jp/kyoto/higashiyama/gion"),
                HorizonActiveBuildingSlot(slotId = "p2", placeId = "gb/london"),
                HorizonActiveBuildingSlot(slotId = "p3", placeId = "jp/kyoto/higashiyama/gion"),
                HorizonActiveBuildingSlot(slotId = "p4", placeId = "mx/cdmx/roma_norte"),
                HorizonActiveBuildingSlot(slotId = "p5", placeId = "fr/paris"),
                HorizonActiveBuildingSlot(slotId = "p6", placeId = "us/nyc/brooklyn/williamsburg"),
                HorizonActiveBuildingSlot(slotId = "p7", placeId = "kr/seoul"),
                HorizonActiveBuildingSlot(slotId = "p8", placeId = "gb/london"),
            )
        val run1 =
            HorizonForegroundBuildingPlanner.orderSlotsUnrankedWithColocation(
                rawSlots,
                "us/nyc/brooklyn/williamsburg",
                sessionSeed = 20261227L,
            )
        val run2 =
            HorizonForegroundBuildingPlanner.orderSlotsUnrankedWithColocation(
                rawSlots,
                "us/nyc/brooklyn/williamsburg",
                sessionSeed = 20261227L,
            )
        assertEquals(
            "Same seed must be deterministic",
            run1.map { it.slotId },
            run2.map { it.slotId },
        )
        assertEquals("Self remains anchored first", "self", run1.first().slotId)

        // Co-located Kyoto friends (p1, p3) stay adjacent; London friends (p2, p8) stay adjacent
        val kyotoIdx = run1.mapIndexedNotNull { idx, s ->
            if (s.slotId in setOf("p1", "p3")) idx else null
        }
        assertEquals(2, kyotoIdx.size)
        assertEquals(
            "Co-located Kyoto friends must sit adjacent",
            1,
            abs(kyotoIdx[1] - kyotoIdx[0]),
        )

        val londonIdx = run1.mapIndexedNotNull { idx, s ->
            if (s.slotId in setOf("p2", "p8")) idx else null
        }
        assertEquals(2, londonIdx.size)
        assertEquals(
            "Co-located London friends must sit adjacent",
            1,
            abs(londonIdx[1] - londonIdx[0]),
        )

        // Different session seeds vary the calm unranked neighborhood order
        val orders =
            (1L..12L)
                .map { seed ->
                    HorizonForegroundBuildingPlanner.orderSlotsUnrankedWithColocation(
                            rawSlots,
                            "us/nyc/brooklyn/williamsburg",
                            sessionSeed = seed,
                        )
                        .map { it.slotId }
                }
                .toSet()
        assertTrue(
            "Different seeds must produce varied unranked orders (got ${orders.size})",
            orders.size >= 3,
        )
        // Cross-platform hash parity anchor
        assertNotEquals(
            HorizonForegroundBuildingPlanner.seededHash64("slot:p1", 1L),
            HorizonForegroundBuildingPlanner.seededHash64("slot:p2", 1L),
        )
    }

    @Test
    fun timezoneSyncedNightGlowAndSanctuaryAttenuation() {
        val plan =
            HorizonForegroundBuildingPlanner.plan(
                HorizonForegroundBuildingInput(
                    canvasWidthPt = 1200f,
                    canvasHeightPt = 460f,
                    promenadeFootYPt = 391f,
                    characterHeightPt = 64f,
                    expandFraction = 1f,
                    primaryLocalMinuteOfDay = 1080,
                    primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                    distinctPlaceIds =
                        listOf(
                            "us/nyc/brooklyn/williamsburg",
                            "gb/london",
                            "jp/kyoto/higashiyama/gion",
                        ),
                    timezoneStops =
                        listOf(
                            HorizonTimezoneStop(0f, -300, "Brooklyn"),
                            HorizonTimezoneStop(0.5f, 0, "London"),
                            HorizonTimezoneStop(1f, 540, "Kyoto"),
                        ),
                    slots =
                        listOf(
                            HorizonActiveBuildingSlot(
                                slotId = "nyc",
                                structureWire = "home",
                                placeId = "us/nyc/brooklyn/williamsburg",
                                isSelf = true,
                            ),
                            HorizonActiveBuildingSlot(
                                slotId = "lon",
                                explicitBuildingId = "london_mews_house",
                                placeId = "gb/london",
                                occupantPeerIds = listOf("peer-oliver"),
                            ),
                            HorizonActiveBuildingSlot(
                                slotId = "kyo",
                                explicitBuildingId = "kyoto_machiya_teahouse",
                                placeId = "jp/kyoto/higashiyama/gion",
                                occupantPeerIds = listOf("peer-hana"),
                            ),
                        ),
                )
            )
        val nyc = plan.placements.first { it.slotId == "nyc" }
        val lon = plan.placements.first { it.slotId == "lon" }
        val kyo = plan.placements.first { it.slotId == "kyo" }

        assertTrue(
            "London night building must glow brightly: ${lon.nightGlow}",
            lon.nightGlow > 0.90f,
        )
        assertTrue(
            "NYC dusk building differs from London night: ${nyc.nightGlow}",
            nyc.nightGlow < lon.nightGlow,
        )
        assertTrue(
            "Kyoto morning (${kyo.localMinuteOfDay}m) must glow softly (<0.35), got ${kyo.nightGlow}",
            kyo.nightGlow < 0.35f && kyo.nightGlow < nyc.nightGlow,
        )

        val sanctuaryPlan =
            HorizonForegroundBuildingPlanner.plan(
                HorizonForegroundBuildingInput(
                    canvasWidthPt = 420f,
                    canvasHeightPt = 460f,
                    promenadeFootYPt = 391f,
                    characterHeightPt = 64f,
                    expandFraction = 1f,
                    primaryLocalMinuteOfDay = 1380,
                    primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                    aloneTimeActive = true,
                    slots =
                        listOf(
                            HorizonActiveBuildingSlot(
                                slotId = "self",
                                explicitBuildingId = "brooklyn_brownstone_stoop",
                                placeId = "us/nyc/brooklyn/williamsburg",
                                isSelf = true,
                            )
                        ),
                )
            )
        assertEquals(0.64f, sanctuaryPlan.placements.single().nightGlow, 0.02f)
    }

    @Test
    fun allSixteenRealHomeStylesAreDiscoveredAndRoutedAcrossAllHomeHours() {
        val pack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1
        val realHomeCategory = pack.byCategory(HorizonBuildingCategory.HOME)
        assertEquals(
            "buildings-pack-v1 must contain 16 dedicated home styles",
            16,
            realHomeCategory.size,
        )
        assertEquals("buildings-pack-v1 must contain 70 total buildings", 70, pack.buildings.size)

        val availableHomes = MeRoutinePlacementResolver.availableHomeBuildings(pack)
        assertEquals(availableHomes.size, availableHomes.map { it.id }.distinct().size)
        // Dedicated HOME category entries must appear first
        assertEquals(
            realHomeCategory.map { it.id }.toSet(),
            availableHomes.take(16).map { it.id }.toSet(),
        )

        val chosenHomeId = "home_japanese_machiya_home"
        val chosenHomeCfg =
            MeHorizonRhythmConfig(
                primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                wakeMinuteOfDay = 450,
                morningVibe = MeMorningVibe.HOME,
                daytimeAnchor = MeDaytimeAnchor.WORK_FROM_HOME,
                daytimeStartMinute = 540,
                daytimeEndMinute = 1050,
                eveningAnchors =
                    listOf(MeEveningAnchor.COOKING_DINNER, MeEveningAnchor.READING_WIND_DOWN),
                slowerWeekends = true,
                sleepStartMinute = 1350,
                homeBuildingId = chosenHomeId,
            )

        val wakeHome =
            MeRoutinePlacementResolver.resolve(chosenHomeCfg, 2, 480, buildingPack = pack)
        assertEquals(MeRoutineSlotKind.MORNING_START, wakeHome.slotKind)
        assertEquals(chosenHomeId, wakeHome.buildingId)
        assertEquals(HorizonBuildingCategory.HOME, wakeHome.buildingCategory)
        assertFalse(wakeHome.isQuietHours)

        val remoteWork =
            MeRoutinePlacementResolver.resolve(chosenHomeCfg, 3, 780, buildingPack = pack)
        assertEquals(MeRoutineSlotKind.DAYTIME_ANCHOR, remoteWork.slotKind)
        assertEquals(chosenHomeId, remoteWork.buildingId)

        val windDown =
            MeRoutinePlacementResolver.resolve(chosenHomeCfg, 4, 1260, buildingPack = pack)
        assertEquals(MeRoutineSlotKind.EVENING_ANCHOR, windDown.slotKind)
        assertEquals(chosenHomeId, windDown.buildingId)

        val sleepNight =
            MeRoutinePlacementResolver.resolve(chosenHomeCfg, 4, 1395, buildingPack = pack)
        assertEquals(MeRoutineSlotKind.SLEEP_QUIET, sleepNight.slotKind)
        assertEquals(chosenHomeId, sleepNight.buildingId)
        assertTrue(sleepNight.isQuietHours && sleepNight.dimmedLantern)

        val weekendHome =
            MeRoutinePlacementResolver.resolve(chosenHomeCfg, 6, 840, buildingPack = pack)
        assertEquals(chosenHomeId, weekendHome.buildingId)
    }
}
