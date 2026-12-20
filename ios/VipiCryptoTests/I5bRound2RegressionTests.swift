import AVFAudio
import CoreGraphics
import Foundation
import ImageIO
import UIKit
import UniformTypeIdentifiers
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class I5bRound2RegressionTests: XCTestCase {
    private actor AsyncGate {
        private var opened = false
        private var waiters: [CheckedContinuation<Void, Never>] = []
        private var arrivedCount = 0
        private var arrivalWaiters: [CheckedContinuation<Void, Never>] = []

        func arriveAndWait() async {
            arrivedCount += 1
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            guard !opened else { return }
            await withCheckedContinuation { continuation in
                waiters.append(continuation)
            }
        }

        func waitUntilArrived() async {
            if arrivedCount > 0 { return }
            await withCheckedContinuation { continuation in
                arrivalWaiters.append(continuation)
            }
        }

        func open() {
            opened = true
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            let pending = waiters
            waiters.removeAll()
            for waiter in pending { waiter.resume() }
        }
    }

    private final class StubTransport: ChatTransport, @unchecked Sendable {
        typealias Handler =
            @Sendable (String, String, Data?, DeviceCredential?, [String: String]) async throws -> Data
        private let handler: Handler
        init(handler: @escaping Handler) { self.handler = handler }
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            let raw = try await handler(method, path, body, device, query)
            return try JSONDecoder().decode(type, from: raw)
        }
    }

    private final class SlowStopCapture: VoiceCapture {
        var phase = VoiceMessageRecorder.Phase.idle
        let currentTime = 0.05
        let level = 0.1
        var cancelled = false
        var stopped = false

        func begin() async { phase = .recording }
        func stop() {
            stopped = true
            // Intentionally stays in `.recording` to simulate detached fallback duration decode.
        }
        func take() -> ChosenMedia? { nil }
        func cancel() {
            cancelled = true
            phase = .idle
        }
    }

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "vipi-i5b-r2-\(label)-\(UUID().uuidString.lowercased())")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeVaultAndCore(label: String, root: URL) throws -> (UUID, MessageVault, MessagingCore) {
        let account = UUID()
        let dir = root.appendingPathComponent("\(label)-\(account.uuidString.lowercased())")
        let vault = try MessageVault(account: account, directory: dir)
        addTeardownBlock {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let core = try MessagingCore(vault: vault)
        return (account, vault, core)
    }

    private func makeAACFile(durationSeconds: Double = 0.6) throws -> URL {
        let file = FileManager.default.temporaryDirectory
            .appendingPathComponent(UUID().uuidString)
            .appendingPathExtension("m4a")
        let sampleRate = 24_000.0
        let frameCount = AVAudioFrameCount(sampleRate * durationSeconds)
        let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1))
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frameCount))
        buffer.frameLength = frameCount
        let channel = try XCTUnwrap(buffer.floatChannelData?[0])
        for frame in 0..<Int(frameCount) {
            channel[frame] = Float(0.08 * sin(2 * .pi * 440 * Double(frame) / sampleRate))
        }
        let audio = try AVAudioFile(
            forWriting: file,
            settings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC,
                AVSampleRateKey: sampleRate,
                AVNumberOfChannelsKey: 1,
                AVEncoderBitRateKey: 48_000
            ])
        try audio.write(from: buffer)
        addTeardownBlock { try? FileManager.default.removeItem(at: file) }
        return file
    }

    private func waitFor(_ condition: () -> Bool, timeoutMs: Int = 3_000, line: UInt = #line) async throws {
        let deadline = ContinuousClock.now + .milliseconds(timeoutMs)
        while !condition(), ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertTrue(condition(), line: line)
    }

    // MARK: - 1. [H1] Rapid Play -> Stop -> Play never deletes next playback's file

    func testRapidVoicePlaybackToggleNeverDeletesNextPlaybackFile() async throws {
        let account = UUID()
        let peer = UUID()
        let user = "user_i5b_r2_play_" + UUID().uuidString.lowercased()
        let profile = ChatProfile(id: account, username: "r2_play", display_name: "R2 Play")
        let transport = StubTransport { _, path, body, _, _ in
            switch path {
            case "/v1/me":
                return try JSONEncoder().encode(profile)
            case "/v1/devices":
                let input = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any] ?? [:]
                return try JSONSerialization.data(withJSONObject: ["id": input["device_id"] ?? "", "active": true])
            case "/v1/keys":
                return try JSONSerialization.data(withJSONObject: ["revision": 1, "remaining": 20])
            case "/v1/messages/pending":
                return Data("{\"messages\":[],\"next_cursor\":null}".utf8)
            case "/v1/media/capability":
                return Data(#"{"version":1}"#.utf8)
            default:
                throw ServiceFailure(status: 404, code: "unexpected")
            }
        }
        let bytes = try CiphertextTransport(endpoint: XCTUnwrap(URL(string: "http://127.0.0.1:1"))) { _ in "" }
        let session = try ChatSession(api: transport, userID: user, media: bytes)
        defer {
            try? session.close()
            let key = account.uuidString.lowercased()
            for (location, folder) in [
                (FileManager.SearchPathDirectory.applicationSupportDirectory, "Attachments"),
                (.applicationSupportDirectory, "Messages"),
                (.cachesDirectory, "Attachments")
            ] {
                let root = FileManager.default.urls(for: location, in: .userDomainMask)[0]
                try? FileManager.default.removeItem(at: root.appendingPathComponent(folder).appendingPathComponent(key))
            }
            KeychainStore.delete(account: "messages-" + key)
            KeychainStore.delete(account: "profile-" + user)
        }
        await session.start()
        try session.acceptMessageRequest(peer)

        let aac = try makeAACFile(durationSeconds: 0.8)
        let repo = try AttachmentRepository(account: account)
        let manifest = try await repo.prepare(source: aac, kind: .voice)
        try session.saveVoiceDraft(manifest, peer: peer)

        let composer = InlineVoiceComposer(recorder: SlowStopCapture())
        composer.bind(session, peer: peer) {}
        XCTAssertEqual(composer.phase, .preview)

        // Rapid Play -> Stop -> Play: cancelled attempt 1 must never remove attempt 2's live file.
        composer.togglePlayback()
        composer.togglePlayback()
        composer.togglePlayback()

        try await waitFor { composer.playbackURL != nil }
        let liveURL = try XCTUnwrap(composer.playbackURL)
        try await Task.sleep(for: .milliseconds(250))
        XCTAssertTrue(
            FileManager.default.fileExists(atPath: liveURL.path),
            "Cancelled first playback attempt deleted active second attempt's plaintext temp file")
        composer.togglePlayback()  // clean stop
    }

    // MARK: - 2. [M3] Detached fallback stop cancelled by interruption(leaving: true)

    func testVoiceRecorderFallbackStopCancelledByInterruptionLeaving() async throws {
        let capture = SlowStopCapture()
        let composer = InlineVoiceComposer(recorder: capture)
        let root = try makeTempDir("r2stop")
        let (account, vault, _) = try makeVaultAndCore(label: "r2stop", root: root)
        let peer = UUID()
        let chat = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in throw CancellationError() },
            userID: "r2-stop-user",
            ready: true,
            profile: ChatProfile(id: account, username: "owner", display_name: "Owner"),
            vault: vault)
        defer { try? chat.close() }
        try chat.acceptMessageRequest(peer)

        composer.bind(chat, peer: peer) {}
        composer.begin(lock: true)
        try await waitFor { composer.phase == .locked }
        composer.interruption(leaving: true)
        XCTAssertTrue(capture.stopped)
        XCTAssertTrue(capture.cancelled)
        XCTAssertEqual(composer.phase, .idle)
        XCTAssertEqual(capture.phase, .idle)
    }

    // MARK: - 3. [M4] Concurrent off-main preferences write preserves sync setMuted

    func testConcurrentPreferencesWritePreservesSyncMutation() async throws {
        let root = try makeTempDir("r2prefs")
        let (account, vault, core) = try makeVaultAndCore(label: "r2prefs", root: root)
        let group = GroupSnapshot(
            id: UUID(),
            title: "Race Group",
            epoch: 1,
            state: "active",
            members: [
                GroupMember(
                    user_id: account,
                    display_name: "Owner",
                    username: "owner",
                    role: .owner,
                    joined_epoch: 1,
                    device_id: UUID(),
                    chat_features_version: 1)
            ],
            invitations: [])
        let store = GroupsStore(vault: vault)
        try store.save(group)
        try store.saveActiveIDs([group.id])
        let api = GroupsAPI(
            transport: StubTransport { _, _, _, _, _ in throw ServiceFailure(status: 503, code: "offline") },
            device: core.device)
        let groups = try GroupsSession(
            account: account,
            api: api,
            store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { groups.close() }

        let staleVersion = groups.preferencesVersion[group.id, default: 0]
        var staleDraftOnly = GroupLocalPreferences()
        staleDraftOnly.draft = "Stale async draft"
        staleDraftOnly.muted = false

        // Sync mutation advances `preferencesVersion` and writes `muted = true`.
        groups.setMuted(group.id, true)
        XCTAssertTrue(groups.preferences(group.id).muted)

        // Late off-main writeback carrying the pre-mutation version must NOT clobber `muted = true`.
        groups.applyPreferencesIfUnchanged(group.id, value: staleDraftOnly, expectedVersion: staleVersion)
        XCTAssertTrue(groups.preferences(group.id).muted)
        XCTAssertEqual(groups.preferences(group.id).draft, "")

        // Same guarantee for reload merging.
        groups.applyReloadedPreferences(
            [group.id: staleDraftOnly],
            expectedVersions: [group.id: staleVersion],
            validIDs: [group.id])
        XCTAssertTrue(groups.preferences(group.id).muted)

        // Verify matching-version update still applies cleanly.
        let lockStarted = AsyncGate()
        let holdTask = Task.detached(priority: .userInitiated) {
            try? vault.transaction {
                Task { await lockStarted.open() }
                Thread.sleep(forTimeInterval: 0.12)
            }
        }
        await lockStarted.waitUntilArrived()
        try await groups.saveDraftOffMainActor(group.id, "Fresh draft")
        await holdTask.value
        XCTAssertTrue(groups.preferences(group.id).muted)
        XCTAssertEqual(groups.preferences(group.id).draft, "Fresh draft")
    }

    // MARK: - 4. [M5] hasCachedMediaCapabilityAsync never reinserts after revocation

    func testHasCachedMediaCapabilityAsyncNeverReinsertsAfterRevocation() async throws {
        let root = try makeTempDir("r2cap")
        let (account, vault, core) = try makeVaultAndCore(label: "r2cap", root: root)
        let peer = UUID()
        let chat = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in throw CancellationError() },
            userID: "r2-cap-user",
            ready: true,
            profile: ChatProfile(id: account, username: "owner", display_name: "Owner"),
            vault: vault)
        defer { try? chat.close() }
        chat.core = core
        chat.mediaOverride = try CiphertextTransport(endpoint: XCTUnwrap(URL(string: "http://127.0.0.1:1"))) { _ in
            ""
        }
        try chat.acceptMessageRequest(peer)
        let peerDevice = Data(UUID().uuidString.lowercased().utf8)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try vault.transaction {
            try vault.put("peer-device", peer.uuidString.lowercased(), peerDevice)
            try vault.put("peer-media-device", peer.uuidString.lowercased(), peerDevice)
        }

        // Seed Call-Me ping & hold vault lock so `hasCachedMediaCapabilityAsync` suspends before returning.
        let payload = CallMePayload(
            id: UUID().uuidString.lowercased(),
            action: .request,
            urgency: .casual,
            window: .whenFree,
            expiresAtMs: now + 600_000)
        chat.activeCallMePings[peer] = CallMeActiveRecord(
            payload: payload, peerID: peer.uuidString.lowercased(), outgoing: false, createdAtMs: now)

        let lockStarted = AsyncGate()
        let holdTask = Task.detached(priority: .userInitiated) {
            try? vault.transaction {
                Task { await lockStarted.open() }
                Thread.sleep(forTimeInterval: 0.15)
            }
        }
        await lockStarted.waitUntilArrived()

        let checkTask = Task { await chat.hasCachedMediaCapabilityAsync(peer) }
        try await Task.sleep(for: .milliseconds(25))
        chat.invalidatePeerTrustDerivedCaches(peer)
        let result = await checkTask.value
        await holdTask.value

        XCTAssertFalse(result)
        XCTAssertFalse(chat.cachedMediaCapablePeers.contains(peer))
        XCTAssertNil(chat.activeCallMePings[peer])

        // Re-seed and verify `recordIdentityChange` and `recordBlock` both evict derived caches.
        chat.cachedMediaCapablePeers.insert(peer)
        chat.activeCallMePings[peer] = CallMeActiveRecord(
            payload: payload, peerID: peer.uuidString.lowercased(), outgoing: false, createdAtMs: now)
        try chat.recordIdentityChange(peer)
        XCTAssertFalse(chat.cachedMediaCapablePeers.contains(peer))
        XCTAssertNil(chat.activeCallMePings[peer])

        chat.cachedMediaCapablePeers.insert(peer)
        chat.activeCallMePings[peer] = CallMeActiveRecord(
            payload: payload, peerID: peer.uuidString.lowercased(), outgoing: false, createdAtMs: now)
        try chat.recordBlock(true, peer: peer)
        XCTAssertFalse(chat.cachedMediaCapablePeers.contains(peer))
        XCTAssertNil(chat.activeCallMePings[peer])
    }

    // MARK: - 5. [L2] groups.close() mid-matchingDestinationsAsync drops group matches

    func testMatchingDestinationsAsyncDropsGroupsWhenClosedMidSearch() async throws {
        let root = try makeTempDir("r2search")
        let (account, vault, core) = try makeVaultAndCore(label: "r2search", root: root)
        let groupID = UUID()
        let group = GroupSnapshot(
            id: groupID,
            title: "Searchable Lantern Group",
            epoch: 1,
            state: "active",
            members: [
                GroupMember(
                    user_id: account,
                    display_name: "Owner",
                    username: "owner",
                    role: .owner,
                    joined_epoch: 1,
                    device_id: UUID(),
                    chat_features_version: 1)
            ],
            invitations: [])
        let store = GroupsStore(vault: vault)
        try store.save(group)
        try store.saveActiveIDs([groupID])
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try store.saveMessage(
            GroupMessage(
                id: UUID(),
                groupID: groupID,
                epoch: 1,
                membershipRevision: 1,
                sender: account,
                text: "Hidden observatory clue",
                createdAt: now,
                delivery: .accepted))
        let groups = try GroupsSession(
            account: account,
            api: GroupsAPI(
                transport: StubTransport { _, _, _, _, _ in throw ServiceFailure(status: 503, code: "offline") },
                device: core.device),
            store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        let chat = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in throw CancellationError() },
            userID: "r2-search-user",
            ready: true,
            profile: ChatProfile(id: account, username: "owner", display_name: "Owner"),
            vault: vault)
        defer { try? chat.close() }
        chat.history = try ConversationHistory(vault: vault)

        let lockStarted = AsyncGate()
        let holdTask = Task.detached(priority: .userInitiated) {
            try? vault.transaction {
                Task { await lockStarted.open() }
                Thread.sleep(forTimeInterval: 0.15)
            }
        }
        await lockStarted.waitUntilArrived()

        let searchTask = Task {
            await HomeInboxSearch.matchingDestinationsAsync(
                query: "observatory",
                conversations: [.group(group, nil)],
                chat: chat,
                groups: groups)
        }
        try await Task.sleep(for: .milliseconds(25))
        groups.close()
        let matched = await searchTask.value
        await holdTask.value

        XCTAssertTrue(matched.isEmpty)
    }

    // MARK: - 6. [L1] DecodedImageCache corrupt, empty, EXIF orientation, and bounded key hash

    func testDecodedImageCacheCorruptEmptyAndEXIFOrientation() async throws {
        let cache = DecodedImageCache()
        let emptyResult = await cache.decodeAndCache(data: Data(), key: "empty", maxPixelSize: 96)
        XCTAssertNil(emptyResult)

        let corrupt = Data([0xDE, 0xAD, 0xBE, 0xEF, 0x00, 0x11])
        let corruptResult = await cache.decodeAndCache(data: corrupt, key: "corrupt", maxPixelSize: 96)
        XCTAssertNil(corruptResult)

        // Create a real 200x100 JPEG tagged with EXIF Orientation 6 (90° CW -> rendered 100x200).
        let width = 200
        let height = 100
        let pixels = Data(repeating: 160, count: width * height * 4)
        let provider = try XCTUnwrap(CGDataProvider(data: pixels as CFData))
        let cgImage = try XCTUnwrap(
            CGImage(
                width: width,
                height: height,
                bitsPerComponent: 8,
                bitsPerPixel: 32,
                bytesPerRow: width * 4,
                space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                provider: provider,
                decode: nil,
                shouldInterpolate: false,
                intent: .defaultIntent))
        let data = NSMutableData()
        let dest = try XCTUnwrap(
            CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(
            dest,
            cgImage,
            [
                kCGImageDestinationLossyCompressionQuality: 0.85,
                kCGImagePropertyOrientation: 6,
                kCGImagePropertyTIFFDictionary: [kCGImagePropertyTIFFOrientation: 6]
            ] as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        let orientedJPEG = data as Data
        let probeSource = try XCTUnwrap(CGImageSourceCreateWithData(orientedJPEG as CFData, nil))
        let probeProps = try XCTUnwrap(CGImageSourceCopyPropertiesAtIndex(probeSource, 0, nil) as? [CFString: Any])
        XCTAssertEqual(probeProps[kCGImagePropertyOrientation] as? Int, 6)

        let key = DecodedImageCache.avatarKey(peer: UUID(), data: orientedJPEG, maxPixelSize: 120)
        let decodedImage = await cache.decodeAndCache(data: orientedJPEG, key: key, maxPixelSize: 120)
        let decoded = try XCTUnwrap(decodedImage)
        XCTAssertGreaterThan(decoded.size.height, decoded.size.width)
        XCTAssertLessThanOrEqual(decoded.size.height, 120)

        var largeA = Data(repeating: 1, count: 10_000)
        var largeB = largeA
        largeB[5_700] = 2
        XCTAssertNotEqual(DecodedImageCache.dataHashHex(largeA), DecodedImageCache.dataHashHex(largeB))
        largeA[0] = 9
        XCTAssertNotEqual(DecodedImageCache.dataHashHex(largeA), DecodedImageCache.dataHashHex(largeB))
    }
}
