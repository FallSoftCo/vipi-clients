import Foundation
import LibSignalClient
import VipiCore
import XCTest
import os

@testable import Vipi

@MainActor
private final class I16ScriptedTransport: ChatTransport {
    struct RecordedRequest: Sendable {
        let method: String
        let path: String
        let body: Data?
    }

    private(set) var requests: [RecordedRequest] = []
    var handler: (@MainActor (RecordedRequest) async throws -> Data)?

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        let req = RecordedRequest(method: method, path: path, body: body)
        requests.append(req)
        let data: Data
        if let handler {
            data = try await handler(req)
        } else if method == "GET" && path == "/v1/messages/pending" {
            data = Data(#"{"messages":[],"next_cursor":null}"#.utf8)
        } else if method == "POST" && path == "/v1/messages" {
            data = Data(#"{"state":"accepted"}"#.utf8)
        } else {
            throw ServiceFailure(status: 404, code: "unexpected_route")
        }
        return try JSONDecoder().decode(T.self, from: data)
    }
}

private final class I16AsyncGate: @unchecked Sendable {
    private let lock = NSLock()
    private var enterCount = 0
    private var enteredTexts: [String] = []
    private var enterWaiter: (target: Int, continuation: CheckedContinuation<Void, Never>)?
    private var releaseWaiters: [CheckedContinuation<Void, Never>] = []
    private var releasedAll = false

    var count: Int { lock.withLock { enterCount } }
    var texts: [String] { lock.withLock { enteredTexts } }

    func waitUntilEntered(count target: Int = 1) async {
        let already = lock.withLock { enterCount >= target }
        if already { return }
        await withCheckedContinuation { continuation in
            let resumeNow = lock.withLock { () -> Bool in
                if enterCount >= target { return true }
                enterWaiter = (target: target, continuation: continuation)
                return false
            }
            if resumeNow { continuation.resume() }
        }
    }

    func enterAndWait(label: String) async {
        let waiterToResume = lock.withLock { () -> CheckedContinuation<Void, Never>? in
            enterCount += 1
            enteredTexts.append(label)
            if let waiter = enterWaiter, enterCount >= waiter.target {
                enterWaiter = nil
                return waiter.continuation
            }
            return nil
        }
        waiterToResume?.resume()
        let shouldWait = lock.withLock { !releasedAll }
        guard shouldWait else { return }
        await withCheckedContinuation { continuation in
            let resumeNow = lock.withLock { () -> Bool in
                if releasedAll { return true }
                releaseWaiters.append(continuation)
                return false
            }
            if resumeNow { continuation.resume() }
        }
    }

    func releaseAll() {
        let waiters = lock.withLock { () -> [CheckedContinuation<Void, Never>] in
            releasedAll = true
            let all = releaseWaiters
            releaseWaiters.removeAll()
            return all
        }
        for waiter in waiters { waiter.resume() }
    }
}

final class I16CarbonAuditFixesTests: XCTestCase {
    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("i16-\(label)-\(UUID().uuidString)", isDirectory: true)
            .standardizedFileURL.resolvingSymlinksInPath()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    @MainActor
    private func makeChatFixture(
        label: String, transport: I16ScriptedTransport = I16ScriptedTransport()
    ) throws -> (account: UUID, vault: MessageVault, chat: ChatSession, transport: I16ScriptedTransport) {
        let root = try makeTempDir(label)
        let account = UUID()
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let chat = try ChatSession(api: transport, userID: account.uuidString.lowercased())
        chat.vault = vault
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        chat.profile = ChatProfile(id: account, username: "i16user", display_name: "I16 User")
        chat.ready = true
        addTeardownBlock {
            Task { @MainActor in
                try? chat.close()
                try? vault.close()
                KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            }
        }
        return (account, vault, chat, transport)
    }

    private func makeCertificate(
        senderUUID: UUID, identityPub: PublicKey, trustRootPriv: PrivateKey, expiresMs: UInt64
    ) throws -> Data {
        let serverPriv = PrivateKey.generate()
        let serverCert = try ServerCertificate(keyId: 1, publicKey: serverPriv.publicKey, trustRoot: trustRootPriv)
        let senderAddr = try SealedSenderAddress(e164: nil, uuidString: senderUUID.uuidString.lowercased(), deviceId: 1)
        let senderCert = try SenderCertificate(
            sender: senderAddr, publicKey: identityPub, expiration: expiresMs,
            signerCertificate: serverCert, signerKey: serverPriv)
        return senderCert.serialize()
    }

    private func makeClaim(
        peer: UUID, deviceID: UUID, pub: KeyPublication, requestID: UUID = UUID()
    ) -> ClaimedKeys {
        ClaimedKeys(
            request_id: requestID, user_id: peer, device_id: deviceID, signal_device_id: 1,
            registration_id: pub.registration_id, identity_key: pub.identity_key,
            signed: pub.signed, one_time: pub.one_time.first, last_resort_kem: pub.last_resort_kem)
    }

    private struct SealedPairFixture {
        let root: URL
        let alice: UUID
        let bob: UUID
        let aliceVault: MessageVault
        let bobVault: MessageVault
        let aliceCore: MessagingCore
        let bobCore: MessagingCore
        let nowMs: Int64
        let cleanup: () -> Void
    }

    private func makeSealedPairFixture(prefix: String) throws -> SealedPairFixture {
        let alice = UUID()
        let bob = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let expiresMs = UInt64(nowMs) + 86_400_000
        let root = try makeTempDir(prefix)
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]
        let aliceVault = try MessageVault(account: alice, directory: root)
        let bobVault = try MessageVault(account: bob, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        let bobPub = try bobCore.keys.publication(now: nowMs)
        let alicePub = try aliceCore.keys.publication(now: nowMs)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: makeClaim(peer: bob, deviceID: bobCore.device.id, pub: bobPub, requestID: reqID))

        let aliceCert = try makeCertificate(
            senderUUID: alice, identityPub: try PublicKey(alicePub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        let bobCert = try makeCertificate(
            senderUUID: bob, identityPub: try PublicKey(bobPub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try aliceCore.keys.saveSenderCertificate(aliceCert, expiresMs: expiresMs, serverNowMs: nowMs)
        try bobCore.keys.saveSenderCertificate(bobCert, expiresMs: expiresMs, serverNowMs: nowMs)

        try aliceVault.transaction {
            try aliceVault.put("local", "registered-device", Data(aliceCore.device.id.uuidString.lowercased().utf8))
            try aliceVault.put("local", "initialized", Data([1]))
            try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob)
        }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "initialized", Data([1]))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
        }

        let helloID = UUID()
        let routed = try aliceCore.queue(
            id: helloID, peer: bob, text: "Hello", createdAt: nowMs, now: nowMs, senderName: "Alice")
        let wire = RoutedMessage.Received(
            id: helloID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs),
            cipher_type: 4, ciphertext: routed.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: nowMs)
        _ = try bobCore.receiveIncoming(wire, account: bob, now: nowMs)

        let cleanup = {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
        return SealedPairFixture(
            root: root, alice: alice, bob: bob, aliceVault: aliceVault, bobVault: bobVault,
            aliceCore: aliceCore, bobCore: bobCore, nowMs: nowMs, cleanup: cleanup)
    }

    @MainActor
    private func waitUntil(timeoutMs: Int = 2_500, _ condition: @MainActor () -> Bool) async -> Bool {
        let iterations = max(1, timeoutMs / 10)
        for _ in 0..<iterations {
            if condition() { return true }
            try? await Task.sleep(for: .milliseconds(10))
        }
        return condition()
    }

    // MARK: - 1. P1 0xdead10cc Path 1: ConversationImmersion warmTask / inFlight / cacheWriteTail / arrival.load

    @MainActor
    func testImmersionWarmTaskAndCacheWritePausedOnBackgroundDoNotReopenVault() async throws {
        let (account, vault, chat, _) = try makeChatFixture(label: "immersion-bg")
        let peer = UUID()
        let m1ID = UUID()
        let m2ID = UUID()
        let m1 = StoredChat(
            envelope: ChatEnvelope(
                id: m1ID, sender: peer, recipient: account, createdAt: 1, type: 3, ciphertext: Data([1])),
            text: "Hello warm message", state: "delivered")
        let m2 = StoredChat(
            envelope: ChatEnvelope(
                id: m2ID, sender: peer, recipient: account, createdAt: 2, type: 3, ciphertext: Data([2])),
            text: "Background arrival message", state: "delivered")
        try vault.transaction {
            try vault.put("incoming", m1ID.uuidString.lowercased(), JSONEncoder().encode(m1))
            try vault.put("incoming", m2ID.uuidString.lowercased(), JSONEncoder().encode(m2))
        }

        let translateGate = I16AsyncGate()
        defer { translateGate.releaseAll() }
        let pair = TranslationPair(source: "en", target: "es")
        let services = MessageTranslationServices(
            status: { _ in .installed },
            translate: { text, _ in
                await translateGate.enterAndWait(label: text)
                return "ES:" + text
            })
        chat.translationServices = services
        chat.translationSource = "en"
        chat.translationDefaultTarget = "es"
        chat.translationMode = .fullMessages
        let owner = try XCTUnwrap(chat.owner(for: pair))
        await owner.configure(pair: pair, mode: .fullMessages)
        chat.translationOwner = owner

        var capturedArrivals: [ChatMessageArrival] = []
        _ = chat.observeNewMessages { capturedArrivals.append($0) }

        // Trigger warmTask via messageCommitted; wait until warmTask loads m1 and suspends inside translate.
        chat.messageCommitted(ChatMessageArrival(id: m1ID.uuidString, text: m1.text, peer: peer))
        await translateGate.waitUntilEntered(count: 1)
        XCTAssertNotNil(owner.warmTask)
        let firstArrival = try XCTUnwrap(capturedArrivals.first)

        // Block cacheWriter briefly so a real saveTranslation() writeTask is queued in cacheWriteTail on background.
        let writerEntered = OSAllocatedUnfairLock(initialState: false)
        let writerRelease = DispatchSemaphore(value: 0)
        defer { writerRelease.signal() }
        let writerBlocker = Task.detached {
            _ = await owner.cacheWriter.run {
                writerEntered.withLock { $0 = true }
                writerRelease.wait()
            }
        }
        let entered = await waitUntil(timeoutMs: 2_000) { writerEntered.withLock { $0 } }
        XCTAssertTrue(entered)
        let pendingSaveID = owner.identity(messageID: "pending-save", text: "Queued cache write")
        let pendingSaveValue = FullMessageTranslation(
            original: "Queued cache write", practiceText: "ES:Queued cache write",
            meaningText: "Queued cache write", inputLanguage: "en",
            practiceLanguage: "es", meaningLanguage: "en")
        owner.saveTranslation(pendingSaveValue, identity: pendingSaveID)

        // Suspend vault while warmTask, inFlight, and cacheWriteTail are all active.
        chat.prepareForBackgroundSuspension()
        await chat.backgroundSuspendTask?.value
        XCTAssertFalse(vault.isHandleOpen, "Background suspension must close MessageVault handle")
        XCTAssertNil(owner.warmTask, "pauseForBackground must cancel warmTask")
        XCTAssertTrue(owner.inFlight.isEmpty, "pauseForBackground must cancel inFlight translation tasks")

        // Defense-in-depth: shouldAbort blocks reopen under MessageVault.lock.
        XCTAssertThrowsError(try vault.readTransaction(shouldAbort: { true }) { try vault.ids("incoming") })
        XCTAssertFalse(vault.isHandleOpen)

        // Release both gates and exercise messageCommitted / arrival.load while still backgrounded.
        writerRelease.signal()
        translateGate.releaseAll()
        await writerBlocker.value
        await owner.flushPendingCacheWrites()
        XCTAssertNil(firstArrival.load(), "arrival.load() while backgrounded must return nil without reopening vault")
        chat.messageCommitted(ChatMessageArrival(id: m2ID.uuidString, text: m2.text, peer: peer))
        try await Task.sleep(for: .milliseconds(120))
        XCTAssertFalse(
            vault.isHandleOpen,
            "warmTask, cacheWriteTail, messageCommitted, and arrival.load must NOT reopen MessageVault in background")

        // Foreground resume restarts warmTask cleanly and leaves deferred write uncommitted from background.
        chat.cancelPendingBackgroundSuspension()
        let warmedOnResume = await waitUntil(timeoutMs: 2_500) {
            owner.cachedTranslation(m1.text, messageID: m1ID.uuidString)?.practiceText == "ES:" + m1.text
        }
        XCTAssertTrue(warmedOnResume, "Foreground resume must finish warming interrupted warmQueue entry")
        let pendingSavedBytes = try vault.readTransaction {
            try vault.get("full-message-translation", owner.durableKey(pendingSaveID))
        }
        XCTAssertNil(pendingSavedBytes, "Background-aborted saveTranslation must not have reopened or written SQLite")
    }

    // MARK: - 2. P1 0xdead10cc Path 2: ChatSession.translationReplay

    @MainActor
    func testTranslationReplayPausedOnBackgroundDoesNotReopenVaultAndResumesOnForeground() async throws {
        let (account, vault, chat, _) = try makeChatFixture(label: "replay-bg")
        let core = try XCTUnwrap(chat.core)
        try chat.openGroups(vault, core: core)
        let groups = try XCTUnwrap(chat.groups)

        let peer = UUID()
        let m1ID = UUID()
        let m2ID = UUID()
        let groupID = UUID()
        let g1ID = UUID()
        let m1 = StoredChat(
            envelope: ChatEnvelope(
                id: m1ID, sender: peer, recipient: account, createdAt: 10, type: 3, ciphertext: Data([1])),
            text: "Direct one", state: "delivered")
        let m2 = StoredChat(
            envelope: ChatEnvelope(
                id: m2ID, sender: peer, recipient: account, createdAt: 20, type: 3, ciphertext: Data([2])),
            text: "Direct two", state: "delivered")
        let snapshot = GroupSnapshot(
            id: groupID, title: "Replay Group", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: account, display_name: "Me", username: "me", role: .owner,
                    joined_epoch: 1, device_id: core.device.id)
            ],
            invitations: [])
        let g1 = GroupMessage(
            id: g1ID, groupID: groupID, epoch: 1, membershipRevision: 1, sender: account,
            text: "Group one", createdAt: 30, delivery: .received)
        try vault.transaction {
            try vault.put("incoming", m1ID.uuidString.lowercased(), JSONEncoder().encode(m1))
            try vault.put("incoming", m2ID.uuidString.lowercased(), JSONEncoder().encode(m2))
            let c1 = "00000000000000000010/" + m1ID.uuidString.lowercased()
            let c2 = "00000000000000000020/" + m2ID.uuidString.lowercased()
            try vault.put(
                "history", peer.uuidString.lowercased() + "/" + c1,
                JSONSerialization.data(withJSONObject: ["kind": "incoming", "id": m1ID.uuidString.lowercased()]))
            try vault.put(
                "history", peer.uuidString.lowercased() + "/" + c2,
                JSONSerialization.data(withJSONObject: ["kind": "incoming", "id": m2ID.uuidString.lowercased()]))
            try vault.put(
                "thread", peer.uuidString.lowercased(),
                JSONSerialization.data(withJSONObject: ["peer": peer.uuidString.lowercased(), "unread": 0]))
            try groups.store.saveInTransaction(snapshot)
            try groups.store.saveActiveIDsInTransaction([groupID])
            try groups.store.saveMessageInTransaction(g1)
        }
        try groups.reloadSavedGroups()

        let translateGate = I16AsyncGate()
        defer { translateGate.releaseAll() }
        let services = MessageTranslationServices(
            status: { _ in .installed },
            translate: { text, _ in
                await translateGate.enterAndWait(label: text)
                return "ES:" + text
            })
        let pair = TranslationPair(source: "en", target: "es")
        chat.translationServices = services
        chat.translationSource = "en"
        chat.translationDefaultTarget = "es"
        chat.translationMode = .fullMessages
        let owner = try XCTUnwrap(chat.owner(for: pair))
        await owner.configure(pair: pair, mode: .fullMessages)
        chat.translationOwner = owner

        chat.replayTranslations()
        await translateGate.waitUntilEntered(count: 1)
        XCTAssertNotNil(chat.translationReplay)

        // Suspend mid-replay while direct message 1 is in flight and message 2 + group message remain queued.
        chat.prepareForBackgroundSuspension()
        await chat.backgroundSuspendTask?.value
        XCTAssertFalse(vault.isHandleOpen)
        XCTAssertNil(chat.translationReplay)
        XCTAssertTrue(chat.needsTranslationReplayResume)

        translateGate.releaseAll()
        // Calling replayTranslations() while still backgrounded must defer instead of reopening SQLite.
        chat.replayTranslations()
        try await Task.sleep(for: .milliseconds(120))
        XCTAssertFalse(vault.isHandleOpen, "translationReplay must not reopen MessageVault while backgrounded")
        XCTAssertTrue(chat.needsTranslationReplayResume)

        // Returning to foreground resumes replay and translates direct + group messages.
        chat.cancelPendingBackgroundSuspension()
        XCTAssertFalse(chat.needsTranslationReplayResume)
        let replayedAll = await waitUntil(timeoutMs: 3_000) {
            owner.cachedTranslation(m1.text, messageID: m1ID.uuidString)?.practiceText == "ES:" + m1.text
                && owner.cachedTranslation(m2.text, messageID: m2ID.uuidString)?.practiceText == "ES:" + m2.text
                && owner.cachedTranslation(g1.text, messageID: g1.renderID)?.practiceText == "ES:" + g1.text
        }
        XCTAssertTrue(replayedAll, "Foreground resume must complete deferred direct and group translation replay")
    }

    // MARK: - 3. P1 0xdead10cc Path 3: registeringChatFeatures

    @MainActor
    func testRegisteringChatFeaturesCompletingInBackgroundDefersPersistAndWritesOnResume() async throws {
        let transport = I16ScriptedTransport()
        let (_, vault, chat, _) = try makeChatFixture(label: "chat-features-bg", transport: transport)
        let core = try XCTUnwrap(chat.core)

        let putGate = I16AsyncGate()
        defer { putGate.releaseAll() }
        transport.handler = { req in
            if req.method == "PUT" && req.path == "/v1/devices/chat-features" {
                await putGate.enterAndWait(label: "chat-features")
                return Data(#"{"version":1}"#.utf8)
            }
            throw ServiceFailure(status: 404, code: "unexpected_route")
        }

        chat.scheduleCapabilityRegistrationIfNeeded()
        await putGate.waitUntilEntered(count: 1)
        let registrationTask = try XCTUnwrap(chat.registeringChatFeatures)

        chat.prepareForBackgroundSuspension()
        await chat.backgroundSuspendTask?.value
        XCTAssertFalse(vault.isHandleOpen, "Background suspension must close MessageVault handle")

        // Let PUT /v1/devices/chat-features finish while backgrounded.
        putGate.releaseAll()
        let succeeded = await registrationTask.value
        XCTAssertTrue(succeeded)
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertFalse(
            vault.isHandleOpen,
            "registeringChatFeatures finishing in background must NOT reopen MessageVault")
        XCTAssertEqual(chat.pendingChatFeaturesPersistDevice, core.device.id)

        // Foreground resume persists chat-features-device cleanly.
        chat.cancelPendingBackgroundSuspension()
        let expected = Data(core.device.id.uuidString.lowercased().utf8)
        let persisted = await waitUntil(timeoutMs: 2_500) {
            chat.pendingChatFeaturesPersistDevice == nil
                && (try? vault.readTransaction { try vault.get("local", "chat-features-device") }) == expected
        }
        XCTAssertTrue(persisted, "Foreground resume must persist deferred chat-features-device record")
    }

    // MARK: - 4. P2 Sealed Read-Receipt Partial-Cache Stranding

    @MainActor
    func testSealedReadReceiptPartialCacheDrainsAllPendingWithoutStranding() async throws {
        // Part A: [M1] cached, [M1, M2] pending -> drains BOTH without stranding [M2] or re-sealing [M1].
        let fx = try makeSealedPairFixture(prefix: "i16-read-partial")
        defer { fx.cleanup() }

        let transport = I16ScriptedTransport()
        let bobChat = ChatSession(
            qualificationAPI: transport,
            userID: fx.bob.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: fx.bob, username: "bob", display_name: "Bob"),
            vault: fx.bobVault)
        bobChat.core = fx.bobCore
        bobChat.acceptedPeers.insert(fx.alice)
        bobChat.configureActivity(fx.bobVault)
        defer { bobChat.activity?.close() }

        let m1 = UUID()
        let m2 = UUID()
        try fx.aliceVault.transaction {
            for (idx, id) in [m1, m2].enumerated() {
                let outgoing = StoredChat(
                    envelope: ChatEnvelope(
                        id: id, sender: fx.alice, recipient: fx.bob, createdAt: fx.nowMs + Int64(idx),
                        type: 3, ciphertext: Data([3])),
                    text: "msg-\(idx)", state: "accepted")
                try fx.aliceVault.put("outgoing", id.uuidString.lowercased(), JSONEncoder().encode(outgoing))
            }
        }
        try fx.bobVault.transaction {
            for (idx, id) in [m1, m2].enumerated() {
                let stored = StoredChat(
                    envelope: ChatEnvelope(
                        id: id, sender: fx.alice, recipient: fx.bob, createdAt: fx.nowMs + Int64(idx),
                        type: 3, ciphertext: Data([3])),
                    text: "msg-\(idx)", state: "delivered")
                try fx.bobVault.put("incoming", id.uuidString.lowercased(), JSONEncoder().encode(stored))
            }
        }
        let cachedM1 = try XCTUnwrap(
            fx.bobCore.cachedOrQueueSealedReceipt(
                ids: [m1], kind: "read", peer: fx.alice, now: fx.nowMs, certNow: fx.nowMs))

        var sentBodies: [Data] = []
        transport.handler = { req in
            if req.method == "POST" && req.path == "/v1/messages", let body = req.body {
                sentBodies.append(body)
                return Data(#"{"state":"accepted"}"#.utf8)
            }
            throw ServiceFailure(status: 404, code: "unexpected_route")
        }

        bobChat.activity?.visible(fx.alice, incoming: [m1, m2], outgoing: [])
        let drained = await waitUntil(timeoutMs: 3_000) {
            sentBodies.count == 2
                && ((try? fx.bobVault.readTransaction { try fx.bobVault.ids("read-pending") })?.isEmpty == true)
        }
        XCTAssertTrue(drained, "Partial cached read receipt must drain both [M1] and [M2] completely")
        XCTAssertEqual(sentBodies.first, cachedM1.body, "First POST must reuse cached [M1] sealed envelope bytes")
        let cacheAfter = try fx.bobVault.readTransaction {
            try fx.bobVault.get(MessagingCore.sealedReceiptCacheKind, "read/" + fx.alice.uuidString.lowercased())
        }
        XCTAssertNil(cacheAfter, "sealed-receipt-cache must be cleared after draining [M1] and [M2]")

        // Decrypt both sealed receipts with Alice's real MessagingCore and verify [M1] then [M2] flip to "read".
        var envelopeIDs: [UUID] = []
        for (idx, body) in sentBodies.enumerated() {
            let jsonObj = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: Any])
            let envID = try XCTUnwrap(UUID(uuidString: try XCTUnwrap(jsonObj["id"] as? String)))
            let wire = RoutedMessage.Received(
                id: envID,
                sender_id: nil, sender_device_id: nil, recipient_device_id: fx.aliceCore.device.id,
                created_at: try XCTUnwrap(jsonObj["created_at"] as? String),
                cipher_type: 4,
                ciphertext: try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(jsonObj["ciphertext"] as? String))),
                group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: fx.nowMs)
            let outcome = try fx.aliceCore.receiveIncoming(wire, account: fx.alice, now: fx.nowMs)
            XCTAssertTrue(outcome.isReceipt)
            XCTAssertEqual(outcome.sender, fx.bob)
            envelopeIDs.append(envID)
            if idx == 0 {
                XCTAssertEqual(try fx.aliceCore.journal.outgoing(m1)?.state, "read")
                XCTAssertEqual(try fx.aliceCore.journal.outgoing(m2)?.state, "accepted")
            } else {
                XCTAssertEqual(try fx.aliceCore.journal.outgoing(m1)?.state, "read")
                XCTAssertEqual(try fx.aliceCore.journal.outgoing(m2)?.state, "read")
            }
        }
        XCTAssertEqual(envelopeIDs.count, 2)
        XCTAssertNotEqual(envelopeIDs[0], envelopeIDs[1], "Second POST must be a distinct sealed envelope for [M2]")

        // Part B: [M1] succeeds (200), [M2] hits transient 503 -> [M1] clears, [M2] stays cached, zero spin.
        let fx2 = try makeSealedPairFixture(prefix: "i16-read-503")
        defer { fx2.cleanup() }
        let transport2 = I16ScriptedTransport()
        let bobChat2 = ChatSession(
            qualificationAPI: transport2,
            userID: fx2.bob.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: fx2.bob, username: "bob2", display_name: "Bob2"),
            vault: fx2.bobVault)
        bobChat2.core = fx2.bobCore
        bobChat2.acceptedPeers.insert(fx2.alice)
        bobChat2.configureActivity(fx2.bobVault)
        defer { bobChat2.activity?.close() }

        let m3 = UUID()
        let m4 = UUID()
        try fx2.bobVault.transaction {
            for (idx, id) in [m3, m4].enumerated() {
                let stored = StoredChat(
                    envelope: ChatEnvelope(
                        id: id, sender: fx2.alice, recipient: fx2.bob, createdAt: fx2.nowMs + Int64(idx),
                        type: 3, ciphertext: Data([3])),
                    text: "msg-\(idx)", state: "delivered")
                try fx2.bobVault.put("incoming", id.uuidString.lowercased(), JSONEncoder().encode(stored))
            }
        }
        _ = try XCTUnwrap(
            fx2.bobCore.cachedOrQueueSealedReceipt(
                ids: [m3], kind: "read", peer: fx2.alice, now: fx2.nowMs, certNow: fx2.nowMs))

        var attempts = 0
        transport2.handler = { req in
            if req.method == "POST" && req.path == "/v1/messages" {
                attempts += 1
                if attempts == 1 {
                    return Data(#"{"state":"accepted"}"#.utf8)
                }
                throw ServiceFailure(status: 503, code: "service_unavailable")
            }
            throw ServiceFailure(status: 404, code: "unexpected_route")
        }

        bobChat2.activity?.visible(fx2.alice, incoming: [m3, m4], outgoing: [])
        let hitSecond = await waitUntil(timeoutMs: 2_500) { attempts >= 2 }
        XCTAssertTrue(hitSecond)
        try await Task.sleep(for: .milliseconds(450))
        XCTAssertEqual(attempts, 2, "Transient 503 on [M2] must not spin indefinitely")
        let remainingPending = try fx2.bobVault.readTransaction { try fx2.bobVault.ids("read-pending") }
        XCTAssertEqual(remainingPending, ["q." + m4.uuidString.lowercased()])
        let cachedBytes2 = try fx2.bobVault.readTransaction {
            try fx2.bobVault.get(MessagingCore.sealedReceiptCacheKind, "read/" + fx2.alice.uuidString.lowercased())
        }
        let cached2 = try JSONDecoder().decode(
            MessagingCore.CachedSealedReceipt.self, from: try XCTUnwrap(cachedBytes2))
        XCTAssertEqual(cached2.messageIDs, [m4], "Only unsent [M4] must remain cached after [M3] succeeded")
    }
}
