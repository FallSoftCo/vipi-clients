import AVFAudio
import CallKit
import CoreGraphics
import Foundation
import UIKit
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class I4AuthIsolationPrivacyTests: XCTestCase {
    actor AsyncGate {
        private var opened = false
        private var arrived = 0
        private var waiters: [CheckedContinuation<Void, Never>] = []
        private var arrivalWaiters: [CheckedContinuation<Void, Never>] = []

        func arriveAndWait() async {
            arrived += 1
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            guard !opened else { return }
            await withCheckedContinuation { continuation in
                waiters.append(continuation)
            }
        }

        func waitUntilArrived(_ count: Int = 1) async {
            while arrived < count {
                await withCheckedContinuation { continuation in
                    arrivalWaiters.append(continuation)
                }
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

    final class LockedList<Value: Sendable>: @unchecked Sendable {
        private let lock = NSLock()
        private var items: [Value] = []
        func append(_ item: Value) { lock.withLock { items.append(item) } }
        var snapshot: [Value] { lock.withLock { items } }
    }

    final class StubTransport: ChatTransport, @unchecked Sendable {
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

    private final class GatedTranscriptEngine: VoiceNoteTranscriptEngine, @unchecked Sendable {
        let gate: AsyncGate
        let resultText: String
        init(gate: AsyncGate, resultText: String) {
            self.gate = gate
            self.resultText = resultText
        }

        func capability(for languageCode: String) async -> VoiceTranscriptCapability {
            .availableOffline(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                localeIdentifier: languageCode,
                maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
            )
        }

        func transcribe(
            audioURL: URL, languageCode: String, audioDurationMs: Int64
        ) async throws -> VoiceTranscriptMetadata {
            await gate.arriveAndWait()
            return VoiceTranscriptMetadata(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                languageCode: languageCode,
                localeIdentifier: languageCode,
                audioDurationMs: audioDurationMs,
                segments: [
                    VoiceTranscriptSegment(
                        index: 0, text: resultText, startMs: 0, durationMs: max(100, audioDurationMs))
                ],
                fullText: resultText,
                generatedAtEpochMs: 1_700_000_000_000
            )
        }
    }

    private final class ImmediateTranscriptEngine: VoiceNoteTranscriptEngine, @unchecked Sendable {
        let resultText: String
        init(resultText: String) { self.resultText = resultText }

        func capability(for languageCode: String) async -> VoiceTranscriptCapability {
            .availableOffline(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                localeIdentifier: languageCode,
                maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
            )
        }

        func transcribe(
            audioURL: URL, languageCode: String, audioDurationMs: Int64
        ) async throws -> VoiceTranscriptMetadata {
            VoiceTranscriptMetadata(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                languageCode: languageCode,
                localeIdentifier: languageCode,
                audioDurationMs: audioDurationMs,
                segments: [
                    VoiceTranscriptSegment(
                        index: 0, text: resultText, startMs: 0, durationMs: max(100, audioDurationMs))
                ],
                fullText: resultText,
                generatedAtEpochMs: 1_700_000_000_001
            )
        }
    }

    private final class SpyProximityAdapter: VoiceNoteProximityAdapting {
        var isProximityMonitoringEnabled = false
        var proximityState = false
        var hasExternalAudioOutput = false
        func applyAudioRoute(earpiece: Bool) throws { _ = earpiece }
    }

    final class SpyCallKit: CallKitManaging {
        var onStartOutgoing: ((UUID) -> Void)?
        var onAnswerCall: ((UUID) -> Void)?
        var onEndCall: ((UUID) -> Void)?
        var onSetMuted: ((UUID, Bool) -> Void)?
        var onProviderDidReset: (() -> Void)?
        var onAudioSessionActivated: ((AVAudioSession) -> Void)?
        var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?
        var startedCalls: [(uuid: UUID, name: String, handle: String, previewsAllowed: Bool)] = []
        var endedCalls: [UUID] = []
        var onReportCallEnded: ((UUID) -> Void)?

        func reportIncomingCallSynchronously(
            callUUID: UUID, peerDisplayName: String, peerHandle: String,
            completion: @escaping @Sendable (Error?) -> Void
        ) {
            _ = (callUUID, peerDisplayName, peerHandle)
            completion(nil)
        }

        func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
            startedCalls.append((callUUID, peerDisplayName, peerHandle, false))
        }

        func requestStartOutgoingCall(
            callUUID: UUID, peerDisplayName: String, peerHandle: String, previewsAllowed: Bool
        ) {
            startedCalls.append((callUUID, peerDisplayName, peerHandle, previewsAllowed))
        }

        func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
            _ = callUUID
            completion(nil)
        }
        func reportOutgoingCallConnecting(callUUID: UUID) { _ = callUUID }
        func reportOutgoingCallConnected(callUUID: UUID) { _ = callUUID }
        func requestEndCall(callUUID: UUID) { _ = callUUID }
        func requestSetMuted(callUUID: UUID, muted: Bool) { _ = (callUUID, muted) }
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {
            _ = reason
            endedCalls.append(callUUID)
            onReportCallEnded?(callUUID)
        }
    }

    final class SpyAudioRouter: CallAudioRouting {
        var currentRoute: CallAudioRoute = .earpiece
        var isSpeakerEnabled = false
        var localVad = false
        var zeroPcmFault = false
        var isNetworkTransitioning = false
        var onRouteChanged: ((CallAudioRoute) -> Void)?
        var onNetworkPathTransition: ((Bool, String) -> Void)?
        var callKitActivatedCount = 0
        func requestRecordPermission() async -> Bool { true }
        func prepareForCall() {}
        func audioSessionActivatedByCallKit(_ session: AVAudioSession) {
            _ = session
            callKitActivatedCount += 1
        }
        func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) { _ = session }
        func setSpeakerEnabled(_ enabled: Bool) { isSpeakerEnabled = enabled }
        func switchToPhoneMic() { zeroPcmFault = false }
        func playEarcon(_ cue: CallHealthEarconCue) { _ = cue }
        func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) { _ = (samples, nowMs) }
        func ingestMediaSourceTelemetry(
            audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
        ) {
            _ = (audioLevel, energyDelta, durationDelta, isMuted, nowMs)
        }
        func startInstantClipRecording() async throws {}
        func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? { nil }
        func cancelInstantClipRecording() {}
        func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
            _ = (data, rate)
            onFinish()
        }
        func stopInstantClipPlayback() {}
        func teardown() {}
    }

    final class StubVoiceEngine: VoiceCallMediaEngine {
        var isLocalAudioEnabled = false
        var isRemotePlayoutEnabled = false
        var isPreRingWarm = false
        var isHealthChannelOpen = false
        var isClipsChannelOpen = false
        var currentLocalSdpFingerprint: String?
        var currentRemoteSdpFingerprint: String?
        var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
        var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
        var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
        var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
        var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?
        var audioActivatedCount = 0
        func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
            _ = (iceServers, forceRelay)
            return
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:ufrag1234\r\na=ice-pwd:password12345678901234\r\n"
                + "a=fingerprint:sha-256 "
                + "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0\r\n"
        }
        func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
            _ = (sdp, iceServers, forceRelay)
        }
        func acceptIncomingAndCreateAnswer() async throws -> String { "" }
        func applyRemoteAnswer(sdp: String) async throws { _ = sdp }
        func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
            _ = sdp
            return ""
        }
        func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
            _ = (packetLossPercent, spottyTier1)
            return ""
        }
        func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async { _ = candidate }
        func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
        func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
        func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) { _ = (enableRed, spottyTier1) }
        func sendHealthPacket(_ packet: VipiHealthPacket) { _ = packet }
        func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
            _ = packet
            return false
        }
        func audioSessionDidActivate(_ session: AVAudioSession) {
            _ = session
            audioActivatedCount += 1
        }
        func audioSessionDidDeactivate(_ session: AVAudioSession) { _ = session }
        func close() {}
    }

    func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "vipi-i4-\(label)-\(UUID().uuidString.lowercased())", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    func makeVaultAndCore(label: String, root: URL) throws -> (UUID, MessageVault, MessagingCore) {
        let account = UUID()
        let dir = root.appendingPathComponent("\(label)-\(account.uuidString.lowercased())", isDirectory: true)
        let vault = try MessageVault(account: account, directory: dir)
        addTeardownBlock {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let core = try MessagingCore(vault: vault)
        return (account, vault, core)
    }

    func makeAuth(userID: String) throws -> AuthenticationManager {
        let session = VipiSession(
            userID: userID,
            accessToken: "token-\(userID)",
            refreshToken: "refresh-\(userID)",
            authority: .fallsoftVipiProduction,
            lastRefreshAt: Date()
        )
        let encoded = try JSONEncoder().encode(session)
        let priorSession = try? KeychainStore.read(account: "session")
        addTeardownBlock {
            if let priorSession {
                try? KeychainStore.save(priorSession, account: "session")
            } else {
                KeychainStore.delete(account: "session")
            }
            KeychainStore.delete(account: "pending-sign-in")
            KeychainStore.delete(account: "pending-identity-link")
            UserDefaults.standard.removeObject(forKey: "invitationUsername")
            UserDefaults.standard.removeObject(forKey: "pendingNotificationPreviews")
        }
        try KeychainStore.save(encoded, account: "session")
        return AuthenticationManager(qualificationKeychainRead: { account in
            account == "session" ? encoded : nil
        })
    }

    private func writeToneWAV(to url: URL, durationSeconds: Double = 1.5) throws {
        let sampleRate = 16_000.0
        let frameCount = AVAudioFrameCount(sampleRate * durationSeconds)
        let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1))
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frameCount))
        buffer.frameLength = frameCount
        let channel = try XCTUnwrap(buffer.floatChannelData?[0])
        for i in 0..<Int(frameCount) {
            channel[i] = Float(0.2 * sin(2 * .pi * 440 * Double(i) / sampleRate))
        }
        let file = try AVAudioFile(forWriting: url, settings: format.settings)
        try file.write(from: buffer)
    }

    private func makeTextCGImage(_ text: String) throws -> CGImage {
        let size = CGSize(width: 640, height: 180)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let image = UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 64),
                .foregroundColor: UIColor.black
            ]
            (text as NSString).draw(at: CGPoint(x: 32, y: 48), withAttributes: attrs)
        }
        return try XCTUnwrap(image.cgImage)
    }

    private func makeSolidImage(red: CGFloat, green: CGFloat, blue: CGFloat) throws -> CGImage {
        let size = CGSize(width: 24, height: 24)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let image = UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            UIColor(red: red, green: green, blue: blue, alpha: 1).setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
        }
        return try XCTUnwrap(image.cgImage)
    }

    // MARK: - 1. Bounded DELETE /v1/devices/push on Sign-Out

    func testSignOutWithHangingAndOfflinePushUnregisterCompletesBoundedAndWipesSession() async throws {
        let root = try makeTempDir("signout-push")
        let (accountID, vault, core) = try makeVaultAndCore(label: "hanging", root: root)
        let requests = LockedList<String>()
        let hangingGate = AsyncGate()

        // Hanging transport ignores cooperative cancellation to prove the one-shot deadline gate never stalls.
        let hangingAPI = StubTransport { method, path, _, _, _ in
            requests.append("\(method) \(path)")
            if method == "DELETE", path == "/v1/devices/push" {
                await hangingGate.arriveAndWait()
            }
            return Data("{}".utf8)
        }
        let chat = ChatSession(
            qualificationAPI: hangingAPI, userID: "user_alice_i4", ready: true,
            profile: ChatProfile(id: accountID, username: "alice_i4", display_name: "Alice"),
            vault: vault)
        chat.core = core
        let auth = try makeAuth(userID: "user_alice_i4")
        XCTAssertNotNil(auth.session)

        let startedAt = ContinuousClock.now
        await auth.signOutWithPushCleanup(chat: chat, timeoutSeconds: 2.5)
        let elapsed = ContinuousClock.now - startedAt

        await hangingGate.open()
        XCTAssertTrue(requests.snapshot.contains("DELETE /v1/devices/push"))
        XCTAssertLessThan(elapsed, .milliseconds(3_600), "Hanging DELETE /v1/devices/push must not block sign-out")
        XCTAssertGreaterThanOrEqual(elapsed, .milliseconds(2_200), "Default 2.5s timeout must be honored")
        XCTAssertNil(auth.session)
        XCTAssertNil(try KeychainStore.read(account: "session"))
        XCTAssertTrue(chat.closed)

        // Verify offline & 401/503 DELETE errors finish fast without aborting sign-out.
        for error in [
            URLError(.notConnectedToInternet) as Error,
            ServiceFailure(status: 401, code: "sign_in_required"),
            ServiceFailure(status: 503, code: "service_unavailable")
        ] {
            let (errAcct, errVault, errCore) = try makeVaultAndCore(label: "err", root: root)
            let failingAPI = StubTransport { method, path, _, _, _ in
                if method == "DELETE", path == "/v1/devices/push" { throw error }
                return Data("{}".utf8)
            }
            let errChat = ChatSession(
                qualificationAPI: failingAPI, userID: "user_err_i4", ready: true,
                profile: ChatProfile(id: errAcct, username: "err_i4", display_name: "Err"),
                vault: errVault)
            errChat.core = errCore
            let errAuth = try makeAuth(userID: "user_err_i4")
            let t0 = ContinuousClock.now
            await errAuth.signOutWithPushCleanup(chat: errChat, timeoutSeconds: 2.5)
            XCTAssertLessThan(ContinuousClock.now - t0, .milliseconds(1_000))
            XCTAssertNil(errAuth.session)
            XCTAssertNil(try KeychainStore.read(account: "session"))
            XCTAssertTrue(errChat.closed)
        }
    }

    // MARK: - 2. Fast A -> B Switch Push Registration Isolation

    func testFastAccountSwitchPreventsStalePushRegistrationForBothAPNsAndVoIP() async throws {
        let root = try makeTempDir("push-switch")
        let (accountA, vaultA, coreA) = try makeVaultAndCore(label: "acctA", root: root)
        let (accountB, vaultB, coreB) = try makeVaultAndCore(label: "acctB", root: root)
        let gateA = AsyncGate()
        let voipGateA = AsyncGate()
        let events = LockedList<String>()
        let tokenHex = String(repeating: "ab", count: 32)
        let tokenData = Data(repeating: 0xAB, count: 32)

        let apiA = StubTransport { method, path, body, _, _ in
            if method == "PUT", path == "/v1/devices/push",
                let obj = body.flatMap({ try? JSONSerialization.jsonObject(with: $0) as? [String: Any] })
            {
                let provider = obj["provider"] as? String ?? ""
                events.append("A_PUT_\(provider)_START")
                if provider == "apns_voip" {
                    await voipGateA.arriveAndWait()
                } else {
                    await gateA.arriveAndWait()
                    throw ServiceFailure(status: 500, code: "stale_a_failure")
                }
            }
            return Data("{}".utf8)
        }
        let apiB = StubTransport { method, path, body, _, _ in
            if method == "PUT", path == "/v1/devices/push",
                let obj = body.flatMap({ try? JSONSerialization.jsonObject(with: $0) as? [String: Any] })
            {
                let provider = obj["provider"] as? String ?? ""
                events.append("B_PUT_\(provider)_OK")
            }
            return Data("{}".utf8)
        }

        let chatA = ChatSession(
            qualificationAPI: apiA, userID: "user_a_i4", ready: true,
            profile: ChatProfile(id: accountA, username: "alice_a", display_name: "Alice A"), vault: vaultA)
        chatA.core = coreA
        let chatB = ChatSession(
            qualificationAPI: apiB, userID: "user_b_i4", ready: true,
            profile: ChatProfile(id: accountB, username: "bob_b", display_name: "Bob B"), vault: vaultB)
        chatB.core = coreB
        addTeardownBlock {
            try? chatA.close()
            try? chatB.close()
        }

        // APNs alert push race: A starts PUT, switches to B, B succeeds, A fails late.
        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .authorized) },
            registerRemoteNotificationsHandler: {},
            removeDeliveredNotificationsHandler: {},
            resetBadgeCountHandler: {},
            pushEnvironmentProvider: { "production" }
        )
        push.receivedToken(tokenData)
        let attachTaskA = Task { await push.attach(chatA) }
        await gateA.waitUntilArrived()
        push.detach()
        await push.attach(chatB)
        XCTAssertEqual(push.registeredTokenForTesting, tokenHex)
        XCTAssertNil(push.notice)
        await gateA.open()
        await attachTaskA.value
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertEqual(push.registeredTokenForTesting, tokenHex)
        XCTAssertNil(push.notice, "Stale Account A failure must never overwrite Account B's notice")
        XCTAssertTrue(push.attachedChatForTesting === chatB)

        // VoIP PushKit race: A starts PUT, switches to B, B succeeds, A returns 200 late.
        let bridge = PushKitBridge(
            callKit: SpyCallKit(),
            pushEnvironmentProvider: { "production" }
        )
        bridge.receivedVoipToken(tokenHex)
        let voipAttachTaskA = Task { await bridge.attach(chatA, allowRegistration: true) }
        await voipGateA.waitUntilArrived()
        bridge.detach()
        await bridge.attach(chatB, allowRegistration: true)
        XCTAssertEqual(bridge.registeredToken, tokenHex)
        await voipGateA.open()
        await voipAttachTaskA.value
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertEqual(bridge.registeredToken, tokenHex)
        XCTAssertTrue(bridge.attachedChatForTesting === chatB)
        XCTAssertTrue(events.snapshot.contains("B_PUT_apns_OK"))
        XCTAssertTrue(events.snapshot.contains("B_PUT_apns_voip_OK"))
        push.detach()
        bridge.detach()
    }

    // MARK: - 3. Synchronous Monotonic Purge Epoch on All 3 Shared Actors

    func testSyncPurgeEpochRejectsLateResultsAcrossAllThreeSharedActors() async throws {
        let root = try makeTempDir("purge-epoch")
        let (accountA, vaultA, _) = try makeVaultAndCore(label: "epochA", root: root)
        let (accountB, vaultB, _) = try makeVaultAndCore(label: "epochB", root: root)

        // 3a) VoiceTranscriptCoordinator
        let transcriptCoordinator = VoiceTranscriptCoordinator()
        let txGate = AsyncGate()
        let tempAudioA = root.appendingPathComponent("voice-a.wav")
        let tempAudioB = root.appendingPathComponent("voice-b.wav")
        try writeToneWAV(to: tempAudioA, durationSeconds: 0.3)
        try writeToneWAV(to: tempAudioB, durationSeconds: 0.3)

        let taskA = Task {
            try await transcriptCoordinator.transcribeIfNeeded(
                attachmentID: "shared-att-1",
                languageCode: "en",
                durationMs: 300,
                vault: vaultA,
                engine: GatedTranscriptEngine(gate: txGate, resultText: "Account A secret"),
                loadAudio: { tempAudioA }
            )
        }
        await txGate.waitUntilArrived()
        let afterTxBump = VoiceTranscriptCoordinator.bumpPurgeEpochSync()
        XCTAssertGreaterThan(afterTxBump, 0)

        // Account B starts immediately without awaiting reset(); must NOT join Account A's stale in-flight task.
        let resultB = try await transcriptCoordinator.transcribeIfNeeded(
            attachmentID: "shared-att-1",
            languageCode: "en",
            durationMs: 300,
            vault: vaultB,
            engine: ImmediateTranscriptEngine(resultText: "Account B clean"),
            loadAudio: { tempAudioB }
        )
        XCTAssertEqual(resultB.fullText, "Account B clean")

        await txGate.open()
        do {
            _ = try await taskA.value
            XCTFail("Stale Account A transcription must throw CancellationError after sync purge epoch bump")
        } catch is CancellationError {}
        XCTAssertNil(VoiceTranscriptCache.load(attachmentID: "shared-att-1", vault: vaultA))
        XCTAssertFalse(FileManager.default.fileExists(atPath: tempAudioA.path))
        await transcriptCoordinator.evictStaleForEpoch()
        XCTAssertEqual(
            VoiceTranscriptCache.load(attachmentID: "shared-att-1", vault: vaultB)?.fullText,
            "Account B clean")

        // 3b) ChatMediaDrawerThumbnailCache
        let thumbCache = ChatMediaDrawerThumbnailCache()
        let imgA = try makeSolidImage(red: 1, green: 0, blue: 0)
        let imgB = try makeSolidImage(red: 0, green: 0, blue: 1)
        let staleThumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        await thumbCache.store(imgA, account: accountA, attachmentID: "thumb-pre", epoch: staleThumbEpoch)
        ChatMediaDrawerThumbnailCache.bumpPurgeEpochSync()
        await thumbCache.store(imgA, account: accountA, attachmentID: "thumb-late", epoch: staleThumbEpoch)
        let evictedPre = await thumbCache.image(account: accountA, attachmentID: "thumb-pre")
        let rejectedLate = await thumbCache.image(account: accountA, attachmentID: "thumb-late")
        XCTAssertNil(evictedPre)
        XCTAssertNil(rejectedLate)
        let freshThumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        await thumbCache.store(imgB, account: accountB, attachmentID: "thumb-b", epoch: freshThumbEpoch)
        await thumbCache.evictStaleForEpoch()
        let keptB = await thumbCache.image(account: accountB, attachmentID: "thumb-b")
        XCTAssertNotNil(keptB, "Deferred evictStaleForEpoch must not wipe Account B's fresh thumbnail")

        // 3c) LocalPhotoVision (real Apple Vision OCR on physical iPhone SE hardware)
        let ocrImage = try makeTextCGImage("HELLO VIPI")
        let positiveVision = LocalPhotoVision()
        let positiveTags = await positiveVision.analyze(image: ocrImage, attachmentID: "photo-pos", vault: vaultB)
        XCTAssertFalse(positiveTags.tags.isEmpty, "Positive control: HELLO VIPI must produce Vision tags")
        let positiveOCR = await positiveVision.recognizeSceneText(
            in: ocrImage, attachmentID: "photo-ocr-pos", practiceLanguage: "en", nativeLanguage: "es")
        XCTAssertFalse(positiveOCR.lines.isEmpty, "Positive control: HELLO VIPI must produce Vision OCR lines")
        await positiveVision.evictStaleForEpoch()
        XCTAssertNotNil(
            PhotoVisionCache.load(attachmentID: "photo-pos", vault: vaultB),
            "evictStaleForEpoch must preserve Account B Vision cache when epoch has not advanced")

        let visionGate = AsyncGate()
        let vision = LocalPhotoVision(pipelineYield: {
            await visionGate.arriveAndWait()
        })
        let analyzeTask = Task {
            await vision.analyze(image: ocrImage, attachmentID: "photo-a", vault: vaultA)
        }
        await visionGate.waitUntilArrived(1)
        let analyzeWaiterTask = Task {
            await vision.analyze(image: ocrImage, attachmentID: "photo-a", vault: vaultA)
        }
        try await Task.sleep(for: .milliseconds(25))
        LocalPhotoVision.bumpPurgeEpochSync()
        await visionGate.open()
        let analyzeResult = await analyzeTask.value
        let analyzeWaiterResult = await analyzeWaiterTask.value
        XCTAssertTrue(analyzeResult.tags.isEmpty, "Late photo analysis must return empty tags after epoch bump")
        XCTAssertTrue(analyzeWaiterResult.tags.isEmpty, "Joined in-flight waiter must also reject stale analysis")
        XCTAssertNil(PhotoVisionCache.load(attachmentID: "photo-a", vault: vaultA))

        let ocrGate = AsyncGate()
        let ocrVision = LocalPhotoVision(pipelineYield: {
            await ocrGate.arriveAndWait()
        })
        let ocrTask = Task {
            await ocrVision.recognizeSceneText(
                in: ocrImage, attachmentID: "photo-ocr-a", practiceLanguage: "en", nativeLanguage: "es")
        }
        await ocrGate.waitUntilArrived(1)
        let ocrWaiterTask = Task {
            await ocrVision.recognizeSceneText(
                in: ocrImage, attachmentID: "photo-ocr-a", practiceLanguage: "en", nativeLanguage: "es")
        }
        try await Task.sleep(for: .milliseconds(25))
        LocalPhotoVision.bumpPurgeEpochSync()
        await ocrGate.open()
        let ocrResult = await ocrTask.value
        let ocrWaiterResult = await ocrWaiterTask.value
        XCTAssertEqual(ocrResult, .empty)
        XCTAssertEqual(ocrWaiterResult, .empty)
    }

    // MARK: - 4. Sign-Out Presentation Wipe, Playback Stop, Invite Reset & Detach Before Vault Close

    func testSignOutClearsPresentationStopsPlaybackResetsInviteAndDetachesBeforeVaultClose() async throws {
        let root = try makeTempDir("signout-wipe")
        var deliveredClearCount = 0
        var badgeResetCount = 0
        let push = PushNotifications(
            removeDeliveredNotificationsHandler: { deliveredClearCount += 1 },
            resetBadgeCountHandler: { badgeResetCount += 1 }
        )
        let ref = ConversationRef.direct(UUID())
        let target = ReminderNavigationTarget(account: UUID(), ref: ref, messageID: UUID(), timestampMs: 1_000)
        push.reminderOpened(target: target, actionIdentifier: UNNotificationDefaultActionIdentifier)
        push.clearInboxPresentation(clearDeliveredAndBadge: false)
        XCTAssertEqual(deliveredClearCount, 0)
        XCTAssertEqual(badgeResetCount, 0)
        XCTAssertNil(push.inboxPresentation)

        push.reminderOpened(target: target, actionIdentifier: UNNotificationDefaultActionIdentifier)
        push.clearInboxPresentation()
        XCTAssertEqual(deliveredClearCount, 1)
        XCTAssertEqual(badgeResetCount, 1)
        XCTAssertNil(push.inboxPresentation)
        XCTAssertNil(push.pendingMessageJump)

        // Active VoiceNotePlaybackController + real temp WAV file must stop & unlink without persisting position.
        let wavURL = root.appendingPathComponent("note-a.wav")
        try writeToneWAV(to: wavURL, durationSeconds: 2.0)
        var savedPositionCalls = 0
        let controller = VoiceNotePlaybackController(proximityAdapter: SpyProximityAdapter())
        controller.toggle(
            attachmentID: "voice-a",
            messageID: UUID(),
            senderName: "Alice",
            durationHint: 2.0,
            initialPosition: 0,
            savePosition: { _, _ in savedPositionCalls += 1 },
            clearPosition: {},
            onFinished: nil,
            load: { wavURL }
        )
        for _ in 0..<40 where controller.state != .playing {
            try await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertEqual(controller.state, .playing, "Playback must reach .playing before signOutLocally stops it")
        UserDefaults.standard.set("stale_invitee", forKey: "invitationUsername")
        UserDefaults.standard.set(true, forKey: "pendingNotificationPreviews")

        let auth = try makeAuth(userID: "user_wipe_i4")
        auth.signOutLocally()
        XCTAssertNil(controller.activeAttachmentID)
        XCTAssertEqual(controller.state, .idle)
        XCTAssertEqual(savedPositionCalls, 0)
        XCTAssertFalse(FileManager.default.fileExists(atPath: wavURL.path))
        XCTAssertNil(UserDefaults.standard.string(forKey: "invitationUsername"))
        XCTAssertNil(UserDefaults.standard.object(forKey: "pendingNotificationPreviews"))

        // Detach order proof: PushKitBridge.detach() must run while chat.closed == false and chat.vault != nil.
        let (account, vault, core) = try makeVaultAndCore(label: "detach-order", root: root)
        let chat = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in Data("{}".utf8) },
            userID: "user_order_i4", ready: true,
            profile: ChatProfile(id: account, username: "order_i4", display_name: "Order"),
            vault: vault)
        chat.core = core
        let bridge = PushKitBridge.shared
        var sawOpenChatDuringDetach = false
        bridge.onDetachForTesting = { detachedChat in
            if detachedChat === chat && !detachedChat.closed && detachedChat.vault != nil {
                sawOpenChatDuringDetach = true
            }
        }
        addTeardownBlock { bridge.onDetachForTesting = nil }
        await PushNotifications.shared.attach(chat)
        XCTAssertTrue(PushNotifications.shared.attachedChatForTesting === chat)
        XCTAssertTrue(bridge.attachedChatForTesting === chat)

        try chat.close()
        XCTAssertTrue(sawOpenChatDuringDetach, "PushKitBridge must detach strictly before vault close")
        XCTAssertNil(PushNotifications.shared.attachedChatForTesting)
        XCTAssertNil(bridge.attachedChatForTesting)
        XCTAssertNil(chat.vault)
        XCTAssertTrue(chat.closed)
    }

    // MARK: - 5. sealed-sender-name Sanitization on Write

    func testSealedSenderNameSanitizationStripsBiDiControlsNewlinesAndCapsLengthOnWrite() throws {
        let root = try makeTempDir("sealed-name")
        let (_, vault, _) = try makeVaultAndCore(label: "recv", root: root)
        let sender = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let journal = MessageJournal(vault: vault)

        let hostileName =
            "Al\u{202E}ice\u{200F}\u{061C}\u{200B}\u{FEFF}\u{0000}\u{0007}\r\n\t   Smith\u{2066}Jr\u{2069}"
        let env1 = ChatEnvelope(
            id: UUID(), sender: sender, recipient: vault.account, createdAt: nowMs,
            type: 4, ciphertext: Data(repeating: 0x01, count: 48))
        let payload1 = ChatPayload(
            version: 1, id: env1.id.uuidString.lowercased(),
            sender: sender.uuidString.lowercased(), recipient: vault.account.uuidString.lowercased(),
            createdAt: nowMs, text: "hi", sender_name: hostileName)
        let encoded1 = try JSONEncoder().encode(payload1)
        _ = try journal.receive(env1, now: nowMs) { _, _ in encoded1 }
        let senderKey = sender.uuidString.lowercased()
        let stored1 = try String(
            decoding: XCTUnwrap(try vault.readTransaction { try vault.get("sealed-sender-name", senderKey) }),
            as: UTF8.self)
        XCTAssertEqual(stored1, "Alice SmithJr")

        // All-spoof/whitespace sender name must not overwrite the previously sanitized valid name.
        let env2 = ChatEnvelope(
            id: UUID(), sender: sender, recipient: vault.account, createdAt: nowMs + 1,
            type: 4, ciphertext: Data(repeating: 0x02, count: 48))
        let payload2 = ChatPayload(
            version: 1, id: env2.id.uuidString.lowercased(),
            sender: senderKey, recipient: vault.account.uuidString.lowercased(),
            createdAt: nowMs + 1, text: "hi2", sender_name: "\u{202E}\u{200F}\u{0000}\n\t   ")
        let encoded2 = try JSONEncoder().encode(payload2)
        _ = try journal.receive(env2, now: nowMs + 1) { _, _ in encoded2 }
        let stored2 = try String(
            decoding: XCTUnwrap(try vault.readTransaction { try vault.get("sealed-sender-name", senderKey) }),
            as: UTF8.self)
        XCTAssertEqual(stored2, "Alice SmithJr")

        // Length cap at 80 characters.
        let longName = String(repeating: "A", count: 140)
        let env3 = ChatEnvelope(
            id: UUID(), sender: sender, recipient: vault.account, createdAt: nowMs + 2,
            type: 4, ciphertext: Data(repeating: 0x03, count: 48))
        let payload3 = ChatPayload(
            version: 1, id: env3.id.uuidString.lowercased(),
            sender: senderKey, recipient: vault.account.uuidString.lowercased(),
            createdAt: nowMs + 2, text: "hi3", sender_name: longName)
        let encoded3 = try JSONEncoder().encode(payload3)
        _ = try journal.receive(env3, now: nowMs + 2) { _, _ in encoded3 }
        let stored3 = try String(
            decoding: XCTUnwrap(try vault.readTransaction { try vault.get("sealed-sender-name", senderKey) }),
            as: UTF8.self)
        XCTAssertEqual(stored3.count, MessageJournal.maxSealedSenderNameCharacters)
    }

    // MARK: - 6. Outgoing CallKit contactIdentifier Gated on previewsOutsideApp

    func testOutgoingCallKitContactIdentifierGatedOnPreviewsWhileRecentsDisabled() async throws {
        let bridge = CallKitBridge()
        XCTAssertFalse(bridge.providerConfiguration.includesCallsInRecents)
        XCTAssertFalse(bridge.providerConfiguration.supportsVideo)

        let callUUID = UUID()
        let hiddenAction = CallKitBridge.makeOutgoingStartCallAction(
            callUUID: callUUID, peerDisplayName: "Secret Peer", peerHandle: "secret_handle", previewsAllowed: false)
        XCTAssertNil(hiddenAction.contactIdentifier)
        XCTAssertEqual(hiddenAction.handle.value, callUUID.uuidString.lowercased())
        XCTAssertFalse(hiddenAction.isVideo)

        let allowedAction = CallKitBridge.makeOutgoingStartCallAction(
            callUUID: callUUID, peerDisplayName: "Secret Peer", peerHandle: "secret_handle", previewsAllowed: true)
        XCTAssertEqual(allowedAction.contactIdentifier, "Secret Peer")
        XCTAssertEqual(allowedAction.handle.value, "secret_handle")
        XCTAssertFalse(allowedAction.isVideo)

        // End-to-end through VoiceCallController.startOutgoingCall.
        let root = try makeTempDir("callkit-gate")
        let (account, vault, core) = try makeVaultAndCore(label: "caller", root: root)
        let peer = UUID()
        let peerContact = ChatProfile(id: peer, username: "maya", display_name: "Maya Secret")
        try vault.transaction {
            try vault.put("contact", peer.uuidString.lowercased(), JSONEncoder().encode(peerContact))
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            try vault.put("peer-device", peer.uuidString.lowercased(), Data(UUID().uuidString.lowercased().utf8))
        }
        let chat = ChatSession(
            qualificationAPI: StubTransport { _, path, _, _, _ in
                if path == "/v1/calls/turn" {
                    return Data(#"{"ice_servers":[],"ttl_seconds":3600}"#.utf8)
                }
                return Data("{}".utf8)
            },
            userID: "user_caller_i4", ready: true,
            profile: ChatProfile(id: account, username: "caller", display_name: "Caller"),
            vault: vault)
        chat.core = core
        chat.acceptedPeers = [peer]
        chat.contacts = [peer: peerContact]
        addTeardownBlock { try? chat.close() }

        let spyCallKit = SpyCallKit()
        let controller = VoiceCallController(
            chat: chat, engine: StubVoiceEngine(), callKit: spyCallKit, audioRouter: SpyAudioRouter(), autoSync: false)

        chat.previewsOutsideApp = false
        try await controller.startOutgoingCall(peer: peer)
        XCTAssertEqual(spyCallKit.startedCalls.last?.previewsAllowed, false)
        controller.endActiveCall()

        chat.previewsOutsideApp = true
        try await controller.startOutgoingCall(peer: peer)
        XCTAssertEqual(spyCallKit.startedCalls.last?.previewsAllowed, true)
        XCTAssertEqual(spyCallKit.startedCalls.last?.name, "Maya Secret")
        XCTAssertEqual(spyCallKit.startedCalls.last?.handle, "maya")
        controller.endActiveCall()
    }

    // MARK: - 7. confirmMediaCapability Stale Success After Revocation

    func testConfirmMediaCapabilityStaleSuccessAfterRevocationDoesNotWriteVault() async throws {
        let root = try makeTempDir("media-cap-race")
        let (account, vault, core) = try makeVaultAndCore(label: "cap", root: root)
        let peer = UUID()
        let peerDeviceID = UUID()
        let capGate = AsyncGate()

        try vault.transaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
        }
        let media = try CiphertextTransport(endpoint: URL(string: "https://example.invalid")!) { _ in "tok" }
        let api = StubTransport { method, path, _, _, _ in
            if method == "GET", path == "/v1/media/capability/" + peer.uuidString.lowercased() {
                await capGate.arriveAndWait()
                return Data(#"{"version":1,"device_id":"\#(peerDeviceID.uuidString.lowercased())"}"#.utf8)
            }
            return Data("{}".utf8)
        }
        let chat = ChatSession(
            qualificationAPI: api, userID: "user_cap_i4", ready: true,
            profile: ChatProfile(id: account, username: "cap_i4", display_name: "Cap"),
            vault: vault)
        chat.core = core
        chat.acceptedPeers = [peer]
        chat.mediaOverride = media
        addTeardownBlock { try? chat.close() }

        let task = Task {
            try await chat.confirmMediaCapability(peer)
        }
        await capGate.waitUntilArrived()
        chat.invalidatePeerTrustDerivedCaches(peer)
        await capGate.open()

        do {
            try await task.value
            XCTFail("Stale confirmMediaCapability must fail after peer cache invalidation")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "peer_media_unavailable")
        }
        XCTAssertFalse(chat.cachedMediaCapablePeers.contains(peer))
        let stored = try vault.readTransaction {
            try vault.get("peer-media-device", peer.uuidString.lowercased())
        }
        XCTAssertNil(stored, "Stale capability success must never repopulate SQLite peer-media-device")
    }

    // MARK: - 8. CallKitBridge Unbind & Stale AVAudioSession Replay Isolation

    func testCallKitBridgeUnbindsAllSevenHandlersAndPreventsStaleAudioSessionReplayAcrossAccounts() async throws {
        let root = try makeTempDir("callkit-unbind")
        let (accountA, vaultA, coreA) = try makeVaultAndCore(label: "ckA", root: root)
        let (accountB, vaultB, coreB) = try makeVaultAndCore(label: "ckB", root: root)
        let api = StubTransport { _, _, _, _, _ in Data("{}".utf8) }
        let chatA = ChatSession(
            qualificationAPI: api, userID: "user_ck_a", ready: true,
            profile: ChatProfile(id: accountA, username: "cka", display_name: "A"), vault: vaultA)
        chatA.core = coreA
        let chatB = ChatSession(
            qualificationAPI: api, userID: "user_ck_b", ready: true,
            profile: ChatProfile(id: accountB, username: "ckb", display_name: "B"), vault: vaultB)
        chatB.core = coreB
        addTeardownBlock {
            try? chatA.close()
            try? chatB.close()
        }

        let bridge = CallKitBridge()
        var unboundAnswers = 0
        var unboundEnds = 0
        var unboundMutes = 0
        bridge.onUnboundAnswerCall = { _ in unboundAnswers += 1 }
        bridge.onUnboundEndCall = { _ in unboundEnds += 1 }
        bridge.onUnboundSetMuted = { _, _ in unboundMutes += 1 }

        let controllerA = VoiceCallController(
            chat: chatA, engine: StubVoiceEngine(), callKit: bridge, audioRouter: SpyAudioRouter(), autoSync: false)
        bridge.onStartOutgoing = { _ in }
        bridge.provider(bridge.cxProvider, didActivate: AVAudioSession.sharedInstance())
        for _ in 0..<20 where bridge.activeAudioSession == nil {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNotNil(bridge.activeAudioSession)

        controllerA.close()
        XCTAssertNil(bridge.onStartOutgoing)
        XCTAssertNil(bridge.onAnswerCall)
        XCTAssertNil(bridge.onEndCall)
        XCTAssertNil(bridge.onSetMuted)
        XCTAssertNil(bridge.onProviderDidReset)
        XCTAssertNil(bridge.onAudioSessionActivated)
        XCTAssertNil(bridge.onAudioSessionDeactivated)
        XCTAssertNil(bridge.activeAudioSession)
        XCTAssertNil(bridge.activeAudioCallID)

        let callUUID = UUID()
        bridge.recordIncomingAnswerAction(callUUID: callUUID)
        bridge.recordIncomingEndAction(callUUID: callUUID)
        bridge.recordIncomingMuteAction(callUUID: callUUID, muted: true)
        XCTAssertEqual(unboundAnswers, 1)
        XCTAssertEqual(unboundEnds, 1)
        XCTAssertEqual(unboundMutes, 1)

        // Seed queued audio activation AND Lock-Screen actions while unbound, then detach PushKitBridge when idle.
        XCTAssertTrue(bridge.hasQueuedActionsForTesting)
        bridge.provider(bridge.cxProvider, didActivate: AVAudioSession.sharedInstance())
        for _ in 0..<20 where bridge.activeAudioSession == nil {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNotNil(bridge.activeAudioSession)
        let pushKit = PushKitBridge(callKit: bridge)
        pushKit.detach()
        XCTAssertFalse(bridge.hasQueuedActionsForTesting, "PushKitBridge.detach must clear all queued CallKit state")
        XCTAssertNil(bridge.activeAudioSession)
        XCTAssertNil(bridge.activeAudioCallID)

        let routerB = SpyAudioRouter()
        let engineB = StubVoiceEngine()
        let controllerB = VoiceCallController(
            chat: chatB, engine: engineB, callKit: bridge, audioRouter: routerB, autoSync: false)
        XCTAssertEqual(routerB.callKitActivatedCount, 0)
        XCTAssertEqual(engineB.audioActivatedCount, 0)
        XCTAssertTrue(controllerB.orphanPendingCallKitAnswers.isEmpty)
        XCTAssertTrue(controllerB.orphanPendingCallKitEnds.isEmpty)
        XCTAssertTrue(controllerB.orphanPendingCallKitMutes.isEmpty)

        // Late close on Account A must NOT unbind Account B's active delegates.
        controllerA.close()
        XCTAssertNotNil(bridge.onAnswerCall)
        XCTAssertNotNil(bridge.onAudioSessionActivated)
        controllerB.close()
    }

    // MARK: - 9. AudioSessionCoordinator Any-Thread Deactivation TOCTOU

    private func enqueueOffActorDeactivation(thenBeginCallFor owner: AnyObject? = nil) {
        let passedAtomicCheck = DispatchSemaphore(value: 0)
        DispatchQueue.global(qos: .userInitiated).async {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread()
            passedAtomicCheck.signal()
        }
        passedAtomicCheck.wait()
        if let owner {
            AudioSessionCoordinator.beginCall(owner: owner)
        }
    }

    func testAudioSessionCoordinatorAnyThreadDeactivationRespectsActiveCallStartedBeforeMainActorRuns() async {
        final class CallOwnerToken {}
        let owner = CallOwnerToken()
        var deactivationCount = 0
        AudioSessionCoordinator.endCall(owner: owner)
        AudioSessionCoordinator.deactivateActionForTesting = { deactivationCount += 1 }
        addTeardownBlock {
            AudioSessionCoordinator.endCall(owner: owner)
            AudioSessionCoordinator.deactivateActionForTesting = nil
        }

        // Enqueue off-actor deactivation while call is inactive, then hold @MainActor to start the call
        // BEFORE the queued @MainActor deactivation task can execute.
        enqueueOffActorDeactivation(thenBeginCallFor: owner)

        try? await Task.sleep(for: .milliseconds(50))
        XCTAssertTrue(AudioSessionCoordinator.isCallActive)
        XCTAssertEqual(deactivationCount, 0, "Queued background deactivation must not deactivate a new active call")

        // Once the call ends, off-actor deactivation proceeds cleanly on @MainActor.
        AudioSessionCoordinator.endCall(owner: owner)
        enqueueOffActorDeactivation()
        try? await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(deactivationCount, 1)
    }
}
