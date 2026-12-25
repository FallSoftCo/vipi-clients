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
        parcelSession: HorizonParcelSessionState = HorizonParcelSessionState()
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
            ZStack(alignment: .topLeading) {
                HorizonWatercolorBackdropCanvas(
                    layout: layout,
                    reduceMotion: reduceMotion
                )
                HorizonLampInteractiveOverlay(
                    layout: layout,
                    onRoutineAdjusted: actions.onRoutineAdjusted
                )
                ForEach(layout.peerOrbs, id: \.peerId) { orb in
                    HorizonPeerOrbOverlay(
                        orb: orb,
                        onTap: { actions.onPeerOrbTapped(orb.peerId) }
                    )
                }
                if let cluster = layout.broadcastCluster {
                    HorizonBroadcastClusterOverlay(
                        cluster: cluster,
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
    let reduceMotion: Bool

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 24.0, paused: reduceMotion)) { timeline in
            let seconds = timeline.date.timeIntervalSinceReferenceDate
            let phase: CGFloat =
                reduceMotion
                ? 0.35
                : CGFloat((seconds.truncatingRemainder(dividingBy: 3.6)) / 3.6)
            Canvas { context, size in
                drawSkyAndMeadow(in: &context, size: size)
                drawPaperGrain(in: &context, size: size)
                drawSolarArcAndLamp(in: &context)
                if let shimmer = layout.wayfinderShimmer {
                    drawWayfinderShimmer(shimmer, phase: phase, in: &context)
                }
                for structure in layout.structures {
                    drawOccupiedStructure(structure, in: &context)
                }
                for orb in layout.peerOrbs {
                    drawPeerRipples(orb, phase: phase, in: &context)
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

    private func drawSkyAndMeadow(in context: inout GraphicsContext, size: CGSize) {
        let wash = layout.skyWash
        let rect = CGRect(origin: .zero, size: size)
        let skyGradient = Gradient(stops: [
            .init(color: argbColor(wash.zenithArgb), location: 0.00),
            .init(color: argbColor(wash.upperMidArgb), location: 0.34),
            .init(color: argbColor(wash.lowerMidArgb), location: 0.68),
            .init(color: argbColor(wash.horizonGlowArgb), location: 1.00)
        ])
        context.fill(
            Path(rect),
            with: .linearGradient(
                skyGradient,
                startPoint: .zero,
                endPoint: CGPoint(x: 0, y: size.height)
            )
        )

        if wash.ritualVignetteAlpha > 0 {
            let center = CGPoint(x: size.width * 0.5, y: layout.horizonRidgeYPt)
            let ritualGradient = Gradient(colors: [
                argbColor(wash.lampHaloArgb, opacity: Double(wash.ritualVignetteAlpha)),
                .clear
            ])
            context.fill(
                Path(rect),
                with: .radialGradient(
                    ritualGradient,
                    center: center,
                    startRadius: 4,
                    endRadius: size.width * 0.72
                )
            )
        }

        let ridge = layout.horizonRidgeYPt
        var backHill = Path()
        backHill.move(to: CGPoint(x: 0, y: ridge + 8))
        backHill.addCurve(
            to: CGPoint(x: size.width, y: ridge - 6),
            control1: CGPoint(x: size.width * 0.28, y: ridge - 18),
            control2: CGPoint(x: size.width * 0.68, y: ridge + 14)
        )
        backHill.addLine(to: CGPoint(x: size.width, y: size.height))
        backHill.addLine(to: CGPoint(x: 0, y: size.height))
        backHill.closeSubpath()
        context.fill(backHill, with: .color(argbColor(wash.distantHillArgb, opacity: 0.72)))

        var meadow = Path()
        meadow.move(to: CGPoint(x: 0, y: ridge + 4))
        meadow.addCurve(
            to: CGPoint(x: size.width, y: ridge + 8),
            control1: CGPoint(x: size.width * 0.35, y: ridge + 16),
            control2: CGPoint(x: size.width * 0.72, y: ridge - 8)
        )
        meadow.addLine(to: CGPoint(x: size.width, y: size.height))
        meadow.addLine(to: CGPoint(x: 0, y: size.height))
        meadow.closeSubpath()
        context.fill(meadow, with: .color(argbColor(wash.foregroundMeadowArgb)))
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

    private func drawOccupiedStructure(
        _ structure: HorizonStructureLayout,
        in context: inout GraphicsContext
    ) {
        let wash = layout.skyWash
        let outline = Path(HorizonSilhouettePaths.structureOutlinePath(for: structure))
        let alpha = Double(structure.opacity)
        context.fill(outline, with: .color(argbColor(wash.structureFillArgb, opacity: alpha)))
        context.stroke(
            outline,
            with: .color(argbColor(wash.structureInkArgb, opacity: 0.58 * alpha)),
            style: StrokeStyle(lineWidth: 1.3, lineCap: .round, lineJoin: .round)
        )

        if structure.structureId.archetype != .parkCanopy {
            let winW = structure.widthPt * 0.26
            let winH = structure.heightPt * 0.22
            let winRect = CGRect(
                x: structure.centerXPt - winW * 0.5,
                y: structure.baselineYPt - structure.heightPt * 0.40,
                width: winW,
                height: winH
            )
            context.fill(
                Path(roundedRect: winRect, cornerRadius: 3),
                with: .color(argbColor(wash.windowWarmGlowArgb, opacity: 0.86 * alpha))
            )
        }
    }

    private func drawPeerRipples(
        _ orb: HorizonPeerOrbLayout,
        phase: CGFloat,
        in context: inout GraphicsContext
    ) {
        let wash = layout.skyWash
        let center = CGPoint(x: orb.centerXPt, y: orb.centerYPt)
        let baseRadius = orb.diameterPt * 0.5
        for ring in 0..<orb.audioRippleRings {
            let localPhase = (phase + CGFloat(ring) * 0.45).truncatingRemainder(dividingBy: 1.0)
            let radius = baseRadius * (1.14 + 0.34 * localPhase)
            let baseAlpha = wash.isSanctuaryDesaturated ? 0.16 : 0.30
            let alpha = Double(1 - localPhase) * baseAlpha
            let rect = CGRect(
                x: center.x - radius,
                y: center.y - radius,
                width: radius * 2,
                height: radius * 2
            )
            context.stroke(
                Path(ellipseIn: rect),
                with: .color(argbColor(wash.structureInkArgb, opacity: alpha)),
                lineWidth: 1.3
            )
        }
        if orb.showsChatterBubble {
            let bubbleRect = CGRect(
                x: center.x + baseRadius * 0.78 - 7,
                y: center.y - baseRadius * 0.74 - 7,
                width: 14,
                height: 14
            )
            context.fill(Path(ellipseIn: bubbleRect), with: .color(argbColor(wash.structureFillArgb)))
            context.stroke(
                Path(ellipseIn: bubbleRect),
                with: .color(argbColor(wash.structureInkArgb, opacity: 0.45)),
                lineWidth: 1
            )
        }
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

private struct HorizonPeerOrbOverlay: View {
    let orb: HorizonPeerOrbLayout
    let onTap: () -> Void

    @State private var decodedImage: UIImage?
    @State private var decodedKey: String?

    private var imageKey: String? {
        guard let data = orb.avatarJpeg else { return nil }
        let maxPx = max(96, Int((orb.diameterPt * 3).rounded(.up)))
        return "horizon-orb:\(orb.peerId):\(maxPx):\(DecodedImageCache.dataHashHex(data))"
    }

    var body: some View {
        let key = imageKey
        let photo = key.flatMap { current in
            DecodedImageCache.shared.cachedImage(for: current)
                ?? (decodedKey == current ? decodedImage : nil)
        }
        Button(action: onTap) {
            Group {
                if let photo {
                    Image(uiImage: photo)
                        .resizable()
                        .scaledToFill()
                } else {
                    Text(verbatim: orb.monogram)
                        .font(
                            .system(
                                size: min(max(orb.diameterPt * 0.34, 13), 32),
                                weight: .semibold,
                                design: .rounded
                            )
                        )
                        .foregroundStyle(VipiDesign.ink)
                }
            }
            .frame(width: orb.diameterPt, height: orb.diameterPt)
            .background(VipiPalette.avatar(orb.avatarSlot % 4), in: Circle())
            .clipShape(Circle())
            .overlay(Circle().strokeBorder(VipiDesign.surface, lineWidth: 1.5))
        }
        .buttonStyle(VipiPressStyle())
        .position(x: orb.centerXPt, y: orb.centerYPt)
        .accessibilityLabel(accessibilityText)
        .task(id: key) {
            guard let data = orb.avatarJpeg, let key else {
                decodedKey = nil
                decodedImage = nil
                return
            }
            if let cached = DecodedImageCache.shared.cachedImage(for: key) {
                decodedKey = key
                decodedImage = cached
                return
            }
            let maxPx = max(96, Int((orb.diameterPt * 3).rounded(.up)))
            let loaded = await DecodedImageCache.shared.decodeAndCache(
                data: data,
                key: key,
                maxPixelSize: maxPx
            )
            guard !Task.isCancelled else { return }
            decodedKey = key
            decodedImage = loaded
        }
    }

    private var accessibilityText: Text {
        let place = localizedPlaceString(orb.structureId)
        if orb.isWalkieReady {
            return Text("\(orb.displayName) at \(place), walkie ready")
        }
        return Text("\(orb.displayName) at \(place)")
    }
}

private struct HorizonBroadcastClusterOverlay: View {
    let cluster: HorizonBroadcastClusterLayout
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 4) {
                ForEach(Array(cluster.previewMonograms.enumerated()), id: \.offset) { idx, mono in
                    let slot = idx < cluster.previewAvatarSlots.count ? cluster.previewAvatarSlots[idx] : 0
                    Text(verbatim: mono)
                        .font(.system(size: 9, weight: .semibold, design: .rounded))
                        .foregroundStyle(VipiDesign.ink)
                        .frame(width: 22, height: 22)
                        .background(VipiPalette.avatar(slot % 4), in: Circle())
                        .overlay(Circle().strokeBorder(VipiDesign.separator, lineWidth: 0.75))
                }
            }
            .padding(.horizontal, 10)
            .frame(width: cluster.widthPt, height: cluster.heightPt)
            .background(VipiDesign.surface.opacity(0.92), in: Capsule())
            .overlay(
                Capsule().strokeBorder(
                    cluster.hasFreshBroadcast ? VipiPalette.color(.outgoingEdge) : VipiDesign.separator,
                    lineWidth: 1
                )
            )
        }
        .buttonStyle(VipiPressStyle())
        .position(x: cluster.centerXPt, y: cluster.centerYPt)
        .accessibilityLabel(Text("\(Int64(cluster.totalCount)) new broadcasts waiting"))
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
