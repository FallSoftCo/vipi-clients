import Foundation

public struct MeResolvedRoutinePlacement: Equatable, Sendable {
    public let slotKind: MeRoutineSlotKind
    public let buildingId: String
    public let buildingCategory: HorizonBuildingCategory
    public let neighborhoodId: String
    public let activityMood: String
    public let isQuietHours: Bool
    public let dimmedLantern: Bool
}

/// Pure offline zero-LLM routine & neighborhood resolver backing Floor `-1` `Me` Setup Wizard
/// and live `+0.5` Living Horizon placement. Lives in `Horizon` so `Horizon -> MeBot` stays
/// strictly acyclic across both Android and iOS folder DAGs.
public enum MeRoutinePlacementResolver: Sendable {
    public static let defaultPreviewPlaceId = MeZeroLlmOverrideParser.defaultPreviewPlaceId
    public static let dailyOverrideTtlMs: Int64 = MeZeroLlmOverrideParser.dailyOverrideTtlMs

    private static let featuredPlaceIds: [String] = [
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
        "au/sydney/manly/beachfront"
    ]

    private static let residentialFallbackBuildingIds: [String] = [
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
        "farmhouse_barn"
    ]

    /// Dynamically discovers all `"home"` category architectural styles from `pack` (lighting up all
    /// 16+ dedicated `"home"` buildings automatically once merged into `buildings-pack-v1.json.gz`),
    /// followed by curated residential `regional` / `placeType == "home"` fallbacks deduplicated by `id`.
    public static func availableHomeBuildings(
        pack: HorizonBuildingPack = HorizonBuildingPackCodec.buildingsPackV1
    ) -> [HorizonPackBuilding] {
        var seen: Set<String> = []
        var result: [HorizonPackBuilding] = []
        for b in pack.byCategory(.home) where seen.insert(b.id).inserted {
            result.append(b)
        }
        for fallbackId in residentialFallbackBuildingIds {
            if let b = pack.byId(fallbackId), seen.insert(b.id).inserted {
                result.append(b)
            }
        }
        for b in pack.buildings where b.placeType == "home" && seen.insert(b.id).inserted {
            result.append(b)
        }
        return result
    }

    public static func effectiveHomeBuilding(
        config: MeHorizonRhythmConfig,
        placeId: String? = nil,
        atlas: HorizonGeoBiomeAtlas = .worldAtlasV1,
        pack: HorizonBuildingPack = HorizonBuildingPackCodec.buildingsPackV1
    ) -> (id: String, category: HorizonBuildingCategory) {
        let explicitId = config.homeBuildingId.trimmingCharacters(in: .whitespacesAndNewlines)
        if !explicitId.isEmpty, let found = pack.byId(explicitId) {
            return (found.id, found.category)
        }
        let targetPlace = placeId ?? config.primaryPlaceId ?? defaultPreviewPlaceId
        let regionalId = regionalHomeBuildingId(placeId: targetPlace, atlas: atlas)
        let resolved = pack.byId(regionalId)
        return (regionalId, resolved?.category ?? .regional)
    }

    public static func hasStudioPlaceScene(
        placeId: String,
        sceneStore: HorizonPlaceSceneStore = .shared
    ) -> Bool {
        sceneStore.allPlaceIds().contains(placeId)
    }

    public static func isWithinQuietWindow(
        localMinuteOfDay: Int,
        sleepStartMinute: Int,
        effectiveWakeMinute: Int
    ) -> Bool {
        let norm = ((localMinuteOfDay % 1_440) + 1_440) % 1_440
        let sleep = ((sleepStartMinute % 1_440) + 1_440) % 1_440
        let wake = ((effectiveWakeMinute % 1_440) + 1_440) % 1_440
        if sleep == wake { return false }
        if sleep > wake { return norm >= sleep || norm < wake }
        return norm >= sleep && norm < wake
    }

    public static func resolve(
        config: MeHorizonRhythmConfig,
        dayOfWeekIso1To7: Int,
        localMinuteOfDay: Int,
        nowMs: Int64 = 0,
        activeOverride: MeDailyOverride? = nil,
        atlas: HorizonGeoBiomeAtlas = .worldAtlasV1,
        buildingPack: HorizonBuildingPack = HorizonBuildingPackCodec.buildingsPackV1
    ) -> MeResolvedRoutinePlacement {
        let normMin = ((localMinuteOfDay % 1_440) + 1_440) % 1_440
        let safeDay = min(7, max(1, dayOfWeekIso1To7))
        let isWeekend = safeDay >= 6
        let isWeekendSlower = config.slowerWeekends && isWeekend
        let effectiveWake =
            isWeekendSlower
            ? min(660, config.wakeMinuteOfDay + 90)
            : min(660, max(240, config.wakeMinuteOfDay))
        let liveOverride = (activeOverride?.isActive(at: nowMs) == true) ? activeOverride : nil
        let basePlace = liveOverride?.placeIdOverride ?? config.primaryPlaceId ?? defaultPreviewPlaceId
        let homeSpec = effectiveHomeBuilding(
            config: config,
            placeId: basePlace,
            atlas: atlas,
            pack: buildingPack
        )
        let trimmedHome = config.homeBuildingId.trimmingCharacters(in: .whitespacesAndNewlines)
        let hasCustomHome = !trimmedHome.isEmpty && buildingPack.byId(trimmedHome) != nil

        if isWithinQuietWindow(
            localMinuteOfDay: normMin,
            sleepStartMinute: config.sleepStartMinute,
            effectiveWakeMinute: effectiveWake
        ) {
            return MeResolvedRoutinePlacement(
                slotKind: .sleepQuiet,
                buildingId: homeSpec.id,
                buildingCategory: homeSpec.category,
                neighborhoodId: basePlace,
                activityMood: "sleep_sanctuary",
                isQuietHours: true,
                dimmedLantern: true
            )
        }

        let morningEnd = min(effectiveWake + 75, max(effectiveWake + 30, config.daytimeStartMinute))
        if normMin >= effectiveWake && normMin < morningEnd {
            return resolveMorningPlacement(
                vibe: config.morningVibe,
                placeId: basePlace,
                homeSpec: homeSpec
            )
        }

        let effectiveDayStart = max(morningEnd, config.daytimeStartMinute)
        if !isWeekendSlower && config.commuteMode != .none && normMin >= morningEnd
            && normMin < effectiveDayStart
        {
            return resolveCommutePlacement(mode: config.commuteMode, placeId: basePlace)
        }

        if normMin < config.daytimeEndMinute {
            let dayPlace =
                liveOverride?.placeIdOverride ?? config.secondaryDaytimePlaceId ?? basePlace
            let anchor =
                liveOverride?.daytimeAnchorOverride
                ?? weekendAdjustedDayAnchor(config.daytimeAnchor, isWeekendSlower: isWeekendSlower)
            let dayHomeSpec = effectiveHomeBuilding(
                config: config,
                placeId: dayPlace,
                atlas: atlas,
                pack: buildingPack
            )
            return resolveDaytimePlacement(
                anchor: anchor,
                placeId: dayPlace,
                homeSpec: dayHomeSpec
            )
        }

        let eveAnchor =
            liveOverride?.eveningAnchorOverride
            ?? pickEveningAnchor(
                config.eveningAnchors,
                normMin: normMin,
                dayEndMin: config.daytimeEndMinute
            )
        let preSleepWindDown =
            liveOverride?.eveningAnchorOverride == nil
            && eveAnchor != .lateStudio
            && isWithinPreSleepWindDown(
                normMin: normMin,
                sleepStartMinute: config.sleepStartMinute,
                isWeekend: isWeekend
            )
        return resolveEveningPlacement(
            anchor: eveAnchor,
            placeId: basePlace,
            homeSpec: homeSpec,
            routeWindDownHome: preSleepWindDown
                || (eveAnchor == .readingWindDown && (hasCustomHome || isWeekend))
        )
    }

    private static func isWithinPreSleepWindDown(
        normMin: Int,
        sleepStartMinute: Int,
        isWeekend: Bool
    ) -> Bool {
        let sleep = ((sleepStartMinute % 1_440) + 1_440) % 1_440
        let window = isWeekend ? 60 : 45
        let delta = ((sleep - normMin) % 1_440 + 1_440) % 1_440
        return delta >= 1 && delta <= window
    }

    private static func weekendAdjustedDayAnchor(
        _ anchor: MeDaytimeAnchor,
        isWeekendSlower: Bool
    ) -> MeDaytimeAnchor {
        guard isWeekendSlower else { return anchor }
        switch anchor {
        case .office: return .cafe
        case .schoolCampus: return .outdoors
        default: return anchor
        }
    }

    private static func pickEveningAnchor(
        _ anchors: [MeEveningAnchor],
        normMin: Int,
        dayEndMin: Int
    ) -> MeEveningAnchor {
        let list = anchors.isEmpty ? [.readingWindDown] : anchors
        let index = (normMin >= dayEndMin + 150 && list.count >= 2) ? 1 : 0
        return list[min(index, list.count - 1)]
    }

    private static func regionalHomeBuildingId(
        placeId: String,
        atlas: HorizonGeoBiomeAtlas
    ) -> String {
        if placeId.hasPrefix("jp/") { return "kyoto_machiya_teahouse" }
        if placeId.hasPrefix("kr/") { return "seoul_hanok_pavilion" }
        if placeId.hasPrefix("ma/") { return "moroccan_courtyard_riad" }
        if placeId.hasPrefix("ch/") { return "swiss_alpine_chalet" }
        if placeId.hasPrefix("pt/") { return "lisbon_azulejo_townhouse" }
        if placeId.hasPrefix("mx/") { return "oaxaca_terracotta_courtyard" }
        if placeId.hasPrefix("tr/") { return "istanbul_wooden_yali" }
        if placeId.hasPrefix("gr/") { return "santorini_cycladic_dome" }
        if placeId.hasPrefix("gb/") || placeId.hasPrefix("uk/") { return "london_mews_house" }
        _ = atlas.resolveById(placeId)
        return "brooklyn_brownstone_stoop"
    }

    private static func resolveMorningPlacement(
        vibe: MeMorningVibe,
        placeId: String,
        homeSpec: (id: String, category: HorizonBuildingCategory)
    ) -> MeResolvedRoutinePlacement {
        switch vibe {
        case .home:
            return MeResolvedRoutinePlacement(
                slotKind: .morningStart,
                buildingId: homeSpec.id,
                buildingCategory: homeSpec.category,
                neighborhoodId: placeId,
                activityMood: "home_morning",
                isQuietHours: false,
                dimmedLantern: false
            )
        case .coffeeRun:
            return MeResolvedRoutinePlacement(
                slotKind: .morningStart,
                buildingId: placeId.hasPrefix("jp/") ? "kyoto_machiya_teahouse" : "neighborhood_bakery",
                buildingCategory: .common,
                neighborhoodId: placeId,
                activityMood: "morning_coffee",
                isQuietHours: false,
                dimmedLantern: false
            )
        case .morningWalk:
            return MeResolvedRoutinePlacement(
                slotKind: .morningStart,
                buildingId: "greenhouse_conservatory",
                buildingCategory: .common,
                neighborhoodId: placeId,
                activityMood: "morning_walk",
                isQuietHours: false,
                dimmedLantern: false
            )
        }
    }

    private static func resolveCommutePlacement(
        mode: MeCommuteMode,
        placeId: String
    ) -> MeResolvedRoutinePlacement {
        let bldg: String
        let cat: HorizonBuildingCategory
        let mood: String
        switch mode {
        case .trainSubway: (bldg, cat, mood) = ("big_ben_clock_spire", .landmark, "transit_train")
        case .bike: (bldg, cat, mood) = ("bicycle_workshop", .common, "transit_bike")
        case .drive: (bldg, cat, mood) = ("golden_gate_arch", .landmark, "transit_drive")
        case .walk, .none: (bldg, cat, mood) = ("greenhouse_conservatory", .common, "transit_walk")
        }
        return MeResolvedRoutinePlacement(
            slotKind: .commuteOut,
            buildingId: bldg,
            buildingCategory: cat,
            neighborhoodId: placeId,
            activityMood: mood,
            isQuietHours: false,
            dimmedLantern: false
        )
    }

    private static func resolveDaytimePlacement(
        anchor: MeDaytimeAnchor,
        placeId: String,
        homeSpec: (id: String, category: HorizonBuildingCategory)
    ) -> MeResolvedRoutinePlacement {
        let bldg: String
        let cat: HorizonBuildingCategory
        let mood: String
        switch anchor {
        case .workFromHome:
            (bldg, cat, mood) = (homeSpec.id, homeSpec.category, "work_from_home")
        case .office: (bldg, cat, mood) = ("modern_office_tower", .workplace, "focused_office")
        case .schoolCampus: (bldg, cat, mood) = ("university_hall", .civic, "campus_study")
        case .studioWorkshop: (bldg, cat, mood) = ("artisan_pottery_studio", .common, "creative_studio")
        case .cafe: (bldg, cat, mood) = ("neighborhood_bakery", .common, "cafe_session")
        case .clinicShift: (bldg, cat, mood) = ("community_hospital", .civic, "clinic_shift")
        case .outdoors: (bldg, cat, mood) = ("greenhouse_conservatory", .common, "outdoor_park")
        }
        return MeResolvedRoutinePlacement(
            slotKind: .daytimeAnchor,
            buildingId: bldg,
            buildingCategory: cat,
            neighborhoodId: placeId,
            activityMood: mood,
            isQuietHours: false,
            dimmedLantern: false
        )
    }

    private static func resolveEveningPlacement(
        anchor: MeEveningAnchor,
        placeId: String,
        homeSpec: (id: String, category: HorizonBuildingCategory),
        routeWindDownHome: Bool
    ) -> MeResolvedRoutinePlacement {
        if routeWindDownHome {
            return MeResolvedRoutinePlacement(
                slotKind: .eveningAnchor,
                buildingId: homeSpec.id,
                buildingCategory: homeSpec.category,
                neighborhoodId: placeId,
                activityMood: anchor == .readingWindDown ? "evening_reading" : "home_wind_down",
                isQuietHours: false,
                dimmedLantern: false
            )
        }
        let bldg: String
        let cat: HorizonBuildingCategory
        let mood: String
        switch anchor {
        case .gymRun: (bldg, cat, mood) = ("community_dojo", .common, "evening_workout")
        case .cookingDinner: (bldg, cat, mood) = ("night_diner", .common, "evening_dinner")
        case .parkWalk: (bldg, cat, mood) = ("greenhouse_conservatory", .common, "evening_park")
        case .readingWindDown: (bldg, cat, mood) = ("corner_bookshop", .common, "evening_reading")
        case .lateStudio: (bldg, cat, mood) = ("creative_tech_studio", .workplace, "late_studio")
        }
        return MeResolvedRoutinePlacement(
            slotKind: .eveningAnchor,
            buildingId: bldg,
            buildingCategory: cat,
            neighborhoodId: placeId,
            activityMood: mood,
            isQuietHours: false,
            dimmedLantern: false
        )
    }

    public static func browsePlaces(
        atlas: HorizonGeoBiomeAtlas = .worldAtlasV1,
        query: String = "",
        parentId: String? = nil,
        limit: Int = 28,
        sceneStore: HorizonPlaceSceneStore = .shared
    ) -> [HorizonResolvedPlaceBiome] {
        let cappedLimit = max(1, limit)
        let studioIds = sceneStore.allPlaceIds()
        let foldedQuery = MeZeroLlmOverrideParser.foldToken(query)
        if !foldedQuery.isEmpty {
            let matches = atlas.nodes
                .filter { $0.tier >= 1 }
                .compactMap { atlas.resolveById($0.id) }
                .filter { place in
                    let nameFolded = MeZeroLlmOverrideParser.foldToken(place.name)
                    let trailFolded = MeZeroLlmOverrideParser.foldToken(
                        place.breadcrumb.joined(separator: " ")
                    )
                    let slug = String(place.id.split(separator: "/").last ?? "")
                    let slugFolded = MeZeroLlmOverrideParser.foldToken(slug)
                    return nameFolded.contains(foldedQuery)
                        || trailFolded.contains(foldedQuery)
                        || slugFolded == foldedQuery
                }
                .sorted { lhs, rhs in
                    let lhsSlug = MeZeroLlmOverrideParser.foldToken(
                        String(lhs.id.split(separator: "/").last ?? ""))
                    let rhsSlug = MeZeroLlmOverrideParser.foldToken(
                        String(rhs.id.split(separator: "/").last ?? ""))
                    let lhsPrefix =
                        MeZeroLlmOverrideParser.foldToken(lhs.name).hasPrefix(foldedQuery)
                        || lhsSlug == foldedQuery
                    let rhsPrefix =
                        MeZeroLlmOverrideParser.foldToken(rhs.name).hasPrefix(foldedQuery)
                        || rhsSlug == foldedQuery
                    if lhsPrefix != rhsPrefix { return lhsPrefix && !rhsPrefix }
                    let lhsStudio = studioIds.contains(lhs.id)
                    let rhsStudio = studioIds.contains(rhs.id)
                    if lhsStudio != rhsStudio { return lhsStudio && !rhsStudio }
                    if lhs.tier != rhs.tier { return lhs.tier > rhs.tier }
                    return lhs.name < rhs.name
                }
            return Array(matches.prefix(cappedLimit))
        }

        if let parentId {
            let children = atlas.nodes
                .filter { $0.parentId == parentId }
                .sorted { lhs, rhs in
                    if lhs.tier != rhs.tier { return lhs.tier < rhs.tier }
                    let lhsStudio = studioIds.contains(lhs.id)
                    let rhsStudio = studioIds.contains(rhs.id)
                    if lhsStudio != rhsStudio { return lhsStudio && !rhsStudio }
                    return lhs.name < rhs.name
                }
                .compactMap { atlas.resolveById($0.id) }
            if !children.isEmpty { return Array(children.prefix(cappedLimit)) }
        }

        let featured = featuredPlaceIds.compactMap { atlas.resolveById($0) }
        let featuredSet = Set(featured.map(\.id))
        let cities = atlas.nodes
            .filter { $0.tier == 1 && !featuredSet.contains($0.id) }
            .sorted { lhs, rhs in
                let lhsStudio = studioIds.contains(lhs.id)
                let rhsStudio = studioIds.contains(rhs.id)
                if lhsStudio != rhsStudio { return lhsStudio && !rhsStudio }
                return lhs.name < rhs.name
            }
            .compactMap { atlas.resolveById($0.id) }
        return Array((featured + cities).prefix(cappedLimit))
    }

    public static func hasChildPlaces(
        placeId: String,
        atlas: HorizonGeoBiomeAtlas = .worldAtlasV1
    ) -> Bool {
        atlas.nodes.contains { $0.parentId == placeId }
    }

    public static func parseZeroLlmChatOverride(
        rawText: String,
        nowMs: Int64,
        atlas: HorizonGeoBiomeAtlas = .worldAtlasV1
    ) -> MeDailyOverride? {
        let entries = atlas.nodes
            .filter { $0.tier >= 1 && $0.name.count >= 4 }
            .map {
                MeZeroLlmOverrideParser.PlaceEntry(
                    id: $0.id,
                    name: $0.name,
                    foldedName: MeZeroLlmOverrideParser.foldToken($0.name),
                    tier: $0.tier
                )
            }
            .sorted { lhs, rhs in
                if lhs.foldedName.count != rhs.foldedName.count {
                    return lhs.foldedName.count > rhs.foldedName.count
                }
                return lhs.tier > rhs.tier
            }
        return MeZeroLlmOverrideParser.parse(rawText: rawText, nowMs: nowMs, customPlaces: entries)
    }
}
