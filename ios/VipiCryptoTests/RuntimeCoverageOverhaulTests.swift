import CryptoKit
import Foundation
import UIKit
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

// MARK: - Deterministic Transport Harness for Runtime Coverage Tests

@MainActor
private final class ScriptedChatTransport: ChatTransport {
    var handler: ((String, String, Data?, [String: String]) async throws -> Data)?
    var recorded: [(method: String, path: String)] = []

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        _ = device
        recorded.append((method, path))
        guard let handler else { throw ServiceFailure(status: 503, code: "unhandled") }
        let data = try await handler(method, path, body, query)
        return try JSONDecoder().decode(T.self, from: data)
    }
}

@MainActor
final class RuntimeCoverageOverhaulTests: XCTestCase {
    private func makeTempVault(account: UUID = UUID()) throws -> (MessageVault, URL) {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("vipi-rt-\(UUID())")
        let vault = try MessageVault(account: account, directory: dir)
        return (vault, dir)
    }

    private func cleanupVault(_ vault: MessageVault, dir: URL) {
        try? vault.close()
        try? FileManager.default.removeItem(at: dir)
        KeychainStore.delete(account: "messages-" + vault.account.uuidString.lowercased())
    }

    private func makeTestImage(width: Int = 64, height: Int = 64, text: String? = nil) throws -> CGImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format)
        let uiImage = renderer.image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
            if let text {
                let attrs: [NSAttributedString.Key: Any] = [
                    .font: UIFont.boldSystemFont(ofSize: 28),
                    .foregroundColor: UIColor.black
                ]
                (text as NSString).draw(at: CGPoint(x: 16, y: 20), withAttributes: attrs)
            } else {
                UIColor.systemBlue.setFill()
                ctx.fill(CGRect(x: 8, y: 8, width: width - 16, height: height - 16))
            }
        }
        return try XCTUnwrap(uiImage.cgImage)
    }

    // MARK: - 1. GroupsSession+Messaging & GroupsMutation Full Lifecycle

    func testGroupsSessionMessagingSendRetryReactionPendingPlansAndMutations() async throws {
        let alice = UUID()
        let bob = UUID()
        let carol = UUID()
        let (aliceVault, aliceDir) = try makeTempVault(account: alice)
        let (bobVault, bobDir) = try makeTempVault(account: bob)
        defer {
            cleanupVault(aliceVault, dir: aliceDir)
            cleanupVault(bobVault, dir: bobDir)
        }

        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobPub = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))

        let groupID = UUID()
        let memberAlice = GroupMember(
            user_id: alice, display_name: "Alice", username: "alice_user", role: .owner,
            joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1)
        let memberBob = GroupMember(
            user_id: bob, display_name: "Bob", username: "bob_user", role: .member,
            joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1)
        let roster = GroupSnapshot(
            id: groupID, title: "Study Club", epoch: 1, state: "active",
            members: [memberAlice, memberBob], invitations: [])

        let store = GroupsStore(vault: aliceVault)
        try store.save(roster)
        try store.saveActiveIDs([groupID])
        let membership = GroupsMembership(vault: aliceVault)
        let ownerOnly = GroupSnapshot(
            id: groupID, title: "Study Club", epoch: 1, state: "active",
            members: [memberAlice], invitations: [])
        try membership.createdLocally(ownerOnly, expectedID: groupID)
        let addBob = GroupRosterTransition(
            actor_id: alice, action: .add, target_id: bob, from_revision: 1, to_revision: 2,
            server_epoch: 1,
            previous_members: [.init(user_id: alice, role: .owner)],
            members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)])
        try aliceVault.writeTransaction {
            try membership.applyInTransaction(addBob, group: groupID, authenticatedSender: alice)
        }
        let approved = try XCTUnwrap(try membership.current(groupID))

        let transport = ScriptedChatTransport()
        var nextSendError: ServiceFailure?
        var detailRoster = roster
        transport.handler = { method, path, body, _ in
            if method == "GET", path == "/v1/groups" {
                return try JSONSerialization.data(
                    withJSONObject: [
                        "groups": [JSONSerialization.jsonObject(with: try JSONEncoder().encode(detailRoster))],
                        "invitations": []
                    ])
            }
            if method == "GET", path == "/v1/groups/\(groupID.uuidString.lowercased())" {
                return try JSONEncoder().encode(detailRoster)
            }
            if method == "POST", path == "/v1/groups/\(groupID.uuidString.lowercased())/messages" {
                if let err = nextSendError { throw err }
                let reqObj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                let msgIDStr = (reqObj["id"] as? String) ?? UUID().uuidString.lowercased()
                let reqEpoch = (reqObj["epoch"] as? Int) ?? detailRoster.epoch
                let envelopes = (reqObj["envelopes"] as? [[String: Any]]) ?? []
                let deliveries: [[String: Any]] = envelopes.compactMap { env in
                    guard let envID = env["id"] as? String else { return nil }
                    return ["id": envID, "state": "accepted", "expires_at": "2027-01-01T00:00:00Z"]
                }
                return try JSONSerialization.data(withJSONObject: [
                    "id": msgIDStr,
                    "group_id": groupID.uuidString.lowercased(),
                    "epoch": reqEpoch,
                    "admitted": true,
                    "deliveries": deliveries
                ])
            }
            if method == "POST", path == "/v1/groups/\(groupID.uuidString.lowercased())/controls" {
                let reqObj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                let msgIDStr = (reqObj["id"] as? String) ?? UUID().uuidString.lowercased()
                let envelopes = (reqObj["envelopes"] as? [[String: Any]]) ?? []
                let deliveries: [[String: Any]] = envelopes.compactMap { env in
                    guard let envID = env["id"] as? String else { return nil }
                    return ["id": envID, "state": "accepted", "expires_at": "2027-01-01T00:00:00Z"]
                }
                return try JSONSerialization.data(withJSONObject: [
                    "id": msgIDStr,
                    "group_id": groupID.uuidString.lowercased(),
                    "epoch": detailRoster.epoch,
                    "admitted": true,
                    "deliveries": deliveries
                ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let crypto = GroupsCrypto(vault: aliceVault, core: aliceCore, store: store)
        var committedIDs: [UUID] = []
        let session = try GroupsSession(
            account: alice,
            api: GroupsAPI(transport: transport, device: aliceCore.device),
            store: store,
            crypto: crypto,
            preparePeer: { _ in },
            identityReview: { _ in false },
            committed: { committedIDs.append($0.id) }
        )
        defer { session.close() }

        // 1. Validation failures on send (empty text, unapproved stranger roster).
        let emptyOK = await session.send(roster, text: "   ")
        XCTAssertFalse(emptyOK)
        let stranger = GroupMember(
            user_id: UUID(), display_name: "Stranger", username: "stranger_user", role: .member,
            joined_epoch: 1, device_id: UUID(), chat_features_version: 1)
        let unapprovedRoster = GroupSnapshot(
            id: groupID, title: "Study Club", epoch: 1, state: "active",
            members: [memberAlice, memberBob, stranger], invitations: [])
        let unapprovedOK = await session.send(unapprovedRoster, text: "Untrusted member")
        XCTAssertFalse(unapprovedOK)

        // 2. Valid send -> enqueues, encrypts fanout, accepts via API, commits to timeline.
        let sentMsgID = UUID()
        var enqueuedMsg: GroupMessage?
        let sentOK = await session.send(roster, text: "Hola grupo!", messageID: sentMsgID) { enqueuedMsg = $0 }
        XCTAssertTrue(sentOK)
        await session.waitForPendingSends()
        XCTAssertEqual(enqueuedMsg?.id, sentMsgID)
        XCTAssertEqual(session.messageOriginal(sentMsgID, group: groupID), "Hola grupo!")
        XCTAssertFalse(session.historyForImmersion().isEmpty)
        XCTAssertTrue(session.approved(groupID, person: bob))

        // 3. Send reaction when all members have chat_features_version == 1.
        let acceptedMsg = try XCTUnwrap(store.message(groupID, id: sentMsgID))
        let reactionID = try await session.sendReaction(roster, target: acceptedMsg, emoji: "🔥")
        XCTAssertNotEqual(reactionID, sentMsgID)

        // Reaction rejected when peer lacks chat_features_version == 1.
        let legacyBob = GroupMember(
            user_id: bob, display_name: "Bob", username: "bob_user", role: .member,
            joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: nil)
        detailRoster = GroupSnapshot(
            id: groupID, title: "Study Club", epoch: 1, state: "active",
            members: [memberAlice, legacyBob], invitations: [])
        do {
            _ = try await session.sendReaction(roster, target: acceptedMsg, emoji: "👍")
            XCTFail("Expected reactionsUnavailable")
        } catch let err as GroupsFailure {
            XCTAssertEqual(err, .reactionsUnavailable)
        }
        detailRoster = roster

        // 4. Retry error mapping: expired TTL, chat_features_unavailable, group_epoch_changed, recipient_identity_changed, epoch mismatch.
        let expiredMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: approved.revision, sender: alice,
            text: "Too old", createdAt: now - MessageJournal.ttl - 5_000, delivery: .queued)
        try store.enqueueMessage(expiredMsg)
        await session.retry(expiredMsg)
        XCTAssertEqual(try store.message(groupID, id: expiredMsg.id)?.delivery, .expired)

        for (code, expectedDelivery): (String, GroupDelivery) in [
            ("chat_features_unavailable", .failed),
            ("group_epoch_changed", .membershipChanged),
            ("recipient_identity_changed", .identityChanged)
        ] {
            nextSendError = ServiceFailure(status: 409, code: code)
            let msg = GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: approved.revision, sender: alice,
                text: "Test \(code)", createdAt: now, delivery: .queued)
            try store.enqueueMessage(msg)
            await session.retry(msg)
            XCTAssertEqual(try store.message(groupID, id: msg.id)?.delivery, expectedDelivery)
        }
        nextSendError = nil

        // 5. synchronize() flushes queued message via O(queued) index without scanning full history.
        let queuedMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: approved.revision, sender: alice,
            text: "Queued for sync", createdAt: now, delivery: .queued)
        try store.enqueueMessage(queuedMsg)
        await session.synchronize()
        XCTAssertEqual(try store.message(groupID, id: queuedMsg.id)?.delivery, .accepted)

        // 6. Pending descriptions, pendingChanges, rejected approvals, pendingCreateTitle, GroupMutationPlan transitions.
        let groupKey = groupID.uuidString.lowercased()
        let titleKey = GroupTitleCrypto.newKey()
        let plans: [GroupMutationPlan] = [
            GroupMutationPlan(
                group: roster, request: UUID(), control: UUID(), method: "POST", suffix: "/leave", fields: [:],
                previous: approved),
            GroupMutationPlan(
                group: roster, request: UUID(), control: UUID(), method: "PATCH", suffix: "",
                fields: ["title": "New Name", "encrypted_title": "abc"], previous: approved, titleKey: titleKey),
            GroupMutationPlan(
                group: roster, request: UUID(), control: UUID(), method: "DELETE",
                suffix: "/members/\(bob.uuidString.lowercased())", fields: [:], previous: approved),
            GroupMutationPlan(
                group: roster, request: UUID(), control: UUID(), method: "PATCH",
                suffix: "/members/\(bob.uuidString.lowercased())", fields: ["role": "owner"], previous: approved),
            GroupMutationPlan(
                group: roster, request: UUID(), control: UUID(), method: "PATCH",
                suffix: "/members/\(bob.uuidString.lowercased())", fields: ["role": "admin"], previous: approved),
            GroupMutationPlan(
                group: roster, request: UUID(), control: UUID(), method: "POST", suffix: "/invitations",
                fields: ["user_id": carol.uuidString.lowercased()], previous: approved),
            GroupMutationPlan(
                group: roster, request: UUID(), control: UUID(), method: "DELETE", suffix: "/invitations/x",
                fields: [:], previous: approved)
        ]
        // Verify every GroupMutationPlan.transition branch!
        XCTAssertEqual(try plans[0].transition(actor: alice)?.action, .leave)
        XCTAssertEqual(try plans[1].transition(actor: alice)?.action, .rename)
        XCTAssertEqual(try plans[2].transition(actor: alice)?.action, .remove)
        XCTAssertEqual(try plans[3].transition(actor: alice)?.action, .transfer)
        XCTAssertEqual(try plans[4].transition(actor: alice)?.action, .role)
        XCTAssertNil(try plans[5].transition(actor: alice))

        try aliceVault.writeTransaction {
            for (idx, plan) in plans.enumerated() {
                try aliceVault.put("group-mutation", "\(groupKey)/p\(idx)", JSONEncoder().encode(plan))
            }
            try aliceVault.put("group-last-rejection", groupKey, Data([1]))
            try aliceVault.put("group-operation", "create", JSONEncoder().encode(["title": "Draft Group"]))
        }
        let descriptions = session.pendingDescriptions(
            groupID, people: [ChatProfile(id: bob, username: "bob_user", display_name: "Bob")])
        XCTAssertEqual(descriptions.count, plans.count)
        XCTAssertEqual(session.pendingChanges(groupID), plans.count)
        XCTAssertTrue(session.hasRejectedApproval(groupID))
        session.dismissRejectedApproval(groupID)
        XCTAssertFalse(session.hasRejectedApproval(groupID))
        XCTAssertEqual(session.pendingCreateTitle(), "Draft Group")
        XCTAssertTrue(try session.pendingReceipts().isEmpty)
        XCTAssertTrue(session.heldMessages(groupID).isEmpty)
        XCTAssertTrue(session.heldControls(groupID).isEmpty)
        XCTAssertTrue(session.pendingApprovals(groupID).isEmpty)
    }

    // MARK: - 2. PhotoTagImmersion (PhotoVisionOverlayModel)

    func testPhotoVisionOverlayModelResolutionGesturesAndSpacedExposure() async throws {
        let (vault, dir) = try makeTempVault()
        defer { cleanupVault(vault, dir: dir) }

        let attachmentID = "att-\(UUID().uuidString.lowercased())"
        let tags: [PhotoVisionTag] = [
            PhotoVisionTag(
                id: "obj-0", kind: .object, label: "coffee cup", score: 92,
                bbox: PhotoVisionBox(x1: 100, y1: 100, x2: 400, y2: 400)),
            PhotoVisionTag(
                id: "ocr-0", kind: .text, label: "Open Daily", score: 90,
                bbox: PhotoVisionBox(x1: 50, y1: 500, x2: 500, y2: 650)),
            PhotoVisionTag(
                id: "ocr-1", kind: .text, label: "カフェ", score: 95,
                bbox: PhotoVisionBox(x1: 520, y1: 500, x2: 900, y2: 650))
        ]
        let meta = PhotoVisionMetadata(
            engine: PhotoVisionMetadata.coreMLDFineSigLIP2Engine,
            tags: tags,
            generatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000))
        PhotoVisionCache.save(meta, attachmentID: attachmentID, vault: vault)

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { text, pair in
                if pair.target == "ja" {
                    if text == "coffee cup" { return "コーヒーカップ" }
                    if text == "Open Daily" { return "毎日営業" }
                }
                if pair.target == "en", text == "カフェ" { return "Cafe" }
                return text
            })
        immersion.attachCache(vault)
        let speech = SpeechPlayback()
        let model = PhotoVisionOverlayModel(
            attachmentID: attachmentID,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "ja"
        )
        defer {
            model.teardown()
            immersion.close()
            speech.close()
        }

        // Pre-start fallback resolution for object & text tags.
        let fallbackObj = model.resolved(for: tags[0])
        XCTAssertEqual(fallbackObj.targetText, "coffee cup")
        XCTAssertEqual(fallbackObj.displayedText(showingReading: false), "coffee cup")
        XCTAssertEqual(model.speechMessageID(for: "obj-0"), "photo-vision:\(attachmentID):obj-0")
        XCTAssertFalse(model.isSpeaking("obj-0"))

        // Start analysis (loads from cached PhotoVisionCache, translates all 3 tags offline, records exposure!).
        let image = try makeTestImage()
        model.start(image: image, vault: vault)
        for _ in 0..<80 {
            if model.resolvedByID.count == 3 { break }
            try await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertFalse(model.isAnalyzing)
        XCTAssertEqual(model.tags.count, 3)
        let resolvedCup = try XCTUnwrap(model.resolvedByID["obj-0"])
        XCTAssertEqual(resolvedCup.targetText, "コーヒーカップ")
        XCTAssertEqual(resolvedCup.knownText, "coffee cup")
        XCTAssertEqual(resolvedCup.speakLanguage, "ja")
        XCTAssertTrue(resolvedCup.canSpeak)

        let resolvedJP = try XCTUnwrap(model.resolvedByID["ocr-1"])
        XCTAssertEqual(resolvedJP.targetText, "カフェ")
        XCTAssertEqual(resolvedJP.knownText, "Cafe")

        // Gestures: tap, double-tap (toggle reading if available), peek, accessible peek.
        model.handleTap(tags[0])
        XCTAssertEqual(model.activeTagID, "obj-0")
        if resolvedCup.hasReading {
            model.handleDoubleTap(tags[0])
            XCTAssertTrue(model.romanizedTagIDs.contains("obj-0"))
            XCTAssertEqual(resolvedCup.displayedText(showingReading: true), resolvedCup.reading)
            model.handleDoubleTap(tags[0])
            XCTAssertFalse(model.romanizedTagIDs.contains("obj-0"))
        }
        model.setPeeking(tags[0], active: true)
        XCTAssertEqual(model.peekingTagID, "obj-0")
        model.setPeeking(tags[0], active: false)
        XCTAssertNil(model.peekingTagID)

        model.toggleAccessiblePeek(tags[1])
        XCTAssertEqual(model.peekingTagID, "ocr-0")
        model.toggleAccessiblePeek(tags[1])
        XCTAssertNil(model.peekingTagID)
    }

    // MARK: - 3. PushNotifications & VipiAppDelegate

    func testPushNotificationsNavigationStateAndAppDelegateCallbacks() async throws {
        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        let msgID = UUID()
        let (vault, dir) = try makeTempVault(account: account)
        defer { cleanupVault(vault, dir: dir) }

        let transport = ScriptedChatTransport()
        transport.handler = { _, _, _, _ in Data("{}".utf8) }
        let chat = ChatSession(
            qualificationAPI: transport,
            userID: "push-user",
            ready: true,
            profile: ChatProfile(id: account, username: "push_user", display_name: "Push User"),
            vault: vault
        )
        chat.core = try MessagingCore(vault: vault)
        chat.acceptedPeers.insert(peer)
        try chat.openGroups(vault, core: try XCTUnwrap(chat.core))
        let roster = GroupSnapshot(
            id: groupID, title: "Push Group", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: account, display_name: "Push User", username: "push_user",
                    role: .owner, joined_epoch: 1, device_id: chat.core?.device.id)
            ], invitations: [])
        try chat.groups?.store.save(roster)
        try chat.groups?.store.saveActiveIDs([groupID])
        try chat.openGroups(vault, core: try XCTUnwrap(chat.core))
        defer {
            PushNotifications.shared.clearInboxPresentation()
            PushNotifications.shared.detach()
            try? chat.close()
        }

        let push = PushNotifications.shared
        push.clearInboxPresentation()
        push.registrationFailed()
        XCTAssertNotNil(push.notice)
        push.receivedToken(Data([0xDE, 0xAD, 0xBE, 0xEF]))

        // Non-default action and wrong kind are ignored.
        await push.notificationOpened(kind: "unknown", actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertNil(push.inboxPresentation)
        await push.notificationOpened(kind: "inbox_changed", actionIdentifier: UNNotificationDismissActionIdentifier)
        XCTAssertNil(push.inboxPresentation)

        // Call-me snooze navigation destination (trusted peer -> .friend, blocked -> nil).
        push.callMeSnoozeOpened(
            account: account, peer: peer, actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertEqual(push.navigationDestination(for: chat), .friend(peer))
        chat.blockedPeers.insert(peer)
        XCTAssertNil(push.navigationDestination(for: chat))
        chat.blockedPeers.remove(peer)
        if let req = push.inboxPresentation { push.consumeInboxPresentation(req) }
        XCTAssertNil(push.inboxPresentation)

        // Direct reminder navigation + pendingMessageJump consumption.
        let directTarget = ReminderNavigationTarget(
            account: account, ref: .direct(peer), messageID: msgID, timestampMs: 12345)
        push.reminderOpened(target: directTarget, actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertEqual(push.navigationDestination(for: chat), .friend(peer))
        let consumedDirect = push.consumePendingMessageJump(for: .direct(peer))
        XCTAssertEqual(consumedDirect?.messageID, msgID)
        XCTAssertNil(push.consumePendingMessageJump(for: .direct(peer)))

        // Group reminder navigation via userInfo parsing.
        push.reminderOpened(
            userInfo: [
                "local_account": account.uuidString.lowercased(),
                "local_conversation": ConversationRef.group(groupID).storageKey,
                "local_message": msgID.uuidString.lowercased(),
                "local_message_ts": Int64(999)
            ],
            actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertNotNil(push.inboxPresentation)
        push.clearInboxPresentation()

        // VipiAppDelegate background inbox fetch routing.
        var syncCalls = 0
        let delegate = VipiAppDelegate {
            syncCalls += 1
            return .newData
        }
        let ignoredFetch = await delegate.application(
            UIApplication.shared, didReceiveRemoteNotification: ["kind": "other"])
        XCTAssertEqual(ignoredFetch, .noData)
        XCTAssertEqual(syncCalls, 0)
        let validFetch = await delegate.application(
            UIApplication.shared, didReceiveRemoteNotification: ["kind": "inbox_changed"])
        XCTAssertEqual(validFetch, .newData)
        XCTAssertEqual(syncCalls, 1)
    }

    // MARK: - 4. PhotoVisionStore, LanguageSwitchDownloadCoordinator, ConversationImmersion+DraftLens

    func testPhotoVisionStoreSHA256AtomicInstallAndWordPacks() async throws {
        let baseDir = FileManager.default.temporaryDirectory.appendingPathComponent("pv-store-\(UUID())")
        defer { try? FileManager.default.removeItem(at: baseDir) }

        let store = PhotoVisionStore(baseDirectory: baseDir)
        XCTAssertFalse(store.isCoreMLPackInstalled())
        XCTAssertEqual(store.installedPackBytes(), 0)

        // Streaming SHA-256 verification.
        try FileManager.default.createDirectory(at: baseDir, withIntermediateDirectories: true)
        let sampleFile = baseDir.appendingPathComponent("weights.bin")
        let bytes = Data(repeating: 0x5A, count: 100_000)
        try bytes.write(to: sampleFile)
        let expectedHex = SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined()
        XCTAssertTrue(try store.verifyFileSHA256(sampleFile, expectedHex: expectedHex))
        XCTAssertFalse(try store.verifyFileSHA256(sampleFile, expectedHex: String(repeating: "0", count: 64)))
        XCTAssertThrowsError(
            try store.verifyFileSHA256(baseDir.appendingPathComponent("missing"), expectedHex: expectedHex))

        // Invalid model name rejected.
        let stagedModelDir = baseDir.appendingPathComponent("staged.mlmodelc", isDirectory: true)
        try FileManager.default.createDirectory(at: stagedModelDir, withIntermediateDirectories: true)
        try Data("model".utf8).write(to: stagedModelDir.appendingPathComponent("coremldata.bin"))
        do {
            try await store.installCompiledModel(from: stagedModelDir, named: "evil.mlmodelc")
            XCTFail("Expected invalidModelName")
        } catch let err as PhotoVisionStore.Failure {
            XCTAssertEqual(err, .invalidModelName)
        }

        // Atomic install + replace + byte accounting + cleanup.
        try await store.installCompiledModel(from: stagedModelDir, named: PhotoVisionStore.dfineModelFileName)
        XCTAssertFalse(store.isCoreMLPackInstalled())  // Needs both models!
        try await store.installCompiledModel(from: stagedModelDir, named: PhotoVisionStore.siglip2ModelFileName)
        XCTAssertTrue(store.isCoreMLPackInstalled())
        XCTAssertGreaterThan(store.installedPackBytes(), 0)
        // Re-install replaces atomically.
        try await store.installCompiledModel(from: stagedModelDir, named: PhotoVisionStore.dfineModelFileName)
        XCTAssertTrue(store.isCoreMLPackInstalled())
        try store.removeInstalledPack()
        XCTAssertFalse(store.isCoreMLPackInstalled())

        // Bundled word packs load & cache eviction (if bundled in host app).
        if let packs = PhotoVisionStore.shared.loadBundledWordPacks() {
            XCTAssertGreaterThan(packs.core.labels.count, 0)
            XCTAssertTrue(PhotoVisionStore.shared.hasCachedWordPacks)
            PhotoVisionStore.shared.evictWordPackMemoryCache()
            XCTAssertFalse(PhotoVisionStore.shared.hasCachedWordPacks)
        }
    }

    func testLanguageSwitchDownloadCoordinatorLifecycle() async throws {
        let coordinator = LanguageSwitchDownloadCoordinator()
        var completedCount = 0
        coordinator.onCompleted = { completedCount += 1 }
        XCTAssertFalse(coordinator.busy)

        // Request with invalid/empty pairs completes immediately.
        coordinator.request(pairs: [TranslationPair(source: "en", target: "en")])
        try await Task.sleep(for: .milliseconds(60))
        XCTAssertGreaterThanOrEqual(completedCount, 1)

        // Request with sample texts exercises language detection path cleanly, then cancel resets state.
        coordinator.request(
            languages: ["en", "es"], source: "en", target: "es",
            sampleTexts: ["   ", "Bonjour mon ami, comment ça va?"])
        try await Task.sleep(for: .milliseconds(80))
        if let active = coordinator.active {
            coordinator.finish(active, error: "Network offline")
            XCTAssertEqual(coordinator.errorMessage, "Network offline")
        }
        coordinator.cancel()
        XCTAssertFalse(coordinator.busy)
        XCTAssertNil(coordinator.active)
        XCTAssertNil(coordinator.errorMessage)
    }

    func testConversationImmersionDraftLensReadOnlyAndSeedOutgoing() async throws {
        let (vault, dir) = try makeTempVault()
        defer { cleanupVault(vault, dir: dir) }

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { text in
                text.contains("Hola") ? "es" : "en"
            },
            nativeTranslation: { text, pair in
                if pair.source == "en", pair.target == "es" {
                    if text.lowercased() == "coffee" { return "café" }
                    if text.lowercased() == "tomorrow" { return "mañana" }
                    return "Café mañana por favor"
                }
                if pair.source == "es", pair.target == "en" {
                    return "Hello friend"
                }
                return text
            })
        immersion.attachCache(vault)
        defer { immersion.close() }

        // 1. Full Messages mode: forward draft & reverse meaning check & multi-sentence draft.
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        let emptyDraft = await immersion.translateDraftReadOnly("   ", seedMessageID: "empty")
        XCTAssertNil(emptyDraft)

        let fullPreviewOpt = await immersion.translateDraftReadOnly("Coffee tomorrow please", seedMessageID: "d1")
        let fullPreview = try XCTUnwrap(fullPreviewOpt)
        XCTAssertEqual(fullPreview.displayText, "Café mañana por favor")
        XCTAssertFalse(fullPreview.isReverseMeaningCheck)
        XCTAssertTrue(fullPreview.hasSpeakableAudio)

        let reversePreviewOpt = await immersion.translateDraftReadOnly("Hola amigo", seedMessageID: "d2")
        let reversePreview = try XCTUnwrap(reversePreviewOpt)
        XCTAssertEqual(reversePreview.displayText, "Hello friend")
        XCTAssertTrue(reversePreview.isReverseMeaningCheck)

        let mixedPreviewOpt = await immersion.translateDraftReadOnly(
            "Coffee tomorrow. Hola amigo!", seedMessageID: "d3")
        let mixedPreview = try XCTUnwrap(mixedPreviewOpt)
        XCTAssertTrue(mixedPreview.hasSpeakableAudio)

        immersion.seedOutgoingTranslation(fullPreview, messageID: "sent-full-1")
        XCTAssertNotNil(immersion.cached("Coffee tomorrow please", messageID: "sent-full-1"))

        // 2. Incremental (Shallow) mode: read-only MUST NOT persist IntroducedWords until seedOutgoingTranslation!
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .incremental)
        let shallowPreviewOpt = await immersion.translateDraftReadOnly("Coffee tomorrow", seedMessageID: "d4")
        let shallowPreview = try XCTUnwrap(shallowPreviewOpt)
        XCTAssertEqual(shallowPreview.mode, .incremental)
        XCTAssertNotNil(shallowPreview.shallowSeed)
        // Before send, IntroducedWords must NOT contain the previewed word.
        if let candidate = shallowPreview.shallowSeed?.introduced {
            XCTAssertNil(
                try immersion.introducedWords.word(
                    source: candidate.source, target: candidate.target, key: candidate.key))
        }
        immersion.seedOutgoingTranslation(shallowPreview, messageID: "sent-shallow-1")
        for _ in 0..<25 {
            if immersion.cached("Coffee tomorrow", messageID: "sent-shallow-1") != nil { break }
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertNotNil(immersion.cached("Coffee tomorrow", messageID: "sent-shallow-1"))
    }

    // MARK: - 5. ConversationSearch, HomeInboxSearch, AttachmentRepository, SessionKeepAlive & InvitationInbox

    func testConversationSearchDirectGroupAndHomeInboxSearchAsync() async throws {
        let account = UUID()
        let peer = UUID()
        let blockedPeer = UUID()
        let groupID = UUID()
        let (vault, dir) = try makeTempVault(account: account)
        defer { cleanupVault(vault, dir: dir) }

        let msgID = UUID()
        let photoID = UUID().uuidString.lowercased()
        let voiceID = UUID().uuidString.lowercased()
        let now: Int64 = 1_700_000_000_000
        let dummyPart = MediaPart(
            blobID: UUID().uuidString.lowercased(), role: "original",
            plaintextBytes: 128, ciphertextBytes: 156, ciphertextSHA256: String(repeating: "a", count: 64))
        let photoManifest = AttachmentManifest(
            version: 1, id: photoID, kind: .photo, key: MediaCryptography.freshKey(),
            original: dummyPart, thumbnail: nil, filename: "ramen.jpg", contentType: "image/jpeg",
            width: 100, height: 100, durationMillis: nil)
        let voiceManifest = AttachmentManifest(
            version: 1, id: voiceID, kind: .voice, key: MediaCryptography.freshKey(),
            original: dummyPart, thumbnail: nil, filename: "note.m4a", contentType: "audio/mp4",
            width: nil, height: nil, durationMillis: 2000)

        let incomingEnvelope = ChatEnvelope(
            id: msgID, sender: peer, recipient: account, createdAt: now, type: 2,
            ciphertext: Data(repeating: 1, count: 32))
        let storedIncoming = StoredChat(
            envelope: incomingEnvelope,
            text: "Check out this song tonight",
            state: "received",
            seen: true,
            attachments: [photoManifest, voiceManifest],
            features: ChatFeatures(
                link_preview: .init(url: "https://open.spotify.com/track/123", title: "Midnight Jazz")))
        try vault.writeTransaction {
            try vault.put("incoming", msgID.uuidString.lowercased(), JSONEncoder().encode(storedIncoming))
            try ConversationHistory.record(vault, kind: "incoming", id: msgID, peer: peer, createdAt: now)
        }
        PhotoVisionCache.save(
            PhotoVisionMetadata(
                engine: PhotoVisionMetadata.appleVisionEngine,
                tags: [
                    PhotoVisionTag(
                        id: "o1", kind: .object, label: "ramen bowl", score: 90,
                        bbox: PhotoVisionBox(x1: 0, y1: 0, x2: 500, y2: 500)),
                    PhotoVisionTag(
                        id: "t1", kind: .text, label: "ICHIRAN", score: 95,
                        bbox: PhotoVisionBox(x1: 0, y1: 500, x2: 500, y2: 900))
                ], generatedAtEpochMs: now),
            attachmentID: photoID, vault: vault)
        VoiceTranscriptCache.save(
            VoiceTranscriptMetadata(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                languageCode: "en", localeIdentifier: "en_US", audioDurationMs: 2000,
                truncatedAtMs: nil, segments: [], fullText: "Meet near Shibuya Crossing",
                generatedAtEpochMs: now),
            attachmentID: voiceID, vault: vault)

        // Direct search across every match source!
        let byText = await ConversationSearch.searchDirect(query: "Check", peer: peer, vault: vault)
        XCTAssertEqual(byText.first?.matchSource, .messageText)
        let byTranslation = await ConversationSearch.searchDirect(
            query: "escucha", peer: peer, vault: vault,
            residentTranslations: [msgID.uuidString.lowercased(): ["Escucha esta canción"]])
        XCTAssertEqual(byTranslation.first?.matchSource, .translation)
        let byLinkTitle = await ConversationSearch.searchDirect(query: "Midnight Jazz", peer: peer, vault: vault)
        XCTAssertEqual(byLinkTitle.first?.matchSource, .linkTitle)
        let byLinkService = await ConversationSearch.searchDirect(query: "music", peer: peer, vault: vault)
        XCTAssertEqual(byLinkService.first?.matchSource, .linkService)
        let byOCR = await ConversationSearch.searchDirect(query: "ICHIRAN", peer: peer, vault: vault)
        XCTAssertEqual(byOCR.first?.matchSource, .photoOCR)
        let byPhotoLabel = await ConversationSearch.searchDirect(query: "ramen bowl", peer: peer, vault: vault)
        XCTAssertEqual(byPhotoLabel.first?.matchSource, .photoLabel)
        let byVoice = await ConversationSearch.searchDirect(query: "Shibuya Crossing", peer: peer, vault: vault)
        XCTAssertEqual(byVoice.first?.matchSource, .voiceTranscript)
        let crossField = await ConversationSearch.searchDirect(query: "spotify ICHIRAN", peer: peer, vault: vault)
        XCTAssertEqual(crossField.count, 1)

        // Group search excludes blocked senders and withheld messages.
        let groupStore = GroupsStore(vault: vault)
        try groupStore.saveMessage(
            GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
                text: "Bring croissants", createdAt: now, delivery: .received))
        try groupStore.saveMessage(
            GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: blockedPeer,
                text: "Blocked croissants", createdAt: now + 1000, delivery: .received))
        let groupHits = await ConversationSearch.searchGroup(
            query: "croissants", groupID: groupID, vault: vault, blockedSenders: [blockedPeer])
        XCTAssertEqual(groupHits.count, 1)
        XCTAssertEqual(groupHits.first?.senderID, peer)
    }

    func testAttachmentRepositoryPrepareThumbnailCacheAndCleanup() async throws {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("att-repo-\(UUID())")
        defer {
            try? FileManager.default.removeItem(at: root)
            try? AttachmentRepository.eraseFiles(account: account)
        }
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)

        let repo = try AttachmentRepository(account: account, directory: root)
        let sourcePNG = root.appendingPathComponent("sample.png")
        let uiImage = UIImage(cgImage: try makeTestImage(width: 80, height: 80))
        try XCTUnwrap(uiImage.pngData()).write(to: sourcePNG)

        let manifest = try await repo.prepare(source: sourcePNG, kind: .photo)
        XCTAssertEqual(manifest.kind, .photo)
        XCTAssertEqual(manifest.width, 80)
        XCTAssertNotNil(manifest.thumbnail)

        // Locally cached thumbnail decodes without hitting network!
        let thumb = await repo.cachedThumbnailImage(manifest)
        XCTAssertNotNil(thumb)
        repo.discardCached(manifest)
        let afterDiscard = await repo.cachedThumbnailImage(manifest)
        XCTAssertNil(afterDiscard)

        // ChatMediaDrawerThumbnailCache LRU eviction (> 96 entries) & purge & reset.
        let cache = ChatMediaDrawerThumbnailCache.shared
        await cache.reset()
        let cg = try makeTestImage(width: 16, height: 16)
        for i in 0..<100 {
            await cache.store(cg, account: account, attachmentID: "item-\(i)")
        }
        let evicted = await cache.image(account: account, attachmentID: "item-0")
        XCTAssertNil(evicted)
        let retained = await cache.image(account: account, attachmentID: "item-99")
        XCTAssertNotNil(retained)
        await cache.purge(attachmentIDs: ["item-99"])
        let afterPurge = await cache.image(account: account, attachmentID: "item-99")
        XCTAssertNil(afterPurge)
        await cache.reset()
    }

    func testSessionKeepAliveWaiterLeaseAndInvitationInbox() async throws {
        // SingleFlightWaiter normal completion & caller cancellation isolation.
        let waiter = SingleFlightWaiter()
        let shared = Task<String, Error> {
            try await Task.sleep(for: .milliseconds(30))
            return "fresh-token"
        }
        let token = try await waiter.wait(on: shared)
        XCTAssertEqual(token, "fresh-token")

        let slowShared = Task<String, Error> {
            try await Task.sleep(for: .milliseconds(250))
            return "still-alive"
        }
        let cancelledCaller = Task<String, Error> {
            let w = SingleFlightWaiter()
            return try await w.wait(on: slowShared)
        }
        try await Task.sleep(for: .milliseconds(20))
        cancelledCaller.cancel()
        do {
            _ = try await cancelledCaller.value
            XCTFail("Expected CancellationError")
        } catch is CancellationError {}
        // Shared task MUST survive caller cancellation!
        let slowResult = try await slowShared.value
        XCTAssertEqual(slowResult, "still-alive")

        // BackgroundTaskLease & SessionKeepAlive.
        let lease = BackgroundTaskLease(name: "test-refresh")
        lease.end()
        lease.end()
        SessionKeepAlive.shared.cancel()

        // InvitationInbox full lifecycle.
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("inv-inbox-\(UUID())")
        defer { try? FileManager.default.removeItem(at: folder) }
        let inbox = InvitationInbox(folder: folder)
        XCTAssertNil(inbox.pending)
        let validToken = String(repeating: "A", count: 43)
        try inbox.receive(validToken, owner: nil, kind: .friend)
        let bound = try XCTUnwrap(try inbox.bind(to: "user-1"))
        XCTAssertEqual(bound.owner, "user-1")
        // Binding to a different user discards previous owner's invite!
        XCTAssertNil(try inbox.bind(to: "user-2"))
        XCTAssertNil(inbox.pending)

        // All claimFailed error branches.
        try inbox.receive(validToken, owner: "user-1", kind: .group)
        let gID = try XCTUnwrap(inbox.pending?.id)
        inbox.claimFailed(ServiceFailure(status: 404, code: "group_invite_link_unavailable"), id: gID)
        XCTAssertNil(inbox.pending)
        XCTAssertNotNil(inbox.notice)

        try inbox.receive(validToken, owner: "user-1", kind: .group)
        inbox.claimFailed(ServiceFailure(status: 409, code: "group_full"), id: try XCTUnwrap(inbox.pending?.id))
        XCTAssertNil(inbox.pending)

        try inbox.receive(validToken, owner: "user-1", kind: .friend)
        inbox.claimFailed(ServiceFailure(status: 202, code: "awaiting_inviter"), id: try XCTUnwrap(inbox.pending?.id))
        XCTAssertNotNil(inbox.pending)  // Preserved while awaiting inviter!

        inbox.claimFailed(ServiceFailure(status: 500, code: "transient"), id: try XCTUnwrap(inbox.pending?.id))
        XCTAssertNotNil(inbox.pending)
        inbox.cancel()
        XCTAssertNil(inbox.pending)
    }

    // MARK: - 6. ChatSession Contacts, Previews, Feedback, Async Delete, Sync Isolation & HomeInboxSearch

    func testChatSessionContactsInvitationsPreviewsFeedbackAsyncDeleteAndHomeInboxSearch() async throws {
        let account = UUID()
        let friendID = UUID()
        let unknownPeer = UUID()
        let requestPeer = UUID()
        let groupID = UUID()
        let (vault, dir) = try makeTempVault(account: account)
        defer { cleanupVault(vault, dir: dir) }

        let transport = ScriptedChatTransport()
        var inviteFallbackMode = false
        var failPendingDirect = false
        let token = String(repeating: "K", count: 43)
        let friendProfile = ChatProfile(id: friendID, username: "maya_k", display_name: "Maya Tanaka")
        let unknownProfile = ChatProfile(id: unknownPeer, username: "kenji_dev", display_name: "Kenji Sato")
        let surveyAvailable = true
        var surveyRequested = false
        var fundingSubmitted = false

        transport.handler = { method, path, _, _ in
            if method == "GET", path == "/v1/people/maya_k" {
                return try JSONEncoder().encode(friendProfile)
            }
            if method == "GET", path == "/v1/people/self_user" {
                return try JSONEncoder().encode(
                    ChatProfile(id: account, username: "self_user", display_name: "Self User"))
            }
            if method == "GET", path == "/v1/people/by-id/\(unknownPeer.uuidString.lowercased())" {
                return try JSONEncoder().encode(unknownProfile)
            }
            if method == "GET", path.hasPrefix("/v1/people/by-id/") {
                throw ServiceFailure(status: 404, code: "not_found")
            }
            if method == "POST", path == "/v1/invitations" {
                if inviteFallbackMode {
                    throw ServiceFailure(status: 404, code: "not_found")
                }
                return try JSONSerialization.data(withJSONObject: [
                    "url": "https://api.mambovipi.app/invite/join/\(token)",
                    "expires_at": "2027-01-01T00:00:00Z"
                ])
            }
            if method == "POST", path == "/v1/invitations/activate" {
                return Data(#"{"activated":true}"#.utf8)
            }
            if method == "POST", path == "/v1/invitations/claim" {
                return try JSONSerialization.data(withJSONObject: [
                    "inviter": [
                        "id": friendID.uuidString.lowercased(),
                        "username": "maya_k",
                        "display_name": "Maya Tanaka"
                    ]
                ])
            }
            if method == "GET", path == ChatFeedback.route {
                surveyRequested = true
                return Data("{\"available\":\(surveyAvailable ? "true" : "false")}".utf8)
            }
            if method == "PUT", path == ChatFeedback.route {
                fundingSubmitted = true
                return Data("{}".utf8)
            }
            if method == "GET", path == "/v1/messages/pending" {
                if failPendingDirect {
                    throw ServiceFailure(status: 503, code: "service_unavailable")
                }
                return Data(#"{"messages":[],"next_cursor":null}"#.utf8)
            }
            if method == "GET", path == "/v1/groups" {
                return Data(#"{"groups":[],"invitations":[]}"#.utf8)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let chat = ChatSession(
            qualificationAPI: transport,
            userID: "rt-chat-user",
            ready: true,
            profile: ChatProfile(id: account, username: "self_user", display_name: "Self User"),
            vault: vault
        )
        let core = try MessagingCore(vault: vault)
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        try chat.openGroups(vault, core: core)
        defer { try? chat.close() }

        // 1. Contact lookup, own-username rejection, savedFriends filtering & resolveUnknownNames.
        let found = try await chat.find("@maya_k")
        XCTAssertEqual(found.id, friendID)
        XCTAssertEqual(chat.savedFriend(friendID, account: account)?.username, "maya_k")
        XCTAssertEqual(chat.savedFriends(matching: "@maya").map(\.id), [friendID])
        XCTAssertEqual(chat.savedFriends(matching: "Tanaka").map(\.id), [friendID])
        do {
            _ = try await chat.find("self_user")
            XCTFail("Expected own_username rejection")
        } catch let err as ServiceFailure {
            XCTAssertEqual(err.code, "own_username")
        }

        // Seed incoming message from unknownPeer and requestPeer + verify negative memoization on MessageRequests.
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let incomingUnknownID = UUID()
        let incomingReqID = UUID()
        let incomingFriendID = UUID()
        try vault.writeTransaction {
            for (msgID, senderID, bodyText) in [
                (incomingUnknownID, unknownPeer, "Let us study kanji together"),
                (incomingReqID, requestPeer, "Hi stranger message request"),
                (incomingFriendID, friendID, "Matcha latte at Shibuya")
            ] {
                let env = ChatEnvelope(
                    id: msgID, sender: senderID, recipient: account, createdAt: now, type: 2,
                    ciphertext: Data(repeating: 2, count: 32))
                let stored = StoredChat(envelope: env, text: bodyText, state: "received", seen: false)
                try vault.put("incoming", msgID.uuidString.lowercased(), JSONEncoder().encode(stored))
                try ConversationHistory.record(vault, kind: "incoming", id: msgID, peer: senderID, createdAt: now)
            }
            try MessageRequests.markAcceptedInTransaction(vault, peer: friendID)
        }
        try chat.reload()
        XCTAssertFalse(try MessageRequests.isTrusted(vault, peer: requestPeer, memoize: true))
        XCTAssertTrue(
            try vault.readTransaction {
                try vault.get(MessageRequests.unacceptedRecord, requestPeer.uuidString.lowercased()) != nil
            })
        XCTAssertTrue(
            try vault.readTransaction {
                try MessageRequests.isMessageRequestInTransaction(vault, peer: requestPeer)
            })

        try await chat.resolveUnknownNames()
        XCTAssertEqual(chat.contacts[unknownPeer]?.username, "kenji_dev")

        // 2. Invitations: create (token + 404 legacy fallback), activate, claim.
        let inviteURL = try await chat.createInvitation()
        XCTAssertEqual(InvitationContinuation.token(in: inviteURL), token)
        inviteFallbackMode = true
        let fallbackURL = try await chat.createInvitation()
        XCTAssertEqual(FriendInvitationLink.username(in: fallbackURL), "self_user")
        inviteFallbackMode = false

        let outgoingDraft = OutgoingInvitation(
            url: inviteURL,
            owner_secret: String(repeating: "s", count: 43),
            expires_at: "2027-01-01T00:00:00Z",
            account: "rt-chat-user"
        )
        try await chat.activateInvitation(outgoingDraft)
        let claimedPeer = try await chat.claimInvitation(
            InvitationContinuation(id: UUID(), token: token, owner: "rt-chat-user", kind: .friend),
            isCurrent: { true }
        )
        XCTAssertEqual(claimedPeer, friendID)

        // 3. Previews, notificationDestination, and ChatFeedback intervention flow.
        try chat.setPreviewsWhileOpen(true)
        chat.offerPreview(id: incomingFriendID, peer: friendID, text: "Matcha latte at Shibuya")
        chat.offerPreview(id: incomingReqID, peer: requestPeer, text: "Secret text")
        chat.clearPreview()
        try chat.setPreviewsWhileOpen(false)
        XCTAssertEqual(
            chat.notificationDestination(account: account, peer: friendID, message: incomingFriendID), friendID)
        try chat.setOutsidePreviews(true)
        try chat.setOutsidePreviews(false)

        try vault.writeTransaction {
            var usage = ChatFeedback()
            for day in 0..<20 { usage.accepted(authoredAt: Int64(day % 7) * 86_400_000) }
            try usage.save(vault)
        }
        await chat.reconcileFeedbackHistory()
        let disabledSurvey = await chat.considerChatIntervention(whileIdle: { true })
        XCTAssertNil(disabledSurvey)
        XCTAssertFalse(chat.showingFundingSurvey)
        XCTAssertFalse(surveyRequested)
        chat.chooseFundingResponse(.yes)
        await chat.retryFundingResponse()
        XCTAssertFalse(fundingSubmitted)

        try vault.writeTransaction {
            var usage = try ChatFeedback.load(vault)
            for day in 0..<20 { usage.accepted(authoredAt: Int64(day % 14) * 86_400_000) }
            try usage.save(vault)
        }
        let reviewIntervention = await chat.considerChatIntervention(whileIdle: { true })
        XCTAssertEqual(reviewIntervention, .review)
        XCTAssertFalse(chat.showingFundingSurvey)
        XCTAssertFalse(surveyRequested)
        chat.leftForeground()
        XCTAssertFalse(chat.showingFundingSurvey)

        // 4. HomeInboxSearch async (off-MainActor) matches friend & group conversations accurately.
        let groupRoster = GroupSnapshot(
            id: groupID, title: "Tokyo Ramen Club", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: account, display_name: "Self User", username: "self_user",
                    role: .owner, joined_epoch: 1, device_id: core.device.id)
            ], invitations: [])
        try chat.groups?.store.save(groupRoster)
        try chat.groups?.store.saveActiveIDs([groupID])
        try chat.groups?.store.saveMessage(
            GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: account,
                text: "Best tonkotsu in Shinjuku", createdAt: now, delivery: .accepted))
        let groupSummary = try await GroupInboxSummary.load(vault, group: groupID)
        let friendThreads = chat.threads.filter { $0.peer == friendID }
        let conversations: [InboxConversation] =
            friendThreads.map { .friend($0) } + [.group(groupRoster, groupSummary)]

        let hitFriend = await HomeInboxSearch.matchingDestinationsAsync(
            query: "Matcha", conversations: conversations, chat: chat, groups: chat.groups)
        XCTAssertTrue(hitFriend.contains(.friend(friendID)))
        XCTAssertFalse(hitFriend.contains(.group(groupID)))

        let hitGroup = await HomeInboxSearch.matchingDestinationsAsync(
            query: "tonkotsu", conversations: conversations, chat: chat, groups: chat.groups)
        XCTAssertTrue(hitGroup.contains(.group(groupID)))

        // 5. synchronize() isolates 1:1 pending error so groups.synchronize() STILL executes!
        failPendingDirect = true
        transport.recorded.removeAll()
        await chat.synchronize()
        XCTAssertTrue(
            transport.recorded.contains(where: { $0.method == "GET" && $0.path == "/v1/groups" }),
            "1:1 pending failure must NEVER starve groups.synchronize()")
        failPendingDirect = false

        // 6. Off-MainActor deleteConversationAsync deletes conversation cleanly.
        try await chat.deleteConversationAsync(friendID)
        XCTAssertFalse(chat.threads.contains(where: { $0.peer == friendID }))
    }

    // MARK: - 7. VerifiedVoiceDownloader SHA-256, Redirect & Byte Budget + SenderLinkPreview IPv6/Redirect Paths

    func testVerifiedVoiceDownloaderSecurityGuardsAndSenderLinkPreviewEdgePaths() async throws {
        // 1. VerifiedVoiceDownloader happy path, SHA-256 mismatch, size overflow, non-HTTPS URL & non-HTTPS redirect.
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [VoiceDownloadMockURLProtocol.self]
        let downloader = VerifiedVoiceDownloader(configuration: config)
        defer { VoiceDownloadMockURLProtocol.box.set(nil) }

        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent("voice-dl-\(UUID())")
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let goodPayload = Data("verified-onnx-voice-model-bytes".utf8)
        let goodSHA = SHA256.hash(data: goodPayload).map { String(format: "%02x", $0) }.joined()
        VoiceDownloadMockURLProtocol.box.set { _ in
            VoiceDownloadMockURLProtocol.Reply(
                statusCode: 200,
                chunks: [Data("verified-onnx-".utf8), Data("voice-model-bytes".utf8)])
        }
        let okDest = tempDir.appendingPathComponent("voice.onnx")
        let progressBox = VoiceProgressCounter()
        try await downloader.downloadFile(
            from: URL(string: "https://models.mambovipi.app/en.onnx")!,
            to: okDest,
            expectedBytes: Int64(goodPayload.count),
            expectedSha256: goodSHA,
            onBytes: { progressBox.update($0) }
        )
        XCTAssertEqual(try Data(contentsOf: okDest), goodPayload)
        XCTAssertEqual(progressBox.latest(), Int64(goodPayload.count))

        // Reject non-HTTPS URL immediately.
        do {
            try await downloader.downloadFile(
                from: URL(string: "http://models.mambovipi.app/en.onnx")!,
                to: tempDir.appendingPathComponent("bad-scheme.onnx"),
                expectedBytes: 10,
                expectedSha256: goodSHA,
                onBytes: { _ in }
            )
            XCTFail("Expected nonHTTPSURL")
        } catch let err as NeuralVoiceStoreError {
            XCTAssertEqual(err, .nonHTTPSURL)
        }

        // Reject SHA-256 mismatch.
        do {
            try await downloader.downloadFile(
                from: URL(string: "https://models.mambovipi.app/en.onnx")!,
                to: tempDir.appendingPathComponent("bad-hash.onnx"),
                expectedBytes: Int64(goodPayload.count),
                expectedSha256: String(repeating: "0", count: 64),
                onBytes: { _ in }
            )
            XCTFail("Expected checksum mismatch failure")
        } catch {}

        // Reject oversized body exceeding expectedBytes.
        do {
            try await downloader.downloadFile(
                from: URL(string: "https://models.mambovipi.app/en.onnx")!,
                to: tempDir.appendingPathComponent("too-big.onnx"),
                expectedBytes: 4,
                expectedSha256: goodSHA,
                onBytes: { _ in }
            )
            XCTFail("Expected size overflow rejection")
        } catch {}

        // Reject HTTP 404 status.
        VoiceDownloadMockURLProtocol.box.set { _ in
            VoiceDownloadMockURLProtocol.Reply(statusCode: 404, chunks: [Data("missing".utf8)])
        }
        do {
            try await downloader.downloadFile(
                from: URL(string: "https://models.mambovipi.app/missing.onnx")!,
                to: tempDir.appendingPathComponent("404.onnx"),
                expectedBytes: 7,
                expectedSha256: goodSHA,
                onBytes: { _ in }
            )
            XCTFail("Expected HTTP status failure")
        } catch {}

        // 2. SenderLinkPreview redirect chain, chunked rejection, redirect loop rejection & IPv4 ranges.
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x7F00_0001))  // 127.0.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x0A00_0001))  // 10.0.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xC0A8_0101))  // 192.168.1.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xAC10_0001))  // 172.16.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xA9FE_0001))  // 169.254.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x6440_0001))  // 100.64.0.1 CGNAT
        XCTAssertTrue(SenderLinkPreview.allowedIPv4(0x5DB8_D822))  // 93.184.216.34

        let finalHTML = "<html><head><title>Redirected Guide</title></head><body>Hi</body></html>"
        let preview = try await SenderLinkPreview.load(
            URL(string: "https://example.com/start")!,
            resolveAddress: { _ in "93.184.216.34" },
            rawFetch: { url, _, _, _ in
                if url.path == "/start" {
                    return Data("HTTP/1.1 302 Found\r\nLocation: /final\r\n\r\n".utf8)
                }
                return Data("HTTP/1.0 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n\r\n\(finalHTML)".utf8)
            }
        )
        XCTAssertEqual(preview.title, "Redirected Guide")

        // Transfer-Encoding: chunked MUST be rejected under HTTP/1.0 policy.
        do {
            _ = try await SenderLinkPreview.load(
                URL(string: "https://example.com/chunked")!,
                resolveAddress: { _ in "93.184.216.34" },
                rawFetch: { _, _, _, _ in
                    Data(
                        "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nTransfer-Encoding: chunked\r\n\r\n2\r\nhi\r\n0\r\n\r\n"
                            .utf8)
                }
            )
            XCTFail("Expected chunked rejection")
        } catch is SenderLinkPreview.Failure {}

        // Endless redirect loop (> 3 hops) fails closed.
        do {
            _ = try await SenderLinkPreview.load(
                URL(string: "https://example.com/loop")!,
                resolveAddress: { _ in "93.184.216.34" },
                rawFetch: { _, _, _, _ in
                    Data("HTTP/1.1 302 Found\r\nLocation: /loop\r\n\r\n".utf8)
                }
            )
            XCTFail("Expected redirect loop rejection")
        } catch is SenderLinkPreview.Failure {}
    }
}

private final class VoiceProgressCounter: @unchecked Sendable {
    private let lock = NSLock()
    private var value: Int64 = 0
    func update(_ v: Int64) { lock.withLock { value = v } }
    func latest() -> Int64 { lock.withLock { value } }
}

private final class VoiceDownloadMockURLProtocol: URLProtocol, @unchecked Sendable {
    struct Reply: Sendable {
        let statusCode: Int
        let chunks: [Data]
    }
    final class HandlerBox: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (@Sendable (URLRequest) -> Reply)?
        func set(_ h: (@Sendable (URLRequest) -> Reply)?) { lock.withLock { handler = h } }
        func call(_ r: URLRequest) -> Reply? { lock.withLock { handler }?(r) }
    }
    static let box = HandlerBox()
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func startLoading() {
        let reply = Self.box.call(request) ?? Reply(statusCode: 500, chunks: [])
        let resp = HTTPURLResponse(
            url: request.url!, statusCode: reply.statusCode, httpVersion: "HTTP/1.1", headerFields: nil)!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        for chunk in reply.chunks {
            client?.urlProtocol(self, didLoad: chunk)
        }
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}
