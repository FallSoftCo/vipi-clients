import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

/// Unit & SwiftUI hosting tests verifying Step 7 (iOS):
/// - 6-altitude Spatial Underground bidirectional scroll law (`+1 ↔ +0.5 ↔ 0 ↔ -1 ↔ -2 ↔ -3`)
/// - `PersonalFloorLabel.resolve` and natural `"You"` fallback phrasing
/// - Visual Horizon tile artwork catalog resolving real scenes/biomes
/// - Custom Sounds animated character vignette pulse & ring/note state
/// - Underground Routine & Privacy floor hosting and full-screen wizard hosting
@MainActor
final class Step7UndergroundAndWizardsTests: XCTestCase {
    private struct Harness {
        let shell: SpatialShellCoordinator
        let appState: AppState
        let auth: AuthenticationManager
        let cleanup: () -> Void
    }

    private func makeHarness() throws -> Harness {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("step7-underground-\(UUID().uuidString.lowercased())", isDirectory: true)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        let suite = "co.fallsoft.vipi.step7.tests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let utc = TimeZone(secondsFromGMT: 0) ?? .current
        let mirrorVault = MirrorLocalVault(
            vaultDirectory: root.appendingPathComponent("MirrorVaultV1", isDirectory: true),
            giftExportDirectory: root.appendingPathComponent("MirrorGiftExports", isDirectory: true)
        )
        let shell = SpatialShellCoordinator(
            meStore: MeSpaceStore(baseDirectory: root, defaults: defaults, clockMs: { 1_798_200_000_000 }),
            aloneTimeStore: AloneTimeLocalStore(
                baseDirectory: root, defaults: defaults, selfPeerId: "self",
                timeZoneProvider: { utc }, clockMs: { 1_798_200_000_000 }),
            mirrorVault: mirrorVault,
            broadcastsStore: BroadcastsLocalStore(
                baseDirectory: root, defaults: defaults, selfUserId: "self",
                selfDisplayName: "Arjun Iyer", timeZoneProvider: { utc }, clockMs: { 1_798_200_000_000 }),
            initialAuthTier: .fullAccount
        )
        return Harness(
            shell: shell,
            appState: AppState(defaults: defaults),
            auth: AuthenticationManager(),
            cleanup: {
                defaults.removePersistentDomain(forName: suite)
                try? FileManager.default.removeItem(at: root)
            }
        )
    }

    private func assertHostsCleanly<V: View>(_ view: V, size: CGSize = CGSize(width: 390, height: 844)) {
        let host = UIHostingController(rootView: view)
        host.view.frame = CGRect(origin: .zero, size: size)
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        let fitted = host.sizeThatFits(in: size)
        XCTAssertGreaterThan(fitted.width, 0)
        XCTAssertGreaterThan(fitted.height, 0)
    }

    func testSixAltitudeBidirectionalScrollLawAndDirectoryRouting() throws {
        let h = try makeHarness()
        defer { h.cleanup() }
        let shell = h.shell

        // Full 6-altitude stack order & bounds.
        XCTAssertEqual(SpatialFloor.allCases.map(\.rank), [-3, -2, -1, 0, 1, 2])
        XCTAssertEqual(SpatialFloor.allCases.map(\.altitude), [-3.0, -2.0, -1.0, 0.0, 0.5, 1.0])

        // Descent chain: +1 -> +0.5 -> 0 -> -1 -> -2 -> -3 (pull UP, dy < 0 at bottom).
        let descendPairs: [(SpatialFloor, SpatialFloor)] = [
            (.plus1Broadcasts, .plus05Horizon),
            (.plus05Horizon, .zeroChats),
            (.zeroChats, .minus1Me),
            (.minus1Me, .minus2RoutineSounds),
            (.minus2RoutineSounds, .minus3PrivacyAccount)
        ]
        for (start, expected) in descendPairs {
            let next = SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: start, pullDistancePt: -96, flingVelocityPtPerSec: -200,
                isAtTop: false, isAtBottom: true, sideRoom: .centerMe
            )
            XCTAssertEqual(next, expected, "Pull UP at bottom from \(start) should descend to \(expected)")
        }

        // Ascent chain: -3 -> -2 -> -1 -> 0 -> +0.5 -> +1 (pull DOWN, dy > 0 at top).
        let ascendPairs: [(SpatialFloor, SpatialFloor)] = [
            (.minus3PrivacyAccount, .minus2RoutineSounds),
            (.minus2RoutineSounds, .minus1Me),
            (.minus1Me, .zeroChats),
            (.zeroChats, .plus05Horizon),
            (.plus05Horizon, .plus1Broadcasts)
        ]
        for (start, expected) in ascendPairs {
            let next = SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: start, pullDistancePt: 96, flingVelocityPtPerSec: 200,
                isAtTop: true, isAtBottom: false, sideRoom: .centerMe
            )
            XCTAssertEqual(next, expected, "Pull DOWN at top from \(start) should ascend to \(expected)")
        }

        // Strict clamps at -3 (bottom) and +1 (top), and non-edge scrolling guards.
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .minus3PrivacyAccount, pullDistancePt: -140, flingVelocityPtPerSec: -900,
                isAtTop: false, isAtBottom: true
            )
        )
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .plus1Broadcasts, pullDistancePt: 140, flingVelocityPtPerSec: 900,
                isAtTop: true, isAtBottom: false
            )
        )
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .minus1Me, pullDistancePt: -96, flingVelocityPtPerSec: -900,
                isAtTop: true, isAtBottom: false
            )
        )
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .minus1Me, pullDistancePt: -96, flingVelocityPtPerSec: -900,
                isAtTop: true, isAtBottom: true, sideRoom: .leadingMirror
            )
        )
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .minus2RoutineSounds, pullDistancePt: 96, flingVelocityPtPerSec: 900,
                isAtTop: false, isAtBottom: true
            )
        )
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .minus2RoutineSounds, pullDistancePt: -96, flingVelocityPtPerSec: -900,
                isAtTop: true, isAtBottom: false
            )
        )
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .zeroChats, pullDistancePt: 96, flingVelocityPtPerSec: 900,
                isAtTop: false, isAtBottom: true
            )
        )
        XCTAssertNil(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: .plus05Horizon, pullDistancePt: 96, flingVelocityPtPerSec: 900,
                isAtTop: false, isAtBottom: true
            )
        )

        // Live coordinator traversal across underground stack & back-press unwinding.
        shell.jumpToMe()
        XCTAssertTrue(
            shell.onBottomPullReleaseFromUnderground(pullUpPt: 84, flingVelocityPtPerSec: -200, isAtBottom: true)
        )
        XCTAssertEqual(shell.currentFloor, .minus2RoutineSounds)
        XCTAssertTrue(
            shell.onBottomPullReleaseFromUnderground(pullUpPt: 84, flingVelocityPtPerSec: -200, isAtBottom: true)
        )
        XCTAssertEqual(shell.currentFloor, .minus3PrivacyAccount)
        XCTAssertFalse(
            shell.onBottomPullReleaseFromUnderground(pullUpPt: 120, flingVelocityPtPerSec: -900, isAtBottom: true)
        )
        XCTAssertEqual(shell.currentFloor, .minus3PrivacyAccount)

        XCTAssertTrue(shell.handleBackPress())
        XCTAssertEqual(shell.currentFloor, .minus2RoutineSounds)
        XCTAssertTrue(shell.handleBackPress())
        XCTAssertEqual(shell.currentFloor, .minus1Me)
        XCTAssertTrue(shell.handleBackPress())
        XCTAssertEqual(shell.currentFloor, .zeroChats)

        // Me directory routes unify directly into Underground -2 / -3 (never legacy SettingsView).
        shell.routeMeDirectoryDestination(.customSounds)
        XCTAssertEqual(shell.currentFloor, .minus2RoutineSounds)
        shell.routeMeDirectoryDestination(.routineAndEtiquette)
        XCTAssertEqual(shell.currentFloor, .minus2RoutineSounds)
        shell.routeMeDirectoryDestination(.historyBackup)
        XCTAssertEqual(shell.currentFloor, .minus3PrivacyAccount)
        shell.routeMeDirectoryDestination(.deleteAccount)
        XCTAssertEqual(shell.currentFloor, .minus3PrivacyAccount)
        XCTAssertNil(shell.consumePendingAuxiliaryDestination())
    }

    func testPersonalFloorLabelResolutionAndNaturalPhrasing() throws {
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: "Arjun"), "Arjun")
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: "Arjun Iyer"), "Arjun")
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: "  @Maya Lin  "), "Maya")
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: nil), "You")
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: ""), "You")
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: "   "), "You")
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: "Me"), "You")
        XCTAssertEqual(PersonalFloorLabel.resolve(displayName: "you"), "You")

        XCTAssertEqual(PersonalFloorLabel.meetCharacterHeadline(displayName: "Arjun Iyer"), "Meet Arjun")
        XCTAssertEqual(PersonalFloorLabel.meetCharacterHeadline(displayName: nil), "Meet your character")
        XCTAssertEqual(
            PersonalFloorLabel.lookOnFriendsHorizonsTitle(displayName: "Arjun"),
            "Arjun on friends’ Horizons"
        )
        XCTAssertEqual(
            PersonalFloorLabel.lookOnFriendsHorizonsTitle(displayName: ""),
            "Your look on friends’ Horizons"
        )
        XCTAssertEqual(PersonalFloorLabel.openSpaceButtonTitle(displayName: "Arjun"), "Open Arjun")
        XCTAssertEqual(PersonalFloorLabel.openSpaceButtonTitle(displayName: nil), "Open your space")
        XCTAssertEqual(
            PersonalFloorLabel.justYoursTitle(displayName: "Arjun"),
            "Private notes & settings"
        )
        XCTAssertEqual(
            PersonalFloorLabel.justYoursTitle(displayName: nil),
            "Private notes & settings"
        )
        XCTAssertEqual(PersonalFloorLabel.customizeActionTitle(displayName: "Arjun"), "Customize in Arjun")
        XCTAssertEqual(PersonalFloorLabel.customizeActionTitle(displayName: nil), "Customize your look")
        XCTAssertEqual(PersonalFloorLabel.jumpAccessibilityLabel(displayName: "Arjun"), "Jump to Arjun’s space")
        XCTAssertEqual(PersonalFloorLabel.jumpAccessibilityLabel(displayName: nil), "Jump to your space")

        // Verify Omnibar & UpgradeCharacterIntroSheet host cleanly with both named & fallback labels.
        let engine = MeBotEngine(knownLanguage: "en", targetLanguage: "es", initialContacts: [])
        let omnibar = UniversalOmnibarModel(meEngineProvider: { engine })
        assertHostsCleanly(
            UniversalOmnibarAndAtlasView(model: omnibar, personalDisplayName: "Arjun Iyer"),
            size: CGSize(width: 390, height: 88)
        )
        assertHostsCleanly(
            UniversalOmnibarAndAtlasView(model: omnibar, personalDisplayName: nil),
            size: CGSize(width: 390, height: 88)
        )
        let catalog = MirrorV3CatalogCodec.corePackV3
        let identity = MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox")
        assertHostsCleanly(
            UpgradeCharacterIntroSheet(
                identity: identity, catalog: catalog, userDisplayName: "Arjun Iyer",
                onLooksGood: {}, onCustomizeInMe: {}
            ),
            size: CGSize(width: 390, height: 844)
        )
    }

    func testVisualHorizonArtworkCatalogAndTileRendering() throws {
        let h = try makeHarness()
        defer { h.cleanup() }
        let choices = HorizonTileArtworkCatalog.featuredVisualChoices(limit: 8)
        XCTAssertFalse(choices.isEmpty, "Featured visual Horizon picker must expose real catalog places.")
        let colors = h.shell.meStore.activeTheme.resolveColors(sanctuaryDesaturated: false)

        for place in choices {
            let desc = HorizonTileArtworkCatalog.describe(place: place)
            XCTAssertFalse(desc.placeId.isEmpty)
            XCTAssertFalse(desc.title.isEmpty)
            XCTAssertTrue(
                desc.sourceKind == .studioPlaceScene || desc.sourceKind == .geoBiomeFallback
            )
            assertHostsCleanly(
                HorizonPlaceArtworkTileView(
                    place: place, selected: place.id == choices.first?.id,
                    height: 108, colors: colors
                ) {},
                size: CGSize(width: 175, height: 112)
            )
        }

        for biome in HorizonWorldBiome.allCases {
            let lightSky = HorizonTileArtworkCatalog.skyGradientColors(for: biome, isDark: false)
            let darkSky = HorizonTileArtworkCatalog.skyGradientColors(for: biome, isDark: true)
            XCTAssertNotEqual(lightSky.top, darkSky.top)
        }

        let buildings = MeRoutinePlacementResolver.availableHomeBuildings()
        XCTAssertFalse(buildings.isEmpty)
        if let first = buildings.first {
            assertHostsCleanly(
                HorizonHomeStyleArtworkTileView(building: first, selected: true, colors: colors) {},
                size: CGSize(width: 140, height: 120)
            )
        }
    }

    func testCustomSoundPulseStateAndAnimatedCharacterVignette() throws {
        let idle = CustomSoundPulseState.resolve(
            phase: .idle, isPlayingPreview: false, selectedPreset: nil
        )
        XCTAssertFalse(idle.isAnimating)
        XCTAssertFalse(idle.showMusicalNotes)
        XCTAssertEqual(idle.ringCount, 1)

        let previewingPreset = CustomSoundPulseState.resolve(
            phase: .ready, isPlayingPreview: true, selectedPreset: .chime
        )
        XCTAssertTrue(previewingPreset.isAnimating)
        XCTAssertTrue(previewingPreset.isPreviewing)
        XCTAssertTrue(previewingPreset.showMusicalNotes)
        XCTAssertEqual(previewingPreset.ringCount, 3)
        XCTAssertTrue(previewingPreset.statusCaption.contains("Chime"))

        let pulseBurst = CustomSoundPulseState.resolve(
            phase: .idle, isPlayingPreview: false, selectedPreset: .pebble, pulseBurstActive: true
        )
        XCTAssertTrue(pulseBurst.isAnimating)
        XCTAssertTrue(pulseBurst.showMusicalNotes)

        let recording = CustomSoundPulseState.resolve(
            phase: .recording, isPlayingPreview: false, selectedPreset: nil
        )
        XCTAssertTrue(recording.isAnimating)
        XCTAssertTrue(recording.isRecording)
        XCTAssertFalse(recording.showMusicalNotes)
        XCTAssertEqual(recording.ringCount, 3)

        // Concentric wave scale/opacity respond monotonically across wave phase.
        let s0 = CustomSoundPulseState.ringScale(ringIndex: 0, wavePhase: 0.1, isAnimating: true)
        let s1 = CustomSoundPulseState.ringScale(ringIndex: 0, wavePhase: 0.8, isAnimating: true)
        XCTAssertGreaterThan(s1, s0)
        let o0 = CustomSoundPulseState.ringOpacity(ringIndex: 0, wavePhase: 0.1, isAnimating: true)
        let o1 = CustomSoundPulseState.ringOpacity(ringIndex: 0, wavePhase: 0.8, isAnimating: true)
        XCTAssertGreaterThan(o0, o1)

        let h = try makeHarness()
        defer { h.cleanup() }
        let colors = h.shell.meStore.activeTheme.resolveColors(sanctuaryDesaturated: false)
        assertHostsCleanly(
            CustomSoundCharacterVignetteView(
                identity: h.shell.mirrorVault.currentOrRandomIdentity(),
                catalog: h.shell.mirrorVault.currentCatalog(),
                pulseState: previewingPreset,
                pulseToken: 1,
                colors: colors,
                meterSamples: [0.2, 0.5, 0.8, 0.4]
            ),
            size: CGSize(width: 390, height: 260)
        )
    }

    func testUndergroundFloorsAndWizardHostCleanlyAcrossDeviceWidths() throws {
        let h = try makeHarness()
        defer { h.cleanup() }
        let colors = h.shell.meStore.activeTheme.resolveColors(sanctuaryDesaturated: false)

        for width: CGFloat in [375, 390] {
            h.shell.jumpToRoutineAndSounds()
            assertHostsCleanly(
                SpatialUndergroundRoutineFloorView(coordinator: h.shell, chat: nil)
                    .environment(h.appState),
                size: CGSize(width: width, height: 812)
            )
            h.shell.jumpToPrivacyAndAccount()
            assertHostsCleanly(
                SpatialUndergroundPrivacyFloorView(coordinator: h.shell, chat: nil)
                    .environment(h.appState)
                    .environment(h.auth),
                size: CGSize(width: width, height: 812)
            )
            for step in MeWizardStep.allCases {
                h.shell.meStore.openSetupWizard(initialStep: step)
                assertHostsCleanly(
                    MeFirstRunWizardView(
                        store: h.shell.meStore,
                        colors: colors,
                        mirrorVault: h.shell.mirrorVault,
                        userDisplayName: "Arjun Iyer"
                    ),
                    size: CGSize(width: width, height: 812)
                )
            }
        }

        let undergroundFile = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("Vipi/App/SpatialUndergroundFloorViews.swift")
        if FileManager.default.fileExists(atPath: undergroundFile.path) {
            let source = try String(contentsOf: undergroundFile, encoding: .utf8)
            XCTAssertTrue(source.contains("\"Pick a chime or record your own.\""))
            XCTAssertFalse(source.contains("record your own voice note tone"))
        }
    }
}
