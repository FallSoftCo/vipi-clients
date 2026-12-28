import SwiftUI
import VipiCore

/// Compact procedural `< 10 KB` watercolor scene specification for Floor `+1` Morning & Goodnight
/// Daily Greeting Rituals (`< 512 B` canonical JSON each).
public struct DailyRitualSceneSpec: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { sceneId }
    public let sceneId: String
    public let ritualKind: GreetingRitualKind
    public let localizedTitle: String
    public let skyTopArgb: UInt32
    public let skyMidArgb: UInt32
    public let skyHorizonArgb: UInt32
    public let accentPrimaryArgb: UInt32
    public let accentSecondaryArgb: UInt32
    public let silhouetteArgb: UInt32
    public let motifPoints: [CGPoint]

    public func toCompactProceduralJson() -> String {
        BroadcastJson.objVal([
            "v": .intVal(1),
            "scene_id": .strVal(sceneId),
            "kind": .strVal(ritualKind.rawValue),
            "sky": .arrVal([
                .intVal(Int64(skyTopArgb)),
                .intVal(Int64(skyMidArgb)),
                .intVal(Int64(skyHorizonArgb))
            ]),
            "accents": .arrVal([
                .intVal(Int64(accentPrimaryArgb)),
                .intVal(Int64(accentSecondaryArgb)),
                .intVal(Int64(silhouetteArgb))
            ]),
            "motifs": .arrVal(
                motifPoints.map { pt in
                    .arrVal([
                        .intVal(Int64((pt.x * 1_000).rounded())),
                        .intVal(Int64((pt.y * 1_000).rounded()))
                    ])
                }
            )
        ]).toCanonicalJson()
    }

    public var serializedByteCount: Int {
        Data(toCompactProceduralJson().utf8).count
    }
}

/// Curated Guava & Ink procedural scene catalog (`< 10 KB` hard budget per scene).
public enum DailyRitualProceduralCatalog: Sendable {
    public static let maxSceneSpecBytes = 10_240

    public static var allScenes: [DailyRitualSceneSpec] {
        [
            DailyRitualSceneSpec(
                sceneId: "sunrise_bloom",
                ritualKind: .morning,
                localizedTitle: String(localized: "Sunrise Bloom"),
                skyTopArgb: 0xFFFCE3D2,
                skyMidArgb: 0xFFF6B7A4,
                skyHorizonArgb: 0xFFFFF5E8,
                accentPrimaryArgb: 0xFFE86F5C,
                accentSecondaryArgb: 0xFFF4C57C,
                silhouetteArgb: 0xFF6B3A4B,
                motifPoints: [
                    CGPoint(x: 0.24, y: 0.72),
                    CGPoint(x: 0.50, y: 0.66),
                    CGPoint(x: 0.76, y: 0.74)
                ]
            ),
            DailyRitualSceneSpec(
                sceneId: "steaming_matcha",
                ritualKind: .morning,
                localizedTitle: String(localized: "Steaming Matcha"),
                skyTopArgb: 0xFFF8F1E5,
                skyMidArgb: 0xFFEADDC9,
                skyHorizonArgb: 0xFFD9E2C8,
                accentPrimaryArgb: 0xFF7B9A6D,
                accentSecondaryArgb: 0xFFF4EFE6,
                silhouetteArgb: 0xFF4A363D,
                motifPoints: [
                    CGPoint(x: 0.42, y: 0.44),
                    CGPoint(x: 0.50, y: 0.36),
                    CGPoint(x: 0.58, y: 0.42)
                ]
            ),
            DailyRitualSceneSpec(
                sceneId: "gentle_rain",
                ritualKind: .morning,
                localizedTitle: String(localized: "Gentle Rain"),
                skyTopArgb: 0xFFDDE4E8,
                skyMidArgb: 0xFFE9E2DC,
                skyHorizonArgb: 0xFFF7ECE3,
                accentPrimaryArgb: 0xFF8AA2B2,
                accentSecondaryArgb: 0xFFF2C2A8,
                silhouetteArgb: 0xFF53404D,
                motifPoints: [
                    CGPoint(x: 0.20, y: 0.25),
                    CGPoint(x: 0.38, y: 0.35),
                    CGPoint(x: 0.60, y: 0.28),
                    CGPoint(x: 0.78, y: 0.40)
                ]
            ),
            DailyRitualSceneSpec(
                sceneId: "starry_window",
                ritualKind: .goodnight,
                localizedTitle: String(localized: "Starry Window"),
                skyTopArgb: 0xFF221B22,
                skyMidArgb: 0xFF30252C,
                skyHorizonArgb: 0xFF48252E,
                accentPrimaryArgb: 0xFFF6DB8D,
                accentSecondaryArgb: 0xFFF4BAAA,
                silhouetteArgb: 0xFF181317,
                motifPoints: [
                    CGPoint(x: 0.28, y: 0.28),
                    CGPoint(x: 0.46, y: 0.20),
                    CGPoint(x: 0.68, y: 0.32),
                    CGPoint(x: 0.35, y: 0.46),
                    CGPoint(x: 0.62, y: 0.48)
                ]
            ),
            DailyRitualSceneSpec(
                sceneId: "paper_lanterns",
                ritualKind: .goodnight,
                localizedTitle: String(localized: "Paper Lanterns"),
                skyTopArgb: 0xFF221B22,
                skyMidArgb: 0xFF382B36,
                skyHorizonArgb: 0xFF5C3542,
                accentPrimaryArgb: 0xFFF5BAA0,
                accentSecondaryArgb: 0xFFF6DB8D,
                silhouetteArgb: 0xFF181317,
                motifPoints: [
                    CGPoint(x: 0.26, y: 0.42),
                    CGPoint(x: 0.52, y: 0.34),
                    CGPoint(x: 0.76, y: 0.46)
                ]
            ),
            DailyRitualSceneSpec(
                sceneId: "fireflies",
                ritualKind: .goodnight,
                localizedTitle: String(localized: "Fireflies"),
                skyTopArgb: 0xFF201D20,
                skyMidArgb: 0xFF2E282C,
                skyHorizonArgb: 0xFF3E3136,
                accentPrimaryArgb: 0xFFF6DB8D,
                accentSecondaryArgb: 0xFFD8DCB4,
                silhouetteArgb: 0xFF161316,
                motifPoints: [
                    CGPoint(x: 0.22, y: 0.54),
                    CGPoint(x: 0.38, y: 0.38),
                    CGPoint(x: 0.55, y: 0.50),
                    CGPoint(x: 0.72, y: 0.34),
                    CGPoint(x: 0.82, y: 0.58)
                ]
            )
        ]
    }

    public static func resolve(sceneId: String, fallbackKind: GreetingRitualKind) -> DailyRitualSceneSpec {
        let normalized = sceneId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let catalog = allScenes
        if let exact = catalog.first(where: { $0.sceneId == normalized }) {
            return exact
        }
        return catalog.first(where: { $0.sceneId == fallbackKind.defaultSceneId }) ?? catalog[0]
    }

    public static func scenes(for kind: GreetingRitualKind) -> [DailyRitualSceneSpec] {
        allScenes.filter { $0.ritualKind == kind }
    }

    public static func formatCrossTimezoneClock(_ bridge: CrossTimezoneRitualBridge) -> String? {
        guard bridge.isBridgedAbroad, bridge.isTimezoneShared, let zoneId = bridge.peerZoneId else {
            return nil
        }
        let city = zoneId.split(separator: "/").last.map(String.init)?.replacingOccurrences(of: "_", with: " ")
        guard let city, !city.isEmpty else { return nil }
        guard let hour = bridge.peerHour24 else { return city }
        let minute = bridge.peerMinute ?? 0
        return String(format: "%@ %02d:%02d", city, hour, minute)
    }

    static func color(_ argb: UInt32, opacity: Double = 1.0) -> Color {
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        return Color(red: r, green: g, blue: b, opacity: opacity)
    }
}

/// Procedural Guava & Ink watercolor SwiftUI `Canvas` rendering a `< 10 KB` `DailyRitualSceneSpec`.
public struct DailyRitualCanvasView: View {
    public let spec: DailyRitualSceneSpec

    public init(spec: DailyRitualSceneSpec) {
        self.spec = spec
    }

    public var body: some View {
        Canvas { context, size in
            let rect = CGRect(origin: .zero, size: size)
            context.fill(
                Path(rect),
                with: .linearGradient(
                    Gradient(colors: [
                        DailyRitualProceduralCatalog.color(spec.skyTopArgb),
                        DailyRitualProceduralCatalog.color(spec.skyMidArgb),
                        DailyRitualProceduralCatalog.color(spec.skyHorizonArgb)
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: 0, y: size.height)
                )
            )
            switch spec.sceneId {
            case "sunrise_bloom":
                drawSunriseBloom(in: &context, size: size)
            case "steaming_matcha":
                drawSteamingMatcha(in: &context, size: size)
            case "gentle_rain":
                drawGentleRain(in: &context, size: size)
            case "paper_lanterns":
                drawPaperLanterns(in: &context, size: size)
            case "fireflies":
                drawFireflies(in: &context, size: size)
            default:
                drawStarryWindow(in: &context, size: size)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spec.localizedTitle)
    }

    private func drawSunriseBloom(in context: inout GraphicsContext, size: CGSize) {
        let minDim = min(size.width, size.height)
        let center = CGPoint(x: size.width * 0.5, y: size.height * 0.58)
        let haloR = minDim * 0.36
        context.fill(
            Path(ellipseIn: CGRect(x: center.x - haloR, y: center.y - haloR, width: haloR * 2, height: haloR * 2)),
            with: .color(DailyRitualProceduralCatalog.color(spec.accentSecondaryArgb, opacity: 0.34))
        )
        let sunR = minDim * 0.21
        context.fill(
            Path(ellipseIn: CGRect(x: center.x - sunR, y: center.y - sunR, width: sunR * 2, height: sunR * 2)),
            with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb, opacity: 0.88))
        )
        var hill = Path()
        hill.move(to: CGPoint(x: 0, y: size.height * 0.76))
        hill.addQuadCurve(
            to: CGPoint(x: size.width * 0.65, y: size.height * 0.74),
            control: CGPoint(x: size.width * 0.32, y: size.height * 0.58)
        )
        hill.addQuadCurve(
            to: CGPoint(x: size.width, y: size.height * 0.70),
            control: CGPoint(x: size.width * 0.84, y: size.height * 0.82)
        )
        hill.addLine(to: CGPoint(x: size.width, y: size.height))
        hill.addLine(to: CGPoint(x: 0, y: size.height))
        hill.closeSubpath()
        context.fill(hill, with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.22)))

        for pt in spec.motifPoints {
            let b = CGPoint(x: size.width * pt.x, y: size.height * pt.y)
            var stem = Path()
            stem.move(to: CGPoint(x: b.x, y: size.height))
            stem.addLine(to: b)
            context.stroke(
                stem,
                with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.55)),
                style: StrokeStyle(lineWidth: 2.5, lineCap: .round)
            )
            context.fill(
                Path(ellipseIn: CGRect(x: b.x - 8, y: b.y - 8, width: 16, height: 16)),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb))
            )
        }
    }

    private func drawSteamingMatcha(in context: inout GraphicsContext, size: CGSize) {
        let bowlRect = CGRect(
            x: size.width * 0.33,
            y: size.height * 0.56,
            width: size.width * 0.34,
            height: size.height * 0.23
        )
        context.fill(
            Path(roundedRect: bowlRect, cornerRadius: 18),
            with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.85))
        )
        let teaRect = CGRect(x: size.width * 0.35, y: size.height * 0.53, width: size.width * 0.30, height: 16)
        context.fill(
            Path(ellipseIn: teaRect),
            with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb))
        )
        for pt in spec.motifPoints {
            let x = size.width * pt.x
            let topY = size.height * (pt.y - 0.16)
            let botY = size.height * (pt.y + 0.08)
            var wisp = Path()
            wisp.move(to: CGPoint(x: x, y: botY))
            wisp.addCurve(
                to: CGPoint(x: x, y: topY),
                control1: CGPoint(x: x - 12, y: (botY + topY) * 0.55),
                control2: CGPoint(x: x + 12, y: (botY + topY) * 0.42)
            )
            context.stroke(
                wisp,
                with: .color(DailyRitualProceduralCatalog.color(spec.accentSecondaryArgb, opacity: 0.8)),
                style: StrokeStyle(lineWidth: 3.5, lineCap: .round)
            )
        }
    }

    private func drawGentleRain(in context: inout GraphicsContext, size: CGSize) {
        for (idx, pt) in spec.motifPoints.enumerated() {
            let x = size.width * pt.x
            let y = size.height * pt.y
            var streak = Path()
            streak.move(to: CGPoint(x: x, y: y))
            streak.addLine(to: CGPoint(x: x - 14, y: y + 40 + CGFloat(idx * 4)))
            context.stroke(
                streak,
                with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb, opacity: 0.6)),
                style: StrokeStyle(lineWidth: 2.5, lineCap: .round)
            )
        }
        let sill = CGRect(x: 0, y: size.height * 0.84, width: size.width, height: size.height * 0.16)
        context.fill(
            Path(sill),
            with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.2))
        )
    }

    private func drawStarryWindow(in context: inout GraphicsContext, size: CGSize) {
        let minDim = min(size.width, size.height)
        let moonR = minDim * 0.13
        let moonCenter = CGPoint(x: size.width * 0.66, y: size.height * 0.32)
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: moonCenter.x - moonR,
                    y: moonCenter.y - moonR,
                    width: moonR * 2,
                    height: moonR * 2
                )
            ),
            with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb))
        )
        let maskR = minDim * 0.11
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: moonCenter.x - maskR + minDim * 0.05,
                    y: moonCenter.y - maskR - minDim * 0.03,
                    width: maskR * 2,
                    height: maskR * 2
                )
            ),
            with: .color(DailyRitualProceduralCatalog.color(spec.skyMidArgb))
        )
        for pt in spec.motifPoints {
            let s = CGPoint(x: size.width * pt.x, y: size.height * pt.y)
            context.fill(
                Path(ellipseIn: CGRect(x: s.x - 2.5, y: s.y - 2.5, width: 5, height: 5)),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb, opacity: 0.85))
            )
        }
        let frame = CGRect(x: 8, y: 8, width: size.width - 16, height: size.height - 16)
        context.stroke(
            Path(roundedRect: frame, cornerRadius: 20),
            with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb)),
            lineWidth: 10
        )
    }

    private func drawPaperLanterns(in context: inout GraphicsContext, size: CGSize) {
        let minDim = min(size.width, size.height)
        let water = CGRect(x: 0, y: size.height * 0.74, width: size.width, height: size.height * 0.26)
        context.fill(
            Path(water),
            with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.34))
        )
        let glowR = minDim * 0.22
        let bodyW = minDim * 0.19
        let bodyH = minDim * 0.27
        let capH = max(1.0, bodyH * 0.16)
        let capW = bodyW * 0.62
        let cordWidth = max(0.75, minDim * 0.025)
        let cornerR = bodyW * 0.38
        for pt in spec.motifPoints {
            let cx = size.width * pt.x
            let cy = size.height * pt.y
            // Hanging string from top sky edge
            var cord = Path()
            cord.move(to: CGPoint(x: cx, y: 0))
            cord.addLine(to: CGPoint(x: cx, y: cy - bodyH * 0.5))
            context.stroke(
                cord,
                with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.55)),
                style: StrokeStyle(lineWidth: cordWidth, lineCap: .round)
            )
            // Soft outer halo scaled cleanly for both 36pt badges and 176pt cards
            context.fill(
                Path(ellipseIn: CGRect(x: cx - glowR, y: cy - glowR, width: glowR * 2, height: glowR * 2)),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentSecondaryArgb, opacity: 0.28))
            )
            // Warm glowing paper body
            context.fill(
                Path(
                    roundedRect: CGRect(x: cx - bodyW * 0.5, y: cy - bodyH * 0.5, width: bodyW, height: bodyH),
                    cornerRadius: cornerR),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb))
            )
            // Inner candle core highlight
            let coreW = bodyW * 0.48
            let coreH = bodyH * 0.56
            context.fill(
                Path(ellipseIn: CGRect(x: cx - coreW * 0.5, y: cy - coreH * 0.5, width: coreW, height: coreH)),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentSecondaryArgb, opacity: 0.72))
            )
            // Top & bottom lantern caps
            context.fill(
                Path(
                    roundedRect: CGRect(
                        x: cx - capW * 0.5, y: cy - bodyH * 0.5 - capH * 0.45, width: capW, height: capH),
                    cornerRadius: capH * 0.3),
                with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.85))
            )
            context.fill(
                Path(
                    roundedRect: CGRect(
                        x: cx - capW * 0.5, y: cy + bodyH * 0.5 - capH * 0.55, width: capW, height: capH),
                    cornerRadius: capH * 0.3),
                with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.85))
            )
            // Subtle water reflection shimmer
            let refW = bodyW * 0.9
            let refH = max(1.5, minDim * 0.045)
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: cx - refW * 0.5, y: size.height * 0.84 - refH * 0.5, width: refW, height: refH)),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentSecondaryArgb, opacity: 0.24))
            )
        }
    }

    private func drawFireflies(in context: inout GraphicsContext, size: CGSize) {
        for idx in 0...5 {
            let x = size.width * (0.12 + CGFloat(idx) * 0.15)
            var reed = Path()
            reed.move(to: CGPoint(x: x, y: size.height))
            reed.addLine(to: CGPoint(x: x + (idx.isMultiple(of: 2) ? 8 : -7), y: size.height * 0.54))
            context.stroke(
                reed,
                with: .color(DailyRitualProceduralCatalog.color(spec.silhouetteArgb, opacity: 0.65)),
                style: StrokeStyle(lineWidth: 3, lineCap: .round)
            )
        }
        for pt in spec.motifPoints {
            let c = CGPoint(x: size.width * pt.x, y: size.height * pt.y)
            context.fill(
                Path(ellipseIn: CGRect(x: c.x - 14, y: c.y - 14, width: 28, height: 28)),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb, opacity: 0.26))
            )
            context.fill(
                Path(ellipseIn: CGRect(x: c.x - 4, y: c.y - 4, width: 8, height: 8)),
                with: .color(DailyRitualProceduralCatalog.color(spec.accentPrimaryArgb))
            )
        }
    }
}

/// Editorial cluster card folding active Morning / Goodnight greetings & Cross-TZ bridges.
public struct DailyRitualClusterCardView: View {
    public let cluster: RitualClusterDeckCard
    public let keepsakeLedger: RitualKeepsakeLedger
    public let onReciprocateRitual: (GreetingRitualKind, String?) -> Void
    public let onReplyPrivately: (String, String) -> Void

    public init(
        cluster: RitualClusterDeckCard,
        keepsakeLedger: RitualKeepsakeLedger,
        onReciprocateRitual: @escaping (GreetingRitualKind, String?) -> Void,
        onReplyPrivately: @escaping (String, String) -> Void
    ) {
        self.cluster = cluster
        self.keepsakeLedger = keepsakeLedger
        self.onReciprocateRitual = onReciprocateRitual
        self.onReplyPrivately = onReplyPrivately
    }

    public var body: some View {
        let lead = cluster.entries.first
        let spec = DailyRitualProceduralCatalog.resolve(
            sceneId: lead?.sceneId ?? cluster.window.defaultSceneId,
            fallbackKind: cluster.window
        )
        let reciprocateKind = lead?.crossTimezoneBridge.recommendedReciprocationKind ?? cluster.window

        VStack(alignment: .leading, spacing: 16) {
            DailyRitualCanvasView(spec: spec)
                .frame(height: 176)

            ForEach(Array(cluster.entries.prefix(4).enumerated()), id: \.element.broadcastId) { idx, entry in
                if idx > 0 {
                    Rectangle()
                        .fill(VipiPalette.color(.separator))
                        .frame(height: 1)
                }
                ritualMemberRow(entry)
            }

            Rectangle()
                .fill(VipiPalette.color(.separator))
                .frame(height: 1)

            Button {
                VipiHaptics.selectionChanged()
                onReciprocateRitual(reciprocateKind, lead?.broadcastId)
            } label: {
                Text(
                    reciprocateKind == .morning
                        ? String(localized: "Send Good Morning")
                        : String(localized: "Send Goodnight")
                )
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.action))
                .frame(minWidth: 44, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle())
        }
        .padding(24)
        .background(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .fill(VipiPalette.color(.surface))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(VipiPalette.color(.incomingEdge), lineWidth: 1)
        )
    }

    @ViewBuilder
    private func ritualMemberRow(_ entry: RitualClusterEntry) -> some View {
        let abroadClock = DailyRitualProceduralCatalog.formatCrossTimezoneClock(entry.crossTimezoneBridge)
        let milestone = keepsakeLedger.unlockedMilestones(peerId: entry.senderId).max()
        let avatarSlot = abs(entry.senderId.hashValue) % 4

        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                Circle()
                    .fill(VipiPalette.avatar(avatarSlot))
                    .frame(width: 32, height: 32)
                    .overlay(
                        Text(String(entry.senderDisplayName.prefix(1)).uppercased())
                            .font(.footnote.weight(.bold))
                            .foregroundStyle(VipiPalette.color(.ink))
                    )

                Text(entry.senderDisplayName)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.ink))
                    .lineLimit(1)

                if let abroadClock {
                    Text(abroadClock)
                        .font(.caption)
                        .foregroundStyle(VipiPalette.color(.secondary))
                }

                Spacer()

                Button {
                    let quick = entry.ritualKind == .morning ? "Good morning!" : "Goodnight!"
                    onReplyPrivately(entry.broadcastId, quick)
                } label: {
                    Text(String(localized: "Reply 1:1"))
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .frame(minWidth: 44, minHeight: 44, alignment: .trailing)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle())
            }

            if let note = entry.note, !note.isEmpty {
                Text(note)
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.ink))
            }

            if let milestone {
                Text(
                    String(
                        format: String(localized: "%1$lld shared greetings keepsake"),
                        Int64(milestone)
                    )
                )
                .font(.caption2)
                .foregroundStyle(VipiPalette.color(.secondary))
            }
        }
    }
}
