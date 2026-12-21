import AVFAudio
import Foundation
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

extension I4AuthIsolationPrivacyTests {
    // MARK: - R2-1. Non-Call AudioSessionCoordinator Generation Guard

    private func enqueueOffActorDeactivationThenActivateNonCall() {
        let passedAtomicCheck = DispatchSemaphore(value: 0)
        DispatchQueue.global(qos: .userInitiated).async {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread()
            passedAtomicCheck.signal()
        }
        passedAtomicCheck.wait()
        AudioSessionCoordinator.markNonCallAudioActivated()
    }

    func testNonCallAudioSessionGenerationPreventsStaleDeactivationOfNewRecorder() async {
        final class Owner {}
        let owner = Owner()
        var deactivationCount = 0
        AudioSessionCoordinator.endCall(owner: owner)
        AudioSessionCoordinator.deactivateActionForTesting = { deactivationCount += 1 }
        addTeardownBlock {
            AudioSessionCoordinator.endCall(owner: owner)
            AudioSessionCoordinator.deactivateActionForTesting = nil
        }

        // Old recorder deinit passes atomic check while generation == G, then a new recorder activates (G+1)
        // before the queued @MainActor deactivation task runs.
        enqueueOffActorDeactivationThenActivateNonCall()
        try? await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(deactivationCount, 0, "Stale non-call deactivation must not turn off a newer recorder/player")

        // When no newer non-call activation occurs, deactivation executes normally.
        let passed = DispatchSemaphore(value: 0)
        DispatchQueue.global(qos: .userInitiated).async {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread()
            passed.signal()
        }
        waitForSemaphoreSync(passed)
        try? await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(deactivationCount, 1)
    }

    private func waitForSemaphoreSync(_ semaphore: DispatchSemaphore) {
        semaphore.wait()
    }

    // MARK: - R2-2. Cold-Launch nil -> chat Preserves Queued CallKit Actions

    func testColdLaunchDetachPreservesPushKitStateWhileSignOutDetachClearsIt() async throws {
        let callUUID = UUID()
        let push = PushNotifications(
            removeDeliveredNotificationsHandler: {},
            resetBadgeCountHandler: {}
        )
        let pushKit = PushKitBridge.shared
        push.detach(forcePushKitDetach: true)
        addTeardownBlock { push.detach(forcePushKitDetach: true) }

        // Cold-launch PushKit wake arrives while PushNotifications.chat == nil.
        _ = pushKit.handleIncomingVoipPush(ticket: nil, type: .voIP) {}
        CallKitBridge.shared.recordIncomingAnswerAction(callUUID: callUUID)
        XCTAssertTrue(CallKitBridge.shared.hasQueuedActionsForTesting)

        // ConnectedChatRoot cold-launch detach when chat == nil must NOT wipe queued CallKit state.
        push.detach()
        XCTAssertTrue(CallKitBridge.shared.hasQueuedActionsForTesting)

        // True sign-out / account deletion passes forcePushKitDetach: true and MUST wipe it.
        push.detach(forcePushKitDetach: true)
        XCTAssertFalse(CallKitBridge.shared.hasQueuedActionsForTesting)
        XCTAssertNil(CallKitBridge.shared.activeAudioSession)
        XCTAssertNil(CallKitBridge.shared.activeAudioCallID)
    }

    // MARK: - R2-3. CallKitBridge Reset Epoch Drops Delayed didActivate

    private func triggerDidActivateThenResetSync(_ bridge: CallKitBridge) {
        bridge.provider(bridge.cxProvider, didActivate: AVAudioSession.sharedInstance())
        bridge.resetTransientSessionState()
    }

    func testCallKitBridgeResetEpochDropsDelayedDidActivateTask() async {
        let bridge = CallKitBridge()
        var activatedCount = 0
        bridge.onAudioSessionActivated = { _ in activatedCount += 1 }
        triggerDidActivateThenResetSync(bridge)
        try? await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(activatedCount, 0, "Delayed didActivate captured before reset must be dropped")
        XCTAssertNil(bridge.activeAudioSession)
        XCTAssertFalse(bridge.hasQueuedActionsForTesting)
    }

    // MARK: - R2-4. Zalgo, U+2060, U+00AD, BiDi Range, C1 & Emoji-80 Sanitization

    func testSanitizeSealedSenderNameHandlesZalgoJoinersBiDiC1AndEmojiBoundary() {
        let zalgo = "Z" + String(repeating: "\u{0301}", count: 100) + "a" + String(repeating: "\u{0323}", count: 50)
        let cleanedZalgo = MessageJournal.sanitizeSealedSenderName(zalgo)
        XCTAssertEqual(cleanedZalgo, "Z\u{0301}\u{0301}a\u{0323}\u{0323}")

        let spoofed =
            "Al\u{2060}\u{00AD}\u{202A}\u{202B}\u{202C}\u{202D}\u{2067}\u{2068}\u{200E}\u{0085}\u{009B}ice"
        XCTAssertEqual(MessageJournal.sanitizeSealedSenderName(spoofed), "Al ice")

        // Exact grapheme 80 multi-scalar ZWJ family emoji stays intact (79 ASCII + 7 scalars = 86 <= 256).
        let family = "👨‍👩‍👧‍👦"
        let boundary = String(repeating: "A", count: 79) + family + "B"
        let cleanedBoundary = MessageJournal.sanitizeSealedSenderName(boundary)
        XCTAssertEqual(cleanedBoundary.count, 80)
        XCTAssertTrue(cleanedBoundary.hasSuffix(family))
        XCTAssertFalse(cleanedBoundary.hasSuffix("B"))
    }

    // MARK: - R2-5. Late Duplicate close() When delegateOwner == nil

    func testLateDuplicateControllerCloseDoesNotClearUnboundQueuedCallKitState() async throws {
        let root = try makeTempDir("dup-close")
        let (account, vault, core) = try makeVaultAndCore(label: "dup", root: root)
        let chat = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in Data("{}".utf8) },
            userID: "user_dup_i4", ready: true,
            profile: ChatProfile(id: account, username: "dup", display_name: "Dup"), vault: vault)
        chat.core = core
        addTeardownBlock { try? chat.close() }

        let bridge = CallKitBridge()
        let controller = VoiceCallController(
            chat: chat, engine: StubVoiceEngine(), callKit: bridge, audioRouter: SpyAudioRouter(), autoSync: false)
        controller.close()
        bridge.recordIncomingAnswerAction(callUUID: UUID())
        XCTAssertTrue(bridge.hasQueuedActionsForTesting)

        // Second close when delegateOwner == nil must NOT wipe newly queued unbound actions.
        controller.close()
        XCTAssertTrue(bridge.hasQueuedActionsForTesting)
    }

    // MARK: - R2-6. Opt-Out -> Re-Enable While Initial PUT In Flight (APNs & VoIP)

    func testOptOutThenReenableWhilePutInFlightRetriesAndRegistersSameToken() async throws {
        let root = try makeTempDir("optout-reenable")
        let (account, vault, core) = try makeVaultAndCore(label: "optout", root: root)
        let apnsGate = AsyncGate()
        let voipGate = AsyncGate()
        let apnsPutCount = LockedList<Int>()
        let voipPutCount = LockedList<Int>()
        let tokenHex = String(repeating: "cd", count: 32)
        let tokenData = Data(repeating: 0xCD, count: 32)

        let api = StubTransport { method, path, body, _, _ in
            if method == "PUT", path == "/v1/devices/push",
                let obj = body.flatMap({ try? JSONSerialization.jsonObject(with: $0) as? [String: Any] })
            {
                if obj["provider"] as? String == "apns_voip" {
                    let count = voipPutCount.snapshot.count + 1
                    voipPutCount.append(count)
                    if count == 1 { await voipGate.arriveAndWait() }
                } else {
                    let count = apnsPutCount.snapshot.count + 1
                    apnsPutCount.append(count)
                    if count == 1 { await apnsGate.arriveAndWait() }
                }
            }
            return Data("{}".utf8)
        }
        let chat = ChatSession(
            qualificationAPI: api, userID: "user_optout_i4", ready: true,
            profile: ChatProfile(id: account, username: "optout", display_name: "Opt"), vault: vault)
        chat.core = core
        addTeardownBlock { try? chat.close() }

        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .authorized) },
            registerRemoteNotificationsHandler: {},
            removeDeliveredNotificationsHandler: {},
            resetBadgeCountHandler: {},
            pushEnvironmentProvider: { "production" }
        )
        push.receivedToken(tokenData)
        let initialAPNs = Task { await push.attach(chat) }
        await apnsGate.waitUntilArrived()
        await push.disable()
        push.setEnabledForTesting(true)
        await apnsGate.open()
        await initialAPNs.value
        for _ in 0..<40 where push.registeredTokenForTesting != tokenHex {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(push.registeredTokenForTesting, tokenHex)
        XCTAssertGreaterThanOrEqual(apnsPutCount.snapshot.count, 2)
        push.detach()

        let bridge = PushKitBridge(callKit: SpyCallKit(), pushEnvironmentProvider: { "production" })
        bridge.receivedVoipToken(tokenHex)
        let initialVoIP = Task { await bridge.attach(chat, allowRegistration: true) }
        await voipGate.waitUntilArrived()
        await bridge.setRegistrationEnabled(false)
        await bridge.setRegistrationEnabled(true)
        await voipGate.open()
        await initialVoIP.value
        for _ in 0..<40 where bridge.registeredToken != tokenHex {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(bridge.registeredToken, tokenHex)
        XCTAssertGreaterThanOrEqual(voipPutCount.snapshot.count, 2)
        bridge.detach()
    }

    // MARK: - R2-7. confirmMediaCapability Single-Bump & Legacy 3-Arg CallKit Fail-Closed

    func testConfirmMediaCapabilitySingleBumpAndLegacyCallKitFailClosed() async throws {
        let root = try makeTempDir("single-bump")
        let (account, vault, core) = try makeVaultAndCore(label: "bump", root: root)
        let peer = UUID()
        let capGate = AsyncGate()
        try vault.transaction { try MessageRequests.markAcceptedInTransaction(vault, peer: peer) }
        let media = try CiphertextTransport(endpoint: URL(string: "https://example.invalid")!) { _ in "tok" }
        let api = StubTransport { method, path, _, _, _ in
            if method == "GET", path == "/v1/media/capability/" + peer.uuidString.lowercased() {
                await capGate.arriveAndWait()
                return Data(#"{"version":1,"device_id":"\#(UUID().uuidString.lowercased())"}"#.utf8)
            }
            return Data("{}".utf8)
        }
        let chat = ChatSession(
            qualificationAPI: api, userID: "user_bump_i4", ready: true,
            profile: ChatProfile(id: account, username: "bump", display_name: "Bump"), vault: vault)
        chat.core = core
        chat.acceptedPeers = [peer]
        chat.mediaOverride = media
        addTeardownBlock { try? chat.close() }

        let initialEpoch = chat.mediaCapabilityEpochs[peer, default: 0]
        let task = Task { try await chat.confirmMediaCapability(peer) }
        await capGate.waitUntilArrived()
        chat.invalidatePeerTrustDerivedCaches(peer)
        XCTAssertEqual(chat.mediaCapabilityEpochs[peer, default: 0], initialEpoch + 1)
        await capGate.open()
        do {
            try await task.value
            XCTFail("Stale capability must throw peer_media_unavailable")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "peer_media_unavailable")
        }
        XCTAssertEqual(
            chat.mediaCapabilityEpochs[peer, default: 0], initialEpoch + 1,
            "Stale rejection must not double-bump mediaCapabilityEpochs")
        XCTAssertFalse(CallKitBridge.legacyOutgoingPreviewsAllowed)
    }

    // MARK: - R2-8. Detached Stale Session 401 & signOutWithPushCleanup Account B Guard

    func testDetachedSessionErrorsDoNotClearAccountBAndPushCleanupClosesStaleChat() async throws {
        let root = try makeTempDir("stale-401")
        let (accountA, vaultA, coreA) = try makeVaultAndCore(label: "staleA", root: root)
        let (accountB, vaultB, coreB) = try makeVaultAndCore(label: "liveB", root: root)
        let deleteGate = AsyncGate()
        var deliveredClearCount = 0
        let push = PushNotifications(
            removeDeliveredNotificationsHandler: { deliveredClearCount += 1 },
            resetBadgeCountHandler: {}
        )

        let apiA = StubTransport { method, path, _, _, _ in
            if method == "DELETE", path == "/v1/devices/push" {
                await deleteGate.arriveAndWait()
                return Data("{}".utf8)
            }
            if path == "/v1/revoked" {
                throw ServiceFailure(status: 403, code: "device_revoked")
            }
            return Data("{}".utf8)
        }
        let chatA = ChatSession(
            qualificationAPI: apiA, userID: "user_stale_a", ready: true,
            profile: ChatProfile(id: accountA, username: "stalea", display_name: "A"), vault: vaultA)
        chatA.core = coreA
        let chatB = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in Data("{}".utf8) },
            userID: "user_live_b", ready: true,
            profile: ChatProfile(id: accountB, username: "liveb", display_name: "B"), vault: vaultB)
        chatB.core = coreB
        addTeardownBlock {
            PushNotifications.shared.detach(forcePushKitDetach: true)
            try? chatA.close()
            try? chatB.close()
        }

        // Detached Account A hitting device_revoked must NOT wipe Account B's outside previews,
        // whereas matching Account B clears cleanly.
        await push.attach(chatB)
        XCTAssertTrue(push.attachedChatForTesting === chatB)
        push.clearOutsidePreviewsIfMatching(chatA)
        XCTAssertEqual(deliveredClearCount, 0)
        push.clearOutsidePreviewsIfMatching(chatB)
        XCTAssertEqual(deliveredClearCount, 1)

        // If a new session commits while signOutWithPushCleanup(chat: chatA) waits on DELETE,
        // chatA MUST close without wiping the newly committed session.
        let auth = try makeAuth(userID: "user_stale_a")
        let signOutTask = Task { await auth.signOutWithPushCleanup(chat: chatA, timeoutSeconds: 2.5) }
        await deleteGate.waitUntilArrived()
        let freshCommitted = try auth.commitVerifiedSession(
            userID: "user_stale_a", accessToken: "tok-a-fresh", refreshToken: "ref-a-fresh",
            clientID: IdentityAuthority.fallsoftVipiProduction.clientID,
            expectedUser: nil, startedGeneration: auth.currentSessionGeneration())
        XCTAssertTrue(freshCommitted)
        await deleteGate.open()
        await signOutTask.value
        XCTAssertTrue(chatA.closed, "Stale chatA must be closed when sessionGeneration changed during push cleanup")
        XCTAssertEqual(
            auth.session?.accessToken, "tok-a-fresh",
            "New session committed during stale push cleanup must survive")
    }
}
