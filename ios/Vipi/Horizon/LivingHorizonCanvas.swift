import SwiftUI
import UIKit
import VipiCore

/// Immutable UI state driving the Floor `+0.5` Continuous 2D Watercolor Living Horizon.
public struct LivingHorizonUiState: Equatable, Sendable {
    public var expandFraction: CGFloat
    public var fullFillHeightPt: CGFloat
    public var localMinuteOfDay: Int
    public var aloneTimeActive: Bool
    public var activeRitualWindow: Bool
    public var compactedRiver: Bool
    public var peers: [HorizonPeerPresence]
    public var broadcastItems: [HorizonBroadcastBubbleItem]
    public var heldAlertCount: Int
    public var commuteDelayMinutes: Int
    public var parcelSession: HorizonParcelSessionState
    public var placeId: String
    public var peerPlaceIds: [String]
    public var timezoneStops: [HorizonTimezoneStop]

    public init(
        expandFraction: CGFloat = 0,
        fullFillHeightPt: CGFloat = 540,
        localMinuteOfDay: Int = 540,
        aloneTimeActive: Bool = false,
        activeRitualWindow: Bool = false,
        compactedRiver: Bool = false,
        peers: [HorizonPeerPresence] = [],
        broadcastItems: [HorizonBroadcastBubbleItem] = [],
        heldAlertCount: Int = 0,
        commuteDelayMinutes: Int = 0,
        parcelSession: HorizonParcelSessionState = HorizonParcelSessionState(),
        placeId: String = "us/ny/nyc/brooklyn/williamsburg",
        peerPlaceIds: [String] = [],
        timezoneStops: [HorizonTimezoneStop] = []
    ) {
        self.expandFraction = expandFraction
        self.fullFillHeightPt = fullFillHeightPt
        self.localMinuteOfDay = localMinuteOfDay
        self.aloneTimeActive = aloneTimeActive
        self.activeRitualWindow = activeRitualWindow
        self.compactedRiver = compactedRiver
        self.peers = peers
        self.broadcastItems = broadcastItems
        self.heldAlertCount = heldAlertCount
        self.commuteDelayMinutes = commuteDelayMinutes
        self.parcelSession = parcelSession
        self.placeId = placeId
        self.peerPlaceIds = peerPlaceIds
        self.timezoneStops = timezoneStops
    }
}

/// User interaction callbacks emitted by the Floor `+0.5` Living Horizon canvas.
@MainActor
public struct LivingHorizonActions {
    public let onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Void
    public let onPeerOrbTapped: (String) -> Void
    public let onBroadcastClusterTapped: () -> Void
    public let onHeldAlertsPebbleTapped: () -> Void
    public let onWayfinderShimmerTapped: () -> Void
    public let onToggleHorizonStage: () -> Void
    public let parcelActions: HorizonParcelActions

    public init(
        onRoutineAdjusted: @escaping (HorizonRoutineDragAdjustment) -> Void = { _ in },
        onPeerOrbTapped: @escaping (String) -> Void = { _ in },
        onBroadcastClusterTapped: @escaping () -> Void = {},
        onHeldAlertsPebbleTapped: @escaping () -> Void = {},
        onWayfinderShimmerTapped: @escaping () -> Void = {},
        onToggleHorizonStage: @escaping () -> Void = {},
        parcelActions: HorizonParcelActions = HorizonParcelActions()
    ) {
        self.onRoutineAdjusted = onRoutineAdjusted
        self.onPeerOrbTapped = onPeerOrbTapped
        self.onBroadcastClusterTapped = onBroadcastClusterTapped
        self.onHeldAlertsPebbleTapped = onHeldAlertsPebbleTapped
        self.onWayfinderShimmerTapped = onWayfinderShimmerTapped
        self.onToggleHorizonStage = onToggleHorizonStage
        self.parcelActions = parcelActions
    }
}

/// Floor `+0.5` Continuous 1:1 Scroll-to-Fill 2D Watercolor Living Horizon SwiftUI Canvas.
///
/// Strictly visual-first: zero dashboard lists, zero empty ghost-town placeholders, `120ms`
/// `accessibilityReduceMotion` cross-fade, VoiceOver actions, Dynamic Type `AX3`, and RTL parity.
public struct LivingHorizonCanvas: View {
    public let state: LivingHorizonUiState
    public let actions: LivingHorizonActions
    public var reduceMotionOverride: Bool?

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion

    public init(
        state: LivingHorizonUiState,
        actions: LivingHorizonActions,
        reduceMotionOverride: Bool? = nil
    ) {
        self.state = state
        self.actions = actions
        self.reduceMotionOverride = reduceMotionOverride
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    private var isRtl: Bool {
        layoutDirection == .rightToLeft
    }

    private var estimatedHeight: CGFloat {
        let activeCount = state.peers.filter { $0.resolvedStructure(nowMs: 0) != nil }.count
        let signals = HorizonAmbientSignals(
            aroundPeerCount: activeCount + state.broadcastItems.count,
            activeRitualWindow: state.activeRitualWindow,
            untriedDropCount: state.parcelSession.isMountedInHorizon ? 1 : 0,
            commuteDelayMinutes: state.commuteDelayMinutes
        )
        return HorizonSceneGeometry.interpolatedHeightPt(
            expandFraction: state.expandFraction,
            signals: signals,
            fullViewportHeightPt: state.fullFillHeightPt,
            compactedRiver: state.compactedRiver,
            reduceMotion: reduceMotion
        )
    }

    public var body: some View {
        GeometryReader { proxy in
            let width = max(proxy.size.width, 160)
            let layout = buildSceneLayout(viewportWidth: width)
            let resolvedPlaceScene = HorizonFlattenedWorldPainter.resolvePlaceScene(state.placeId)
            let resolvedGeoBiome =
                resolvedPlaceScene == nil
                ? HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(state.placeId)
                : nil
            let activeStudioScene = !layout.isCalmEmptyDaySky && (resolvedPlaceScene != nil || resolvedGeoBiome != nil)
            let placeViewport = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt: width,
                canvasHeightPt: layout.canvasHeightPt,
                expandFraction: layout.expandFraction,
                viewBoxW: CGFloat(resolvedPlaceScene?.viewBoxW ?? 960),
                viewBoxH: CGFloat(resolvedPlaceScene?.viewBoxH ?? 320),
                sceneGroundY: CGFloat(resolvedPlaceScene?.groundY ?? 232)
            )
            let footYOverride: CGFloat? = activeStudioScene ? placeViewport.promenadeFootYPt : nil
            let charHeightOverride: CGFloat? = activeStudioScene ? placeViewport.characterHeightPt : nil

            ZStack(alignment: .topLeading) {
                HorizonWatercolorBackdropCanvas(
                    layout: layout,
                    state: state,
                    resolvedPlaceScene: resolvedPlaceScene,
                    resolvedGeoBiome: resolvedGeoBiome,
                    placeViewport: placeViewport,
                    activeStudioScene: activeStudioScene,
                    reduceMotion: reduceMotion
                )
                HorizonLampInteractiveOverlay(
                    layout: layout,
                    onRoutineAdjusted: actions.onRoutineAdjusted
                )
                ForEach(layout.peerOrbs, id: \.peerId) { orb in
                    HorizonPromenadeFriendOverlay(
                        orb: orb,
                        layout: layout,
                        footYPtOverride: footYOverride,
                        characterHeightPtOverride: charHeightOverride,
                        onTap: { actions.onPeerOrbTapped(orb.peerId) }
                    )
                }
                if !state.broadcastItems.isEmpty && layout.expandFraction >= 0.18 {
                    HorizonSpatialBroadcastStrip(
                        items: state.broadcastItems,
                        expandFraction: layout.expandFraction,
                        onTap: actions.onBroadcastClusterTapped
                    )
                }
                if let pebble = layout.heldEnvelopePebble {
                    HorizonHeldPebbleOverlay(
                        pebble: pebble,
                        onTap: actions.onHeldAlertsPebbleTapped
                    )
                }
                if let shimmer = layout.wayfinderShimmer {
                    HorizonWayfinderOverlay(
                        shimmer: shimmer,
                        onTap: actions.onWayfinderShimmerTapped
                    )
                }
                if let parcelBox = layout.wrappedParcel {
                    HorizonWrappedParcelBadge(
                        session: state.parcelSession,
                        expandFraction: layout.expandFraction,
                        actions: actions.parcelActions,
                        reduceMotionOverride: reduceMotion
                    )
                    .frame(width: parcelBox.widthPt, height: parcelBox.heightPt)
                    .position(x: parcelBox.centerXPt, y: parcelBox.centerYPt)
                }
            }
            .frame(width: width, height: layout.canvasHeightPt)
            .clipped()
            .environment(\.layoutDirection, .leftToRight)
        }
        .frame(height: estimatedHeight)
        .animation(
            reduceMotion ? VipiMotion.reducedFade : .interactiveSpring(response: 0.20, dampingFraction: 0.92),
            value: state.expandFraction
        )
    }

    private func buildSceneLayout(viewportWidth: CGFloat) -> HorizonSceneLayout {
        let activeSummary =
            state.parcelSession.isMountedInHorizon
            ? state.parcelSession.parcel?.toSummary()
            : nil
        return HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: viewportWidth,
                viewportHeightPt: state.fullFillHeightPt,
                expandFraction: state.expandFraction,
                localMinuteOfDay: state.localMinuteOfDay,
                isRtl: isRtl,
                darkTheme: colorScheme == .dark,
                reduceMotion: reduceMotion,
                aloneTimeActive: state.aloneTimeActive,
                activeRitualWindow: state.activeRitualWindow,
                compactedRiver: state.compactedRiver,
                peers: state.peers,
                broadcastItems: state.broadcastItems,
                heldAlertCount: state.heldAlertCount,
                commuteDelayMinutes: state.commuteDelayMinutes,
                activeParcel: activeSummary
            )
        )
    }
}

private struct HorizonWatercolorBackdropCanvas: View {
    let layout: HorizonSceneLayout
    let state: LivingHorizonUiState
    let resolvedPlaceScene: HorizonPlaceScene?
    let resolvedGeoBiome: HorizonResolvedPlaceBiome?
    let placeViewport: HorizonPlaceSceneViewport
    let activeStudioScene: Bool
    let reduceMotion: Bool

    private var effectiveTimezoneStops: [HorizonTimezoneStop] {
        if state.timezoneStops.count >= 2 { return state.timezoneStops }
        guard !state.peerPlaceIds.isEmpty else { return [] }
        let places = ([state.placeId] + state.peerPlaceIds).compactMap {
            HorizonFlattenedWorldPainter.resolveGeoBiomeFallback($0)
        }
        guard places.count >= 2 else { return [] }
        return places.enumerated().map { idx, p in
            HorizonTimezoneStop(
                xFrac: Float(idx) / Float(places.count - 1),
                utcOffsetMinutes: p.utcOffsetMinutes,
                cityLabel: p.name
            )
        }
    }

    var body: some View {
        let tzStops = effectiveTimezoneStops
        TimelineView(.animation(minimumInterval: 1.0 / 24.0, paused: reduceMotion)) { timeline in
            let seconds = timeline.date.timeIntervalSinceReferenceDate
            let phase: CGFloat =
                reduceMotion
                ? 0.35
                : CGFloat((seconds.truncatingRemainder(dividingBy: 3.6)) / 3.6)
            Canvas { context, size in
                let metrics = HorizonArchitectureCatalog.promenadeMetrics(
                    canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
                )
                HorizonArtworkPainter.drawSkyAndHills(
                    layout: layout, phase: phase, reduceMotion: reduceMotion,
                    includeProceduralHills: !activeStudioScene,
                    in: &context, size: size
                )
                if tzStops.count >= 2, let first = tzStops.first {
                    HorizonFlattenedWorldPainter.drawTimezoneStopsSkyColumns(
                        stops: tzStops,
                        utcMinutes: state.localMinuteOfDay - first.utcOffsetMinutes,
                        in: &context,
                        size: size
                    )
                }
                drawSolarArcAndLamp(in: &context)

                if activeStudioScene {
                    if let scene = resolvedPlaceScene {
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
                            in: &context,
                            size: size
                        )
                    }
                    if let shimmer = layout.wayfinderShimmer {
                        drawWayfinderShimmer(shimmer, phase: phase, in: &context)
                    }
                    drawPaperGrain(in: &context, size: size)
                } else {
                    drawPaperGrain(in: &context, size: size)
                    HorizonArtworkPainter.drawMidgroundStreetInfill(
                        layout: layout, in: &context, size: size
                    )
                    if let shimmer = layout.wayfinderShimmer {
                        drawWayfinderShimmer(shimmer, phase: phase, in: &context)
                    }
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
                            seated, wash: layout.skyWash, phase: phase,
                            reduceMotion: reduceMotion, in: &context
                        )
                    }
                    HorizonArtworkPainter.drawCobblestoneAndLamps(
                        layout: layout, phase: phase, in: &context, size: size
                    )
                }
                let footY: CGFloat? = activeStudioScene ? placeViewport.promenadeFootYPt : nil
                let charH: CGFloat? = activeStudioScene ? placeViewport.characterHeightPt : nil
                for orb in layout.peerOrbs {
                    HorizonArtworkPainter.drawPromenadeFriendCharacter(
                        orb, layout: layout, phase: phase,
                        reduceMotion: reduceMotion,
                        footYPtOverride: footY,
                        characterHeightPtOverride: charH,
                        in: &context
                    )
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(skyAccessibilityLabel)
    }

    private var skyAccessibilityLabel: Text {
        if layout.skyWash.isSanctuaryDesaturated {
            return Text("Alone Time sanctuary sky")
        }
        if layout.isCalmEmptyDaySky {
            return Text("Living Horizon, quiet sky")
        }
        return Text("Living Horizon, \(Int64(layout.peerOrbs.count)) friends around")
    }

    private func drawSolarArcAndLamp(in context: inout GraphicsContext) {
        let wash = layout.skyWash
        let arc = Path(HorizonSilhouettePaths.solarArcPath(layout: layout))
        context.stroke(
            arc,
            with: .color(argbColor(wash.structureInkArgb, opacity: 0.16)),
            style: StrokeStyle(lineWidth: 1.1, lineCap: .round, dash: [5, 6])
        )

        let lamp = layout.lamp
        let center = CGPoint(x: lamp.centerXPt, y: lamp.centerYPt)
        let haloRect = CGRect(
            x: center.x - lamp.haloRadiusPt,
            y: center.y - lamp.haloRadiusPt,
            width: lamp.haloRadiusPt * 2,
            height: lamp.haloRadiusPt * 2
        )
        let haloGradient = Gradient(colors: [
            argbColor(wash.lampHaloArgb, opacity: 0.52),
            argbColor(wash.lampHaloArgb, opacity: 0.14),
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
        context.fill(Path(ellipseIn: coreRect), with: .color(argbColor(wash.lampCoreArgb)))

        if lamp.isMoonLamp {
            let cutDx = layout.isRtl ? (-lamp.radiusPt * 0.36) : (lamp.radiusPt * 0.36)
            let cutRadius = lamp.radiusPt * 0.80
            let cutRect = CGRect(
                x: center.x + cutDx - cutRadius,
                y: center.y - lamp.radiusPt * 0.22 - cutRadius,
                width: cutRadius * 2,
                height: cutRadius * 2
            )
            context.fill(Path(ellipseIn: cutRect), with: .color(argbColor(wash.upperMidArgb)))
        }
    }

    private func drawPaperGrain(in context: inout GraphicsContext, size: CGSize) {
        let wash = layout.skyWash
        let step: CGFloat = 19
        let cols = min(Int(size.width / step) + 1, 48)
        let rows = min(Int(size.height / step) + 1, 36)
        var dots = Path()
        for row in 0..<rows {
            for col in 0..<cols {
                let hash = ((row * 31 + col * 17) % 13 + 13) % 13
                let jitter = CGFloat(hash) / 13.0
                let x = (CGFloat(col) + jitter) * step
                let y = (CGFloat(row) + (1 - jitter)) * step
                dots.addEllipse(in: CGRect(x: x, y: y, width: 1.1, height: 1.1))
            }
        }
        context.fill(
            dots,
            with: .color(argbColor(wash.structureInkArgb, opacity: Double(wash.paperGrainAlpha)))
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
            with: .color(argbColor(layout.skyWash.lampCoreArgb, opacity: glowAlpha)),
            style: StrokeStyle(lineWidth: 3.2, lineCap: .round)
        )
        context.stroke(
            road,
            with: .color(argbColor(layout.skyWash.structureInkArgb, opacity: 0.42)),
            style: StrokeStyle(lineWidth: 1.1, lineCap: .round, dash: [4, 4])
        )
    }
}

private struct HorizonLampInteractiveOverlay: View {
    let layout: HorizonSceneLayout
    let onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Void

    @State private var lastHapticMinute: Int?

    var body: some View {
        let lamp = layout.lamp
        let hitDiameter = max(lamp.haloRadiusPt * 2, 48)
        Color.clear
            .frame(width: hitDiameter, height: hitDiameter)
            .contentShape(Circle())
            .position(x: lamp.centerXPt, y: lamp.centerYPt)
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let canvasX = lamp.centerXPt - hitDiameter * 0.5 + value.location.x
                        let adj = HorizonSceneGeometry.mapDragXToRoutineAdjustment(
                            touchXPt: canvasX,
                            canvasWidthPt: layout.canvasWidthPt,
                            isRtl: layout.isRtl
                        )
                        if lastHapticMinute != adj.quantizedMinuteOfDay {
                            lastHapticMinute = adj.quantizedMinuteOfDay
                            VipiHaptics.selectionChanged()
                        }
                        onRoutineAdjusted(adj)
                    }
            )
            .accessibilityElement()
            .accessibilityLabel(
                lamp.isMoonLamp
                    ? Text("Moon lamp, quiet routine at \(lamp.formattedClock). Drag or adjust to shift your routine.")
                    : Text("Sun lamp, routine at \(lamp.formattedClock). Drag or adjust to shift your routine.")
            )
            .accessibilityAdjustableAction { direction in
                let delta = (direction == .increment) ? 30 : -30
                onRoutineAdjusted(
                    HorizonSceneGeometry.stepRoutineMinute(
                        currentMinuteOfDay: lamp.quantizedMinuteOfDay,
                        deltaMinutes: delta
                    )
                )
            }
    }
}

private struct HorizonPromenadeFriendOverlay: View {
    let orb: HorizonPeerOrbLayout
    let layout: HorizonSceneLayout
    let footYPtOverride: CGFloat?
    let characterHeightPtOverride: CGFloat?
    let onTap: () -> Void

    var body: some View {
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let charH = characterHeightPtOverride ?? metrics.characterHeightPt
        let groundY = footYPtOverride ?? metrics.groundYPt
        let hitW = max(charH * 0.85, 44)
        let hitH = max(charH + 18, 44)
        let centerY = groundY - charH * 0.5 + 2
        Button(action: onTap) {
            VStack {
                Spacer(minLength: 0)
                if layout.expandFraction > 0.35 {
                    Text(verbatim: String(orb.displayName.split(separator: " ").first ?? Substring(orb.displayName)))
                        .font(.system(size: 9, weight: .semibold, design: .rounded))
                        .foregroundStyle(VipiDesign.ink)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 1.5)
                        .background(VipiDesign.surface.opacity(0.86), in: Capsule())
                }
            }
            .frame(width: hitW, height: hitH)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .position(x: orb.centerXPt, y: centerY)
        .accessibilityLabel(accessibilityText)
    }

    private var accessibilityText: Text {
        let place = localizedPlaceString(orb.structureId)
        if orb.isWalkieReady {
            return Text("\(orb.displayName) at \(place), walkie ready")
        }
        return Text("\(orb.displayName) at \(place)")
    }
}

/// Horizontally scrollable spatial strip distributing active `+1 Broadcasts` across the living
/// Horizon sky as floating frosted postcard vignettes instead of a corner desktop badge.
private struct HorizonSpatialBroadcastStrip: View {
    let items: [HorizonBroadcastBubbleItem]
    let expandFraction: CGFloat
    let onTap: () -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 12) {
                ForEach(Array(items.enumerated()), id: \.element.senderId) { idx, item in
                    let mono = HorizonSceneGeometry.monogramFor(item.senderName)
                    let name = String(item.senderName.split(separator: " ").first ?? Substring(item.senderName))
                    Button(action: onTap) {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 8) {
                                Text(verbatim: mono)
                                    .font(.system(size: 9, weight: .semibold, design: .rounded))
                                    .foregroundStyle(VipiDesign.ink)
                                    .frame(width: 24, height: 24)
                                    .background(VipiPalette.avatar(item.avatarSlot % 4), in: Circle())
                                Text(verbatim: name)
                                    .font(.system(size: 12, weight: .semibold, design: .rounded))
                                    .foregroundStyle(VipiDesign.ink)
                                    .lineLimit(1)
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 9)
                            .frame(minWidth: 44, minHeight: 44)
                            .background(VipiDesign.surface.opacity(0.82), in: Capsule())
                            Circle()
                                .fill(VipiDesign.surface.opacity(0.78))
                                .frame(width: 5, height: 5)
                                .padding(.leading, 18)
                        }
                        .padding(.top, idx.isMultiple(of: 2) ? 0 : 10)
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityLabel(Text("\(item.senderName) broadcast"))
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, expandFraction < 0.6 ? 8 : 14)
        }
    }
}

private struct HorizonHeldPebbleOverlay: View {
    let pebble: HorizonEnvelopePebbleLayout
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            Canvas { context, size in
                let rect = CGRect(origin: .zero, size: size)
                let rounded = Path(roundedRect: rect, cornerRadius: size.height * 0.36)
                context.fill(rounded, with: .color(VipiDesign.surface))
                context.stroke(
                    rounded,
                    with: .color(VipiPalette.color(.outgoingEdge)),
                    lineWidth: 1.2
                )
                var flap = Path()
                flap.move(to: CGPoint(x: size.width * 0.18, y: size.height * 0.32))
                flap.addLine(to: CGPoint(x: size.width * 0.50, y: size.height * 0.58))
                flap.addLine(to: CGPoint(x: size.width * 0.82, y: size.height * 0.32))
                context.stroke(
                    flap,
                    with: .color(VipiDesign.highlight),
                    style: StrokeStyle(lineWidth: 1.4, lineCap: .round, lineJoin: .round)
                )
                let seal = CGRect(
                    x: size.width * 0.50 - 3.2,
                    y: size.height * 0.58 - 3.2,
                    width: 6.4,
                    height: 6.4
                )
                context.fill(Path(ellipseIn: seal), with: .color(VipiDesign.practiceFill))
            }
            .frame(width: pebble.widthPt, height: pebble.heightPt)
            .frame(minWidth: 48, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .position(x: pebble.centerXPt, y: pebble.centerYPt)
        .accessibilityLabel(Text("\(Int64(pebble.heldCount)) held quiet alerts. Tap to peek"))
    }
}

private struct HorizonWayfinderOverlay: View {
    let shimmer: HorizonWayfinderShimmerLayout
    let onTap: () -> Void

    var body: some View {
        let width = max(abs(shimmer.endXPt - shimmer.startXPt), 56)
        let centerX = (shimmer.startXPt + shimmer.endXPt) * 0.5
        Button(action: onTap) {
            Color.clear
                .frame(width: width, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .position(x: centerX, y: shimmer.baselineYPt)
        .accessibilityLabel(
            Text("Commute delayed \(Int64(shimmer.delayMinutes)) minutes. Tap for Wayfinder")
        )
    }
}

private func localizedPlaceString(_ id: HorizonStructureId) -> String {
    switch id {
    case .home: return String(localized: "Home")
    case .office: return String(localized: "Studio & Work")
    case .cafeBakery: return String(localized: "Café & Bakery")
    case .park: return String(localized: "Park")
    case .library: return String(localized: "Library")
    case .gymPool: return String(localized: "Gym & Pool")
    case .trainSubway: return String(localized: "Transit")
    case .marketBazaar: return String(localized: "Market")
    case .airport: return String(localized: "Travel")
    case .sleeping: return String(localized: "Resting")
    }
}

private func argbColor(_ argb: UInt32, opacity: Double = 1.0) -> Color {
    let r = Double((argb >> 16) & 0xFF) / 255.0
    let g = Double((argb >> 8) & 0xFF) / 255.0
    let b = Double(argb & 0xFF) / 255.0
    return Color(.sRGB, red: r, green: g, blue: b, opacity: opacity)
}
