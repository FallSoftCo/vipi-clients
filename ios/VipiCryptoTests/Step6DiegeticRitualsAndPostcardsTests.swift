import CoreGraphics
import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

/// Step 6 verification:
/// - Zero Horizon text banners (`Floor0ContextualRitualStripView`, `"Light a lantern"`) & zero
///   Daily Rituals modal drawer (`DailyRitualMomentSheet`).
/// - Diegetic time-of-day game-world objects (chochin lantern, copper kettle, patchwork kite):
///   boundary mapping, valid E2EE payloads, overnight window key grouping, `>= 44×44pt` hit target,
///   lamp clearance, RTL, reduced-motion / idle 0 FPS settle, atomic persistence, duplicate E2EE
///   broadcast gating, rollback on failure, and zero-residue AccountDeletion erasure.
/// - Tactile skeuomorphic illustrated postcards (Light/Dark cotton stationery, WCAG contrast,
///   deterministic cotton fibers, scalloped perforated stamp, circular postmark & cancellation wave)
///   and strictly private 1-to-1 reactions with zero public aggregate counts.
@MainActor
final class Step6DiegeticRitualsAndPostcardsTests: XCTestCase {
    private func iosRoot() -> URL {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
    }

    private func sourceText(_ relativePath: String) throws -> String {
        try String(contentsOf: iosRoot().appendingPathComponent(relativePath), encoding: .utf8)
    }

    private func withIsolatedSandbox(
        _ body: @MainActor (URL, UserDefaults) async throws -> Void
    ) async throws {
        let id = UUID().uuidString
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-step6-\(id)", isDirectory: true)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        let suite = "co.fallsoft.vipi.tests.step6.\(id)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer {
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        try await body(root, defaults)
    }

    private static func relativeLuminance(hex: UInt32) -> Double {
        func linearize(_ channel: UInt32) -> Double {
            let c = Double(channel & 0xFF) / 255.0
            return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linearize(hex >> 16) + 0.7152 * linearize(hex >> 8) + 0.0722 * linearize(hex)
    }

    private static func contrastRatio(_ a: UInt32, _ b: UInt32) -> Double {
        let l1 = relativeLuminance(hex: a)
        let l2 = relativeLuminance(hex: b)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private func assertHostsCleanly<V: View>(
        _ view: V,
        colorScheme: ColorScheme = .light,
        size: CGSize = CGSize(width: 390, height: 844)
    ) {
        let host = UIHostingController(rootView: view.environment(\.colorScheme, colorScheme))
        host.view.frame = CGRect(origin: .zero, size: size)
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        let fitted = host.sizeThatFits(in: size)
        XCTAssertGreaterThan(fitted.width, 0)
        XCTAssertGreaterThan(fitted.height, 0)
    }

    // MARK: - 1. Zero Text Banners & Zero Daily Rituals Modal Sheet

    func testHorizonTextBannersAndDailyRitualModalSheetCompletelyRemoved() throws {
        let fm = FileManager.default
        let broadcastsDir = iosRoot().appendingPathComponent("Vipi/Broadcasts", isDirectory: true)
        XCTAssertFalse(
            fm.fileExists(atPath: broadcastsDir.appendingPathComponent("Floor0ContextualRitualStripView.swift").path)
        )
        XCTAssertFalse(
            fm.fileExists(atPath: broadcastsDir.appendingPathComponent("DailyRitualMomentSheet.swift").path)
        )

        let forbiddenTokens = [
            "Floor0ContextualRitualStripView",
            "DailyRitualMomentSheet",
            "DailyRitualSheetPresentation",
            "floor0-contextual-ritual-strip",
            "daily-ritual-moment-sheet",
            "Light a quiet evening lantern",
            "Light a lantern"
        ]
        let vipiRoot = iosRoot().appendingPathComponent("Vipi", isDirectory: true)
        let enumerator = try XCTUnwrap(fm.enumerator(at: vipiRoot, includingPropertiesForKeys: nil))
        var scannedSwiftFiles = 0
        for case let fileURL as URL in enumerator where fileURL.pathExtension == "swift" {
            scannedSwiftFiles += 1
            let content = try String(contentsOf: fileURL, encoding: .utf8)
            for token in forbiddenTokens {
                XCTAssertFalse(
                    content.contains(token),
                    "\(fileURL.lastPathComponent) must not contain removed banner/drawer token '\(token)'"
                )
            }
        }
        XCTAssertGreaterThan(scannedSwiftFiles, 50)
    }

    // MARK: - 2. Diegetic Time-of-Day Objects, Hit Targets, Lamp Clearance & Idle 0 FPS

    func testDiegeticObjectMappingValidPayloadsAndOvernightWindowGrouping() throws {
        // Evening / Night (18:00..<05:00) -> chochin paper lantern
        for minute in [-60, 0, 120, 299, 1_080, 1_260, 1_439] {
            let kind = HorizonDiegeticObjectKind.forMinuteOfDay(minute)
            XCTAssertEqual(kind, .eveningLantern, "minute=\(minute)")
            XCTAssertEqual(kind.ritualKind, .goodnight)
            XCTAssertEqual(kind.sceneId, "paper_lanterns")
        }
        // Dawn / Morning (05:00..<11:30) -> copper kettle & sunbeam medallion
        for minute in [300, 480, 689] {
            let kind = HorizonDiegeticObjectKind.forMinuteOfDay(minute)
            XCTAssertEqual(kind, .morningKettle, "minute=\(minute)")
            XCTAssertEqual(kind.ritualKind, .morning)
            XCTAssertEqual(kind.sceneId, "steaming_matcha")
        }
        // Daytime / Afternoon (11:30..<18:00) -> patchwork diamond kite
        for minute in [690, 840, 1_079] {
            let kind = HorizonDiegeticObjectKind.forMinuteOfDay(minute)
            XCTAssertEqual(kind, .afternoonKite, "minute=\(minute)")
            XCTAssertNil(kind.ritualKind)
        }

        // Every diegetic object's E2EE broadcast payload passes strict BroadcastsInnerCodec validation.
        let nowMs: Int64 = 1_767_048_600_000
        for kind in HorizonDiegeticObjectKind.allCases {
            let env = BroadcastInnerEnvelope(
                broadcastId: UUID().uuidString.lowercased(),
                sentAtMs: nowMs,
                expiresAtMs: nowMs + 86_400_000,
                audienceSubsetId: "circle.close",
                keyEpoch: 1,
                content: kind.makeBroadcastContent()
            )
            if case .err(let code) = BroadcastsInnerCodec.validateEnvelope(env) {
                XCTFail("Invalid broadcast payload for \(kind): \(code)")
            }
        }

        // Overnight grouping: 23:30 UTC Dec 29 and 01:15 UTC Dec 30 share 2026-12-29:evening.
        let utc = try XCTUnwrap(TimeZone(identifier: "UTC"))
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = utc
        let lateNight = try XCTUnwrap(
            cal.date(from: DateComponents(year: 2026, month: 12, day: 29, hour: 23, minute: 30))
        )
        let afterMidnight = try XCTUnwrap(
            cal.date(from: DateComponents(year: 2026, month: 12, day: 30, hour: 1, minute: 15))
        )
        let morning = try XCTUnwrap(
            cal.date(from: DateComponents(year: 2026, month: 12, day: 30, hour: 7, minute: 0))
        )
        let afternoon = try XCTUnwrap(
            cal.date(from: DateComponents(year: 2026, month: 12, day: 30, hour: 14, minute: 0))
        )
        XCTAssertEqual(
            DiegeticRitualTimeWindow.windowKey(nowMs: Int64(lateNight.timeIntervalSince1970 * 1_000), timeZone: utc),
            "2026-12-29:evening"
        )
        XCTAssertEqual(
            DiegeticRitualTimeWindow.windowKey(
                nowMs: Int64(afterMidnight.timeIntervalSince1970 * 1_000), timeZone: utc),
            "2026-12-29:evening"
        )
        XCTAssertEqual(
            DiegeticRitualTimeWindow.windowKey(nowMs: Int64(morning.timeIntervalSince1970 * 1_000), timeZone: utc),
            "2026-12-30:morning"
        )
        XCTAssertEqual(
            DiegeticRitualTimeWindow.windowKey(nowMs: Int64(afternoon.timeIntervalSince1970 * 1_000), timeZone: utc),
            "2026-12-30:afternoon"
        )
    }

    func testDiegeticObjectHitTargetLampClearanceRtlAndIdle0FpsSettle() throws {
        let configs: [(w: CGFloat, h: CGFloat, expand: CGFloat, topClearance: CGFloat, minute: Int, rtl: Bool)] = [
            (375, 156, 0, 70, 480, false),
            (393, 195, 0, 102, 840, false),
            (393, 700, 1, 58, 1_290, false),
            (375, 500, 1, 58, 1_290, true),
            (820, 620, 1, 58, 480, true)
        ]
        for cfg in configs {
            let raw = HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt: cfg.w,
                    viewportHeightPt: cfg.h,
                    expandFraction: cfg.expand,
                    localMinuteOfDay: cfg.minute,
                    isRtl: cfg.rtl
                )
            )
            let layout = HorizonSceneLayout(
                expandFraction: raw.expandFraction,
                canvasWidthPt: raw.canvasWidthPt,
                canvasHeightPt: cfg.h,
                horizonRidgeYPt: raw.horizonRidgeYPt,
                snapshot: raw.snapshot,
                skyWash: raw.skyWash,
                transitionDurationMs: raw.transitionDurationMs,
                isCalmEmptyDaySky: raw.isCalmEmptyDaySky,
                isRtl: raw.isRtl,
                reduceMotion: raw.reduceMotion,
                lamp: raw.lamp,
                structures: raw.structures,
                peerOrbs: raw.peerOrbs,
                broadcastCluster: raw.broadcastCluster,
                heldEnvelopePebble: raw.heldEnvelopePebble,
                wayfinderShimmer: raw.wayfinderShimmer,
                wrappedParcel: raw.wrappedParcel
            )
            let placement = try XCTUnwrap(
                HorizonDiegeticRitualPolicy.resolvePlacement(
                    layout: layout,
                    minuteOfDay: cfg.minute,
                    topClearancePt: cfg.topClearance
                ),
                "Missing placement for \(cfg)"
            )
            XCTAssertGreaterThanOrEqual(placement.hitSizePt.width, 44)
            XCTAssertGreaterThanOrEqual(placement.hitSizePt.height, 44)
            XCTAssertGreaterThanOrEqual(placement.hitRect.minX, 0)
            XCTAssertLessThanOrEqual(placement.hitRect.maxX, cfg.w)
            XCTAssertGreaterThanOrEqual(placement.hitRect.minY, 0)
            XCTAssertLessThanOrEqual(placement.hitRect.maxY, cfg.h)
            XCTAssertTrue(
                HorizonDiegeticRitualPolicy.clearsLamp(placement: placement, lamp: layout.lamp),
                "Object collided with lamp for \(cfg)"
            )

            // Verify all 3 illustrated objects mount cleanly inside UIHostingController (lit & unlit).
            for isLit in [false, true] {
                assertHostsCleanly(
                    ZStack(alignment: .topLeading) {
                        HorizonDiegeticRitualObjectView(
                            layout: layout,
                            minuteOfDay: cfg.minute,
                            isLit: isLit,
                            topClearancePt: cfg.topClearance,
                            reduceMotionOverride: true,
                            onTap: {}
                        )
                    }
                    .frame(width: cfg.w, height: cfg.h),
                    size: CGSize(width: cfg.w, height: cfg.h)
                )
            }
        }

        // Canvas shorter than 52pt suppresses object cleanly.
        let tinyRaw = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(viewportWidthPt: 375, viewportHeightPt: 40, expandFraction: 0, localMinuteOfDay: 1_260)
        )
        let tinyLayout = HorizonSceneLayout(
            expandFraction: 0, canvasWidthPt: 375, canvasHeightPt: 40, horizonRidgeYPt: 30,
            snapshot: tinyRaw.snapshot, skyWash: tinyRaw.skyWash, transitionDurationMs: 0,
            isCalmEmptyDaySky: true, isRtl: false, reduceMotion: false, lamp: tinyRaw.lamp,
            structures: [], peerOrbs: [], broadcastCluster: nil, heldEnvelopePebble: nil,
            wayfinderShimmer: nil, wrappedParcel: nil
        )
        XCTAssertNil(HorizonDiegeticRitualPolicy.resolvePlacement(layout: tinyLayout, minuteOfDay: 1_260))

        // Idle 0 FPS settle & Reduce Motion policy
        XCTAssertFalse(
            HorizonDiegeticRitualAnimationPolicy.shouldAnimateTimeline(
                scenePhaseActive: true, reduceMotion: true, inBurstWindow: true
            )
        )
        XCTAssertFalse(
            HorizonDiegeticRitualAnimationPolicy.shouldAnimateTimeline(
                scenePhaseActive: false, reduceMotion: false, inBurstWindow: true
            )
        )
        XCTAssertFalse(
            HorizonDiegeticRitualAnimationPolicy.shouldAnimateTimeline(
                scenePhaseActive: true, reduceMotion: false, inBurstWindow: false
            )
        )
        XCTAssertTrue(
            HorizonDiegeticRitualAnimationPolicy.shouldAnimateTimeline(
                scenePhaseActive: true, reduceMotion: false, inBurstWindow: true
            )
        )
    }

    func testDiegeticPersistenceDuplicateE2eeGatingRollbackAndAccountDeletionWipe() async throws {
        try await withIsolatedSandbox { root, defaults in
            let store = BroadcastsLocalStore(
                baseDirectory: root,
                defaults: defaults,
                selfUserId: "self-user",
                selfDisplayName: "Arjun"
            )
            let key = "2026-12-29:evening"
            XCTAssertFalse(store.isDiegeticRitualLit(windowKey: key))
            XCTAssertFalse(store.hasBroadcastedDiegeticRitual(windowKey: key))

            // 1st tap lights locally AND allows E2EE broadcast.
            let first = store.toggleDiegeticRitual(windowKey: key)
            XCTAssertEqual(first.isNowLit, true)
            XCTAssertEqual(first.shouldBroadcastE2ee, true)

            let persistedURL = store.diegeticRitualFileURL()
            XCTAssertTrue(FileManager.default.fileExists(atPath: persistedURL.path))
            let values = try persistedURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
            XCTAssertEqual(values.isExcludedFromBackup, true)

            // Fresh store instance reloads exact persisted lit + broadcasted state.
            let reloaded = BroadcastsLocalStore(
                baseDirectory: root,
                defaults: defaults,
                selfUserId: "self-user",
                selfDisplayName: "Arjun"
            )
            XCTAssertTrue(reloaded.isDiegeticRitualLit(windowKey: key))
            XCTAssertTrue(reloaded.hasBroadcastedDiegeticRitual(windowKey: key))

            // Toggling off & back on locally within same window gates duplicate E2EE broadcast!
            let dimmed = reloaded.toggleDiegeticRitual(windowKey: key)
            XCTAssertEqual(dimmed.isNowLit, false)
            XCTAssertEqual(dimmed.shouldBroadcastE2ee, false)

            let relit = reloaded.toggleDiegeticRitual(windowKey: key)
            XCTAssertEqual(relit.isNowLit, true)
            XCTAssertEqual(relit.shouldBroadcastE2ee, false)

            // Rollback after simulated network failure re-enables broadcast on retry.
            reloaded.rollbackDiegeticRitualBroadcastGate(windowKey: key)
            XCTAssertFalse(reloaded.hasBroadcastedDiegeticRitual(windowKey: key))
            _ = reloaded.toggleDiegeticRitual(windowKey: key)
            let retry = reloaded.toggleDiegeticRitual(windowKey: key)
            XCTAssertEqual(retry.isNowLit, true)
            XCTAssertEqual(retry.shouldBroadcastE2ee, true)

            // AccountDeletion atomic wipe clears file + directory + in-memory state.
            BroadcastsLocalStore.wipeAllLocalData(baseDirectory: root, defaults: defaults)
            XCTAssertFalse(FileManager.default.fileExists(atPath: persistedURL.path))
            XCTAssertFalse(FileManager.default.fileExists(atPath: store.storeDirectoryURL.path))
            XCTAssertTrue(store.diegeticRitualState.isEmpty)
            XCTAssertTrue(reloaded.diegeticRitualState.isEmpty)
        }
    }

    // MARK: - 3. Tactile Skeuomorphic Postcards & Strictly Private 1-to-1 Reactions

    func testPostcardStationeryContrastFibersScallopedStampAndCancellationWave() {
        let lightContrast = Self.contrastRatio(
            PostcardStationeryPalette.lightTopHex, PostcardStationeryPalette.lightInkHex
        )
        let darkContrast = Self.contrastRatio(
            PostcardStationeryPalette.darkTopHex, PostcardStationeryPalette.darkInkHex
        )
        XCTAssertGreaterThan(lightContrast, 12.0)
        XCTAssertGreaterThan(darkContrast, 10.0)

        // Deterministic cotton fibers
        let fibersA1 = PostcardGeometry.generateFiberSegments(seedText: "card-123")
        let fibersA2 = PostcardGeometry.generateFiberSegments(seedText: "card-123")
        let fibersB = PostcardGeometry.generateFiberSegments(seedText: "card-999")
        XCTAssertEqual(fibersA1.count, 48)
        XCTAssertEqual(fibersA1, fibersA2)
        XCTAssertNotEqual(fibersA1, fibersB)
        for seg in fibersA1 {
            XCTAssertTrue((0...1).contains(seg.startXFrac))
            XCTAssertTrue((0...1).contains(seg.startYFrac))
            XCTAssertTrue((0...1).contains(seg.endXFrac))
            XCTAssertTrue((0...1).contains(seg.endYFrac))
        }

        // Scalloped perforated postage stamp notches on all 4 edges
        let stampRect = CGRect(x: 0, y: 0, width: 56, height: 68)
        let notches = PostcardGeometry.scallopNotchCenters(rect: stampRect, spacing: 7.2)
        XCTAssertTrue(notches.contains { $0.y == 0 })
        XCTAssertTrue(notches.contains { $0.y == 68 })
        XCTAssertTrue(notches.contains { $0.x == 0 })
        XCTAssertTrue(notches.contains { $0.x == 56 })
        let scalloped = ScallopedPerforationShape(notchRadius: 2.3, spacing: 7.2).path(in: stampRect)
        XCTAssertFalse(scalloped.isEmpty)

        // Sinusoidal cancellation waves oscillate cleanly around baselineY
        let wavePts = PostcardGeometry.cancellationWavePoints(width: 58, baselineY: 20, amplitude: 2.4, cycles: 2.5)
        XCTAssertGreaterThan(wavePts.map(\.y).max() ?? 0, 22.0)
        XCTAssertLessThan(wavePts.map(\.y).min() ?? 99, 18.0)

        let parsed = PostcardGeometry.parseCityAndTime(from: "Williamsburg · 17:30")
        XCTAssertEqual(parsed.city, "WILLIAMSBURG")
        XCTAssertEqual(parsed.localTime, "17:30")

        // Sharp physical cardstock corners (<= 3pt) & subtle organic tilt
        XCTAssertLessThanOrEqual(PostcardGeometry.cardCornerRadiusPt, 3.0)
        XCTAssertGreaterThan(abs(PostcardGeometry.cardTiltDegrees(seedText: "card-123")), 0.05)
        XCTAssertLessThanOrEqual(abs(PostcardGeometry.cardTiltDegrees(seedText: "card-123")), 0.7)

        // Single-clock formatting never duplicates embedded time
        XCTAssertEqual(
            PostcardGeometry.formatSinglePlaceAndClock(placeLabel: "Lauterbrunnen · 01:12", minuteOfDay: 15 * 60 + 15),
            "Lauterbrunnen · 15:15"
        )
        XCTAssertEqual(PostcardGeometry.stripEmbeddedClock("San Francisco, 09:05"), "San Francisco")

        // Non-clipping circular postmark city layout for long & multi-word cities
        let lauter = PostcardGeometry.layoutPostmarkCity("LAUTERBRUNNEN")
        XCTAssertEqual(lauter.lines, ["LAUTERBRUNNEN"])
        XCTAssertLessThanOrEqual(lauter.fontSizePt, 5.2)
        let sf = PostcardGeometry.layoutPostmarkCity("SAN FRANCISCO")
        XCTAssertEqual(sf.lines, ["SAN", "FRANCISCO"])

        // Multi-timezone solar visibility suppresses daytime sun disk inside peer's night band
        let stops = [
            HorizonTimezoneStop(xFrac: 0.25, utcOffsetMinutes: -300, cityLabel: "Williamsburg"),
            HorizonTimezoneStop(xFrac: 0.75, utcOffsetMinutes: 60, cityLabel: "Lauterbrunnen")
        ]
        XCTAssertFalse(
            HorizonSolarVisibilityPolicy.shouldRenderSunDisk(
                isMoonLamp: false, lampXPt: 309, canvasWidthPt: 412,
                timezoneStops: stops, localMinuteOfDay: 15 * 60 + 15, worldCircumferencePt: 412
            )
        )
        XCTAssertTrue(
            HorizonSolarVisibilityPolicy.shouldRenderSunDisk(
                isMoonLamp: false, lampXPt: 103, canvasWidthPt: 412,
                timezoneStops: stops, localMinuteOfDay: 15 * 60 + 15, worldCircumferencePt: 412
            )
        )
        let slice = HorizonFlattenedWorldPainter.computeMultiBiomeSliceWindow(index: 1, count: 2, totalWidthPt: 1000)
        XCTAssertTrue(slice.hasLeftFeather)
        XCTAssertGreaterThanOrEqual(slice.fadeInEndPt - slice.fadeInStartPt, 160)
    }

    func testPostcardsEnforceStrictlyPrivateReactionsWithZeroPublicAggregateCounts() throws {
        XCTAssertFalse(PostcardPrivateReactionPolicy.showsPublicAggregateCounts)
        for glyph in PostcardPrivateReactionPolicy.glyphs {
            let label = PostcardPrivateReactionPolicy.displayLabel(for: glyph)
            XCTAssertEqual(label, glyph)
            XCTAssertFalse(label.contains(where: \.isNumber), "Reaction label must never show public counts")
            let a11y = PostcardPrivateReactionPolicy.accessibilityDescription(
                for: glyph, peerFirstName: "Maya", isSelected: true
            )
            XCTAssertTrue(a11y.localizedCaseInsensitiveContains("private"))
            XCTAssertFalse(a11y.contains(where: \.isNumber))
        }

        let cardsSource = try sourceText("Vipi/Broadcasts/Floor1BroadcastsCardsView.swift")
        let stationerySource = try sourceText("Vipi/Broadcasts/PostcardStationeryView.swift")
        for forbidden in [
            "reactionCount", "aggregateCount", "publicCount", "AtmosphericPostcardShellView",
            "\"FROM\"", "in: Capsule()", "cornerRadius: 10"
        ] {
            XCTAssertFalse(cardsSource.contains(forbidden), "Floor1BroadcastsCardsView leaked '\(forbidden)'")
            XCTAssertFalse(stationerySource.contains(forbidden), "PostcardStationeryView leaked '\(forbidden)'")
        }
        XCTAssertTrue(stationerySource.contains("drawAirmailPerimeter"))
        XCTAssertTrue(stationerySource.contains("centerDividerXFraction"))
        XCTAssertTrue(cardsSource.contains("\"POST CARD\""))
        XCTAssertTrue(cardsSource.contains("postcard-ruled-reply-line"))

        // Verify all postcard card types render cleanly in BOTH Light & Dark Mode!
        let nowMs: Int64 = 1_767_048_600_000
        let voiceRecord = DecryptedBroadcastRecord(
            authenticatedSenderId: "maya",
            senderDisplayName: "Maya Lin",
            envelope: BroadcastInnerEnvelope(
                broadcastId: "11111111-1111-4111-8111-111111111111",
                sentAtMs: nowMs - 60_000,
                expiresAtMs: nowMs + 7_200_000,
                audienceSubsetId: "circle.close",
                keyEpoch: 1,
                content: .voicePostcard(
                    VoicePostcardPayload(
                        mediaBlobId: "22222222-2222-4222-8222-222222222222",
                        mediaSha256: String(repeating: "a", count: 64),
                        mimeType: "audio/mp4",
                        durationMs: 14_000,
                        waveformSamples: [22, 48, 76, 54, 30, 62, 44, 28, 70, 38],
                        transcriptHint: "Coffee by the river before sunset."
                    )
                )
            ),
            receivedAtMs: nowMs
        )
        let noteRecord = DecryptedBroadcastRecord(
            authenticatedSenderId: "kenji",
            senderDisplayName: "Kenji Sato",
            envelope: BroadcastInnerEnvelope(
                broadcastId: "33333333-3333-4333-8333-333333333333",
                sentAtMs: nowMs - 120_000,
                expiresAtMs: nowMs + 10_800_000,
                audienceSubsetId: "circle.close",
                keyEpoch: 1,
                content: .statusNote(StatusNotePayload(text: "Warm rain in Gion tonight", moodEmoji: "🍵"))
            ),
            receivedAtMs: nowMs
        )
        let deck = BroadcastsDeckEngine.buildBroadcastDeck(
            records: [voiceRecord, noteRecord],
            nowMs: nowMs,
            localZoneId: "UTC",
            selfUserId: "self"
        )
        for scheme: ColorScheme in [.light, .dark] {
            if case .voicePostcard(let payload) = voiceRecord.envelope.content {
                assertHostsCleanly(
                    VoicePostcardEditorialCardView(
                        record: voiceRecord,
                        postcard: payload,
                        isPlaying: false,
                        selfUserId: "self",
                        nowMs: nowMs,
                        placeClockSubtitle: "Kyoto · 22:15",
                        onTogglePlayback: { _ in },
                        onSendPrivateReply: { _, _ in }
                    )
                    .padding(),
                    colorScheme: scheme
                )
            }
            if case .statusNote(let note) = noteRecord.envelope.content {
                assertHostsCleanly(
                    StatusNoteEditorialCardView(
                        record: noteRecord,
                        statusNote: note,
                        selfUserId: "self",
                        nowMs: nowMs,
                        placeClockSubtitle: "Gion · 22:18",
                        onSendPrivateReply: { _, _ in }
                    )
                    .padding(),
                    colorScheme: scheme
                )
            }
            assertHostsCleanly(
                Floor1BroadcastsView(
                    state: Floor1BroadcastsUiState(deck: deck, selfUserId: "self", nowMs: nowMs),
                    actions: Floor1BroadcastsActions()
                ),
                colorScheme: scheme
            )
        }
    }
}
