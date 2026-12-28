import CoreGraphics
import SwiftUI
import VipiCore

/// Shared SwiftUI `GraphicsContext` painter & 360° cyclic promenade adapter for foreground active
/// routine buildings (`HorizonForegroundBuildingPlanner`) seated flush on `promenadeFootYPt` over
/// the background `HorizonPlaceScene` biome across Floors `0`, `+0.5`, `+1`, `"Me"` Beat 3/4, and
/// the fixed `92pt` Participant-Filtered Chat Horizon.
enum HorizonForegroundBuildingPainter {
    nonisolated static let emptyPlan = HorizonForegroundBuildingPlan(
        placements: [],
        peerCharacterXOverrides: [:],
        visiblePeerIds: [],
        selfPlacement: nil,
        worldCircumferencePt: 360,
        wrappedPanOffsetPt: 0,
        totalLotCount: 0,
        orderedPlaceIds: []
    )

    nonisolated static func buildForegroundPlan(
        state: LivingHorizonUiState,
        layout: HorizonSceneLayout,
        placeViewport: HorizonPlaceSceneViewport,
        distinctPlaceIds: [String],
        activeStudioScene: Bool,
        effectivePanOffsetPt: CGFloat? = nil
    ) -> HorizonForegroundBuildingPlan {
        guard activeStudioScene else { return emptyPlan }
        let panPt = Float(effectivePanOffsetPt ?? state.panOffsetPt)
        var slots: [HorizonActiveBuildingSlot] = []

        let trimmedSelf = state.selfActiveBuildingId?.trimmingCharacters(in: .whitespacesAndNewlines)
        let hasSelf = (trimmedSelf?.isEmpty == false)
        if let selfId = trimmedSelf, !selfId.isEmpty {
            let selfX: CGFloat
            if state.peers.isEmpty {
                selfX = layout.canvasWidthPt * 0.56
            } else if layout.isRtl {
                selfX = layout.canvasWidthPt * 0.80
            } else {
                selfX = layout.canvasWidthPt * 0.20
            }
            slots.append(
                HorizonActiveBuildingSlot(
                    slotId: "self",
                    explicitBuildingId: selfId,
                    structureWire: "home",
                    placeId: state.placeId,
                    preferredXPt: Float(selfX),
                    occupantPeerIds: [],
                    isSelf: true
                )
            )
        }

        let activePeers: [(HorizonPeerPresence, HorizonStructureId)] = state.peers.compactMap { p in
            guard let st = p.resolvedStructure(nowMs: 0) else { return nil }
            return (p, st)
        }
        if !activePeers.isEmpty {
            slots.append(
                contentsOf: buildPeerSlots(
                    activePeers: activePeers,
                    state: state,
                    layout: layout,
                    distinctPlaceIds: distinctPlaceIds,
                    hasSelf: hasSelf
                )
            )
        }
        guard !slots.isEmpty else { return emptyPlan }
        return HorizonForegroundBuildingPlanner.plan(
            HorizonForegroundBuildingInput(
                canvasWidthPt: Float(layout.canvasWidthPt),
                canvasHeightPt: Float(layout.canvasHeightPt),
                promenadeFootYPt: Float(placeViewport.promenadeFootYPt),
                characterHeightPt: Float(placeViewport.characterHeightPt),
                expandFraction: Float(layout.expandFraction),
                primaryLocalMinuteOfDay: state.localMinuteOfDay,
                primaryPlaceId: state.placeId,
                aloneTimeActive: state.aloneTimeActive,
                reservesTopBroadcastBand: state.showInSpaceBroadcastStrip
                    && !state.broadcastItems.isEmpty
                    && layout.expandFraction >= 0.18,
                distinctPlaceIds: distinctPlaceIds,
                timezoneStops: state.timezoneStops,
                panOffsetPt: panPt,
                sessionSeed: state.sessionSeed,
                slots: slots
            )
        )
    }

    nonisolated private static func buildPeerSlots(
        activePeers: [(HorizonPeerPresence, HorizonStructureId)],
        state: LivingHorizonUiState,
        layout: HorizonSceneLayout,
        distinctPlaceIds: [String],
        hasSelf: Bool
    ) -> [HorizonActiveBuildingSlot] {
        let placeOffset = (hasSelf && distinctPlaceIds.count >= 2) ? 1 : 0
        var groupedKeys: [String] = []
        var grouped: [String: [(HorizonPeerPresence, HorizonStructureId)]] = [:]
        for (idx, pair) in activePeers.enumerated() {
            let (peer, structId) = pair
            let explicitBldg =
                state.peerBuildingIds[peer.peerId]?.trimmingCharacters(
                    in: .whitespacesAndNewlines) ?? ""
            let rawPeerPlace = state.peerPlaceByPeerId[peer.peerId]?.trimmingCharacters(
                in: .whitespacesAndNewlines)
            let peerPlace: String
            if let rawPeerPlace, !rawPeerPlace.isEmpty {
                peerPlace = rawPeerPlace
            } else if distinctPlaceIds.isEmpty {
                peerPlace = state.placeId
            } else {
                peerPlace = distinctPlaceIds[(idx + placeOffset) % distinctPlaceIds.count]
            }
            let normPlace = HorizonFlattenedWorldPainter.normalizePlaceId(peerPlace)
            let baseKey = "\(normPlace)|\(structId.rawValue)|\(explicitBldg)"
            var bucketIdx = 0
            while (grouped["\(baseKey)#\(bucketIdx)"]?.count ?? 0) >= 2 {
                bucketIdx += 1
            }
            let fullKey = "\(baseKey)#\(bucketIdx)"
            if grouped[fullKey] == nil {
                groupedKeys.append(fullKey)
                grouped[fullKey] = []
            }
            grouped[fullKey]?.append(pair)
        }
        return groupedKeys.compactMap { fullKey in
            guard let members = grouped[fullKey], let first = members.first else { return nil }
            let firstPeer = first.0
            let structId = first.1
            let explicitBldg = members.compactMap { p, _ in
                state.peerBuildingIds[p.peerId]?.trimmingCharacters(in: .whitespacesAndNewlines)
            }.first(where: { !$0.isEmpty })
            let rawPlace = String(
                fullKey.split(separator: "|", omittingEmptySubsequences: false).first ?? ""
            )
            let slotPlace = rawPlace.isEmpty ? state.placeId : rawPlace
            let orbX =
                layout.peerOrbs.first(where: { $0.peerId == firstPeer.peerId })?.centerXPt
                ?? (layout.canvasWidthPt * 0.5)
            return HorizonActiveBuildingSlot(
                slotId: "lot_\(firstPeer.peerId)_\(structId.rawValue)",
                explicitBuildingId: explicitBldg,
                structureWire: structId.rawValue,
                placeId: slotPlace,
                preferredXPt: Float(orbX),
                occupantPeerIds: members.map { $0.0.peerId },
                isSelf: false
            )
        }
    }

    nonisolated static func alignPeerOrbs(
        _ peerOrbs: [HorizonPeerOrbLayout],
        plan: HorizonForegroundBuildingPlan
    ) -> [HorizonPeerOrbLayout] {
        guard plan.totalLotCount > 0, !plan.peerCharacterXOverrides.isEmpty else {
            return peerOrbs
        }
        return peerOrbs.compactMap { orb in
            guard plan.visiblePeerIds.contains(orb.peerId) else { return nil }
            guard let overrideX = plan.peerCharacterXOverrides[orb.peerId] else { return orb }
            return HorizonPeerOrbLayout(
                peerId: orb.peerId,
                displayName: orb.displayName,
                monogram: orb.monogram,
                structureId: orb.structureId,
                centerXPt: CGFloat(overrideX),
                centerYPt: orb.centerYPt,
                diameterPt: orb.diameterPt,
                avatarSlot: orb.avatarSlot,
                avatarJpeg: orb.avatarJpeg,
                isWalkieReady: orb.isWalkieReady,
                audioRippleRings: orb.audioRippleRings,
                showsChatterBubble: orb.showsChatterBubble
            )
        }
    }

    /// Linear feather alpha (`0 -> 0.5 -> 1`) across `[segLeft - feather, segLeft + feather]`
    /// with unclipped endpoints so wrap seams match identically (`0.5` at both `x = 0` and `x = circPt`).
    nonisolated static func cyclicSliceFeatherAlpha(x: CGFloat, segLeft: CGFloat, feather: CGFloat) -> CGFloat {
        guard feather.isFinite, feather > 0.001 else { return 1 }
        return min(max((x - (segLeft - feather)) / (2 * feather), 0), 1)
    }

    nonisolated static func drawCyclicTimezoneSkyColumns(
        stops: [HorizonTimezoneStop],
        utcMinutes: Int,
        worldCircumferencePt: CGFloat,
        panOffsetPt: CGFloat,
        columnWidth: CGFloat = 8,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !stops.isEmpty else { return }
        let sorted = stops.sorted { $0.xFrac < $1.xFrac }
        guard let first = sorted.first, let last = sorted.last else { return }
        let cyclicStops: [HorizonTimezoneStop]
        if sorted.count >= 2 && (last.xFrac < 0.999 || last.utcOffsetMinutes != first.utcOffsetMinutes) {
            cyclicStops =
                sorted.enumerated().map { idx, s in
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
        } else {
            cyclicStops = sorted
        }
        let circ = max(max(1, size.width), worldCircumferencePt)
        var x: CGFloat = 0
        while x < size.width {
            let ringPt = CGFloat(
                HorizonForegroundBuildingPlanner.positiveMod(
                    Float(x + columnWidth * 0.5 + panOffsetPt),
                    Float(circ)
                )
            )
            let frac = Float(min(1, max(0, ringPt / circ)))
            let s = HorizonTimezonePanorama.sampleSkyColumn(
                xFrac: frac,
                utcMinutes: utcMinutes,
                stops: cyclicStops
            )
            context.fill(
                Path(CGRect(x: x, y: 0, width: columnWidth + 1, height: size.height)),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: HorizonArtworkPainter.color(s.zenithArgb), location: 0.0),
                        .init(color: HorizonArtworkPainter.color(s.midArgb), location: 0.5),
                        .init(color: HorizonArtworkPainter.color(s.horizonArgb), location: 1.0)
                    ]),
                    startPoint: CGPoint(x: x, y: 0),
                    endPoint: CGPoint(x: x, y: size.height)
                )
            )
            x += columnWidth
        }
    }

    nonisolated static func drawCyclicMultiPlacePanorama(
        placeIds: [String],
        viewport: HorizonPlaceSceneViewport,
        localMinuteOfDay: Int,
        expandFraction: CGFloat,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Bool,
        worldCircumferencePt: CGFloat,
        panOffsetPt: CGFloat,
        store: HorizonPlaceSceneStore = .shared,
        isPanoramicStrip: Bool = false,
        renderScale: CGFloat = 2.0,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !placeIds.isEmpty else { return }
        let count = placeIds.count
        let circPt = isPanoramicStrip ? max(1, size.width) : max(max(1, size.width), worldCircumferencePt)
        let wrappedPan =
            isPanoramicStrip
            ? 0
            : CGFloat(HorizonForegroundBuildingPlanner.positiveMod(Float(panOffsetPt), Float(circPt)))
        let segW = circPt / CGFloat(count)
        let primaryOffset =
            HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(placeIds[0])?.utcOffsetMinutes ?? 0
        let anchorUtc = localMinuteOfDay - primaryOffset
        let terrains: [String] = placeIds.map { pid in
            let surface =
                HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(pid)?.foregroundSurface
                ?? "brownstone_sidewalk"
            return HorizonFlattenedWorldPainter.terrainWireName(
                for: HorizonFlattenedWorldPainter.terrainStyle(for: surface)
            )
        }

        let featherPt = max(16, min(segW * 0.26, 48))
        var visibleSlices: [CyclicSliceParams] = []
        for idx in 0..<count {
            let pid = placeIds[idx]
            let geo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(pid)
            let stopMinute = HorizonTimezonePanorama.localMinuteOfDay(
                utcMinutes: anchorUtc,
                utcOffsetMinutes: geo?.utcOffsetMinutes ?? primaryOffset
            )
            let scene = HorizonFlattenedWorldPainter.resolvePlaceScene(pid, store: store)
            let baseStart = CGFloat(idx) * segW - wrappedPan
            for shift in [-circPt, 0, circPt] {
                let segLeft = baseStart + shift
                if segLeft + segW + featherPt < -8 || segLeft - featherPt > size.width + 8 { continue }
                visibleSlices.append(
                    CyclicSliceParams(
                        scene: scene,
                        geo: geo,
                        viewport: viewport,
                        segLeft: segLeft,
                        segW: segW,
                        featherPt: featherPt,
                        stopMinute: stopMinute,
                        expandFraction: expandFraction,
                        skyWash: skyWash,
                        aloneTimeActive: aloneTimeActive,
                        layerOrder: store.layerOrder,
                        featherLeftEdge: false,
                        isPanoramicStrip: isPanoramicStrip,
                        renderScale: renderScale
                    )
                )
            }
        }
        visibleSlices.sort { $0.segLeft < $1.segLeft }
        for orderIdx in visibleSlices.indices {
            var slice = visibleSlices[orderIdx]
            slice.featherLeftEdge = orderIdx > 0
            drawCyclicPlaceSlice(slice, in: &context, size: size)
        }

        drawCyclicSeamConnectors(
            placeIds: placeIds,
            terrains: terrains,
            circPt: circPt,
            wrappedPan: wrappedPan,
            segW: segW,
            groundY: viewport.promenadeFootYPt,
            anchorUtc: anchorUtc,
            primaryOffset: primaryOffset,
            aloneTimeActive: aloneTimeActive,
            canvasWidth: size.width,
            isPanoramicStrip: isPanoramicStrip,
            in: &context
        )
    }

    private struct CyclicSliceParams {
        let scene: HorizonPlaceScene?
        let geo: HorizonResolvedPlaceBiome?
        let viewport: HorizonPlaceSceneViewport
        let segLeft: CGFloat
        let segW: CGFloat
        let featherPt: CGFloat
        let stopMinute: Int
        let expandFraction: CGFloat
        let skyWash: HorizonSkyWash
        let aloneTimeActive: Bool
        let layerOrder: [String]
        var featherLeftEdge: Bool
        let isPanoramicStrip: Bool
        let renderScale: CGFloat
    }

    nonisolated private static func drawCyclicPlaceSlice(
        _ p: CyclicSliceParams,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let clipL = max(0, p.segLeft - p.featherPt)
        let clipR = min(size.width, p.segLeft + p.segW + p.featherPt)
        guard clipR > clipL else { return }
        let segCenter = p.segLeft + p.segW * 0.5
        let segOffset = segCenter - size.width * 0.5
        let alignedBaseVp: HorizonPlaceSceneViewport
        if let scene = p.scene {
            alignedBaseVp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt: p.isPanoramicStrip ? p.segW : size.width,
                canvasHeightPt: size.height,
                expandFraction: p.expandFraction,
                viewBoxW: CGFloat(scene.viewBoxW),
                viewBoxH: CGFloat(scene.viewBoxH),
                sceneGroundY: CGFloat(scene.groundY)
            )
        } else {
            alignedBaseVp = p.viewport
        }
        let originX: CGFloat =
            (p.isPanoramicStrip && p.scene != nil)
            ? segCenter - CGFloat(p.scene?.viewBoxW ?? 960) * alignedBaseVp.scalePtPerUnit * 0.5
            : alignedBaseVp.originXPt + segOffset * 0.18
        let shiftedViewport = HorizonPlaceSceneViewport(
            scalePtPerUnit: alignedBaseVp.scalePtPerUnit,
            originXPt: originX,
            originYPt: alignedBaseVp.originYPt,
            promenadeFootYPt: p.viewport.promenadeFootYPt,
            promenadeFootFraction: alignedBaseVp.promenadeFootFraction,
            characterHeightPt: alignedBaseVp.characterHeightPt,
            sceneBottomYPt: alignedBaseVp.sceneBottomYPt
        )
        context.drawLayer { layerCtx in
            layerCtx.clip(
                to: Path(CGRect(x: clipL, y: 0, width: clipR - clipL, height: size.height))
            )
            if let scene = p.scene {
                HorizonFlattenedWorldPainter.drawResponsivePlaceScene(
                    scene,
                    viewport: shiftedViewport,
                    localMinuteOfDay: p.stopMinute,
                    expandFraction: p.expandFraction,
                    skyWash: p.skyWash,
                    aloneTimeActive: p.aloneTimeActive,
                    layerOrder: p.layerOrder,
                    includeSolarGlaze: false,
                    in: &layerCtx,
                    size: size
                )
            } else if let geo = p.geo {
                HorizonFlattenedWorldPainter.drawGeoBiomeFallbackScene(
                    geo,
                    viewport: shiftedViewport,
                    localMinuteOfDay: p.stopMinute,
                    skyWash: p.skyWash,
                    aloneTimeActive: p.aloneTimeActive,
                    includeSolarGlaze: false,
                    segmentLeftPt: p.segLeft,
                    segmentWidthPt: p.segW,
                    renderScale: p.renderScale,
                    in: &layerCtx,
                    size: size
                )
            }
            if p.featherLeftEdge {
                // Use unclipped [segLeft - feather, segLeft + feather] gradient endpoints so
                // wrapped slices meet at exact alpha=0.5 on both x=0 and x=circPt.
                let fadeStart = p.segLeft - p.featherPt
                let fadeEnd = p.segLeft + p.featherPt
                let clipW = max(1, clipR - clipL)
                if fadeEnd > fadeStart + 1 {
                    layerCtx.blendMode = .destinationIn
                    layerCtx.fill(
                        Path(CGRect(x: clipL, y: 0, width: clipW, height: size.height)),
                        with: .linearGradient(
                            Gradient(stops: [
                                .init(color: .clear, location: 0.0),
                                .init(color: .black.opacity(0.5), location: 0.5),
                                .init(color: .black, location: 1.0)
                            ]),
                            startPoint: CGPoint(x: fadeStart, y: 0),
                            endPoint: CGPoint(x: fadeEnd, y: 0)
                        )
                    )
                }
            }
        }
    }

    nonisolated private static func drawCyclicSeamConnectors(
        placeIds: [String],
        terrains: [String],
        circPt: CGFloat,
        wrappedPan: CGFloat,
        segW: CGFloat,
        groundY: CGFloat,
        anchorUtc: Int,
        primaryOffset: Int,
        aloneTimeActive: Bool,
        canvasWidth: CGFloat,
        isPanoramicStrip: Bool = false,
        in context: inout GraphicsContext
    ) {
        let count = placeIds.count
        let connWidth = min(88, segW * 0.55)
        for seamIdx in 0..<count {
            if !isPanoramicStrip && seamIdx == 0 && wrappedPan < 1 && circPt <= canvasWidth + 1 { continue }
            let prevIdx = (seamIdx - 1 + count) % count
            guard
                let resolvedConn = HorizonConnectorPackCodec.connectorsPackV1.resolveConnector(
                    leftTerrain: terrains[prevIdx],
                    rightTerrain: terrains[seamIdx]
                )
            else { continue }
            let rightGeo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(placeIds[seamIdx])
            let seamMinute = HorizonTimezonePanorama.localMinuteOfDay(
                utcMinutes: anchorUtc,
                utcOffsetMinutes: rightGeo?.utcOffsetMinutes ?? primaryOffset
            )
            let baseSeamX = CGFloat(seamIdx) * segW - wrappedPan
            for shift in [-circPt, 0, circPt] {
                let sx = baseSeamX + shift
                if sx < -connWidth || sx > canvasWidth + connWidth { continue }
                HorizonFlattenedWorldPainter.drawConnector(
                    resolvedConn,
                    seamX: sx,
                    groundY: groundY,
                    targetWidth: connWidth,
                    nightGlow: HorizonFlattenedWorldPainter.computeSolarNightGlow(
                        localMinuteOfDay: seamMinute,
                        aloneTimeActive: aloneTimeActive
                    ),
                    opacity: 0.94,
                    in: &context
                )
            }
        }
    }

    nonisolated static func drawForegroundActiveBuildings(
        plan: HorizonForegroundBuildingPlan,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Bool,
        renderScale: CGFloat = 2.0,
        pack: HorizonBuildingPack = HorizonBuildingPackCodec.buildingsPackV1,
        in context: inout GraphicsContext
    ) {
        guard !plan.placements.isEmpty else { return }
        let isNight = HorizonArtworkPainter.isNightWash(skyWash)
        let buildingOpacity: CGFloat = aloneTimeActive ? 0.90 : 0.98

        for placement in plan.placements {
            guard let building = pack.byId(placement.buildingId) else { continue }
            let cx = CGFloat(placement.centerXPt)
            let baseY = CGFloat(placement.baselineYPt)
            let width = CGFloat(placement.targetWidthPt)

            let shadowW = width * 0.78
            let shadowH = min(15, max(5, width * 0.088))
            let shadowRect = CGRect(
                x: cx - shadowW * 0.5,
                y: baseY - shadowH * 0.45,
                width: shadowW,
                height: shadowH
            )
            context.fill(
                Path(ellipseIn: shadowRect),
                with: .color(
                    HorizonArtworkPainter.color(
                        skyWash.structureInkArgb,
                        opacity: isNight ? 0.36 : 0.21
                    )
                )
            )

            if placement.nightGlow > 0.06 {
                let spillRx = max(4, width * 0.52)
                let spillRy = max(8, width * 0.14)
                let spillRect = CGRect(
                    x: cx - spillRx,
                    y: baseY - spillRy * 0.35,
                    width: spillRx * 2,
                    height: spillRy * 1.6
                )
                let spillGrad = Gradient(colors: [
                    HorizonArtworkPainter.color(
                        skyWash.windowWarmGlowArgb,
                        opacity: Double(0.32 * placement.nightGlow)
                    ),
                    .clear
                ])
                context.fill(
                    Path(ellipseIn: spillRect),
                    with: .radialGradient(
                        spillGrad,
                        center: CGPoint(x: cx, y: baseY + spillRy * 0.22),
                        startRadius: 1,
                        endRadius: spillRx
                    )
                )
            }

            HorizonBuildingPackPainter.draw(
                building,
                centerX: cx,
                baselineY: baseY,
                targetWidth: width,
                nightGlow: CGFloat(placement.nightGlow),
                opacity: buildingOpacity,
                renderScale: renderScale,
                in: &context
            )
        }
    }

    nonisolated static func drawSelfPromenadeCharacter(
        identity: MirrorIdentityDescriptor,
        plan: HorizonForegroundBuildingPlan,
        placeViewport: HorizonPlaceSceneViewport,
        layout: HorizonSceneLayout,
        phase: CGFloat,
        reduceMotion: Bool,
        in context: inout GraphicsContext
    ) {
        let selfPlacements = plan.placements.filter(\.isSelf)
        let anchorXs: [CGFloat]
        if !selfPlacements.isEmpty {
            anchorXs = selfPlacements.map { CGFloat($0.selfCharacterCenterXPt) }
        } else if plan.totalLotCount == 0 {
            anchorXs = [layout.canvasWidthPt * 0.48]
        } else {
            return
        }

        let wash = layout.skyWash
        let isNight = HorizonArtworkPainter.isNightWash(wash)
        let footY = placeViewport.promenadeFootYPt
        let h = placeViewport.characterHeightPt
        let w = h * 0.62

        let qMs = HorizonRenderCache.promenadeQuantizeMs
        let quantizedMs: Int64 = reduceMotion ? 0 : (Int64(phase * 1100.0) / qMs) * qMs
        let scene = HorizonRenderCache.shared.resolvePromenadeScene(
            identity: identity,
            appearance: isNight ? .dark : .light,
            isWalking: false,
            quantizedMs: quantizedMs,
            reduceMotion: reduceMotion,
            viewAngle: .threeQuarterRight
        )
        guard scene.valid else { return }
        let vbW = max(1.0, CGFloat(scene.viewBoxWidth))
        let vbH = max(1.0, CGFloat(scene.viewBoxHeight))
        let visFrac = CGFloat((MirrorPolicy.fullBodyGroundY - 18.0) / Double(vbH))
        let sc = (h / visFrac) / vbH
        let groundOff = CGFloat(MirrorPolicy.fullBodyGroundY) * sc
        let flipH = scene.mirrorHorizontal

        for cx in anchorXs {
            if cx < -w || cx > layout.canvasWidthPt + w { continue }
            let rimR = h * 0.64
            let rimCy = footY - h * 0.48
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: cx - rimR, y: rimCy - rimR, width: rimR * 2, height: rimR * 2)
                ),
                with: .radialGradient(
                    Gradient(colors: [
                        HorizonArtworkPainter.color(
                            wash.windowWarmGlowArgb,
                            opacity: isNight ? 0.42 : 0.22
                        ),
                        .clear
                    ]),
                    center: CGPoint(x: cx, y: rimCy),
                    startRadius: 1,
                    endRadius: rimR
                )
            )
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: cx - w * 0.48,
                        y: footY - h * 0.05,
                        width: w * 0.96,
                        height: h * 0.12
                    )
                ),
                with: .color(
                    HorizonArtworkPainter.color(
                        wash.structureInkArgb,
                        opacity: isNight ? 0.42 : 0.24
                    )
                )
            )
            var charCtx = context
            charCtx.translateBy(x: cx - vbW * sc * 0.5, y: footY - groundOff)
            charCtx.scaleBy(x: sc, y: sc)
            if flipH {
                charCtx.translateBy(x: vbW, y: 0)
                charCtx.scaleBy(x: -1, y: 1)
            }
            for layer in scene.layers where layer.slot != "bg_shape" && layer.slot != "shadow_ground" {
                MirrorCompiledSceneCanvasView.drawLayer(layer, into: charCtx)
            }
        }
    }
}
