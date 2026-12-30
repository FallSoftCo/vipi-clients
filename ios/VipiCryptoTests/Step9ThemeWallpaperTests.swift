import SwiftUI
import UIKit
import VipiCore
import XCTest
@testable import Vipi

/// Step 9B verification suite covering:
/// - Distinct full-spectrum Light & Dark palettes across all 6 themes (Mambo stays exact baseline)
/// - WCAG AA contrast (`>= 4.5:1` text/badges/avatars, `>= 3.0:1` waveforms) across Light, Dark,
///   and Increased Contrast traits
/// - Strict exclusivity of the swimming Mambo fish backdrop to `ConversationWallpaper.mambo`
/// - Paired wallpaper auto-update, independent override persistence (defaults + JSON fallback),
///   and full wipe on `MeSpaceStore.wipeAllLocalData`
/// - Theme round-trip aliases, inline command parsing (with narrative guard), and static wallpaper
///   raster cache rendering for every non-Mambo wallpaper
final class Step9ThemeWallpaperTests: XCTestCase {
    func testAllSixThemesProduceDistinctFullSpectrumPalettesInLightAndDarkModes() {
        let themes = VipiThemeId.allCases
        XCTAssertEqual(themes.count, 6)
        XCTAssertEqual(ConversationWallpaper.allCases.count, 7)

        let baselineMamboLight: [VipiColorRole: UInt32] = [
            .canvas: 0xFFF8EF,
            .surface: 0xFFFDF8,
            .incoming: 0xEBDDD2,
            .outgoing: 0xF4BAAA,
            .ink: 0x352233,
            .action: 0x873852
        ]
        let baselineMamboDark: [VipiColorRole: UInt32] = [
            .canvas: 0x221B22,
            .surface: 0x30252C,
            .incoming: 0x382B36,
            .outgoing: 0x754756,
            .ink: 0xF9ECE4,
            .action: 0xF3ABAB
        ]
        for (role, hex) in baselineMamboLight {
            XCTAssertEqual(VipiThemePalettes.resolvedStop(role, theme: .mambo, dark: false).hex, hex)
        }
        for (role, hex) in baselineMamboDark {
            XCTAssertEqual(VipiThemePalettes.resolvedStop(role, theme: .mambo, dark: true).hex, hex)
        }

        for dark in [false, true] {
            let mode = dark ? "dark" : "light"
            for i in themes.indices {
                for j in (i + 1)..<themes.count {
                    let a = themes[i]
                    let b = themes[j]
                    let pair = "\(a.rawValue) vs \(b.rawValue) (\(mode))"
                    for role: VipiColorRole in [
                        .canvas, .incoming, .outgoing, .action, .waveformPlayed, .outgoingWaveformPlayed
                    ] {
                        let hexA = VipiThemePalettes.resolvedStop(role, theme: a, dark: dark).hex
                        let hexB = VipiThemePalettes.resolvedStop(role, theme: b, dark: dark).hex
                        XCTAssertNotEqual(hexA, hexB, "\(role) must differ for \(pair)")
                    }
                }
            }
        }
    }

    func testAllThemesMeetWcagAaContrastOnBubblesChromeAndWaveformsAcrossAllTraits() {
        for theme in VipiThemeId.allCases {
            for dark in [false, true] {
                for increased in [false, true] {
                    let traits = UITraitCollection(traitsFrom: [
                        UITraitCollection(userInterfaceStyle: dark ? .dark : .light),
                        UITraitCollection(accessibilityContrast: increased ? .high : .normal)
                    ])
                    let label = "\(theme.rawValue) dark=\(dark) high=\(increased)"
                    func resolved(_ role: VipiColorRole) -> UIColor {
                        VipiPalette.uiColor(role, theme: theme).resolvedColor(with: traits)
                    }

                    assertContrast(label, "ink/canvas", resolved(.ink), resolved(.canvas), min: 4.5)
                    assertContrast(label, "ink/surface", resolved(.ink), resolved(.surface), min: 4.5)
                    assertContrast(label, "secondary/surface", resolved(.secondary), resolved(.surface), min: 4.5)
                    assertContrast(label, "ink/incoming", resolved(.ink), resolved(.incoming), min: 4.5)
                    assertContrast(label, "secondary/incoming", resolved(.secondary), resolved(.incoming), min: 4.5)
                    assertContrast(
                        label, "outgoingInk/outgoing", resolved(.outgoingInk), resolved(.outgoing), min: 4.5)
                    assertContrast(
                        label, "outgoingSecondary/outgoing",
                        resolved(.outgoingSecondary), resolved(.outgoing), min: 4.5)
                    assertContrast(label, "onAction/action", resolved(.onAction), resolved(.action), min: 4.5)
                    assertContrast(
                        label, "practiceInk/practiceFill",
                        resolved(.practiceInk), resolved(.practiceFill), min: 4.5)
                    assertContrast(
                        label, "spokenInk/spokenFill", resolved(.spokenInk), resolved(.spokenFill), min: 4.5)
                    for slot in 0..<4 {
                        let avatarBG = UIColor(VipiPalette.avatar(slot, theme: theme)).resolvedColor(with: traits)
                        assertContrast(label, "ink/avatar[\(slot)]", resolved(.ink), avatarBG, min: 4.5)
                    }
                    assertContrast(
                        label, "waveformPlayed/incoming",
                        resolved(.waveformPlayed), resolved(.incoming), min: 3.0)
                    assertContrast(
                        label, "outgoingWaveformPlayed/outgoing",
                        resolved(.outgoingWaveformPlayed), resolved(.outgoing), min: 3.0)

                    let canvasLum = luminance(resolved(.canvas))
                    if dark {
                        XCTAssertLessThan(canvasLum, 0.10, "\(label) dark canvas must stay dark")
                    } else {
                        XCTAssertGreaterThan(canvasLum, 0.70, "\(label) light canvas must stay light")
                    }
                }
            }
        }
    }

    func testMamboSwimmingFishBackdropIsStrictlyExclusiveToMamboWallpaper() {
        XCTAssertTrue(ConversationWallpaper.mambo.usesSwimmingFish)
        XCTAssertTrue(MamboWallpaperPolicy.usesMamboFishBackdrop(wallpaper: .mambo))
        XCTAssertTrue(MamboWallpaperPolicy.usesMamboFishBackdrop(themeId: .mambo, wallpaperOverride: nil))
        XCTAssertTrue(MamboWallpaperPolicy.usesMamboFishBackdrop(themeId: .terracotta, wallpaperOverride: .mambo))

        let nonMamboWallpapers = ConversationWallpaper.allCases.filter { $0 != .mambo }
        XCTAssertEqual(nonMamboWallpapers.count, 6)
        for wallpaper in nonMamboWallpapers {
            XCTAssertFalse(wallpaper.usesSwimmingFish, "Fish must be disabled for \(wallpaper)")
            XCTAssertFalse(MamboWallpaperPolicy.usesMamboFishBackdrop(wallpaper: wallpaper))
            XCTAssertFalse(
                MamboWallpaperPolicy.usesMamboFishBackdrop(themeId: .mambo, wallpaperOverride: wallpaper))
        }

        for theme in VipiThemeId.allCases where theme != .mambo {
            XCTAssertFalse(
                MamboWallpaperPolicy.usesMamboFishBackdrop(themeId: theme, wallpaperOverride: nil),
                "Theme \(theme) default wallpaper must not use swimming fish")
        }
    }

    @MainActor
    func testThemeSelectionUpdatesPairedWallpaperOverridePersistsAndResetsOnWipe() throws {
        let uniqueId = UUID().uuidString
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-step9-themes-\(uniqueId)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.tests.step9themes.\(uniqueId)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        let emptySuite = "co.fallsoft.vipi.tests.step9themes.empty.\(uniqueId)"
        let emptyDefaults = try XCTUnwrap(UserDefaults(suiteName: emptySuite))
        defer {
            defaults.removePersistentDomain(forName: suiteName)
            emptyDefaults.removePersistentDomain(forName: emptySuite)
            try? FileManager.default.removeItem(at: tempRoot)
        }

        let store = MeSpaceStore(baseDirectory: tempRoot, defaults: defaults, clockMs: { 1_000 })
        XCTAssertEqual(store.activeTheme, .guavaCream)
        XCTAssertEqual(store.activeThemeId, .mambo)
        XCTAssertEqual(store.activeWallpaper, .mambo)
        XCTAssertNil(store.wallpaperOverride)

        store.selectTheme(.studioLinen, nowMs: 1_100)
        XCTAssertEqual(store.activeWallpaper, .studioLinen)
        XCTAssertNil(store.wallpaperOverride)

        store.selectWallpaper(.plain)
        XCTAssertEqual(store.wallpaperOverride, .plain)
        XCTAssertEqual(store.activeWallpaper, .plain)

        let reloadedWithDefaults = MeSpaceStore(baseDirectory: tempRoot, defaults: defaults, clockMs: { 1_200 })
        XCTAssertEqual(reloadedWithDefaults.activeTheme, .studioLinen)
        XCTAssertEqual(reloadedWithDefaults.wallpaperOverride, .plain)
        XCTAssertEqual(reloadedWithDefaults.activeWallpaper, .plain)

        let reloadedJsonOnly = MeSpaceStore(baseDirectory: tempRoot, defaults: emptyDefaults, clockMs: { 1_300 })
        XCTAssertEqual(reloadedJsonOnly.activeTheme, .studioLinen)
        XCTAssertEqual(reloadedJsonOnly.wallpaperOverride, .plain)

        reloadedWithDefaults.selectThemeId(.botanicalMatcha, nowMs: 2_000)
        XCTAssertEqual(reloadedWithDefaults.activeTheme, .botanicalMatcha)
        XCTAssertNil(reloadedWithDefaults.wallpaperOverride)
        XCTAssertEqual(reloadedWithDefaults.activeWallpaper, .botanicalMatcha)

        reloadedWithDefaults.selectWallpaper(.starlight)
        XCTAssertEqual(reloadedWithDefaults.wallpaperOverride, .starlight)
        reloadedWithDefaults.selectWallpaper(.botanicalMatcha)
        XCTAssertNil(reloadedWithDefaults.wallpaperOverride)

        reloadedWithDefaults.selectTheme(.warmEspresso, nowMs: 3_000)
        reloadedWithDefaults.selectWallpaper(.coastal)
        MeSpaceStore.wipeAllLocalData(baseDirectory: tempRoot, defaults: defaults)

        XCTAssertEqual(reloadedWithDefaults.activeTheme, .guavaCream)
        XCTAssertNil(reloadedWithDefaults.wallpaperOverride)
        XCTAssertEqual(reloadedWithDefaults.activeWallpaper, .mambo)
        XCTAssertNil(defaults.string(forKey: MeSpaceStore.activeThemeDefaultsKey))
        XCTAssertNil(defaults.string(forKey: MeSpaceStore.wallpaperOverrideDefaultsKey))
        XCTAssertFalse(FileManager.default.fileExists(atPath: store.stateDirectoryURL.path))
    }

    func testThemeRoundTripAliasesAndInlineCommandParserSupportAllSixThemes() {
        XCTAssertEqual(MeSpaceAppTheme.allCases.count, 6)
        for theme in MeSpaceAppTheme.allCases {
            XCTAssertEqual(MeSpaceAppTheme.fromWire(theme.rawValue), theme)
            XCTAssertEqual(MeSpaceAppTheme.fromThemeId(theme.themeId), theme)
            XCTAssertEqual(theme.defaultWallpaper, theme.themeId.defaultWallpaper)
        }
        XCTAssertEqual(VipiThemeId.fromWire("mambo"), .mambo)
        XCTAssertEqual(VipiThemeId.fromWire("studio_linen"), .studioLinen)
        XCTAssertEqual(VipiThemeId.fromWire("terracotta"), .terracotta)
        XCTAssertEqual(VipiThemeId.fromWire("matcha"), .botanicalMatcha)
        XCTAssertEqual(VipiThemeId.fromWire("starlight"), .starlight)
        XCTAssertEqual(VipiThemeId.fromWire("coastal"), .coastal)

        XCTAssertEqual(
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText: "switch theme to studio linen", knownLanguage: "en", targetLanguage: "es", contacts: []),
            .studioLinen)
        XCTAssertEqual(
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText: "use matcha theme", knownLanguage: "en", targetLanguage: "es", contacts: []),
            .botanicalMatcha)
        XCTAssertEqual(
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText: "set theme terracotta", knownLanguage: "en", targetLanguage: "es", contacts: []),
            .warmEspresso)
        XCTAssertEqual(
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText: "switch theme to starlight", knownLanguage: "en", targetLanguage: "es", contacts: []),
            .cedarDusk)
        XCTAssertEqual(
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText: "use coastal palette", knownLanguage: "en", targetLanguage: "es", contacts: []),
            .mistPaper)
        XCTAssertEqual(
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText: "switch theme to mambo", knownLanguage: "en", targetLanguage: "es", contacts: []),
            .guavaCream)
        XCTAssertNil(
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText: "yesterday my matcha tea was nice near the coastal cliff",
                knownLanguage: "en", targetLanguage: "es", contacts: []))
    }

    @MainActor
    func testStaticWallpaperCacheRendersAllNonMamboWallpapersAndVipiPaletteSwitchesLive() {
        IllustratedWallpaperStaticCache.shared.clearForTests()
        defer {
            IllustratedWallpaperStaticCache.shared.clearForTests()
            VipiPalette.setActiveTheme(.mambo)
        }
        for wallpaper in ConversationWallpaper.allCases where wallpaper != .mambo {
            let img = IllustratedWallpaperStaticCache.shared.image(
                sizePt: CGSize(width: 120, height: 180),
                scale: 2.0,
                wallpaper: wallpaper,
                themeId: .studioLinen,
                dark: false,
                listSurface: false,
                calmWatermark: false
            )
            XCTAssertNotNil(img, "Expected static wallpaper CGImage for \(wallpaper.rawValue)")
        }

        let lightTraits = UITraitCollection(userInterfaceStyle: .light)
        VipiPalette.setActiveTheme(.coastal)
        XCTAssertEqual(VipiPalette.activeThemeId, .coastal)
        let coastalCanvas = VipiPalette.uiColor(.canvas).resolvedColor(with: lightTraits)
        let mamboCanvas = VipiPalette.uiColor(.canvas, theme: .mambo).resolvedColor(with: lightTraits)
        XCTAssertNotEqual(coastalCanvas, mamboCanvas)
        VipiPalette.setActiveTheme(.mambo)
        XCTAssertEqual(VipiPalette.uiColor(.canvas).resolvedColor(with: lightTraits), mamboCanvas)
    }

    private func assertContrast(
        _ label: String,
        _ pair: String,
        _ fg: UIColor,
        _ bg: UIColor,
        min: Double
    ) {
        let ratio = wcagContrast(fg, bg)
        XCTAssertGreaterThanOrEqual(
            ratio,
            min,
            "\(label) \(pair) contrast \(String(format: "%.2f", ratio)) < \(min)"
        )
    }

    private func wcagContrast(_ a: UIColor, _ b: UIColor) -> Double {
        let la = luminance(a)
        let lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private func luminance(_ color: UIColor) -> Double {
        var r: CGFloat = 0
        var g: CGFloat = 0
        var b: CGFloat = 0
        var a: CGFloat = 0
        color.getRed(&r, green: &g, blue: &b, alpha: &a)
        func channel(_ c: CGFloat) -> Double {
            let v = Double(max(0, min(1, c)))
            return v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }
}
