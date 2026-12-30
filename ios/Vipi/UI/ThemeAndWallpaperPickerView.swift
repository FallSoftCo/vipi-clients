import SwiftUI

/// Full-screen open-canvas theme and wallpaper studio (zero `.sheet` drawer).
/// Lets users pick a full-spectrum theme from a 3-column grid of live mini-chat previews and
/// optionally override their chat wallpaper independently.
struct ThemeAndWallpaperFullScreenView: View {
    let activeThemeId: VipiThemeId
    let activeWallpaper: ConversationWallpaper
    var appearanceSelection: Int? = nil
    var onSelectAppearance: ((Int) -> Void)? = nil
    let onSelectTheme: (VipiThemeId) -> Void
    let onSelectWallpaper: (ConversationWallpaper) -> Void
    let onBack: () -> Void

    @Environment(\.colorScheme) private var colorScheme

    private var dark: Bool { colorScheme == .dark }
    private var canvas: Color { VipiThemePalettes.resolvedStop(.canvas, theme: activeThemeId, dark: dark).color }
    private var surface: Color { VipiThemePalettes.resolvedStop(.surface, theme: activeThemeId, dark: dark).color }
    private var ink: Color { VipiThemePalettes.resolvedStop(.ink, theme: activeThemeId, dark: dark).color }
    private var secondary: Color { VipiThemePalettes.resolvedStop(.secondary, theme: activeThemeId, dark: dark).color }
    private var separator: Color { VipiThemePalettes.resolvedStop(.separator, theme: activeThemeId, dark: dark).color }

    var body: some View {
        VStack(spacing: 0) {
            headerBar
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Chat colors and wallpaper update together")
                        .font(.subheadline)
                        .foregroundStyle(secondary)
                        .fixedSize(horizontal: false, vertical: true)

                    if let appearanceSelection, let onSelectAppearance {
                        appearanceSegmentedRow(selection: appearanceSelection, onSelect: onSelectAppearance)
                    }

                    ThemeMiniPreviewGridView(
                        activeThemeId: activeThemeId,
                        dark: dark,
                        onSelectTheme: onSelectTheme
                    )

                    VStack(alignment: .leading, spacing: 4) {
                        Text("Wallpaper")
                            .font(.system(size: 22, weight: .bold, design: .serif))
                            .foregroundStyle(ink)
                            .accessibilityAddTraits(.isHeader)
                        Text("Customize your chat background separately")
                            .font(.subheadline)
                            .foregroundStyle(secondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(.top, 4)

                    WallpaperMiniPreviewGridView(
                        activeWallpaper: activeWallpaper,
                        activeThemeId: activeThemeId,
                        dark: dark,
                        onSelectWallpaper: onSelectWallpaper
                    )
                }
                .padding(.horizontal, 20)
                .padding(.top, 6)
                .padding(.bottom, 28)
            }
        }
        .background(canvas.ignoresSafeArea())
        .accessibilityIdentifier("theme-wallpaper-fullscreen")
    }

    private var headerBar: some View {
        HStack(spacing: 12) {
            Button {
                VipiHaptics.selectionChanged()
                onBack()
            } label: {
                Image(systemName: "arrow.left")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(ink)
                    .frame(width: 44, height: 44)
                    .background(surface, in: Circle())
                    .overlay(Circle().strokeBorder(separator, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Back"))
            .accessibilityIdentifier("theme-studio-back")

            Text("Your theme")
                .font(.system(size: 26, weight: .bold, design: .serif))
                .foregroundStyle(ink)
                .accessibilityAddTraits(.isHeader)

            Spacer()
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
    }

    private func appearanceSegmentedRow(selection: Int, onSelect: @escaping (Int) -> Void) -> some View {
        let subdued = VipiThemePalettes.resolvedStop(.subdued, theme: activeThemeId, dark: dark).color
        let options: [(Int, LocalizedStringKey)] = [(0, "System"), (1, "Light"), (2, "Dark")]
        return HStack(spacing: 4) {
            ForEach(options, id: \.0) { value, label in
                let active = selection == value
                Button {
                    VipiHaptics.selectionChanged()
                    onSelect(value)
                } label: {
                    Text(label)
                        .font(.footnote.weight(active ? .semibold : .medium))
                        .foregroundStyle(active ? ink : secondary)
                        .frame(maxWidth: .infinity, minHeight: 38)
                        .background(active ? surface : .clear, in: Capsule())
                        .overlay(Capsule().strokeBorder(active ? separator : .clear, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .padding(4)
        .background(subdued, in: Capsule())
        .overlay(Capsule().strokeBorder(separator, lineWidth: 1))
        .accessibilityIdentifier("theme-appearance-segmented")
    }
}

/// 3-column grid of rounded mini chat-preview tiles rendering each theme's real illustrated
/// wallpaper, incoming bubble, and outgoing bubble with mini voice waveform bars.
struct ThemeMiniPreviewGridView: View {
    let activeThemeId: VipiThemeId
    let dark: Bool
    let onSelectTheme: (VipiThemeId) -> Void

    private let columns = [
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10)
    ]

    var body: some View {
        let hostInk = VipiThemePalettes.resolvedStop(.ink, theme: activeThemeId, dark: dark).color
        let hostSecondary = VipiThemePalettes.resolvedStop(.secondary, theme: activeThemeId, dark: dark).color
        let hostSeparator = VipiThemePalettes.resolvedStop(.separator, theme: activeThemeId, dark: dark).color

        LazyVGrid(columns: columns, spacing: 12) {
            ForEach(VipiThemeId.allCases) { themeId in
                MiniChatPreviewTileView(
                    label: themeId.localizedTitle,
                    wallpaper: themeId.defaultWallpaper,
                    previewThemeId: themeId,
                    dark: dark,
                    hostInk: hostInk,
                    hostSecondary: hostSecondary,
                    hostSeparator: hostSeparator,
                    isSelected: themeId == activeThemeId,
                    accessibilityIdentifier: "theme-tile-\(themeId.wireId)"
                ) {
                    VipiHaptics.selectionChanged()
                    onSelectTheme(themeId)
                }
            }
        }
        .accessibilityIdentifier("theme-mini-preview-grid")
    }
}

/// 3-column grid showing all 7 illustrated wallpapers behind the active theme's real bubbles.
struct WallpaperMiniPreviewGridView: View {
    let activeWallpaper: ConversationWallpaper
    let activeThemeId: VipiThemeId
    let dark: Bool
    let onSelectWallpaper: (ConversationWallpaper) -> Void

    private let columns = [
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10)
    ]

    var body: some View {
        let hostInk = VipiThemePalettes.resolvedStop(.ink, theme: activeThemeId, dark: dark).color
        let hostSecondary = VipiThemePalettes.resolvedStop(.secondary, theme: activeThemeId, dark: dark).color
        let hostSeparator = VipiThemePalettes.resolvedStop(.separator, theme: activeThemeId, dark: dark).color

        LazyVGrid(columns: columns, spacing: 12) {
            ForEach(ConversationWallpaper.allCases) { wallpaper in
                MiniChatPreviewTileView(
                    label: wallpaper.localizedTitle,
                    wallpaper: wallpaper,
                    previewThemeId: activeThemeId,
                    dark: dark,
                    hostInk: hostInk,
                    hostSecondary: hostSecondary,
                    hostSeparator: hostSeparator,
                    isSelected: wallpaper == activeWallpaper,
                    accessibilityIdentifier: "wallpaper-tile-\(wallpaper.wireId)"
                ) {
                    VipiHaptics.selectionChanged()
                    onSelectWallpaper(wallpaper)
                }
            }
        }
        .accessibilityIdentifier("wallpaper-mini-preview-grid")
    }
}

private struct MiniChatPreviewTileView: View {
    let label: String
    let wallpaper: ConversationWallpaper
    let previewThemeId: VipiThemeId
    let dark: Bool
    let hostInk: Color
    let hostSecondary: Color
    let hostSeparator: Color
    let isSelected: Bool
    let accessibilityIdentifier: String
    let onSelect: () -> Void

    private static let waveformHeights: [CGFloat] = [4, 8, 6, 10, 5, 7, 4]

    var body: some View {
        let surface = VipiThemePalettes.resolvedStop(.surface, theme: previewThemeId, dark: dark).color
        let incoming = VipiThemePalettes.resolvedStop(.incoming, theme: previewThemeId, dark: dark).color
        let outgoing = VipiThemePalettes.resolvedStop(.outgoing, theme: previewThemeId, dark: dark).color
        let incomingEdge = VipiThemePalettes.resolvedStop(.incomingEdge, theme: previewThemeId, dark: dark).color
        let outgoingEdge = VipiThemePalettes.resolvedStop(.outgoingEdge, theme: previewThemeId, dark: dark).color
        let ink = VipiThemePalettes.resolvedStop(.ink, theme: previewThemeId, dark: dark).color
        let secondary = VipiThemePalettes.resolvedStop(.secondary, theme: previewThemeId, dark: dark).color
        let action = VipiThemePalettes.resolvedStop(.action, theme: previewThemeId, dark: dark).color
        let onAction = VipiThemePalettes.resolvedStop(.onAction, theme: previewThemeId, dark: dark).color
        let separator = VipiThemePalettes.resolvedStop(.separator, theme: previewThemeId, dark: dark).color
        let played = VipiThemePalettes.resolvedStop(.outgoingWaveformPlayed, theme: previewThemeId, dark: dark).color
        let unplayed = VipiThemePalettes.resolvedStop(
            .outgoingWaveformUnplayed, theme: previewThemeId, dark: dark
        ).color
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)

        VStack(spacing: 6) {
            Button(action: onSelect) {
                ZStack {
                    ConversationWallpaperCanvasPreview(
                        wallpaper: wallpaper,
                        themeId: previewThemeId,
                        dark: dark
                    )

                    VStack(spacing: 0) {
                        HStack {
                            Capsule()
                                .fill(ink.opacity(0.35))
                                .frame(width: 30, height: 4)
                            Spacer()
                        }
                        .padding(.horizontal, 7)
                        .frame(height: 18)
                        .background(surface.opacity(0.78))

                        Spacer(minLength: 4)

                        VStack(spacing: 6) {
                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Capsule().fill(ink.opacity(0.70)).frame(width: 46, height: 3.5)
                                    Capsule().fill(secondary.opacity(0.60)).frame(width: 30, height: 3)
                                }
                                .padding(.horizontal, 6)
                                .padding(.vertical, 6)
                                .background(
                                    incoming,
                                    in: UnevenRoundedRectangle(
                                        topLeadingRadius: 9, bottomLeadingRadius: 3,
                                        bottomTrailingRadius: 9, topTrailingRadius: 9
                                    )
                                )
                                .overlay(
                                    UnevenRoundedRectangle(
                                        topLeadingRadius: 9, bottomLeadingRadius: 3,
                                        bottomTrailingRadius: 9, topTrailingRadius: 9
                                    )
                                    .strokeBorder(incomingEdge.opacity(0.8), lineWidth: 0.6))
                                Spacer(minLength: 10)
                            }

                            HStack {
                                Spacer(minLength: 10)
                                HStack(spacing: 2) {
                                    Circle().fill(played).frame(width: 6, height: 6)
                                    ForEach(Array(Self.waveformHeights.enumerated()), id: \.offset) { idx, h in
                                        Capsule()
                                            .fill(idx < 4 ? played : unplayed)
                                            .frame(width: 2, height: h)
                                    }
                                }
                                .padding(.horizontal, 6)
                                .padding(.vertical, 6)
                                .background(
                                    outgoing,
                                    in: UnevenRoundedRectangle(
                                        topLeadingRadius: 9, bottomLeadingRadius: 9,
                                        bottomTrailingRadius: 3, topTrailingRadius: 9
                                    )
                                )
                                .overlay(
                                    UnevenRoundedRectangle(
                                        topLeadingRadius: 9, bottomLeadingRadius: 9,
                                        bottomTrailingRadius: 3, topTrailingRadius: 9
                                    )
                                    .strokeBorder(outgoingEdge.opacity(0.8), lineWidth: 0.6))
                            }
                        }
                        .padding(.horizontal, 7)

                        Spacer(minLength: 4)

                        HStack(spacing: 4) {
                            Capsule()
                                .fill(surface.opacity(0.88))
                                .overlay(Capsule().strokeBorder(separator, lineWidth: 0.5))
                                .frame(height: 8)
                            Circle()
                                .fill(action)
                                .frame(width: 9, height: 9)
                        }
                        .padding(.horizontal, 7)
                        .padding(.bottom, 6)
                    }

                    if isSelected {
                        VStack {
                            HStack {
                                Spacer()
                                Image(systemName: "checkmark")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundStyle(onAction)
                                    .frame(width: 20, height: 20)
                                    .background(action, in: Circle())
                                    .overlay(Circle().strokeBorder(surface, lineWidth: 1.5))
                                    .padding(6)
                            }
                            Spacer()
                        }
                    }
                }
                .aspectRatio(0.72, contentMode: .fit)
                .clipShape(shape)
                .overlay(shape.strokeBorder(isSelected ? action : hostSeparator, lineWidth: isSelected ? 2.5 : 1))
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityLabel(Text(verbatim: label))
            .accessibilityAddTraits(isSelected ? .isSelected : [])
            .accessibilityIdentifier(accessibilityIdentifier)

            Text(verbatim: label)
                .font(.caption.weight(isSelected ? .bold : .medium))
                .foregroundStyle(isSelected ? hostInk : hostSecondary)
                .lineLimit(1)
                .truncationMode(.tail)
        }
    }
}
