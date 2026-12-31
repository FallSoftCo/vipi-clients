import CryptoKit
import Foundation
import UserNotifications
import VipiCore
import XCTest
import os
@testable import Vipi

final class CustomSoundsHardwareTests: XCTestCase {
    private final class StubReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        func requestAuthorization() async throws -> Bool { true }
        func requestAlertAndSoundAuthorization() async throws -> Bool { true }
        func authorizationStatus() async -> UNAuthorizationStatus { .authorized }
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    private final class StubDeferredAlertCenter: DeferredAlertNotificationCenter, @unchecked Sendable {
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    private final class StubPronunciationStore: PronunciationStorage {
        func resetForAccountDeletion() {}
        func clearTransientCache() {}
    }

    private final class NotFoundURLProtocol: URLProtocol, @unchecked Sendable {
        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            let response = HTTPURLResponse(
                url: request.url ?? NotificationServiceProcessor.defaultEndpoint,
                statusCode: 404,
                httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": "application/json"]
            )!
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: Data("{}".utf8))
            client?.urlProtocolDidFinishLoading(self)
        }

        override func stopLoading() {}
    }

    private func makeVault() throws -> (vault: MessageVault, account: UUID, root: URL) {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("custom-sounds-hw-\(UUID().uuidString.lowercased())")
        let vault = try MessageVault(account: account, directory: root)
        addTeardownBlock {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return (vault, account, root)
    }

    private func makeDualSoundDirectories() throws -> (appDir: URL, groupDir: URL) {
        let base = FileManager.default.temporaryDirectory
            .appendingPathComponent("custom-sounds-cache-\(UUID().uuidString.lowercased())")
        let appDir = base.appendingPathComponent("AppLibrary/Sounds", isDirectory: true)
        let groupDir = base.appendingPathComponent("AppGroup/Library/Sounds", isDirectory: true)
        try FileManager.default.createDirectory(at: appDir, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: groupDir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: base) }
        return (appDir, groupDir)
    }

    // MARK: - 1. Real `.caf` Synthesis, Normalization & `AVAudioFile` Decode

    func testBuiltInPresetsSynthesizeNormalizedCafAndRoundTripDecode() throws {
        XCTAssertEqual(CustomSoundPreset.allCases.count, 4)
        for preset in CustomSoundPreset.allCases {
            let encoded = try CustomSoundAudioCodec.synthesizePresetCaf(preset)
            XCTAssertEqual(encoded.preset, preset)
            XCTAssertEqual(encoded.sampleRateHz, CustomSoundAudioCodec.targetSampleRateHz)
            XCTAssertGreaterThanOrEqual(encoded.durationMs, CustomSoundsPolicy.minDurationMs)
            XCTAssertLessThanOrEqual(encoded.durationMs, CustomSoundsPolicy.maxDurationMs)
            XCTAssertLessThanOrEqual(encoded.byteLength, CustomSoundsPolicy.maxPayloadBytes)
            XCTAssertEqual(encoded.byteLength, Int64(encoded.cafData.count))
            XCTAssertTrue(CustomSoundsCore.isValidLowercaseSha256(encoded.sha256))

            // Verify real CAF v1 magic header (`caff\x00\x01`).
            XCTAssertGreaterThanOrEqual(encoded.cafData.count, 8)
            XCTAssertEqual(String(decoding: encoded.cafData.prefix(4), as: UTF8.self), "caff")
            XCTAssertEqual(encoded.cafData[4], 0)
            XCTAssertEqual(encoded.cafData[5], 1)
            let container = CustomSoundsCore.validateSoundContainer(
                filename: "\(preset.rawValue).caf",
                declaredMime: "audio/x-caf",
                headerBytes: encoded.cafData.prefix(64),
                byteLength: encoded.byteLength,
                durationMs: encoded.durationMs
            )
            XCTAssertTrue(container.valid, "Preset \(preset.rawValue) failed container check")

            // Verify DSP mastering targets on normalized output.
            XCTAssertEqual(encoded.normalized.outputLoudnessLufs, CustomSoundsPolicy.targetLoudnessLufs, accuracy: 1.5)
            XCTAssertLessThanOrEqual(encoded.normalized.outputTruePeakLinear, CustomSoundsPolicy.maxLinearPeak + 1e-4)
            XCTAssertLessThanOrEqual(
                encoded.normalized.outputTruePeakDbtp,
                CustomSoundsPolicy.truePeakCeilingDbtp + 0.05
            )
            XCTAssertEqual(encoded.normalized.fadeInSamples, 1_200)
            XCTAssertEqual(encoded.normalized.outputSamples.first, 0.0)

            // Round-trip decode real `.caf` bytes through `AVAudioFile` and re-measure DSP invariants.
            let decoded = try CustomSoundAudioCodec.decodeCafDataToMonoSamples(encoded.cafData)
            XCTAssertEqual(decoded.sampleRateHz, CustomSoundAudioCodec.targetSampleRateHz)
            XCTAssertLessThanOrEqual(decoded.durationMs, CustomSoundsPolicy.maxDurationMs)
            XCTAssertEqual(decoded.samples.first, 0.0)
            let decodedLufs = CustomSoundAudioNormalizer.measureLoudnessLufs(
                samples: decoded.samples,
                sampleRateHz: decoded.sampleRateHz
            )
            let decodedPeak = CustomSoundAudioNormalizer.measureTruePeak(samples: decoded.samples)
            XCTAssertEqual(decodedLufs, CustomSoundsPolicy.targetLoudnessLufs, accuracy: 1.5)
            XCTAssertLessThanOrEqual(decodedPeak, CustomSoundsPolicy.maxLinearPeak + 0.002)

            // Verify 50ms fade-in attenuates the opening 10ms by > 20 dB relative to clip body.
            let tenMsCount = (decoded.sampleRateHz * 10) / 1_000
            let openingRms = sqrt(
                decoded.samples.prefix(tenMsCount).map { Double($0) * Double($0) }.reduce(0, +) / Double(tenMsCount)
            )
            let bodySlice = decoded.samples.dropFirst(1_200).prefix(min(6_000, max(1, decoded.samples.count - 1_200)))
            let bodyRms = sqrt(
                bodySlice.map { Double($0) * Double($0) }.reduce(0, +) / Double(max(1, bodySlice.count))
            )
            XCTAssertGreaterThan(bodyRms, 0)
            let attenuationDb = 20.0 * log10(max(1e-9, openingRms) / bodyRms)
            XCTAssertLessThan(attenuationDb, -20.0, "Preset \(preset.rawValue) opening 10ms must attenuate > 20 dB")
        }
    }

    func testJumpScareTransientMasteringSilenceRejectionAndTrimCap() throws {
        // 1. Jump-scare 0 dBFS transient at t=0 must be smoothly faded in and true-peak capped.
        let sr = CustomSoundAudioCodec.targetSampleRateHz
        var blast = [Float](repeating: 0, count: sr)
        for idx in 0..<sr {
            blast[idx] = (idx % 48 < 24) ? 1.0 : -1.0
        }
        let mastered = try CustomSoundAudioCodec.normalizeAndEncodeCaf(samples: blast, sampleRateHz: sr)
        XCTAssertEqual(mastered.normalized.outputSamples.first, 0.0)
        XCTAssertLessThanOrEqual(mastered.normalized.outputTruePeakLinear, CustomSoundsPolicy.maxLinearPeak + 1e-4)
        XCTAssertLessThanOrEqual(mastered.normalized.outputLoudnessLufs, -15.5)

        // 2. Pure silence is rejected with `.tooQuiet`.
        let silence = [Float](repeating: 0, count: sr / 2)
        XCTAssertThrowsError(try CustomSoundAudioCodec.normalizeAndEncodeCaf(samples: silence, sampleRateHz: sr)) {
            err in
            XCTAssertEqual(err as? CustomSoundAudioError, .tooQuiet)
        }

        // 3. Trimming a 7.0s audio source deterministically caps output at <= 5.0s and <= 256 KiB.
        var longTone = [Float](repeating: 0, count: sr * 7)
        for idx in 0..<longTone.count {
            longTone[idx] = Float(0.25 * sin(2.0 * .pi * 523.25 * Double(idx) / Double(sr)))
        }
        let longData = try CustomSoundAudioCodec.writeLinearPcmCaf(samples: longTone, sampleRateHz: sr)
        let sourceURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("long-trim-\(UUID().uuidString.lowercased()).caf")
        try longData.write(to: sourceURL, options: .atomic)
        defer { try? FileManager.default.removeItem(at: sourceURL) }

        let trimmed = try CustomSoundAudioCodec.trimAndNormalize(
            sourceURL: sourceURL,
            trimStartSeconds: 0.5,
            trimEndSeconds: 7.0
        )
        XCTAssertLessThanOrEqual(trimmed.durationMs, CustomSoundsPolicy.maxDurationMs)
        XCTAssertLessThanOrEqual(trimmed.byteLength, CustomSoundsPolicy.maxPayloadBytes)
    }

    // MARK: - 2. Dual-Container Write, `0o600`, Backup Exclusion, LRU Eviction & Tamper Rejection

    func testDualContainerWritePermissionsLruEvictionAndTamperRejection() throws {
        let (appDir, groupDir) = try makeDualSoundDirectories()
        let dirs = [appDir, groupDir]
        let chime = try CustomSoundAudioCodec.synthesizePresetCaf(.chime)
        let peerID = UUID().uuidString.lowercased()

        let cached = try CustomSoundStore.writeVerifiedCaf(
            chime.cafData,
            slot: .message,
            entityId: peerID,
            durationMs: chime.durationMs,
            directories: dirs
        )
        XCTAssertEqual(cached.writtenURLs.count, 2)
        for url in cached.writtenURLs {
            let attrs = try FileManager.default.attributesOfItem(atPath: url.path)
            let perms = (attrs[.posixPermissions] as? NSNumber)?.intValue
            XCTAssertEqual(perms, 0o600, "Cached .caf must have 0o600 permissions")
            let vals = try url.resourceValues(forKeys: [.isExcludedFromBackupKey])
            XCTAssertEqual(vals.isExcludedFromBackup, true)
        }

        // Seed 25 distinct entities -> verify LRU cap prunes BOTH containers to <= 20 files / <= 5 MiB.
        var writtenFilenames: [String] = []
        for idx in 0..<25 {
            let entity = "peer-lru-\(idx)"
            let written = try CustomSoundStore.writeVerifiedCaf(
                chime.cafData,
                slot: .message,
                entityId: entity,
                durationMs: chime.durationMs,
                directories: dirs
            )
            writtenFilenames.append(written.filename)
            let stamp = Date(timeIntervalSince1970: 1_760_000_000 + Double(idx) * 10)
            for dir in dirs {
                try FileManager.default.setAttributes(
                    [.modificationDate: stamp],
                    ofItemAtPath: dir.appendingPathComponent(written.filename).path
                )
            }
        }
        for dir in dirs {
            CustomSoundStore.enforceLRUCap(in: dir, preserving: writtenFilenames.last)
            let files = try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.fileSizeKey])
                .filter { $0.lastPathComponent.hasPrefix("vipi_") && $0.pathExtension == "caf" }
            XCTAssertLessThanOrEqual(files.count, CustomSoundsPolicy.iosMaxCachedSounds)
            let totalBytes = files.reduce(Int64(0)) { acc, url in
                acc + Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
            }
            XCTAssertLessThanOrEqual(totalBytes, CustomSoundsPolicy.iosMaxCacheBytes)
            XCTAssertTrue(files.contains { $0.lastPathComponent == writtenFilenames.last })
        }

        // Tamper 1 byte in BOTH containers -> verify SHA-256 verification fails closed and deletes tampered copies.
        let latestName = try XCTUnwrap(writtenFilenames.last)
        for dir in dirs {
            let fileURL = dir.appendingPathComponent(latestName)
            var bytes = try Data(contentsOf: fileURL)
            bytes[bytes.count - 1] ^= 0xFF
            try bytes.write(to: fileURL, options: .atomic)
        }
        let probe = CustomSoundStore.verifyCachedCaf(
            filename: latestName,
            expectedSha256: chime.sha256,
            expectedBytes: chime.byteLength,
            directories: dirs
        )
        XCTAssertFalse(probe.isReady)
        XCTAssertTrue(probe.tampered)
        for dir in dirs {
            XCTAssertFalse(FileManager.default.fileExists(atPath: dir.appendingPathComponent(latestName).path))
        }
    }

    // MARK: - 3. Full Hard Safety Silencer Matrix & Global Default Policy

    func testHardSafetySilencerMatrixAndGlobalPolicyDefault() throws {
        let (vault, _, _) = try makeVault()
        let (appDir, groupDir) = try makeDualSoundDirectories()
        let dirs = [appDir, groupDir]
        let peer = UUID()
        let peerKey = peer.uuidString.lowercased()
        let groupID = UUID()
        let groupKey = groupID.uuidString.lowercased()
        let nowMs: Int64 = 1_760_011_200_000  // 2025-10-09 12:00:00 UTC

        // Locked global default MUST be `allowTrustedFriends` (never `askPerFriend`).
        XCTAssertEqual(CustomSoundStore.globalPolicy(in: vault), .allowTrustedFriends)

        let chime = try CustomSoundAudioCodec.synthesizePresetCaf(.chime)
        let drop = try CustomSoundAudioCodec.synthesizePresetCaf(.drop)
        let wood = try CustomSoundAudioCodec.synthesizePresetCaf(.wood)

        let msgCached = try CustomSoundStore.writeVerifiedCaf(
            chime.cafData, slot: .message, entityId: peerKey, durationMs: chime.durationMs, directories: dirs)
        let callMeCached = try CustomSoundStore.writeVerifiedCaf(
            drop.cafData, slot: .callMe, entityId: peerKey, durationMs: drop.durationMs, directories: dirs)
        let groupCached = try CustomSoundStore.writeVerifiedCaf(
            wood.cafData, slot: .group, entityId: groupKey, durationMs: wood.durationMs, directories: dirs)

        let msgWire = NotificationSoundWirePayload(
            manifest: CustomSoundManifest(
                slot: .message, mediaId: "snd_msg_0001", sha256: chime.sha256,
                durationMs: chime.durationMs, byteLength: chime.byteLength,
                mimeType: "audio/x-caf", updatedAtMs: nowMs - 10_000, removed: false))
        let callMeWire = NotificationSoundWirePayload(
            manifest: CustomSoundManifest(
                slot: .callMe, mediaId: "snd_callme_01", sha256: drop.sha256,
                durationMs: drop.durationMs, byteLength: drop.byteLength,
                mimeType: "audio/x-caf", updatedAtMs: nowMs - 10_000, removed: false))
        let groupWire = NotificationSoundWirePayload(
            manifest: CustomSoundManifest(
                slot: .group, mediaId: "snd_group_001", sha256: wood.sha256,
                durationMs: wood.durationMs, byteLength: wood.byteLength,
                mimeType: "audio/x-caf", updatedAtMs: nowMs - 10_000, removed: false))

        try vault.transaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            _ = try CustomSoundStore.receiveManifestInTransaction(
                vault, entityId: peerKey, incoming: msgWire,
                isTrusted: true, isBlocked: false, hasUnreviewedIdentityChange: false, nowMs: nowMs, directories: dirs)
            _ = try CustomSoundStore.receiveManifestInTransaction(
                vault, entityId: peerKey, incoming: callMeWire,
                isTrusted: true, isBlocked: false, hasUnreviewedIdentityChange: false, nowMs: nowMs, directories: dirs)
            _ = try CustomSoundStore.receiveManifestInTransaction(
                vault, entityId: groupKey, expectedSlot: .group, incoming: groupWire,
                isTrusted: true, isBlocked: false, hasUnreviewedIdentityChange: false, nowMs: nowMs, directories: dirs)
        }

        // 1. Trusted friend plays custom chime; CallMe and group slots play their own chimes.
        let (msgOutcome, msgDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs, directories: dirs)
        }
        XCTAssertEqual(msgOutcome, .custom(filename: msgCached.filename))
        XCTAssertEqual(msgDec.reason, "allowed")

        let (callMeOutcome, _) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .callMe, nowMs: nowMs, directories: dirs)
        }
        XCTAssertEqual(callMeOutcome, .custom(filename: callMeCached.filename))
        XCTAssertNotEqual(msgCached.filename, callMeCached.filename)

        let (groupOutcome, _) = try vault.transaction {
            try CustomSoundStore.evaluateGroupNotificationSoundInTransaction(
                vault: vault, groupID: groupID, sender: peer, nowMs: nowMs, directories: dirs)
        }
        XCTAssertEqual(groupOutcome, .custom(filename: groupCached.filename))

        // 2. Burst cooldown: second message within 15s is silenced; message at +15s plays again.
        let (burstOutcome, burstDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 5_000, directories: dirs)
        }
        XCTAssertEqual(burstOutcome, .silent)
        XCTAssertEqual(burstDec.reason, "burst_rate_limited")

        let (afterCooldownOutcome, _) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 15_000, directories: dirs)
        }
        XCTAssertEqual(afterCooldownOutcome, .custom(filename: msgCached.filename))

        // 3. Downtime & Etiquette quiet windows silence custom sound.
        let downtimeSchedule = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "downtime", kind: .downtime, zone: .sleeping, vibe: .quiet,
                    days: WeekdayMask.allDays, startMin: 11 * 60, endMin: 14 * 60)
            ]
        )
        try LocalRoutineStore.saveSchedule(in: vault, schedule: downtimeSchedule, now: nowMs)
        let (downOutcome, downDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 40_000, directories: dirs)
        }
        XCTAssertEqual(downOutcome, .silent)
        XCTAssertEqual(downDec.reason, "recipient_downtime")

        let focusSchedule = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "focus", kind: .focus, zone: .work, vibe: .focus,
                    days: WeekdayMask.allDays, startMin: 11 * 60, endMin: 14 * 60)
            ]
        )
        try LocalRoutineStore.saveSchedule(in: vault, schedule: focusSchedule, now: nowMs)
        let (quietOutcome, quietDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 60_000, directories: dirs)
        }
        XCTAssertEqual(quietOutcome, .silent)
        XCTAssertEqual(quietDec.reason, "etiquette_quiet_window")

        // Clear routine schedule for remaining matrix gates.
        try LocalRoutineStore.saveSchedule(
            in: vault, schedule: LocalRoutineStore.defaultSchedule(tz: "UTC"), now: nowMs)

        // 4. OS DND silences.
        let (dndOutcome, dndDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 80_000,
                isOsDndActive: true, directories: dirs)
        }
        XCTAssertEqual(dndOutcome, .silent)
        XCTAssertEqual(dndDec.reason, "os_dnd_active")

        // 5. Identity change -> fallback default.
        try vault.transaction { try vault.put("identity-change", peerKey, Data([1])) }
        let (idOutcome, idDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 100_000, directories: dirs)
        }
        XCTAssertEqual(idOutcome, .defaultSound)
        XCTAssertEqual(idDec.reason, "identity_key_changed")
        try vault.transaction { try vault.remove("identity-change", peerKey) }

        // 6. Blocked peer -> silent.
        try vault.transaction { try vault.put("blocked", peerKey, Data([1])) }
        let (blockedOutcome, blockedDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 120_000, directories: dirs)
        }
        XCTAssertEqual(blockedOutcome, .silent)
        XCTAssertEqual(blockedDec.reason, "blocked_peer")
        try vault.transaction { try vault.remove("blocked", peerKey) }

        // 7. Message request (untrusted sender) -> fallback default.
        let stranger = UUID()
        let (reqOutcome, reqDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: stranger, slot: .message, nowMs: nowMs + 140_000, directories: dirs)
        }
        XCTAssertEqual(reqOutcome, .defaultSound)
        XCTAssertEqual(reqDec.reason, "message_request")

        // 8. Global policy `askPerFriend` + per-peer overrides (`allow`, `muteCustomUseDefault`, `silent`).
        try CustomSoundStore.setGlobalPolicy(in: vault, policy: .askPerFriend)
        let (askOutcome, askDec) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 160_000, directories: dirs)
        }
        XCTAssertEqual(askOutcome, .defaultSound)
        XCTAssertEqual(askDec.reason, "ask_per_friend_unapproved")

        try CustomSoundStore.setPeerOverride(
            in: vault, entityKey: CustomSoundStore.directEntityKey(peer), override: .allow)
        let (allowOutcome, _) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 180_000, directories: dirs)
        }
        XCTAssertEqual(allowOutcome, .custom(filename: msgCached.filename))

        try CustomSoundStore.setPeerOverride(
            in: vault, entityKey: CustomSoundStore.directEntityKey(peer), override: .muteCustomUseDefault)
        let (muteCustomOutcome, _) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs + 200_000, directories: dirs)
        }
        XCTAssertEqual(muteCustomOutcome, .defaultSound)
    }

    // MARK: - 4. NSE `NotificationServiceProcessor` Real `UNNotificationSound` Resolution

    func testNotificationServiceProcessorResolvesVerifiedCustomCafAndFallsBackWhenMissing() throws {
        let (vault, account, root) = try makeVault()
        let (appDir, groupDir) = try makeDualSoundDirectories()
        let dirs = [appDir, groupDir]
        let peer = UUID()
        let peerKey = peer.uuidString.lowercased()
        let messageID = UUID()
        let nowMs: Int64 = 1_760_011_200_000
        let nowSec = Double(nowMs) / 1_000.0

        let pebble = try CustomSoundAudioCodec.synthesizePresetCaf(.pebble)
        let cached = try CustomSoundStore.writeVerifiedCaf(
            pebble.cafData, slot: .message, entityId: peerKey, durationMs: pebble.durationMs, directories: dirs)
        let wire = NotificationSoundWirePayload(
            manifest: CustomSoundManifest(
                slot: .message, mediaId: "snd_nse_pebble_1", sha256: pebble.sha256,
                durationMs: pebble.durationMs, byteLength: pebble.byteLength,
                mimeType: "audio/x-caf", updatedAtMs: nowMs - 5_000, removed: false))

        let device = DeviceCredential(id: UUID(), secret: "secret-device-token")
        let consent = NotificationConsent(now: Date(timeIntervalSince1970: nowSec - 600))
        let grantKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + account.uuidString.lowercased()))
        let grant = NotificationGrant(account: account, epoch: consent.epoch, key: grantKey)

        let msgID2 = UUID()
        let msgID3 = UUID()
        let msgID4 = UUID()
        try vault.transaction {
            try vault.put("local", "service-device", JSONEncoder().encode(device))
            try vault.put("local", "registered-device", Data(device.id.uuidString.lowercased().utf8))
            try vault.put("local", "initialized", Data([1]))
            try vault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            let contact = ChatProfile(id: peer, username: "maya_sound", display_name: "Maya")
            try vault.put("contact", peerKey, JSONEncoder().encode(contact))
            _ = try CustomSoundStore.receiveManifestInTransaction(
                vault, entityId: peerKey, incoming: wire,
                isTrusted: true, isBlocked: false, hasUnreviewedIdentityChange: false, nowMs: nowMs, directories: dirs)
            let env = ChatEnvelope(
                id: messageID, sender: peer, recipient: account,
                createdAt: nowMs - 1_000, type: 2, ciphertext: Data(repeating: 7, count: 48))
            let stored = StoredChat(envelope: env, text: "Hey! Listen to my new chime", state: "delivered")
            try vault.put("incoming", messageID.uuidString.lowercased(), JSONEncoder().encode(stored))
            try ConversationHistory.record(
                vault, kind: "incoming", id: messageID, peer: peer, createdAt: nowMs - 1_000, unread: true)
        }
        try vault.close()

        let currentNowBox = OSAllocatedUnfairLock(initialState: nowMs)
        let processor = NotificationServiceProcessor(
            sessionFactory: {
                let cfg = URLSessionConfiguration.ephemeral
                cfg.protocolClasses = [NotFoundURLProtocol.self]
                return URLSession(configuration: cfg)
            },
            grantProvider: { grant },
            rootProvider: { root },
            nowMs: { currentNowBox.withLock { $0 } },
            soundDirectories: dirs,
            onVaultCommitted: {}
        )

        func makeRequest(for id: UUID, identifier: String) -> UNNotificationRequest {
            let content = UNMutableNotificationContent()
            content.userInfo = [
                "kind": "inbox_changed",
                "preview": String(repeating: "a", count: 96),
                "message_id": id.uuidString.lowercased()
            ]
            return UNNotificationRequest(identifier: identifier, content: content, trigger: nil)
        }

        // 1. Verified cached `.caf` resolves cleanly via `UNNotificationSound(named:)`.
        let delivered = expectation(description: "NSE resolves verified custom .caf sound")
        processor.didReceive(makeRequest(for: messageID, identifier: "nse-sound-verified")) { result in
            XCTAssertEqual(result.title, "Maya")
            XCTAssertEqual(result.body, "Hey! Listen to my new chime")
            let expectedSound = UNNotificationSound(named: UNNotificationSoundName(rawValue: cached.filename))
            XCTAssertEqual(result.sound, expectedSound)
            delivered.fulfill()
        }
        wait(for: [delivered], timeout: 5.0)

        // 2. Burst cooldown (+5s): second message from same peer is silenced (`sound == nil`).
        let reopenForBurst = try MessageVault(account: account, directory: root, previewKey: grantKey)
        try reopenForBurst.transaction {
            let env2 = ChatEnvelope(
                id: msgID2, sender: peer, recipient: account,
                createdAt: nowMs + 4_000, type: 2, ciphertext: Data(repeating: 8, count: 48))
            let stored2 = StoredChat(envelope: env2, text: "Second quick ping", state: "delivered")
            try reopenForBurst.put("incoming", msgID2.uuidString.lowercased(), JSONEncoder().encode(stored2))
            try ConversationHistory.record(
                reopenForBurst, kind: "incoming", id: msgID2, peer: peer, createdAt: nowMs + 4_000, unread: true)
        }
        try reopenForBurst.close()
        currentNowBox.withLock { $0 = nowMs + 5_000 }
        let silenced = expectation(description: "NSE silences burst within 15s cooldown")
        processor.didReceive(makeRequest(for: msgID2, identifier: "nse-sound-burst")) { result in
            XCTAssertEqual(result.title, "Maya")
            XCTAssertEqual(result.body, "Second quick ping")
            XCTAssertNil(result.sound)
            silenced.fulfill()
        }
        wait(for: [silenced], timeout: 5.0)

        // 3. Tampered `.caf` in one container (+20s): fails closed, purges BOTH containers, falls back to `.default`.
        let tamperedURL = groupDir.appendingPathComponent(cached.filename)
        var tamperedBytes = try Data(contentsOf: tamperedURL)
        tamperedBytes[tamperedBytes.count - 1] ^= 0xFF
        try tamperedBytes.write(to: tamperedURL, options: .atomic)
        let reopenForTamper = try MessageVault(account: account, directory: root, previewKey: grantKey)
        try reopenForTamper.transaction {
            let env3 = ChatEnvelope(
                id: msgID3, sender: peer, recipient: account,
                createdAt: nowMs + 19_000, type: 2, ciphertext: Data(repeating: 9, count: 48))
            let stored3 = StoredChat(envelope: env3, text: "After tamper check", state: "delivered")
            try reopenForTamper.put("incoming", msgID3.uuidString.lowercased(), JSONEncoder().encode(stored3))
            try ConversationHistory.record(
                reopenForTamper, kind: "incoming", id: msgID3, peer: peer, createdAt: nowMs + 19_000, unread: true)
        }
        try reopenForTamper.close()
        currentNowBox.withLock { $0 = nowMs + 20_000 }
        let tamperedFallback = expectation(description: "NSE purges tampered .caf and falls back to frog default")
        processor.didReceive(makeRequest(for: msgID3, identifier: "nse-sound-tampered")) { result in
            XCTAssertEqual(result.title, "Maya")
            XCTAssertEqual(result.body, "After tamper check")
            XCTAssertEqual(
                result.sound,
                VipiDefaultNotificationSound.notificationSound(isReply: false, messageId: msgID3.uuidString)
            )
            tamperedFallback.fulfill()
        }
        wait(for: [tamperedFallback], timeout: 5.0)
        for dir in dirs {
            XCTAssertFalse(
                FileManager.default.fileExists(atPath: dir.appendingPathComponent(cached.filename).path),
                "Tampered .caf must be purged from all containers"
            )
        }

        // 4. Missing `.caf` (+40s): falls back cleanly to `.default`.
        let reopenForMissing = try MessageVault(account: account, directory: root, previewKey: grantKey)
        try reopenForMissing.transaction {
            let env4 = ChatEnvelope(
                id: msgID4, sender: peer, recipient: account,
                createdAt: nowMs + 39_000, type: 2, ciphertext: Data(repeating: 10, count: 48))
            let stored4 = StoredChat(envelope: env4, text: "Missing sound fallback", state: "delivered")
            try reopenForMissing.put("incoming", msgID4.uuidString.lowercased(), JSONEncoder().encode(stored4))
            try ConversationHistory.record(
                reopenForMissing, kind: "incoming", id: msgID4, peer: peer, createdAt: nowMs + 39_000, unread: true)
        }
        try reopenForMissing.close()
        currentNowBox.withLock { $0 = nowMs + 40_000 }
        let missingFallback = expectation(description: "NSE falls back to frog default when .caf is missing")
        processor.didReceive(makeRequest(for: msgID4, identifier: "nse-sound-missing")) { result in
            XCTAssertEqual(result.title, "Maya")
            XCTAssertEqual(result.body, "Missing sound fallback")
            XCTAssertEqual(
                result.sound,
                VipiDefaultNotificationSound.notificationSound(isReply: false, messageId: msgID4.uuidString)
            )
            missingFallback.fulfill()
        }
        wait(for: [missingFallback], timeout: 5.0)
    }

    // MARK: - 5. E2EE 1:1 & Groups v2 Wire Round-Trip + MediaCryptography Seal/Open

    func testE2EE1To1AndGroupsV2NotificationSoundRoundTripAndMediaCrypto() async throws {
        let (senderVault, senderID, _) = try makeVault()
        let (receiverVault, receiverID, _) = try makeVault()
        let nowMs: Int64 = 1_760_011_200_000
        let chime = try CustomSoundAudioCodec.synthesizePresetCaf(.chime)
        let wood = try CustomSoundAudioCodec.synthesizePresetCaf(.wood)

        // 1. Real MediaCryptography seal/open round-trip on normalized `.caf` bytes.
        let cryptoDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("sound-crypto-\(UUID().uuidString.lowercased())")
        try FileManager.default.createDirectory(at: cryptoDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: cryptoDir) }
        let srcCaf = cryptoDir.appendingPathComponent("src.caf")
        let dstCaf = cryptoDir.appendingPathComponent("dst.caf")
        try chime.cafData.write(to: srcCaf, options: .atomic)
        let mediaID = UUID().uuidString.lowercased()
        let key = MediaCryptography.freshKey()
        let (part, sealedURL) = try await MediaCryptography.shared.seal(
            source: srcCaf, directory: cryptoDir, key: key, attachment: mediaID, role: "original",
            maxBytes: Int(CustomSoundsPolicy.maxPayloadBytes))
        _ = try await MediaCryptography.shared.open(
            source: sealedURL, destination: dstCaf, key: key, attachment: mediaID, part: part)
        let openedBytes = try Data(contentsOf: dstCaf)
        XCTAssertEqual(openedBytes, chime.cafData)

        let directWire = NotificationSoundWirePayload(
            manifest: CustomSoundManifest(
                slot: .message, mediaId: mediaID, sha256: chime.sha256,
                durationMs: chime.durationMs, byteLength: chime.byteLength,
                mimeType: "audio/x-caf", updatedAtMs: nowMs, removed: false),
            preset: CustomSoundPreset.chime.rawValue,
            blobID: part.blobID,
            keyBase64: key.base64EncodedString(),
            cipherSha256: part.ciphertextSHA256,
            cipherBytes: part.ciphertextBytes
        )
        XCTAssertNotNil(directWire.toAttachmentManifest())

        // 2. 1:1 MessageJournal E2EE piggyback round-trip.
        let senderJournal = MessageJournal(vault: senderVault)
        let receiverJournal = MessageJournal(vault: receiverVault)
        let peerDeviceID = UUID()
        try senderVault.transaction {
            try MessageRequests.markAcceptedInTransaction(senderVault, peer: receiverID)
            try senderVault.put(
                "peer-device", receiverID.uuidString.lowercased(),
                Data(peerDeviceID.uuidString.lowercased().utf8))
            try CustomSoundStore.saveOwnSoundInTransaction(
                senderVault, wire: directWire, localFilename: nil)
        }
        try receiverVault.transaction {
            try MessageRequests.markAcceptedInTransaction(receiverVault, peer: senderID)
        }

        let msgID = UUID()
        let envelope = try senderJournal.queue(
            id: msgID, recipient: receiverID, text: "Hello with custom chime",
            createdAt: nowMs, now: nowMs
        ) { clear in
            // Passthrough envelope payload for E2EE wire-carrier verification.
            let padded = clear.count < 32 ? clear + Data(repeating: 0x20, count: 32 - clear.count) : clear
            return (2, padded)
        }
        _ = try receiverJournal.receive(envelope, now: nowMs) { _, ciphertext in ciphertext }
        let receivedDirect = CustomSoundStore.receivedWire(
            in: receiverVault, slot: .message, entityId: senderID.uuidString.lowercased())
        XCTAssertEqual(receivedDirect?.manifest, directWire.manifest)
        XCTAssertEqual(receivedDirect?.blob_id, part.blobID)

        // 3. Groups v2 `GroupV2BroadcastPayload` + `GroupsV2BroadcastCodec` round-trip (`slot: .group`).
        let groupID = UUID()
        let groupWire = NotificationSoundWirePayload(
            manifest: CustomSoundManifest(
                slot: .group, mediaId: "snd_group_wood_1", sha256: wood.sha256,
                durationMs: wood.durationMs, byteLength: wood.byteLength,
                mimeType: "audio/x-caf", updatedAtMs: nowMs, removed: false),
            preset: CustomSoundPreset.wood.rawValue
        )
        let broadcast = GroupV2BroadcastPayload(
            messageID: UUID().uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            senderID: senderID.uuidString.lowercased(),
            senderDeviceID: peerDeviceID.uuidString.lowercased(),
            epoch: 1,
            membershipRevision: 1,
            createdAtMs: nowMs,
            text: "Updated our group chime!",
            notificationSoundJSON: groupWire.canonicalJSONString
        )
        let encodedBroadcast = try broadcast.encode()
        let decodedBroadcast = try GroupV2BroadcastPayload.decode(encodedBroadcast)
        let decodedSoundJSON = try XCTUnwrap(decodedBroadcast.notificationSoundJSON)
        let decodedGroupWire = try XCTUnwrap(NotificationSoundWirePayload.decodeWire(json: decodedSoundJSON))
        XCTAssertEqual(decodedGroupWire.manifest, groupWire.manifest)
        XCTAssertEqual(decodedGroupWire.slot, .group)
    }

    // MARK: - 6. `.vipihistory` Export Exclusion & Atomic Wipe (`AccountDeletion`, Delete, Block, Reset)

    @MainActor
    func testHistoryBackupExcludesCustomSoundsAndAtomicWipesClearVaultAndDisk() async throws {
        let (vault, account, _) = try makeVault()
        let (appDir, groupDir) = try makeDualSoundDirectories()
        let dirs = [appDir, groupDir]
        let peer = UUID()
        let peerKey = peer.uuidString.lowercased()
        let nowMs: Int64 = 1_760_011_200_000
        let chime = try CustomSoundAudioCodec.synthesizePresetCaf(.chime)

        let cached = try CustomSoundStore.writeVerifiedCaf(
            chime.cafData, slot: .message, entityId: peerKey, durationMs: chime.durationMs, directories: dirs)
        let wire = NotificationSoundWirePayload(
            manifest: CustomSoundManifest(
                slot: .message, mediaId: "snd_backup_check", sha256: chime.sha256,
                durationMs: chime.durationMs, byteLength: chime.byteLength,
                mimeType: "audio/x-caf", updatedAtMs: nowMs, removed: false))

        try CustomSoundStore.setGlobalPolicy(in: vault, policy: .askPerFriend)
        try CustomSoundStore.setPeerOverride(
            in: vault, entityKey: CustomSoundStore.directEntityKey(peer), override: .allow)
        try CustomSoundStore.saveOwnSound(in: vault, wire: wire, localFilename: cached.filename)
        try vault.transaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            _ = try CustomSoundStore.receiveManifestInTransaction(
                vault, entityId: peerKey, incoming: wire,
                isTrusted: true, isBlocked: false, hasUnreviewedIdentityChange: false, nowMs: nowMs, directories: dirs)
            let env = ChatEnvelope(
                id: UUID(), sender: peer, recipient: account,
                createdAt: nowMs, type: 2, ciphertext: Data([1, 2, 3, 4]))
            let msg = StoredChat(envelope: env, text: "Backup isolation test", state: "delivered")
            try vault.put("incoming", env.id.uuidString.lowercased(), JSONEncoder().encode(msg))
            try ConversationHistory.record(
                vault, kind: "incoming", id: env.id, peer: peer, createdAt: nowMs, unread: false)
        }

        // 1. Export `.vipihistory` and merge into fresh vault -> assert ZERO `custom-sound-*` records leak.
        let exportDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("sound-export-\(UUID().uuidString.lowercased())")
        try FileManager.default.createDirectory(at: exportDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: exportDir) }
        let archiveURL = exportDir.appendingPathComponent("backup.vipihistory")
        let password = "correct horse sound 2026"
        try HistoryBackupStore.export(vault: vault, password: password, to: archiveURL)
        let summary = try HistoryBackupCodec.inspect(url: archiveURL, password: password, account: account) { _ in }

        let restoreRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("sound-restore-\(UUID().uuidString.lowercased())")
        let restoreVault = try MessageVault(account: account, directory: restoreRoot)
        defer {
            try? restoreVault.close()
            try? FileManager.default.removeItem(at: restoreRoot)
        }
        _ = try HistoryBackupStore.merge(
            vault: restoreVault, staged: archiveURL, password: password, verified: summary)
        try restoreVault.readTransaction {
            for kind in CustomSoundStore.historyBackupExcludedVaultKinds {
                XCTAssertTrue(try restoreVault.ids(kind).isEmpty, "Backup leaked \(kind)")
            }
        }

        // 2. Peer wipe removes vault records AND deletes `.caf` files in BOTH containers.
        try vault.transaction {
            try CustomSoundStore.wipeDirectInTransaction(vault, peer: peer, directories: dirs)
        }
        XCTAssertNil(CustomSoundStore.receivedWire(in: vault, slot: .message, entityId: peerKey))
        for dir in dirs {
            XCTAssertFalse(FileManager.default.fileExists(atPath: dir.appendingPathComponent(cached.filename).path))
        }

        // 3. Reset own sound emits valid `removed: true` tombstone with monotonic `updatedAtMs`.
        let tombstone = try CustomSoundStore.resetOwnSound(
            in: vault, slot: .message, nowMs: nowMs + 100, directories: dirs)
        XCTAssertTrue(tombstone.removed)
        XCTAssertGreaterThan(tombstone.updatedAtMs, wire.updatedAtMs)
        XCTAssertNil(CustomSoundsCore.validateManifest(tombstone.manifest))

        // 4. `AccountDeletion.eraseLocal` wipes cached `.caf` files in default sound directories.
        let defaultDirs = CustomSoundStore.defaultCacheDirectories()
        let erasurePeer = UUID().uuidString.lowercased()
        let defaultCached = try CustomSoundStore.writeVerifiedCaf(
            chime.cafData, slot: .message, entityId: erasurePeer, durationMs: chime.durationMs,
            directories: defaultDirs)
        XCTAssertTrue(FileManager.default.fileExists(atPath: defaultCached.writtenURLs[0].path))

        let deletionRecord = DeletionRecord(
            account: UUID(),
            userID: "user_sound_erase_\(UUID().uuidString.lowercased())",
            secret: "erase-secret",
            createdAt: Date()
        )
        try await AccountDeletion.eraseLocal(
            deletionRecord,
            reminderCenter: StubReminderCenter(),
            deferredAlertCenter: StubDeferredAlertCenter(),
            pronunciationStore: StubPronunciationStore()
        )
        for url in defaultCached.writtenURLs {
            XCTAssertFalse(
                FileManager.default.fileExists(atPath: url.path),
                "AccountDeletion.eraseLocal must wipe cached .caf at \(url.path)"
            )
        }
    }

    // MARK: - 7. Cross-Platform Wire Parity, Oversized Disk Guard & Device Replacement Wipe

    func testCrossPlatformWireParityAndOversizedDiskGuardAndDeviceReplacementWipe() throws {
        let (vault, _, _) = try makeVault()
        let (appDir, groupDir) = try makeDualSoundDirectories()
        let dirs = [appDir, groupDir]
        let peer = UUID()
        let peerKey = peer.uuidString.lowercased()
        let nowMs: Int64 = 1_760_011_200_000

        // 1. Android flat wire JSON (`audio/mp4` + `blob_id`/`key_b64`/`cipher_sha256`/`cipher_bytes`)
        //    and legacy nested `"attachment"` JSON both decode cleanly on iOS.
        let mediaID = UUID().uuidString.lowercased()
        let blobID = UUID().uuidString.lowercased()
        let keyB64 = MediaCryptography.freshKey().base64EncodedString()
        let sha = String(repeating: "a", count: 64)
        let cipherSha = String(repeating: "b", count: 64)
        let flatJSON = """
            {"version":1,"slot":"message","mediaId":"\(mediaID)","sha256":"\(sha)","durationMs":900,"byteLength":4096,"mimeType":"audio/mp4","updatedAtMs":\(nowMs),"removed":false,"blob_id":"\(blobID)","key_b64":"\(keyB64)","cipher_sha256":"\(cipherSha)","cipher_bytes":4124}
            """
        let decodedFlat = try XCTUnwrap(NotificationSoundWirePayload.decodeWire(json: flatJSON))
        XCTAssertEqual(decodedFlat.blob_id, blobID)
        XCTAssertEqual(decodedFlat.toAttachmentManifest()?.contentType, "audio/mp4")

        // Partial blob metadata (missing key_b64) MUST be rejected by `validated()`.
        let partialJSON = """
            {"version":1,"slot":"message","mediaId":"\(mediaID)","sha256":"\(sha)","durationMs":900,"byteLength":4096,"mimeType":"audio/mp4","updatedAtMs":\(nowMs),"removed":false,"blob_id":"\(blobID)"}
            """
        XCTAssertNil(NotificationSoundWirePayload.decodeWire(json: partialJSON))

        // 2. Cross-platform `LocalVerifiedCafAsset` (`blobKind`) lets iOS play Android preset/m4a after
        //    transcode while still verifying SHA-256 + `caff` magic on every NSE read.
        let chime = try CustomSoundAudioCodec.synthesizePresetCaf(.chime)
        let cached = try CustomSoundStore.writeVerifiedCaf(
            chime.cafData, slot: .message, entityId: peerKey, durationMs: chime.durationMs, directories: dirs)
        try vault.transaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            _ = try CustomSoundStore.receiveManifestInTransaction(
                vault, entityId: peerKey, incoming: decodedFlat,
                isTrusted: true, isBlocked: false, hasUnreviewedIdentityChange: false, nowMs: nowMs, directories: dirs)
            try CustomSoundStore.saveLocalVerifiedAssetInTransaction(
                vault, slot: .message, entityId: peerKey,
                asset: CustomSoundStore.LocalVerifiedCafAsset(
                    sourceSha256: sha, localFilename: cached.filename,
                    localSha256: chime.sha256, localBytes: chime.byteLength))
        }
        let (crossOutcome, _) = try vault.transaction {
            try CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault, peer: peer, slot: .message, nowMs: nowMs, directories: dirs)
        }
        XCTAssertEqual(crossOutcome, .custom(filename: cached.filename))

        // 3. Oversized file (> 256 KiB) swapped on disk is rejected via metadata check and purged.
        let oversizedURL = appDir.appendingPathComponent(cached.filename)
        try Data(repeating: 0x41, count: Int(CustomSoundsPolicy.maxPayloadBytes) + 64).write(to: oversizedURL)
        let probe = CustomSoundStore.verifyCachedCaf(
            filename: cached.filename, expectedSha256: chime.sha256, expectedBytes: chime.byteLength, directories: dirs)
        XCTAssertFalse(probe.isReady)
        XCTAssertTrue(probe.tampered)
        XCTAssertFalse(FileManager.default.fileExists(atPath: oversizedURL.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: groupDir.appendingPathComponent(cached.filename).path))

        // 4. Device replacement wipes ephemeral custom-sound vault records (`sent`, `burst`, `manifest`, `blob`).
        try vault.transaction {
            try CustomSoundStore.wipeEphemeralForDeviceReplacementInTransaction(vault)
        }
        XCTAssertNil(CustomSoundStore.receivedWire(in: vault, slot: .message, entityId: peerKey))
    }
}
