import Foundation
import VipiCore
import XCTest
@testable import Vipi

/// Hardware-ready verification for Floor `-1` (`MeSpaceStore`, `AloneTimeLocalStore`,
/// `UniversalOmnibarModel`) persistence, iCloud backup exclusion (`isExcludedFromBackup == true`),
/// 15-step `MeBotEngine` Undo, `AloneTime` VIP cap + 30m anti-nag cooldown + `Moments Kept` ledger,
/// and zero-residue account deletion wipe.
final class FloorMinus1HardwareTests: XCTestCase {
    private let sampleContacts: [MeBotContact] = [
        MeBotContact(id: "peer-maya", displayName: "Maya Chen", handle: "maya_c", trusted: true),
        MeBotContact(id: "peer-alex", displayName: "Alex Rivera", handle: "alex_r", trusted: true),
        MeBotContact(id: "peer-sam", displayName: "Samira Patel", handle: "samira_p", trusted: true),
        MeBotContact(id: "peer-guest", displayName: "Guest User", handle: "guest_99", trusted: false)
    ]

    @MainActor
    private func withIsolatedSandbox(_ body: (URL, UserDefaults) throws -> Void) throws {
        let uniqueId = UUID().uuidString
        let tempRootURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-floor-minus1-\(uniqueId)", isDirectory: true)
        try FileManager.default.createDirectory(
            at: tempRootURL,
            withIntermediateDirectories: true
        )
        let suiteName = "co.fallsoft.vipi.tests.floor-minus1.\(uniqueId)"
        let isolatedDefaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            isolatedDefaults.removePersistentDomain(forName: suiteName)
            if FileManager.default.fileExists(atPath: tempRootURL.path) {
                try? FileManager.default.removeItem(at: tempRootURL)
            }
        }
        try body(tempRootURL, isolatedDefaults)
    }

    @MainActor
    func testMeSpaceStorePersistenceBackupExclusionNarrativeGuardAnd15StepUndo() throws {
        try withIsolatedSandbox { tempRootURL, isolatedDefaults in
            var nowMs: Int64 = 1_760_000_000_000
            let store = MeSpaceStore(
                baseDirectory: tempRootURL,
                defaults: isolatedDefaults,
                knownLanguage: "en",
                targetLanguage: "ja",
                initialContacts: sampleContacts,
                clockMs: { nowMs }
            )

            XCTAssertEqual(store.resolveChrome("composer"), "メモを書くかVipiを調整…")
            store.setHoldingToReveal(true)
            XCTAssertEqual(store.resolveChrome("composer"), "Write a note or adjust Vipi…")
            store.setHoldingToReveal(false)

            let narrativeResult = store.processTurn(
                "couldn't sleep 11 to 7 last night after a warm espresso #tokyo @maya_c",
                nowMs: nowMs
            )
            XCTAssertEqual(narrativeResult?.intent, .journalCapture)
            XCTAssertEqual(narrativeResult?.narrativeCaptured, true)
            let shortThemeNarrative = store.processTurn(
                "yesterday theme was warm espresso",
                nowMs: nowMs + 200
            )
            XCTAssertEqual(shortThemeNarrative?.intent, .journalCapture)
            XCTAssertEqual(shortThemeNarrative?.narrativeCaptured, true)
            XCTAssertEqual(store.activeTheme, .guavaCream)
            XCTAssertTrue(store.vaultState.routineWindows.isEmpty)
            XCTAssertEqual(store.undoDepth, 0)
            XCTAssertEqual(store.timeline.count, 2)
            XCTAssertTrue(store.timeline[0].protectedLiterals.contains("#tokyo"))
            XCTAssertTrue(store.timeline[0].protectedLiterals.contains("@maya_c"))

            nowMs += 1_000
            let downtimeResult = store.processTurn("set downtime 22:00 to 07:00", nowMs: nowMs)
            XCTAssertEqual(downtimeResult?.intent, .setRoutineWindow)
            XCTAssertEqual(store.vaultState.routineWindows[.downtime]?.startMin, 22 * 60)
            XCTAssertEqual(store.undoDepth, 1)

            for step in 1...17 {
                nowMs += 1_000
                let clResult = store.submitChecklist(["Task \(step)A", "Task \(step)B"], nowMs: nowMs)
                XCTAssertEqual(clResult?.intent, .createChecklist)
            }
            XCTAssertEqual(store.undoDepth, MeBotEngine.maxUndoSteps)
            XCTAssertEqual(store.undoDepth, 15)

            let dirValues = try store.stateDirectoryURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
            let fileValues = try store.stateFileURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
            XCTAssertEqual(dirValues.isExcludedFromBackup, true)
            XCTAssertEqual(fileValues.isExcludedFromBackup, true)

            store.selectTheme(.warmEspresso, nowMs: nowMs + 500)
            XCTAssertEqual(store.activeTheme, .warmEspresso)
            _ = store.processTurn("switch theme to cedar dusk", nowMs: nowMs + 900)
            XCTAssertEqual(store.activeTheme, .cedarDusk)

            let reloaded = MeSpaceStore(
                baseDirectory: tempRootURL,
                defaults: isolatedDefaults,
                knownLanguage: "en",
                targetLanguage: "ja",
                initialContacts: sampleContacts,
                clockMs: { nowMs }
            )
            XCTAssertEqual(reloaded.activeTheme, .cedarDusk)
            XCTAssertEqual(reloaded.vaultState.checklists.count, 17)
            XCTAssertEqual(reloaded.vaultState.routineWindows[.downtime]?.startMin, 22 * 60)

            for expectedRemaining in stride(from: 14, through: 0, by: -1) {
                nowMs += 500
                let undoRes = store.undoLast(nowMs: nowMs)
                XCTAssertEqual(undoRes.intent, .undoLast)
                XCTAssertEqual(store.undoDepth, expectedRemaining)
            }
            XCTAssertEqual(store.vaultState.checklists.count, 2)

            MeSpaceStore.wipeAllLocalData(baseDirectory: tempRootURL, defaults: isolatedDefaults)
            XCTAssertFalse(FileManager.default.fileExists(atPath: store.stateDirectoryURL.path))
            XCTAssertNil(isolatedDefaults.string(forKey: MeSpaceStore.activeThemeDefaultsKey))
            XCTAssertEqual(store.activeTheme, .guavaCream)
            XCTAssertTrue(store.timeline.isEmpty)
            XCTAssertTrue(store.vaultState.checklists.isEmpty)
        }
    }

    @MainActor
    func testAloneTimeLocalStoreVipCapCooldownLedgerBackupExclusionAndErasure() throws {
        try withIsolatedSandbox { tempRootURL, isolatedDefaults in
            var nowMs: Int64 = 1_760_040_000_000
            let utc = try XCTUnwrap(TimeZone(secondsFromGMT: 0))
            let store = AloneTimeLocalStore(
                baseDirectory: tempRootURL,
                defaults: isolatedDefaults,
                selfPeerId: "self-user",
                timeZoneProvider: { utc },
                clockMs: { nowMs }
            )

            XCTAssertEqual(
                AloneTimeDurationPreset.minutes25.resolveDurationMs(nowMs: nowMs, timeZone: utc),
                25 * 60_000
            )
            XCTAssertEqual(
                AloneTimeDurationPreset.minutes45.resolveDurationMs(nowMs: nowMs, timeZone: utc),
                45 * 60_000
            )
            XCTAssertEqual(
                AloneTimeDurationPreset.minutes90.resolveDurationMs(nowMs: nowMs, timeZone: utc),
                90 * 60_000
            )
            XCTAssertEqual(
                AloneTimeDurationPreset.untilMorning.resolveDurationMs(nowMs: nowMs, timeZone: utc),
                11 * 3_600_000
            )

            let vipValidation = store.configureVipPeers([
                AloneTimeVipCandidate(peerId: "self-user", trust: EtiquetteTrustContext(isTrusted: true)),
                AloneTimeVipCandidate(
                    peerId: "peer-guest",
                    trust: EtiquetteTrustContext(isTrusted: false, isGuest: true)
                ),
                AloneTimeVipCandidate(peerId: "peer-maya", trust: EtiquetteTrustContext(isTrusted: true)),
                AloneTimeVipCandidate(peerId: "peer-alex", trust: EtiquetteTrustContext(isTrusted: true)),
                AloneTimeVipCandidate(peerId: "peer-sam", trust: EtiquetteTrustContext(isTrusted: true))
            ])
            XCTAssertEqual(vipValidation.acceptedPeerIds, ["peer-maya", "peer-alex"])
            XCTAssertEqual(store.vipPeerIds, ["peer-maya", "peer-alex"])
            XCTAssertTrue(
                vipValidation.rejected.contains {
                    $0.peerId == "peer-sam" && $0.reason == "vip_cap_exceeded"
                }
            )

            let started = store.startSession(preset: .minutes45, nowMs: nowMs)
            XCTAssertEqual(started.phase, .active)

            let dirValues = try store.storeDirectoryURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
            let sessionFileValues = try store.fileURL(forVaultKind: "alone-time-session")
                .resourceValues(forKeys: [.isExcludedFromBackupKey])
            XCTAssertEqual(dirValues.isExcludedFromBackup, true)
            XCTAssertEqual(sessionFileValues.isExcludedFromBackup, true)

            nowMs += 2 * 60_000
            let exited = store.earlyExitOneTap(nowMs: nowMs)
            XCTAssertEqual(exited.phase, .cooldown)
            XCTAssertEqual(store.remainingCooldownMinutes(nowMs: nowMs), 30)
            XCTAssertEqual(store.momentsLedger.quietWindowsKept, 0)

            nowMs += 5 * 60_000
            store.startSession(preset: .minutes25, nowMs: nowMs)
            store.recordShelfOffRampEnjoyed(.offlineHobby, nowMs: nowMs + 30_000)
            nowMs += 25 * 60_000
            store.advanceClock(nowMs: nowMs)
            XCTAssertEqual(store.sessionState.phase, .reEntryReflection)
            XCTAssertEqual(store.momentsLedger.quietWindowsKept, 1)
            XCTAssertEqual(store.momentsLedger.offlineHobbiesEnjoyed, 1)

            var capturedUnwind: String?
            store.completeReflectionAndSaveUnwindNote(
                "Quiet evening tea",
                nowMs: nowMs + 2_000,
                onForwardNoteToMe: { capturedUnwind = $0 }
            )
            XCTAssertEqual(capturedUnwind, "Quiet evening tea")
            XCTAssertEqual(store.sessionState.phase, .inactive)
            XCTAssertEqual(store.momentsLedger.unwindJournalNotesSaved, 1)

            let reloaded = AloneTimeLocalStore(
                baseDirectory: tempRootURL,
                defaults: isolatedDefaults,
                selfPeerId: "self-user",
                timeZoneProvider: { utc },
                clockMs: { nowMs }
            )
            XCTAssertEqual(reloaded.vipPeerIds, ["peer-maya", "peer-alex"])
            XCTAssertEqual(reloaded.momentsLedger.quietWindowsKept, 1)
            XCTAssertEqual(reloaded.momentsLedger.unwindJournalNotesSaved, 1)

            for key in AloneTimeConstants.appGroupSnapshotKeys {
                isolatedDefaults.set("active", forKey: key)
            }
            AloneTimeLocalStore.wipeAllLocalData(baseDirectory: tempRootURL, defaults: isolatedDefaults)
            XCTAssertFalse(FileManager.default.fileExists(atPath: store.storeDirectoryURL.path))
            for key in AloneTimeConstants.appGroupSnapshotKeys {
                XCTAssertNil(isolatedDefaults.object(forKey: key))
            }
            XCTAssertTrue(reloaded.vipPeerIds.isEmpty)
            XCTAssertEqual(reloaded.momentsLedger, .empty)
        }
    }

    @MainActor
    func testUniversalOmnibarRoutingAndCapabilityAtlasFiltering() {
        let engine = MeBotEngine(
            knownLanguage: "en",
            targetLanguage: "es",
            initialContacts: sampleContacts
        )
        let model = UniversalOmnibarModel(meEngineProvider: { engine })

        model.updateQuery("@alex_r")
        XCTAssertEqual(model.routeDecision.kind, .filterOrOpenPeer)
        XCTAssertEqual(model.routeDecision.matchedPeerId, "peer-alex")

        model.updateQuery("set downtime 23:00 to 07:00")
        XCTAssertEqual(model.routeDecision.kind, .routeMeCommand)
        XCTAssertEqual(model.routeDecision.meIntent, .setRoutineWindow)

        model.updateQuery("wayfind station")
        XCTAssertEqual(model.routeDecision.kind, .routeWayfinder)
        XCTAssertFalse(model.routeDecision.isE2eeSurface)

        model.tapOpenAtlas()
        XCTAssertTrue(model.isAtlasOpen)
        XCTAssertEqual(model.filteredDestinations().count, 9)

        model.updateAtlasFilter("mirror")
        XCTAssertEqual(model.filteredDestinations(), [.mirror])
        model.dismissAtlas()
        XCTAssertFalse(model.isAtlasOpen)
    }
}
