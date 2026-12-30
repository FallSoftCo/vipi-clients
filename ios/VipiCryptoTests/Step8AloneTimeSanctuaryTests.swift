import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

/// Step 8B verification for the serene full-screen Alone time sanctuary and Floor `-2`
/// `QuietTimeExceptionsCardView` (zero mock theater, real store + Mirror vault + SwiftUI hosting).
@MainActor
final class Step8AloneTimeSanctuaryTests: XCTestCase {
    private struct Sandbox {
        let root: URL
        let defaults: UserDefaults
        let suiteName: String
        let store: AloneTimeLocalStore
        let mirrorVault: MirrorLocalVault
        var clockMs: Int64

        func cleanup() {
            defaults.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: root)
        }
    }

    private func makeSandbox(initialMs: Int64 = 1_798_300_000_000) throws -> Sandbox {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("step8-sanctuary-\(UUID().uuidString.lowercased())", isDirectory: true)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.step8.tests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        let utc = TimeZone(secondsFromGMT: 0) ?? .current
        let mirrorVault = MirrorLocalVault(
            vaultDirectory: root.appendingPathComponent("MirrorVaultV1", isDirectory: true),
            giftExportDirectory: root.appendingPathComponent("MirrorGiftExports", isDirectory: true)
        )
        let store = AloneTimeLocalStore(
            baseDirectory: root,
            defaults: defaults,
            selfPeerId: "self-step8",
            sharedGroupRoot: root.appendingPathComponent("AppGroup", isDirectory: true),
            timeZoneProvider: { utc },
            clockMs: { initialMs }
        )
        return Sandbox(
            root: root,
            defaults: defaults,
            suiteName: suiteName,
            store: store,
            mirrorVault: mirrorVault,
            clockMs: initialMs
        )
    }

    private func assertHostsCleanly<V: View>(_ view: V, size: CGSize) {
        let host = UIHostingController(rootView: view)
        host.view.frame = CGRect(origin: .zero, size: size)
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        let fitted = host.sizeThatFits(in: size)
        XCTAssertGreaterThan(fitted.width, 0)
        XCTAssertGreaterThan(fitted.height, 0)
    }

    func testSanctuaryDurationPresetsSoundOrderAndDistinctAtmospherePalettes() {
        XCTAssertEqual(
            SanctuaryQuickDuration.sanctuaryPresets,
            [.minutes15, .minutes30, .hour1, .hours2]
        )
        XCTAssertEqual(SanctuaryQuickDuration.minutes15.durationMs, 15 * 60_000)
        XCTAssertEqual(SanctuaryQuickDuration.minutes30.durationMs, 30 * 60_000)
        XCTAssertEqual(SanctuaryQuickDuration.hour1.durationMs, 60 * 60_000)
        XCTAssertEqual(SanctuaryQuickDuration.hours2.durationMs, 120 * 60_000)
        XCTAssertEqual(SanctuaryQuickDuration.minutes5.durationMs, 5 * 60_000)

        XCTAssertEqual(
            SanctuarySoundscape.sanctuaryOrder,
            [.rainOnRoof, .warmHearth, .nightBreeze, .stillSilence]
        )
        let palettes = SanctuarySoundscape.sanctuaryOrder.map {
            SanctuaryAtmospherePalettes.forSoundscape($0)
        }
        XCTAssertEqual(Set(palettes.map(\.skyTopHex)).count, 4)
        XCTAssertEqual(Set(palettes.map(\.skyMidHex)).count, 4)
        XCTAssertEqual(Set(palettes.map(\.skyHorizonHex)).count, 4)
        XCTAssertEqual(Set(palettes.map(\.haloAccentHex)).count, 4)
    }

    func testCountdownFormatterAndRemainingSessionProgressFraction() throws {
        XCTAssertEqual(formatSanctuaryCountdown(totalSeconds: -5), "00:00")
        XCTAssertEqual(formatSanctuaryCountdown(totalSeconds: 0), "00:00")
        XCTAssertEqual(formatSanctuaryCountdown(totalSeconds: 59), "00:59")
        XCTAssertEqual(formatSanctuaryCountdown(totalSeconds: 900), "15:00")
        XCTAssertEqual(formatSanctuaryCountdown(totalSeconds: 3_599), "59:59")
        XCTAssertEqual(formatSanctuaryCountdown(totalSeconds: 3_600), "1:00:00")
        XCTAssertEqual(formatSanctuaryCountdown(totalSeconds: 7_265), "2:01:05")

        let sandbox = try makeSandbox()
        defer { sandbox.cleanup() }
        let startMs = sandbox.clockMs
        let store = sandbox.store

        XCTAssertEqual(store.remainingSessionSeconds(nowMs: startMs), 0)
        XCTAssertEqual(store.remainingSessionFraction(nowMs: startMs), 1.0, accuracy: 0.0001)

        store.startSession(customDurationMs: SanctuaryQuickDuration.minutes30.durationMs, nowMs: startMs)
        XCTAssertEqual(store.remainingSessionSeconds(nowMs: startMs), 1_800)
        XCTAssertEqual(store.remainingSessionFraction(nowMs: startMs), 1.0, accuracy: 0.0001)
        XCTAssertEqual(
            store.remainingSessionFraction(nowMs: startMs + 7 * 60_000 + 30_000),
            0.75,
            accuracy: 0.0001
        )
        XCTAssertEqual(store.remainingSessionSeconds(nowMs: startMs + 15 * 60_000), 900)
        XCTAssertEqual(
            store.remainingSessionFraction(nowMs: startMs + 15 * 60_000),
            0.50,
            accuracy: 0.0001
        )
        XCTAssertEqual(store.remainingSessionSeconds(nowMs: startMs + 30 * 60_000 - 500), 1)
        XCTAssertEqual(
            store.remainingSessionFraction(nowMs: startMs + 30 * 60_000),
            0.0,
            accuracy: 0.0001
        )
        XCTAssertEqual(
            store.remainingSessionFraction(nowMs: startMs + 35 * 60_000),
            0.0,
            accuracy: 0.0001
        )
        XCTAssertEqual(store.remainingSessionSeconds(nowMs: startMs + 35 * 60_000), 0)
    }

    func testBreathCycleFrameMathMatchesFourFourSixCadence() {
        let start = SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: 0.0)
        XCTAssertEqual(start.phase, .inhale(secondsRemaining: 4))
        XCTAssertEqual(start.phase.shortLabel, "Inhale")
        XCTAssertEqual(start.expansion, 0.0, accuracy: 0.001)

        let inhaleMid = SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: 2.0)
        let holdStart = SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: 4.0)
        let holdEnd = SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: 7.5)
        XCTAssertLessThan(start.orbScale, inhaleMid.orbScale)
        XCTAssertLessThan(inhaleMid.orbScale, holdStart.orbScale)
        XCTAssertEqual(holdStart.phase, .hold(secondsRemaining: 4))
        XCTAssertEqual(holdStart.phase.shortLabel, "Hold")
        XCTAssertEqual(holdStart.orbScale, holdEnd.orbScale, accuracy: 0.001)

        let exhaleMid = SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: 11.0)
        let wrapped = SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: 14.0)
        XCTAssertEqual(exhaleMid.phase, .exhale(secondsRemaining: 3))
        XCTAssertEqual(exhaleMid.phase.shortLabel, "Exhale")
        XCTAssertLessThan(exhaleMid.orbScale, holdEnd.orbScale)
        XCTAssertEqual(wrapped.phase, .inhale(secondsRemaining: 4))
        XCTAssertEqual(wrapped.orbScale, start.orbScale, accuracy: 0.001)
    }

    func testQuietTimeExceptionsEnforceUntrustedRejectionWithOpenSlotAndTwoPeerCap() throws {
        let sandbox = try makeSandbox()
        defer { sandbox.cleanup() }
        let store = sandbox.store
        let trustedIds: Set<String> = ["peer-maya", "peer-alex", "peer-sam"]

        // Both VIP slots are open; untrusted stranger must still be rejected.
        let zeroSlotAttempt = toggleQuietTimeExceptionPeer(
            store: store,
            peerId: "peer-stranger",
            trustedPeerIds: trustedIds
        )
        XCTAssertTrue(store.vipPeerIds.isEmpty)
        XCTAssertEqual(zeroSlotAttempt.rejected.count, 1)
        XCTAssertEqual(zeroSlotAttempt.rejected.first?.peerId, "peer-stranger")
        XCTAssertEqual(zeroSlotAttempt.rejected.first?.reason, "message_request_or_untrusted")

        // Fill 1 of 2 slots with a trusted contact; 1 slot remains open.
        let firstAdd = toggleQuietTimeExceptionPeer(
            store: store,
            peerId: "peer-maya",
            trustedPeerIds: trustedIds
        )
        XCTAssertTrue(firstAdd.rejected.isEmpty)
        XCTAssertEqual(store.vipPeerIds, ["peer-maya"])

        // Untrusted peer must still be rejected even with 1 open VIP slot.
        let openSlotAttempt = toggleQuietTimeExceptionPeer(
            store: store,
            peerId: "peer-untrusted",
            trustedPeerIds: trustedIds
        )
        XCTAssertEqual(store.vipPeerIds, ["peer-maya"])
        XCTAssertEqual(openSlotAttempt.rejected.count, 1)
        XCTAssertEqual(openSlotAttempt.rejected.first?.peerId, "peer-untrusted")
        XCTAssertEqual(openSlotAttempt.rejected.first?.reason, "message_request_or_untrusted")

        // Fill 2nd slot, then verify 3rd trusted contact is rejected with vip_cap_exceeded.
        let secondAdd = toggleQuietTimeExceptionPeer(
            store: store,
            peerId: "peer-alex",
            trustedPeerIds: trustedIds
        )
        XCTAssertTrue(secondAdd.rejected.isEmpty)
        XCTAssertEqual(store.vipPeerIds, ["peer-maya", "peer-alex"])

        let capAttempt = toggleQuietTimeExceptionPeer(
            store: store,
            peerId: "peer-sam",
            trustedPeerIds: trustedIds
        )
        XCTAssertEqual(store.vipPeerIds, ["peer-maya", "peer-alex"])
        XCTAssertEqual(capAttempt.rejected.count, 1)
        XCTAssertEqual(capAttempt.rejected.first?.peerId, "peer-sam")
        XCTAssertEqual(capAttempt.rejected.first?.reason, "vip_cap_exceeded")

        // Removing one frees a slot for peer-sam and updates live ring breakthrough gate.
        _ = toggleQuietTimeExceptionPeer(store: store, peerId: "peer-maya", trustedPeerIds: trustedIds)
        _ = toggleQuietTimeExceptionPeer(store: store, peerId: "peer-sam", trustedPeerIds: trustedIds)
        XCTAssertEqual(store.vipPeerIds, ["peer-alex", "peer-sam"])

        store.startSession(customDurationMs: SanctuaryQuickDuration.minutes15.durationMs, nowMs: sandbox.clockMs)
        let activeNow = sandbox.clockMs + 1_000
        XCTAssertTrue(store.sanctuaryGate.allowsIncomingRing(from: "peer-alex", nowMs: activeNow))
        XCTAssertTrue(store.sanctuaryGate.allowsIncomingRing(from: "peer-sam", nowMs: activeNow))
        XCTAssertFalse(store.sanctuaryGate.allowsIncomingRing(from: "peer-maya", nowMs: activeNow))
        XCTAssertFalse(store.sanctuaryGate.allowsIncomingRing(from: "peer-stranger", nowMs: activeNow))
    }

    func testSanctuaryAndExceptionsCardHostCleanlyWithNonDefaultMirrorIdentity() throws {
        let sandbox = try makeSandbox()
        defer { sandbox.cleanup() }
        let store = sandbox.store
        let catalog = sandbox.mirrorVault.currentCatalog()
        let nonFoxSpecies = try XCTUnwrap(catalog.species.keys.sorted().first { $0 != "red_fox" })
        try sandbox.mirrorVault.saveActiveIdentity(
            MirrorIdentityDescriptor(revision: 1, speciesId: nonFoxSpecies)
        )
        XCTAssertEqual(sandbox.mirrorVault.currentOrRandomIdentity().speciesId, nonFoxSpecies)

        let contacts = [
            MeBotContact(id: "peer-maya", displayName: "Maya", handle: "maya", trusted: true),
            MeBotContact(id: "peer-alex", displayName: "Alex", handle: "alex", trusted: true),
            MeBotContact(id: "peer-sam", displayName: "Sam", handle: "sam", trusted: true)
        ]
        let colors = MeSpaceAppTheme.guavaCream.resolveColors(sanctuaryDesaturated: false)

        for size in [CGSize(width: 375, height: 812), CGSize(width: 390, height: 844)] {
            // Idle sanctuary stage (both standalone view & App-layer host with real Mirror avatar).
            assertHostsCleanly(
                AloneTimeSanctuaryView(
                    store: store,
                    theme: .guavaCream,
                    trustedContacts: contacts
                ),
                size: size
            )
            assertHostsCleanly(
                AloneTimeSanctuaryHostView(
                    store: store,
                    theme: .guavaCream,
                    mirrorVault: sandbox.mirrorVault
                ),
                size: size
            )

            // Active sanctuary stage.
            store.startSession(customDurationMs: SanctuaryQuickDuration.minutes15.durationMs, nowMs: sandbox.clockMs)
            assertHostsCleanly(
                AloneTimeSanctuaryHostView(
                    store: store,
                    theme: .guavaCream,
                    mirrorVault: sandbox.mirrorVault
                ),
                size: size
            )

            // Re-entry reflection stage.
            store.advanceClock(nowMs: sandbox.clockMs + 15 * 60_000)
            XCTAssertEqual(store.sessionState.phase, .reEntryReflection)
            assertHostsCleanly(
                AloneTimeSanctuaryHostView(
                    store: store,
                    theme: .guavaCream,
                    mirrorVault: sandbox.mirrorVault
                ),
                size: size
            )

            var forwarded: String?
            store.completeReflectionAndSaveUnwindNote(
                "Quiet evening walk",
                nowMs: sandbox.clockMs + 15 * 60_000 + 2_000,
                onForwardNoteToMe: { forwarded = $0 }
            )
            XCTAssertEqual(forwarded, "Quiet evening walk")
            XCTAssertEqual(store.sessionState.phase, .inactive)

            // Floor -2 exceptions card (empty + populated).
            assertHostsCleanly(
                QuietTimeExceptionsCardView(store: store, trustedContacts: [], colors: colors),
                size: CGSize(width: size.width - 36, height: 220)
            )
            assertHostsCleanly(
                QuietTimeExceptionsCardView(store: store, trustedContacts: contacts, colors: colors),
                size: CGSize(width: size.width - 36, height: 220)
            )
        }

        // Verify Floor -2 mounts the card without crashing.
        let coordinator = SpatialShellCoordinator(
            meStore: MeSpaceStore(baseDirectory: sandbox.root, defaults: sandbox.defaults),
            aloneTimeStore: store,
            mirrorVault: sandbox.mirrorVault,
            broadcastsStore: BroadcastsLocalStore(
                baseDirectory: sandbox.root,
                defaults: sandbox.defaults,
                selfUserId: "self-step8",
                selfDisplayName: "Arjun"
            ),
            initialAuthTier: .fullAccount
        )
        coordinator.jumpToRoutineAndSounds()
        assertHostsCleanly(
            SpatialUndergroundRoutineFloorView(coordinator: coordinator, chat: nil)
                .environment(AppState(defaults: sandbox.defaults)),
            size: CGSize(width: 390, height: 844)
        )
    }

    func testDarkTwilightAndDuskSurfacesPreferWhiteStatusBarText() throws {
        // Daylight zenith stays light; Dawn, Golden Hour (5:17 PM), and Twilight require white status bar text.
        XCTAssertFalse(ParticipantChatHorizonPolicy.prefersLightStatusBarText(zenithArgb: 0xFFD7_E5E3))
        XCTAssertTrue(ParticipantChatHorizonPolicy.prefersLightStatusBarText(zenithArgb: 0xFF6B_5978))
        XCTAssertTrue(ParticipantChatHorizonPolicy.prefersLightStatusBarText(zenithArgb: 0xFF8C_5368))
        XCTAssertTrue(ParticipantChatHorizonPolicy.prefersLightStatusBarText(zenithArgb: 0xFF28_1F31))

        let base = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let sanctuaryPath = base.appendingPathComponent("Vipi/AloneTime/AloneTimeSanctuaryView.swift")
        if FileManager.default.fileExists(atPath: sanctuaryPath.path) {
            let src = try String(contentsOf: sanctuaryPath, encoding: .utf8)
            XCTAssertTrue(src.contains(".preferredColorScheme(.dark)"))
        }
        let floor1Path = base.appendingPathComponent("Vipi/Broadcasts/Floor1BroadcastsView.swift")
        if FileManager.default.fileExists(atPath: floor1Path.path) {
            let src = try String(contentsOf: floor1Path, encoding: .utf8)
            XCTAssertTrue(src.contains("prefersLightStatusBarText("))
            XCTAssertTrue(src.contains(".toolbarColorScheme(isDarkSky ? .dark : nil, for: .navigationBar)"))
            XCTAssertTrue(src.contains(".preferredColorScheme(isDarkSky ? .dark : nil)"))
        }
        let bannerPath = base.appendingPathComponent("Vipi/Broadcasts/ParticipantChatHorizonBannerView.swift")
        if FileManager.default.fileExists(atPath: bannerPath.path) {
            let src = try String(contentsOf: bannerPath, encoding: .utf8)
            XCTAssertTrue(src.contains("prefersLightStatusBarText("))
            XCTAssertTrue(src.contains(".toolbarColorScheme(isDarkSky ? .dark : nil, for: .navigationBar)"))
        }
    }

    func testRootStatusBarPolarityTogglesForAloneTimeAndDarkFloor1AndRestoresOnExit() throws {
        let sandbox = try makeSandbox()
        defer { sandbox.cleanup() }
        let coordinator = SpatialShellCoordinator(
            meStore: MeSpaceStore(baseDirectory: sandbox.root, defaults: sandbox.defaults),
            aloneTimeStore: sandbox.store,
            mirrorVault: sandbox.mirrorVault,
            broadcastsStore: BroadcastsLocalStore(
                baseDirectory: sandbox.root,
                defaults: sandbox.defaults,
                selfUserId: "self-step8",
                selfDisplayName: "Arjun"
            ),
            initialAuthTier: .fullAccount
        )

        XCTAssertFalse(coordinator.forcesDarkStatusBar)

        // Alone Time forces root dark status bar immediately and restores on exit.
        coordinator.openMinus1SideRoom(.trailingAloneTime)
        XCTAssertTrue(coordinator.forcesDarkStatusBar)
        coordinator.returnToCenterMe()
        XCTAssertFalse(coordinator.forcesDarkStatusBar)

        // Horizontal swipe into/out of Alone Time mirrors the same polarity.
        XCTAssertEqual(coordinator.stepMinus1Horizontal(dxPt: -120, isRtl: false), .trailingAloneTime)
        XCTAssertTrue(coordinator.forcesDarkStatusBar)
        XCTAssertEqual(coordinator.stepMinus1Horizontal(dxPt: 120, isRtl: false), .centerMe)
        XCTAssertFalse(coordinator.forcesDarkStatusBar)

        // Floor +1 follows sky polarity and clears cleanly when leaving Floor +1.
        XCTAssertTrue(coordinator.openBroadcasts())
        XCTAssertFalse(coordinator.forcesDarkStatusBar)
        coordinator.setDarkStatusBar(true, for: .floor1Broadcasts)
        XCTAssertTrue(coordinator.forcesDarkStatusBar)
        coordinator.setDarkStatusBar(false, for: .floor1Broadcasts)
        XCTAssertFalse(coordinator.forcesDarkStatusBar)
        coordinator.setDarkStatusBar(true, for: .floor1Broadcasts)
        coordinator.stepDownFromBroadcasts()
        XCTAssertFalse(coordinator.forcesDarkStatusBar)

        // Overlapping transition: late Floor +1 disappear does not clobber active Alone Time.
        coordinator.openMinus1SideRoom(.trailingAloneTime)
        coordinator.setDarkStatusBar(true, for: .floor1Broadcasts)
        XCTAssertTrue(coordinator.forcesDarkStatusBar)
        coordinator.setDarkStatusBar(false, for: .floor1Broadcasts)
        XCTAssertTrue(coordinator.forcesDarkStatusBar)
        coordinator.resetForSignOutOrErasure(baseDirectory: sandbox.root, defaults: sandbox.defaults)
        XCTAssertFalse(coordinator.forcesDarkStatusBar)

        // Root UIWindow bridge sets .dark only while forced and restores cleanly to .unspecified.
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 375, height: 667))
        let rootVC = UIViewController()
        window.rootViewController = rootVC
        window.addSubview(rootVC.view)
        let bridge = RootWindowStatusBarStyleBridge.BridgeView()
        rootVC.view.addSubview(bridge)
        XCTAssertTrue(bridge.window === window)
        XCTAssertEqual(window.overrideUserInterfaceStyle, .unspecified)
        bridge.targetStyle = .dark
        bridge.applyIfNeeded()
        XCTAssertEqual(window.overrideUserInterfaceStyle, .dark)
        XCTAssertEqual(rootVC.traitCollection.userInterfaceStyle, .dark)
        bridge.targetStyle = .unspecified
        bridge.applyIfNeeded()
        XCTAssertEqual(window.overrideUserInterfaceStyle, .unspecified)
    }
}
