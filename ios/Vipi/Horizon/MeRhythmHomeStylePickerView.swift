import SwiftUI
import VipiCore

/// Calm horizontal visual **Home Style** architectural picker inside `"Me"` Beat 4 (`Your Rhythm`).
/// Dynamically lists all `category == .home` styles from `buildings-pack-v1.json.gz` (plus
/// residential regional fallbacks) as live miniature gouache building tiles.
struct MeRhythmHomeStylePickerView: View {
    let cfg: MeHorizonRhythmConfig
    let colors: MeThemeResolvedColors
    let onSelectHomeBuilding: (String) -> Void

    private var homeBuildings: [HorizonPackBuilding] {
        MeRoutinePlacementResolver.availableHomeBuildings()
    }

    private var activeHomeId: String {
        MeRoutinePlacementResolver.effectiveHomeBuilding(config: cfg).id
    }

    var body: some View {
        let buildings = homeBuildings
        let selectedId = activeHomeId
        let activeName = buildings.first(where: { $0.id == selectedId })?.name ?? ""

        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Home style")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(colors.ink)
                Spacer()
                if !activeName.isEmpty {
                    Text(verbatim: activeName)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(colors.secondaryInk)
                        .lineLimit(1)
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(buildings, id: \.id) { building in
                        let selected = building.id == selectedId
                        MeHomeStyleMiniatureTileView(
                            building: building,
                            selected: selected,
                            colors: colors
                        ) {
                            VipiHaptics.selectionChanged()
                            onSelectHomeBuilding(building.id)
                        }
                    }
                }
                .padding(.vertical, 2)
            }
        }
        .accessibilityIdentifier("me-wizard-step4-home-style-picker")
    }
}

private struct MeHomeStyleMiniatureTileView: View {
    let building: HorizonPackBuilding
    let selected: Bool
    let colors: MeThemeResolvedColors
    let action: () -> Void
    @Environment(\.displayScale) private var displayScale

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Canvas { context, size in
                    let footY = size.height * 0.86
                    let skyTop =
                        colors.isDark
                        ? Color(.sRGB, red: 0.16, green: 0.13, blue: 0.23)
                        : Color(.sRGB, red: 0.96, green: 0.91, blue: 0.84)
                    let skyHorizon =
                        colors.isDark
                        ? Color(.sRGB, red: 0.28, green: 0.22, blue: 0.30)
                        : Color(.sRGB, red: 0.99, green: 0.94, blue: 0.89)
                    let groundCol =
                        colors.isDark
                        ? Color(.sRGB, red: 0.20, green: 0.16, blue: 0.20)
                        : Color(.sRGB, red: 0.85, green: 0.78, blue: 0.71)

                    context.fill(
                        Path(CGRect(x: 0, y: 0, width: size.width, height: footY)),
                        with: .linearGradient(
                            Gradient(colors: [skyTop, skyHorizon]),
                            startPoint: .zero,
                            endPoint: CGPoint(x: 0, y: footY)
                        )
                    )
                    context.fill(
                        Path(CGRect(x: 0, y: footY, width: size.width, height: size.height - footY)),
                        with: .color(groundCol)
                    )
                    context.fill(
                        Path(
                            ellipseIn: CGRect(
                                x: size.width * 0.18,
                                y: footY - 3,
                                width: size.width * 0.64,
                                height: 6
                            )
                        ),
                        with: .color(.black.opacity(0.18))
                    )
                    HorizonBuildingPackPainter.draw(
                        building,
                        centerX: size.width * 0.5,
                        baselineY: footY,
                        targetWidth: min(74, size.width * 0.78),
                        nightGlow: (selected || colors.isDark) ? 0.58 : 0.18,
                        renderScale: displayScale,
                        in: &context
                    )
                }
                .frame(maxWidth: .infinity)
                .frame(height: 60)
                .clipShape(RoundedRectangle(cornerRadius: 12))

                Text(verbatim: building.name)
                    .font(.caption2.weight(selected ? .semibold : .medium))
                    .foregroundStyle(selected ? colors.ink : colors.secondaryInk)
                    .multilineTextAlignment(.center)
                    .lineLimit(2, reservesSpace: true)
                    .frame(maxWidth: .infinity)
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 7)
            .frame(width: 114)
            .frame(minHeight: 104)
            .background(
                selected ? colors.accentSwatch.opacity(0.14) : colors.surface,
                in: RoundedRectangle(cornerRadius: 18)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 18)
                    .stroke(
                        selected ? colors.accentSwatch : colors.separator,
                        lineWidth: selected ? 2 : 1
                    )
            )
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("me-home-style-tile-\(building.id)")
    }
}
