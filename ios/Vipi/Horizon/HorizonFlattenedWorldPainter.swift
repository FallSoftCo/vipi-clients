import CoreGraphics
import SwiftUI
import VipiCore

/// Prevents painting the daytime sun disk/rays inside a peer's dusk or night timezone sky band.
enum HorizonSolarVisibilityPolicy {
    nonisolated static func shouldRenderSunDisk(
        isMoonLamp: Bool,
        lampXPt: CGFloat,
        canvasWidthPt: CGFloat,
        timezoneStops: [HorizonTimezoneStop],
        localMinuteOfDay: Int,
        panOffsetPt: CGFloat = 0,
        worldCircumferencePt: CGFloat = 0
    ) -> Bool {
        if isMoonLamp || timezoneStops.count < 2 { return true }
        guard let first = timezoneStops.first else { return true }
        let safeW = max(1, canvasWidthPt)
        let circPt = max(safeW, worldCircumferencePt)
        let ringPt = CGFloat(
            HorizonForegroundBuildingPlanner.positiveMod(Float(lampXPt + panOffsetPt), Float(circPt))
        )
        let frac = Float(min(1, max(0, ringPt / circPt)))
        let anchorUtc = localMinuteOfDay - first.utcOffsetMinutes
        let sample = HorizonTimezonePanorama.sampleCyclicSkyColumn(
            xFrac: frac, utcMinutes: anchorUtc, stops: timezoneStops
        )
        return sample.nightGlow < 0.45 && sample.sunElevation > 0
    }
}

/// Pure SwiftUI `GraphicsContext` painter for the **Horizon v5.1 / v6.2 Seamless Flattened World**.
/// All helpers are `nonisolated static func` for strict Swift 6 `Canvas` concurrency compliance.
enum HorizonFlattenedWorldPainter {
    nonisolated static let defaultPlaceId = "us/ny/nyc/brooklyn/williamsburg"

    nonisolated private static let placeIdPrefixAliases: [(String, String)] = [
        ("us/ny/nyc", "us/nyc"), ("us/ca/la", "us/la"), ("us/ca/napa_valley", "us/napa_valley"),
        ("us/fl/miami", "us/miami"), ("us/or/portland", "us/portland"),
        ("us/il/chicago", "us/chicago"), ("us/ma/boston", "us/boston"),
        ("us/tx/austin", "us/austin"), ("us/co/denver", "us/denver"),
        ("us/hi/honolulu", "us/honolulu")
    ]

    nonisolated static func normalizePlaceId(_ rawPlaceId: String) -> String {
        let cleaned = rawPlaceId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if cleaned.isEmpty { return "" }
        for (aliasPrefix, canonicalPrefix) in placeIdPrefixAliases {
            if cleaned == aliasPrefix { return canonicalPrefix }
            if cleaned.hasPrefix(aliasPrefix + "/") {
                return canonicalPrefix + cleaned.dropFirst(aliasPrefix.count)
            }
        }
        return cleaned
    }

    nonisolated static func resolvePlaceScene(
        _ rawPlaceId: String,
        store: HorizonPlaceSceneStore = .shared
    ) -> HorizonPlaceScene? {
        let normalized = normalizePlaceId(rawPlaceId)
        guard !normalized.isEmpty else { return nil }
        return store.byId(normalized)
    }

    nonisolated static func resolvePlaceScene(
        _ rawPlaceId: String,
        pack: HorizonPlaceScenePack
    ) -> HorizonPlaceScene? {
        let normalized = normalizePlaceId(rawPlaceId)
        guard !normalized.isEmpty else { return nil }
        return pack.byId(normalized)
    }

    nonisolated static func resolveGeoBiomeFallback(
        _ rawPlaceId: String,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.worldAtlasV1
    ) -> HorizonResolvedPlaceBiome? {
        let normalized = normalizePlaceId(rawPlaceId)
        guard !normalized.isEmpty else { return nil }
        return atlas.resolveById(normalized)
    }

    nonisolated static func skyHazeAlpha(forNightGlow nightGlow: CGFloat) -> CGFloat {
        min(1, max(0.14, 1 - min(max(nightGlow, 0), 1) * 0.85))
    }

    nonisolated static func isFullWidthSkyHazeBackdrop(
        layerName: String,
        prim: HorizonPackPrimitive,
        viewBoxW: Float
    ) -> Bool {
        guard layerName == "sky_haze" else { return false }
        if case .rect(let x, _, let w, _, _, _, _, _) = prim {
            return x <= viewBoxW * 0.05 && w >= viewBoxW * 0.9
        }
        return false
    }

    nonisolated private static func isTopClippedSunbeam(
        layerName: String,
        prim: HorizonPackPrimitive,
        originYPt: CGFloat
    ) -> Bool {
        guard layerName == "sky_haze", originYPt > 2 else { return false }
        switch prim {
        case .path(let d, _, _, _):
            return d.contains(",0.0L") || d.contains(",0L")
        case .ellipse(_, _, _, let ry, _, let gradient, _):
            if let grad = gradient, grad.isRadial, ry < grad.radius * 0.55 {
                return true
            }
            return false
        default:
            return false
        }
    }

    nonisolated static func isNightSuppressedSkyGlow(
        layerName: String,
        prim: HorizonPackPrimitive
    ) -> Bool {
        guard layerName == "sky_haze" else { return false }
        switch prim {
        case .path(let d, _, let gradient, _):
            return gradient != nil && (d.contains(",0.0L") || d.contains(",0L"))
        case .ellipse(_, _, _, _, _, let gradient, _):
            return gradient?.isRadial == true
        default:
            return false
        }
    }

    nonisolated static func computeSolarNightGlow(
        localMinuteOfDay: Int,
        aloneTimeActive: Bool = false
    ) -> CGFloat {
        let base = CGFloat(
            min(1, max(0, HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay: localMinuteOfDay))))
        return aloneTimeActive ? min(1, max(0, base * 0.64)) : base
    }

    nonisolated static func layerVerticalParallaxUnits(layerName: String, expandFraction: CGFloat) -> CGFloat {
        let collapse = 1 - min(max(expandFraction, 0), 1)
        switch layerName {
        case "sky_haze": return collapse * 14
        case "far_horizon": return collapse * 11
        case "mid_water": return collapse * 6
        case "mid_landmark": return collapse * 4.5
        default: return 0
        }
    }

    nonisolated static func computePlaceSceneViewport(
        canvasWidthPt: CGFloat,
        canvasHeightPt: CGFloat,
        expandFraction: CGFloat,
        viewBoxW: CGFloat = 960,
        viewBoxH: CGFloat = 320,
        sceneGroundY: CGFloat = 232
    ) -> HorizonPlaceSceneViewport {
        let e = min(max(expandFraction, 0), 1)
        let safeW = max(canvasWidthPt, 160)
        let safeH = max(canvasHeightPt, 64)
        let vbW = max(viewBoxW, 1)
        let vbH = max(viewBoxH, 1)
        let walkFrac = HorizonSceneGeometry.lerpCGFloat(0.81, 0.85, e)
        let footYPt = safeH * walkFrac
        let walkSceneY = min(sceneGroundY + 11, vbH - 12)
        let widthFitScale = safeW / vbW
        let heightTargetScale = (safeH * HorizonSceneGeometry.lerpCGFloat(1.16, 0.50, e)) / vbH
        let scale = max(widthFitScale, heightTargetScale)
        let originX = (safeW - vbW * scale) * 0.5
        let originY = footYPt - walkSceneY * scale
        let charH = HorizonSceneGeometry.lerpCGFloat(40, 68, e)
        return HorizonPlaceSceneViewport(
            scalePtPerUnit: scale,
            originXPt: originX,
            originYPt: originY,
            promenadeFootYPt: footYPt,
            promenadeFootFraction: walkFrac,
            characterHeightPt: charH,
            sceneBottomYPt: originY + vbH * scale
        )
    }

    nonisolated static func resolveFocusedPeerAnchorXFrac(
        layout: HorizonSceneLayout,
        focusedPeerId: String?,
        peerCharacterXOverrides: [String: Float] = [:]
    ) -> CGFloat {
        guard let focusedPeerId, !focusedPeerId.isEmpty,
            let orb = layout.peerOrbs.first(where: { $0.peerId == focusedPeerId })
        else { return 0.5 }
        let cx = peerCharacterXOverrides[focusedPeerId].map { CGFloat($0) } ?? orb.centerXPt
        return min(0.86, max(0.14, cx / max(160, layout.canvasWidthPt)))
    }

    nonisolated static func distinctNormalizedPlaceIds(
        primaryPlaceId: String,
        peerPlaceIds: [String]
    ) -> [String] {
        var out: [String] = []
        for raw in [primaryPlaceId] + peerPlaceIds {
            let norm = normalizePlaceId(raw)
            if !norm.isEmpty && !out.contains(norm) {
                out.append(norm)
                if out.count == 4 { break }
            }
        }
        return out
    }
    nonisolated static func terrainStyle(for surface: String) -> HorizonTerrainStyle {
        switch surface {
        case "granite_avenue": return .rainBoulevard
        case "brick_cobble", "cast_iron_cobble": return .irregularCobbles
        case "brownstone_sidewalk", "neighborhood_sidewalk": return .flagstoneTreeWalk
        case "gravel_trail": return .alpineMeadowStream
        case "packed_earth_oasis": return .desertSandOasis
        case "fan_cobble": return .tobiIshiGarden
        case "timber_boardwalk": return .timberPierWater
        case "dirt_lane": return .countryDirtMedian
        case "bamboo_boardwalk": return .bambooLotusTerrace
        default: return .flagstoneTreeWalk
        }
    }

    nonisolated static func drawBlendedSkyColumns(
        zones: [HorizonBiomeBlendZone],
        utcMinutes: Int,
        columnWidth: CGFloat = 8,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !zones.isEmpty else { return }
        let stops = zones.map {
            HorizonTimezoneStop(xFrac: $0.xFrac, utcOffsetMinutes: $0.utcOffsetMinutes, cityLabel: $0.place.name)
        }
        drawTimezoneStopsSkyColumns(
            stops: stops, utcMinutes: utcMinutes, columnWidth: columnWidth, in: &context, size: size)
    }

    nonisolated static func drawTimezoneStopsSkyColumns(
        stops: [HorizonTimezoneStop],
        utcMinutes: Int,
        columnWidth: CGFloat = 8,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !stops.isEmpty else { return }
        var x: CGFloat = 0
        while x < size.width {
            let frac = Float(min(1, max(0, (x + columnWidth * 0.5) / max(1, size.width))))
            let s = HorizonTimezonePanorama.sampleSkyColumn(xFrac: frac, utcMinutes: utcMinutes, stops: stops)
            context.fill(
                Path(CGRect(x: x, y: 0, width: columnWidth + 1, height: size.height)),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: argb(s.zenithArgb), location: 0.0),
                        .init(color: argb(s.midArgb), location: 0.5),
                        .init(color: argb(s.horizonArgb), location: 1.0)
                    ]),
                    startPoint: CGPoint(x: x, y: 0),
                    endPoint: CGPoint(x: x, y: size.height)
                )
            )
            x += columnWidth
        }
    }

    nonisolated static func drawBlendedGroundPlane(
        zones: [HorizonBiomeBlendZone],
        groundY: CGFloat,
        columnWidth: CGFloat = 10,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !zones.isEmpty else { return }
        var x: CGFloat = 0
        let h = max(1, size.height - groundY)
        while x < size.width {
            let frac = Float(min(1, max(0, (x + columnWidth * 0.5) / max(1, size.width))))
            let sample = HorizonBiomeBlender.sample(xFrac: frac, zones: zones)
            var r: Double = 0
            var g: Double = 0
            var b: Double = 0
            for i in 0..<zones.count {
                let w = Double(sample.weights[i])
                let rgb = surfaceRgb(zones[i].place.foregroundSurface)
                r += rgb.0 * w
                g += rgb.1 * w
                b += rgb.2 * w
            }
            context.fill(
                Path(CGRect(x: x, y: groundY, width: columnWidth + 1, height: h)),
                with: .color(Color(.sRGB, red: r, green: g, blue: b, opacity: 1.0))
            )
            x += columnWidth
        }
        var lip = Path()
        lip.move(to: CGPoint(x: 0, y: groundY))
        lip.addCurve(
            to: CGPoint(x: size.width, y: groundY),
            control1: CGPoint(x: size.width * 0.30, y: groundY - 2),
            control2: CGPoint(x: size.width * 0.70, y: groundY + 2)
        )
        lip.addLine(to: CGPoint(x: size.width, y: groundY + 4))
        lip.addLine(to: CGPoint(x: 0, y: groundY + 4))
        lip.closeSubpath()
        context.fill(lip, with: .color(Color(.sRGB, red: 1.0, green: 0.96, blue: 0.89, opacity: 0.22)))
    }

    nonisolated static func featheredZoneAlpha(xFrac: Float, zoneCenter: Float, halfSpan: Float) -> Float {
        let dist = abs(xFrac - zoneCenter)
        if dist >= halfSpan { return 0 }
        return min(1, max(0, (1 + cos((dist / max(0.001, halfSpan)) * .pi)) * 0.5))
    }

    nonisolated static func surfaceRgb(_ surface: String) -> (Double, Double, Double) {
        let hex: Int
        switch surface {
        case "granite_avenue": hex = 0x2B283B
        case "brick_cobble", "cast_iron_cobble": hex = 0x8C6B5E
        case "brownstone_sidewalk": hex = 0xBDA995
        case "timber_boardwalk": hex = 0x3E7892
        case "packed_earth_oasis": hex = 0xD6A070
        case "gravel_trail": hex = 0x6B845E
        case "dirt_lane": hex = 0x7D925A
        case "bamboo_boardwalk": hex = 0x24463A
        case "fan_cobble": hex = 0x9C988E
        default: hex = 0xC2B6A8
        }
        return (
            Double((hex >> 16) & 0xFF) / 255.0,
            Double((hex >> 8) & 0xFF) / 255.0,
            Double(hex & 0xFF) / 255.0
        )
    }

    nonisolated static func terrainWireName(for style: HorizonTerrainStyle) -> String {
        switch style {
        case .rainBoulevard: return "rain_boulevard"
        case .irregularCobbles: return "irregular_cobbles"
        case .flagstoneTreeWalk: return "flagstone_tree_walk"
        case .alpineMeadowStream: return "alpine_meadow_stream"
        case .desertSandOasis: return "desert_sand_oasis"
        case .tobiIshiGarden: return "tobi_ishi_garden"
        case .timberPierWater: return "timber_pier_water"
        case .countryDirtMedian: return "country_dirt_median"
        case .bambooLotusTerrace: return "bamboo_lotus_terrace"
        }
    }

    nonisolated static func drawConnector(
        _ resolved: HorizonResolvedConnector,
        seamX: CGFloat,
        groundY: CGFloat,
        targetWidth: CGFloat,
        nightGlow: CGFloat = 0,
        opacity: CGFloat = 1,
        in context: inout GraphicsContext
    ) {
        let conn = resolved.connector
        let vbW = max(1, CGFloat(conn.viewBoxW))
        let vbH = max(1, CGFloat(conn.viewBoxH))
        let scale = targetWidth / vbW
        let alphaScale = min(max(opacity, 0), 1)
        guard alphaScale > 0.005 else { return }

        context.drawLayer { layerCtx in
            layerCtx.translateBy(x: seamX, y: groundY - CGFloat(conn.groundY) * scale)
            layerCtx.scaleBy(x: resolved.mirrored ? -scale : scale, y: scale)
            layerCtx.translateBy(x: -vbW * 0.5, y: 0)

            for prim in conn.primitives {
                HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: alphaScale, in: &layerCtx)
            }
            let glow = min(max(nightGlow, 0), 1)
            if glow > 0.01 && !conn.litPrimitives.isEmpty {
                let litAlpha = alphaScale * glow
                for prim in conn.litPrimitives {
                    HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: litAlpha, in: &layerCtx)
                }
            }
            // Feather connector left/right edges so side ground aprons melt cleanly into adjacent biomes.
            layerCtx.blendMode = .destinationIn
            layerCtx.fill(
                Path(CGRect(x: 0, y: 0, width: vbW, height: vbH)),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: .clear, location: 0.0),
                        .init(color: .black.opacity(0.6), location: 0.14),
                        .init(color: .black, location: 0.28),
                        .init(color: .black, location: 0.72),
                        .init(color: .black.opacity(0.6), location: 0.86),
                        .init(color: .clear, location: 1.0)
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: vbW, y: 0)
                )
            )
        }
    }

    nonisolated static func drawPlaceScene(
        _ scene: HorizonPlaceScene,
        layerOrder: [String] = HorizonPlaceSceneStore.shared.layerOrder,
        nightGlow: CGFloat = 0,
        opacity: CGFloat = 1,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let alphaScale = min(max(opacity, 0), 1)
        guard alphaScale > 0.005 else { return }
        var ctx = context
        ctx.scaleBy(x: size.width / max(1, CGFloat(scene.viewBoxW)), y: size.height / max(1, CGFloat(scene.viewBoxH)))
        let glow = min(max(nightGlow, 0), 1)
        for layer in layerOrder {
            let la = layer == "lit_night" ? alphaScale * glow : alphaScale
            guard la > 0.005 else { continue }
            for prim in scene.layerPrimitives(layer) {
                HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: la, in: &ctx)
            }
        }
    }

    nonisolated static func drawResponsivePlaceScene(
        _ scene: HorizonPlaceScene,
        viewport: HorizonPlaceSceneViewport,
        localMinuteOfDay: Int,
        expandFraction: CGFloat,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Bool = false,
        layerOrder: [String] = HorizonPlaceSceneStore.shared.layerOrder,
        includeSolarGlaze: Bool = true,
        skipSkyHazeBackdrop: Bool = false,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let scale = viewport.scalePtPerUnit
        let ox = viewport.originXPt
        let oy = viewport.originYPt
        if viewport.sceneBottomYPt < size.height + 1 {
            let (topCol, botCol) = extractBottomGroundColors(scene)
            let topY = max(0, viewport.sceneBottomYPt - 2)
            let rect = CGRect(x: 0, y: topY, width: size.width, height: max(1, size.height - topY))
            context.fill(
                Path(rect),
                with: .linearGradient(
                    Gradient(colors: [topCol, botCol]),
                    startPoint: CGPoint(x: 0, y: topY),
                    endPoint: CGPoint(x: 0, y: max(topY + 1, size.height))
                )
            )
        }

        let rawGlow = CGFloat(
            min(1, max(0, HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay: localMinuteOfDay))))
        let skyHazeAlpha = Self.skyHazeAlpha(forNightGlow: rawGlow)
        for layer in layerOrder where layer != "lit_night" {
            let prims = scene.layerPrimitives(layer)
            guard !prims.isEmpty else { continue }
            let layerAlpha: CGFloat = layer == "sky_haze" ? skyHazeAlpha : 1.0
            let parallaxY = layerVerticalParallaxUnits(layerName: layer, expandFraction: expandFraction)
            var layerCtx = context
            layerCtx.translateBy(x: ox, y: oy + parallaxY * scale)
            layerCtx.scaleBy(x: scale, y: scale)
            for prim in prims {
                if skipSkyHazeBackdrop
                    && isFullWidthSkyHazeBackdrop(layerName: layer, prim: prim, viewBoxW: scene.viewBoxW)
                {
                    continue
                }
                if isTopClippedSunbeam(layerName: layer, prim: prim, originYPt: oy) { continue }
                if rawGlow >= 0.45 && isNightSuppressedSkyGlow(layerName: layer, prim: prim) { continue }
                HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: layerAlpha, in: &layerCtx)
            }
        }

        if includeSolarGlaze {
            drawSolarAndSanctuaryGlaze(
                localMinuteOfDay: localMinuteOfDay,
                aloneTimeActive: aloneTimeActive,
                skyWash: skyWash,
                in: &context,
                size: size
            )
        }

        let glow = computeSolarNightGlow(localMinuteOfDay: localMinuteOfDay, aloneTimeActive: aloneTimeActive)
        let litPrims = scene.layerPrimitives("lit_night")
        if glow > 0.005 && !litPrims.isEmpty {
            var litCtx = context
            litCtx.translateBy(x: ox, y: oy)
            litCtx.scaleBy(x: scale, y: scale)
            for prim in litPrims {
                HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: glow, in: &litCtx)
            }
        }
    }

    nonisolated static func drawGeoBiomeFallbackScene(
        _ place: HorizonResolvedPlaceBiome,
        viewport: HorizonPlaceSceneViewport,
        localMinuteOfDay: Int,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Bool = false,
        buildingPack: HorizonBuildingPack = HorizonBuildingPackCodec.buildingsPackV1,
        includeSolarGlaze: Bool = true,
        segmentLeftPt: CGFloat = 0,
        segmentWidthPt: CGFloat? = nil,
        renderScale: CGFloat = 2.0,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let groundTop = viewport.promenadeFootYPt - 10
        drawBlendedGroundPlane(
            zones: [HorizonBiomeBlendZone(xFrac: 0.5, place: place)],
            groundY: groundTop,
            in: &context,
            size: size
        )
        let profile = place.baseBiome.profile
        let signature = place.signatureBuildings.compactMap { buildingPack.byId($0) }
        let pool = !signature.isEmpty ? signature : buildingPack.forBiome(profile.defaultDensity)
        guard !pool.isEmpty else { return }

        let minCount = max(2, profile.minStructures)
        let maxCount = max(minCount, min(6, profile.maxStructures))
        let count = min(max(pool.count, minCount), maxCount)
        let glow = computeSolarNightGlow(localMinuteOfDay: localMinuteOfDay, aloneTimeActive: aloneTimeActive)
        let safeSegW = max(1, segmentWidthPt ?? size.width)
        let targetWidth = min(max(safeSegW / (CGFloat(count) + 0.4), 72), 168)

        for idx in 0..<count {
            let bld = pool[idx % pool.count]
            let frac = (CGFloat(idx) + 0.5) / CGFloat(count)
            let cx = segmentLeftPt + safeSegW * (0.08 + frac * 0.84)
            HorizonBuildingPackPainter.draw(
                bld,
                centerX: cx,
                baselineY: groundTop + 2,
                targetWidth: targetWidth,
                nightGlow: glow,
                opacity: 1,
                renderScale: renderScale,
                in: &context
            )
        }

        if includeSolarGlaze {
            drawSolarAndSanctuaryGlaze(
                localMinuteOfDay: localMinuteOfDay,
                aloneTimeActive: aloneTimeActive,
                skyWash: skyWash,
                in: &context,
                size: size
            )
        }
    }

    struct MultiBiomeSliceWindow: Equatable, Sendable {
        let leftPt: CGFloat
        let rightPt: CGFloat
        let fadeInStartPt: CGFloat
        let fadeInEndPt: CGFloat
        var hasLeftFeather: Bool { fadeInEndPt > fadeInStartPt }
    }

    nonisolated static func computeMultiBiomeSliceWindow(
        index: Int,
        count: Int,
        totalWidthPt: CGFloat,
        overlapFraction: CGFloat = 0.36
    ) -> MultiBiomeSliceWindow {
        let safeCount = max(count, 1)
        let segW = totalWidthPt / CGFloat(safeCount)
        let halfBlend = max(0, segW * (min(max(overlapFraction, 0), 0.45) * 0.5))
        let leftPt = max(0, CGFloat(index) * segW - (index > 0 ? halfBlend : 0))
        let rightPt = min(totalWidthPt, CGFloat(index + 1) * segW + (index < safeCount - 1 ? halfBlend : 0))
        let fadeStart = index > 0 ? leftPt : 0
        let fadeEnd = index > 0 ? min(CGFloat(index) * segW + halfBlend, rightPt) : 0
        return MultiBiomeSliceWindow(
            leftPt: leftPt,
            rightPt: rightPt,
            fadeInStartPt: fadeStart,
            fadeInEndPt: fadeEnd
        )
    }

    nonisolated static func drawMultiPlacePanorama(
        placeIds: [String],
        viewport: HorizonPlaceSceneViewport,
        localMinuteOfDay: Int,
        expandFraction: CGFloat,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Bool = false,
        store: HorizonPlaceSceneStore = .shared,
        renderScale: CGFloat = 2.0,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !placeIds.isEmpty else { return }
        let primaryOffset = resolveGeoBiomeFallback(placeIds[0])?.utcOffsetMinutes ?? 0
        let anchorUtc = localMinuteOfDay - primaryOffset
        let segW = size.width / CGFloat(placeIds.count)
        var terrains: [String] = []

        for (idx, pid) in placeIds.enumerated() {
            let geo = resolveGeoBiomeFallback(pid)
            let rawMin = anchorUtc + (geo?.utcOffsetMinutes ?? primaryOffset)
            let stopMin = ((rawMin % 1440) + 1440) % 1440
            let scene = resolvePlaceScene(pid, store: store)
            terrains.append(terrainWireName(for: terrainStyle(for: geo?.foregroundSurface ?? "brownstone_sidewalk")))
            let slice = computeMultiBiomeSliceWindow(
                index: idx,
                count: placeIds.count,
                totalWidthPt: size.width
            )
            let clipRect = CGRect(
                x: slice.leftPt,
                y: 0,
                width: max(1, slice.rightPt - slice.leftPt),
                height: size.height
            )
            if !slice.hasLeftFeather {
                var sliceCtx = context
                sliceCtx.clip(to: Path(clipRect))
                if let scene {
                    drawResponsivePlaceScene(
                        scene, viewport: viewport, localMinuteOfDay: stopMin, expandFraction: expandFraction,
                        skyWash: skyWash, aloneTimeActive: aloneTimeActive, layerOrder: store.layerOrder,
                        in: &sliceCtx, size: size)
                } else if let geo {
                    drawGeoBiomeFallbackScene(
                        geo, viewport: viewport, localMinuteOfDay: stopMin, skyWash: skyWash,
                        aloneTimeActive: aloneTimeActive, renderScale: renderScale,
                        in: &sliceCtx, size: size)
                }
            } else {
                context.drawLayer { layerCtx in
                    layerCtx.clip(to: Path(clipRect))
                    if let scene {
                        drawResponsivePlaceScene(
                            scene, viewport: viewport, localMinuteOfDay: stopMin, expandFraction: expandFraction,
                            skyWash: skyWash, aloneTimeActive: aloneTimeActive, layerOrder: store.layerOrder,
                            in: &layerCtx, size: size)
                    } else if let geo {
                        drawGeoBiomeFallbackScene(
                            geo, viewport: viewport, localMinuteOfDay: stopMin, skyWash: skyWash,
                            aloneTimeActive: aloneTimeActive, renderScale: renderScale,
                            in: &layerCtx, size: size)
                    }
                    let sliceWidth = max(1, slice.rightPt - slice.leftPt)
                    let endLoc = min(1.0, max(0.01, (slice.fadeInEndPt - slice.leftPt) / sliceWidth))
                    layerCtx.blendMode = .destinationIn
                    layerCtx.fill(
                        Path(clipRect),
                        with: .linearGradient(
                            Gradient(stops: [
                                .init(color: .clear, location: 0.0),
                                .init(color: .white.opacity(0.5), location: endLoc * 0.5),
                                .init(color: .white, location: endLoc),
                                .init(color: .white, location: 1.0)
                            ]),
                            startPoint: CGPoint(x: slice.leftPt, y: 0),
                            endPoint: CGPoint(x: slice.rightPt, y: 0)
                        )
                    )
                }
            }
        }
        let connW = min(88, segW * 0.55)
        for seamIdx in 1..<placeIds.count {
            guard
                let conn = HorizonConnectorPackCodec.connectorsPackV1.resolveConnector(
                    leftTerrain: terrains[seamIdx - 1], rightTerrain: terrains[seamIdx])
            else { continue }
            let rightOff = resolveGeoBiomeFallback(placeIds[seamIdx])?.utcOffsetMinutes ?? primaryOffset
            let seamMin = (((anchorUtc + rightOff) % 1440) + 1440) % 1440
            drawConnector(
                conn, seamX: CGFloat(seamIdx) * segW, groundY: viewport.promenadeFootYPt, targetWidth: connW,
                nightGlow: computeSolarNightGlow(localMinuteOfDay: seamMin, aloneTimeActive: aloneTimeActive),
                opacity: 0.94, in: &context)
        }
    }

    nonisolated static func drawSolarAndSanctuaryGlaze(
        localMinuteOfDay: Int,
        aloneTimeActive: Bool,
        skyWash: HorizonSkyWash,
        alphaScale: Double = 1.0,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let clampedScale = min(1.0, max(0.0, alphaScale))
        let mod = ((localMinuteOfDay % 1440) + 1440) % 1440
        let h = Double(mod) / 60.0
        let (glazeHex, rawGlazeAlpha): (UInt32, Double)
        if h < 5.0 || h >= 20.75 {
            (glazeHex, rawGlazeAlpha) = (0xFF14_112B, 0.40)
        } else if h < 7.75 {
            let u = 1.0 - min(1.0, max(0.0, (h - 5.0) / 2.75))
            (glazeHex, rawGlazeAlpha) = (0xFF3E_3058, 0.26 * u)
        } else if h < 16.0 {
            (glazeHex, rawGlazeAlpha) = (0xFFEA_F4FA, 0.04)
        } else if h < 19.0 {
            let peak = 1.0 - min(1.0, max(0.0, abs((h - 17.5) / 1.5)))
            (glazeHex, rawGlazeAlpha) = (0xFFFF_B46E, 0.11 * peak)
        } else {
            let u = min(1.0, max(0.0, (h - 19.0) / 1.75))
            (glazeHex, rawGlazeAlpha) = (0xFF1D_173B, 0.14 + 0.26 * u)
        }
        let glazeAlpha = rawGlazeAlpha * clampedScale
        let rect = CGRect(origin: .zero, size: size)
        if glazeAlpha > 0.005 {
            context.fill(
                Path(rect),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: rgba(glazeHex, alpha: 0), location: 0.0),
                        .init(color: rgba(glazeHex, alpha: 0), location: 0.32),
                        .init(color: rgba(glazeHex, alpha: glazeAlpha * 0.56), location: 0.64),
                        .init(color: rgba(glazeHex, alpha: glazeAlpha), location: 1.0)
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: 0, y: max(1, size.height))
                )
            )
        }
        if aloneTimeActive {
            let v = skyWash.lowerMidArgb
            context.fill(
                Path(rect),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: rgba(v, alpha: 0), location: 0.0),
                        .init(color: rgba(v, alpha: 0.06 * clampedScale), location: 0.30),
                        .init(color: rgba(v, alpha: 0.20 * clampedScale), location: 0.65),
                        .init(color: rgba(v, alpha: 0.28 * clampedScale), location: 1.0)
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: 0, y: max(1, size.height))
                )
            )
        }
    }

    nonisolated private static func extractBottomGroundColors(_ scene: HorizonPlaceScene) -> (Color, Color) {
        let gs = scene.layerPrimitives("ground_surface")
        var chosenHex: String?
        for prim in gs.reversed() {
            if case .rect(_, let y, let w, let h, _, let fillHex, let grad, _) = prim,
                w >= scene.viewBoxW * 0.8 && y + h >= scene.viewBoxH - 4
            {
                chosenHex = grad?.stops.max(by: { $0.offset < $1.offset })?.hex ?? fillHex
                if chosenHex != nil { break }
            }
        }
        if chosenHex == nil, let first = gs.first {
            switch first {
            case .rect(_, _, _, _, _, let f, let g, _),
                .ellipse(_, _, _, _, let f, let g, _),
                .path(_, let f, let g, _):
                chosenHex = g?.stops.last?.hex ?? f
            }
        }
        let hexStr = (chosenHex ?? "4E423E").trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(
            of: "#", with: "")
        let rgb = Int(hexStr, radix: 16) ?? 0x4E423E
        let r = Double((rgb >> 16) & 0xFF) / 255.0
        let g = Double((rgb >> 8) & 0xFF) / 255.0
        let b = Double(rgb & 0xFF) / 255.0
        return (
            Color(.sRGB, red: r, green: g, blue: b, opacity: 1.0),
            Color(.sRGB, red: r * 0.82, green: g * 0.82, blue: b * 0.84, opacity: 1.0)
        )
    }

    nonisolated private static func rgba(_ v: UInt32, alpha: Double) -> Color {
        Color(
            .sRGB, red: Double((v >> 16) & 0xFF) / 255.0,
            green: Double((v >> 8) & 0xFF) / 255.0, blue: Double(v & 0xFF) / 255.0, opacity: alpha)
    }

    nonisolated private static func argb(_ v: UInt32) -> Color {
        rgba(v, alpha: Double((v >> 24) & 0xFF) / 255.0)
    }
}
