import CryptoKit
import Foundation
import UIKit
import VipiCore
import XCTest
@testable import Vipi

// MARK: - Thread-Safe URLProtocol Mock for ServiceClient / Groups / CiphertextTransport / MagicAuth

private final class VipiNetworkMockProtocol: URLProtocol, @unchecked Sendable {
    struct MockReply: Sendable {
        let statusCode: Int
        let headers: [String: String]
        let body: Data
        let redirectLocation: String?

        init(
            statusCode: Int = 200,
            headers: [String: String] = ["Content-Type": "application/json"],
            body: Data = Data(),
            redirectLocation: String? = nil
        ) {
            self.statusCode = statusCode
            self.headers = headers
            self.body = body
            self.redirectLocation = redirectLocation
        }

        static func json(_ obj: Any, statusCode: Int = 200, headers: [String: String] = [:]) -> MockReply {
            var h = headers
            h["Content-Type"] = "application/json"
            let data = (try? JSONSerialization.data(withJSONObject: obj, options: [.sortedKeys])) ?? Data()
            return MockReply(statusCode: statusCode, headers: h, body: data)
        }
    }

    final class State: @unchecked Sendable {
        let lock = NSLock()
        var handler: (@Sendable (URLRequest, Data) -> MockReply)?
        var recordedPaths: [String] = []

        func reset(_ handler: (@Sendable (URLRequest, Data) -> MockReply)?) {
            lock.withLock {
                self.handler = handler
                self.recordedPaths.removeAll()
            }
        }

        func invoke(_ request: URLRequest, body: Data) -> MockReply {
            let h = lock.withLock {
                recordedPaths.append("\(request.httpMethod ?? "GET") \(request.url?.path ?? "")")
                return handler
            }
            return h?(request, body) ?? MockReply(statusCode: 500)
        }

        func paths() -> [String] {
            lock.withLock { recordedPaths }
        }
    }

    static let state = State()

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    private static func readBody(from request: URLRequest) -> Data {
        if let direct = request.httpBody { return direct }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buf = [UInt8](repeating: 0, count: 16_384)
        while stream.hasBytesAvailable {
            let n = stream.read(&buf, maxLength: buf.count)
            if n <= 0 { break }
            data.append(buf, count: n)
        }
        return data
    }

    override func startLoading() {
        let bodyData = Self.readBody(from: request)
        let reply = Self.state.invoke(request, body: bodyData)
        let url = request.url ?? URL(string: "https://api.mambovipi.app")!
        if let loc = reply.redirectLocation, let nextURL = URL(string: loc) {
            var headers = reply.headers
            headers["Location"] = loc
            let resp = HTTPURLResponse(
                url: url, statusCode: reply.statusCode, httpVersion: "HTTP/1.1", headerFields: headers)!
            client?.urlProtocol(self, wasRedirectedTo: URLRequest(url: nextURL), redirectResponse: resp)
            client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            client?.urlProtocolDidFinishLoading(self)
            return
        }
        var headers = reply.headers
        if headers["Content-Length"] == nil && !reply.body.isEmpty {
            headers["Content-Length"] = String(reply.body.count)
        }
        let resp = HTTPURLResponse(
            url: url, statusCode: reply.statusCode, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        if !reply.body.isEmpty {
            client?.urlProtocol(self, didLoad: reply.body)
        }
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

@MainActor
private final class MockTokenSource: ChatAccessTokenSource {
    var tokens = ["token-1", "token-2"]
    var requestedCount = 0
    var rejectedTokens: [String] = []

    func accessToken(for userID: String, rejected: String?) async throws -> String {
        _ = userID
        requestedCount += 1
        if let rejected { rejectedTokens.append(rejected) }
        return tokens[min(requestedCount - 1, tokens.count - 1)]
    }
}

@MainActor
final class NetworkGroupsMediaAndAuthTests: XCTestCase {
    override func tearDown() {
        VipiNetworkMockProtocol.state.reset(nil)
        super.tearDown()
    }

    // MARK: - 1. URLProtocol-Backed GroupsSession, Messaging, InviteLinks & CollabPlanTransport

    func testGroupsSessionCreateRenameFanoutInviteLinksLeaveAndCollabPlanTransport() async throws {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("groups-net-\(UUID())")
        let aliceVault = try MessageVault(account: alice, directory: root.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: root.appendingPathComponent("b"))
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        defer {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }

        // Establish pairwise Signal session Alice -> Bob for real encrypted group fanout!
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobPub = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))
        try MessageRequests.accept(aliceVault, peer: bob)

        final class MockGroupBackend: @unchecked Sendable {
            let lock = NSLock()
            let alice: UUID
            let bob: UUID
            let aliceDevice: UUID
            let bobDevice: UUID
            var groupID: UUID?
            var epoch = 1
            var encryptedTitle: String?
            var inviteLinkID: UUID?
            var invitePreview: String?
            var includeBobInRoster = false
            var failNextSendCode: String?
            var receivedMessagePayloads: [[String: Any]] = []

            init(alice: UUID, bob: UUID, aliceDevice: UUID, bobDevice: UUID) {
                self.alice = alice
                self.bob = bob
                self.aliceDevice = aliceDevice
                self.bobDevice = bobDevice
            }

            func snapshotDict(id: UUID) -> [String: Any] {
                var members: [[String: Any]] = [
                    [
                        "user_id": alice.uuidString.lowercased(), "display_name": "Alice", "username": "alice",
                        "role": "owner", "joined_epoch": 1, "device_id": aliceDevice.uuidString.lowercased(),
                        "chat_features_version": 1
                    ]
                ]
                if includeBobInRoster {
                    members.append([
                        "user_id": bob.uuidString.lowercased(), "display_name": "Bob", "username": "bob",
                        "role": "member", "joined_epoch": 1, "device_id": bobDevice.uuidString.lowercased(),
                        "chat_features_version": 1
                    ])
                }
                var snap: [String: Any] = [
                    "id": id.uuidString.lowercased(),
                    "title": "",
                    "epoch": epoch,
                    "state": "active",
                    "members": members,
                    "invitations": []
                ]
                if let encryptedTitle { snap["encrypted_title"] = encryptedTitle }
                if let inviteLinkID {
                    snap["invite_link"] = [
                        "id": inviteLinkID.uuidString.lowercased(),
                        "group_id": id.uuidString.lowercased(),
                        "created_by": alice.uuidString.lowercased(),
                        "created_at": "2026-12-14T12:00:00Z",
                        "expires_at": "2026-12-21T12:00:00Z",
                        "use_count": 0
                    ]
                }
                return snap
            }
        }

        let backend = MockGroupBackend(
            alice: alice, bob: bob, aliceDevice: aliceCore.device.id, bobDevice: bobCore.device.id)

        VipiNetworkMockProtocol.state.reset { request, body in
            let method = request.httpMethod ?? "GET"
            let path = request.url?.path ?? ""
            let jsonBody = (try? JSONSerialization.jsonObject(with: body)) as? [String: Any] ?? [:]

            backend.lock.lock()
            defer { backend.lock.unlock() }

            if method == "POST", path == "/v1/groups" {
                let id = UUID(uuidString: jsonBody["id"] as? String ?? "") ?? UUID()
                backend.groupID = id
                backend.epoch = 1
                backend.encryptedTitle = jsonBody["encrypted_title"] as? String
                return .json(backend.snapshotDict(id: id))
            }
            if method == "GET", path == "/v1/groups" {
                let list = backend.groupID.map { [backend.snapshotDict(id: $0)] } ?? []
                return .json(["groups": list, "invitations": []])
            }
            if method == "POST", path == "/v1/groups/invite-links/preview" {
                let gid = backend.groupID ?? UUID()
                var resp: [String: Any] = [
                    "group_id": gid.uuidString.lowercased(),
                    "title": "",
                    "member_count": 1,
                    "max_members": 16,
                    "already_member": false,
                    "expires_at": "2026-12-21T12:00:00Z",
                    "inviter": [
                        "id": backend.alice.uuidString.lowercased(), "username": "alice", "display_name": "Alice"
                    ]
                ]
                if let prev = backend.invitePreview { resp["encrypted_preview"] = prev }
                if let encTitle = backend.encryptedTitle { resp["group_encrypted_title"] = encTitle }
                return .json(resp)
            }
            if method == "POST", path == "/v1/groups/invite-links/join" {
                let gid = backend.groupID ?? UUID()
                return .json(backend.snapshotDict(id: gid))
            }
            if let gid = backend.groupID {
                let base = "/v1/groups/\(gid.uuidString.lowercased())"
                if method == "GET", path == base {
                    return .json(backend.snapshotDict(id: gid))
                }
                if method == "PATCH", path == base {
                    backend.epoch += 1
                    backend.encryptedTitle = jsonBody["encrypted_title"] as? String
                    var changed = backend.snapshotDict(id: gid)
                    if let ctrl = jsonBody["control"] as? [String: Any], let cid = ctrl["id"] as? String {
                        changed["control_acceptance"] = [
                            "id": cid, "group_id": gid.uuidString.lowercased(),
                            "epoch": backend.epoch - 1, "admitted": true, "deliveries": []
                        ]
                    }
                    return .json(changed)
                }
                if method == "POST", path == base + "/messages" {
                    if let code = backend.failNextSendCode {
                        backend.failNextSendCode = nil
                        return .json(["error": code], statusCode: 409)
                    }
                    backend.receivedMessagePayloads.append(jsonBody)
                    let msgID = (jsonBody["id"] as? String) ?? UUID().uuidString.lowercased()
                    let envelopes = (jsonBody["envelopes"] as? [[String: Any]]) ?? []
                    let deliveries: [[String: Any]] = envelopes.map { env in
                        [
                            "id": (env["id"] as? String) ?? UUID().uuidString.lowercased(),
                            "state": "queued",
                            "expires_at": "2026-12-21T12:00:00Z"
                        ]
                    }
                    return .json([
                        "id": msgID,
                        "group_id": gid.uuidString.lowercased(),
                        "epoch": backend.epoch,
                        "admitted": true,
                        "deliveries": deliveries
                    ])
                }
                if method == "POST", path == base + "/invite-links" {
                    let linkID = UUID()
                    backend.inviteLinkID = linkID
                    backend.invitePreview = jsonBody["encrypted_preview"] as? String
                    return .json([
                        "id": linkID.uuidString.lowercased(),
                        "group_id": gid.uuidString.lowercased(),
                        "created_by": backend.alice.uuidString.lowercased(),
                        "created_at": "2026-12-14T12:00:00Z",
                        "expires_at": "2026-12-21T12:00:00Z",
                        "use_count": 0
                    ])
                }
                if method == "DELETE", path == base + "/invite-links" {
                    backend.inviteLinkID = nil
                    backend.invitePreview = nil
                    return .json(["revoked": true])
                }
                if method == "POST", path == base + "/leave" {
                    let ctrl = jsonBody["control"] as? [String: Any]
                    let cid = (ctrl?["id"] as? String) ?? UUID().uuidString.lowercased()
                    return .json([
                        "left": true,
                        "control_acceptance": [
                            "id": cid, "group_id": gid.uuidString.lowercased(),
                            "epoch": backend.epoch, "admitted": true, "deliveries": []
                        ]
                    ])
                }
            }
            return .json(["error": "not_found"], statusCode: 404)
        }

        let tokenSource = MockTokenSource()
        let serviceClient = try ServiceClient(
            authentication: tokenSource, userID: "user_alice",
            endpoint: URL(string: "https://api.mambovipi.app")!,
            protocolClasses: [VipiNetworkMockProtocol.self]
        )
        let store = GroupsStore(vault: aliceVault)
        let crypto = GroupsCrypto(vault: aliceVault, core: aliceCore, store: store)
        let api = GroupsAPI(transport: serviceClient, device: aliceCore.device)
        let session = try GroupsSession(
            account: alice, api: api, store: store, crypto: crypto,
            preparePeer: { _ in }, identityReview: { _ in false }
        )
        defer { session.close() }

        // 1A. Create group with E2EE title
        let createdRaw = await session.create(title: "Kyoto Trip", invitees: [], expected: nil)
        let created = try XCTUnwrap(createdRaw)
        XCTAssertEqual(created.title, "Kyoto Trip")
        XCTAssertTrue(session.isActive(created.id))

        // 1B. Rename group -> bumps epoch & re-encrypts title
        let renamedOK = await session.rename(created, title: "Kyoto Autumn")
        XCTAssertTrue(renamedOK)
        let renamed = try XCTUnwrap(session.snapshot(created.id))
        XCTAssertEqual(renamed.title, "Kyoto Autumn")
        XCTAssertEqual(renamed.epoch, 2)

        // 1C. Refresh & local preferences (mute, draft, inbox summaries)
        await session.refresh()
        XCTAssertTrue(session.loaded)
        await session.refreshInboxSummaries()
        session.setMuted(renamed.id, true)
        XCTAssertTrue(session.preferences(renamed.id).muted)
        session.saveDraft(renamed.id, "Pack umbrellas")
        XCTAssertEqual(session.preferences(renamed.id).draft, "Pack umbrellas")

        // 1D. Invite links: create, local URL, preview decryption, join, and revoke!
        let inviteURLRaw = await session.createOrResetInviteLink(renamed)
        let inviteURL = try XCTUnwrap(inviteURLRaw)
        let withLink = try XCTUnwrap(session.snapshot(renamed.id))
        XCTAssertEqual(session.localInviteLinkURL(for: withLink), inviteURL)
        let linkToken = inviteURL.lastPathComponent
        let preview = try await session.previewGroupInviteLink(linkToken: linkToken)
        XCTAssertEqual(preview.group_id, renamed.id)
        XCTAssertEqual(preview.title, "Kyoto Autumn")
        let joined = try await session.joinGroupInviteLink(linkToken: linkToken, preview: preview)
        XCTAssertEqual(joined.id, renamed.id)
        let revokedOK = await session.revokeInviteLink(withLink)
        XCTAssertTrue(revokedOK)
        XCTAssertNil(session.snapshot(renamed.id)?.invite_link)

        // 1E. Add Bob into approved roster via authenticated GroupRosterTransition & test real encrypted fanout send!
        backend.lock.withLock {
            backend.includeBobInRoster = true
        }
        let twoMemberSnap = try await api.detail(renamed.id)
        try aliceVault.transaction {
            let currentRev = try XCTUnwrap(try session.membership.currentInTransaction(twoMemberSnap.id)).revision
            let addBob = GroupRosterTransition(
                actor_id: alice,
                action: .add,
                target_id: bob,
                from_revision: currentRev,
                to_revision: currentRev + 1,
                server_epoch: twoMemberSnap.epoch,
                previous_members: [.init(user_id: alice, role: .owner)],
                members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)]
            )
            try session.membership.applyInTransaction(addBob, group: twoMemberSnap.id, authenticatedSender: alice)
        }
        try session.put(twoMemberSnap)

        let tripID = UUID().uuidString.lowercased()
        let tripCreate = VipiCollabPayload(
            version: 1, id: tripID, kind: .trip, op: .create,
            hlc: VipiCollabHLC(epochMs: now, seq: 1, actor: "alice001")!.rawValue,
            title: "Kyoto Itinerary"
        )
        let tripPatch = VipiCollabPayload(
            version: 1, id: tripID, kind: .trip, op: .patch,
            hlc: VipiCollabHLC(epochMs: now + 1000, seq: 1, actor: "alice001")!.rawValue,
            title: "Kyoto Itinerary"
        )

        // Exercise CollabPlansSheetRouter + CollabConversationContext on BOTH group & direct scopes!
        let router = CollabPlansSheetRouter()
        router.openTrip(tripID.uppercased())
        XCTAssertEqual(router.activeTrip?.id, tripID)
        router.openChecklist("CHK-1")
        XCTAssertEqual(router.activeChecklist?.id, "chk-1")
        router.openAvailability("AVL-1")
        XCTAssertEqual(router.activeAvailability?.id, "avl-1")
        router.openDecision("DEC-1")
        XCTAssertEqual(router.activeDecision, .detail(decisionID: "dec-1"))
        router.beginPinDecision(from: String(repeating: "x", count: 200), messageID: UUID())
        if case .create(let prefill, _) = router.activeDecision {
            XCTAssertEqual(prefill.count, 160)
        } else {
            XCTFail("Expected .create decision presentation")
        }
        router.dismissDecisionBanner("DEC-1")
        XCTAssertTrue(router.dismissedDecisionIDs.contains("dec-1"))

        let chatSession = ChatSession(
            qualificationAPI: serviceClient, userID: "user_alice", ready: true,
            profile: ChatProfile(id: alice, username: "alice", display_name: "Alice"),
            vault: aliceVault
        )
        chatSession.core = aliceCore
        chatSession.history = try ConversationHistory(vault: aliceVault)
        chatSession.acceptedPeers.insert(bob)
        defer { try? chatSession.close() }

        var refreshCount = 0
        var toasts: [String] = []
        let groupCtx = CollabConversationContext(
            chat: chatSession, groups: session, group: twoMemberSnap, ref: .group(twoMemberSnap.id),
            accountID: alice, immersion: nil, nameForID: { _ in "Bob" },
            onRefresh: { refreshCount += 1 }, onToast: { toasts.append($0) }, onJumpToMessage: nil
        )
        XCTAssertEqual(groupCtx.actorName(alice.uuidString), String(localized: "You"))
        XCTAssertEqual(groupCtx.actorName(bob.uuidString), "Bob")
        XCTAssertEqual(groupCtx.actorName("not-a-uuid"), String(localized: "Member"))

        // Group create (silent == false) and patch (silent == true)
        let sentCreate = await groupCtx.sendCollab(text: "Created Kyoto Itinerary", payload: tripCreate, silent: false)
        XCTAssertTrue(sentCreate)
        let sentPatch = await groupCtx.sendCollab(text: "Updated Kyoto Itinerary", payload: tripPatch, silent: false)
        XCTAssertTrue(sentPatch)
        await session.waitForPendingSends()
        XCTAssertEqual(refreshCount, 2)
        XCTAssertNotNil(groupCtx.loadObject(tripID))
        XCTAssertEqual(groupCtx.activeTrips().count, 1)

        // Verify silent flag on wire (create omits/false, patch sets silent: true)
        let payloads = backend.lock.withLock { backend.receivedMessagePayloads }
        XCTAssertEqual(payloads.count, 2)
        XCTAssertNotEqual(payloads[0]["silent"] as? Bool, true)
        XCTAssertEqual(payloads[1]["silent"] as? Bool, true)

        // Epoch conflict handling during fanout marks message `.membershipChanged` cleanly.
        backend.lock.withLock {
            backend.failNextSendCode = "group_epoch_changed"
        }
        let conflictID = UUID()
        _ = await session.send(twoMemberSnap, text: "Conflict test", messageID: conflictID)
        await session.waitForPendingSends()
        let conflictMsg = session.messages(twoMemberSnap.id).first { $0.id == conflictID }
        XCTAssertEqual(conflictMsg?.delivery, .membershipChanged)

        // Direct CollabConversationContext sendCollab
        let directCtx = CollabConversationContext(
            chat: chatSession, groups: nil, group: nil, ref: .direct(bob),
            accountID: alice, immersion: nil, nameForID: { _ in "Bob" },
            onRefresh: { refreshCount += 1 }, onToast: { toasts.append($0) }, onJumpToMessage: nil
        )
        let directDecision = VipiCollabPayload(
            version: 1, id: UUID().uuidString.lowercased(), kind: .decision, op: .create,
            hlc: VipiCollabHLC(epochMs: now + 2000, seq: 1, actor: "alice001")!.rawValue,
            title: "Meet at 7pm",
            fields: [
                "summary": CollabRegister(
                    v: .string("Meet at 7pm"),
                    hlc: VipiCollabHLC(epochMs: now + 2000, seq: 1, actor: "alice001")!.rawValue)
            ]
        )
        let directOK = await directCtx.sendCollab(text: "Pinned: Meet at 7pm", payload: directDecision, silent: false)
        XCTAssertTrue(directOK)
        XCTAssertEqual(directCtx.activeDecisions().count, 1)

        // Leave group (solo owner) moves group to departedGroups; subsequent groupCtx.sendCollab fails gracefully.
        backend.lock.withLock {
            backend.includeBobInRoster = false
        }
        let soloSnap = try await api.detail(twoMemberSnap.id)
        try aliceVault.transaction {
            let currentRev = try XCTUnwrap(try session.membership.currentInTransaction(soloSnap.id)).revision
            let removeBob = GroupRosterTransition(
                actor_id: alice,
                action: .remove,
                target_id: bob,
                from_revision: currentRev,
                to_revision: currentRev + 1,
                server_epoch: soloSnap.epoch,
                previous_members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)],
                members: [.init(user_id: alice, role: .owner)]
            )
            try session.membership.applyInTransaction(removeBob, group: soloSnap.id, authenticatedSender: alice)
        }
        try session.put(soloSnap)
        let leftOK = await session.leave(soloSnap)
        XCTAssertTrue(leftOK)
        XCTAssertFalse(session.isActive(soloSnap.id))
        let sendAfterLeave = await groupCtx.sendCollab(text: "Late", payload: tripPatch, silent: true)
        XCTAssertFalse(sendAfterLeave)
        XCTAssertFalse(toasts.isEmpty)
    }

    // MARK: - 2. URLProtocol-Backed CiphertextTransport

    func testCiphertextTransportUploadDownloadRefreshRetryShaMismatchAndRedirectRefusal() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("cipher-tx-\(UUID())")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let ciphertext = Data((0..<4096).map { UInt8($0 % 251) })
        let sha = SHA256.hash(data: ciphertext).map { String(format: "%02x", $0) }.joined()
        let blobID = UUID().uuidString.lowercased()
        let part = MediaPart(
            blobID: blobID, role: "original", plaintextBytes: ciphertext.count - 28,
            ciphertextBytes: ciphertext.count, ciphertextSHA256: sha)
        let sourceURL = dir.appendingPathComponent("src.enc")
        try ciphertext.write(to: sourceURL)
        let device = DeviceCredential(id: UUID(), secret: String(repeating: "s", count: 43))

        // Invalid endpoints rejected immediately.
        XCTAssertThrowsError(
            try CiphertextTransport(endpoint: URL(string: "http://evil.example.com")!) { _ in "tok" })

        final class MediaCounter: @unchecked Sendable {
            let lock = NSLock()
            var uploadAttempts = 0
            var downloadAttempts = 0
            var corruptNextDownload = false
            var redirectNext = false
        }
        let counter = MediaCounter()
        let tokenSource = MockTokenSource()

        VipiNetworkMockProtocol.state.reset { request, body in
            let method = request.httpMethod ?? "GET"
            let path = request.url?.path ?? ""

            counter.lock.lock()
            let shouldRedirect = counter.redirectNext
            let shouldCorrupt = counter.corruptNextDownload
            counter.lock.unlock()

            if shouldRedirect {
                return .init(statusCode: 302, redirectLocation: "https://evil.example.com/pwn")
            }
            if method == "PUT", path == "/v1/media/\(blobID)/ciphertext" {
                counter.lock.lock()
                counter.uploadAttempts += 1
                let attempt = counter.uploadAttempts
                counter.lock.unlock()
                if attempt == 1 {
                    return .json(["error": "token_expired"], statusCode: 401)
                }
                guard body == ciphertext else { return .json(["error": "body_mismatch"], statusCode: 400) }
                return .json([
                    "id": blobID, "state": "ready",
                    "ciphertext_bytes": ciphertext.count, "ciphertext_sha256": sha
                ])
            }
            if method == "PUT", path == "/direct-upload" {
                guard body == ciphertext else { return .json(["error": "bad_body"], statusCode: 400) }
                return .init(statusCode: 200, body: Data())
            }
            if method == "GET", path == "/v1/media/\(blobID)/download" {
                return .json([
                    "id": blobID, "ciphertext_bytes": ciphertext.count, "ciphertext_sha256": sha,
                    "url": "https://cdn.mambovipi.app/blobs/\(blobID)"
                ])
            }
            if method == "GET", path == "/blobs/\(blobID)" {
                counter.lock.lock()
                counter.downloadAttempts += 1
                let attempt = counter.downloadAttempts
                counter.lock.unlock()
                if attempt == 1 {
                    return .json(["error": "expired_signature"], statusCode: 403)
                }
                var payload = ciphertext
                if shouldCorrupt { payload[0] ^= 0xFF }
                return .init(
                    statusCode: 200,
                    headers: ["Content-Type": "application/octet-stream", "Content-Length": "\(payload.count)"],
                    body: payload
                )
            }
            return .json(["error": "unexpected"], statusCode: 404)
        }

        let transport = try CiphertextTransport(
            endpoint: URL(string: "https://api.mambovipi.app")!,
            protocolClasses: [VipiNetworkMockProtocol.self]
        ) { rejected in
            try await tokenSource.accessToken(for: "user_media", rejected: rejected)
        }

        // 1. Upload retries automatically after 401 token refresh!
        let state = try await transport.upload(part, source: sourceURL, device: device)
        XCTAssertTrue(state.matches(part))
        XCTAssertEqual(tokenSource.rejectedTokens, ["token-1"])

        // 2. Direct upload to signed external HTTPS URL succeeds; non-PUT method rejected.
        try await transport.uploadDirect(part, source: sourceURL, to: "https://cdn.mambovipi.app/direct-upload")
        do {
            try await transport.uploadDirect(
                part, source: sourceURL, to: "https://cdn.mambovipi.app/direct-upload", method: "POST")
            XCTFail("Expected non-PUT direct upload rejection")
        } catch {}

        // 3. Download fetches descriptor, retries once on 403 expired URL, verifies SHA-256, writes atomically!
        let destURL = dir.appendingPathComponent("downloaded.enc")
        let savedURL = try await transport.download(part, destination: destURL, device: device)
        XCTAssertEqual(try Data(contentsOf: savedURL), ciphertext)

        // 4. SHA-256 mismatch throws MediaCryptography.Failure.authentication!
        counter.lock.withLock {
            counter.corruptNextDownload = true
        }
        do {
            _ = try await transport.download(part, destination: dir.appendingPathComponent("bad.enc"), device: device)
            XCTFail("Expected SHA-256 authentication failure")
        } catch MediaCryptography.Failure.authentication {
            // Expected!
        }

        // 5. HTTP 302 redirect refused (never followed to attacker host).
        counter.lock.withLock {
            counter.corruptNextDownload = false
            counter.redirectNext = true
        }
        do {
            _ = try await transport.upload(part, source: sourceURL, device: device)
            XCTFail("Expected 302 redirect to fail")
        } catch {}
        XCTAssertFalse(VipiNetworkMockProtocol.state.paths().contains { $0.contains("/pwn") })
    }

    // MARK: - 3. SenderLinkPreview.load (IPv4 SSRF Guard, Redirects, Byte Cap, OG/HTML & Thumbnail)

    func testSenderLinkPreviewSSRFRedirectsByteCapAndHTMLThumbnailParsing() async throws {
        // 3A. Private/reserved IPv4 ranges strictly blocked; public IPv4 allowed.
        func ipv4(_ a: UInt32, _ b: UInt32, _ c: UInt32, _ d: UInt32) -> UInt32 {
            (a << 24) | (b << 16) | (c << 8) | d
        }
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(ipv4(127, 0, 0, 1)))
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(ipv4(10, 0, 0, 1)))
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(ipv4(172, 16, 0, 1)))
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(ipv4(192, 168, 1, 1)))
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(ipv4(169, 254, 169, 254)))
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(ipv4(100, 64, 0, 1)))
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(ipv4(224, 0, 0, 1)))
        XCTAssertTrue(SenderLinkPreview.allowedIPv4(ipv4(93, 184, 216, 34)))
        XCTAssertTrue(SenderLinkPreview.allowedIPv4(ipv4(8, 8, 8, 8)))

        // 3B. Non-HTTPS & local IP URLs fail immediately before resolver.
        for bad in ["http://example.com/", "https://127.0.0.1/", "https://169.254.169.254/"] {
            do {
                _ = try await SenderLinkPreview.load(
                    URL(string: bad)!,
                    resolveAddress: { _ in
                        XCTFail("Resolver must not be called for \(bad)")
                        return "93.184.216.34"
                    },
                    rawFetch: { _, _, _, _ in Data() }
                )
                XCTFail("Expected unavailable for \(bad)")
            } catch SenderLinkPreview.Failure.unavailable {}
        }

        // 3C. Happy path: same-host 301 redirect + HTML OG title + entity decode + same-host JPEG thumbnail!
        let sampleJpeg = try XCTUnwrap(
            UIGraphicsImageRenderer(size: CGSize(width: 64, height: 64)).image { ctx in
                UIColor.systemOrange.setFill()
                ctx.fill(CGRect(x: 0, y: 0, width: 64, height: 64))
            }.jpegData(compressionQuality: 0.8)
        )
        let html = """
            <html><head>
            <meta property="og:title" content="Coffee &amp; Tea &#39;Guide&#39;">
            <meta property="og:image" content="/thumb.jpg">
            </head><body>Hi</body></html>
            """
        let preview = try await SenderLinkPreview.load(
            URL(string: "https://example.com/old")!,
            resolveAddress: { _ in "93.184.216.34" },
            rawFetch: { url, _, _, _ in
                if url.path == "/old" {
                    return Data("HTTP/1.1 301 Moved\r\nLocation: /guide\r\n\r\n".utf8)
                }
                if url.path == "/guide" {
                    return Data("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n\r\n\(html)".utf8)
                }
                if url.path == "/thumb.jpg" {
                    var resp = Data("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\n\r\n".utf8)
                    resp.append(sampleJpeg)
                    return resp
                }
                return Data("HTTP/1.1 404 Not Found\r\n\r\n".utf8)
            }
        )
        XCTAssertEqual(preview.title, "Coffee & Tea 'Guide'")
        XCTAssertNotNil(preview.thumbnail_jpeg)

        // 3D. Cross-host image redirect is strictly refused (preview still succeeds without thumbnail).
        let noCrossHostThumb = try await SenderLinkPreview.load(
            URL(string: "https://example.com/guide")!,
            resolveAddress: { _ in "93.184.216.34" },
            rawFetch: { url, _, _, _ in
                if url.path == "/guide" {
                    return Data(
                        "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\n\r\n<title>Fallback &quot;Title&quot;</title><meta property=\"og:image\" content=\"/redirect-img\">"
                            .utf8)
                }
                return Data("HTTP/1.1 302 Found\r\nLocation: https://evil.example.net/track.jpg\r\n\r\n".utf8)
            }
        )
        XCTAssertEqual(noCrossHostThumb.title, "Fallback \"Title\"")
        XCTAssertNil(noCrossHostThumb.thumbnail_jpeg)

        // 3E. Byte cap (> 128 KB HTML) and chunked transfer-encoding rejected!
        do {
            _ = try await SenderLinkPreview.load(
                URL(string: "https://example.com/huge")!,
                resolveAddress: { _ in "93.184.216.34" },
                rawFetch: { _, _, _, _ in
                    Data("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\n\r\n".utf8)
                        + Data(repeating: 0x41, count: 130 * 1024)
                }
            )
            XCTFail("Expected byte cap failure")
        } catch SenderLinkPreview.Failure.unavailable {}

        do {
            _ = try await SenderLinkPreview.load(
                URL(string: "https://example.com/chunked")!,
                resolveAddress: { _ in "93.184.216.34" },
                rawFetch: { _, _, _, _ in
                    Data(
                        "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n".utf8
                    )
                }
            )
            XCTFail("Expected Transfer-Encoding rejection")
        } catch SenderLinkPreview.Failure.unavailable {}
    }

    // MARK: - 4. URLProtocol-Backed AuthenticationManager+MagicAuth

    func testMagicAuthRequestAndVerifyHappyAndErrorPaths() async throws {
        let savedSessionKeychain = try? KeychainStore.read(account: "session")
        defer {
            if let savedSessionKeychain {
                try? KeychainStore.save(savedSessionKeychain, account: "session")
            } else {
                KeychainStore.delete(account: "session")
            }
        }
        KeychainStore.delete(account: "session")

        let auth = AuthenticationManager()
        let clientID =
            (Bundle.main.object(forInfoDictionaryKey: "WorkOSClientID") as? String)
            ?? "client_01M5S2CDSQ8F7FEX26G3CY9VS1"

        // 4A. Client-side email & code validation rejects before network.
        let badEmail = await auth.requestMagicAuthCode(
            email: "not-an-email", protocolClasses: [VipiNetworkMockProtocol.self])
        XCTAssertEqual(badEmail, .failed)
        XCTAssertNotNil(auth.errorMessage)

        let badCode = await auth.verifyMagicAuthCode(
            email: "maya@example.com", code: "abc", protocolClasses: [VipiNetworkMockProtocol.self])
        XCTAssertFalse(badCode)

        // 4B. startMagicAuth: 200 -> .codeSent, 404 Not Found -> .fallbackToBrowser, 400/429/500 -> .failed.
        VipiNetworkMockProtocol.state.reset { _, _ in .json(["sent": true], statusCode: 200) }
        let sent = await auth.requestMagicAuthCode(
            email: "Maya@Example.com", protocolClasses: [VipiNetworkMockProtocol.self])
        XCTAssertEqual(sent, .codeSent)

        VipiNetworkMockProtocol.state.reset { _, _ in .json(["detail": "Not Found"], statusCode: 404) }
        let fallback = await auth.requestMagicAuthCode(
            email: "maya@example.com", protocolClasses: [VipiNetworkMockProtocol.self])
        XCTAssertEqual(fallback, .fallbackToBrowser)

        for (status, errorCode) in [(400, "invalid_email"), (429, "too_many_requests"), (500, "internal")] {
            VipiNetworkMockProtocol.state.reset { _, _ in .json(["error": errorCode], statusCode: status) }
            let failed = await auth.requestMagicAuthCode(
                email: "maya@example.com", protocolClasses: [VipiNetworkMockProtocol.self])
            XCTAssertEqual(failed, .failed, "Expected .failed for \(errorCode)")
            XCTAssertNotNil(auth.errorMessage)
        }

        // 4C. verifyMagicAuthCode error codes -> false
        for (status, errorCode) in [(400, "invalid_magic_code"), (429, "too_many_requests"), (500, "boom")] {
            VipiNetworkMockProtocol.state.reset { _, _ in .json(["error": errorCode], statusCode: status) }
            let ok = await auth.verifyMagicAuthCode(
                email: "maya@example.com", code: "123456", protocolClasses: [VipiNetworkMockProtocol.self])
            XCTAssertFalse(ok, "Expected false for \(errorCode)")
            XCTAssertNotNil(auth.errorMessage)
        }

        // 4D. verifyMagicAuthCode happy path commits session!
        VipiNetworkMockProtocol.state.reset { _, _ in
            .json([
                "user_id": "user_01MAGICAUTHTEST",
                "access_token": "header.payload.sig",
                "refresh_token": "refresh_01TEST",
                "client_id": clientID
            ])
        }
        let verified = await auth.verifyMagicAuthCode(
            email: "maya@example.com", code: "654321", protocolClasses: [VipiNetworkMockProtocol.self])
        XCTAssertTrue(verified)
        XCTAssertEqual(auth.session?.userID, "user_01MAGICAUTHTEST")
        XCTAssertEqual(auth.session?.signInMethod, .email)
    }
}
