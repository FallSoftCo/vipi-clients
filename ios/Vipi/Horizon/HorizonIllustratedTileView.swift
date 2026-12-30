import CoreGraphics
import SwiftUI
import VipiCore

/// Pure artwork metadata descriptor verifying every Horizon / Place option resolves real illustrated artwork.
struct HorizonTileArtworkDescriptor: Equatable, Sendable {
    enum SourceKind: String, Equatable, Sendable {
        case studioPlaceScene = "studio_place_scene"
        case geoBiomeFallback = "geo_biome_fallback"
    }

    let placeId: String
    let title: String
    let breadcrumb: String
    let biome: HorizonWorldBiome
    let sourceKind: SourceKind
}

enum HorizonTileArtworkCatalog {
    nonisolated static func describe(
        place: HorizonResolvedPlaceBiome,
        store: HorizonPlaceSceneStore = .shared
    ) -> HorizonTileArtworkDescriptor {
        let normalized = HorizonFlattenedWorldPainter.normalizePlaceId(place.id)
        let hasScene = HorizonFlattenedWorldPainter.resolvePlaceScene(normalized, store: store) != nil
        return HorizonTileArtworkDescriptor(
            placeId: place.id,
            title: place.name,
            breadcrumb: place.breadcrumb.joined(separator: " · "),
            biome: place.baseBiome,
            sourceKind: hasScene ? .studioPlaceScene : .geoBiomeFallback
        )
    }

    nonisolated static func describe(
        placeId: String,
        store: HorizonPlaceSceneStore = .shared,
        atlas: HorizonGeoBiomeAtlas = .worldAtlasV1
    ) -> HorizonTileArtworkDescriptor? {
        let normalized = HorizonFlattenedWorldPainter.normalizePlaceId(placeId)
        guard let resolved = atlas.resolveById(normalized) else { return nil }
        return describe(place: resolved, store: store)
    }

    nonisolated static func featuredVisualChoices(limit: Int = 8) -> [HorizonResolvedPlaceBiome] {
        MeRoutinePlacementResolver.browsePlaces(atlas: .worldAtlasV1, query: "", parentId: nil, limit: limit)
    }

    nonisolated static func skyGradientColors(
        for biome: HorizonWorldBiome,
        isDark: Bool
    ) -> (top: Color, mid: Color, horizon: Color) {
        if isDark {
            switch biome {
            case .alpineMountain:
                return (Color(hex: 0x1D2842), Color(hex: 0x2F3F5E), Color(hex: 0x5B586E))
            case .coastalHarbor:
                return (Color(hex: 0x172A46), Color(hex: 0x264863), Color(hex: 0x546372))
            case .desertOasis:
                return (Color(hex: 0x2B1E38), Color(hex: 0x5B3548), Color(hex: 0x9E6154))
            case .ruralCountryside:
                return (Color(hex: 0x1F2C3D), Color(hex: 0x3A464C), Color(hex: 0x6E6455))
            case .suburbanNeighborhood:
                return (Color(hex: 0x212B44), Color(hex: 0x3F4058), Color(hex: 0x7A6064))
            case .historicOldTown:
                return (Color(hex: 0x241F39), Color(hex: 0x4A364E), Color(hex: 0x8F5E5E))
            case .denseMetropolis:
                return (Color(hex: 0x151A30), Color(hex: 0x2C3252), Color(hex: 0x5A4C6A))
            case .tropicalRainforestVillage:
                return (Color(hex: 0x142A2C), Color(hex: 0x244744), Color(hex: 0x4E6B5D))
            }
        }
        switch biome {
        case .alpineMountain:
            return (Color(hex: 0x6E97BF), Color(hex: 0xA9C4D6), Color(hex: 0xF3E2CE))
        case .coastalHarbor:
            return (Color(hex: 0x5B8FB9), Color(hex: 0x98C1D6), Color(hex: 0xF6DEC5))
        case .desertOasis:
            return (Color(hex: 0xD28F6E), Color(hex: 0xEAC09B), Color(hex: 0xFBE4C3))
        case .ruralCountryside:
            return (Color(hex: 0x7FA8C4), Color(hex: 0xC2D4C0), Color(hex: 0xF6E5C5))
        case .suburbanNeighborhood:
            return (Color(hex: 0x7C9FC4), Color(hex: 0xC6B8B8), Color(hex: 0xF7DFC8))
        case .historicOldTown:
            return (Color(hex: 0x7F92B6), Color(hex: 0xCE9F92), Color(hex: 0xF8D5B4))
        case .denseMetropolis:
            return (Color(hex: 0x5D769E), Color(hex: 0x9BAAC0), Color(hex: 0xECCDB6))
        case .tropicalRainforestVillage:
            return (Color(hex: 0x568D91), Color(hex: 0x94B9A8), Color(hex: 0xE8DEC2))
        }
    }
}

/// Interactive Place / Horizon button whose ENTIRE background is the illustrated Horizon / Biome artwork.
struct HorizonPlaceArtworkTileView: View {
    let place: HorizonResolvedPlaceBiome
    let selected: Bool
    var showsDrillChevron: Bool = false
    var height: CGFloat = 112
    var localMinuteOfDay: Int = 1_005
    let colors: MeThemeResolvedColors
    let action: () -> Void

    @Environment(\.displayScale) private var displayScale

    var body: some View {
        let descriptor = HorizonTileArtworkCatalog.describe(place: place)
        let skyColors = HorizonTileArtworkCatalog.skyGradientColors(
            for: place.baseBiome, isDark: colors.isDark
        )
        let skyWash = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: localMinuteOfDay,
            darkTheme: colors.isDark,
            aloneTimeActive: false,
            activeRitualWindow: false,
            expandFraction: 0.72
        )

        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            ZStack(alignment: .bottomLeading) {
                Canvas { context, size in
                    let rect = CGRect(origin: .zero, size: size)
                    context.fill(
                        Path(rect),
                        with: .linearGradient(
                            Gradient(colors: [skyColors.top, skyColors.mid, skyColors.horizon]),
                            startPoint: .zero,
                            endPoint: CGPoint(x: 0, y: size.height)
                        )
                    )
                    if let scene = HorizonFlattenedWorldPainter.resolvePlaceScene(place.id) {
                        let vp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                            canvasWidthPt: size.width,
                            canvasHeightPt: size.height,
                            expandFraction: 0.65,
                            viewBoxW: CGFloat(scene.viewBoxW),
                            viewBoxH: CGFloat(scene.viewBoxH),
                            sceneGroundY: CGFloat(scene.groundY)
                        )
                        HorizonFlattenedWorldPainter.drawResponsivePlaceScene(
                            scene,
                            viewport: vp,
                            localMinuteOfDay: localMinuteOfDay,
                            expandFraction: 0.65,
                            skyWash: skyWash,
                            aloneTimeActive: false,
                            includeSolarGlaze: false,
                            skipSkyHazeBackdrop: true,
                            in: &context,
                            size: size
                        )
                    } else {
                        let groundY = size.height * 0.72
                        HorizonBiomeArtwork.drawBackdrop(
                            place.baseBiome,
                            groundY: groundY,
                            isNight: colors.isDark,
                            in: &context,
                            size: size
                        )
                        HorizonBiomeArtwork.drawGroundPlane(
                            place.baseBiome,
                            groundY: groundY,
                            curbY: size.height,
                            isNight: colors.isDark,
                            in: &context,
                            size: size
                        )
                        let vp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                            canvasWidthPt: size.width,
                            canvasHeightPt: size.height,
                            expandFraction: 0.65
                        )
                        HorizonFlattenedWorldPainter.drawGeoBiomeFallbackScene(
                            place,
                            viewport: vp,
                            localMinuteOfDay: localMinuteOfDay,
                            skyWash: skyWash,
                            aloneTimeActive: false,
                            includeSolarGlaze: false,
                            renderScale: displayScale,
                            in: &context,
                            size: size
                        )
                    }
                }
                .accessibilityHidden(true)

                // High-contrast scrim keeping white title crisp over bright daylight or dark dusk artwork.
                LinearGradient(
                    stops: [
                        .init(color: .clear, location: 0.0),
                        .init(color: Color.black.opacity(0.22), location: 0.42),
                        .init(color: Color.black.opacity(0.76), location: 1.0)
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: descriptor.title)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(Color.white)
                        .lineLimit(1)
                    if !descriptor.breadcrumb.isEmpty {
                        Text(verbatim: descriptor.breadcrumb)
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(Color.white.opacity(0.86))
                            .lineLimit(1)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.bottom, 10)
                .padding(.trailing, 30)

                VStack {
                    HStack {
                        Spacer()
                        if selected {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.body.weight(.bold))
                                .foregroundStyle(Color.white, colors.accentSwatch)
                                .shadow(color: .black.opacity(0.35), radius: 3, y: 1)
                        } else if showsDrillChevron {
                            Image(systemName: "chevron.right.circle.fill")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(Color.white.opacity(0.92), Color.black.opacity(0.34))
                        }
                    }
                    Spacer()
                }
                .padding(8)
            }
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .strokeBorder(
                        selected ? colors.accentSwatch : Color.white.opacity(0.24),
                        lineWidth: selected ? 3 : 1
                    )
            )
            .shadow(
                color: selected ? colors.accentSwatch.opacity(0.28) : Color.black.opacity(0.10),
                radius: selected ? 8 : 4,
                y: 2
            )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(Text(verbatim: "\(descriptor.title), \(descriptor.breadcrumb)"))
        .accessibilityAddTraits(selected ? .isSelected : [])
        .accessibilityIdentifier("horizon-place-tile-\(place.id)")
    }
}

/// Interactive Home Style building button whose ENTIRE background is the illustrated sky + ground + building artwork.
struct HorizonHomeStyleArtworkTileView: View {
    let building: HorizonPackBuilding
    let selected: Bool
    let colors: MeThemeResolvedColors
    var tileWidth: CGFloat = 136
    var tileHeight: CGFloat = 114
    let action: () -> Void

    @Environment(\.displayScale) private var displayScale

    var body: some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            ZStack(alignment: .bottomLeading) {
                Canvas { context, size in
                    let footY = size.height * 0.78
                    let skyTop =
                        colors.isDark
                        ? Color(hex: 0x1F1A33)
                        : Color(hex: 0x8BAAC7)
                    let skyMid =
                        colors.isDark
                        ? Color(hex: 0x3D2E48)
                        : Color(hex: 0xD9C2AE)
                    let skyHorizon =
                        colors.isDark
                        ? Color(hex: 0x624554)
                        : Color(hex: 0xF7DFC3)
                    let groundCol =
                        colors.isDark
                        ? Color(hex: 0x26202E)
                        : Color(hex: 0xB8A692)

                    context.fill(
                        Path(CGRect(origin: .zero, size: size)),
                        with: .linearGradient(
                            Gradient(colors: [skyTop, skyMid, skyHorizon]),
                            startPoint: .zero,
                            endPoint: CGPoint(x: 0, y: footY)
                        )
                    )
                    // Soft distant horizon hill
                    var hill = Path()
                    hill.move(to: CGPoint(x: 0, y: footY))
                    hill.addQuadCurve(
                        to: CGPoint(x: size.width, y: footY - 2),
                        control: CGPoint(x: size.width * 0.5, y: footY - 22)
                    )
                    hill.addLine(to: CGPoint(x: size.width, y: size.height))
                    hill.addLine(to: CGPoint(x: 0, y: size.height))
                    hill.closeSubpath()
                    context.fill(
                        hill,
                        with: .color(colors.isDark ? Color(hex: 0x32283B) : Color(hex: 0xC8B8A4))
                    )
                    context.fill(
                        Path(CGRect(x: 0, y: footY, width: size.width, height: size.height - footY)),
                        with: .color(groundCol)
                    )
                    context.fill(
                        Path(
                            ellipseIn: CGRect(
                                x: size.width * 0.16,
                                y: footY - 3,
                                width: size.width * 0.68,
                                height: 7
                            )
                        ),
                        with: .color(Color.black.opacity(0.22))
                    )
                    HorizonBuildingPackPainter.draw(
                        building,
                        centerX: size.width * 0.5,
                        baselineY: footY + 2,
                        targetWidth: min(92, size.width * 0.78),
                        nightGlow: (selected || colors.isDark) ? 0.64 : 0.22,
                        renderScale: displayScale,
                        in: &context
                    )
                }
                .accessibilityHidden(true)

                LinearGradient(
                    stops: [
                        .init(color: .clear, location: 0.45),
                        .init(color: Color.black.opacity(0.76), location: 1.0)
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .accessibilityHidden(true)

                Text(verbatim: building.name)
                    .font(.caption.weight(.bold))
                    .foregroundStyle(Color.white)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .padding(.horizontal, 10)
                    .padding(.bottom, 9)
                    .padding(.trailing, 20)

                VStack {
                    HStack {
                        Spacer()
                        if selected {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.body.weight(.bold))
                                .foregroundStyle(Color.white, colors.accentSwatch)
                                .shadow(color: .black.opacity(0.35), radius: 3, y: 1)
                        }
                    }
                    Spacer()
                }
                .padding(8)
            }
            .frame(width: tileWidth, height: tileHeight)
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .strokeBorder(
                        selected ? colors.accentSwatch : Color.white.opacity(0.24),
                        lineWidth: selected ? 3 : 1
                    )
            )
            .shadow(
                color: selected ? colors.accentSwatch.opacity(0.28) : Color.black.opacity(0.10),
                radius: selected ? 8 : 4,
                y: 2
            )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(Text(verbatim: building.name))
        .accessibilityAddTraits(selected ? .isSelected : [])
        .accessibilityIdentifier("me-home-style-tile-\(building.id)")
    }
}

private extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255.0,
            green: Double((hex >> 8) & 0xFF) / 255.0,
            blue: Double(hex & 0xFF) / 255.0,
            opacity: alpha
        )
    }
}
