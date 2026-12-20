import AVFAudio
import CoreGraphics
import Foundation
import ImageIO
import LibSignalClient
import UIKit
import UniformTypeIdentifiers
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class I5bNonSendRuntimeTests: XCTestCase {
    private actor AsyncGate {
        private var opened = false
        private var waiters: [CheckedContinuation<Void, Never>] = []
        private(set) var arrivedCount = 0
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

        init(handler: @escaping Handler) {
            self.handler = handler
        }

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            let raw = try await handler(method, path, body, device, query)
            return try JSONDecoder().decode(type, from: raw)
        }
    }

    private final class LockedCounter: @unchecked Sendable {
        private let lock = NSLock()
        private var value = 0
        func increment() -> Int {
            lock.withLock {
                value += 1
                return value
            }
        }
        var current: Int { lock.withLock { value } }
    }

    private final class VoiceCaptureStub: VoiceCapture {
        var phase = VoiceMessageRecorder.Phase.idle
        let currentTime = 0.9
        let level = 0.2
        var clip: URL?

        func begin() async { phase = .recording }
        func stop() { phase = .review }
        func take() -> ChosenMedia? {
            guard phase == .review, let clip else { return nil }
            self.clip = nil
            return ChosenMedia(url: clip, kind: .voice)
        }
        func cancel() { phase = .idle }

        func supplyAudio() throws {
            let file = FileManager.default.temporaryDirectory
                .appendingPathComponent(UUID().uuidString)
                .appendingPathExtension("m4a")
            let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: 24_000, channels: 1))
            let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 24_000))
            buffer.frameLength = 24_000
            let channel = try XCTUnwrap(buffer.floatChannelData?[0])
            for frame in 0..<24_000 {
                channel[frame] = Float(0.1 * sin(2 * .pi * 440 * Double(frame) / 24_000))
            }
            let audio = try AVAudioFile(
                forWriting: file,
                settings: [
                    AVFormatIDKey: kAudioFormatMPEG4AAC,
                    AVSampleRateKey: 24_000,
                    AVNumberOfChannelsKey: 1,
                    AVEncoderBitRateKey: 48_000
                ])
            try audio.write(from: buffer)
            clip = file
        }
    }

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "vipi-i5b-\(label)-\(UUID().uuidString.lowercased())")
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

    private func makeGroupsSession(
        account: UUID,
        vault: MessageVault,
        core: MessagingCore,
        groupSnapshots: [GroupSnapshot] = []
    ) throws -> GroupsSession {
        let store = GroupsStore(vault: vault)
        for snapshot in groupSnapshots {
            try store.save(snapshot)
        }
        if !groupSnapshots.isEmpty {
            try store.saveActiveIDs(Set(groupSnapshots.map(\.id)))
        }
        let transport = StubTransport { _, _, _, _, _ in
            throw ServiceFailure(status: 503, code: "offline")
        }
        let api = GroupsAPI(transport: transport, device: core.device)
        let crypto = GroupsCrypto(vault: vault, core: core, store: store)
        let session = try GroupsSession(
            account: account,
            api: api,
            store: store,
            crypto: crypto,
            preparePeer: { _ in },
            identityReview: { _ in false })
        addTeardownBlock { session.close() }
        return session
    }

    private final class DirectUploadProtocolStub: URLProtocol, @unchecked Sendable {
        nonisolated(unsafe) static var handler: ((URLRequest) throws -> (HTTPURLResponse, Data))?
        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
        override func startLoading() {
            guard let handler = Self.handler else {
                client?.urlProtocol(self, didFailWithError: URLError(.badURL))
                return
            }
            do {
                let (response, data) = try handler(request)
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: data)
                client?.urlProtocolDidFinishLoading(self)
            } catch {
                client?.urlProtocol(self, didFailWithError: error)
            }
        }
        override func stopLoading() {}
    }

    private func makeGroupSnapshot(id: UUID = UUID(), account: UUID, title: String) -> GroupSnapshot {
        GroupSnapshot(
            id: id,
            title: title,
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
    }

    private func makeJPEGData(width: Int = 256, height: Int = 128) throws -> Data {
        let pixels = Data(repeating: 140, count: width * height * 4)
        let provider = try XCTUnwrap(CGDataProvider(data: pixels as CFData))
        let image = try XCTUnwrap(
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
        let outputData = NSMutableData()
        let dest = try XCTUnwrap(
            CGImageDestinationCreateWithData(outputData, UTType.jpeg.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(dest, image, [kCGImageDestinationLossyCompressionQuality: 0.85] as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return outputData as Data
    }

    private func waitFor(_ condition: () -> Bool, timeoutMs: Int = 3_000, line: UInt = #line) async throws {
        let deadline = ContinuousClock.now + .milliseconds(timeoutMs)
        while !condition(), ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertTrue(condition(), line: line)
    }

    // MARK: - 1. A-H1: Pure in-memory HomeInboxSearch + stale generation guard

    func testHomeInboxSearchQuickMatchesZeroVaultTransactionsAndDropsStaleResults() async throws {
        let root = try makeTempDir("search")
        let (account, vault, core) = try makeVaultAndCore(label: "search", root: root)
        let groupID = UUID()
        let peerID = UUID()
        let group = makeGroupSnapshot(id: groupID, account: account, title: "Weekend Club")
        let groups = try makeGroupsSession(account: account, vault: vault, core: core, groupSnapshots: [group])

        let baseTime = Int64(Date().timeIntervalSince1970 * 1000)
        // Write legacy raw `group-message` rows without `group-history-meta` so the group is truly unbackfilled.
        try vault.transaction {
            for index in 0..<20 {
                let text = index == 0 ? "secret-archipelago-needle" : "Regular note \(index)"
                let msg = GroupMessage(
                    id: UUID(),
                    groupID: groupID,
                    epoch: 1,
                    membershipRevision: 1,
                    sender: account,
                    text: text,
                    createdAt: baseTime + Int64(index),
                    delivery: .accepted)
                try vault.put(
                    "group-message",
                    "\(groupID.uuidString.lowercased())/\(msg.id.uuidString.lowercased())",
                    JSONEncoder().encode(msg))
            }
        }
        let history = try ConversationHistory(vault: vault)
        let chat = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in throw CancellationError() },
            userID: "search-owner",
            ready: true,
            profile: ChatProfile(id: account, username: "owner", display_name: "Owner"),
            vault: vault)
        defer { try? chat.close() }
        chat.history = history
        chat.contacts[peerID] = ChatProfile(id: peerID, username: "mira", display_name: "Mira")
        chat.acceptedPeers.insert(peerID)

        let linkMessageID = UUID()
        let preview = ChatFeatures.Preview(
            url: "https://example.com/article", title: "Original Title", thumbnail_jpeg: nil)
        let thread = ChatThread(
            peer: peerID,
            latest: ChatItem(
                id: linkMessageID,
                peer: peerID,
                text: "Check https://example.com/article",
                createdAt: baseTime,
                outgoing: false,
                state: "received",
                cursor: "0001",
                features: ChatFeatures(link_preview: preview)),
            unread: 0)
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { _, _ in "unused" })
        defer { immersion.close() }
        await immersion.configure(pair: TranslationPair(source: "en", target: "es"), mode: .incremental)
        let linkKey = immersion.identity(messageID: linkMessageID.uuidString, text: "Original Title")
        immersion.linkTitles[linkKey] = FullMessageTranslation(
            original: "Original Title",
            practiceText: "Receta de Paella",
            meaningText: "Paella Recipe",
            inputLanguage: "en",
            practiceLanguage: "es",
            meaningLanguage: "en")
        chat.translationOwners[TranslationPair(source: "en", target: "es")] = immersion
        chat.translationOwner = immersion

        let conversations: [InboxConversation] = [
            .friend(thread),
            .group(group, GroupInboxSummary(latest: nil, unread: 0))
        ]

        vault.debugResetTransactionCounts()
        let quickGroup = HomeInboxSearch.quickMatchingDestinations(
            query: "weekend", conversations: conversations, chat: chat, groups: groups)
        XCTAssertEqual(quickGroup, [.group(groupID)])
        let quickLink = HomeInboxSearch.quickMatchingDestinations(
            query: "paella", conversations: conversations, chat: chat, groups: groups)
        XCTAssertEqual(quickLink, [.friend(peerID)])
        let quickUnbackfilled = HomeInboxSearch.quickMatchingDestinations(
            query: "archipelago", conversations: conversations, chat: chat, groups: groups)
        XCTAssertTrue(quickUnbackfilled.isEmpty)
        XCTAssertEqual(vault.debugReadTransactionCount, 0)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)

        let backfillMarker = try vault.readTransaction {
            try GroupsStore.isHistoryBackfillDoneInTransaction(vault, group: groupID)
        }
        XCTAssertFalse(backfillMarker)

        vault.debugResetTransactionCounts()
        let asyncMatch = await HomeInboxSearch.matchingDestinationsAsync(
            query: "archipelago", conversations: conversations, chat: chat, groups: groups)
        XCTAssertEqual(asyncMatch, [.group(groupID)])
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)

        let searchState = HomeInboxSearchState()
        let g1 = searchState.nextGeneration()
        let g2 = searchState.nextGeneration()
        let g3 = searchState.nextGeneration()
        searchState.apply([.friend(peerID)], for: g1)
        XCTAssertNil(searchState.matched)
        searchState.apply([.group(groupID)], for: g2)
        XCTAssertNil(searchState.matched)
        searchState.apply([.friend(peerID)], for: g3)
        XCTAssertEqual(searchState.matched, [.friend(peerID)])
    }

    // MARK: - 2. A-H2: Precomputed CallMeInboxBadge map

    func testCallMeInboxBadgePrecomputedOffMainActorAndRespectsTrustGates() async throws {
        let root = try makeTempDir("callme")
        let (account, vault, _) = try makeVaultAndCore(label: "callme", root: root)
        let trustedPeer = UUID()
        let blockedPeer = UUID()
        let changedPeer = UUID()
        let untrustedPeer = UUID()
        let expiredPeer = UUID()
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let chat = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in throw CancellationError() },
            userID: "callme-owner",
            ready: true,
            profile: ChatProfile(id: account, username: "owner", display_name: "Owner"),
            vault: vault)
        defer { try? chat.close() }

        for peer in [trustedPeer, blockedPeer, changedPeer, expiredPeer] {
            try chat.acceptMessageRequest(peer)
        }
        try vault.transaction {
            try vault.put("blocked", blockedPeer.uuidString.lowercased(), Data([1]))
            try vault.put("identity-change", changedPeer.uuidString.lowercased(), Data([1]))
            for (peer, expiresAt) in [
                (trustedPeer, now + 600_000),
                (blockedPeer, now + 600_000),
                (changedPeer, now + 600_000),
                (untrustedPeer, now + 600_000),
                (expiredPeer, now - 1_000)
            ] {
                let payload = CallMePayload(
                    id: UUID().uuidString.lowercased(),
                    action: .request,
                    urgency: .casual,
                    window: .whenFree,
                    expiresAtMs: expiresAt,
                    topic: "Catch up")
                let record = CallMeActiveRecord(
                    payload: payload,
                    peerID: peer.uuidString.lowercased(),
                    outgoing: false,
                    createdAtMs: now)
                let key = "\(peer.uuidString.lowercased())/\(payload.id)"
                try vault.put(CallMeStore.activeKind, key, JSONEncoder().encode(record))
            }
        }

        vault.debugResetTransactionCounts()
        await chat.refreshActiveCallMePings(
            for: [trustedPeer, blockedPeer, changedPeer, untrustedPeer, expiredPeer], now: now)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)
        XCTAssertGreaterThan(vault.debugReadTransactionCount, 0)

        vault.debugResetTransactionCounts()
        XCTAssertNotNil(chat.activeCallMeRecord(for: trustedPeer, now: now))
        XCTAssertNil(chat.activeCallMeRecord(for: blockedPeer, now: now))
        XCTAssertNil(chat.activeCallMeRecord(for: changedPeer, now: now))
        XCTAssertNil(chat.activeCallMeRecord(for: untrustedPeer, now: now))
        XCTAssertNil(chat.activeCallMeRecord(for: expiredPeer, now: now))
        XCTAssertEqual(vault.debugReadTransactionCount, 0)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)

        chat.blockedPeers.insert(trustedPeer)
        XCTAssertNil(chat.activeCallMeRecord(for: trustedPeer, now: now))

        try chat.close()
        XCTAssertTrue(chat.activeCallMePings.isEmpty)
    }

    // MARK: - 3. A-H3: DecodedImageCache off-@MainActor downsampling & memory warning eviction

    func testDecodedImageCacheDecodesRealJPEGAndEvictsOnMemoryWarning() async throws {
        let jpeg = try makeJPEGData(width: 256, height: 128)
        let cache = DecodedImageCache()
        let keyA = DecodedImageCache.avatarKey(peer: UUID(), data: jpeg, maxPixelSize: 96)
        let keyB = DecodedImageCache.avatarKey(peer: UUID(), data: jpeg, maxPixelSize: 96)
        XCTAssertNotEqual(keyA, keyB)
        XCTAssertNil(cache.cachedImage(for: keyA))

        let decoded = await cache.decodeAndCache(data: jpeg, key: keyA, maxPixelSize: 96)
        let image = try XCTUnwrap(decoded)
        XCTAssertLessThanOrEqual(max(image.size.width, image.size.height), 96)
        XCTAssertNotNil(cache.cachedImage(for: keyA))

        let linkKey = DecodedImageCache.linkPreviewKey(
            url: "https://example.com/post", data: jpeg, maxPixelSize: 160)
        let linkDecoded = await cache.decodeAndCache(data: jpeg, key: linkKey, maxPixelSize: 160)
        XCTAssertNotNil(linkDecoded)
        XCTAssertNotNil(cache.cachedImage(for: linkKey))

        NotificationCenter.default.post(name: UIApplication.didReceiveMemoryWarningNotification, object: nil)
        try await waitFor { cache.cachedImage(for: keyA) == nil && cache.cachedImage(for: linkKey) == nil }
    }

    // MARK: - 4. A-H4 & A-H5: GroupInfoSnapshot stable IDs + read-only DrawerCategoryCounts

    func testGroupInfoSnapshotLoadsAllFieldsWithStableIDsAndDrawerCountsReadOnly() async throws {
        let root = try makeTempDir("groupinfo")
        let (account, vault, core) = try makeVaultAndCore(label: "groupinfo", root: root)
        let groupID = UUID()
        let senderID = UUID()
        let group = makeGroupSnapshot(id: groupID, account: account, title: "Snapshot Group")
        let groups = try makeGroupsSession(account: account, vault: vault, core: core, groupSnapshots: [group])
        let groupKey = groupID.uuidString.lowercased()
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let plan1 = GroupMutationPlan(
            group: group, request: UUID(), control: UUID(), method: "DELETE",
            suffix: "/invitations/\(UUID().uuidString.lowercased())", fields: [:], previous: nil)
        let plan2 = GroupMutationPlan(
            group: group, request: UUID(), control: UUID(), method: "DELETE",
            suffix: "/invitations/\(UUID().uuidString.lowercased())", fields: [:], previous: nil)
        let heldItem = GroupIncoming(
            id: UUID(),
            sender_id: senderID,
            sender_device_id: UUID(),
            recipient_device_id: core.device.id,
            created_at: "2026-12-20T00:00:00.000Z",
            cipher_type: 3,
            ciphertext: Data([1, 2, 3]),
            group_id: groupID,
            group_epoch: 1,
            group_message_id: UUID(),
            group_kind: "control")
        let pendingControl = GroupPendingControl(
            id: UUID(),
            group: groupID,
            sender: senderID,
            senderDevice: UUID(),
            pinnedIdentity: Data(repeating: 7, count: 33),
            transition: GroupRosterTransition(
                actor_id: senderID,
                action: .add,
                target_id: account,
                from_revision: 0,
                to_revision: 1,
                server_epoch: 1,
                previous_members: [],
                members: [
                    GroupApprovedPerson(user_id: senderID, role: .owner),
                    GroupApprovedPerson(user_id: account, role: .member)
                ]))
        try vault.transaction {
            try vault.put("group-membership-conflict", groupKey, Data([1]))
            try vault.put("group-last-rejection", groupKey, Data([1]))
            try vault.put("group-mutation", "\(groupKey)/1", JSONEncoder().encode(plan1))
            try vault.put("group-mutation", "\(groupKey)/2", JSONEncoder().encode(plan2))
            struct HeldRecord: Codable {
                let item: GroupIncoming
                let firstSeenAt: Int64
                let fingerprint: Data
            }
            try vault.put(
                "group-held-control",
                "\(groupKey)/\(heldItem.id.uuidString.lowercased())",
                JSONEncoder().encode(HeldRecord(item: heldItem, firstSeenAt: now, fingerprint: Data([9]))))
            try vault.put(
                "group-control-pending",
                pendingControl.id.uuidString.lowercased(),
                JSONEncoder().encode(pendingControl))
        }
        let op = try PreparedGroupOperation.capture(
            group: groupID, request: plan1.request, action: "cancel-invite",
            expectedEpoch: 1, originalDevice: core.device.id,
            fields: ["invite_id": plan1.suffix.replacingOccurrences(of: "/invitations/", with: "")],
            originalControl: nil)
        try groups.recovery.remember(
            original: op, planKind: "group-mutation", planID: "\(groupKey)/1", fanout: nil)
        try groups.store.saveMessage(
            GroupMessage(
                id: UUID(),
                groupID: groupID,
                epoch: 1,
                membershipRevision: 1,
                sender: senderID,
                text: "Reportable text",
                createdAt: now,
                delivery: .received))

        let loadedSnapshot = await groups.loadGroupInfoSnapshot(groupID: groupID, people: [], blockedPeers: [])
        let snapshot = try XCTUnwrap(loadedSnapshot)
        XCTAssertTrue(snapshot.hasMembershipConflict)
        XCTAssertTrue(snapshot.hasRejectedApproval)
        XCTAssertTrue(snapshot.isUnbootstrapped)
        XCTAssertEqual(snapshot.pendingChanges, 2)
        XCTAssertEqual(snapshot.pendingDescriptions.count, 2)
        XCTAssertEqual(snapshot.pendingDescriptions[0].text, snapshot.pendingDescriptions[1].text)
        XCTAssertEqual(Set(snapshot.pendingDescriptions.map(\.id)).count, 2)
        XCTAssertTrue(snapshot.hasRecoverableChange)
        XCTAssertEqual(snapshot.heldControls.count, 1)
        XCTAssertEqual(snapshot.pendingApprovals.count, 1)
        XCTAssertEqual(snapshot.canBootstrapControlIDs, [pendingControl.id])
        XCTAssertEqual(snapshot.reportableMessages.count, 1)

        vault.debugResetTransactionCounts()
        let drawerCounts = try ChatMediaDrawerStore.loadCounts(vault, ref: .group(groupID))
        XCTAssertEqual(drawerCounts, DrawerCategoryCounts())
        XCTAssertEqual(vault.debugReadTransactionCount, 1)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)

        vault.debugResetTransactionCounts()
        let asyncDrawerCounts = await ChatMediaDrawerStore.loadCountsAsync(
            vault: vault, ref: .group(groupID), vaultWork: groups.vaultWork)
        XCTAssertEqual(asyncDrawerCounts, DrawerCategoryCounts())
        XCTAssertEqual(vault.debugReadTransactionCount, 1)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)
    }

    // MARK: - 5. A-M1: GroupsSession messageCache LRU + handleMemoryWarning

    func testGroupsSessionMessageCacheLRUAndMemoryWarningEviction() async throws {
        let root = try makeTempDir("lru")
        let (account, vault, core) = try makeVaultAndCore(label: "lru", root: root)
        let snapshots = (0..<9).map { idx in
            makeGroupSnapshot(account: account, title: "Group \(idx)")
        }
        let groups = try makeGroupsSession(account: account, vault: vault, core: core, groupSnapshots: snapshots)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        for (idx, snapshot) in snapshots.enumerated() {
            try groups.store.saveMessage(
                GroupMessage(
                    id: UUID(),
                    groupID: snapshot.id,
                    epoch: 1,
                    membershipRevision: 1,
                    sender: account,
                    text: "Msg \(idx)",
                    createdAt: now + Int64(idx),
                    delivery: .accepted))
        }

        for idx in 0..<8 {
            _ = groups.messages(snapshots[idx].id)
        }
        XCTAssertEqual(groups.messageCache.count, GroupsSession.maxCachedMessageGroups)
        XCTAssertNil(groups.messageCache[snapshots[0].id])
        XCTAssertNil(groups.messageCache[snapshots[1].id])
        for idx in 2..<8 {
            XCTAssertNotNil(groups.messageCache[snapshots[idx].id])
        }

        // Touch group 2 so group 3 becomes the oldest LRU entry.
        _ = groups.messages(snapshots[2].id)
        _ = groups.messages(snapshots[8].id)
        XCTAssertEqual(groups.messageCache.count, GroupsSession.maxCachedMessageGroups)
        XCTAssertNotNil(groups.messageCache[snapshots[2].id])
        XCTAssertNil(groups.messageCache[snapshots[3].id])
        XCTAssertNotNil(groups.messageCache[snapshots[8].id])

        let activeID = snapshots[8].id
        let inactiveID = snapshots[7].id
        await groups.refreshInboxSummaries()
        _ = groups.unread(activeID)
        _ = groups.unread(inactiveID)
        groups.handleMemoryWarning(activeGroupID: activeID)
        XCTAssertEqual(Set(groups.messageCache.keys), [activeID])
        XCTAssertEqual(Set(groups.preferencesCache.keys), [activeID])
        XCTAssertEqual(Set(groups.inboxSummaries.keys), [activeID])
        vault.debugResetTransactionCounts()
        _ = groups.unread(activeID)
        XCTAssertEqual(vault.debugReadTransactionCount, 0)
        _ = groups.unread(inactiveID)
        XCTAssertEqual(vault.debugReadTransactionCount, 1)
    }

    // MARK: - 6. A-W1: AttachmentRepository upload retry backoff

    func testAttachmentUploadRetryBackoffTransientOnlyAndCancellable() async throws {
        XCTAssertEqual(AttachmentRepository.defaultTransientRetryDelaysMs, [500, 1_500])
        XCTAssertGreaterThan(AttachmentRepository.defaultTransientRetryJitterMs, 0)

        let root = try makeTempDir("uploadretry")
        let account = UUID()
        let repo = try AttachmentRepository(
            account: account,
            directory: root,
            uploadCompletePollDelaysMs: [0],
            transientRetryDelaysMs: [40, 80],
            transientRetryJitterMs: 10)
        let jpeg = try makeJPEGData(width: 64, height: 64)
        let source = root.appendingPathComponent("sample.jpg")
        try jpeg.write(to: source)
        let manifest = try await repo.prepare(source: source, kind: .photo)
        let device = DeviceCredential(id: UUID(), secret: "secret-token")

        // A: POST /v1/media/uploads transient URLError retries twice then succeeds.
        let uploadCallsA = LockedCounter()
        let apiA = StubTransport { _, path, body, _, _ in
            guard path == "/v1/media/uploads" else { throw ServiceFailure(status: 404, code: "unexpected") }
            let attempt = uploadCallsA.increment()
            if attempt < 3 { throw URLError(.networkConnectionLost) }
            var json = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any] ?? [:]
            json["state"] = "ready"
            return try JSONSerialization.data(withJSONObject: json)
        }
        let dummyBytes = try CiphertextTransport(endpoint: XCTUnwrap(URL(string: "http://127.0.0.1:1"))) { _ in "" }
        let startA = ContinuousClock.now
        try await repo.ensureUploaded(manifest, api: apiA, bytes: dummyBytes, device: device)
        let elapsedA = startA.duration(to: .now)
        XCTAssertEqual(uploadCallsA.current, 4)  // 2 transient fails + ready for original + ready for thumbnail
        XCTAssertGreaterThanOrEqual(elapsedA, .milliseconds(115))

        // B: uploadDirect transient URLError retries through real URLSession/URLProtocol with backoff.
        let directCalls = LockedCounter()
        DirectUploadProtocolStub.handler = { req in
            if directCalls.increment() == 1 { throw URLError(.timedOut) }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil)!
            return (resp, Data())
        }
        defer { DirectUploadProtocolStub.handler = nil }
        let bytesB = try CiphertextTransport(
            endpoint: XCTUnwrap(URL(string: "http://127.0.0.1:1")),
            protocolClasses: [DirectUploadProtocolStub.self]
        ) { _ in "" }
        let apiB = StubTransport { _, path, body, _, _ in
            if path == "/v1/media/uploads" {
                var json = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any] ?? [:]
                json["state"] = "uploading"
                json["upload_url"] = "https://storage.example.test/object"
                json["upload_method"] = "PUT"
                return try JSONSerialization.data(withJSONObject: json)
            }
            return try JSONSerialization.data(withJSONObject: [
                "id": manifest.original.blobID,
                "ciphertext_bytes": manifest.original.ciphertextBytes,
                "ciphertext_sha256": manifest.original.ciphertextSHA256,
                "state": "ready"
            ])
        }
        let originalOnly = AttachmentManifest(
            version: manifest.version,
            id: manifest.id,
            kind: manifest.kind,
            key: manifest.key,
            original: manifest.original,
            thumbnail: nil,
            filename: manifest.filename,
            contentType: manifest.contentType,
            width: manifest.width,
            height: manifest.height,
            durationMillis: manifest.durationMillis)
        let startB = ContinuousClock.now
        try await repo.ensureUploaded(originalOnly, api: apiB, bytes: bytesB, device: device)
        XCTAssertEqual(directCalls.current, 2)
        XCTAssertGreaterThanOrEqual(startB.duration(to: .now), .milliseconds(35))

        // C: 4xx is NEVER retried.
        let calls400 = LockedCounter()
        let api400 = StubTransport { _, _, _, _, _ in
            _ = calls400.increment()
            throw ServiceFailure(status: 400, code: "invalid_media")
        }
        do {
            try await repo.ensureUploaded(originalOnly, api: api400, bytes: dummyBytes, device: device)
            XCTFail("Expected 400 failure")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 400)
        }
        XCTAssertEqual(calls400.current, 1)

        // D: Cancellation during retry backoff throws CancellationError promptly.
        let longRepo = try AttachmentRepository(
            account: account,
            directory: root,
            uploadCompletePollDelaysMs: [0],
            transientRetryDelaysMs: [10_000, 10_000],
            transientRetryJitterMs: 0)
        let cancelGate = AsyncGate()
        let apiCancel = StubTransport { _, _, _, _, _ in
            await cancelGate.open()
            throw URLError(.notConnectedToInternet)
        }
        let uploadTask = Task {
            try await longRepo.ensureUploaded(originalOnly, api: apiCancel, bytes: dummyBytes, device: device)
        }
        await cancelGate.waitUntilArrived()
        try await Task.sleep(for: .milliseconds(30))
        uploadTask.cancel()
        do {
            try await uploadTask.value
            XCTFail("Expected CancellationError")
        } catch is CancellationError {
            // expected
        }
    }

    // MARK: - 7. A-W2: Non-blocking cached-capability voice send + cancelSend

    func testCachedMediaCapabilityDoesNotBlockVoiceSendOnHeldHTTP() async throws {
        XCTAssertEqual(
            ChatSession.terminalDraftState(ServiceFailure(status: 403, code: "peer_media_unavailable")), "failed")
        XCTAssertEqual(
            ChatSession.terminalDraftState(ServiceFailure(status: 0, code: "peer_media_unavailable")), "failed")

        let account = UUID()
        let cachedPeer = UUID()
        let uncachedPeer = UUID()
        let user = "user_i5b_voice_" + UUID().uuidString.lowercased()
        let gate = AsyncGate()
        let profile = ChatProfile(id: account, username: "i5b_voice", display_name: "Voice I5b")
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
            case let route where route.hasPrefix("/v1/media/capability/"):
                await gate.arriveAndWait()
                return try JSONSerialization.data(withJSONObject: ["version": 1, "device_id": UUID().uuidString])
            default:
                throw ServiceFailure(status: 404, code: "unexpected")
            }
        }
        let bytes = try CiphertextTransport(endpoint: XCTUnwrap(URL(string: "http://127.0.0.1:1"))) { _ in
            throw URLError(.notConnectedToInternet)
        }
        let session = try ChatSession(api: transport, userID: user, media: bytes)
        let capture = VoiceCaptureStub()
        defer {
            Task { await gate.open() }
            try? session.close()
            if let file = capture.clip { try? FileManager.default.removeItem(at: file) }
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
        XCTAssertTrue(session.ready)
        try session.acceptMessageRequest(cachedPeer)
        try session.acceptMessageRequest(uncachedPeer)

        // Seed cached capability for `cachedPeer` in vault without making HTTP call.
        let vault = try XCTUnwrap(session.vault)
        let peerDevice = Data(UUID().uuidString.lowercased().utf8)
        try vault.transaction {
            try vault.put("peer-device", cachedPeer.uuidString.lowercased(), peerDevice)
            try vault.put("peer-media-device", cachedPeer.uuidString.lowercased(), peerDevice)
        }

        // Cached peer enqueues locally immediately while capability HTTP gate is held shut.
        let voice = InlineVoiceComposer(recorder: capture)
        var commits = 0
        voice.bind(session, peer: cachedPeer) { commits += 1 }
        try capture.supplyAudio()
        voice.begin()
        try await waitFor { voice.phase == .holding }
        voice.release(held: 1.0)
        try await waitFor { commits == 1 }
        let arrivedForCached = await gate.arrivedCount
        XCTAssertEqual(arrivedForCached, 0)
        XCTAssertEqual(try session.messages(cachedPeer).count, 1)

        // Uncached peer hits capability HTTP and can be cancelled cleanly while preserving draft.
        let uncachedVoice = InlineVoiceComposer(recorder: capture)
        uncachedVoice.bind(session, peer: uncachedPeer) { commits += 1 }
        try capture.supplyAudio()
        uncachedVoice.begin()
        try await waitFor { uncachedVoice.phase == .holding }
        uncachedVoice.release(held: 1.0)
        await gate.waitUntilArrived()
        try await waitFor { uncachedVoice.phase == .sending }
        uncachedVoice.cancelSend()
        XCTAssertEqual(uncachedVoice.phase, .preview)
        XCTAssertNotNil(try session.voiceDraft(peer: uncachedPeer))
        await gate.open()
    }

    // MARK: - 8. A-H7: GroupLocalPreferences cache coherence & zero repeat DB reads

    func testGroupLocalPreferencesCacheCoherenceAndZeroRepeatDBReads() async throws {
        let root = try makeTempDir("prefs")
        let (account, vault, core) = try makeVaultAndCore(label: "prefs", root: root)
        let group = makeGroupSnapshot(account: account, title: "Prefs Group")
        let groups = try makeGroupsSession(account: account, vault: vault, core: core, groupSnapshots: [group])

        vault.debugResetTransactionCounts()
        for _ in 0..<5 {
            XCTAssertFalse(groups.preferences(group.id).muted)
        }
        XCTAssertEqual(vault.debugReadTransactionCount, 0)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)

        groups.setMuted(group.id, true)
        groups.saveDraft(group.id, "Sync draft")
        vault.debugResetTransactionCounts()
        XCTAssertTrue(groups.preferences(group.id).muted)
        XCTAssertEqual(groups.preferences(group.id).draft, "Sync draft")
        XCTAssertEqual(vault.debugReadTransactionCount, 0)

        try await groups.saveDraftOffMainActor(group.id, "Async draft")
        vault.debugResetTransactionCounts()
        XCTAssertEqual(groups.preferences(group.id).draft, "Async draft")
        XCTAssertEqual(vault.debugReadTransactionCount, 0)

        try await groups.clearDraftOffMainActor(group.id, matching: "Async draft")
        vault.debugResetTransactionCounts()
        XCTAssertEqual(groups.preferences(group.id).draft, "")
        XCTAssertEqual(vault.debugReadTransactionCount, 0)

        groups.handleMemoryWarning()
        XCTAssertTrue(groups.preferencesCache.isEmpty)
        vault.debugResetTransactionCounts()
        XCTAssertTrue(groups.preferences(group.id).muted)
        XCTAssertEqual(vault.debugReadTransactionCount, 1)

        groups.close()
        XCTAssertTrue(groups.preferencesCache.isEmpty)
    }
}
