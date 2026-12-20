import CryptoKit
import Foundation
import os
import UIKit
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

private final class BoostVoiceURLProtocol: URLProtocol, @unchecked Sendable {
    nonisolated(unsafe) static var handler: ((URLRequest) -> (URLResponse, Data?, URL?))?

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let handler = Self.handler else {
            client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
            return
        }
        let (response, data, redirectURL) = handler(request)
        if let redirectURL, let http = response as? HTTPURLResponse {
            client?.urlProtocol(self, wasRedirectedTo: URLRequest(url: redirectURL), redirectResponse: http)
            return
        }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        if let data {
            let mid = data.count / 2
            if mid > 0 { client?.urlProtocol(self, didLoad: data.prefix(mid)) }
            client?.urlProtocol(self, didLoad: data.dropFirst(mid))
        }
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

@MainActor
private final class BoostTransport: ChatTransport {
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
final class NonUIRuntimeBoostTests: XCTestCase {
    private func makeVault(account: UUID = UUID()) throws -> (MessageVault, URL) {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("vipi-boost-\(UUID())")
        return (try MessageVault(account: account, directory: dir), dir)
    }

    private func cleanup(_ vault: MessageVault, dir: URL) {
        try? vault.close()
        try? FileManager.default.removeItem(at: dir)
        KeychainStore.delete(account: "messages-" + vault.account.uuidString.lowercased())
    }

    // MARK: - 1. GroupsSession Invite Links, Summaries, Observers & Legacy History Backfill

    func testGroupsSessionInviteLinksSummariesObserversAndLegacyHistoryBackfill() async throws {
        let alice = UUID()
        let bob = UUID()
        let groupID = UUID()
        let (vault, dir) = try makeVault(account: alice)
        defer { cleanup(vault, dir: dir) }

        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)
        let titleKey = GroupTitleCrypto.newKey()
        try GroupTitleCrypto.saveKey(titleKey, epoch: 1, for: groupID, in: vault)
        let encTitle = try GroupTitleCrypto.encrypt("Secret Study Group", keyData: titleKey)

        let roster = GroupSnapshot(
            id: groupID, title: "Study Group", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: alice, display_name: "Alice", username: "alice_u", role: .owner,
                    joined_epoch: 1, device_id: core.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bob, display_name: "Bob", username: "bob_u", role: .member,
                    joined_epoch: 1, device_id: UUID(), chat_features_version: 1)
            ], invitations: [])
        try store.save(roster)
        try store.saveActiveIDs([groupID])

        // Seed a legacy `group-message` row WITHOUT a `group-history` index entry to exercise backfill fallback!
        let legacyMsgID = UUID()
        let now = Int64(Date().timeIntervalSince1970 * 1_000)
        let legacyMsg = GroupMessage(
            id: legacyMsgID, groupID: groupID, epoch: 1, membershipRevision: 1, sender: bob,
            text: "Legacy pre-index message", createdAt: now - 5_000, delivery: .received)
        try vault.writeTransaction {
            try vault.put(
                "group-message",
                groupID.uuidString.lowercased() + "/" + legacyMsgID.uuidString.lowercased(),
                JSONEncoder().encode(legacyMsg))
        }

        let linkID = UUID()
        var lastEncryptedPreview: String?
        let transport = BoostTransport()
        transport.handler = { method, path, body, _ in
            if method == "POST", path == "/v1/groups/\(groupID.uuidString.lowercased())/invite-links" {
                let reqObj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                lastEncryptedPreview = reqObj["encrypted_preview"] as? String
                return try JSONSerialization.data(withJSONObject: [
                    "id": linkID.uuidString.lowercased(),
                    "group_id": groupID.uuidString.lowercased(),
                    "created_by": alice.uuidString.lowercased(),
                    "created_at": "2026-12-14T00:00:00Z",
                    "expires_at": "2027-01-01T00:00:00Z",
                    "use_count": 0
                ])
            }
            if method == "POST", path == "/v1/groups/invite-links/preview" {
                var obj: [String: Any] = [
                    "group_id": groupID.uuidString.lowercased(),
                    "title": "",
                    "member_count": 2,
                    "max_members": 16,
                    "already_member": false,
                    "expires_at": "2027-01-01T00:00:00Z",
                    "inviter": [
                        "id": alice.uuidString.lowercased(),
                        "display_name": "Alice",
                        "username": "alice_u"
                    ],
                    "group_encrypted_title": encTitle.base64EncodedString()
                ]
                if let lastEncryptedPreview {
                    obj["encrypted_preview"] = lastEncryptedPreview
                }
                return try JSONSerialization.data(withJSONObject: obj)
            }
            if method == "POST", path == "/v1/groups/invite-links/join" {
                return try JSONEncoder().encode(roster)
            }
            if method == "DELETE", path == "/v1/groups/\(groupID.uuidString.lowercased())/invite-links" {
                return Data(#"{"revoked":true}"#.utf8)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let crypto = GroupsCrypto(vault: vault, core: core, store: store)
        let session = try GroupsSession(
            account: alice,
            api: GroupsAPI(transport: transport, device: core.device),
            store: store,
            crypto: crypto,
            preparePeer: { _ in },
            identityReview: { _ in false }
        )
        defer { session.close() }

        // 1. Legacy historyPage triggers backfill chunk & caches unread/messages per-group!
        let page = session.historyPage(groupID, before: nil, limit: 20)
        XCTAssertEqual(page.messages.first?.id, legacyMsgID)
        XCTAssertEqual(session.recentMessages(groupID, limit: 10).first?.id, legacyMsgID)
        XCTAssertEqual(session.unread(groupID), 1)
        XCTAssertEqual(session.unread(groupID), 1)  // hits per-group unreadCache
        XCTAssertFalse(session.hasMembershipConflict(groupID))

        await session.refreshInboxSummaries()
        XCTAssertEqual(session.inboxSummaries[groupID]?.unread, 1)
        XCTAssertEqual(session.inboxSummaries[groupID]?.latest?.line, "Legacy pre-index message")

        let obs = session.observe { _ in }
        session.removeObserver(obs)

        // 2. Invite links: create -> local URL -> preview decrypts encrypted title -> join -> revoke!
        let inviteURLRaw = await session.createOrResetInviteLink(roster)
        let inviteURL = try XCTUnwrap(inviteURLRaw)
        let updatedRoster = try XCTUnwrap(session.snapshot(groupID))
        XCTAssertEqual(session.localInviteLinkURL(for: updatedRoster), inviteURL)
        let linkToken = try XCTUnwrap(InvitationContinuation.groupToken(in: inviteURL))

        let preview = try await session.previewGroupInviteLink(linkToken: linkToken)
        XCTAssertEqual(preview.title, "Secret Study Group")
        XCTAssertEqual(preview.titleKey, titleKey)

        let joined = try await session.joinGroupInviteLink(linkToken: linkToken, preview: preview)
        XCTAssertEqual(joined.id, groupID)

        let revoked = await session.revokeInviteLink(updatedRoster)
        XCTAssertTrue(revoked)
        let afterRevoke = try XCTUnwrap(session.snapshot(groupID))
        XCTAssertNil(session.localInviteLinkURL(for: afterRevoke))
    }

    // MARK: - 2. HumanReportStore, ChatSession Reporting, Blocking & Change Username Lifecycle

    func testHumanReportStoreChatSessionBlockingReportingAndUsernameChange() async throws {
        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        let (vault, dir) = try makeVault(account: account)
        defer { cleanup(vault, dir: dir) }

        let core = try MessagingCore(vault: vault)
        let now = Int64(Date().timeIntervalSince1970 * 1_000)
        let incomingID = UUID()
        let groupMsgID = UUID()

        let incomingEnv = ChatEnvelope(
            id: incomingID, sender: peer, recipient: account, createdAt: now, type: 2,
            ciphertext: Data(repeating: 3, count: 32))
        let incomingStored = StoredChat(envelope: incomingEnv, text: "Spam link", state: "received", seen: false)
        let groupMsg = GroupMessage(
            id: groupMsgID, groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Bad group text", createdAt: now, delivery: .received)
        try vault.writeTransaction {
            try vault.put("incoming", incomingID.uuidString.lowercased(), JSONEncoder().encode(incomingStored))
            try ConversationHistory.record(vault, kind: "incoming", id: incomingID, peer: peer, createdAt: now)
            try GroupsStore(vault: vault).saveMessageInTransaction(groupMsg)
        }

        // 1. HumanReportStore idempotency and security rejections.
        let chatItem = ChatItem(
            id: incomingID, peer: peer, text: "Spam link", createdAt: now, outgoing: false,
            state: "received", cursor: "c1")
        let firstPrep = try HumanReportStore.prepare(vault: vault, peer: peer, message: chatItem, reason: .spam)
        let secondPrep = try HumanReportStore.prepare(vault: vault, peer: peer, message: chatItem, reason: .spam)
        XCTAssertEqual(firstPrep.body.report_id, secondPrep.body.report_id, "Retried report must reuse report_id")
        XCTAssertThrowsError(try HumanReportStore.prepare(vault: vault, peer: account, message: nil, reason: .other))
        let tamperedItem = ChatItem(
            id: incomingID, peer: peer, text: "Edited text", createdAt: now, outgoing: false,
            state: "received", cursor: "c1")
        XCTAssertThrowsError(
            try HumanReportStore.prepare(vault: vault, peer: peer, message: tamperedItem, reason: .harassment))

        var lastReportID: UUID?
        var usernameStatus = 200
        let transport = BoostTransport()
        transport.handler = { method, path, body, _ in
            if method == "POST", path == "/v1/reports" {
                let decoded = try JSONDecoder().decode(HumanReportBody.self, from: try XCTUnwrap(body))
                lastReportID = decoded.report_id
                return try JSONSerialization.data(withJSONObject: [
                    "reported": true, "report_id": decoded.report_id.uuidString.lowercased()
                ])
            }
            if method == "PUT", path == "/v1/blocks/\(peer.uuidString.lowercased())" {
                let obj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                return try JSONSerialization.data(withJSONObject: ["blocked": obj["blocked"] as? Bool ?? false])
            }
            if method == "GET", path == "/v1/blocks/\(peer.uuidString.lowercased())" {
                return Data(#"{"blocked":true}"#.utf8)
            }
            if method == "PATCH", path == "/v1/me/username" {
                if usernameStatus == 409 {
                    throw ServiceFailure(status: 409, code: "username_taken")
                }
                if usernameStatus == 429 {
                    throw ServiceFailure(
                        status: 429, code: "username_change_cooldown",
                        nextChangeAt: "2027-01-20T00:00:00Z")
                }
                let obj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                let next = (obj["username"] as? String) ?? "new_handle"
                return try JSONSerialization.data(withJSONObject: [
                    "id": account.uuidString.lowercased(),
                    "username": next,
                    "display_name": "Test Account",
                    "group_protocol_version": 1
                ])
            }
            if method == "PUT", path == "/v1/devices/push" {
                return Data("{}".utf8)
            }
            if method == "DELETE", path == "/v1/devices/push" {
                return Data("{}".utf8)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let chat = ChatSession(
            qualificationAPI: transport,
            userID: "boost-user",
            ready: true,
            profile: ChatProfile(id: account, username: "old_handle", display_name: "Test Account"),
            vault: vault
        )
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        defer { try? chat.close() }

        // 2. Direct & group reporting via ChatSession.
        try await chat.report(peer: peer, message: chatItem, reason: .spam)
        XCTAssertEqual(lastReportID, firstPrep.body.report_id)
        try await chat.report(peer: peer, groupMessage: groupMsg, reason: .harassment)
        XCTAssertNotNil(lastReportID)

        // 3. Blocking, unblocking, refreshBlock & reply notification invitation claim.
        try await chat.setBlocked(true, peer: peer)
        XCTAssertTrue(chat.blockedPeers.contains(peer))
        try await chat.setBlocked(false, peer: peer)
        XCTAssertFalse(chat.blockedPeers.contains(peer))
        try await chat.refreshBlock(peer)
        XCTAssertTrue(chat.blockedPeers.contains(peer))
        XCTAssertTrue(chat.claimReplyNotificationInvitation())
        XCTAssertFalse(chat.claimReplyNotificationInvitation())

        // 4. Change username: conflict, cooldown, success + push registration & removal.
        usernameStatus = 409
        let conflictOK = await chat.changeUsername("taken_name")
        XCTAssertFalse(conflictOK)
        XCTAssertNotNil(chat.notice)

        usernameStatus = 429
        let cooldownOK = await chat.changeUsername("cool_name")
        XCTAssertFalse(cooldownOK)
        XCTAssertNotNil(chat.nextUsernameChangeAt)

        chat.clearProfileNotice()
        XCTAssertNil(chat.notice)

        usernameStatus = 200
        let okChanged = await chat.changeUsername("fresh_handle")
        XCTAssertTrue(okChanged)
        XCTAssertEqual(chat.profile?.username, "fresh_handle")

        try await chat.registerPush(token: "deadbeef", environment: "sandbox")
        try await chat.removePushRegistration()
        XCTAssertTrue(transport.recorded.contains(where: { $0.method == "DELETE" && $0.path == "/v1/devices/push" }))
    }

    // MARK: - 3. PushNotifications Full Navigation + Opt-Out + LanguageSwitchDownloadCoordinator

    func testPushNotificationsNavigationOptOutAndLanguageSwitchCoordinator() async throws {
        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        let msgID = UUID()
        let (vault, dir) = try makeVault(account: account)
        defer { cleanup(vault, dir: dir) }

        let transport = BoostTransport()
        transport.handler = { method, path, _, _ in
            if method == "GET", path == "/v1/messages/pending" {
                return Data(#"{"messages":[],"next_cursor":null}"#.utf8)
            }
            if method == "GET", path == "/v1/groups" {
                return Data(#"{"groups":[],"invitations":[]}"#.utf8)
            }
            if method == "DELETE", path == "/v1/devices/push" {
                return Data("{}".utf8)
            }
            return Data("{}".utf8)
        }

        let core = try MessagingCore(vault: vault)
        let chat = ChatSession(
            qualificationAPI: transport,
            userID: "push-boost",
            ready: true,
            profile: ChatProfile(id: account, username: "push_boost", display_name: "Push Boost"),
            vault: vault
        )
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        try vault.writeTransaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
        }
        chat.acceptedPeers.insert(peer)
        try chat.openGroups(vault, core: core)
        let roster = GroupSnapshot(
            id: groupID, title: "Push Squad", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: account, display_name: "Push Boost", username: "push_boost",
                    role: .owner, joined_epoch: 1, device_id: core.device.id)
            ], invitations: [])
        try chat.groups?.store.save(roster)
        try chat.groups?.store.saveActiveIDs([groupID])
        try chat.openGroups(vault, core: core)

        let push = PushNotifications.shared
        defer {
            push.clearInboxPresentation()
            push.detach()
            try? chat.close()
        }

        await push.attach(chat)
        XCTAssertTrue(push.hasCheckedAuthorization)
        let fetchResult = await push.inboxChanged()
        XCTAssertTrue(fetchResult == .newData || fetchResult == .noData)

        // Direct reminder navigation & jump consumption.
        let directReminder = ReminderNavigationTarget(
            account: account, ref: .direct(peer), messageID: msgID, timestampMs: 1_700_000_000_000)
        push.reminderOpened(target: directReminder, actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertEqual(push.navigationDestination(for: chat), .friend(peer))
        let jumpedDirect = push.consumePendingMessageJump(for: .direct(peer))
        XCTAssertEqual(jumpedDirect?.messageID, msgID)
        XCTAssertNil(push.consumePendingMessageJump(for: .direct(peer)))

        // Group reminder navigation.
        let groupReminder = ReminderNavigationTarget(
            account: account, ref: .group(groupID), messageID: msgID, timestampMs: 1_700_000_000_000)
        push.reminderOpened(target: groupReminder, actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertEqual(push.navigationDestination(for: chat), .group(groupID))
        XCTAssertEqual(push.consumePendingMessageJump(for: .group(groupID))?.messageID, msgID)

        // Call Me snooze navigation: allowed for trusted peer, blocked for untrusted peer.
        push.callMeSnoozeOpened(account: account, peer: peer, actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertEqual(push.navigationDestination(for: chat), .friend(peer))
        let untrusted = UUID()
        push.callMeSnoozeOpened(
            account: account, peer: untrusted, actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertNil(push.navigationDestination(for: chat))

        if let req = push.inboxPresentation {
            push.consumeInboxPresentation(req)
            XCTAssertNil(push.inboxPresentation)
        }

        // Explicit opt-out disables notifications and deletes push registration on server.
        await push.disable()
        XCTAssertFalse(push.enabled)
        XCTAssertTrue(transport.recorded.contains(where: { $0.method == "DELETE" && $0.path == "/v1/devices/push" }))

        // VipiAppDelegate background notification routing.
        var synced = false
        let appDelegate = VipiAppDelegate(backgroundInboxSync: {
            synced = true
            return .newData
        })
        let ignored = await appDelegate.application(
            UIApplication.shared, didReceiveRemoteNotification: ["kind": "other"])
        XCTAssertEqual(ignored, .noData)
        XCTAssertFalse(synced)
        let handled = await appDelegate.application(
            UIApplication.shared, didReceiveRemoteNotification: ["kind": "inbox_changed"])
        XCTAssertEqual(handled, .newData)
        XCTAssertTrue(synced)

        // LanguageSwitchDownloadCoordinator queue + sample language detection + cancel lifecycle.
        let coordinator = LanguageSwitchDownloadCoordinator()
        var completed = false
        coordinator.onCompleted = { completed = true }
        coordinator.request(
            languages: ["en", "fr"],
            source: "en",
            target: "es",
            sampleTexts: ["Hola amigo, ¿cómo estás?", "Hello friend, how are you?", "   "])
        try await Task.sleep(for: .milliseconds(200))
        if let active = coordinator.active {
            coordinator.finish(active, error: "Simulated failure")
            XCTAssertEqual(coordinator.errorMessage, "Simulated failure")
        }
        coordinator.request(pairs: [.init(source: "en", target: "es"), .init(source: "en", target: "en")])
        try await Task.sleep(for: .milliseconds(100))
        coordinator.cancel()
        XCTAssertFalse(coordinator.busy)
        XCTAssertNil(coordinator.active)
        XCTAssertNil(coordinator.downloadingNames)
        _ = completed
    }

    // MARK: - 4. SenderLinkPreview Full HTML, OG Tags, JPEG Thumbnail, Redirects & SSRF Guards

    func testSenderLinkPreviewFullHTMLThumbnailRedirectsAndSSRF() async throws {
        // Generate a real 64x64 JPEG image for thumbnail downscaling & verification.
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1
        let img = UIGraphicsImageRenderer(size: CGSize(width: 64, height: 64), format: fmt).image { ctx in
            UIColor.systemOrange.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 64, height: 64))
        }
        let jpeg = try XCTUnwrap(img.jpegData(compressionQuality: 0.8))

        let resolvePublic: SenderLinkPreview.AddressResolver = { _ in "93.184.216.34" }

        // 1. 302 Redirect -> HTML with og:title, entities & same-host og:image JPEG thumbnail!
        let url = URL(string: "https://example.com/start")!
        let preview = try await SenderLinkPreview.load(url, resolveAddress: resolvePublic) { reqURL, _, _, _ in
            if reqURL.path == "/start" {
                return Data("HTTP/1.0 302 Found\r\nLocation: /article\r\n\r\n".utf8)
            }
            if reqURL.path == "/article" {
                let html = """
                    <!doctype html><html><head>
                    <meta property="og:title" content="Kyoto &amp; Nara &quot;Guide&quot; &#39;26">
                    <meta property="og:image" content="/cover.jpg">
                    </head><body>Hello</body></html>
                    """
                return Data("HTTP/1.0 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n\r\n\(html)".utf8)
            }
            if reqURL.path == "/cover.jpg" {
                var raw = Data("HTTP/1.0 200 OK\r\nContent-Type: image/jpeg\r\n\r\n".utf8)
                raw.append(jpeg)
                return raw
            }
            throw SenderLinkPreview.Failure.unavailable
        }
        XCTAssertEqual(preview.title, "Kyoto & Nara \"Guide\" '26")
        XCTAssertNotNil(preview.thumbnail_jpeg)

        // 2. Fallback to <title> stripping HTML tags when og:title absent; cross-host og:image ignored!
        let fallbackPreview = try await SenderLinkPreview.load(
            URL(string: "https://example.com/plain")!, resolveAddress: resolvePublic
        ) { _, _, _, _ in
            let html = """
                <html><head><title><b>Hello</b>   World</title>
                <meta property='og:image' content='https://other-cdn.example/pic.jpg'>
                </head></html>
                """
            return Data("HTTP/1.0 200 OK\r\nContent-Type: text/html\r\n\r\n\(html)".utf8)
        }
        XCTAssertEqual(fallbackPreview.title, "Hello World")
        XCTAssertNil(fallbackPreview.thumbnail_jpeg)

        // 3. Reject Transfer-Encoding: chunked, non-HTML Content-Type, private IPs, and truncated binary.
        do {
            _ = try await SenderLinkPreview.load(
                URL(string: "https://example.com/chunked")!, resolveAddress: resolvePublic
            ) { _, _, _, _ in
                Data("HTTP/1.0 200 OK\r\nContent-Type: text/html\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n".utf8)
            }
            XCTFail("Chunked transfer encoding must be rejected")
        } catch is SenderLinkPreview.Failure {}

        do {
            _ = try await SenderLinkPreview.load(
                URL(string: "https://example.com/json")!, resolveAddress: resolvePublic
            ) { _, _, _, _ in
                Data("HTTP/1.0 200 OK\r\nContent-Type: application/json\r\n\r\n{}".utf8)
            }
            XCTFail("Non-HTML response must be rejected")
        } catch is SenderLinkPreview.Failure {}

        // 4. UTF-8 tail trimming handles multi-byte emoji split across cap & rejects invalid binary.
        let emojiBytes = Data("Hola 🌍".utf8)
        let truncated = emojiBytes.prefix(emojiBytes.count - 1)
        XCTAssertEqual(SenderLinkPreview.decodeUTF8TrimmingIncompleteTail(truncated), "Hola ")
        XCTAssertNil(SenderLinkPreview.decodeUTF8TrimmingIncompleteTail(Data([0xFF, 0xFE, 0xFD, 0xFC, 0xFB])))

        // 5. Public vs private IPv4 checks.
        XCTAssertTrue(SenderLinkPreview.allowedIPv4(0x5DB8_D822))  // 93.184.216.34
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x7F00_0001))  // 127.0.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x0A00_0001))  // 10.0.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xAC10_0001))  // 172.16.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xC0A8_0101))  // 192.168.1.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xA9FE_A9FE))  // 169.254.169.254

        // 6. Real DNS `publicAddress` rejects localhost/loopback & real `PinnedRead` fails fast on loopback / cancel!
        do {
            _ = try await SenderLinkPreview.load(URL(string: "https://localhost/test")!)
            XCTFail("localhost must be blocked by publicAddress SSRF check")
        } catch is SenderLinkPreview.Failure {}

        let pinnedTask = Task {
            try await SenderLinkPreview.load(
                URL(string: "https://example.invalid/ping")!,
                resolveAddress: { _ in "127.0.0.1" },
                rawFetch: nil)
        }
        try await Task.sleep(for: .milliseconds(80))
        pinnedTask.cancel()
        do {
            _ = try await pinnedTask.value
            XCTFail("PinnedRead against unreachable loopback must fail or cancel")
        } catch {}
    }

    // MARK: - 5. VerifiedVoiceDownloader Streaming SHA-256, Redirects & NeuralVoiceNetworkMonitor

    func testNeuralVoiceDownloaderStreamingSHA256RedirectsAndNetworkMonitor() async throws {
        let monitor = NeuralVoiceNetworkMonitor()
        _ = await monitor.canDownload(allowCellular: true)
        _ = await monitor.canDownload(allowCellular: false)

        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [BoostVoiceURLProtocol.self]
        let downloader = VerifiedVoiceDownloader(configuration: config)
        defer { BoostVoiceURLProtocol.handler = nil }

        let payload = Data(repeating: 0x5A, count: 4_096)
        let expectedHash = SHA256.hash(data: payload).map { String(format: "%02x", $0) }.joined()
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent("vipi-voice-dl-\(UUID())")
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        // 1. Valid multi-chunk HTTPS download -> progress reported + SHA-256 verified!
        BoostVoiceURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1",
                headerFields: ["Content-Length": "\(payload.count)"])!
            return (resp, payload, nil)
        }
        let okFile = tempDir.appendingPathComponent("ok.bin")
        let progressBox = OSAllocatedUnfairLock(initialState: [Int64]())
        try await downloader.downloadFile(
            from: URL(string: "https://voices.example.com/sw.onnx")!,
            to: okFile,
            expectedBytes: Int64(payload.count),
            expectedSha256: expectedHash,
            onBytes: { bytes in progressBox.withLock { $0.append(bytes) } }
        )
        XCTAssertEqual(try Data(contentsOf: okFile), payload)
        XCTAssertFalse(progressBox.withLock { $0 }.isEmpty)

        // 2. Non-HTTPS URL rejected immediately.
        do {
            try await downloader.downloadFile(
                from: URL(string: "http://voices.example.com/sw.onnx")!,
                to: tempDir.appendingPathComponent("http.bin"),
                expectedBytes: Int64(payload.count),
                expectedSha256: expectedHash,
                onBytes: { _ in }
            )
            XCTFail("HTTP URL must be rejected")
        } catch {}

        // 3. SHA-256 mismatch rejected.
        do {
            try await downloader.downloadFile(
                from: URL(string: "https://voices.example.com/bad-hash.onnx")!,
                to: tempDir.appendingPathComponent("bad.bin"),
                expectedBytes: Int64(payload.count),
                expectedSha256: String(repeating: "0", count: 64),
                onBytes: { _ in }
            )
            XCTFail("Mismatched SHA-256 must fail")
        } catch {}

        // 4. Oversized stream beyond expectedBytes rejected.
        do {
            try await downloader.downloadFile(
                from: URL(string: "https://voices.example.com/oversize.onnx")!,
                to: tempDir.appendingPathComponent("over.bin"),
                expectedBytes: 128,
                expectedSha256: expectedHash,
                onBytes: { _ in }
            )
            XCTFail("Oversized response must fail")
        } catch {}

        // 5. HTTP 404 rejected.
        BoostVoiceURLProtocol.handler = { req in
            let resp = HTTPURLResponse(url: req.url!, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil)!
            return (resp, Data(), nil)
        }
        do {
            try await downloader.downloadFile(
                from: URL(string: "https://voices.example.com/missing.onnx")!,
                to: tempDir.appendingPathComponent("404.bin"),
                expectedBytes: 64,
                expectedSha256: expectedHash,
                onBytes: { _ in }
            )
            XCTFail("HTTP 404 must fail")
        } catch {}

        // 6. HTTPS -> HTTP redirect downgrade rejected!
        BoostVoiceURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 302, httpVersion: "HTTP/1.1",
                headerFields: ["Location": "http://insecure.example.com/model.onnx"])!
            return (resp, nil, URL(string: "http://insecure.example.com/model.onnx"))
        }
        do {
            try await downloader.downloadFile(
                from: URL(string: "https://voices.example.com/redirect")!,
                to: tempDir.appendingPathComponent("redir.bin"),
                expectedBytes: 64,
                expectedSha256: expectedHash,
                onBytes: { _ in }
            )
            XCTFail("HTTPS->HTTP redirect downgrade must fail")
        } catch {}
    }

    // MARK: - 6. GroupsSession+Messaging E2EE Send, Reactions, Retry Terminal States & Incoming Sync

    func testGroupsSessionMessagingSendRetryFailuresReactionAndIncomingSync() async throws {
        let alice = UUID()
        let bob = UUID()
        let groupID = UUID()
        let (aliceVault, aliceDir) = try makeVault(account: alice)
        let (bobVault, bobDir) = try makeVault(account: bob)
        defer {
            cleanup(aliceVault, dir: aliceDir)
            cleanup(bobVault, dir: bobDir)
        }

        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1_000)

        // Establish real Signal session between Alice and Bob!
        let pub = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        let claim = ClaimedKeys(
            request_id: reqID, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
            registration_id: pub.registration_id, identity_key: pub.identity_key,
            signed: pub.signed, one_time: pub.one_time[0])
        _ = try aliceCore.keys.establish(peer: bob, requestID: reqID, response: claim)
        let hi = try aliceCore.queue(id: UUID(), peer: bob, text: "hi", createdAt: now, now: now)
        _ = try bobCore.receive(hi, now: now)
        let reply = try bobCore.queue(id: UUID(), peer: alice, text: "hey", createdAt: now, now: now)
        _ = try aliceCore.receive(reply, now: now)

        let aliceStore = GroupsStore(vault: aliceVault)
        let bobStore = GroupsStore(vault: bobVault)
        let ownerMember = GroupMember(
            user_id: alice, display_name: "Alice", username: "alice_g", role: .owner,
            joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1)
        let bobMember = GroupMember(
            user_id: bob, display_name: "Bob", username: "bob_g", role: .member,
            joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1)
        let roster = GroupSnapshot(
            id: groupID, title: "Messaging Squad", epoch: 1, state: "active",
            members: [ownerMember, bobMember], invitations: [])
        let ownerOnly = GroupSnapshot(
            id: groupID, title: "Messaging Squad", epoch: 1, state: "active",
            members: [ownerMember], invitations: [])
        let addBob = GroupRosterTransition(
            actor_id: alice, action: .add, target_id: bob, from_revision: 1, to_revision: 2, server_epoch: 1,
            previous_members: [.init(user_id: alice, role: .owner)],
            members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)])

        for (vault, store) in [(aliceVault, aliceStore), (bobVault, bobStore)] {
            try store.save(roster)
            try store.saveActiveIDs([groupID])
            let m = GroupsMembership(vault: vault)
            if vault.account == alice {
                try m.createdLocally(ownerOnly, expectedID: groupID)
            }
            try vault.writeTransaction {
                if vault.account == bob {
                    try m.bootstrapInTransaction(
                        addBob, group: groupID, authenticatedSender: alice, confirmedInviter: alice)
                    try vault.put(
                        "peer-device", alice.uuidString.lowercased(),
                        Data(aliceCore.device.id.uuidString.lowercased().utf8))
                } else {
                    try m.applyInTransaction(addBob, group: groupID, authenticatedSender: alice)
                    try vault.put(
                        "peer-device", bob.uuidString.lowercased(), Data(bobCore.device.id.uuidString.lowercased().utf8)
                    )
                }
            }
        }

        var failSendWith: ServiceFailure?
        let transport = BoostTransport()
        transport.handler = { method, path, body, _ in
            if method == "GET", path == "/v1/groups" {
                let snapObj = try JSONSerialization.jsonObject(with: try JSONEncoder().encode(roster))
                return try JSONSerialization.data(withJSONObject: ["groups": [snapObj], "invitations": []])
            }
            if method == "GET", path == "/v1/groups/\(groupID.uuidString.lowercased())" {
                return try JSONEncoder().encode(roster)
            }
            if method == "POST", path == "/v1/groups/\(groupID.uuidString.lowercased())/messages" {
                if let failure = failSendWith { throw failure }
                let reqObj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                let msgIDStr = (reqObj["id"] as? String) ?? UUID().uuidString.lowercased()
                let envelopes = (reqObj["envelopes"] as? [[String: Any]]) ?? []
                let deliveries: [[String: Any]] = envelopes.compactMap { env in
                    guard let envID = env["id"] as? String else { return nil }
                    return ["id": envID, "state": "accepted", "expires_at": "2027-01-01T00:00:00Z"]
                }
                return try JSONSerialization.data(withJSONObject: [
                    "id": msgIDStr, "group_id": groupID.uuidString.lowercased(),
                    "epoch": 1, "admitted": true, "deliveries": deliveries
                ])
            }
            throw ServiceFailure(status: 404, code: "unhandled")
        }

        let aliceCrypto = GroupsCrypto(vault: aliceVault, core: aliceCore, store: aliceStore)
        let bobCrypto = GroupsCrypto(vault: bobVault, core: bobCore, store: bobStore)
        let session = try GroupsSession(
            account: alice,
            api: GroupsAPI(transport: transport, device: aliceCore.device),
            store: aliceStore,
            crypto: aliceCrypto,
            preparePeer: { _ in },
            identityReview: { _ in false }
        )
        defer { session.close() }

        // 1. Real E2EE group send + reaction!
        let sentID = UUID()
        let ok = await session.send(roster, text: "Hello encrypted group!", messageID: sentID)
        XCTAssertTrue(ok)
        await session.waitForPendingSends()
        let savedMsg = try XCTUnwrap(try aliceStore.message(groupID, id: sentID))
        XCTAssertEqual(savedMsg.delivery, .accepted)

        let reactID = try await session.sendReaction(roster, target: savedMsg, emoji: "🔥")
        XCTAssertNotNil(try aliceStore.message(groupID, id: reactID))

        // 2. Real terminal retry failure transitions: membershipChanged, identityChanged, failed, expired!
        for (code, expected) in [
            ("group_epoch_changed", GroupDelivery.membershipChanged),
            ("recipient_identity_changed", GroupDelivery.identityChanged),
            ("chat_features_unavailable", GroupDelivery.failed)
        ] {
            failSendWith = ServiceFailure(status: 409, code: code)
            let mid = UUID()
            _ = await session.send(roster, text: "Test \(code)", messageID: mid)
            await session.waitForPendingSends()
            XCTAssertEqual(try aliceStore.message(groupID, id: mid)?.delivery, expected)
        }
        failSendWith = nil

        let expiredID = UUID()
        let expiredMsg = GroupMessage(
            id: expiredID, groupID: groupID, epoch: 1, membershipRevision: 2, sender: alice,
            text: "Too old", createdAt: now - MessageJournal.ttl - 5_000, delivery: .queued)
        try aliceStore.saveMessage(expiredMsg)
        await session.retry(expiredMsg)
        XCTAssertEqual(try aliceStore.message(groupID, id: expiredID)?.delivery, .expired)

        // 3. Real E2EE incoming message from Bob -> Alice via session.received(_:) + receipt lifecycle + synchronize()!
        let bobMsgID = UUID()
        let bobMsg = GroupMessage(
            id: bobMsgID, groupID: groupID, epoch: 1, membershipRevision: 2, sender: bob,
            text: "Incoming from Bob over Signal!", createdAt: now + 100, delivery: .queued)
        let bobFanout = try bobCrypto.prepare(bobMsg, roster: roster, now: now + 100)
        let fanoutObj = try XCTUnwrap(try JSONSerialization.jsonObject(with: bobFanout.body) as? [String: Any])
        let fanoutEnvelopes = try XCTUnwrap(fanoutObj["envelopes"] as? [[String: Any]])
        let toAlice = try XCTUnwrap(
            fanoutEnvelopes.first(where: {
                ($0["recipient_id"] as? String)?.lowercased() == alice.uuidString.lowercased()
            })
        )
        let envID = try XCTUnwrap((toAlice["id"] as? String).flatMap(UUID.init(uuidString:)))
        let cipherType = try XCTUnwrap(toAlice["cipher_type"] as? Int)
        let cipherData = try XCTUnwrap((toAlice["ciphertext"] as? String).flatMap { Data(base64Encoded: $0) })
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let bobCreatedAt = iso.string(from: Date(timeIntervalSince1970: Double(now + 100) / 1000))
        let incoming = GroupIncoming(
            id: envID,
            sender_id: bob,
            sender_device_id: bobCore.device.id,
            recipient_device_id: aliceCore.device.id,
            created_at: bobCreatedAt,
            cipher_type: cipherType,
            ciphertext: cipherData,
            group_id: groupID,
            group_epoch: 1,
            group_message_id: bobMsgID,
            group_kind: "message"
        )
        let receivedMsg = try session.received(incoming)
        XCTAssertEqual(receivedMsg?.text, "Incoming from Bob over Signal!")
        XCTAssertEqual(session.messageOriginal(bobMsgID, group: groupID), "Incoming from Bob over Signal!")
        XCTAssertFalse(session.historyForImmersion().isEmpty)
        let receipts = try session.pendingReceipts()
        XCTAssertTrue(receipts.contains(envID))
        try session.receiptAccepted(envID)
        XCTAssertFalse(try session.pendingReceipts().contains(envID))
        _ = session.savedSenderName(groupID, person: bob)
        await session.synchronize()
    }

    // MARK: - 7. ChatSession Profile Onboarding/Recovery, Conversation Language & CallAudioRouter Lifecycle

    func testChatSessionLifecycleAndCallAudioRouter() async throws {
        // 1. CallAudioRouter hardware/session lifecycle + BT Zero-PCM guard + earcons + cleanup!
        let router = CallAudioRouter()
        router.prepareForCall()
        router.setSpeakerEnabled(true)
        router.setSpeakerEnabled(false)
        router.switchToPhoneMic()
        router.playEarcon(.linkPaused)
        router.playEarcon(.backOnline)
        router.playEarcon(.micFault)
        router.ingestCapturedPcmForGuard(samples: Array(repeating: 0, count: 320), nowMs: 1_000)
        router.ingestCapturedPcmForGuard(samples: Array(repeating: 1_500, count: 320), nowMs: 2_000)
        router.ingestMediaSourceTelemetry(
            audioLevel: 0.0, energyDelta: 0.0, durationDelta: 0.02, isMuted: false, nowMs: 3_000)
        router.ingestMediaSourceTelemetry(
            audioLevel: 0.5, energyDelta: 0.2, durationDelta: 0.04, isMuted: false, nowMs: 4_000)
        router.cancelInstantClipRecording()
        router.stopInstantClipPlayback()
        router.teardown()

        // 2. ChatSession start() -> 404 triggers auto-provisioning retry on username_taken -> ready!
        let account = UUID()
        let userID = "boost-life-" + UUID().uuidString
        var putAttempts = 0
        let transport = BoostTransport()
        transport.handler = { method, path, body, _ in
            if method == "GET", path == "/v1/me" {
                throw ServiceFailure(status: 404, code: "profile_required")
            }
            if method == "PUT", path == "/v1/me" {
                putAttempts += 1
                if putAttempts == 1 {
                    throw ServiceFailure(status: 409, code: "username_taken")
                }
                return try JSONSerialization.data(withJSONObject: [
                    "id": account.uuidString.lowercased(),
                    "username": "auto_picked",
                    "display_name": "Auto User",
                    "group_protocol_version": 1
                ])
            }
            if method == "POST", path == "/v1/devices" {
                let obj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                return try JSONSerialization.data(withJSONObject: [
                    "id": obj["device_id"] ?? UUID().uuidString, "active": true
                ])
            }
            if path == "/v1/keys" {
                return Data(#"{"revision":1,"remaining":20}"#.utf8)
            }
            if path == "/v1/messages/pending" {
                return Data(#"{"messages":[],"next_cursor":null}"#.utf8)
            }
            if path == "/v1/groups" {
                return Data(#"{"groups":[],"invitations":[]}"#.utf8)
            }
            if path == "/v1/devices/chat-features" {
                return Data(#"{"version":1,"device_id":""}"#.utf8)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let chat = try ChatSession(
            api: transport,
            userID: userID,
            signInSeed: SignInProfileSeed(method: .apple, suggestedDisplayName: "Auto User"))
        defer {
            try? chat.close()
            let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("Messages/\(account.uuidString.lowercased())")
            try? FileManager.default.removeItem(at: dir)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            KeychainStore.delete(account: "profile-" + userID)
        }
        await chat.start()
        XCTAssertTrue(chat.ready)
        XCTAssertEqual(chat.profile?.username, "auto_picked")
        XCTAssertGreaterThanOrEqual(putAttempts, 2)

        // 3. Per-conversation language overrides & reset to default!
        let peer = UUID()
        let ref = ConversationRef.direct(peer)
        XCTAssertTrue(chat.usesDefaultLanguage(ref))
        chat.setConversationLanguage(ref, target: "ja")
        XCTAssertFalse(chat.usesDefaultLanguage(ref))
        XCTAssertEqual(chat.targetLanguage(ref), "ja")
        chat.useDefaultConversationLanguage(ref)
        XCTAssertTrue(chat.usesDefaultLanguage(ref))

        // 4. Explicit createProfile validation error normalization (422 -> invalid_username) + clearProfileNotice!
        transport.handler = { method, path, _, _ in
            if method == "PUT", path == "/v1/me" {
                throw ServiceFailure(status: 422, code: "service_unavailable")
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        await chat.createProfile(username: "bad", name: "Bad")
        XCTAssertEqual(chat.lastProfileErrorCode, "invalid_username")
        XCTAssertNotNil(chat.notice)
        chat.clearProfileNotice()
        XCTAssertNil(chat.notice)
        XCTAssertNil(chat.lastProfileErrorCode)
    }

    // MARK: - 8. PhotoTextOverlayController Real Vision OCR & GroupsSession Pending/Rejected/Control State

    func testPhotoTextOverlayControllerRealVisionOcrAndGroupsPendingState() async throws {
        // 1. Real Apple Vision OCR pipeline through PhotoTextOverlayController on a crisp synthetic receipt!
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1
        let receiptImg = UIGraphicsImageRenderer(size: CGSize(width: 480, height: 320), format: fmt).image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 480, height: 320))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 32),
                .foregroundColor: UIColor.black
            ]
            NSString(string: "KYOTO CAFE\nMATCHA $6.00\nTOTAL $6.00")
                .draw(in: CGRect(x: 32, y: 40, width: 416, height: 240), withAttributes: attrs)
        }
        let cgImage = try XCTUnwrap(receiptImg.cgImage)

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in "ES: " + text }
        )
        let speech = SpeechPlayback()
        let controller = PhotoTextOverlayController(
            attachmentID: "att-ocr-boost",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            supportedVisionLanguagesProvider: { ["en-US", "es-ES", "ja-JP"] }
        )
        controller.activate(image: cgImage, viewportImageHeightPx: 844, objectTags: [])
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline && (controller.isLoading || controller.snapshot == nil) {
            try await Task.sleep(for: .milliseconds(50))
        }
        XCTAssertTrue(controller.isActive)
        if let first = controller.resolvedBlocks.first {
            controller.setRevealingBlock(first.id, active: true)
            XCTAssertEqual(controller.revealedBlockID, first.id)
            controller.setRevealingBlock(first.id, active: false)
            controller.setPeekingBlock(first.id)
            XCTAssertEqual(controller.activePeekBlock?.id, first.id)
            controller.toggleReading(for: first.id)
            XCTAssertTrue(controller.showingReadingBlockIDs.contains(first.id))
            _ = controller.speechMessageID(for: first.id)
            _ = controller.isSpeakingBlock(first.id)
            controller.speakBlock(first)
            controller.speakAllBlocks()
            _ = controller.coexistencePlan(
                objectTags: [],
                imageSize: PhotoVisionSize(width: 480, height: 320),
                containerSize: PhotoVisionSize(width: 400, height: 800),
                transform: .identity,
                safeBounds: PhotoVisionRect(x: 0, y: 0, width: 400, height: 800))
        }
        controller.dismissNotice()
        controller.deactivate()
        XCTAssertFalse(controller.isActive)
        controller.teardown()

        // 2. GroupsSession pending/rejected approval/held state & group create/rename/answer decline!
        let owner = UUID()
        let member = UUID()
        let groupID = UUID()
        let (vault, dir) = try makeVault(account: owner)
        defer { cleanup(vault, dir: dir) }

        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)
        let roster = GroupSnapshot(
            id: groupID, title: "Pending Squad", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: owner, display_name: "Owner", username: "owner_p", role: .owner,
                    joined_epoch: 1, device_id: core.device.id, chat_features_version: 1)
            ], invitations: [])
        try store.save(roster)
        try store.saveActiveIDs([groupID])
        let membership = GroupsMembership(vault: vault)
        try membership.createdLocally(roster, expectedID: groupID)
        try vault.writeTransaction {
            try vault.put("group-last-rejection", groupID.uuidString.lowercased(), Data([1]))
            try vault.put("group-operation", "create", Data(#"{"title":"Draft Group"}"#.utf8))
        }

        let transport = BoostTransport()
        transport.handler = { method, path, body, _ in
            if method == "GET", path == "/v1/groups" {
                let snapObj = try JSONSerialization.jsonObject(with: try JSONEncoder().encode(roster))
                return try JSONSerialization.data(withJSONObject: ["groups": [snapObj], "invitations": []])
            }
            if method == "POST", path == "/v1/groups" {
                let reqObj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                let newID = (reqObj["id"] as? String) ?? UUID().uuidString.lowercased()
                let title = (reqObj["title"] as? String) ?? "New Squad"
                return try JSONSerialization.data(withJSONObject: [
                    "id": newID, "title": title, "epoch": 1, "state": "active",
                    "members": [
                        [
                            "user_id": owner.uuidString.lowercased(), "display_name": "Owner",
                            "username": "owner_p", "role": "owner", "joined_epoch": 1,
                            "device_id": core.device.id.uuidString.lowercased(), "chat_features_version": 1
                        ]
                    ],
                    "invitations": []
                ])
            }
            if method == "POST", path.contains("/invitations/"), path.hasSuffix("/decline") {
                return Data(#"{"declined":true}"#.utf8)
            }
            if method == "PATCH", path == "/v1/groups/\(groupID.uuidString.lowercased())" {
                var renamed = roster
                renamed.title = "Renamed Squad"
                let snapObj = try JSONSerialization.jsonObject(with: try JSONEncoder().encode(renamed))
                return try JSONSerialization.data(withJSONObject: ["group": snapObj])
            }
            throw ServiceFailure(status: 404, code: "unhandled")
        }

        let crypto = GroupsCrypto(vault: vault, core: core, store: store)
        let session = try GroupsSession(
            account: owner,
            api: GroupsAPI(transport: transport, device: core.device),
            store: store,
            crypto: crypto,
            preparePeer: { _ in },
            identityReview: { _ in false }
        )
        defer { session.close() }

        XCTAssertTrue(session.hasRejectedApproval(groupID))
        session.dismissRejectedApproval(groupID)
        XCTAssertFalse(session.hasRejectedApproval(groupID))
        XCTAssertEqual(session.pendingCreateTitle(), "Draft Group")
        XCTAssertEqual(session.pendingDescriptions(groupID, people: []), [])
        XCTAssertEqual(session.heldMessages(groupID).count, 0)
        XCTAssertEqual(session.heldControls(groupID).count, 0)
        session.retryHeld(groupID)

        let inv = GroupInvitation(
            id: UUID(), group_id: UUID(), title: "Decline Me", invited_by: member,
            epoch: 1, expires_at: "2027-01-01T00:00:00Z")
        await session.answer(inv, accept: false)
        _ = await session.rename(roster, title: "Renamed Squad")
        await session.refresh()
        XCTAssertTrue(session.loaded)
    }
}
