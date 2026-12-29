import Foundation

/// Input slot requesting a foreground active building lot along the 360° cyclic Horizon promenade
/// (`Floors 0 / +0.5 / +1`, `"Me"` Beat 4 day-scrub preview, and fixed `92pt` Chat Horizon).
public struct HorizonActiveBuildingSlot: Equatable, Sendable {
    public let slotId: String
    public let explicitBuildingId: String?
    public let structureWire: String
    public let placeId: String
    public let preferredXPt: Float
    public let occupantPeerIds: [String]
    public let isSelf: Bool

    public init(
        slotId: String,
        explicitBuildingId: String? = nil,
        structureWire: String = "home",
        placeId: String = "",
        preferredXPt: Float = 0,
        occupantPeerIds: [String] = [],
        isSelf: Bool = false
    ) {
        self.slotId = slotId
        self.explicitBuildingId = explicitBuildingId
        self.structureWire = structureWire
        self.placeId = placeId
        self.preferredXPt = preferredXPt
        self.occupantPeerIds = occupantPeerIds
        self.isSelf = isSelf
    }
}

/// Input bundle for `HorizonForegroundBuildingPlanner.plan`.
public struct HorizonForegroundBuildingInput: Equatable, Sendable {
    public let canvasWidthPt: Float
    public let canvasHeightPt: Float
    public let promenadeFootYPt: Float
    public let characterHeightPt: Float
    public let expandFraction: Float
    public let primaryLocalMinuteOfDay: Int
    public let primaryPlaceId: String
    public let aloneTimeActive: Bool
    public let reservesTopBroadcastBand: Bool
    public let distinctPlaceIds: [String]
    public let timezoneStops: [HorizonTimezoneStop]
    public let panOffsetPt: Float
    public let sessionSeed: Int64
    public let slots: [HorizonActiveBuildingSlot]

    public init(
        canvasWidthPt: Float,
        canvasHeightPt: Float,
        promenadeFootYPt: Float,
        characterHeightPt: Float,
        expandFraction: Float,
        primaryLocalMinuteOfDay: Int,
        primaryPlaceId: String,
        aloneTimeActive: Bool = false,
        reservesTopBroadcastBand: Bool = false,
        distinctPlaceIds: [String] = [],
        timezoneStops: [HorizonTimezoneStop] = [],
        panOffsetPt: Float = 0,
        sessionSeed: Int64 = 0,
        slots: [HorizonActiveBuildingSlot]
    ) {
        self.canvasWidthPt = canvasWidthPt
        self.canvasHeightPt = canvasHeightPt
        self.promenadeFootYPt = promenadeFootYPt
        self.characterHeightPt = characterHeightPt
        self.expandFraction = expandFraction
        self.primaryLocalMinuteOfDay = primaryLocalMinuteOfDay
        self.primaryPlaceId = primaryPlaceId
        self.aloneTimeActive = aloneTimeActive
        self.reservesTopBroadcastBand = reservesTopBroadcastBand
        self.distinctPlaceIds = distinctPlaceIds
        self.timezoneStops = timezoneStops
        self.panOffsetPt = panOffsetPt
        self.sessionSeed = sessionSeed
        self.slots = slots
    }
}

/// Positioned foreground active building seated flush on `promenadeFootYPt` in front of the
/// background `HorizonPlaceScene` biome, with dignified readable width & timezone-synced `nightGlow`.
public struct HorizonActiveBuildingPlacement: Equatable, Sendable {
    public let slotId: String
    public let buildingId: String
    public let placeId: String
    public let ringXPt: Float
    public let centerXPt: Float
    public let baselineYPt: Float
    public let targetWidthPt: Float
    public let visualHeightPt: Float
    public let topYPt: Float
    public let nightGlow: Float
    public let localMinuteOfDay: Int
    public let isSelf: Bool
    public let occupantPeerIds: [String]
    public let characterCenterXPts: [String: Float]
    public let selfCharacterCenterXPt: Float
}

/// Complete 360° cyclic foreground building plan + character X alignment map for a viewport.
public struct HorizonForegroundBuildingPlan: Equatable, Sendable {
    public let placements: [HorizonActiveBuildingPlacement]
    public let peerCharacterXOverrides: [String: Float]
    public let visiblePeerIds: Set<String>
    public let selfPlacement: HorizonActiveBuildingPlacement?
    public let worldCircumferencePt: Float
    public let wrappedPanOffsetPt: Float
    public let totalLotCount: Int
    public let orderedPlaceIds: [String]

    public init(
        placements: [HorizonActiveBuildingPlacement],
        peerCharacterXOverrides: [String: Float],
        visiblePeerIds: Set<String>,
        selfPlacement: HorizonActiveBuildingPlacement?,
        worldCircumferencePt: Float,
        wrappedPanOffsetPt: Float,
        totalLotCount: Int,
        orderedPlaceIds: [String]
    ) {
        self.placements = placements
        self.peerCharacterXOverrides = peerCharacterXOverrides
        self.visiblePeerIds = visiblePeerIds
        self.selfPlacement = selfPlacement
        self.worldCircumferencePt = worldCircumferencePt
        self.wrappedPanOffsetPt = wrappedPanOffsetPt
        self.totalLotCount = totalLotCount
        self.orderedPlaceIds = orderedPlaceIds
    }
}

/// Pure deterministic 360° cyclic promenade planner placing active user & friend routine buildings
/// (`buildings-pack-v1.json.gz`, including all 16 `"home"` architectural styles) into the foreground
/// street plane over `v6.2` `HorizonPlaceScene` biomes:
/// - **Zero priority ranking:** calm deterministic seeded shuffle per session/day with natural
///   co-location grouping when friends share a place.
/// - **Dignified readable building widths:** `~88–96pt` (`92pt`) on Floor `0` / slim Chat Horizon,
///   `~118–132pt` (`126pt`) on Floors `+0.5` / `+1` — never shrinking `10+` lots onto one screen.
/// - **Seamless 360° wrap-around:** modular ring projection looping past the last lot back to first.
public enum HorizonForegroundBuildingPlanner: Sendable {
    public static let floor0DignifiedWidthPt: Float = 92.0
    public static let expandedDignifiedWidthPt: Float = 126.0
    private static let solidFacadeWidthFrac: Float = 0.72

    private static let placeAliasPrefixes: [(String, String)] = [
        ("us/ny/nyc", "us/nyc"),
        ("us/ca/la", "us/la"),
        ("us/ca/napa_valley", "us/napa_valley"),
        ("us/fl/miami", "us/miami"),
        ("us/or/portland", "us/portland"),
        ("us/il/chicago", "us/chicago"),
        ("us/ma/boston", "us/boston"),
        ("us/tx/austin", "us/austin"),
        ("us/co/denver", "us/denver"),
        ("us/hi/honolulu", "us/honolulu")
    ]

    public static func plan(
        _ input: HorizonForegroundBuildingInput,
        buildingPack: HorizonBuildingPack = HorizonBuildingPackCodec.buildingsPackV1,
        atlas: HorizonGeoBiomeAtlas = .worldAtlasV1
    ) -> HorizonForegroundBuildingPlan {
        let safeW = max(160, input.canvasWidthPt)
        guard !input.slots.isEmpty, !buildingPack.buildings.isEmpty else {
            return HorizonForegroundBuildingPlan(
                placements: [],
                peerCharacterXOverrides: [:],
                visiblePeerIds: [],
                selfPlacement: nil,
                worldCircumferencePt: safeW,
                wrappedPanOffsetPt: 0,
                totalLotCount: 0,
                orderedPlaceIds: []
            )
        }
        let safeH = max(52, input.canvasHeightPt)
        let expand = min(1, max(0, input.expandFraction))
        let baselineY = min(safeH, max(28, input.promenadeFootYPt))

        let orderedSlots = orderSlotsUnrankedWithColocation(
            rawSlots: input.slots,
            primaryPlaceId: input.primaryPlaceId,
            sessionSeed: input.sessionSeed
        )
        let lotCount = orderedSlots.count
        let orderedPlaces = buildOrderedDistinctPlaces(
            orderedSlots: orderedSlots,
            primaryPlaceId: input.primaryPlaceId,
            explicitDistinctPlaces: input.distinctPlaceIds
        )

        var usedIds: Set<String> = []
        var resolvedBuildings: [HorizonPackBuilding] = []
        resolvedBuildings.reserveCapacity(lotCount)
        for (idx, slot) in orderedSlots.enumerated() {
            let b = resolveSlotBuilding(slot: slot, ordinal: idx, usedIds: usedIds, pack: buildingPack)
            usedIds.insert(b.id)
            resolvedBuildings.append(b)
        }

        let groundY = max(1, buildingPack.groundY)
        let defaultVbW = max(1, buildingPack.viewBoxW)
        let desiredDignifiedWidth =
            floor0DignifiedWidthPt + (expandedDignifiedWidthPt - floor0DignifiedWidthPt) * expand
        let desiredVisualH = desiredDignifiedWidth * (groundY / defaultVbW)
        let topClearance = computeTopClearancePt(
            canvasHeightPt: safeH,
            expandFraction: expand,
            reservesTopBroadcastBand: input.reservesTopBroadcastBand
        )
        let maxVisualHBySky = max(24, baselineY - topClearance)
        let visualH = max(24, min(desiredVisualH, maxVisualHBySky))
        let canonicalWidthPt = visualH * (defaultVbW / groundY)

        let minLotGapPt: Float = 20 + 16 * expand
        let minLotStridePt = canonicalWidthPt * solidFacadeWidthFrac + minLotGapPt
        let circumferencePt = max(safeW, Float(lotCount) * minLotStridePt)
        let wrappedPan = positiveMod(input.panOffsetPt, circumferencePt)
        let ringCenters = computeCyclicRingCenters(
            orderedSlots: orderedSlots,
            circumferencePt: circumferencePt,
            canvasWidthPt: safeW
        )

        let cyclicStops = buildCyclicTimezoneStops(
            input: input,
            orderedPlaces: orderedPlaces,
            atlas: atlas
        )
        let primaryPlace = atlas.resolveById(normalizePlaceId(input.primaryPlaceId))
        let projection = projectRingPlacements(
            orderedSlots: orderedSlots,
            resolvedBuildings: resolvedBuildings,
            ringCenters: ringCenters,
            circumferencePt: circumferencePt,
            wrappedPan: wrappedPan,
            safeW: safeW,
            baselineY: baselineY,
            visualH: visualH,
            groundY: groundY,
            input: input,
            primaryPlace: primaryPlace,
            cyclicStops: cyclicStops,
            atlas: atlas
        )
        let bestSelf = projection.placements
            .filter(\.isSelf)
            .min { abs($0.centerXPt - safeW * 0.5) < abs($1.centerXPt - safeW * 0.5) }
        return HorizonForegroundBuildingPlan(
            placements: projection.placements,
            peerCharacterXOverrides: projection.peerXMap,
            visiblePeerIds: projection.visiblePeers,
            selfPlacement: bestSelf,
            worldCircumferencePt: circumferencePt,
            wrappedPanOffsetPt: wrappedPan,
            totalLotCount: lotCount,
            orderedPlaceIds: orderedPlaces
        )
    }

    private struct RingProjection {
        let placements: [HorizonActiveBuildingPlacement]
        let peerXMap: [String: Float]
        let visiblePeers: Set<String>
    }

    private static func projectRingPlacements(
        orderedSlots: [HorizonActiveBuildingSlot],
        resolvedBuildings: [HorizonPackBuilding],
        ringCenters: [Float],
        circumferencePt: Float,
        wrappedPan: Float,
        safeW: Float,
        baselineY: Float,
        visualH: Float,
        groundY: Float,
        input: HorizonForegroundBuildingInput,
        primaryPlace: HorizonResolvedPlaceBiome?,
        cyclicStops: [HorizonTimezoneStop],
        atlas: HorizonGeoBiomeAtlas
    ) -> RingProjection {
        var peerXMap: [String: Float] = [:]
        var visiblePeers: Set<String> = []
        var placements: [HorizonActiveBuildingPlacement] = []
        placements.reserveCapacity(orderedSlots.count + 2)
        for (idx, slot) in orderedSlots.enumerated() {
            let building = resolvedBuildings[idx]
            let widthPt = visualH * (max(1, building.viewBoxW) / groundY)
            let ringX = ringCenters[idx]
            let baseU = positiveMod(ringX - wrappedPan, circumferencePt)
            let ringFrac = min(1, max(0, ringX / circumferencePt))
            let (localMin, glow) = resolveSlotSolarLighting(
                slot: slot,
                ringFrac: ringFrac,
                input: input,
                primaryPlace: primaryPlace,
                cyclicStops: cyclicStops,
                atlas: atlas
            )
            let margin = widthPt * 0.68
            var candidateXs: [Float] = []
            for raw in [baseU - circumferencePt, baseU, baseU + circumferencePt] {
                let key = Int(raw * 10)
                if !candidateXs.contains(where: { Int($0 * 10) == key }) {
                    candidateXs.append(raw)
                }
            }
            var bestDist = Float.greatestFiniteMagnitude
            for candX in candidateXs where candX >= -margin && candX <= safeW + margin {
                let peerAnchors = computeOccupantCharacterXs(
                    peerIds: slot.occupantPeerIds,
                    buildingCenterX: candX,
                    buildingWidth: widthPt
                )
                let distToMid = abs(candX - safeW * 0.5)
                if distToMid < bestDist {
                    bestDist = distToMid
                    for (peerId, px) in peerAnchors {
                        peerXMap[peerId] = px
                        if px >= -36 && px <= safeW + 36 {
                            visiblePeers.insert(peerId)
                        }
                    }
                }
                placements.append(
                    HorizonActiveBuildingPlacement(
                        slotId: slot.slotId,
                        buildingId: building.id,
                        placeId: slot.placeId,
                        ringXPt: ringX,
                        centerXPt: candX,
                        baselineYPt: baselineY,
                        targetWidthPt: widthPt,
                        visualHeightPt: visualH,
                        topYPt: baselineY - visualH,
                        nightGlow: glow,
                        localMinuteOfDay: localMin,
                        isSelf: slot.isSelf,
                        occupantPeerIds: slot.occupantPeerIds,
                        characterCenterXPts: peerAnchors,
                        selfCharacterCenterXPt: candX - widthPt * 0.11
                    )
                )
            }
        }
        return RingProjection(placements: placements, peerXMap: peerXMap, visiblePeers: visiblePeers)
    }

    public static func orderSlotsUnrankedWithColocation(
        rawSlots: [HorizonActiveBuildingSlot],
        primaryPlaceId: String,
        sessionSeed: Int64
    ) -> [HorizonActiveBuildingSlot] {
        if rawSlots.count <= 1 { return rawSlots }
        let normPrimary = normalizePlaceId(primaryPlaceId)
        let fallbackPlace = normPrimary.isEmpty ? "default" : normPrimary
        var byPlace: [String: [HorizonActiveBuildingSlot]] = [:]
        var placeOrder: [String] = []
        var selfPlaceKey: String?

        for slot in rawSlots {
            let norm = normalizePlaceId(slot.placeId)
            let key = norm.isEmpty ? fallbackPlace : norm
            if slot.isSelf && selfPlaceKey == nil { selfPlaceKey = key }
            if byPlace[key] == nil {
                placeOrder.append(key)
                byPlace[key] = []
            }
            byPlace[key]?.append(slot)
        }
        let anchorKey = selfPlaceKey ?? fallbackPlace
        let sortedPlaceKeys = placeOrder.sorted { a, b in
            if a == b { return false }
            if a == anchorKey { return true }
            if b == anchorKey { return false }
            return seededHash64(token: "place:\(a)", seed: sessionSeed)
                < seededHash64(token: "place:\(b)", seed: sessionSeed)
        }
        var result: [HorizonActiveBuildingSlot] = []
        result.reserveCapacity(rawSlots.count)
        for placeKey in sortedPlaceKeys {
            let group = byPlace[placeKey] ?? []
            let selfInGroup = group.filter(\.isSelf)
            let peersInGroup =
                group
                .filter { !$0.isSelf }
                .sorted { lhs, rhs in
                    seededHash64(token: "slot:\(lhs.slotId)", seed: sessionSeed)
                        < seededHash64(token: "slot:\(rhs.slotId)", seed: sessionSeed)
                }
            result.append(contentsOf: selfInGroup)
            result.append(contentsOf: peersInGroup)
        }
        return result
    }

    public static func seededHash64(token: String, seed: Int64) -> UInt64 {
        var h: UInt64 = 14_695_981_039_346_656_037 ^ UInt64(bitPattern: seed)
        for byte in token.utf8 {
            h ^= UInt64(byte)
            h &*= 1_099_511_628_211
        }
        h = (h ^ (h >> 30)) &* 13_787_848_793_156_543_929
        h = (h ^ (h >> 27)) &* 10_723_151_780_598_845_931
        return h ^ (h >> 31)
    }

    public static func positiveMod(_ value: Float, _ modulus: Float) -> Float {
        guard modulus > 0.0001 else { return 0 }
        let rem = value.truncatingRemainder(dividingBy: modulus)
        return rem < 0 ? rem + modulus : rem
    }

    private static func computeCyclicRingCenters(
        orderedSlots: [HorizonActiveBuildingSlot],
        circumferencePt: Float,
        canvasWidthPt: Float
    ) -> [Float] {
        let n = orderedSlots.count
        if n == 1 {
            let pref = orderedSlots[0].preferredXPt
            let singleX =
                pref > 1
                ? min(canvasWidthPt - 44, max(44, pref))
                : canvasWidthPt * 0.54
            return [singleX]
        }
        let stride = circumferencePt / Float(n)
        return (0..<n).map { idx in (Float(idx) + 0.5) * stride }
    }

    private static func buildOrderedDistinctPlaces(
        orderedSlots: [HorizonActiveBuildingSlot],
        primaryPlaceId: String,
        explicitDistinctPlaces: [String]
    ) -> [String] {
        var out: [String] = []
        let primaryNorm = normalizePlaceId(primaryPlaceId)
        if !primaryNorm.isEmpty { out.append(primaryNorm) }
        for slot in orderedSlots {
            let norm = normalizePlaceId(slot.placeId)
            if !norm.isEmpty && !out.contains(norm) { out.append(norm) }
        }
        for raw in explicitDistinctPlaces {
            let norm = normalizePlaceId(raw)
            if !norm.isEmpty && !out.contains(norm) { out.append(norm) }
        }
        return out
    }

    private static func computeTopClearancePt(
        canvasHeightPt: Float,
        expandFraction: Float,
        reservesTopBroadcastBand: Bool
    ) -> Float {
        let baseMargin = min(34, max(5, canvasHeightPt * (0.08 + 0.05 * expandFraction)))
        guard reservesTopBroadcastBand && expandFraction >= 0.18 else { return baseMargin }
        let stripTop: Float =
            expandFraction < 0.55
            ? 8
            : min(68, max(24, canvasHeightPt * 0.18))
        let stripBottom = min(canvasHeightPt * 0.52, stripTop + 68)
        return max(baseMargin, stripBottom)
    }

    private static func computeOccupantCharacterXs(
        peerIds: [String],
        buildingCenterX: Float,
        buildingWidth: Float
    ) -> [String: Float] {
        guard !peerIds.isEmpty else { return [:] }
        var out: [String: Float] = [:]
        let span = min(30, max(14, buildingWidth * 0.22))
        for (idx, peerId) in peerIds.enumerated() {
            let offset: Float
            if peerIds.count == 1 {
                offset = buildingWidth * 0.06
            } else {
                let frac = Float(idx) / Float(peerIds.count - 1) - 0.5
                offset = frac * 2 * span
            }
            out[peerId] = buildingCenterX + offset
        }
        return out
    }

    private static func buildCyclicTimezoneStops(
        input: HorizonForegroundBuildingInput,
        orderedPlaces: [String],
        atlas: HorizonGeoBiomeAtlas
    ) -> [HorizonTimezoneStop] {
        if input.timezoneStops.count >= 2 {
            let sorted = input.timezoneStops.sorted { $0.xFrac < $1.xFrac }
            if let first = sorted.first, let last = sorted.last,
                last.xFrac < 0.999 || last.utcOffsetMinutes != first.utcOffsetMinutes
            {
                return sorted.enumerated().map { idx, s in
                    HorizonTimezoneStop(
                        xFrac: Float(idx) / Float(sorted.count),
                        utcOffsetMinutes: s.utcOffsetMinutes,
                        cityLabel: s.cityLabel
                    )
                } + [
                    HorizonTimezoneStop(
                        xFrac: 1.0,
                        utcOffsetMinutes: first.utcOffsetMinutes,
                        cityLabel: first.cityLabel
                    )
                ]
            }
            return sorted
        }
        guard orderedPlaces.count >= 2 else { return [] }
        let places = orderedPlaces.compactMap { atlas.resolveById(normalizePlaceId($0)) }
        guard places.count >= 2, let first = places.first else { return [] }
        let n = places.count
        let stops = places.enumerated().map { idx, p in
            HorizonTimezoneStop(
                xFrac: Float(idx) / Float(n),
                utcOffsetMinutes: p.utcOffsetMinutes,
                cityLabel: p.name
            )
        }
        return stops + [
            HorizonTimezoneStop(
                xFrac: 1.0,
                utcOffsetMinutes: first.utcOffsetMinutes,
                cityLabel: first.name
            )
        ]
    }

    private static func resolveSlotSolarLighting(
        slot: HorizonActiveBuildingSlot,
        ringFrac: Float,
        input: HorizonForegroundBuildingInput,
        primaryPlace: HorizonResolvedPlaceBiome?,
        cyclicStops: [HorizonTimezoneStop],
        atlas: HorizonGeoBiomeAtlas
    ) -> (Int, Float) {
        let slotPlace = atlas.resolveById(normalizePlaceId(slot.placeId))
        let localMin: Int
        let rawGlow: Float
        if let slotPlace, let primaryPlace {
            let anchorUtc = input.primaryLocalMinuteOfDay - primaryPlace.utcOffsetMinutes
            localMin = HorizonTimezonePanorama.localMinuteOfDay(
                utcMinutes: anchorUtc,
                utcOffsetMinutes: slotPlace.utcOffsetMinutes
            )
            rawGlow = HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay: localMin)
        } else if cyclicStops.count >= 2, let first = cyclicStops.first {
            let anchorUtc = input.primaryLocalMinuteOfDay - first.utcOffsetMinutes
            let col = HorizonTimezonePanorama.sampleSkyColumn(
                xFrac: ringFrac,
                utcMinutes: anchorUtc,
                stops: cyclicStops
            )
            localMin = col.localMinuteOfDay
            rawGlow = col.nightGlow
        } else {
            localMin = HorizonTimezonePanorama.localMinuteOfDay(
                utcMinutes: input.primaryLocalMinuteOfDay,
                utcOffsetMinutes: 0
            )
            rawGlow = HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay: localMin)
        }
        let glow = min(1, max(0, input.aloneTimeActive ? rawGlow * 0.64 : rawGlow))
        return (localMin, glow)
    }

    public static func resolveSlotBuilding(
        slot: HorizonActiveBuildingSlot,
        ordinal: Int,
        usedIds: Set<String>,
        pack: HorizonBuildingPack
    ) -> HorizonPackBuilding {
        if let raw = slot.explicitBuildingId?.trimmingCharacters(in: .whitespacesAndNewlines),
            !raw.isEmpty,
            let found = pack.byId(raw)
        {
            return found
        }
        let normPlace = normalizePlaceId(slot.placeId)
        let candidates = candidateIdsForStructure(slot.structureWire, normPlace: normPlace, pack: pack)
        for id in candidates {
            if !usedIds.contains(id), let b = pack.byId(id) {
                return b
            }
        }
        if !candidates.isEmpty,
            let b = pack.byId(candidates[ordinal % candidates.count])
        {
            return b
        }
        for id in candidates {
            if let b = pack.byId(id) { return b }
        }
        return pack.buildings[0]
    }

    private static func candidateIdsForStructure(
        _ structureWire: String,
        normPlace: String,
        pack: HorizonBuildingPack
    ) -> [String] {
        switch structureWire {
        case "home", "sleeping":
            let homeCatIds = pack.byCategory(.home).map(\.id)
            let regional = regionalHomeForPlace(normPlace, pack: pack)
            return [regional] + homeCatIds + ["brooklyn_brownstone_stoop", "london_mews_house"]
        case "cafe_bakery":
            if normPlace.hasPrefix("jp/") {
                return ["kyoto_machiya_teahouse", "neighborhood_bakery", "night_diner"]
            }
            return ["neighborhood_bakery", "night_diner", "vinyl_record_store", "cozy_cinema"]
        case "office":
            return [
                "artisan_pottery_studio", "modern_office_tower", "creative_tech_studio",
                "bicycle_workshop", "artisan_woodshop"
            ]
        case "library":
            if normPlace.hasPrefix("kr/") {
                return ["seoul_hanok_pavilion", "corner_bookshop", "university_hall"]
            }
            return ["corner_bookshop", "university_hall", "neighborhood_school", "rooftop_observatory"]
        case "park":
            if normPlace.hasPrefix("jp/") { return ["eastern_temple", "greenhouse_conservatory"] }
            if normPlace.hasPrefix("in/") { return ["hindu_mandir", "greenhouse_conservatory"] }
            return ["greenhouse_conservatory", "flower_florist"]
        case "gym_pool":
            return ["community_dojo", "bicycle_workshop"]
        case "market_bazaar":
            if normPlace.hasPrefix("ma/") {
                return ["marrakech_souk_arch", "corner_bodega", "flower_florist"]
            }
            return ["corner_bodega", "flower_florist", "harbor_warehouse"]
        case "train_subway":
            if normPlace.hasPrefix("no/") { return ["nordic_fjord_boathouse", "post_office"] }
            return ["big_ben_clock_spire", "post_office"]
        case "airport", "travel_tower":
            if normPlace.hasPrefix("fr/") { return ["eiffel_lattice_tower", "golden_gate_arch"] }
            return ["golden_gate_arch", "eiffel_lattice_tower"]
        default:
            return ["neighborhood_bakery", "brooklyn_brownstone_stoop"]
        }
    }

    private static func regionalHomeForPlace(_ normPlace: String, pack: HorizonBuildingPack) -> String {
        let preferred: String
        if normPlace.hasPrefix("jp/") {
            preferred = "home_japanese_machiya_home"
        } else if normPlace.hasPrefix("kr/") {
            preferred = "home_seoul_brick_villa"
        } else if normPlace.hasPrefix("fr/") {
            preferred = "home_parisian_haussmann_flat"
        } else if normPlace.hasPrefix("it/") {
            preferred = "home_italian_terracotta_apartment"
        } else if normPlace.hasPrefix("nl/") {
            preferred = "home_canal_houseboat"
        } else if normPlace.hasPrefix("id/") {
            preferred = "home_tropical_stilt_bungalow"
        } else if normPlace.hasPrefix("no/") || normPlace.hasPrefix("se/") {
            preferred = "home_scandinavian_aframe_cabin"
        } else if normPlace.hasPrefix("ma/") {
            preferred = "moroccan_courtyard_riad"
        } else if normPlace.hasPrefix("ch/") {
            preferred = "swiss_alpine_chalet"
        } else if normPlace.hasPrefix("pt/") {
            preferred = "lisbon_azulejo_townhouse"
        } else if normPlace.hasPrefix("mx/") {
            preferred = "oaxaca_terracotta_courtyard"
        } else if normPlace.hasPrefix("tr/") {
            preferred = "istanbul_wooden_yali"
        } else if normPlace.hasPrefix("gr/") {
            preferred = "santorini_cycladic_dome"
        } else if normPlace.hasPrefix("gb/") || normPlace.hasPrefix("uk/") {
            preferred = "home_english_stone_cottage"
        } else {
            preferred = "brooklyn_brownstone_stoop"
        }
        if pack.byId(preferred) != nil { return preferred }
        if normPlace.hasPrefix("jp/") { return "kyoto_machiya_teahouse" }
        if normPlace.hasPrefix("kr/") { return "seoul_hanok_pavilion" }
        if normPlace.hasPrefix("gb/") || normPlace.hasPrefix("uk/") { return "london_mews_house" }
        return "brooklyn_brownstone_stoop"
    }

    public static func normalizePlaceId(_ rawPlaceId: String) -> String {
        let cleaned = rawPlaceId.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if cleaned.isEmpty { return "" }
        for (aliasPrefix, canonicalPrefix) in placeAliasPrefixes {
            if cleaned == aliasPrefix { return canonicalPrefix }
            if cleaned.hasPrefix(aliasPrefix + "/") {
                return canonicalPrefix + cleaned.dropFirst(aliasPrefix.count)
            }
        }
        return cleaned
    }

    /// Context-aware facing direction for the local user on the Living Horizon and Chat Horizon headers:
    /// faces toward the nearest visible peer, or toward canvas center when solo.
    public static func resolveSelfFacingAngle(
        selfXPt: Float,
        visiblePeerXs: [Float],
        canvasWidthPt: Float
    ) -> MirrorViewAngle {
        let nearestPeerX =
            visiblePeerXs
            .filter(\.isFinite)
            .min(by: { abs($0 - selfXPt) < abs($1 - selfXPt) })
        if let nearestPeerX {
            return nearestPeerX >= selfXPt ? .threeQuarterRight : .threeQuarterLeft
        }
        return selfXPt <= canvasWidthPt * 0.52 ? .threeQuarterRight : .threeQuarterLeft
    }

    /// Context-aware facing direction for a friend character on the Living Horizon and Chat Horizon headers:
    /// faces walk direction when actively strolling in expanded Horizon (`expandFraction >= 0.45` and ambient
    /// motion active); otherwise faces toward self (when on-screen), nearest co-occupant, or canvas center.
    public static func resolvePeerFacingAngle(
        peerXPt: Float,
        selfXPt: Float?,
        coOccupantXs: [Float],
        canvasWidthPt: Float,
        expandFraction: Float,
        walkFacingRight: Bool,
        reduceMotion: Bool,
        ambientMotionActive: Bool = true
    ) -> MirrorViewAngle {
        if expandFraction >= 0.45 && !reduceMotion && ambientMotionActive {
            return walkFacingRight ? .threeQuarterRight : .threeQuarterLeft
        }
        if let selfX = selfXPt,
            selfX.isFinite,
            selfX >= -36,
            selfX <= canvasWidthPt + 36
        {
            return selfX >= peerXPt ? .threeQuarterRight : .threeQuarterLeft
        }
        let nearestCoX =
            coOccupantXs
            .filter({ $0.isFinite && abs($0 - peerXPt) > 0.5 })
            .min(by: { abs($0 - peerXPt) < abs($1 - peerXPt) })
        if let nearestCoX {
            return nearestCoX >= peerXPt ? .threeQuarterRight : .threeQuarterLeft
        }
        return peerXPt <= canvasWidthPt * 0.50 ? .threeQuarterRight : .threeQuarterLeft
    }
}
