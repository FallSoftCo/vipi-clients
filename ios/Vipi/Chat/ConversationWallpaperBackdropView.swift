import SwiftUI
import VipiCore

/// Unified conversation and inbox wallpaper host reacting live to `vipiConversationWallpaper` and
/// `vipiThemeId`.
///
/// Strictly delegates to `ConversationWaterScene` (swimming King mackerel) ONLY when the effective
/// wallpaper is `.mambo`. Every other theme or wallpaper swaps out the swimming fish completely for
/// its bespoke cached `Canvas` wallpaper at `0%` idle CPU.
struct ConversationWallpaperBackdropView: View {
    let mode: ImmersionMode
    let motionEnabled: Bool
    var listSurface = false
    var calmWatermark = false
    var plainBackground = false
    var wallpaperOverride: ConversationWallpaper? = nil
    var themeIdOverride: VipiThemeId? = nil

    @Environment(\.vipiConversationWallpaper) private var envWallpaper
    @Environment(\.vipiThemeId) private var envThemeId
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale

    var body: some View {
        let activeWallpaper = wallpaperOverride ?? envWallpaper
        let activeThemeId = themeIdOverride ?? envThemeId
        let effectiveWallpaper: ConversationWallpaper = plainBackground ? .plain : activeWallpaper

        if MamboWallpaperPolicy.usesMamboFishBackdrop(wallpaper: effectiveWallpaper) {
            ConversationWaterScene(
                mode: mode,
                motionEnabled: motionEnabled,
                listSurface: listSurface,
                calmWatermark: calmWatermark
            )
        } else {
            let dark = colorScheme == .dark
            GeometryReader { proxy in
                let safeScale =
                    (displayScale.isFinite && displayScale > 0) ? min(max(displayScale, 1), 3) : 2
                if let cached = IllustratedWallpaperStaticCache.shared.image(
                    sizePt: proxy.size,
                    scale: safeScale,
                    wallpaper: effectiveWallpaper,
                    themeId: activeThemeId,
                    dark: dark,
                    listSurface: listSurface,
                    calmWatermark: calmWatermark
                ) {
                    Image(decorative: cached, scale: safeScale)
                        .resizable()
                        .frame(width: proxy.size.width, height: proxy.size.height)
                } else {
                    VipiPalette.color(.canvas, theme: activeThemeId)
                }
            }
            .clipped()
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }
}
