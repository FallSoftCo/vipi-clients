import AVFoundation
import Foundation
import PushKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor
private final class I15StubTransport: ChatTransport {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        if method == "GET" && path == "/v1/messages/pending" {
            return try JSONDecoder().decode(T.self, from: Data(#"{"messages":[],"next_cursor":null}"#.utf8))
        }
        if method == "POST" && path.hasSuffix("/receipts") {
            return try JSONDecoder().decode(T.self, from: Data(#"{"acknowledged":[],"read":[]}"#.utf8))
        }
        throw ServiceFailure(status: 404, code: "unexpected_route")
    }
}

@MainActor
private final class I15SpyCallKit: CallKitManaging {
    var onStartOutgoing: ((UUID) -> Void)?
    var onAnswerCall: ((UUID) -> Void)?
    var onEndCall: ((UUID) -> Void)?
    var onSetMuted: ((UUID, Bool) -> Void)?
    var onProviderDidReset: (() -> Void)?
    var onAudioSessionActivated: ((AVAudioSession) -> Void)?
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

    private(set) var reportedIncoming: [UUID] = []
    private(set) var updatedCalls: [(UUID, String, String)] = []
    private(set) var endedCalls: [(UUID, CallHangupReason)] = []
    private(set) var discardedUUIDs: [UUID] = []

    func reportIncomingCallSynchronously(
        callUUID: UUID, peerDisplayName: String, peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        reportedIncoming.append(callUUID)
        completion(nil)
    }

    func reportIncomingVoipCall(
        callUUID: UUID, placeholderName: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        reportedIncoming.append(callUUID)
        completion(nil)
    }

    func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
        updatedCalls.append((callUUID, peerDisplayName, peerHandle))
    }

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {}
    func requestStartOutgoingCall(
        callUUID: UUID, peerDisplayName: String, peerHandle: String, previewsAllowed: Bool
    ) {}
    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
        completion(nil)
    }
    func reportOutgoingCallConnecting(callUUID: UUID) {}
    func reportOutgoingCallConnected(callUUID: UUID) {}
    func requestEndCall(callUUID: UUID) {}
    func requestSetMuted(callUUID: UUID, muted: Bool) {}

    func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {
        endedCalls.append((callUUID, reason))
    }

    func discardQueuedActions(for callUUID: UUID) {
        discardedUUIDs.append(callUUID)
    }
}

private final class I15OfferFetchGate: @unchecked Sendable {
    private let lock = NSLock()
    private var entered = false
    private var enterWaiter: CheckedContinuation<Void, Never>?
    private var releaseWaiter: CheckedContinuation<PushKitBridge.HeadlessVoipOffer?, Never>?
    private var pendingRelease: PushKitBridge.HeadlessVoipOffer??

    func waitUntilEntered() async {
        let alreadyEntered = lock.withLock { entered }
        if alreadyEntered { return }
        await withCheckedContinuation { continuation in
            let resumeNow = lock.withLock { () -> Bool in
                if entered { return true }
                enterWaiter = continuation
                return false
            }
            if resumeNow { continuation.resume() }
        }
    }

    func fetch() async -> PushKitBridge.HeadlessVoipOffer? {
        let waiterToResume = lock.withLock { () -> CheckedContinuation<Void, Never>? in
            entered = true
            let w = enterWaiter
            enterWaiter = nil
            return w
        }
        waiterToResume?.resume()
        return await withCheckedContinuation { continuation in
            let immediate = lock.withLock { () -> PushKitBridge.HeadlessVoipOffer?? in
                if let val = pendingRelease {
                    pendingRelease = nil
                    return val
                }
                releaseWaiter = continuation
                return nil
            }
            if let immediate {
                continuation.resume(returning: immediate)
            }
        }
    }

    func release(with offer: PushKitBridge.HeadlessVoipOffer?) {
        let waiter = lock.withLock { () -> CheckedContinuation<PushKitBridge.HeadlessVoipOffer?, Never>? in
            if let w = releaseWaiter {
                releaseWaiter = nil
                return w
            }
            pendingRelease = .some(offer)
            return nil
        }
        waiter?.resume(returning: offer)
    }
}

private final class I15ReceiptGate: @unchecked Sendable {
    private let lock = NSLock()
    private var callCount = 0
    private var enteredWaiter: CheckedContinuation<Void, Never>?
    private var releaseWaiter: CheckedContinuation<ChatReadReply, Never>?

    var calls: Int { lock.withLock { callCount } }

    func waitUntilFirstCallEntered() async {
        let alreadyEntered = lock.withLock { callCount >= 1 }
        if alreadyEntered { return }
        await withCheckedContinuation { continuation in
            let resumeNow = lock.withLock { () -> Bool in
                if callCount >= 1 { return true }
                enteredWaiter = continuation
                return false
            }
            if resumeNow { continuation.resume() }
        }
    }

    func handle(peer: UUID, seen: [UUID], check: [UUID]) async -> ChatReadReply {
        let currentCall = lock.withLock { () -> Int in
            callCount += 1
            return callCount
        }
        if currentCall == 1 {
            let waiter = lock.withLock { () -> CheckedContinuation<Void, Never>? in
                let w = enteredWaiter
                enteredWaiter = nil
                return w
            }
            waiter?.resume()
            return await withCheckedContinuation { continuation in
                lock.withLock { releaseWaiter = continuation }
            }
        }
        return ChatReadReply(acknowledged: seen, read: check)
    }

    func releaseFirstCall(with reply: ChatReadReply) {
        let waiter = lock.withLock { () -> CheckedContinuation<ChatReadReply, Never>? in
            let w = releaseWaiter
            releaseWaiter = nil
            return w
        }
        waiter?.resume(returning: reply)
    }
}

final class I15NeonAuditFixesTests: XCTestCase {
    private static let validSha256 =
        "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF"

    private static let validSDP =
        [
            "v=0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "a=ice-ufrag:ufrag1234",
            "a=ice-pwd:password12345678901234",
            "a=fingerprint:sha-256 \(validSha256)",
            "a=rtpmap:111 opus/48000/2"
        ].joined(separator: "\r\n") + "\r\n"

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("i15-\(label)-\(UUID().uuidString)", isDirectory: true)
            .standardizedFileURL.resolvingSymlinksInPath()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    @MainActor
    private func makeChatFixture(label: String) throws -> (account: UUID, vault: MessageVault, chat: ChatSession) {
        let root = try makeTempDir(label)
        let account = UUID()
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let chat = try ChatSession(api: I15StubTransport(), userID: account.uuidString)
        chat.vault = vault
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        chat.profile = ChatProfile(id: account, username: "i15user", display_name: "I15 User")
        chat.ready = true
        addTeardownBlock {
            Task { @MainActor in
                try? chat.close()
                try? vault.close()
                KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            }
        }
        return (account, vault, chat)
    }

    @MainActor
    private func waitUntil(
        timeoutMs: Int = 2_000, _ condition: @MainActor () -> Bool
    ) async -> Bool {
        let iterations = max(1, timeoutMs / 10)
        for _ in 0..<iterations {
            if condition() { return true }
            try? await Task.sleep(for: .milliseconds(10))
        }
        return condition()
    }

    // MARK: - 1. P1 Path A: handleNSEVaultCommit / reloadAsync / reloadSavedGroupsAsync background guard

    @MainActor
    func testHandleNSEVaultCommitWhileBackgroundedDoesNotReopenVault() async throws {
        let (_, vault, chat) = try makeChatFixture(label: "nse-bg")
        try vault.transaction { try vault.put("local", "seed", Data("1".utf8)) }
        let core = try XCTUnwrap(chat.core)
        try chat.openGroups(vault, core: core)
        let groups = try XCTUnwrap(chat.groups)

        chat.prepareForBackgroundSuspension()
        await chat.backgroundSuspendTask?.value
        XCTAssertFalse(vault.isHandleOpen, "Background suspension must close MessageVault handle")

        let chatRevisionBefore = chat.revision
        let groupsRevisionBefore = groups.revision

        await chat.handleNSEVaultCommit()
        XCTAssertFalse(vault.isHandleOpen, "handleNSEVaultCommit while backgrounded must not reopen MessageVault")
        XCTAssertEqual(chat.revision, chatRevisionBefore)
        XCTAssertEqual(groups.revision, groupsRevisionBefore)

        try await chat.reloadAsync(abortIfBackgrounded: true)
        XCTAssertFalse(vault.isHandleOpen, "reloadAsync(abortIfBackgrounded: true) must not reopen MessageVault")
        let bgGate = chat.backgroundGate
        await groups.reloadSavedGroupsAsync(shouldAbort: { bgGate.isInBackground })
        XCTAssertFalse(vault.isHandleOpen, "reloadSavedGroupsAsync while backgrounded must not reopen MessageVault")

        // Positive control: foreground resume re-enables handleNSEVaultCommit() normally.
        chat.cancelPendingBackgroundSuspension()
        await chat.handleNSEVaultCommit()
        XCTAssertTrue(vault.isHandleOpen, "handleNSEVaultCommit in foreground must run and open MessageVault")
        XCTAssertGreaterThan(chat.revision, chatRevisionBefore)
        XCTAssertGreaterThan(groups.revision, groupsRevisionBefore)
    }

    // MARK: - 2. P1 Path B: ChatActivityEvents paused on background suspension, resumes on foreground

    @MainActor
    func testActivityFlushPausedOnBackgroundSuspensionDoesNotReopenVaultAndResumesOnForeground() async throws {
        let (account, vault, chat) = try makeChatFixture(label: "activity-bg")
        let peer = UUID()
        chat.acceptedPeers = [peer]

        let incoming = StoredChat(
            envelope: ChatEnvelope(
                id: UUID(), sender: peer, recipient: account, createdAt: 1,
                type: 3, ciphertext: Data([3])),
            text: "incoming", state: "delivered")
        let outgoing = StoredChat(
            envelope: ChatEnvelope(
                id: UUID(), sender: account, recipient: peer, createdAt: 2,
                type: 3, ciphertext: Data([3])),
            text: "outgoing", state: "accepted")
        try vault.transaction {
            try vault.put("incoming", incoming.envelope.id.uuidString.lowercased(), JSONEncoder().encode(incoming))
            try vault.put("outgoing", outgoing.envelope.id.uuidString.lowercased(), JSONEncoder().encode(outgoing))
        }

        let gate = I15ReceiptGate()
        let bgGate = chat.backgroundGate
        var changedCount = 0
        let activity = ChatActivityEvents(
            vault: vault,
            eligible: { $0 == peer },
            sendTyping: { _, _ in },
            receipts: { recipient, seen, check in
                await gate.handle(peer: recipient, seen: seen, check: check)
            },
            changed: { [weak chat] in
                guard let chat, !chat.isInBackground else { return }
                changedCount += 1
            },
            isBackgrounded: { bgGate.isInBackground })
        chat.activity = activity

        activity.visible(peer, incoming: [incoming.envelope.id], outgoing: [outgoing.envelope.id])
        await gate.waitUntilFirstCallEntered()
        XCTAssertEqual(gate.calls, 1)

        // Background while receipt HTTP round-trip is actively suspended in flight.
        chat.prepareForBackgroundSuspension()
        await chat.backgroundSuspendTask?.value
        XCTAssertFalse(vault.isHandleOpen, "Background suspension must close MessageVault handle")

        // Return the in-flight receipt reply while still backgrounded.
        gate.releaseFirstCall(with: ChatReadReply(acknowledged: [incoming.envelope.id], read: [outgoing.envelope.id]))
        try await Task.sleep(for: .milliseconds(150))
        XCTAssertFalse(
            vault.isHandleOpen,
            "In-flight ChatActivityEvents receipt flush completing in background must NOT reopen MessageVault")
        XCTAssertEqual(changedCount, 0, "changed() must NOT fire while backgrounded")

        // Returning to foreground resumes the interrupted flush and persists the read receipt.
        chat.cancelPendingBackgroundSuspension()
        let resumed = await waitUntil(timeoutMs: 2_500) {
            gate.calls >= 2 && changedCount == 1
        }
        XCTAssertTrue(resumed, "Foreground resume must re-run interrupted activity flush")
        XCTAssertTrue(vault.isHandleOpen)
        let journal = MessageJournal(vault: vault)
        XCTAssertEqual(try journal.outgoing(outgoing.envelope.id)?.state, "read")
        let pendingLeft = try vault.readTransaction {
            try vault.get("read-pending", "q." + incoming.envelope.id.uuidString.lowercased())
        }
        XCTAssertNil(pendingLeft)
    }

    // MARK: - 3. P2: PushKitBridge providerDidReset mid-fetch + attach() race

    @MainActor
    func testPushKitProviderResetMidFetchFollowedByAttachDoesNotAdoptClearedCall() async throws {
        let (_, _, liveChat) = try makeChatFixture(label: "pushkit-reset-race")
        let peer = UUID()
        liveChat.acceptedPeers = [peer]
        let spyKit = I15SpyCallKit()
        let voiceCalls = VoiceCallController(chat: liveChat, callKit: spyKit, autoSync: false)
        liveChat.voiceCalls = voiceCalls
        defer {
            voiceCalls.teardownCall(reason: .completed, notifyPeer: false, callKitAction: .none)
        }

        let ticket = String(repeating: "r", count: 96)
        let wallNow = Int64(Date().timeIntervalSince1970 * 1_000)
        let callID = UUID()
        let signal = try XCTUnwrap(CallSignalPayload.makeOffer(callID: callID, sdp: Self.validSDP, sentAtMs: wallNow))
        let offer = PushKitBridge.HeadlessVoipOffer(
            callID: callID, peerName: "Alice", peerHandle: "alice",
            peer: peer, signal: signal, previewsAllowed: true)

        let fetchGate = I15OfferFetchGate()
        let bridge = PushKitBridge(
            callKit: spyKit,
            headlessOfferFetcher: { _ in await fetchGate.fetch() },
            clockMs: { 10_000 },
            wallClockMs: { wallNow })

        let resolvedDone = expectation(description: "reset VoIP push completed")
        let uuid = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) { resolvedDone.fulfill() })
        await fetchGate.waitUntilEntered()
        XCTAssertNotNil(bridge.pendingColdLaunchCalls[uuid])

        // Provider resets mid-fetch, then ChatSession attaches before the fetch returns (sessionEpoch stays 0).
        bridge.handleCallKitProviderDidReset()
        XCTAssertTrue(bridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertTrue(spyKit.discardedUUIDs.contains(uuid))
        await bridge.attach(liveChat, allowRegistration: false)

        fetchGate.release(with: offer)
        await fulfillment(of: [resolvedDone], timeout: 2.0)
        try await Task.sleep(for: .milliseconds(60))

        XCTAssertNil(
            voiceCalls.activeCall,
            "Cleared CallKit UUID from before providerDidReset must never be adopted into incomingRinging")
        XCTAssertFalse(liveChat.hasActiveVoiceCall)
        XCTAssertTrue(spyKit.updatedCalls.isEmpty)
        XCTAssertTrue(spyKit.endedCalls.isEmpty)

        // Positive control: identical fetch -> attach -> resolve sequence without providerDidReset adopts normally.
        let controlSpy = I15SpyCallKit()
        let (_, _, controlChat) = try makeChatFixture(label: "pushkit-control")
        controlChat.acceptedPeers = [peer]
        let controlVoice = VoiceCallController(chat: controlChat, callKit: controlSpy, autoSync: false)
        controlChat.voiceCalls = controlVoice
        defer {
            controlVoice.teardownCall(reason: .completed, notifyPeer: false, callKitAction: .none)
        }
        let controlGate = I15OfferFetchGate()
        let controlBridge = PushKitBridge(
            callKit: controlSpy,
            headlessOfferFetcher: { _ in await controlGate.fetch() },
            clockMs: { 10_000 },
            wallClockMs: { wallNow })
        let controlDone = expectation(description: "control VoIP push completed")
        let controlCallID = UUID()
        let controlSignal = try XCTUnwrap(
            CallSignalPayload.makeOffer(callID: controlCallID, sdp: Self.validSDP, sentAtMs: wallNow))
        let controlOffer = PushKitBridge.HeadlessVoipOffer(
            callID: controlCallID, peerName: "Alice", peerHandle: "alice",
            peer: peer, signal: controlSignal, previewsAllowed: true)

        _ = try XCTUnwrap(
            controlBridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) { controlDone.fulfill() })
        await controlGate.waitUntilEntered()
        await controlBridge.attach(controlChat, allowRegistration: false)
        controlGate.release(with: controlOffer)
        await fulfillment(of: [controlDone], timeout: 2.0)

        XCTAssertEqual(controlVoice.activeCall?.callID, controlCallID)
        XCTAssertEqual(controlVoice.activeCall?.state, .incomingRinging)
    }

    // MARK: - 4. P2: Rapid scroll visible() never drops earlier un-noted incoming IDs

    @MainActor
    func testVisibleRapidScrollNotesAllIncomingMessagesAndIdlePauseDoesNotDirty() async throws {
        let (account, vault, chat) = try makeChatFixture(label: "activity-rapid-scroll")
        let peer = UUID()
        chat.acceptedPeers = [peer]

        func makeIncoming(at timestamp: Int64) -> StoredChat {
            StoredChat(
                envelope: ChatEnvelope(
                    id: UUID(), sender: peer, recipient: account, createdAt: timestamp,
                    type: 3, ciphertext: Data([3])),
                text: "msg-\(timestamp)", state: "delivered")
        }
        let m1 = makeIncoming(at: 1)
        let m2 = makeIncoming(at: 2)
        let m3 = makeIncoming(at: 3)
        try vault.transaction {
            for item in [m1, m2, m3] {
                try vault.put("incoming", item.envelope.id.uuidString.lowercased(), JSONEncoder().encode(item))
            }
        }

        var receiptCalls = 0
        var seenInReceipts = Set<UUID>()
        let activity = ChatActivityEvents(
            vault: vault,
            eligible: { $0 == peer },
            sendTyping: { _, _ in },
            receipts: { _, seen, check in
                receiptCalls += 1
                seenInReceipts.formUnion(seen)
                // Keep receipts unacknowledged initially so we can inspect read-pending before flush clears it.
                return ChatReadReply(acknowledged: [], read: check)
            },
            changed: {},
            isBackgrounded: { [bgGate = chat.backgroundGate] in bgGate.isInBackground })
        chat.activity = activity
        defer { activity.close() }

        // Back-to-back rapid scroll calls before noteTask #1 can execute ledger.note([m1, m2]).
        activity.visible(peer, incoming: [m1.envelope.id, m2.envelope.id], outgoing: [])
        activity.visible(peer, incoming: [m1.envelope.id, m2.envelope.id, m3.envelope.id], outgoing: [])

        let expectedIDs = Set([m1.envelope.id, m2.envelope.id, m3.envelope.id])
        let allNoted = await waitUntil(timeoutMs: 2_000) {
            let stored =
                (try? vault.readTransaction {
                    try expectedIDs.filter { id in
                        try vault.get("read-pending", "q." + id.uuidString.lowercased()) != nil
                    }
                }) ?? []
            return stored.count == 3
        }
        XCTAssertTrue(allNoted, "Rapid scroll must persist ALL of m1, m2, and m3 to read-pending")
        let flushed = await waitUntil(timeoutMs: 2_000) { receiptCalls == 1 }
        XCTAssertTrue(flushed)
        XCTAssertEqual(seenInReceipts, expectedIDs)

        // Idle pause + resume after noteTask & worker have finished must not trigger a spurious flush.
        activity.pauseForBackground()
        activity.resumeFromBackground()
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertEqual(receiptCalls, 1, "Idle pause/resume must not needlessly mark activity dirty")
    }
}
