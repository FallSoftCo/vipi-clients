import CryptoKit
import Foundation
import VipiCore
import XCTest

@testable import Vipi

final class Wave2BUxTests: XCTestCase {
    // MARK: - AloneTimeSanctuaryGate & VIP Breakthrough

    func testSanctuaryGateBlocksNonVipAllowsVipAndAutoExpires() {
        let nowMs: Int64 = 1_760_040_000_000
        let vip = "peer-vip-1"
        let nonVip = "peer-other-2"

        XCTAssertTrue(AloneTimeSanctuaryGate.inactive.allowsIncomingRing(from: nonVip, nowMs: nowMs))

        let activeGate = AloneTimeSanctuaryGate(
            isActive: true,
            vipPeerIds: [vip],
            expiresAtMs: nowMs + 60_000
        )
        XCTAssertFalse(activeGate.allowsIncomingRing(from: nonVip, nowMs: nowMs))
        XCTAssertFalse(activeGate.allowsIncomingRing(from: "", nowMs: nowMs))
        XCTAssertTrue(activeGate.allowsIncomingRing(from: vip, nowMs: nowMs))
        XCTAssertTrue(activeGate.allowsIncomingRing(from: "  PEER-VIP-1  ", nowMs: nowMs))

        // Auto-expires once clock reaches expiresAtMs.
        XCTAssertTrue(activeGate.allowsIncomingRing(from: nonVip, nowMs: nowMs + 60_000))
        XCTAssertTrue(activeGate.allowsIncomingRing(from: nonVip, nowMs: nowMs + 120_000))
    }

    @MainActor
    func testAloneTimeLocalStorePersistsSanctuaryGateAndErasesOnWipe() throws {
        let suiteName = "co.fallsoft.vipi.test.wave2b.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-wave2b-\(UUID().uuidString)", isDirectory: true)
        let groupRoot = tempRoot.appendingPathComponent("AppGroup", isDirectory: true)
        defer {
            defaults.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: tempRoot)
        }

        var nowMs: Int64 = 1_760_050_000_000
        let store = AloneTimeLocalStore(
            baseDirectory: tempRoot,
            defaults: defaults,
            selfPeerId: "self-wave2b",
            sharedGroupRoot: groupRoot,
            clockMs: { nowMs }
        )
        store.configureVipPeers([
            AloneTimeVipCandidate(peerId: "peer-vip", trust: EtiquetteTrustContext(isTrusted: true))
        ])

        XCTAssertFalse(store.sanctuaryGate.isActive)
        XCTAssertEqual(SanctuaryQuickDuration.minutes5.durationMs, 5 * 60_000)
        XCTAssertEqual(SanctuaryQuickDuration.minutes15.durationMs, 15 * 60_000)
        XCTAssertEqual(SanctuaryQuickDuration.minutes30.durationMs, 30 * 60_000)
        XCTAssertEqual(SanctuaryQuickDuration.hour1.durationMs, 60 * 60_000)

        store.startSession(customDurationMs: SanctuaryQuickDuration.minutes15.durationMs, nowMs: nowMs)
        XCTAssertTrue(store.sanctuaryGate.isActive)
        XCTAssertTrue(store.sanctuaryGate.allowsIncomingRing(from: "peer-vip", nowMs: nowMs + 1_000))
        XCTAssertFalse(store.sanctuaryGate.allowsIncomingRing(from: "peer-stranger", nowMs: nowMs + 1_000))

        let persistedData = try XCTUnwrap(defaults.data(forKey: AloneTimeLocalStore.sanctuaryGateDefaultsKey))
        let decoded = try JSONDecoder().decode(AloneTimeSanctuaryGate.self, from: persistedData)
        XCTAssertEqual(decoded.isActive, true)
        XCTAssertEqual(decoded.vipPeerIds, ["peer-vip"])
        XCTAssertEqual(decoded.expiresAtMs, nowMs + 15 * 60_000)

        let mirrorURL = groupRoot.appendingPathComponent(AloneTimeLocalStore.sanctuaryGateFileName)
        let mirrorObj = try XCTUnwrap(
            JSONSerialization.jsonObject(with: Data(contentsOf: mirrorURL)) as? [String: Any]
        )
        XCTAssertEqual(mirrorObj["isActive"] as? Bool, true)
        XCTAssertEqual((mirrorObj["expiresAtMs"] as? NSNumber)?.int64Value, nowMs + 15 * 60_000)
        XCTAssertEqual(mirrorObj["vipPeerIds"] as? [String], ["peer-vip"])

        AloneTimeLocalStore.wipeAllLocalData(
            baseDirectory: tempRoot, defaults: defaults, sharedGroupRoot: groupRoot
        )
        XCTAssertNil(defaults.object(forKey: AloneTimeLocalStore.sanctuaryGateDefaultsKey))
        XCTAssertFalse(FileManager.default.fileExists(atPath: mirrorURL.path))
        XCTAssertFalse(store.sanctuaryGate.isActive)
        nowMs += 1_000
    }

    @MainActor
    func testAloneTimeFiveMinuteOverridePersistsAcrossReloadAndAutoExpires() throws {
        let suiteName = "co.fallsoft.vipi.test.wave2b.5m.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-wave2b-5m-\(UUID().uuidString)", isDirectory: true)
        let groupRoot = tempRoot.appendingPathComponent("AppGroup", isDirectory: true)
        defer {
            defaults.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: tempRoot)
        }

        var nowMs: Int64 = 1_760_060_000_000
        let first = AloneTimeLocalStore(
            baseDirectory: tempRoot,
            defaults: defaults,
            selfPeerId: "self-5m",
            sharedGroupRoot: groupRoot,
            clockMs: { nowMs }
        )
        first.startSession(customDurationMs: SanctuaryQuickDuration.minutes5.durationMs, nowMs: nowMs)
        XCTAssertTrue(first.sessionState.phase.isSanctuaryActive)
        XCTAssertEqual(first.effectiveSessionEndsAtMs, nowMs + 5 * 60_000)
        XCTAssertEqual(first.remainingSessionMinutes(nowMs: nowMs), 5)

        // Reload 2 minutes later: still active with 3 minutes remaining.
        nowMs += 2 * 60_000
        let reloaded = AloneTimeLocalStore(
            baseDirectory: tempRoot,
            defaults: defaults,
            selfPeerId: "self-5m",
            sharedGroupRoot: groupRoot,
            clockMs: { nowMs }
        )
        XCTAssertTrue(reloaded.sessionState.phase.isSanctuaryActive)
        XCTAssertEqual(reloaded.remainingSessionMinutes(nowMs: nowMs), 3)

        // Advance past 5m mark: transitions cleanly to reEntryReflection and expires at t+5m.
        nowMs += 3 * 60_000 + 500
        reloaded.advanceClock(nowMs: nowMs)
        XCTAssertEqual(reloaded.sessionState.phase, .reEntryReflection)
        XCTAssertEqual(reloaded.remainingSessionMinutes(nowMs: nowMs), 0)
        XCTAssertTrue(reloaded.sanctuaryGate.allowsIncomingRing(from: "non-vip", nowMs: nowMs))
    }

    // MARK: - 4-4-6 Breathing Cadence

    func testSanctuaryBreathPhaseFollowsExact446Cycle() {
        let inhaleStart = SanctuaryBreathPhase.evaluate(elapsedSeconds: 0.1)
        XCTAssertEqual(inhaleStart.phase, .inhale(secondsRemaining: 4))
        XCTAssertLessThan(inhaleStart.expansion, 0.05)

        let inhaleEnd = SanctuaryBreathPhase.evaluate(elapsedSeconds: 3.9)
        XCTAssertEqual(inhaleEnd.phase, .inhale(secondsRemaining: 1))
        XCTAssertGreaterThan(inhaleEnd.expansion, 0.95)

        let holdMid = SanctuaryBreathPhase.evaluate(elapsedSeconds: 6.0)
        XCTAssertEqual(holdMid.phase, .hold(secondsRemaining: 2))
        XCTAssertEqual(holdMid.expansion, 1.0, accuracy: 0.001)

        let exhaleMid = SanctuaryBreathPhase.evaluate(elapsedSeconds: 11.0)
        XCTAssertEqual(exhaleMid.phase, .exhale(secondsRemaining: 3))
        XCTAssertEqual(exhaleMid.expansion, 0.5, accuracy: 0.01)

        // Wrap-around matches cycle start cleanly.
        let wrapped = SanctuaryBreathPhase.evaluate(elapsedSeconds: 14.1)
        XCTAssertEqual(wrapped.phase, .inhale(secondsRemaining: 4))
    }

    // MARK: - CallHorizonStageMath

    func testCallHorizonStageMathClampsAndRespondsMonotonicallyToAudioLevels() {
        XCTAssertEqual(CallHorizonStageMath.clampStageFraction(0.02), CallHorizonStageMath.minFraction)
        XCTAssertEqual(CallHorizonStageMath.clampStageFraction(0.95), CallHorizonStageMath.maxFraction)
        XCTAssertEqual(CallHorizonStageMath.clampStageFraction(0.45), 0.45)

        let quiet = CallHorizonStageMath.ribbonAmplitude(level: 0.0, maxAmplitude: 40)
        let mid = CallHorizonStageMath.ribbonAmplitude(level: 0.4, maxAmplitude: 40)
        let loud = CallHorizonStageMath.ribbonAmplitude(level: 1.0, maxAmplitude: 40)
        let over = CallHorizonStageMath.ribbonAmplitude(level: 9.0, maxAmplitude: 40)
        XCTAssertLessThan(quiet, mid)
        XCTAssertLessThan(mid, loud)
        XCTAssertEqual(loud, over, accuracy: 0.001)

        let dawn = CallHorizonStageMath.skyStopRGB(minuteOfDay: 360)
        let night = CallHorizonStageMath.skyStopRGB(minuteOfDay: 1440)
        XCTAssertNotEqual(dawn.top.0, night.top.0)
    }

    // MARK: - WalkieAudioRules

    func testWalkieAudioRulesValidationAndClamping() {
        XCTAssertFalse(WalkieAudioRules.shouldCommit(durationMs: 0))
        XCTAssertFalse(WalkieAudioRules.shouldCommit(durationMs: 349))
        XCTAssertTrue(WalkieAudioRules.shouldCommit(durationMs: 350))
        XCTAssertTrue(WalkieAudioRules.shouldCommit(durationMs: 12_000))

        XCTAssertEqual(WalkieAudioRules.clampMeterLevel(.nan), 0)
        XCTAssertEqual(WalkieAudioRules.clampMeterLevel(.infinity), 0)
        XCTAssertEqual(WalkieAudioRules.clampMeterLevel(-0.5), 0)
        XCTAssertEqual(WalkieAudioRules.clampMeterLevel(0.65), 0.65, accuracy: 0.0001)
        XCTAssertEqual(WalkieAudioRules.clampMeterLevel(2.5), 1.0)

        let peerId = UUID()
        XCTAssertEqual(
            WalkieAudioRules.resolveDisplayLabel(for: .direct(peerId), peerName: "Maya", groupTitle: "Crew"),
            "Maya"
        )
        XCTAssertEqual(
            WalkieAudioRules.resolveDisplayLabel(for: .group(peerId), peerName: "Maya", groupTitle: "Crew"),
            "Crew"
        )
    }

    // MARK: - BroadcastVoicePostcardPlayer Persistence & Real SHA-256

    @MainActor
    func testBroadcastVoicePostcardPersistsBytesAndComputesRealSha256() throws {
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-voice-postcard-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tempRoot) }
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)

        let payload = Data("real-encoded-audio-fixture-bytes".utf8)
        let sourceURL = tempRoot.appendingPathComponent("sample.m4a")
        try payload.write(to: sourceURL)
        let expectedSha = SHA256.hash(data: payload).map { String(format: "%02x", $0) }.joined()
        let blobId = UUID().uuidString.lowercased()

        let actualSha = try BroadcastVoicePostcardPlayer.persistPlayableCopy(
            from: sourceURL,
            mediaBlobId: blobId,
            baseDirectory: tempRoot
        )
        XCTAssertEqual(actualSha, expectedSha)
        XCTAssertNotEqual(actualSha, String(repeating: "0", count: 64))

        let cachedURL = try XCTUnwrap(
            BroadcastVoicePostcardPlayer.cachedAudioURL(forMediaBlobId: blobId, baseDirectory: tempRoot)
        )
        XCTAssertEqual(try Data(contentsOf: cachedURL), payload)
        let resourceValues = try cachedURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(resourceValues.isExcludedFromBackup, true)
    }
}
