import Foundation
import LibSignalClient
import SQLite3
import UIKit
import UserNotifications
import VipiCore
import XCTest
import os
@testable import Vipi

private final class Rc8MockURLProtocol: URLProtocol, @unchecked Sendable {
    struct MockResponse: Sendable {
        let statusCode: Int
        let body: Data
    }

    final class State: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (@Sendable (URLRequest) -> MockResponse)?

        func set(_ handler: (@Sendable (URLRequest) -> MockResponse)?) {
            lock.withLock { self.handler = handler }
        }

        func handle(_ request: URLRequest) -> MockResponse {
            let current = lock.withLock { handler }
            return current?(request) ?? MockResponse(statusCode: 500, body: Data())
        }
    }

    static let state = State()
    private var cancelled = false

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let spec = Self.state.handle(request)
        let url = request.url ?? NotificationServiceProcessor.defaultEndpoint
        let response = HTTPURLResponse(
            url: url, statusCode: spec.statusCode, httpVersion: "HTTP/1.1",
            headerFields: ["Content-Type": "application/json"])!
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let self, !self.cancelled else { return }
            self.client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            if !spec.body.isEmpty {
                self.client?.urlProtocol(self, didLoad: spec.body)
            }
            if !self.cancelled {
                self.client?.urlProtocolDidFinishLoading(self)
            }
        }
    }

    override func stopLoading() {
        cancelled = true
    }
}

final class Rc8QuickReplyAndPolishTests: XCTestCase {
    private static let validSha256 =
        "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0"

    private struct PairFixture {
        let alice: UUID
        let bob: UUID
        let root: URL
        let bobDir: URL
        let aliceVault: MessageVault
        let bobVault: MessageVault
        let aliceCore: MessagingCore
        let bobCore: MessagingCore
        let consent: NotificationConsent
        let grant: NotificationGrant

        func cleanup() {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
    }

    private func makeFixture(acceptOnBob: Bool) throws -> PairFixture {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc8-qr-\(UUID())")
        let aliceDir = root.appendingPathComponent("alice")
        let bobDir = root.appendingPathComponent("bob")
        let aliceVault = try MessageVault(account: alice, directory: aliceDir)
        let bobVault = try MessageVault(account: bob, directory: bobDir)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobPub = try bobCore.keys.publication(now: now, count: 1)
        let req1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: req1,
            response: ClaimedKeys(
                request_id: req1, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))

        let alicePub = try aliceCore.keys.publication(now: now, count: 1)
        let req2 = UUID()
        _ = try bobCore.keys.establish(
            peer: alice, requestID: req2,
            response: ClaimedKeys(
                request_id: req2, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: alicePub.registration_id, identity_key: alicePub.identity_key,
                signed: alicePub.signed, one_time: try XCTUnwrap(alicePub.one_time.first)))

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -5))
        try aliceVault.transaction { try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob) }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            if acceptOnBob {
                try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
            }
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)
        return PairFixture(
            alice: alice, bob: bob, root: root, bobDir: bobDir,
            aliceVault: aliceVault, bobVault: bobVault, aliceCore: aliceCore, bobCore: bobCore,
            consent: consent, grant: grant)
    }

    private func makeSessionFactory() -> @Sendable () -> URLSession {
        {
            let config = URLSessionConfiguration.ephemeral
            config.httpShouldSetCookies = false
            config.urlCache = nil
            config.protocolClasses = [Rc8MockURLProtocol.self]
            return URLSession(
                configuration: config,
                delegate: NotificationServiceRefuseRedirects(),
                delegateQueue: nil
            )
        }
    }

    private func makeRequest(ticket: String = String(repeating: "r", count: 96)) -> UNNotificationRequest {
        let content = UNMutableNotificationContent()
        content.title = "Vipi"
        content.body = "You have a new message."
        content.sound = .default
        content.userInfo = ["kind": "inbox_changed", "preview": ticket]
        return UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
    }

    private func deliver(
        _ processor: NotificationServiceProcessor,
        request: UNNotificationRequest
    ) async -> (title: String, body: String, categoryIdentifier: String, threadIdentifier: String) {
        await withCheckedContinuation { continuation in
            let once = OSAllocatedUnfairLock(initialState: false)
            processor.didReceive(request) { content in
                let shouldResume = once.withLock { done -> Bool in
                    guard !done else { return false }
                    done = true
                    return true
                }
                if shouldResume {
                    continuation.resume(
                        returning: (
                            title: content.title,
                            body: content.body,
                            categoryIdentifier: content.categoryIdentifier,
                            threadIdentifier: content.threadIdentifier
                        )
                    )
                }
            }
        }
    }

    private func makeDirectEnvelopeJSON(
        routed: RoutedMessage, peer: UUID, displayName: String, acceptedAt: Double
    ) throws -> Data {
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let createdAt = iso.string(from: Date(timeIntervalSince1970: Double(routed.envelope.createdAt) / 1000.0))
        let payload: [String: Any] = [
            "id": routed.envelope.id.uuidString.lowercased(),
            "peer": peer.uuidString.lowercased(),
            "display_name": displayName,
            "accepted_at": acceptedAt,
            "messages": [
                [
                    "id": routed.envelope.id.uuidString.lowercased(),
                    "sender_id": peer.uuidString.lowercased(),
                    "sender_device_id": routed.senderDevice.uuidString.lowercased(),
                    "recipient_device_id": routed.recipientDevice.uuidString.lowercased(),
                    "created_at": createdAt,
                    "cipher_type": routed.envelope.type,
                    "ciphertext": routed.envelope.ciphertext.base64EncodedString()
                ]
            ]
        ]
        return try JSONSerialization.data(withJSONObject: payload)
    }

    // MARK: - 1. Category Registration Contract

    func testQuickReplyCategoryUsesAuthenticationRequiredAndNoForeground() throws {
        let category = NotificationQuickReply.makeMessageReplyCategory()
        XCTAssertEqual(category.identifier, "vipi.message.reply")
        XCTAssertEqual(category.identifier, NotificationServiceProcessor.replyCategoryIdentifier)
        XCTAssertEqual(category.actions.count, 1)
        let action = try XCTUnwrap(category.actions.first as? UNTextInputNotificationAction)
        XCTAssertEqual(action.identifier, "vipi.message.reply.action")
        XCTAssertTrue(action.options.contains(.authenticationRequired))
        XCTAssertFalse(action.options.contains(.foreground))
        XCTAssertFalse(action.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
        XCTAssertFalse(action.textInputButtonTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
        XCTAssertFalse(action.textInputPlaceholder.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
    }

    // MARK: - 2. Reply Text & Target Validation

    func testReplyTextValidationRejectsBlankAndOversizedUTF8() {
        XCTAssertNil(NotificationQuickReply.validatedReplyText(""))
        XCTAssertNil(NotificationQuickReply.validatedReplyText("   \n\t  "))
        XCTAssertEqual(NotificationQuickReply.validatedReplyText("  Habari!  "), "Habari!")

        let exactLimit = String(repeating: "a", count: NotificationQuickReply.maxReplyUTF8Bytes)
        XCTAssertEqual(NotificationQuickReply.validatedReplyText(exactLimit)?.utf8.count, 32_768)

        let overLimit = String(repeating: "a", count: NotificationQuickReply.maxReplyUTF8Bytes + 1)
        XCTAssertNil(NotificationQuickReply.validatedReplyText(overLimit))

        // Multi-byte UTF-8 check: 8,193 4-byte emoji = 32,772 UTF-8 bytes (> 32,768).
        let overMultiByte = String(repeating: "😀", count: 8_193)
        XCTAssertNil(NotificationQuickReply.validatedReplyText(overMultiByte))
    }

    func testParseTargetAcceptsOnlySingleUnambiguousDirectOrGroupTarget() {
        let account = UUID(), peer = UUID(), group = UUID()
        XCTAssertEqual(
            NotificationQuickReply.parseTarget(from: [
                "local_account": account.uuidString,
                "local_peer": peer.uuidString
            ]),
            .direct(account: account, peer: peer)
        )
        XCTAssertEqual(
            NotificationQuickReply.parseTarget(from: [
                "local_account": account.uuidString,
                "vipi_group_id": group.uuidString.lowercased()
            ]),
            .group(account: account, groupID: group)
        )
        XCTAssertNil(NotificationQuickReply.parseTarget(from: ["local_peer": peer.uuidString]))
        XCTAssertNil(NotificationQuickReply.parseTarget(from: ["local_account": account.uuidString]))
        XCTAssertNil(
            NotificationQuickReply.parseTarget(from: [
                "local_account": account.uuidString,
                "local_peer": peer.uuidString,
                "vipi_group_id": group.uuidString
            ])
        )
    }

    // MARK: - 3. Terminal vs Transient Error Classification

    func testErrorClassificationDistinguishesTerminalAndTransientErrors() {
        let terminalErrors: [Error] = [
            ServiceFailure(status: 403, code: "guest_cap_reached"),
            ServiceFailure(status: 401, code: "guest_expired"),
            ServiceFailure(status: 403, code: "account_deleted"),
            ServiceFailure(status: 403, code: "blocked"),
            ServiceFailure(status: 409, code: "recipient_identity_changed"),
            ServiceFailure(status: 401, code: "device_revoked"),
            KeychainError.interactionNotAllowed,
            NotificationAccess.GrantError.keychainInteractionNotAllowed,
            MessageVault.Failure.database(SQLITE_FULL),
            AuthenticationManager.SessionFailure.guestExpired,
            GroupsFailure.notMember,
            GroupsFailure.identityChanged
        ]
        for error in terminalErrors {
            XCTAssertEqual(
                NotificationQuickReply.classifyError(error), .terminalFailure,
                "Expected terminal failure for \(error)")
        }

        let transientErrors: [Error] = [
            URLError(.notConnectedToInternet),
            URLError(.timedOut),
            ServiceFailure(status: 0, code: "offline"),
            ServiceFailure(status: 429, code: "too_many_requests"),
            ServiceFailure(status: 503, code: "service_unavailable"),
            CancellationError()
        ]
        for error in transientErrors {
            XCTAssertEqual(
                NotificationQuickReply.classifyError(error), .queuedOffline,
                "Expected queuedOffline for \(error)")
        }
    }

    // MARK: - 4. Real NSE Category Gating (DM, Message Request, Call Offer, GV2)

    func testNSEAssignsReplyCategoryOnlyToTrustedDMAndApprovedGV2() async throws {
        defer { Rc8MockURLProtocol.state.set(nil) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // 4A. Trusted DM text -> reply category enabled.
        let trusted = try makeFixture(acceptOnBob: true)
        defer { trusted.cleanup() }
        let dmRouted = try trusted.aliceCore.queue(
            id: UUID(), peer: trusted.bob, text: "Mambo vipi?", createdAt: now, now: now)
        let dmJSON = try makeDirectEnvelopeJSON(
            routed: dmRouted, peer: trusted.alice, displayName: "Alice", acceptedAt: Double(now) / 1000.0)
        Rc8MockURLProtocol.state.set { _ in .init(statusCode: 200, body: dmJSON) }
        let trustedGrant = trusted.grant
        let trustedBobDir = trusted.bobDir
        let trustedProcessor = NotificationServiceProcessor(
            sessionFactory: makeSessionFactory(),
            grantProvider: { trustedGrant },
            rootProvider: { trustedBobDir },
            nowMs: { now })
        let dmDelivered = await deliver(trustedProcessor, request: makeRequest())
        XCTAssertEqual(dmDelivered.body, "Mambo vipi?")
        XCTAssertEqual(dmDelivered.categoryIdentifier, "vipi.message.reply")

        // 4B. Trusted incoming call offer -> reply category cleared.
        let offer = CallSignalPayload.makeOffer(
            callID: UUID(),
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 \(Self.validSha256)",
                "a=rtpmap:111 opus/48000/2"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: now,
            preRingWarm: true)
        let offerRouted = try trusted.aliceCore.queue(
            id: UUID(), peer: trusted.bob, text: offer.fallbackText(), createdAt: now + 10, now: now + 10,
            silent: false, callSignal: offer)
        let offerJSON = try makeDirectEnvelopeJSON(
            routed: offerRouted, peer: trusted.alice, displayName: "Alice", acceptedAt: Double(now + 10) / 1000.0)
        Rc8MockURLProtocol.state.set { _ in .init(statusCode: 200, body: offerJSON) }
        let callDelivered = await deliver(trustedProcessor, request: makeRequest())
        XCTAssertEqual(callDelivered.body, String(localized: "Incoming voice call"))
        XCTAssertEqual(callDelivered.categoryIdentifier, "")

        // 4C. Unaccepted message request -> reply category cleared.
        let untrusted = try makeFixture(acceptOnBob: false)
        defer { untrusted.cleanup() }
        let reqRouted = try untrusted.aliceCore.queue(
            id: UUID(), peer: untrusted.bob, text: "Hello stranger", createdAt: now, now: now)
        let reqJSON = try makeDirectEnvelopeJSON(
            routed: reqRouted, peer: untrusted.alice, displayName: "Stranger", acceptedAt: Double(now) / 1000.0)
        Rc8MockURLProtocol.state.set { _ in .init(statusCode: 200, body: reqJSON) }
        let untrustedGrant = untrusted.grant
        let untrustedBobDir = untrusted.bobDir
        let untrustedProcessor = NotificationServiceProcessor(
            sessionFactory: makeSessionFactory(),
            grantProvider: { untrustedGrant },
            rootProvider: { untrustedBobDir },
            nowMs: { now })
        let reqDelivered = await deliver(untrustedProcessor, request: makeRequest())
        XCTAssertEqual(reqDelivered.body, String(localized: "New message request"))
        XCTAssertEqual(reqDelivered.categoryIdentifier, "")

        // 4D. Approved Groups v2 message -> reply category enabled.
        let groupID = UUID(), msgID = UUID()
        let aliceAddr = try ProtocolAddress(name: trusted.alice.uuidString.lowercased(), deviceId: 1)
        let ctx = NullContext()
        let skdm = try trusted.aliceVault.transaction {
            try SenderKeyDistributionMessage(
                from: aliceAddr, distributionId: groupID, store: trusted.aliceCore.store, context: ctx)
        }
        let clear = try JSONSerialization.data(
            withJSONObject: [
                "kind": "group-v2-message",
                "group_id": groupID.uuidString.lowercased(),
                "message_id": msgID.uuidString.lowercased(),
                "sender_id": trusted.alice.uuidString.lowercased(),
                "sender_device_id": trusted.aliceCore.device.id.uuidString.lowercased(),
                "epoch": 2,
                "membership_revision": 1,
                "created_at_ms": now,
                "text": "Tuko tayari!"
            ],
            options: [.sortedKeys])
        let ciphertext = try trusted.aliceVault.transaction {
            try groupEncrypt(
                clear, from: aliceAddr, distributionId: groupID, store: trusted.aliceCore.store, context: ctx
            ).serialize()
        }
        let snap = GroupSnapshot(
            id: groupID, title: "Squad", epoch: 2, state: "active",
            members: [
                .init(
                    user_id: trusted.alice, display_name: "Alice", username: "alice1", role: .owner,
                    joined_epoch: 1, device_id: trusted.aliceCore.device.id),
                .init(
                    user_id: trusted.bob, display_name: "Bob", username: "bob1", role: .member,
                    joined_epoch: 1, device_id: trusted.bobCore.device.id)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let approved = GroupApprovedRoster(
            group_id: groupID, revision: 1,
            members: [.init(user_id: trusted.alice, role: .owner), .init(user_id: trusted.bob, role: .member)],
            epoch: 2)
        try trusted.bobVault.transaction {
            try processSenderKeyDistributionMessage(skdm, from: aliceAddr, store: trusted.bobCore.store, context: ctx)
            try trusted.bobVault.put("group-roster", groupID.uuidString.lowercased(), JSONEncoder().encode(snap))
            try trusted.bobVault.put("group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(approved))
        }
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let gv2JSON = try JSONSerialization.data(withJSONObject: [
            "kind": "group_v2",
            "group_id": groupID.uuidString.lowercased(),
            "broadcast_id": msgID.uuidString.lowercased(),
            "seq": 1,
            "already_delivered": false,
            "accepted_at": Double(now) / 1000.0,
            "accepted_at_ms": now,
            "messages": [
                [
                    "id": UUID().uuidString.lowercased(),
                    "message_id": msgID.uuidString.lowercased(),
                    "seq": 1,
                    "epoch": 2,
                    "kind": "message",
                    "sender_id": trusted.alice.uuidString.lowercased(),
                    "sender_device_id": trusted.aliceCore.device.id.uuidString.lowercased(),
                    "sender_display_name": "Alice",
                    "cipher_type": NotificationGroupV2Envelope.senderKeyCipherType,
                    "ciphertext": ciphertext.base64EncodedString(),
                    "attachment_ids": [] as [String],
                    "created_at": iso.string(from: Date(timeIntervalSince1970: Double(now) / 1000.0)),
                    "created_at_ms": now,
                    "expires_at": iso.string(from: Date(timeIntervalSince1970: Double(now + 86_400_000) / 1000.0)),
                    "silent": false
                ]
            ]
        ])
        Rc8MockURLProtocol.state.set { _ in .init(statusCode: 200, body: gv2JSON) }
        let gv2Delivered = await deliver(trustedProcessor, request: makeRequest())
        XCTAssertTrue(gv2Delivered.body.contains("Tuko tayari!"))
        XCTAssertEqual(gv2Delivered.categoryIdentifier, "vipi.message.reply")
    }

    // MARK: - 5. Polishes #1, #4, #5 Pure Helpers & Copy

    @MainActor func testGuestMeterBannerAndReplyPromptSuppressionAndOnboardingCopy() throws {
        // Step 10B #42: Passive under-cap guest meter banner stays hidden at all times.
        XCTAssertFalse(shouldShowGuestMeterBanner(isGuest: false, guestCapCardActive: false))
        XCTAssertFalse(shouldShowGuestMeterBanner(isGuest: false, guestCapCardActive: true))
        XCTAssertFalse(shouldShowGuestMeterBanner(isGuest: true, guestCapCardActive: false))
        XCTAssertFalse(shouldShowGuestMeterBanner(isGuest: true, guestCapCardActive: true))

        // Polish #1: Suppress notification reply prompt for guest accounts.
        XCTAssertTrue(
            FriendConversationView.shouldShowComposerNotificationPrompt(
                blocked: false, isMessageRequest: false, isGuestAccount: false,
                hasPrompt: true, canShowAlerts: false, suppressForCompactKeyboard: false)
        )
        XCTAssertFalse(
            FriendConversationView.shouldShowComposerNotificationPrompt(
                blocked: false, isMessageRequest: false, isGuestAccount: true,
                hasPrompt: true, canShowAlerts: false, suppressForCompactKeyboard: false)
        )

        // Polish #4: 1:1 invite copy matches instant guest start; group invite keeps sign-in copy.
        let token = String(repeating: "a", count: 43)
        XCTAssertEqual(
            OnboardingView.pendingInvitationCopy(for: InvitationContinuation(id: UUID(), token: token, kind: .friend)),
            String(localized: "Your invitation is ready. Start chatting privately with end-to-end encryption.")
        )
        XCTAssertEqual(
            OnboardingView.pendingInvitationCopy(for: InvitationContinuation(id: UUID(), token: token, kind: .group)),
            String(
                localized:
                    "Your group invitation is ready. Sign in to review the group before joining; an admin may need to approve your request."
            )
        )

        // Verify all new quick-reply strings exist and are non-empty in all 14 shipped locales.
        let locales = [
            "ar", "de", "en", "es", "fr", "it", "ja", "ko", "pt", "pt-BR", "pt-PT", "sw", "zh-Hans", "zh-Hant"
        ]
        let keys = [
            "Reply", "Send", "Type a reply…", "Sent",
            "Will send when you’re back online", "Couldn’t send reply — tap to open",
            "Your invitation is ready. Start chatting privately with end-to-end encryption.",
            "Your invitation from @%@ is ready. Start chatting privately with end-to-end encryption."
        ]
        for locale in locales {
            let lprojURL = try XCTUnwrap(Bundle.main.url(forResource: locale, withExtension: "lproj"))
            let bundle = try XCTUnwrap(Bundle(url: lprojURL))
            for key in keys {
                let fallback = locale == "en" ? key : "__MISSING__"
                let value = bundle.localizedString(forKey: key, value: fallback, table: "Localizable")
                XCTAssertNotEqual(value, "__MISSING__", "Missing \(key) in \(locale)")
                XCTAssertFalse(value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
    }

    // MARK: - 6. Cold-Killed Offline Quick-Reply Persists Queued Draft Without Calling /v1/me

    private final class OfflineCountingTransport: ChatTransport, @unchecked Sendable {
        private let lock = NSLock()
        private var recordedPaths: [String] = []
        private let forcedError: Error

        init(error: Error = URLError(.notConnectedToInternet)) {
            self.forcedError = error
        }

        var paths: [String] { lock.withLock { recordedPaths } }

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            lock.withLock { recordedPaths.append("\(method) \(path)") }
            throw forcedError
        }
    }

    @MainActor func testColdKilledOfflineQuickReplyOpensCachedVaultAndQueuesMessage() async throws {
        let alice = UUID(), bob = UUID()
        let aliceRoot = FileManager.default.temporaryDirectory.appendingPathComponent("rc8-qr-alice-\(UUID())")
        let aliceVault = try MessageVault(account: alice, directory: aliceRoot)
        let bobVault = try MessageVault(account: bob)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let userID = "user_rc8_offline_\(UUID().uuidString.replacingOccurrences(of: "-", with: ""))"
        let profile = ChatProfile(id: bob, username: "bobrc8", display_name: "Bob")
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        defer {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: aliceRoot)
            KeychainStore.delete(account: "profile-" + userID)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
            KeychainStore.delete(account: "messages-initializing-" + bob.uuidString.lowercased())
            KeychainStore.delete(account: "notification-store-location-" + bob.uuidString.lowercased())
            for root in [NotificationAccess.root, NotificationAccess.legacyRoot].compactMap(\.self) {
                try? FileManager.default.removeItem(at: root.appendingPathComponent(bob.uuidString.lowercased()))
            }
        }

        let alicePub = try aliceCore.keys.publication(now: now, count: 1)
        let req = UUID()
        _ = try bobCore.keys.establish(
            peer: alice, requestID: req,
            response: ClaimedKeys(
                request_id: req, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: alicePub.registration_id, identity_key: alicePub.identity_key,
                signed: alicePub.signed, one_time: try XCTUnwrap(alicePub.one_time.first)))
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
        }
        try bobVault.close()
        try KeychainStore.save(JSONEncoder().encode(profile), account: "profile-" + userID)

        // Exact production cold-start path: `startInBackground: true` opens vault from disk without calling /v1/me.
        let offlineAPI = OfflineCountingTransport()
        let session = try ChatSession(api: offlineAPI, userID: userID, startInBackground: true)
        session.quickReplyActive = true
        XCTAssertTrue(session.isInBackground)
        XCTAssertTrue(session.backgroundGate.isInBackground)
        XCTAssertTrue(try NotificationQuickReply.openCachedVaultAndGroups(on: session, expectedAccount: bob))
        XCTAssertTrue(session.ready)
        XCTAssertNotNil(session.groups)
        XCTAssertFalse(offlineAPI.paths.contains("GET /v1/me"))

        let tracked = OSAllocatedUnfairLock<UUID?>(initialState: nil)
        let result = await NotificationQuickReply.executeSendFlow(
            session: session,
            text: "Offline reply",
            target: .direct(account: bob, peer: alice),
            localMessageID: nil,
            runStart: true,
            trackedMessageID: tracked
        )
        XCTAssertEqual(result.outcome, .queuedOffline)
        XCTAssertFalse(offlineAPI.paths.contains("GET /v1/me"))
        let savedID = try XCTUnwrap(tracked.withLock { $0 })
        let savedVault = try XCTUnwrap(session.vault)
        let draftData = try XCTUnwrap(
            try savedVault.readTransaction {
                try savedVault.get("draft", savedID.uuidString.lowercased())
            })
        let draft = try JSONDecoder().decode(DraftChat.self, from: draftData)
        XCTAssertEqual(draft.text, "Offline reply")
        XCTAssertEqual(draft.state, "queued")
        session.quickReplyActive = false
        session.backgroundSuspendTask?.cancel()
        session.backgroundSuspendTask = nil
        try session.close()

        // Terminal auth failure (device_revoked) after sync must surface terminalFailure, not queuedOffline.
        let revokedAPI = OfflineCountingTransport(error: ServiceFailure(status: 401, code: "device_revoked"))
        let revokedSession = try ChatSession(api: revokedAPI, userID: userID, startInBackground: true)
        revokedSession.quickReplyActive = true
        defer {
            revokedSession.quickReplyActive = false
            revokedSession.backgroundSuspendTask?.cancel()
            revokedSession.backgroundSuspendTask = nil
            try? revokedSession.close()
        }
        XCTAssertTrue(try NotificationQuickReply.openCachedVaultAndGroups(on: revokedSession, expectedAccount: bob))
        let revokedResult = await NotificationQuickReply.executeSendFlow(
            session: revokedSession,
            text: "Should fail terminal",
            target: .direct(account: bob, peer: alice),
            localMessageID: nil,
            runStart: true,
            trackedMessageID: OSAllocatedUnfairLock<UUID?>(initialState: nil)
        )
        XCTAssertEqual(revokedResult.outcome, .terminalFailure)
    }

    // MARK: - 7. quickReplyActive Suppresses Background Suspension Race

    @MainActor func testQuickReplyActivePreventsBackgroundSuspensionRace() async throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let api = OfflineCountingTransport()
        let session = ChatSession(
            qualificationAPI: api, userID: "user_rc8_suspend_\(UUID().uuidString)", ready: true,
            profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"), vault: env.bobVault)
        session.isInBackground = true
        session.backgroundGate.isInBackground = true
        let leaseCount = OSAllocatedUnfairLock(initialState: 0)
        session.backgroundLeaseFactory = { name in
            leaseCount.withLock { $0 += 1 }
            return BackgroundTaskLease(
                name: name,
                beginTask: { _, _ in UIBackgroundTaskIdentifier(rawValue: 77) },
                endTask: { _ in }
            )
        }
        defer {
            session.backgroundSuspendTask?.cancel()
            session.backgroundSuspendTask = nil
        }

        session.quickReplyActive = true
        session.scheduleBackgroundSuspensionIfIdle()
        XCTAssertNil(session.backgroundSuspendTask)
        XCTAssertEqual(leaseCount.withLock { $0 }, 0)

        session.quickReplyActive = false
        session.scheduleBackgroundSuspensionIfIdle()
        let task = try XCTUnwrap(session.backgroundSuspendTask)
        XCTAssertEqual(leaseCount.withLock { $0 }, 1)
        await task.value
    }

    // MARK: - 8. GV2 Multi-Unread markRead Clears Earlier Unread Messages

    @MainActor func testGroupQuickReplyReadIDsAdvancePastEarlierUnreadMessages() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let groupID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let store = GroupsStore(vault: env.bobVault)
        let snap = GroupSnapshot(
            id: groupID, title: "Squad", epoch: 2, state: "active",
            members: [
                .init(
                    user_id: env.alice, display_name: "Alice", username: "alice1", role: .owner,
                    joined_epoch: 1, device_id: env.aliceCore.device.id),
                .init(
                    user_id: env.bob, display_name: "Bob", username: "bob1", role: .member,
                    joined_epoch: 1, device_id: env.bobCore.device.id)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let approved = GroupApprovedRoster(
            group_id: groupID, revision: 1,
            members: [.init(user_id: env.alice, role: .owner), .init(user_id: env.bob, role: .member)],
            epoch: 2)
        _ = try store.save(snap)
        try store.saveActiveIDs([groupID])
        try env.bobVault.transaction {
            try env.bobVault.put("group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(approved))
        }
        let msg1 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 1,
            sender: env.alice, text: "First unread", createdAt: nowMs - 2_000, delivery: .received)
        let msg2 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 1,
            sender: env.alice, text: "Second unread", createdAt: nowMs - 1_000, delivery: .received)
        try store.saveMessage(msg1)
        try store.saveMessage(msg2)

        let session = ChatSession(
            qualificationAPI: OfflineCountingTransport(), userID: "user_rc8_gv2_\(UUID().uuidString)",
            ready: true, profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        session.isInBackground = true
        session.backgroundGate.isInBackground = true
        session.core = env.bobCore
        try session.openGroups(env.bobVault, core: env.bobCore)
        let groups = try XCTUnwrap(session.groups)

        XCTAssertEqual(try store.unread(groupID, account: env.bob), 2)
        // Passing only msg2 leaves earlier msg1 unread.
        groups.markRead(groupID, visible: [msg2.id])
        XCTAssertEqual(try store.unread(groupID, account: env.bob), 1)

        // Using collectGroupQuickReplyReadIDs clears both msg1 and msg2 and zeroes badge count.
        let readIDs = ChatSession.collectGroupQuickReplyReadIDs(
            groups: groups, groupID: groupID, account: env.bob, localMessageID: msg2.id)
        XCTAssertTrue(readIDs.contains(msg1.id))
        XCTAssertTrue(readIDs.contains(msg2.id))
        groups.markRead(groupID, visible: readIDs)
        XCTAssertEqual(try store.unread(groupID, account: env.bob), 0)
        let totalBadge = try env.bobVault.readTransaction {
            try NotificationGroupV2Envelope.totalUnreadCountInTransaction(env.bobVault, account: env.bob)
        }
        XCTAssertEqual(totalBadge, 0)
    }

    // MARK: - 9. Top-Level QuickReplyGroupOutcome Is Nonisolated & Sendable

    func testTopLevelQuickReplyGroupOutcomeIsNonisolatedAndSendable() {
        let outcomes: [QuickReplyGroupOutcome] = [.sent, .queuedOffline, .terminalFailure]
        let box = OSAllocatedUnfairLock<QuickReplyGroupOutcome>(initialState: outcomes[0])
        box.withLock { $0 = outcomes[1] }
        XCTAssertEqual(box.withLock { $0 }, .queuedOffline)
        XCTAssertNotEqual(outcomes[1], outcomes[2])
    }
}
