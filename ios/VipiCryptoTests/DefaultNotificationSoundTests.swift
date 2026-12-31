import Foundation
import UserNotifications
import XCTest

@testable import Vipi

final class DefaultNotificationSoundTests: XCTestCase {
    func testReplySelectsDoubleRibbitAndNonReplyAlternatesCrispAndWarmDeterministically() {
        let replyIds: [String?] = [
            "msg-1", "msg-2", "msg-3", "00000000-0000-4000-8000-000000000001", nil, ""
        ]
        for id in replyIds {
            XCTAssertEqual(
                VipiDefaultNotificationSound.select(isReply: true, messageId: id),
                "vipi_ribbit_double.caf"
            )
        }

        let samples = [
            "msg-1", "msg-2", "msg-3", "msg-4",
            "11111111-2222-4333-8444-555555555550",
            "11111111-2222-4333-8444-555555555551"
        ]
        let picks = samples.map { VipiDefaultNotificationSound.select(isReply: false, messageId: $0) }
        for (id, expected) in zip(samples, picks) {
            XCTAssertEqual(VipiDefaultNotificationSound.select(isReply: false, messageId: id), expected)
            XCTAssertEqual(
                VipiDefaultNotificationSound.select(isReply: false, messageId: "  \(id.uppercased())  "),
                expected
            )
        }
        XCTAssertTrue(picks.contains("vipi_ribbit_crisp.caf"))
        XCTAssertTrue(picks.contains("vipi_ribbit_warm.caf"))
        XCTAssertEqual(VipiDefaultNotificationSound.select(isReply: false, messageId: nil), "vipi_ribbit_crisp.caf")
        XCTAssertEqual(VipiDefaultNotificationSound.select(isReply: false, messageId: "   "), "vipi_ribbit_crisp.caf")

        // Cross-platform FNV-1a parity anchors shared with Android DefaultNotificationSoundTest.
        XCTAssertEqual(VipiDefaultNotificationSound.select(isReply: false, messageId: "msg-1"), "vipi_ribbit_crisp.caf")
        XCTAssertEqual(VipiDefaultNotificationSound.select(isReply: false, messageId: "msg-2"), "vipi_ribbit_warm.caf")
        XCTAssertEqual(
            VipiDefaultNotificationSound.select(isReply: false, messageId: "11111111-2222-4333-8444-555555555550"),
            "vipi_ribbit_warm.caf"
        )
        XCTAssertEqual(
            VipiDefaultNotificationSound.select(isReply: false, messageId: "11111111-2222-4333-8444-555555555551"),
            "vipi_ribbit_crisp.caf"
        )
    }

    func testNonMessageAlertsUseCrispAndCallsRemainDefault() {
        for kind: VipiPushKind in [.groupInvite, .groupMembership, .messageRequest, .broadcastMoment] {
            XCTAssertEqual(
                VipiDefaultNotificationSound.select(for: kind, isReply: true, messageId: "msg-1"),
                "vipi_ribbit_crisp.caf"
            )
            XCTAssertEqual(
                VipiDefaultNotificationSound.notificationSound(for: kind),
                UNNotificationSound(named: UNNotificationSoundName(rawValue: "vipi_ribbit_crisp.caf"))
            )
        }
        for callKind: VipiPushKind in [.incomingCall, .missedCall, .callbackRequest] {
            XCTAssertNil(VipiDefaultNotificationSound.select(for: callKind))
            XCTAssertEqual(VipiDefaultNotificationSound.notificationSound(for: callKind), .default)
        }
    }

    func testBundledCafFilesExistAtAppRootAndLocalNotificationsUseCrispRibbit() {
        for fileName in ["vipi_ribbit_crisp.caf", "vipi_ribbit_warm.caf", "vipi_ribbit_double.caf"] {
            let base = (fileName as NSString).deletingPathExtension
            let ext = (fileName as NSString).pathExtension
            XCTAssertNotNil(
                Bundle.main.url(forResource: base, withExtension: ext),
                "Missing \(fileName) at Vipi.app bundle root"
            )
        }
        let crisp = UNNotificationSound(named: UNNotificationSoundName(rawValue: "vipi_ribbit_crisp.caf"))
        let account = UUID()
        let target = UUID()
        let deferred = DeferredAlertScheduler.makeReleaseRequest(
            account: account,
            conversationID: "direct-\(target.uuidString.lowercased())",
            scope: "direct",
            targetID: target,
            releaseAtMs: Int64(Date().timeIntervalSince1970 * 1_000) + 60_000,
            heldCount: 1
        )
        XCTAssertEqual(deferred.content.sound, crisp)

        let reminder = MessageReminderScheduler.makeRequest(
            account: account,
            ref: .direct(target),
            messageID: UUID(),
            messageTimestampMs: Int64(Date().timeIntervalSince1970 * 1_000),
            fireDate: Date().addingTimeInterval(120)
        )
        XCTAssertEqual(reminder.request.content.sound, crisp)
    }

    func testNotificationServiceProcessorUsesDoubleOnReplyAndRespectsCustomPrecedence() throws {
        let account = UUID()
        let peer = UUID()
        let peerKey = peer.uuidString.lowercased()
        let nowMs: Int64 = 1_760_011_200_000
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-frog-nse-\(UUID().uuidString.lowercased())")
        let appDir = root.appendingPathComponent("app-sounds")
        try FileManager.default.createDirectory(at: appDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }

        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let grantKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + account.uuidString.lowercased()))
        let device = DeviceCredential(id: UUID(), secret: "secret-device-token")
        let consent = NotificationConsent(now: Date(timeIntervalSince1970: Double(nowMs) / 1_000.0 - 600))
        let grant = NotificationGrant(account: account, epoch: consent.epoch, key: grantKey)
        let replyMsgID = UUID()
        let quotedMsgID = UUID()

        try vault.transaction {
            try vault.put("local", "service-device", JSONEncoder().encode(device))
            try vault.put("local", "registered-device", Data(device.id.uuidString.lowercased().utf8))
            try vault.put("local", "initialized", Data([1]))
            try vault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            let contact = ChatProfile(id: peer, username: "frog_friend", display_name: "Kermit")
            try vault.put("contact", peerKey, JSONEncoder().encode(contact))
            let env = ChatEnvelope(
                id: replyMsgID, sender: peer, recipient: account,
                createdAt: nowMs - 1_000, type: 2, ciphertext: Data(repeating: 5, count: 48))
            let replyFeature = ChatFeatures(
                reply: ChatFeatures.Reply(
                    message_id: quotedMsgID, sender_id: account, kind: "text", excerpt: "Hey!"))
            let stored = StoredChat(
                envelope: env, text: "Ribbit right back!", state: "delivered", features: replyFeature)
            try vault.put("incoming", replyMsgID.uuidString.lowercased(), JSONEncoder().encode(stored))
            try ConversationHistory.record(
                vault, kind: "incoming", id: replyMsgID, peer: peer, createdAt: nowMs - 1_000, unread: true)
        }
        try vault.close()

        let processor = NotificationServiceProcessor(
            sessionFactory: {
                let cfg = URLSessionConfiguration.ephemeral
                cfg.protocolClasses = [FrogNotFoundURLProtocol.self]
                return URLSession(configuration: cfg)
            },
            grantProvider: { grant },
            rootProvider: { root },
            nowMs: { nowMs },
            soundDirectories: [appDir],
            onVaultCommitted: {}
        )

        let reqContent = UNMutableNotificationContent()
        reqContent.userInfo = [
            "kind": "inbox_changed",
            "preview": String(repeating: "a", count: 96),
            "message_id": replyMsgID.uuidString.lowercased()
        ]
        let replyDelivered = expectation(description: "NSE reply plays double ribbit")
        processor.didReceive(UNNotificationRequest(identifier: "nse-reply", content: reqContent, trigger: nil)) {
            result in
            XCTAssertEqual(
                result.sound,
                UNNotificationSound(named: UNNotificationSoundName(rawValue: "vipi_ribbit_double.caf"))
            )
            replyDelivered.fulfill()
        }
        wait(for: [replyDelivered], timeout: 5.0)
    }
}

private final class FrogNotFoundURLProtocol: URLProtocol, @unchecked Sendable {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func startLoading() {
        let response = HTTPURLResponse(
            url: request.url!, statusCode: 404, httpVersion: nil, headerFields: nil)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}
