package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.mebot.MeCommuteMode
import co.fallsoft.vipi.mebot.MeDailyOverride
import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeEveningAnchor
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeMorningVibe
import co.fallsoft.vipi.mebot.MeRoutineSlotKind
import co.fallsoft.vipi.mebot.MeZeroLlmOverrideParser

data class MeResolvedRoutinePlacement(
    val slotKind: MeRoutineSlotKind,
    val buildingId: String,
    val buildingCategory: HorizonBuildingCategory,
    val neighborhoodId: String,
    val activityMood: String,
    val isQuietHours: Boolean,
    val dimmedLantern: Boolean,
)

/**
 * Pure offline zero-LLM routine & neighborhood resolver backing Floor `-1` `Me` Setup Wizard and
 * live `+0.5` Living Horizon placement. Lives in `co.fallsoft.vipi.horizon` so Android's clean
 * layered DAG (`horizon -> mebot`) stays strictly acyclic.
 */
object MeRoutinePlacementResolver {
    const val DEFAULT_PREVIEW_PLACE_ID = MeZeroLlmOverrideParser.DEFAULT_PREVIEW_PLACE_ID
    const val DAILY_OVERRIDE_TTL_MS = MeZeroLlmOverrideParser.DAILY_OVERRIDE_TTL_MS

    private val featuredPlaceIds =
        listOf(
            "us/nyc/brooklyn/williamsburg",
            "us/nyc/brooklyn/dumbo",
            "us/nyc/manhattan/soho",
            "us/nyc/manhattan/west_village",
            "us/nyc/brooklyn/greenpoint",
            "us/nyc/brooklyn/park_slope",
            "us/nyc/manhattan/midtown",
            "us/nyc/queens/astoria",
            "us/portland",
            "us/la/santa_monica",
            "us/la/silver_lake",
            "us/la/venice",
            "us/miami/south_beach",
            "us/miami/wynwood",
            "us/napa_valley",
            "jp/kyoto/higashiyama/gion",
            "ch/bernese_oberland/lauterbrunnen",
            "ma/marrakech/medina/jemaa",
            "pt/lisbon/alfama",
            "ca/montreal/mile_end",
            "mx/cdmx/roma_norte",
            "au/sydney/manly/beachfront",
        )

    private val residentialFallbackBuildingIds =
        listOf(
            "brooklyn_brownstone_stoop",
            "london_mews_house",
            "swiss_alpine_chalet",
            "moroccan_courtyard_riad",
            "seoul_hanok_pavilion",
            "lisbon_azulejo_townhouse",
            "oaxaca_terracotta_courtyard",
            "istanbul_wooden_yali",
            "santorini_cycladic_dome",
            "kyoto_machiya_teahouse",
            "farmhouse_barn",
        )

    /**
     * Dynamically discovers all `"home"` category architectural styles from [pack] (automatically
     * lighting up all 16+ dedicated `"home"` buildings as soon as they land in
     * `buildings-pack-v1.json.gz`), followed by curated residential `regional` / `placeType ==
     * "home"` fallbacks deduplicated by `id`.
     */
    fun availableHomeBuildings(
        pack: HorizonBuildingPack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1
    ): List<HorizonPackBuilding> {
        val seen = HashSet<String>()
        val result = ArrayList<HorizonPackBuilding>()
        for (b in pack.byCategory(HorizonBuildingCategory.HOME)) {
            if (seen.add(b.id)) result += b
        }
        for (fallbackId in residentialFallbackBuildingIds) {
            val b = pack.byId(fallbackId)
            if (b != null && seen.add(b.id)) result += b
        }
        for (b in pack.buildings) {
            if (b.placeType == "home" && seen.add(b.id)) result += b
        }
        return result
    }

    fun effectiveHomeBuilding(
        config: MeHorizonRhythmConfig,
        placeId: String = config.primaryPlaceId ?: DEFAULT_PREVIEW_PLACE_ID,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
        pack: HorizonBuildingPack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1,
    ): Pair<String, HorizonBuildingCategory> {
        val explicitId = config.homeBuildingId.trim()
        if (explicitId.isNotEmpty()) {
            pack.byId(explicitId)?.let {
                return it.id to it.category
            }
        }
        val regionalId = regionalHomeBuildingId(placeId, atlas)
        val resolved = pack.byId(regionalId)
        return regionalId to (resolved?.category ?: HorizonBuildingCategory.REGIONAL)
    }

    fun hasStudioPlaceScene(
        placeId: String,
        sceneStore: HorizonPlaceSceneStore = HorizonPlaceSceneStore.DEFAULT,
    ): Boolean = placeId in sceneStore.allPlaceIds()

    fun isWithinQuietWindow(
        localMinuteOfDay: Int,
        sleepStartMinute: Int,
        effectiveWakeMinute: Int,
    ): Boolean {
        val norm = ((localMinuteOfDay % 1440) + 1440) % 1440
        val sleep = ((sleepStartMinute % 1440) + 1440) % 1440
        val wake = ((effectiveWakeMinute % 1440) + 1440) % 1440
        if (sleep == wake) return false
        return if (sleep > wake) norm >= sleep || norm < wake else norm in sleep until wake
    }

    fun resolve(
        config: MeHorizonRhythmConfig,
        dayOfWeekIso1To7: Int,
        localMinuteOfDay: Int,
        nowMs: Long = 0L,
        activeOverride: MeDailyOverride? = null,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
        buildingPack: HorizonBuildingPack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1,
    ): MeResolvedRoutinePlacement {
        val normMin = ((localMinuteOfDay % 1440) + 1440) % 1440
        val safeDay = dayOfWeekIso1To7.coerceIn(1, 7)
        val isWeekend = safeDay >= 6
        val isWeekendSlower = config.slowerWeekends && isWeekend
        val effectiveWake =
            if (isWeekendSlower) (config.wakeMinuteOfDay + 90).coerceAtMost(660)
            else config.wakeMinuteOfDay.coerceIn(240, 660)
        val liveOverride = activeOverride?.takeIf { it.isActiveAt(nowMs) }
        val basePlace =
            liveOverride?.placeIdOverride ?: config.primaryPlaceId ?: DEFAULT_PREVIEW_PLACE_ID
        val homeSpec = effectiveHomeBuilding(config, basePlace, atlas, buildingPack)
        val hasCustomHome =
            config.homeBuildingId.trim().let { it.isNotEmpty() && buildingPack.byId(it) != null }

        if (isWithinQuietWindow(normMin, config.sleepStartMinute, effectiveWake)) {
            return MeResolvedRoutinePlacement(
                slotKind = MeRoutineSlotKind.SLEEP_QUIET,
                buildingId = homeSpec.first,
                buildingCategory = homeSpec.second,
                neighborhoodId = basePlace,
                activityMood = "sleep_sanctuary",
                isQuietHours = true,
                dimmedLantern = true,
            )
        }

        val morningEnd =
            (effectiveWake + 75).coerceAtMost(
                config.daytimeStartMinute.coerceAtLeast(effectiveWake + 30)
            )
        if (normMin in effectiveWake until morningEnd) {
            return resolveMorningPlacement(config.morningVibe, basePlace, homeSpec)
        }

        val effectiveDayStart = maxOf(morningEnd, config.daytimeStartMinute)
        if (
            !isWeekendSlower &&
                config.commuteMode != MeCommuteMode.NONE &&
                normMin in morningEnd until effectiveDayStart
        ) {
            return resolveCommutePlacement(config.commuteMode, basePlace)
        }

        if (normMin < config.daytimeEndMinute) {
            val dayPlace =
                liveOverride?.placeIdOverride ?: config.secondaryDaytimePlaceId ?: basePlace
            val anchor =
                liveOverride?.daytimeAnchorOverride
                    ?: weekendAdjustedDayAnchor(config.daytimeAnchor, isWeekendSlower)
            val dayHomeSpec = effectiveHomeBuilding(config, dayPlace, atlas, buildingPack)
            return resolveDaytimePlacement(anchor, dayPlace, dayHomeSpec)
        }

        val eveAnchor =
            liveOverride?.eveningAnchorOverride
                ?: pickEveningAnchor(config.eveningAnchors, normMin, config.daytimeEndMinute)
        val preSleepWindDown =
            liveOverride?.eveningAnchorOverride == null &&
                eveAnchor != MeEveningAnchor.LATE_STUDIO &&
                isWithinPreSleepWindDown(normMin, config.sleepStartMinute, isWeekend)
        return resolveEveningPlacement(
            anchor = eveAnchor,
            placeId = basePlace,
            homeSpec = homeSpec,
            routeWindDownHome =
                preSleepWindDown ||
                    (eveAnchor == MeEveningAnchor.READING_WIND_DOWN &&
                        (hasCustomHome || isWeekend)),
        )
    }

    private fun isWithinPreSleepWindDown(
        normMin: Int,
        sleepStartMinute: Int,
        isWeekend: Boolean,
    ): Boolean {
        val sleep = ((sleepStartMinute % 1440) + 1440) % 1440
        val window = if (isWeekend) 60 else 45
        val delta = ((sleep - normMin) % 1440 + 1440) % 1440
        return delta in 1..window
    }

    private fun weekendAdjustedDayAnchor(
        anchor: MeDaytimeAnchor,
        isWeekendSlower: Boolean,
    ): MeDaytimeAnchor {
        if (!isWeekendSlower) return anchor
        return when (anchor) {
            MeDaytimeAnchor.OFFICE -> MeDaytimeAnchor.CAFE
            MeDaytimeAnchor.SCHOOL_CAMPUS -> MeDaytimeAnchor.OUTDOORS
            else -> anchor
        }
    }

    private fun pickEveningAnchor(
        anchors: List<MeEveningAnchor>,
        normMin: Int,
        dayEndMin: Int,
    ): MeEveningAnchor {
        val list = anchors.ifEmpty { listOf(MeEveningAnchor.READING_WIND_DOWN) }
        val index = if (normMin >= dayEndMin + 150 && list.size >= 2) 1 else 0
        return list[index.coerceAtMost(list.lastIndex)]
    }

    private fun regionalHomeBuildingId(placeId: String, atlas: HorizonGeoBiomeAtlas): String {
        atlas.resolveById(placeId)
        return when {
            placeId.startsWith("jp/") -> "kyoto_machiya_teahouse"
            placeId.startsWith("kr/") -> "seoul_hanok_pavilion"
            placeId.startsWith("ma/") -> "moroccan_courtyard_riad"
            placeId.startsWith("ch/") -> "swiss_alpine_chalet"
            placeId.startsWith("pt/") -> "lisbon_azulejo_townhouse"
            placeId.startsWith("mx/") -> "oaxaca_terracotta_courtyard"
            placeId.startsWith("tr/") -> "istanbul_wooden_yali"
            placeId.startsWith("gr/") -> "santorini_cycladic_dome"
            placeId.startsWith("gb/") || placeId.startsWith("uk/") -> "london_mews_house"
            else -> "brooklyn_brownstone_stoop"
        }
    }

    private fun resolveMorningPlacement(
        vibe: MeMorningVibe,
        placeId: String,
        homeSpec: Pair<String, HorizonBuildingCategory>,
    ): MeResolvedRoutinePlacement =
        when (vibe) {
            MeMorningVibe.HOME ->
                MeResolvedRoutinePlacement(
                    slotKind = MeRoutineSlotKind.MORNING_START,
                    buildingId = homeSpec.first,
                    buildingCategory = homeSpec.second,
                    neighborhoodId = placeId,
                    activityMood = "home_morning",
                    isQuietHours = false,
                    dimmedLantern = false,
                )
            MeMorningVibe.COFFEE_RUN ->
                MeResolvedRoutinePlacement(
                    slotKind = MeRoutineSlotKind.MORNING_START,
                    buildingId =
                        if (placeId.startsWith("jp/")) "kyoto_machiya_teahouse"
                        else "neighborhood_bakery",
                    buildingCategory = HorizonBuildingCategory.COMMON,
                    neighborhoodId = placeId,
                    activityMood = "morning_coffee",
                    isQuietHours = false,
                    dimmedLantern = false,
                )
            MeMorningVibe.MORNING_WALK ->
                MeResolvedRoutinePlacement(
                    slotKind = MeRoutineSlotKind.MORNING_START,
                    buildingId = "greenhouse_conservatory",
                    buildingCategory = HorizonBuildingCategory.COMMON,
                    neighborhoodId = placeId,
                    activityMood = "morning_walk",
                    isQuietHours = false,
                    dimmedLantern = false,
                )
        }

    private fun resolveCommutePlacement(
        mode: MeCommuteMode,
        placeId: String,
    ): MeResolvedRoutinePlacement {
        val (bldg, cat, mood) =
            when (mode) {
                MeCommuteMode.TRAIN_SUBWAY ->
                    Triple("big_ben_clock_spire", HorizonBuildingCategory.LANDMARK, "transit_train")
                MeCommuteMode.BIKE ->
                    Triple("bicycle_workshop", HorizonBuildingCategory.COMMON, "transit_bike")
                MeCommuteMode.DRIVE ->
                    Triple("golden_gate_arch", HorizonBuildingCategory.LANDMARK, "transit_drive")
                MeCommuteMode.WALK,
                MeCommuteMode.NONE ->
                    Triple(
                        "greenhouse_conservatory",
                        HorizonBuildingCategory.COMMON,
                        "transit_walk",
                    )
            }
        return MeResolvedRoutinePlacement(
            slotKind = MeRoutineSlotKind.COMMUTE_OUT,
            buildingId = bldg,
            buildingCategory = cat,
            neighborhoodId = placeId,
            activityMood = mood,
            isQuietHours = false,
            dimmedLantern = false,
        )
    }

    private fun resolveDaytimePlacement(
        anchor: MeDaytimeAnchor,
        placeId: String,
        homeSpec: Pair<String, HorizonBuildingCategory>,
    ): MeResolvedRoutinePlacement {
        val (bldg, cat, mood) =
            when (anchor) {
                MeDaytimeAnchor.WORK_FROM_HOME ->
                    Triple(homeSpec.first, homeSpec.second, "work_from_home")
                MeDaytimeAnchor.OFFICE ->
                    Triple(
                        "modern_office_tower",
                        HorizonBuildingCategory.WORKPLACE,
                        "focused_office",
                    )
                MeDaytimeAnchor.SCHOOL_CAMPUS ->
                    Triple("university_hall", HorizonBuildingCategory.CIVIC, "campus_study")
                MeDaytimeAnchor.STUDIO_WORKSHOP ->
                    Triple(
                        "artisan_pottery_studio",
                        HorizonBuildingCategory.COMMON,
                        "creative_studio",
                    )
                MeDaytimeAnchor.CAFE ->
                    Triple("neighborhood_bakery", HorizonBuildingCategory.COMMON, "cafe_session")
                MeDaytimeAnchor.CLINIC_SHIFT ->
                    Triple("community_hospital", HorizonBuildingCategory.CIVIC, "clinic_shift")
                MeDaytimeAnchor.OUTDOORS ->
                    Triple(
                        "greenhouse_conservatory",
                        HorizonBuildingCategory.COMMON,
                        "outdoor_park",
                    )
            }
        return MeResolvedRoutinePlacement(
            slotKind = MeRoutineSlotKind.DAYTIME_ANCHOR,
            buildingId = bldg,
            buildingCategory = cat,
            neighborhoodId = placeId,
            activityMood = mood,
            isQuietHours = false,
            dimmedLantern = false,
        )
    }

    private fun resolveEveningPlacement(
        anchor: MeEveningAnchor,
        placeId: String,
        homeSpec: Pair<String, HorizonBuildingCategory>,
        routeWindDownHome: Boolean,
    ): MeResolvedRoutinePlacement {
        if (routeWindDownHome) {
            return MeResolvedRoutinePlacement(
                slotKind = MeRoutineSlotKind.EVENING_ANCHOR,
                buildingId = homeSpec.first,
                buildingCategory = homeSpec.second,
                neighborhoodId = placeId,
                activityMood =
                    if (anchor == MeEveningAnchor.READING_WIND_DOWN) "evening_reading"
                    else "home_wind_down",
                isQuietHours = false,
                dimmedLantern = false,
            )
        }
        val (bldg, cat, mood) =
            when (anchor) {
                MeEveningAnchor.GYM_RUN ->
                    Triple("community_dojo", HorizonBuildingCategory.COMMON, "evening_workout")
                MeEveningAnchor.COOKING_DINNER ->
                    Triple("night_diner", HorizonBuildingCategory.COMMON, "evening_dinner")
                MeEveningAnchor.PARK_WALK ->
                    Triple(
                        "greenhouse_conservatory",
                        HorizonBuildingCategory.COMMON,
                        "evening_park",
                    )
                MeEveningAnchor.READING_WIND_DOWN ->
                    Triple("corner_bookshop", HorizonBuildingCategory.COMMON, "evening_reading")
                MeEveningAnchor.LATE_STUDIO ->
                    Triple("creative_tech_studio", HorizonBuildingCategory.WORKPLACE, "late_studio")
            }
        return MeResolvedRoutinePlacement(
            slotKind = MeRoutineSlotKind.EVENING_ANCHOR,
            buildingId = bldg,
            buildingCategory = cat,
            neighborhoodId = placeId,
            activityMood = mood,
            isQuietHours = false,
            dimmedLantern = false,
        )
    }

    fun browsePlaces(
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
        query: String = "",
        parentId: String? = null,
        limit: Int = 28,
        sceneStore: HorizonPlaceSceneStore = HorizonPlaceSceneStore.DEFAULT,
    ): List<HorizonResolvedPlaceBiome> {
        val studioIds = sceneStore.allPlaceIds()
        val foldedQuery = MeZeroLlmOverrideParser.foldToken(query)
        if (foldedQuery.isNotEmpty()) {
            return atlas.nodes
                .asSequence()
                .filter { it.tier >= 1 }
                .mapNotNull { atlas.resolveById(it.id) }
                .filter { place ->
                    val nameFolded = MeZeroLlmOverrideParser.foldToken(place.name)
                    val trailFolded =
                        MeZeroLlmOverrideParser.foldToken(place.breadcrumb.joinToString(" "))
                    val idSlugFolded =
                        MeZeroLlmOverrideParser.foldToken(place.id.substringAfterLast('/'))
                    nameFolded.contains(foldedQuery) ||
                        trailFolded.contains(foldedQuery) ||
                        idSlugFolded == foldedQuery
                }
                .sortedWith(
                    compareByDescending<HorizonResolvedPlaceBiome> {
                            val nameFolded = MeZeroLlmOverrideParser.foldToken(it.name)
                            val slugFolded =
                                MeZeroLlmOverrideParser.foldToken(it.id.substringAfterLast('/'))
                            nameFolded.startsWith(foldedQuery) || slugFolded == foldedQuery
                        }
                        .thenByDescending { it.id in studioIds }
                        .thenByDescending { it.tier }
                        .thenBy { it.name }
                )
                .take(limit.coerceAtLeast(1))
                .toList()
        }
        if (parentId != null) {
            val children =
                atlas.nodes
                    .filter { it.parentId == parentId }
                    .sortedWith(
                        compareBy<HorizonGeoBiomeNode> { it.tier }
                            .thenByDescending { it.id in studioIds }
                            .thenBy { it.name }
                    )
                    .mapNotNull { atlas.resolveById(it.id) }
            if (children.isNotEmpty()) return children.take(limit.coerceAtLeast(1))
        }
        val featured = featuredPlaceIds.mapNotNull { atlas.resolveById(it) }
        val cities =
            atlas.nodes
                .filter { it.tier == 1 && featured.none { f -> f.id == it.id } }
                .sortedWith(
                    compareByDescending<HorizonGeoBiomeNode> { it.id in studioIds }
                        .thenBy { it.name }
                )
                .mapNotNull { atlas.resolveById(it.id) }
        return (featured + cities).take(limit.coerceAtLeast(1))
    }

    fun hasChildPlaces(
        placeId: String,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
    ): Boolean = atlas.nodes.any { it.parentId == placeId }

    fun parseZeroLlmChatOverride(
        rawText: String,
        nowMs: Long,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
    ): MeDailyOverride? {
        val entries =
            atlas.nodes
                .asSequence()
                .filter { it.tier >= 1 && it.name.length >= 4 }
                .map {
                    MeZeroLlmOverrideParser.PlaceEntry(
                        id = it.id,
                        name = it.name,
                        foldedName = MeZeroLlmOverrideParser.foldToken(it.name),
                        tier = it.tier,
                    )
                }
                .sortedWith(
                    compareByDescending<MeZeroLlmOverrideParser.PlaceEntry> { it.foldedName.length }
                        .thenByDescending { it.tier }
                )
                .toList()
        return MeZeroLlmOverrideParser.parse(
            rawText = rawText,
            nowMs = nowMs,
            customPlaces = entries,
        )
    }
}
