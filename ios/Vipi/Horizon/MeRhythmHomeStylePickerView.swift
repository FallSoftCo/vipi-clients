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
                        HorizonHomeStyleArtworkTileView(
                            building: building,
                            selected: selected,
                            colors: colors
                        ) {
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
