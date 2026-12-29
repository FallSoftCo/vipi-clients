package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.mirror.MirrorViewAngle
import kotlin.math.abs

/**
 * Input slot requesting a foreground active building lot along the 360° cyclic Horizon promenade
 * (`Floors 0 / +0.5 / +1`, `"Me"` Beat 4 day-scrub preview, and fixed `92pt` Chat Horizon).
 */
data class HorizonActiveBuildingSlot(
    val slotId: String,
    val explicitBuildingId: String? = null,
    val structureWire: String = "home",
    val placeId: String = "",
    val preferredXPt: Float = 0f,
    val occupantPeerIds: List<String> = emptyList(),
    val isSelf: Boolean = false,
)

/** Input bundle for [HorizonForegroundBuildingPlanner.plan]. */
data class HorizonForegroundBuildingInput(
    val canvasWidthPt: Float,
    val canvasHeightPt: Float,
    val promenadeFootYPt: Float,
    val characterHeightPt: Float,
    val expandFraction: Float,
    val primaryLocalMinuteOfDay: Int,
    val primaryPlaceId: String,
    val aloneTimeActive: Boolean = false,
    val reservesTopBroadcastBand: Boolean = false,
    val distinctPlaceIds: List<String> = emptyList(),
    val timezoneStops: List<HorizonTimezoneStop> = emptyList(),
    val panOffsetPt: Float = 0f,
    val sessionSeed: Long = 0L,
    val slots: List<HorizonActiveBuildingSlot>,
)

/**
 * Positioned foreground active building seated flush on `promenadeFootYPt` in front of the
 * background `HorizonPlaceScene` biome, with dignified readable width, timezone-synced `nightGlow`,
 * and character X anchors so every person stands cleanly in front of the building they occupy.
 */
data class HorizonActiveBuildingPlacement(
    val slotId: String,
    val buildingId: String,
    val placeId: String,
    val ringXPt: Float,
    val centerXPt: Float,
    val baselineYPt: Float,
    val targetWidthPt: Float,
    val visualHeightPt: Float,
    val topYPt: Float,
    val nightGlow: Float,
    val localMinuteOfDay: Int,
    val isSelf: Boolean,
    val occupantPeerIds: List<String>,
    val characterCenterXPts: Map<String, Float>,
    val selfCharacterCenterXPt: Float,
)

/** Complete 360° cyclic foreground building plan + character X alignment map for a viewport. */
data class HorizonForegroundBuildingPlan(
    val placements: List<HorizonActiveBuildingPlacement>,
    val peerCharacterXOverrides: Map<String, Float>,
    val visiblePeerIds: Set<String>,
    val selfPlacement: HorizonActiveBuildingPlacement?,
    val worldCircumferencePt: Float,
    val wrappedPanOffsetPt: Float,
    val totalLotCount: Int,
    val orderedPlaceIds: List<String>,
)

/**
 * Pure deterministic 360° cyclic promenade planner placing active user & friend routine buildings
 * (`buildings-pack-v1.json.gz`, including all 16 `"home"` architectural styles) into the foreground
 * street plane over `v6.2` `HorizonPlaceScene` biomes:
 * - **Zero priority ranking:** friend lots are ordered via a calm deterministic seeded shuffle per
 *   day/session, naturally grouping co-located friends who share a neighborhood/place — NEVER
 *   boosting or ranking active broadcasters to the front.
 * - **Dignified readable building widths:** `~88–96pt` (`92pt` target) on Floor `0` / slim Chat
 *   Horizon, `~118–132pt` (`126pt` target) on Floors `+0.5` / `+1` — NEVER shrinking `10+`
 *   buildings onto a single screen width.
 * - **Seamless 360° wrap-around:** modular ring projection so panning left or right loops past the
 *   last lot back into the first lot with zero seam jump.
 */
object HorizonForegroundBuildingPlanner {
    const val FLOOR0_DIGNIFIED_WIDTH_PT: Float = 92f
    const val EXPANDED_DIGNIFIED_WIDTH_PT: Float = 126f
    private const val SOLID_FACADE_WIDTH_FRAC: Float = 0.72f

    private val placeAliasPrefixes: List<Pair<String, String>> =
        listOf(
            "us/ny/nyc" to "us/nyc",
            "us/ca/la" to "us/la",
            "us/ca/napa_valley" to "us/napa_valley",
            "us/fl/miami" to "us/miami",
            "us/or/portland" to "us/portland",
            "us/il/chicago" to "us/chicago",
            "us/ma/boston" to "us/boston",
            "us/tx/austin" to "us/austin",
            "us/co/denver" to "us/denver",
            "us/hi/honolulu" to "us/honolulu",
        )

    fun plan(
        input: HorizonForegroundBuildingInput,
        buildingPack: HorizonBuildingPack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
    ): HorizonForegroundBuildingPlan {
        val safeW = input.canvasWidthPt.coerceAtLeast(160f)
        if (input.slots.isEmpty() || buildingPack.buildings.isEmpty()) {
            return HorizonForegroundBuildingPlan(
                placements = emptyList(),
                peerCharacterXOverrides = emptyMap(),
                visiblePeerIds = emptySet(),
                selfPlacement = null,
                worldCircumferencePt = safeW,
                wrappedPanOffsetPt = 0f,
                totalLotCount = 0,
                orderedPlaceIds = emptyList(),
            )
        }
        val safeH = input.canvasHeightPt.coerceAtLeast(52f)
        val expand = input.expandFraction.coerceIn(0f, 1f)
        val baselineY = input.promenadeFootYPt.coerceIn(28f, safeH)

        // 1. Calm unranked seeded shuffle + co-location neighborhood grouping (NEVER shrinking 10+
        // lots!)
        val orderedSlots =
            orderSlotsUnrankedWithColocation(
                rawSlots = input.slots,
                primaryPlaceId = input.primaryPlaceId,
                sessionSeed = input.sessionSeed,
            )
        val lotCount = orderedSlots.size
        val orderedPlaces =
            buildOrderedDistinctPlaces(orderedSlots, input.primaryPlaceId, input.distinctPlaceIds)

        val usedIds = HashSet<String>()
        val resolvedBuildings = orderedSlots.mapIndexed { idx, slot ->
            val b = resolveSlotBuilding(slot, idx, usedIds, buildingPack)
            usedIds += b.id
            b
        }

        // 2. Dignified readable width (~88-96pt Floor 0, ~118-132pt Floors +0.5/+1), clamped only
        //    by vertical sky/broadcast headroom on ultra-short strips (never shrunk by lot count!).
        val groundY = buildingPack.groundY.coerceAtLeast(1f)
        val defaultVbW = buildingPack.viewBoxW.coerceAtLeast(1f)
        val desiredDignifiedWidth =
            FLOOR0_DIGNIFIED_WIDTH_PT +
                (EXPANDED_DIGNIFIED_WIDTH_PT - FLOOR0_DIGNIFIED_WIDTH_PT) * expand
        val desiredVisualH = desiredDignifiedWidth * (groundY / defaultVbW)
        val topClearance = computeTopClearancePt(safeH, expand, input.reservesTopBroadcastBand)
        val maxVisualHBySky = (baselineY - topClearance).coerceAtLeast(24f)
        val visualH = minOf(desiredVisualH, maxVisualHBySky).coerceAtLeast(24f)
        val canonicalWidthPt = visualH * (defaultVbW / groundY)

        // 3. 360-degree cyclic promenade ring coordinates
        val minLotGapPt = 20f + 16f * expand
        val minLotStridePt = canonicalWidthPt * SOLID_FACADE_WIDTH_FRAC + minLotGapPt
        val circumferencePt = maxOf(safeW, lotCount * minLotStridePt)
        val wrappedPan = positiveMod(input.panOffsetPt, circumferencePt)
        val ringCenters = computeCyclicRingCenters(orderedSlots, circumferencePt, safeW)

        val cyclicStops = buildCyclicTimezoneStops(input, orderedPlaces, atlas)
        val primaryPlace = atlas.resolveById(normalizePlaceId(input.primaryPlaceId))

        val projection =
            projectRingPlacements(
                RingProjectionContext(
                    orderedSlots = orderedSlots,
                    resolvedBuildings = resolvedBuildings,
                    ringCenters = ringCenters,
                    circumferencePt = circumferencePt,
                    wrappedPan = wrappedPan,
                    safeW = safeW,
                    baselineY = baselineY,
                    visualH = visualH,
                    groundY = groundY,
                    input = input,
                    primaryPlace = primaryPlace,
                    cyclicStops = cyclicStops,
                    atlas = atlas,
                )
            )
        val bestSelf =
            projection.placements
                .filter { it.isSelf }
                .minByOrNull { abs(it.centerXPt - safeW * 0.5f) }
        return HorizonForegroundBuildingPlan(
            placements = projection.placements,
            peerCharacterXOverrides = projection.peerXMap,
            visiblePeerIds = projection.visiblePeers,
            selfPlacement = bestSelf,
            worldCircumferencePt = circumferencePt,
            wrappedPanOffsetPt = wrappedPan,
            totalLotCount = lotCount,
            orderedPlaceIds = orderedPlaces,
        )
    }

    private data class RingProjectionContext(
        val orderedSlots: List<HorizonActiveBuildingSlot>,
        val resolvedBuildings: List<HorizonPackBuilding>,
        val ringCenters: List<Float>,
        val circumferencePt: Float,
        val wrappedPan: Float,
        val safeW: Float,
        val baselineY: Float,
        val visualH: Float,
        val groundY: Float,
        val input: HorizonForegroundBuildingInput,
        val primaryPlace: HorizonResolvedPlaceBiome?,
        val cyclicStops: List<HorizonTimezoneStop>,
        val atlas: HorizonGeoBiomeAtlas,
    )

    private data class RingProjection(
        val placements: List<HorizonActiveBuildingPlacement>,
        val peerXMap: Map<String, Float>,
        val visiblePeers: Set<String>,
    )

    private fun projectRingPlacements(ctx: RingProjectionContext): RingProjection {
        val peerXMap = LinkedHashMap<String, Float>()
        val visiblePeers = LinkedHashSet<String>()
        val placements = ArrayList<HorizonActiveBuildingPlacement>(ctx.orderedSlots.size + 2)
        ctx.orderedSlots.forEachIndexed { idx, slot ->
            val building = ctx.resolvedBuildings[idx]
            val widthPt = ctx.visualH * (building.viewBoxW.coerceAtLeast(1f) / ctx.groundY)
            val ringX = ctx.ringCenters[idx]
            val baseU = positiveMod(ringX - ctx.wrappedPan, ctx.circumferencePt)
            val ringFrac = (ringX / ctx.circumferencePt).coerceIn(0f, 1f)
            val (localMin, glow) =
                resolveSlotSolarLighting(
                    slot = slot,
                    ringFrac = ringFrac,
                    input = ctx.input,
                    primaryPlace = ctx.primaryPlace,
                    cyclicStops = ctx.cyclicStops,
                    atlas = ctx.atlas,
                )
            val margin = widthPt * 0.68f
            val candidateXs =
                listOf(baseU - ctx.circumferencePt, baseU, baseU + ctx.circumferencePt).distinctBy {
                    (it * 10f).toInt()
                }
            var bestDistToViewportCenter = Float.MAX_VALUE
            for (candX in candidateXs) {
                if (candX < -margin || candX > ctx.safeW + margin) continue
                val peerAnchors = computeOccupantCharacterXs(slot.occupantPeerIds, candX, widthPt)
                val distToMid = abs(candX - ctx.safeW * 0.5f)
                if (distToMid < bestDistToViewportCenter) {
                    bestDistToViewportCenter = distToMid
                    for ((peerId, px) in peerAnchors) {
                        peerXMap[peerId] = px
                        if (px in -36f..(ctx.safeW + 36f)) visiblePeers += peerId
                    }
                }
                placements +=
                    HorizonActiveBuildingPlacement(
                        slotId = slot.slotId,
                        buildingId = building.id,
                        placeId = slot.placeId,
                        ringXPt = ringX,
                        centerXPt = candX,
                        baselineYPt = ctx.baselineY,
                        targetWidthPt = widthPt,
                        visualHeightPt = ctx.visualH,
                        topYPt = ctx.baselineY - ctx.visualH,
                        nightGlow = glow,
                        localMinuteOfDay = localMin,
                        isSelf = slot.isSelf,
                        occupantPeerIds = slot.occupantPeerIds,
                        characterCenterXPts = peerAnchors,
                        selfCharacterCenterXPt = candX - widthPt * 0.11f,
                    )
            }
        }
        return RingProjection(placements, peerXMap, visiblePeers)
    }

    /**
     * Calm, unranked deterministic seeded shuffle per session/day with natural co-location grouping
     * when friends share a place. Never inspects broadcast status or priority-ranks broadcasters.
     */
    fun orderSlotsUnrankedWithColocation(
        rawSlots: List<HorizonActiveBuildingSlot>,
        primaryPlaceId: String,
        sessionSeed: Long,
    ): List<HorizonActiveBuildingSlot> {
        if (rawSlots.size <= 1) return rawSlots
        val fallbackPlace = normalizePlaceId(primaryPlaceId).ifEmpty { "default" }
        val byPlace = LinkedHashMap<String, MutableList<HorizonActiveBuildingSlot>>()
        var selfPlaceKey: String? = null
        for (slot in rawSlots) {
            val key = normalizePlaceId(slot.placeId).ifEmpty { fallbackPlace }
            if (slot.isSelf && selfPlaceKey == null) selfPlaceKey = key
            byPlace.getOrPut(key) { ArrayList() } += slot
        }
        val anchorKey = selfPlaceKey ?: fallbackPlace
        val sortedPlaceKeys =
            byPlace.keys.sortedWith { a, b ->
                when {
                    a == b -> 0
                    a == anchorKey -> -1
                    b == anchorKey -> 1
                    else ->
                        seededHash64("place:$a", sessionSeed)
                            .compareTo(seededHash64("place:$b", sessionSeed))
                }
            }
        val result = ArrayList<HorizonActiveBuildingSlot>(rawSlots.size)
        for (placeKey in sortedPlaceKeys) {
            val group = byPlace[placeKey].orEmpty()
            val selfInGroup = group.filter { it.isSelf }
            val peersInGroup =
                group
                    .filterNot { it.isSelf }
                    .sortedWith { lhs, rhs ->
                        seededHash64("slot:${lhs.slotId}", sessionSeed)
                            .compareTo(seededHash64("slot:${rhs.slotId}", sessionSeed))
                    }
            result += selfInGroup
            result += peersInGroup
        }
        return result
    }

    /** Cross-platform SplitMix64-mixed FNV-1a 64-bit hash (identical bit-for-bit in Swift). */
    fun seededHash64(token: String, seed: Long): ULong {
        var h: ULong = 14695981039346656037uL xor seed.toULong()
        for (b in token.encodeToByteArray()) {
            h = h xor (b.toInt() and 0xFF).toULong()
            h *= 1099511628211uL
        }
        h = (h xor (h shr 30)) * 13787848793156543929uL
        h = (h xor (h shr 27)) * 10723151780598845931uL
        return h xor (h shr 31)
    }

    fun positiveMod(value: Float, modulus: Float): Float {
        if (modulus <= 0.0001f) return 0f
        val rem = value % modulus
        return if (rem < 0f) rem + modulus else rem
    }

    private fun computeCyclicRingCenters(
        orderedSlots: List<HorizonActiveBuildingSlot>,
        circumferencePt: Float,
        canvasWidthPt: Float,
    ): List<Float> {
        val n = orderedSlots.size
        if (n == 1) {
            val pref = orderedSlots[0].preferredXPt
            val singleX =
                if (pref > 1f) pref.coerceIn(44f, canvasWidthPt - 44f) else canvasWidthPt * 0.54f
            return listOf(singleX)
        }
        val stride = circumferencePt / n.toFloat()
        return List(n) { idx -> (idx + 0.5f) * stride }
    }

    private fun buildOrderedDistinctPlaces(
        orderedSlots: List<HorizonActiveBuildingSlot>,
        primaryPlaceId: String,
        explicitDistinctPlaces: List<String>,
    ): List<String> {
        val out = ArrayList<String>()
        val primaryNorm = normalizePlaceId(primaryPlaceId)
        if (primaryNorm.isNotEmpty()) out += primaryNorm
        for (slot in orderedSlots) {
            val norm = normalizePlaceId(slot.placeId)
            if (norm.isNotEmpty() && norm !in out) out += norm
        }
        for (raw in explicitDistinctPlaces) {
            val norm = normalizePlaceId(raw)
            if (norm.isNotEmpty() && norm !in out) out += norm
        }
        return out
    }

    private fun computeTopClearancePt(
        canvasHeightPt: Float,
        expandFraction: Float,
        reservesTopBroadcastBand: Boolean,
    ): Float {
        val baseMargin = (canvasHeightPt * (0.08f + 0.05f * expandFraction)).coerceIn(5f, 34f)
        if (!reservesTopBroadcastBand || expandFraction < 0.18f) return baseMargin
        val stripTop =
            if (expandFraction < 0.55f) 8f else (canvasHeightPt * 0.18f).coerceIn(24f, 68f)
        val stripBottom = (stripTop + 68f).coerceAtMost(canvasHeightPt * 0.52f)
        return maxOf(baseMargin, stripBottom)
    }

    private fun computeOccupantCharacterXs(
        peerIds: List<String>,
        buildingCenterX: Float,
        buildingWidth: Float,
    ): Map<String, Float> {
        if (peerIds.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Float>(peerIds.size)
        val span = (buildingWidth * 0.22f).coerceIn(14f, 30f)
        peerIds.forEachIndexed { idx, peerId ->
            val offset =
                if (peerIds.size == 1) buildingWidth * 0.06f
                else {
                    val frac = idx.toFloat() / (peerIds.size - 1).toFloat() - 0.5f
                    frac * 2f * span
                }
            out[peerId] = buildingCenterX + offset
        }
        return out
    }

    private fun buildCyclicTimezoneStops(
        input: HorizonForegroundBuildingInput,
        orderedPlaces: List<String>,
        atlas: HorizonGeoBiomeAtlas,
    ): List<HorizonTimezoneStop> {
        if (input.timezoneStops.size >= 2) {
            val sorted = input.timezoneStops.sortedBy { it.xFrac }
            val first = sorted.first()
            val last = sorted.last()
            val needsClosingWrap =
                last.xFrac < 0.999f || last.utcOffsetMinutes != first.utcOffsetMinutes
            return if (needsClosingWrap) {
                sorted.mapIndexed { idx, s ->
                    s.copy(xFrac = idx.toFloat() / sorted.size.toFloat())
                } + HorizonTimezoneStop(1f, first.utcOffsetMinutes, first.cityLabel)
            } else {
                sorted
            }
        }
        if (orderedPlaces.size < 2) return emptyList()
        val places = orderedPlaces.mapNotNull { atlas.resolveById(normalizePlaceId(it)) }
        if (places.size < 2) return emptyList()
        val n = places.size
        val stops = places.mapIndexed { idx, p ->
            HorizonTimezoneStop(
                xFrac = idx.toFloat() / n.toFloat(),
                utcOffsetMinutes = p.utcOffsetMinutes,
                cityLabel = p.name,
            )
        }
        val first = places.first()
        return stops + HorizonTimezoneStop(1f, first.utcOffsetMinutes, first.name)
    }

    private fun resolveSlotSolarLighting(
        slot: HorizonActiveBuildingSlot,
        ringFrac: Float,
        input: HorizonForegroundBuildingInput,
        primaryPlace: HorizonResolvedPlaceBiome?,
        cyclicStops: List<HorizonTimezoneStop>,
        atlas: HorizonGeoBiomeAtlas,
    ): Pair<Int, Float> {
        val slotPlace = atlas.resolveById(normalizePlaceId(slot.placeId))
        val (localMin, rawGlow) =
            when {
                slotPlace != null && primaryPlace != null -> {
                    val anchorUtc = input.primaryLocalMinuteOfDay - primaryPlace.utcOffsetMinutes
                    val min =
                        HorizonTimezonePanorama.localMinuteOfDay(
                            anchorUtc,
                            slotPlace.utcOffsetMinutes,
                        )
                    min to HorizonTimezonePanorama.localNightGlowFactor(min)
                }
                cyclicStops.size >= 2 -> {
                    val anchorUtc =
                        input.primaryLocalMinuteOfDay - cyclicStops.first().utcOffsetMinutes
                    val col =
                        HorizonTimezonePanorama.sampleSkyColumn(ringFrac, anchorUtc, cyclicStops)
                    col.localMinuteOfDay to col.nightGlow
                }
                else -> {
                    val min = Math.floorMod(input.primaryLocalMinuteOfDay, 1440)
                    min to HorizonTimezonePanorama.localNightGlowFactor(min)
                }
            }
        val glow = (if (input.aloneTimeActive) rawGlow * 0.64f else rawGlow).coerceIn(0f, 1f)
        return localMin to glow
    }

    fun resolveSlotBuilding(
        slot: HorizonActiveBuildingSlot,
        ordinal: Int,
        usedIds: Set<String>,
        pack: HorizonBuildingPack,
    ): HorizonPackBuilding {
        slot.explicitBuildingId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { id ->
                pack.byId(id)?.let {
                    return it
                }
            }
        val normPlace = normalizePlaceId(slot.placeId)
        val candidates = candidateIdsForStructure(slot.structureWire, normPlace, pack)
        val fresh = candidates.firstNotNullOfOrNull { id ->
            pack.byId(id)?.takeIf { it.id !in usedIds }
        }
        if (fresh != null) return fresh
        val anyCandidate =
            candidates.getOrNull(ordinal % candidates.size.coerceAtLeast(1))?.let(pack::byId)
                ?: candidates.firstNotNullOfOrNull(pack::byId)
        return anyCandidate ?: pack.buildings.first()
    }

    private fun candidateIdsForStructure(
        structureWire: String,
        normPlace: String,
        pack: HorizonBuildingPack,
    ): List<String> =
        when (structureWire) {
            "home",
            "sleeping" -> {
                val homeCatIds = pack.byCategory(HorizonBuildingCategory.HOME).map { it.id }
                val regional = regionalHomeForPlace(normPlace, pack)
                listOf(regional) +
                    homeCatIds +
                    listOf("brooklyn_brownstone_stoop", "london_mews_house")
            }
            "cafe_bakery" ->
                if (normPlace.startsWith("jp/"))
                    listOf("kyoto_machiya_teahouse", "neighborhood_bakery", "night_diner")
                else
                    listOf(
                        "neighborhood_bakery",
                        "night_diner",
                        "vinyl_record_store",
                        "cozy_cinema",
                    )
            "office" ->
                listOf(
                    "artisan_pottery_studio",
                    "modern_office_tower",
                    "creative_tech_studio",
                    "bicycle_workshop",
                    "artisan_woodshop",
                )
            "library" ->
                if (normPlace.startsWith("kr/"))
                    listOf("seoul_hanok_pavilion", "corner_bookshop", "university_hall")
                else
                    listOf(
                        "corner_bookshop",
                        "university_hall",
                        "neighborhood_school",
                        "rooftop_observatory",
                    )
            "park" ->
                when {
                    normPlace.startsWith("jp/") ->
                        listOf("eastern_temple", "greenhouse_conservatory")
                    normPlace.startsWith("in/") -> listOf("hindu_mandir", "greenhouse_conservatory")
                    else -> listOf("greenhouse_conservatory", "flower_florist")
                }
            "gym_pool" -> listOf("community_dojo", "bicycle_workshop")
            "market_bazaar" ->
                if (normPlace.startsWith("ma/"))
                    listOf("marrakech_souk_arch", "corner_bodega", "flower_florist")
                else listOf("corner_bodega", "flower_florist", "harbor_warehouse")
            "train_subway" ->
                if (normPlace.startsWith("no/")) listOf("nordic_fjord_boathouse", "post_office")
                else listOf("big_ben_clock_spire", "post_office")
            "airport",
            "travel_tower" ->
                if (normPlace.startsWith("fr/")) listOf("eiffel_lattice_tower", "golden_gate_arch")
                else listOf("golden_gate_arch", "eiffel_lattice_tower")
            else -> listOf("neighborhood_bakery", "brooklyn_brownstone_stoop")
        }

    private fun regionalHomeForPlace(normPlace: String, pack: HorizonBuildingPack): String {
        val preferred =
            when {
                normPlace.startsWith("jp/") -> "home_japanese_machiya_home"
                normPlace.startsWith("kr/") -> "home_seoul_brick_villa"
                normPlace.startsWith("fr/") -> "home_parisian_haussmann_flat"
                normPlace.startsWith("it/") -> "home_italian_terracotta_apartment"
                normPlace.startsWith("nl/") -> "home_canal_houseboat"
                normPlace.startsWith("id/") -> "home_tropical_stilt_bungalow"
                normPlace.startsWith("no/") || normPlace.startsWith("se/") ->
                    "home_scandinavian_aframe_cabin"
                normPlace.startsWith("ma/") -> "moroccan_courtyard_riad"
                normPlace.startsWith("ch/") -> "swiss_alpine_chalet"
                normPlace.startsWith("pt/") -> "lisbon_azulejo_townhouse"
                normPlace.startsWith("mx/") -> "oaxaca_terracotta_courtyard"
                normPlace.startsWith("tr/") -> "istanbul_wooden_yali"
                normPlace.startsWith("gr/") -> "santorini_cycladic_dome"
                normPlace.startsWith("gb/") || normPlace.startsWith("uk/") ->
                    "home_english_stone_cottage"
                else -> "brooklyn_brownstone_stoop"
            }
        if (pack.byId(preferred) != null) return preferred
        return when {
            normPlace.startsWith("jp/") -> "kyoto_machiya_teahouse"
            normPlace.startsWith("kr/") -> "seoul_hanok_pavilion"
            normPlace.startsWith("gb/") || normPlace.startsWith("uk/") -> "london_mews_house"
            else -> "brooklyn_brownstone_stoop"
        }
    }

    fun normalizePlaceId(rawPlaceId: String): String {
        val cleaned = rawPlaceId.trim().lowercase().trim('/')
        if (cleaned.isEmpty()) return ""
        for ((aliasPrefix, canonicalPrefix) in placeAliasPrefixes) {
            if (cleaned == aliasPrefix) return canonicalPrefix
            if (cleaned.startsWith("$aliasPrefix/")) {
                return canonicalPrefix + cleaned.removePrefix(aliasPrefix)
            }
        }
        return cleaned
    }

    /**
     * Context-aware facing direction for the user's own promenade character: faces the nearest
     * visible peer when present, or gently inward toward canvas center when solo.
     */
    fun resolveSelfFacingAngle(
        selfXPt: Float,
        visiblePeerXsPt: List<Float>,
        canvasWidthPt: Float,
    ): MirrorViewAngle {
        val safeW = canvasWidthPt.coerceAtLeast(160f)
        val nearestPeerX =
            visiblePeerXsPt
                .filter { it.isFinite() && it in -36f..(safeW + 36f) }
                .minByOrNull { abs(it - selfXPt) }
        return if (nearestPeerX != null) {
            if (nearestPeerX >= selfXPt) MirrorViewAngle.THREE_QUARTER_RIGHT
            else MirrorViewAngle.THREE_QUARTER_LEFT
        } else {
            if (selfXPt <= safeW * 0.52f) MirrorViewAngle.THREE_QUARTER_RIGHT
            else MirrorViewAngle.THREE_QUARTER_LEFT
        }
    }

    /**
     * Context-aware facing direction for a friend promenade character: follows walk direction while
     * actively strolling in an expanded Horizon, and naturally turns toward self (or nearest
     * visible co-occupant / canvas center) when settled, reduced-motion, or in compact Chat Horizon
     * headers.
     */
    fun resolvePeerFacingAngle(
        peerXPt: Float,
        selfXPt: Float?,
        otherPeerXsPt: List<Float>,
        canvasWidthPt: Float,
        expandFraction: Float,
        reduceMotion: Boolean,
        walkFacingRight: Boolean,
        ambientMotionActive: Boolean = !reduceMotion,
    ): MirrorViewAngle {
        if (expandFraction >= 0.45f && ambientMotionActive && !reduceMotion) {
            return if (walkFacingRight) MirrorViewAngle.THREE_QUARTER_RIGHT
            else MirrorViewAngle.THREE_QUARTER_LEFT
        }
        val safeW = canvasWidthPt.coerceAtLeast(160f)
        val visibleSelfX = selfXPt?.takeIf { it.isFinite() && it in -36f..(safeW + 36f) }
        if (visibleSelfX != null) {
            return if (visibleSelfX >= peerXPt) MirrorViewAngle.THREE_QUARTER_RIGHT
            else MirrorViewAngle.THREE_QUARTER_LEFT
        }
        val nearestCoOccupantX =
            otherPeerXsPt
                .filter { it.isFinite() && it in -36f..(safeW + 36f) }
                .minByOrNull { abs(it - peerXPt) }
        if (nearestCoOccupantX != null) {
            return if (nearestCoOccupantX >= peerXPt) MirrorViewAngle.THREE_QUARTER_RIGHT
            else MirrorViewAngle.THREE_QUARTER_LEFT
        }
        return if (peerXPt <= safeW * 0.52f) MirrorViewAngle.THREE_QUARTER_RIGHT
        else MirrorViewAngle.THREE_QUARTER_LEFT
    }
}
