import SwiftUI
import UIKit
import VipiCore

struct HorizonWatercolorBackdropCanvas: View {
    let layout: HorizonSceneLayout
    let state: LivingHorizonUiState
    let distinctPlaceIds: [String]
    let resolvedPlaceScene: HorizonPlaceScene?
    let resolvedGeoBiome: HorizonResolvedPlaceBiome?
    let placeViewport: HorizonPlaceSceneViewport
    let foregroundPlan: HorizonForegroundBuildingPlan
    let alignedPeerOrbs: [HorizonPeerOrbLayout]
    let tzStops: [HorizonTimezoneStop]
    let effectivePanOffsetPt: CGFloat
    let activeStudioScene: Bool
    let isInteracting: Bool
    let inSettleWindow: Bool
    let reduceMotion: Bool
    let forcePauseAmbient: Bool
    let phaseHolder: HorizonPhaseHolder

    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var renderedBackdrop: HorizonCachedBackdropSnapshot?

    static func computeTimezoneStops(
        stateStops: [HorizonTimezoneStop],
        distinctPlaceIds: [String]
    ) -> [HorizonTimezoneStop] {
        HorizonForegroundBuildingPainter.centeredCyclicTimezoneStops(
            explicitStops: stateStops,
            distinctPlaceIds: distinctPlaceIds
        )
    }

    var body: some View {
        let shouldPause =
            forcePauseAmbient
            || LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: scenePhase == .active,
                reduceMotion: reduceMotion,
                isInteracting: isInteracting,
                inSettleWindow: inSettleWindow
            )
        let interval = LivingHorizonAnimationPolicy.timelineIntervalSeconds(
            isInteracting: isInteracting,
            inSettleWindow: inSettleWindow
        )
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let isMultiPlace = distinctPlaceIds.count >= 2
        let safeScale = (displayScale.isFinite && displayScale > 0) ? min(max(displayScale, 1), 3) : 2
        let circPt = max(max(1, layout.canvasWidthPt), CGFloat(foregroundPlan.worldCircumferencePt))
        let cacheKey = HorizonBackdropCacheKey(
            widthPt: layout.canvasWidthPt,
            heightPt: layout.canvasHeightPt,
            scale: safeScale,
            localMinuteOfDay: state.localMinuteOfDay,
            placeIds: distinctPlaceIds,
            selfBuildingId: state.selfActiveBuildingId,
            peerBuildingIds: state.peerBuildingIds,
            foregroundBuildingIds: isMultiPlace ? foregroundPlan.placements.map(\.buildingId) : [],
            expandFraction: layout.expandFraction,
            darkTheme: colorScheme == .dark,
            aloneTimeActive: state.aloneTimeActive,
            panOffsetPt: isMultiPlace ? effectivePanOffsetPt : 0,
            activeStudioScene: activeStudioScene,
            activeRitualWindow: state.activeRitualWindow,
            hasTimezoneStops: tzStops.count >= 2,
            worldCircumferencePt: isMultiPlace ? circPt : 0,
            timezoneStopsSignature: HorizonBackdropCacheKey.timezoneSignature(tzStops)
        )
        let usePanorama = cacheKey.isPanoramicStrip
        let backdropSizePt =
            usePanorama
            ? CGSize(width: circPt, height: layout.canvasHeightPt)
            : CGSize(width: layout.canvasWidthPt, height: layout.canvasHeightPt)
        let activeBackdrop: HorizonCachedBackdropSnapshot? =
            if let hit = HorizonRenderCache.shared.cachedBackdropImage(for: cacheKey) {
                HorizonCachedBackdropSnapshot(
                    key: cacheKey,
                    image: hit,
                    isPanoramicStrip: usePanorama,
                    circumferencePt: circPt,
                    scale: safeScale
                )
            } else {
                renderedBackdrop
            }
        TimelineView(.animation(minimumInterval: interval, paused: shouldPause)) { timeline in
            let phase = phaseHolder.resolve(
                seconds: timeline.date.timeIntervalSinceReferenceDate,
                paused: shouldPause
            )
            Canvas { context, size in
                if let activeBackdrop {
                    if activeBackdrop.isPanoramicStrip {
                        let stripCircPt = max(1, activeBackdrop.circumferencePt)
                        let wrappedPanPt = CGFloat(
                            HorizonForegroundBuildingPlanner.positiveMod(
                                Float(effectivePanOffsetPt), Float(stripCircPt)
                            )
                        )
                        var drawX = -wrappedPanPt
                        while drawX < size.width {
                            context.draw(
                                Image(decorative: activeBackdrop.image, scale: activeBackdrop.scale),
                                in: CGRect(x: drawX, y: 0, width: stripCircPt, height: size.height)
                            )
                            drawX += stripCircPt
                        }
                    } else {
                        context.draw(
                            Image(decorative: activeBackdrop.image, scale: activeBackdrop.scale),
                            in: CGRect(origin: .zero, size: size)
                        )
                    }
                } else {
                    drawStaticBackdrop(
                        metrics: metrics,
                        isMultiPlace: isMultiPlace,
                        isPanoramicStrip: false,
                        renderScale: safeScale,
                        in: &context,
                        size: size
                    )
                    if activeStudioScene {
                        drawPaperGrain(in: &context, size: size)
                    }
                }
                let drewPanoramicBackdrop = activeBackdrop?.isPanoramicStrip == true
                if LivingHorizonAnimationPolicy.shouldDrawForegroundOverlay(
                    activeStudioScene: activeStudioScene,
                    isMultiPlace: isMultiPlace,
                    drewPanoramicBackdrop: drewPanoramicBackdrop
                ) {
                    HorizonForegroundBuildingPainter.drawForegroundActiveBuildings(
                        plan: foregroundPlan,
                        skyWash: layout.skyWash,
                        aloneTimeActive: state.aloneTimeActive,
                        renderScale: safeScale,
                        in: &context
                    )
                    if !foregroundPlan.placements.isEmpty {
                        HorizonFlattenedWorldPainter.drawSolarAndSanctuaryGlaze(
                            localMinuteOfDay: state.localMinuteOfDay,
                            aloneTimeActive: state.aloneTimeActive,
                            skyWash: layout.skyWash,
                            alphaScale: 0.42,
                            in: &context,
                            size: size
                        )
                    }
                }
                drawSolarArcAndLamp(in: &context)
                if let shimmer = layout.wayfinderShimmer {
                    drawWayfinderShimmer(shimmer, phase: phase, in: &context)
                }
                drawPromenadeCharacters(
                    metrics: metrics,
                    phase: phase,
                    shouldPause: shouldPause,
                    safeScale: safeScale,
                    in: &context,
                    size: size
                )
            }
        }
        .task(id: cacheKey) {
            if let existing = HorizonRenderCache.shared.cachedBackdropImage(for: cacheKey) {
                if renderedBackdrop?.key != cacheKey {
                    renderedBackdrop = HorizonCachedBackdropSnapshot(
                        key: cacheKey, image: existing, isPanoramicStrip: usePanorama,
                        circumferencePt: circPt, scale: safeScale
                    )
                }
                return
            }
            await Task.yield()
            guard !Task.isCancelled else { return }
            let rendered = HorizonRenderCache.shared.resolveBackdropImage(
                key: cacheKey,
                sizePt: backdropSizePt,
                postScaleOverlay: activeStudioScene ? { ctx, sz in drawPaperGrain(in: &ctx, size: sz) } : nil
            ) { ctx, sz in
                drawStaticBackdrop(
                    metrics: metrics,
                    isMultiPlace: isMultiPlace,
                    isPanoramicStrip: usePanorama,
                    renderScale: safeScale,
                    in: &ctx,
                    size: sz
                )
            }
            guard !Task.isCancelled, let rendered else { return }
            renderedBackdrop = HorizonCachedBackdropSnapshot(
                key: cacheKey, image: rendered, isPanoramicStrip: usePanorama,
                circumferencePt: circPt, scale: safeScale
            )
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(skyAccessibilityLabel)
    }

    private func drawPromenadeCharacters(
        metrics: PromenadeHorizonMetrics,
        phase: CGFloat,
        shouldPause: Bool,
        safeScale: CGFloat,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let hasPromenadeSelf = activeStudioScene && state.selfMirrorIdentity != nil
        if hasPromenadeSelf || !alignedPeerOrbs.isEmpty {
            let veilFootY = activeStudioScene ? placeViewport.promenadeFootYPt : metrics.groundYPt
            let veilCharH = activeStudioScene ? placeViewport.characterHeightPt : metrics.characterHeightPt
            HorizonArtworkPainter.drawAtmosphericPromenadeVeil(
                promenadeFootYPt: veilFootY,
                characterHeightPt: veilCharH,
                skyWash: layout.skyWash,
                in: &context,
                size: size
            )
        }
        let walkedPeerPositions: [(peerId: String, xPt: CGFloat)] = alignedPeerOrbs.map { orb in
            let pose = HorizonArchitectureCatalog.computeWalkPose(
                peerId: orb.peerId,
                expandFraction: layout.expandFraction,
                ambientPhase: phase,
                reduceMotion: reduceMotion
            )
            return (orb.peerId, orb.centerXPt + pose.xOffsetPt)
        }
        let visiblePeerXs = walkedPeerPositions.map(\.xPt)
        if activeStudioScene, let selfIdentity = state.selfMirrorIdentity {
            HorizonForegroundBuildingPainter.drawSelfPromenadeCharacter(
                identity: selfIdentity,
                plan: foregroundPlan,
                placeViewport: placeViewport,
                layout: layout,
                phase: phase,
                reduceMotion: reduceMotion,
                visiblePeerXs: visiblePeerXs,
                renderScale: safeScale,
                in: &context
            )
        }
        let selfXPt: CGFloat? =
            if hasPromenadeSelf {
                foregroundPlan.selfPlacement.map { CGFloat($0.selfCharacterCenterXPt) }
                    ?? (foregroundPlan.totalLotCount == 0 ? layout.canvasWidthPt * 0.48 : nil)
            } else {
                nil
            }
        let footY: CGFloat? = activeStudioScene ? placeViewport.promenadeFootYPt : nil
        let charH: CGFloat? = activeStudioScene ? placeViewport.characterHeightPt : nil
        for orb in alignedPeerOrbs {
            let coXs = walkedPeerPositions.compactMap { $0.peerId == orb.peerId ? nil : $0.xPt }
            HorizonArtworkPainter.drawPromenadeFriendCharacter(
                orb, layout: layout, phase: phase,
                reduceMotion: reduceMotion,
                footYPtOverride: footY,
                characterHeightPtOverride: charH,
                isFocused: state.focusedPeerId == orb.peerId,
                selfXPt: selfXPt,
                coOccupantXs: coXs,
                ambientMotionActive: !shouldPause,
                renderScale: safeScale,
                mirrorIdentityOverride: state.peerMirrorIdentities[orb.peerId],
                in: &context
            )
        }
    }

    private func drawStaticBackdrop(
        metrics: PromenadeHorizonMetrics,
        isMultiPlace: Bool,
        isPanoramicStrip: Bool,
        renderScale: CGFloat,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        HorizonArtworkPainter.drawSkyAndHills(
            layout: layout, phase: 0.35, reduceMotion: true,
            includeProceduralHills: !activeStudioScene,
            in: &context, size: size
        )
        if tzStops.count >= 2, let first = tzStops.first {
            HorizonForegroundBuildingPainter.drawCyclicTimezoneSkyColumns(
                stops: tzStops,
                utcMinutes: state.localMinuteOfDay - first.utcOffsetMinutes,
                worldCircumferencePt:
                    isPanoramicStrip ? size.width : CGFloat(foregroundPlan.worldCircumferencePt),
                panOffsetPt: isPanoramicStrip ? 0 : effectivePanOffsetPt,
                in: &context,
                size: size
            )
        }
        if activeStudioScene {
            if distinctPlaceIds.count >= 2 {
                HorizonForegroundBuildingPainter.drawCyclicMultiPlacePanorama(
                    placeIds: distinctPlaceIds,
                    viewport: placeViewport,
                    localMinuteOfDay: state.localMinuteOfDay,
                    expandFraction: layout.expandFraction,
                    skyWash: layout.skyWash,
                    aloneTimeActive: state.aloneTimeActive,
                    worldCircumferencePt: CGFloat(foregroundPlan.worldCircumferencePt),
                    panOffsetPt: isPanoramicStrip ? 0 : effectivePanOffsetPt,
                    isPanoramicStrip: isPanoramicStrip,
                    renderScale: renderScale,
                    in: &context,
                    size: size
                )
            } else if let scene = resolvedPlaceScene {
                HorizonFlattenedWorldPainter.drawResponsivePlaceScene(
                    scene,
                    viewport: placeViewport,
                    localMinuteOfDay: state.localMinuteOfDay,
                    expandFraction: layout.expandFraction,
                    skyWash: layout.skyWash,
                    aloneTimeActive: state.aloneTimeActive,
                    in: &context,
                    size: size
                )
            } else if let geoBiome = resolvedGeoBiome {
                HorizonFlattenedWorldPainter.drawGeoBiomeFallbackScene(
                    geoBiome,
                    viewport: placeViewport,
                    localMinuteOfDay: state.localMinuteOfDay,
                    skyWash: layout.skyWash,
                    aloneTimeActive: state.aloneTimeActive,
                    renderScale: renderScale,
                    in: &context,
                    size: size
                )
            }
            if isMultiPlace && !isPanoramicStrip {
                HorizonForegroundBuildingPainter.drawForegroundActiveBuildings(
                    plan: foregroundPlan,
                    skyWash: layout.skyWash,
                    aloneTimeActive: state.aloneTimeActive,
                    renderScale: renderScale,
                    in: &context
                )
                if !foregroundPlan.placements.isEmpty {
                    HorizonFlattenedWorldPainter.drawSolarAndSanctuaryGlaze(
                        localMinuteOfDay: state.localMinuteOfDay,
                        aloneTimeActive: state.aloneTimeActive,
                        skyWash: layout.skyWash,
                        alphaScale: 0.42,
                        in: &context,
                        size: size
                    )
                }
            }
        } else {
            drawPaperGrain(in: &context, size: size)
            HorizonArtworkPainter.drawMidgroundStreetInfill(
                layout: layout, in: &context, size: size
            )
            for structure in layout.structures {
                let seated = HorizonStructureLayout(
                    structureId: structure.structureId,
                    centerXPt: structure.centerXPt,
                    baselineYPt: metrics.groundYPt,
                    widthPt: structure.widthPt * metrics.buildingScaleMultiplier,
                    heightPt: structure.heightPt * metrics.buildingScaleMultiplier,
                    opacity: structure.opacity,
                    occupantPeerIds: structure.occupantPeerIds
                )
                HorizonStructuresPainter.drawIllustratedStructure(
                    seated, wash: layout.skyWash, phase: 0.35,
                    reduceMotion: true, in: &context
                )
            }
            HorizonArtworkPainter.drawCobblestoneAndLamps(
                layout: layout, phase: 0.35, in: &context, size: size
            )
        }
    }

    private var skyAccessibilityLabel: Text {
        if layout.skyWash.isSanctuaryDesaturated {
            return Text("Alone Time sanctuary sky")
        }
        if layout.isCalmEmptyDaySky {
            return Text("Horizon, quiet sky")
        }
        let count = layout.peerOrbs.count
        if count == 1 {
            return Text("Horizon, 1 friend around")
        }
        return Text("Horizon, \(Int64(count)) friends around")
    }

    private func drawSolarArcAndLamp(in context: inout GraphicsContext) {
        let wash = layout.skyWash
        let arc = Path(HorizonSilhouettePaths.solarArcPath(layout: layout))
        context.stroke(
            arc,
            with: .color(horizonArgbColor(wash.structureInkArgb, opacity: 0.16)),
            style: StrokeStyle(lineWidth: 1.1, lineCap: .round, dash: [5, 6])
        )

        let lamp = layout.lamp
        let circPt = max(max(1, layout.canvasWidthPt), CGFloat(foregroundPlan.worldCircumferencePt))
        let panPt = distinctPlaceIds.count >= 2 ? effectivePanOffsetPt : 0
        guard
            HorizonSolarVisibilityPolicy.shouldRenderSunDisk(
                isMoonLamp: lamp.isMoonLamp,
                lampXPt: lamp.centerXPt,
                canvasWidthPt: layout.canvasWidthPt,
                timezoneStops: tzStops,
                localMinuteOfDay: state.localMinuteOfDay,
                panOffsetPt: panPt,
                worldCircumferencePt: circPt
            )
        else { return }
        let center = CGPoint(x: lamp.centerXPt, y: lamp.centerYPt)
        let haloRect = CGRect(
            x: center.x - lamp.haloRadiusPt,
            y: center.y - lamp.haloRadiusPt,
            width: lamp.haloRadiusPt * 2,
            height: lamp.haloRadiusPt * 2
        )
        let haloGradient = Gradient(colors: [
            horizonArgbColor(wash.lampHaloArgb, opacity: 0.52),
            horizonArgbColor(wash.lampHaloArgb, opacity: 0.14),
            .clear
        ])
        context.fill(
            Path(ellipseIn: haloRect),
            with: .radialGradient(
                haloGradient,
                center: center,
                startRadius: 2,
                endRadius: lamp.haloRadiusPt
            )
        )

        let coreRect = CGRect(
            x: center.x - lamp.radiusPt,
            y: center.y - lamp.radiusPt,
            width: lamp.radiusPt * 2,
            height: lamp.radiusPt * 2
        )
        if lamp.isMoonLamp {
            let cutDx = layout.isRtl ? (-lamp.radiusPt * 0.36) : (lamp.radiusPt * 0.36)
            let cutRadius = lamp.radiusPt * 0.80
            let cutRect = CGRect(
                x: center.x + cutDx - cutRadius,
                y: center.y - lamp.radiusPt * 0.22 - cutRadius,
                width: cutRadius * 2,
                height: cutRadius * 2
            )
            let crescent = Path(ellipseIn: coreRect).subtracting(Path(ellipseIn: cutRect))
            context.fill(crescent, with: .color(horizonArgbColor(wash.lampCoreArgb)))
        } else {
            context.fill(Path(ellipseIn: coreRect), with: .color(horizonArgbColor(wash.lampCoreArgb)))
        }
    }

    private func drawPaperGrain(in context: inout GraphicsContext, size: CGSize) {
        let wash = layout.skyWash
        guard
            let tile = HorizonRenderCache.shared.horizonPaperGrainTile(
                inkArgb: wash.structureInkArgb,
                alpha: Double(wash.paperGrainAlpha)
            )
        else { return }
        context.fill(
            Path(CGRect(origin: .zero, size: size)),
            with: .tiledImage(Image(decorative: tile, scale: 1))
        )
    }

    private func drawWayfinderShimmer(
        _ shimmer: HorizonWayfinderShimmerLayout,
        phase: CGFloat,
        in context: inout GraphicsContext
    ) {
        let road = Path(HorizonSilhouettePaths.wayfinderRoadPath(shimmer: shimmer))
        let glowAlpha = reduceMotion ? 0.62 : Double(0.42 + 0.32 * phase)
        context.stroke(
            road,
            with: .color(horizonArgbColor(layout.skyWash.lampCoreArgb, opacity: glowAlpha)),
            style: StrokeStyle(lineWidth: 3.2, lineCap: .round)
        )
        context.stroke(
            road,
            with: .color(horizonArgbColor(layout.skyWash.structureInkArgb, opacity: 0.42)),
            style: StrokeStyle(lineWidth: 1.1, lineCap: .round, dash: [4, 4])
        )
    }
}
