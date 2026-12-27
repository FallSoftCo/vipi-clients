import SwiftUI
import UIKit
import XCTest
@testable import Vipi

final class ProdVisualFixesTests: XCTestCase {
    func testMultiBiomeSliceWindowsCoverFullWidthWithSeamlessOverlap() {
        let totalWidth: CGFloat = 1000
        for count in 1...4 {
            let segW = totalWidth / CGFloat(count)
            let windows = (0..<count).map { idx in
                HorizonFlattenedWorldPainter.computeMultiBiomeSliceWindow(
                    index: idx,
                    count: count,
                    totalWidthPt: totalWidth,
                    overlapFraction: 0.20
                )
            }
            XCTAssertEqual(windows.first?.leftPt ?? -1, 0, accuracy: 0.01)
            XCTAssertFalse(windows.first?.hasLeftFeather ?? true)
            XCTAssertEqual(windows.last?.rightPt ?? -1, totalWidth, accuracy: 0.01)

            for idx in 1..<count {
                let prev = windows[idx - 1]
                let curr = windows[idx]
                XCTAssertTrue(curr.hasLeftFeather, "Slice \(idx) must cross-fade on left edge")
                let overlap = prev.rightPt - curr.leftPt
                XCTAssertEqual(overlap, segW * 0.20, accuracy: 0.5)
                XCTAssertEqual(curr.leftPt, curr.fadeInStartPt, accuracy: 0.01)
                XCTAssertEqual(prev.rightPt, curr.fadeInEndPt, accuracy: 0.01)
                let seamMid = CGFloat(idx) * segW
                XCTAssertGreaterThan(seamMid, curr.fadeInStartPt)
                XCTAssertLessThan(seamMid, curr.fadeInEndPt)
            }
        }
    }

    func testMeThemeResolvedForAppearanceMaintainsWcagContrastInLightAndDarkMode() {
        let darkTraits = UITraitCollection(userInterfaceStyle: .dark)
        let lightTraits = UITraitCollection(userInterfaceStyle: .light)

        for theme in MeSpaceAppTheme.allCases {
            for (isDark, traits) in [(false, lightTraits), (true, darkTraits)] {
                let resolved = theme.resolvedForAppearance(darkMode: isDark, sanctuaryDesaturated: false)
                XCTAssertGreaterThanOrEqual(
                    wcagContrast(resolved.ink, resolved.canvas, traits: traits),
                    4.5,
                    "\(theme.rawValue) dark=\(isDark) ink/canvas contrast must be >= 4.5:1"
                )
                XCTAssertGreaterThanOrEqual(
                    wcagContrast(resolved.ink, resolved.surface, traits: traits),
                    4.5,
                    "\(theme.rawValue) dark=\(isDark) ink/surface contrast must be >= 4.5:1"
                )
                XCTAssertGreaterThanOrEqual(
                    wcagContrast(resolved.secondaryInk, resolved.surface, traits: traits),
                    4.5,
                    "\(theme.rawValue) dark=\(isDark) secondaryInk/surface contrast must be >= 4.5:1"
                )
                XCTAssertGreaterThanOrEqual(
                    wcagContrast(resolved.onAction, resolved.actionFill, traits: traits),
                    4.5,
                    "\(theme.rawValue) dark=\(isDark) onAction/actionFill contrast must be >= 4.5:1"
                )
                if isDark {
                    let canvasLum = relativeLuminance(resolved.canvas, traits: traits)
                    XCTAssertLessThan(
                        canvasLum,
                        0.12,
                        "\(theme.rawValue) dark mode canvas must stay dark (got lum \(canvasLum))"
                    )
                    let surfaceLum = relativeLuminance(resolved.surface, traits: traits)
                    XCTAssertLessThan(
                        surfaceLum,
                        0.16,
                        "\(theme.rawValue) dark mode surface must stay dark (got lum \(surfaceLum))"
                    )
                }
            }
        }
    }

    func testDarkModeOnHighlightOverHighlightMaintainsReadableContrast() {
        let darkTraits = UITraitCollection(userInterfaceStyle: .dark)
        XCTAssertGreaterThanOrEqual(
            wcagContrast(VipiDesign.onHighlight, VipiDesign.highlight, traits: darkTraits),
            4.5,
            "Primary/prominent button label must remain >= 4.5:1 against dark-mode highlight fill"
        )
    }

    func testLivingHorizonAnimationPolicyPausesWhenInactiveReducedOrIdleHeader() {
        // Must pause when scene is inactive/backgrounded.
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: false,
                reduceMotion: false,
                isInteracting: true,
                expandFraction: 1.0
            )
        )
        // Must pause when Reduce Motion is enabled.
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true,
                reduceMotion: true,
                isInteracting: true,
                expandFraction: 1.0
            )
        )
        // Must pause when resting idle inside compact chat header or Floor 0 inbox band.
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true,
                reduceMotion: false,
                isInteracting: false,
                expandFraction: 0.24
            )
        )
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true,
                reduceMotion: false,
                isInteracting: false,
                expandFraction: 0.0
            )
        )
        // Must animate smoothly during active drag/pan or expanded ambient stage.
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true,
                reduceMotion: false,
                isInteracting: true,
                expandFraction: 0.24
            )
        )
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true,
                reduceMotion: false,
                isInteracting: false,
                expandFraction: 0.60
            )
        )
        XCTAssertEqual(
            LivingHorizonAnimationPolicy.timelineIntervalSeconds(isInteracting: true),
            1.0 / 24.0,
            accuracy: 0.0001
        )
        XCTAssertEqual(
            LivingHorizonAnimationPolicy.timelineIntervalSeconds(isInteracting: false),
            1.0 / 4.0,
            accuracy: 0.0001
        )
    }

    @MainActor
    func testLivingHorizonDerivedCacheReusesBundleUntilKeyChanges() {
        let cache = LivingHorizonDerivedCache()
        let baseState = LivingHorizonUiState(expandFraction: 0.30, localMinuteOfDay: 600)
        let key1 = LivingHorizonDerivedCacheKey(
            widthPt: 375,
            state: baseState,
            effectivePanPt: 0,
            darkTheme: true,
            isRtl: false,
            reduceMotion: false
        )
        var buildCount = 0
        func makeBundle(_ pan: CGFloat) -> LivingHorizonDerivedBundle {
            buildCount += 1
            let layout = HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt: 375,
                    viewportHeightPt: 92,
                    expandFraction: 0.30,
                    localMinuteOfDay: 600
                )
            )
            let vp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt: 375,
                canvasHeightPt: 92,
                expandFraction: 0.30,
                viewBoxW: 960,
                viewBoxH: 320,
                sceneGroundY: 232
            )
            let plan = HorizonForegroundBuildingPainter.buildForegroundPlan(
                state: baseState,
                layout: layout,
                placeViewport: vp,
                distinctPlaceIds: [baseState.placeId],
                activeStudioScene: true,
                effectivePanOffsetPt: pan
            )
            return LivingHorizonDerivedBundle(
                layout: layout,
                distinctPlaces: [baseState.placeId],
                orderedDistinctPlaces: [baseState.placeId],
                resolvedPlaceScene: nil,
                resolvedGeoBiome: nil,
                activeStudioScene: true,
                placeViewport: vp,
                foregroundPlan: plan,
                alignedPeerOrbs: [],
                timezoneStops: []
            )
        }
        _ = cache.resolve(key: key1) { makeBundle(0) }
        _ = cache.resolve(key: key1) { makeBundle(0) }
        XCTAssertEqual(buildCount, 1, "Identical key must hit derived cache without recomputing")

        let key2 = LivingHorizonDerivedCacheKey(
            widthPt: 375,
            state: baseState,
            effectivePanPt: 24,
            darkTheme: true,
            isRtl: false,
            reduceMotion: false
        )
        _ = cache.resolve(key: key2) { makeBundle(24) }
        XCTAssertEqual(buildCount, 2, "Changed pan offset must invalidate derived cache")
    }

    private func relativeLuminance(_ color: Color, traits: UITraitCollection) -> Double {
        let ui = UIColor(color).resolvedColor(with: traits)
        var r: CGFloat = 0
        var g: CGFloat = 0
        var b: CGFloat = 0
        var a: CGFloat = 0
        ui.getRed(&r, green: &g, blue: &b, alpha: &a)
        func linear(_ c: Double) -> Double {
            c <= 0.03928 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(Double(r)) + 0.7152 * linear(Double(g)) + 0.0722 * linear(Double(b))
    }

    private func wcagContrast(_ a: Color, _ b: Color, traits: UITraitCollection) -> Double {
        let la = relativeLuminance(a, traits: traits)
        let lb = relativeLuminance(b, traits: traits)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
