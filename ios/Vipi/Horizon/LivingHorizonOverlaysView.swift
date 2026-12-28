import SwiftUI
import VipiCore

/// Deterministic gesture classification separating a quick Sun/Moon ritual tap
/// from a horizontal routine-time drag on `HorizonLampInteractiveOverlay`.
public enum HorizonLampGesturePolicy: Sendable {
    public static let tapSlopPt: CGFloat = 10

    public static func isQuickTap(translationWidth: CGFloat, translationHeight: CGFloat) -> Bool {
        hypot(translationWidth, translationHeight) < tapSlopPt
    }
}

struct HorizonLampInteractiveOverlay: View {
    let layout: HorizonSceneLayout
    var activeRitualWindow: Bool = false
    var onWake: (() -> Void)? = nil
    var onDragActiveChanged: ((Bool) -> Void)? = nil
    var onLampTapped: (() -> Void)? = nil
    let onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var lastHapticMinute: Int?
    @State private var dragMovedBeyondTap = false
    @GestureState private var isLampGestureActive = false

    var body: some View {
        let lamp = layout.lamp
        let hitDiameter = max(lamp.haloRadiusPt * 2, 48)
        ZStack {
            if activeRitualWindow {
                HorizonCelestialRitualShimmer(
                    radiusPt: max(lamp.radiusPt + 5, 16),
                    isMoon: lamp.isMoonLamp,
                    reduceMotion: reduceMotion
                )
                .allowsHitTesting(false)
            }
            Color.clear
        }
        .frame(width: hitDiameter, height: hitDiameter)
        .contentShape(Circle())
        .position(x: lamp.centerXPt, y: lamp.centerYPt)
        .gesture(
            DragGesture(minimumDistance: 0)
                .updating($isLampGestureActive) { _, active, _ in
                    active = true
                }
                .onChanged { value in
                    onWake?()
                    if !dragMovedBeyondTap
                        && HorizonLampGesturePolicy.isQuickTap(
                            translationWidth: value.translation.width,
                            translationHeight: value.translation.height
                        )
                    {
                        return
                    }
                    dragMovedBeyondTap = true
                    onDragActiveChanged?(true)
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
                .onEnded { value in
                    let wasTap =
                        !dragMovedBeyondTap
                        && HorizonLampGesturePolicy.isQuickTap(
                            translationWidth: value.translation.width,
                            translationHeight: value.translation.height
                        )
                    dragMovedBeyondTap = false
                    onDragActiveChanged?(false)
                    if wasTap, let onLampTapped {
                        VipiHaptics.selectionChanged()
                        onLampTapped()
                    }
                }
        )
        .onChange(of: isLampGestureActive) { _, active in
            if !active {
                dragMovedBeyondTap = false
            }
            onDragActiveChanged?(active)
        }
        .onDisappear {
            dragMovedBeyondTap = false
            onDragActiveChanged?(false)
        }
        .accessibilityElement()
        .accessibilityLabel(accessibilityText(for: lamp))
        .accessibilityAction(named: Text("Open daily ritual")) {
            onLampTapped?()
        }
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

    private func accessibilityText(for lamp: HorizonLampLayout) -> Text {
        if activeRitualWindow {
            let minute = HorizonSceneGeometry.normalizeMinuteOfDay(lamp.quantizedMinuteOfDay)
            let window = BroadcastsDeckEngine.activeRitualWindowForMinuteOfDay(minute)
            let isGoodnight =
                window == .goodnight || (window == .dissolved && HorizonSceneGeometry.isMoonMinute(minute))
            return isGoodnight
                ? Text("Goodnight Moon ritual ready at \(lamp.formattedClock). Tap to open, or drag to shift routine.")
                : Text("Morning Sun ritual ready at \(lamp.formattedClock). Tap to open, or drag to shift routine.")
        }
        return lamp.isMoonLamp
            ? Text("Moon lamp, quiet routine at \(lamp.formattedClock). Tap for ritual or drag to shift your routine.")
            : Text("Sun lamp, routine at \(lamp.formattedClock). Tap for ritual or drag to shift your routine.")
    }
}

/// Subtle luminous shimmer ring + tiny orbiting spark rendered around the Sun or Moon
/// during an active Morning Sunrise or Goodnight Lantern ritual window.
private struct HorizonCelestialRitualShimmer: View {
    let radiusPt: CGFloat
    let isMoon: Bool
    let reduceMotion: Bool
    @State private var pulse = false
    @State private var orbitDegrees: Double = 0

    var body: some View {
        let shimmerColor =
            isMoon
            ? Color(red: 0.96, green: 0.86, blue: 0.56)
            : Color(red: 1.00, green: 0.78, blue: 0.42)
        ZStack {
            Circle()
                .strokeBorder(
                    AngularGradient(
                        colors: [
                            shimmerColor.opacity(0.08),
                            shimmerColor.opacity(0.72),
                            shimmerColor.opacity(0.18),
                            shimmerColor.opacity(0.56),
                            shimmerColor.opacity(0.08)
                        ],
                        center: .center
                    ),
                    lineWidth: 1.5
                )
                .frame(width: radiusPt * 2, height: radiusPt * 2)
                .scaleEffect(pulse ? 1.14 : 0.98)
                .opacity(pulse ? 0.92 : 0.55)

            Circle()
                .fill(shimmerColor)
                .frame(width: 4.5, height: 4.5)
                .shadow(color: shimmerColor.opacity(0.85), radius: 3)
                .offset(x: radiusPt + 3)
                .rotationEffect(.degrees(reduceMotion ? -35 : orbitDegrees))
        }
        .onAppear {
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 2.2).repeatForever(autoreverses: true)) {
                pulse = true
            }
            withAnimation(.linear(duration: 9.0).repeatForever(autoreverses: false)) {
                orbitDegrees = 360
            }
        }
    }
}

public enum HorizonOverlayBounds: Sendable {
    public static let friendPillBottomMarginPt: CGFloat = 8

    /// Clamps the promenade friend hit-box center Y (whose name pill sits at the bottom edge)
    /// strictly inside `[0, canvasHeightPt - bottomSafeInsetPt - marginPt]` so pills stay legible
    /// in short landscape viewports and clear of the home indicator.
    public static func clampedFriendHitCenterYPt(
        groundYPt: CGFloat,
        charHeightPt: CGFloat,
        hitHeightPt: CGFloat,
        canvasHeightPt: CGFloat,
        bottomSafeInsetPt: CGFloat = 0,
        marginPt: CGFloat = friendPillBottomMarginPt
    ) -> CGFloat {
        let rawCenterY = groundYPt - charHeightPt * 0.5 + 2
        let safeInset = bottomSafeInsetPt.isFinite ? max(0, bottomSafeInsetPt) : 0
        let safeCanvasH = canvasHeightPt.isFinite ? max(hitHeightPt, canvasHeightPt) : hitHeightPt
        let maxBottomY = max(hitHeightPt, safeCanvasH - safeInset - marginPt)
        let minCenterY = hitHeightPt * 0.5
        let maxCenterY = max(minCenterY, maxBottomY - hitHeightPt * 0.5)
        return min(max(rawCenterY, minCenterY), maxCenterY)
    }
}

struct HorizonPromenadeFriendOverlay: View {
    let orb: HorizonPeerOrbLayout
    let layout: HorizonSceneLayout
    let footYPtOverride: CGFloat?
    let characterHeightPtOverride: CGFloat?
    let isFocused: Bool
    var bottomSafeInsetPt: CGFloat = 0
    let onTap: () -> Void

    var body: some View {
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let charH = (characterHeightPtOverride ?? metrics.characterHeightPt) * (isFocused ? 1.15 : 1.0)
        let groundY = (footYPtOverride ?? metrics.groundYPt) + (isFocused ? 2.5 : 0)
        let hitW = max(charH * 0.88, 44)
        let hitH = max(charH + 20, 44)
        let centerY = HorizonOverlayBounds.clampedFriendHitCenterYPt(
            groundYPt: groundY,
            charHeightPt: charH,
            hitHeightPt: hitH,
            canvasHeightPt: layout.canvasHeightPt,
            bottomSafeInsetPt: bottomSafeInsetPt
        )
        Button(action: onTap) {
            VStack {
                Spacer(minLength: 0)
                if layout.expandFraction > 0.35 {
                    Text(verbatim: String(orb.displayName.split(separator: " ").first ?? Substring(orb.displayName)))
                        .font(
                            .system(size: isFocused ? 10 : 9, weight: isFocused ? .semibold : .medium, design: .rounded)
                        )
                        .foregroundStyle(Color(red: 0.992, green: 0.961, blue: 0.914))
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(
                            Color(red: 0.141, green: 0.098, blue: 0.133).opacity(isFocused ? 0.92 : 0.82),
                            in: Capsule()
                        )
                        .overlay(
                            Capsule()
                                .strokeBorder(
                                    isFocused
                                        ? VipiPalette.color(.action).opacity(0.88)
                                        : Color.white.opacity(0.28),
                                    lineWidth: isFocused ? 1.2 : 0.7
                                )
                        )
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
        let place = localizedHorizonPlaceString(orb.structureId)
        if orb.isWalkieReady {
            return Text("\(orb.displayName) at \(place), walkie ready")
        }
        return Text("\(orb.displayName) at \(place)")
    }
}

/// Horizontally scrollable spatial thought-postcard strip floating in the mid-sky horizon band
/// above the streetscape (with live illustrated Mirror portraits + warm serif whispers).
struct HorizonSpatialBroadcastStrip: View {
    let items: [HorizonBroadcastBubbleItem]
    let snippetsBySender: [String: String]
    let canvasHeightPt: CGFloat
    let expandFraction: CGFloat
    var onWake: (() -> Void)? = nil
    let onItemTap: (String) -> Void

    var body: some View {
        let midSkyTop: CGFloat =
            expandFraction < 0.55 ? 8 : min(68, max(24, canvasHeightPt * 0.18))
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 12) {
                ForEach(Array(items.enumerated()), id: \.element.senderId) { idx, item in
                    let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: item.avatarSlot)
                    let identity = MirrorIdentityDescriptor(
                        revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts
                    )
                    let name = String(item.senderName.split(separator: " ").first ?? Substring(item.senderName))
                    let snippet = snippetsBySender[item.senderId]
                    let ringColor =
                        item.isFresh
                        ? VipiPalette.color(.action).opacity(0.72)
                        : VipiDesign.ink.opacity(0.16)

                    Button {
                        onWake?()
                        onItemTap(item.senderId)
                    } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 9) {
                                MirrorAvatarCanvas(
                                    identity: identity,
                                    catalog: MirrorV3CatalogCodec.corePackV3,
                                    surface: .mirrorStudio,
                                    activeClips: [],
                                    explicitReduceMotion: true,
                                    showHybridCornerBadge: false,
                                    borderless: true,
                                    framing: .portrait
                                )
                                .frame(width: 32, height: 32)
                                .clipShape(Circle())
                                .overlay(Circle().strokeBorder(ringColor, lineWidth: 1.5))

                                VStack(alignment: .leading, spacing: 1) {
                                    Text(verbatim: name)
                                        .font(.system(size: 12, weight: .bold, design: .rounded))
                                        .foregroundStyle(Color(red: 0.14, green: 0.09, blue: 0.13))
                                        .lineLimit(1)
                                    if let snippet, !snippet.isEmpty {
                                        Text(verbatim: snippet)
                                            .font(.system(size: 11, design: .serif).italic())
                                            .foregroundStyle(Color(red: 0.31, green: 0.23, blue: 0.28))
                                            .lineLimit(1)
                                    }
                                }
                            }
                            .padding(.leading, 7)
                            .padding(.trailing, 14)
                            .padding(.vertical, 6)
                            .frame(minWidth: 44, minHeight: 46)
                            .background(
                                Color(red: 1.0, green: 0.988, blue: 0.969).opacity(0.92),
                                in: RoundedRectangle(cornerRadius: 22, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 22, style: .continuous)
                                    .strokeBorder(ringColor, lineWidth: 1)
                            )

                            HStack(spacing: 3) {
                                Circle()
                                    .fill(Color(red: 1.0, green: 0.988, blue: 0.969).opacity(0.86))
                                    .frame(width: 5.5, height: 5.5)
                                Circle()
                                    .fill(Color(red: 1.0, green: 0.988, blue: 0.969).opacity(0.68))
                                    .frame(width: 3.5, height: 3.5)
                                    .padding(.top, 3)
                            }
                            .padding(.leading, 20)
                        }
                        .padding(.top, idx.isMultiple(of: 2) ? 0 : 12)
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityLabel(Text("\(item.senderName) broadcast"))
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, midSkyTop)
        }
    }
}

struct HorizonHeldPebbleOverlay: View {
    let pebble: HorizonEnvelopePebbleLayout
    var onWake: (() -> Void)? = nil
    let onTap: () -> Void

    var body: some View {
        Button {
            onWake?()
            onTap()
        } label: {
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

struct HorizonWayfinderOverlay: View {
    let shimmer: HorizonWayfinderShimmerLayout
    var onWake: (() -> Void)? = nil
    let onTap: () -> Void

    var body: some View {
        let width = max(abs(shimmer.endXPt - shimmer.startXPt), 56)
        let centerX = (shimmer.startXPt + shimmer.endXPt) * 0.5
        Button {
            onWake?()
            onTap()
        } label: {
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

func localizedHorizonPlaceString(_ id: HorizonStructureId) -> String {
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

func horizonArgbColor(_ argb: UInt32, opacity: Double = 1.0) -> Color {
    let r = Double((argb >> 16) & 0xFF) / 255.0
    let g = Double((argb >> 8) & 0xFF) / 255.0
    let b = Double(argb & 0xFF) / 255.0
    return Color(.sRGB, red: r, green: g, blue: b, opacity: opacity)
}
