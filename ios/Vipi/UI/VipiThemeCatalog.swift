import SwiftUI

/// Full-spectrum conversation and chrome themes.
/// Default `.mambo` preserves the Guava & ink palette and signature swimming King mackerel backdrop.
/// Legacy wire IDs (`guava_cream`, `warm_espresso`, `cedar_dusk`, `mist_paper`) remain canonical so
/// persisted preferences migrate seamlessly without losing user selection.
enum VipiThemeId: String, CaseIterable, Codable, Equatable, Hashable, Identifiable, Sendable {
    case mambo = "guava_cream"
    case studioLinen = "studio_linen"
    case terracotta = "warm_espresso"
    case botanicalMatcha = "botanical_matcha"
    case starlight = "cedar_dusk"
    case coastal = "mist_paper"

    var id: String { rawValue }
    var wireId: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .mambo: String(localized: "Mambo")
        case .studioLinen: String(localized: "Studio")
        case .terracotta: String(localized: "Terracotta")
        case .botanicalMatcha: String(localized: "Botanical")
        case .starlight: String(localized: "Starlight")
        case .coastal: String(localized: "Coastal")
        }
    }

    var defaultWallpaper: ConversationWallpaper {
        switch self {
        case .mambo: .mambo
        case .studioLinen: .studioLinen
        case .terracotta: .terracotta
        case .botanicalMatcha: .botanicalMatcha
        case .starlight: .starlight
        case .coastal: .coastal
        }
    }

    static func fromWire(_ raw: String?) -> VipiThemeId {
        switch raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "guava_cream", "mambo": .mambo
        case "studio_linen", "studio", "linen": .studioLinen
        case "warm_espresso", "terracotta", "sunset": .terracotta
        case "botanical_matcha", "botanical", "matcha": .botanicalMatcha
        case "cedar_dusk", "starlight", "indigo": .starlight
        case "mist_paper", "coastal", "tide": .coastal
        default: .mambo
        }
    }
}

/// Illustrated conversation wallpapers selectable alongside or independently of `VipiThemeId`.
/// Swimming Mambo fish are strictly exclusive to `.mambo`.
enum ConversationWallpaper: String, CaseIterable, Codable, Equatable, Hashable, Identifiable, Sendable {
    case mambo = "mambo"
    case studioLinen = "studio_linen"
    case terracotta = "terracotta"
    case botanicalMatcha = "botanical_matcha"
    case starlight = "starlight"
    case coastal = "coastal"
    case plain = "plain"

    var id: String { rawValue }
    var wireId: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .mambo: String(localized: "Mambo")
        case .studioLinen: String(localized: "Studio")
        case .terracotta: String(localized: "Terracotta")
        case .botanicalMatcha: String(localized: "Botanical")
        case .starlight: String(localized: "Starlight")
        case .coastal: String(localized: "Coastal")
        case .plain: String(localized: "Plain")
        }
    }

    /// True only for `.mambo`; every other theme or wallpaper removes the swimming fish completely.
    var usesSwimmingFish: Bool {
        self == .mambo
    }

    static func fromWire(_ raw: String?) -> ConversationWallpaper? {
        switch raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "mambo": .mambo
        case "studio_linen", "studio", "linen": .studioLinen
        case "terracotta", "sunset": .terracotta
        case "botanical_matcha", "botanical", "matcha": .botanicalMatcha
        case "starlight", "indigo": .starlight
        case "coastal", "tide": .coastal
        case "plain", "clean": .plain
        default: nil
        }
    }
}

/// Pure policy helpers gating the signature swimming Mambo fish backdrop.
enum MamboWallpaperPolicy: Sendable {
    static func resolveEffectiveWallpaper(
        themeId: VipiThemeId,
        wallpaperOverride: ConversationWallpaper?
    ) -> ConversationWallpaper {
        wallpaperOverride ?? themeId.defaultWallpaper
    }

    static func usesMamboFishBackdrop(wallpaper: ConversationWallpaper) -> Bool {
        wallpaper == .mambo
    }

    static func usesMamboFishBackdrop(
        themeId: VipiThemeId,
        wallpaperOverride: ConversationWallpaper?
    ) -> Bool {
        usesMamboFishBackdrop(
            wallpaper: resolveEffectiveWallpaper(
                themeId: themeId,
                wallpaperOverride: wallpaperOverride
            )
        )
    }
}

private struct VipiThemeIdKey: EnvironmentKey {
    static let defaultValue: VipiThemeId = .mambo
}

private struct VipiConversationWallpaperKey: EnvironmentKey {
    static let defaultValue: ConversationWallpaper = .mambo
}

extension EnvironmentValues {
    var vipiThemeId: VipiThemeId {
        get { self[VipiThemeIdKey.self] }
        set { self[VipiThemeIdKey.self] = newValue }
    }

    var vipiConversationWallpaper: ConversationWallpaper {
        get { self[VipiConversationWallpaperKey.self] }
        set { self[VipiConversationWallpaperKey.self] = newValue }
    }
}
