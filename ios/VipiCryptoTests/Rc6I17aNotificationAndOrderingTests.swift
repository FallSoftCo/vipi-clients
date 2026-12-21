import Foundation
import LibSignalClient
import UIKit
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

// MARK: - Thread-Safe URLProtocol Stub

private final class Rc6I17aURLProtocol: URLProtocol {
    struct StubResponse: Sendable {
        let statusCode: Int
        let body: Data
        let delayMs: UInt64

        init(statusCode: Int = 200, body: Data = Data(), delayMs: UInt64 = 0) {
            self.statusCode = statusCode
            self.body = body
            self.delayMs = delayMs
        }
    }

    final class State: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (@Sendable (URLRequest) -> StubResponse)?

        func setHandler(_ handler: (@Sendable (URLRequest) -> StubResponse)?) {
            lock.withLock { self.handler = handler }
        }

        func respond(to request: URLRequest) -> StubResponse {
            let current = lock.withLock { handler }
            return current?(request) ?? StubResponse(statusCode: 500)
        }
    }

    static let state = State()
    private var cancelled = false

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        final class ProtocolBox: @unchecked Sendable {
            weak var protocolInstance: Rc6I17aURLProtocol?
            init(_ instance: Rc6I17aURLProtocol) { self.protocolInstance = instance }
        }
        let spec = Self.state.respond(to: request)
        let url = request.url ?? NotificationServiceProcessor.defaultEndpoint
        let delayMs = spec.delayMs
        let statusCode = spec.statusCode
        let body = spec.body
        let box = ProtocolBox(self)
        DispatchQueue.global(qos: .userInitiated).async {
            guard let proto = box.protocolInstance else { return }
            if delayMs > 0 {
                Thread.sleep(forTimeInterval: Double(delayMs) / 1_000.0)
            }
            if proto.cancelled { return }
            let response = HTTPURLResponse(
                url: url, statusCode: statusCode, httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": "application/json"])!
            proto.client?.urlProtocol(proto, didReceive: response, cacheStoragePolicy: .notAllowed)
            if !body.isEmpty {
                proto.client?.urlProtocol(proto, didLoad: body)
            }
            if !proto.cancelled {
                proto.client?.urlProtocolDidFinishLoading(proto)
            }
        }
    }

    override func stopLoading() {
        cancelled = true
    }
}

private final class Rc6I17aSpyReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
    private let lock = NSLock()
    var status: UNAuthorizationStatus
    var badge: UNNotificationSetting
    var requestHandler: @Sendable () async throws -> Bool
    private(set) var requestCount = 0
    private(set) var addedCount = 0

    init(
        status: UNAuthorizationStatus,
        badge: UNNotificationSetting,
        requestHandler: @escaping @Sendable () async throws -> Bool = { true }
    ) {
        self.status = status
        self.badge = badge
        self.requestHandler = requestHandler
    }

    func authorizationStatus() async -> UNAuthorizationStatus {
        lock.withLock { status }
    }

    func badgeSetting() async -> UNNotificationSetting {
        lock.withLock { badge }
    }

    func requestAlertAndSoundAuthorization() async throws -> Bool {
        lock.withLock { requestCount += 1 }
        return try await requestHandler()
    }

    func add(_ request: UNNotificationRequest) async throws {
        lock.withLock { addedCount += 1 }
    }

    func removePendingRequests(withIdentifiers identifiers: [String]) {}
    func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
    func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
}

private final class Rc6I17aFinishRecorder: @unchecked Sendable {
    struct Entry: Equatable, Sendable {
        let outcome: NotificationServiceProcessor.FinishOutcome
        let reason: String
        let decrypted: Bool
        let repeated: Bool
    }

    private let lock = NSLock()
    private var entries: [Entry] = []

    func record(
        outcome: NotificationServiceProcessor.FinishOutcome,
        reason: String,
        decrypted: Bool,
        repeated: Bool
    ) {
        lock.withLock {
            entries.append(Entry(outcome: outcome, reason: reason, decrypted: decrypted, repeated: repeated))
        }
    }

    var all: [Entry] { lock.withLock { entries } }
    var last: Entry? { lock.withLock { entries.last } }
}

private actor Rc6I17aGate {
    private var opened = false
    private var arrived = false
    private var waiters: [CheckedContinuation<Void, Never>] = []
    private var arrivalWaiters: [CheckedContinuation<Void, Never>] = []

    func arriveAndWait() async {
        arrived = true
        let watchers = arrivalWaiters
        arrivalWaiters.removeAll()
        for watcher in watchers { watcher.resume() }
        guard !opened else { return }
        await withCheckedContinuation { waiters.append($0) }
    }

    func waitUntilArrived() async {
        while !arrived {
            await withCheckedContinuation { arrivalWaiters.append($0) }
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

private final class Rc6I17aStubTransport: ChatTransport, @unchecked Sendable {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        throw URLError(.notConnectedToInternet)
    }
}

// MARK: - Tests

@MainActor final class Rc6I17aNotificationAndOrderingTests: XCTestCase {
    private func makeDefaults(_ name: String) -> (UserDefaults, String) {
        let suite = "co.fallsoft.vipi.tests.rc6i17a." + name + "." + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        return (defaults, suite)
    }

    private func makePairFixture() throws -> (
        alice: UUID, bob: UUID, root: URL,
        aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore,
        grant: NotificationGrant, cleanup: () -> Void
    ) {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc6i17a-\(UUID())")
        let aliceVault = try MessageVault(account: alice, directory: root.appendingPathComponent("alice"))
        let bobVault = try MessageVault(account: bob, directory: root.appendingPathComponent("bob"))
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobPub = try bobCore.keys.publication(now: now, count: 1)
        let r1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: r1,
            response: ClaimedKeys(
                request_id: r1, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))

        let alicePub = try aliceCore.keys.publication(now: now, count: 1)
        let r2 = UUID()
        _ = try bobCore.keys.establish(
            peer: alice, requestID: r2,
            response: ClaimedKeys(
                request_id: r2, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: alicePub.registration_id, identity_key: alicePub.identity_key,
                signed: alicePub.signed, one_time: try XCTUnwrap(alicePub.one_time.first)))

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -5))
        try aliceVault.transaction { try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob) }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)
        let cleanup: () -> Void = {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
        return (alice, bob, root, aliceVault, bobVault, aliceCore, bobCore, grant, cleanup)
    }

    private func makeSessionFactory() -> @Sendable () -> URLSession {
        {
            let config = URLSessionConfiguration.ephemeral
            config.httpShouldSetCookies = false
            config.urlCache = nil
            config.protocolClasses = [Rc6I17aURLProtocol.self]
            return URLSession(
                configuration: config,
                delegate: NotificationServiceRefuseRedirects(),
                delegateQueue: nil)
        }
    }

    private struct DeliveredContent: Sendable {
        let title: String
        let body: String
    }

    private func deliver(
        _ processor: NotificationServiceProcessor,
        request: UNNotificationRequest,
        expireAfterMs: Int? = nil
    ) async -> DeliveredContent {
        await withCheckedContinuation { continuation in
            final class Once: @unchecked Sendable {
                private let lock = NSLock()
                private var done = false
                private let continuation: CheckedContinuation<DeliveredContent, Never>
                init(_ continuation: CheckedContinuation<DeliveredContent, Never>) {
                    self.continuation = continuation
                }
                func resume(_ content: DeliveredContent) {
                    let first = lock.withLock {
                        let flag = !done
                        done = true
                        return flag
                    }
                    if first { continuation.resume(returning: content) }
                }
            }
            let once = Once(continuation)
            processor.didReceive(request) { content in
                once.resume(DeliveredContent(title: content.title, body: content.body))
            }
            if let expireAfterMs {
                DispatchQueue.global().asyncAfter(deadline: .now() + .milliseconds(expireAfterMs)) {
                    processor.serviceExtensionTimeWillExpire()
                }
            }
        }
    }

    private func iso8601(_ ms: Int64) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter.string(from: Date(timeIntervalSince1970: Double(ms) / 1000.0))
    }

    // MARK: - 1. Badge Upgrade (`KB-IOS-I13.2`)

    func testBadgeUpgradeRunsOncePerVersionSkipsEnabledAndDisabledAndRespectsVersionBump() async {
        let (defaults, suite) = makeDefaults("badge-once")
        defer { defaults.removePersistentDomain(forName: suite) }

        var version = "1.1.2+34"
        var currentBadge: UNNotificationSetting = .notSupported
        var requestCalls = 0
        let push = PushNotifications(
            notificationSettingsProvider: {
                NotificationSettingsSnapshot(authorizationStatus: .authorized, badgeSetting: currentBadge)
            },
            requestAuthorizationHandler: {
                requestCalls += 1
                currentBadge = .enabled
                return true
            },
            registerRemoteNotificationsHandler: {},
            pushEnvironmentProvider: { "production" },
            badgeUpgradeDefaults: defaults,
            appVersionProvider: { version })

        await push.refresh()
        XCTAssertEqual(requestCalls, 1)
        XCTAssertEqual(push.badgeSetting, .enabled)
        XCTAssertEqual(defaults.string(forKey: PushNotifications.badgeUpgradeDefaultsKey), "1.1.2+34")

        // Even if badgeSetting reverts to .notSupported within the same session or same version, no re-request.
        currentBadge = .notSupported
        await push.refresh()
        XCTAssertEqual(requestCalls, 1)

        let recreatedSameVersion = PushNotifications(
            notificationSettingsProvider: {
                NotificationSettingsSnapshot(authorizationStatus: .authorized, badgeSetting: .notSupported)
            },
            requestAuthorizationHandler: {
                requestCalls += 1
                return true
            },
            registerRemoteNotificationsHandler: {},
            pushEnvironmentProvider: { "production" },
            badgeUpgradeDefaults: defaults,
            appVersionProvider: { version })
        await recreatedSameVersion.refresh()
        XCTAssertEqual(requestCalls, 1)

        // Bumping CFBundleVersion allows exactly one retry if badgeSetting is still .notSupported.
        version = "1.1.2+35"
        let upgraded = PushNotifications(
            notificationSettingsProvider: {
                NotificationSettingsSnapshot(authorizationStatus: .authorized, badgeSetting: .notSupported)
            },
            requestAuthorizationHandler: {
                requestCalls += 1
                return false
            },
            registerRemoteNotificationsHandler: {},
            pushEnvironmentProvider: { "production" },
            badgeUpgradeDefaults: defaults,
            appVersionProvider: { version })
        await upgraded.refresh()
        XCTAssertEqual(requestCalls, 2)
        await upgraded.refresh()
        XCTAssertEqual(requestCalls, 2)

        // Users with badgeSetting == .enabled OR explicitly .disabled must NEVER be re-prompted.
        for setting: UNNotificationSetting in [.enabled, .disabled] {
            let (d, s) = makeDefaults("badge-skip-\(setting.rawValue)")
            defer { d.removePersistentDomain(forName: s) }
            var calls = 0
            let instance = PushNotifications(
                notificationSettingsProvider: {
                    NotificationSettingsSnapshot(authorizationStatus: .authorized, badgeSetting: setting)
                },
                requestAuthorizationHandler: {
                    calls += 1
                    return true
                },
                registerRemoteNotificationsHandler: {},
                pushEnvironmentProvider: { "production" },
                badgeUpgradeDefaults: d,
                appVersionProvider: { "1.1.2+34" })
            await instance.refresh()
            XCTAssertEqual(calls, 0, "Must never re-request authorization when badgeSetting is \(setting.rawValue)")
            XCTAssertEqual(instance.badgeSetting, setting)
        }
    }

    func testBadgeUpgradeCancelledByOptOutEpochDoesNotOverwriteOrRegister() async throws {
        let (defaults, suite) = makeDefaults("badge-optout")
        defer { defaults.removePersistentDomain(forName: suite) }
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc6i17a-optout-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let chat = ChatSession(
            qualificationAPI: Rc6I17aStubTransport(),
            userID: "user_rc6i17a",
            ready: true,
            profile: ChatProfile(id: account, username: "optout_badge", display_name: "Opt"),
            vault: vault)
        chat.core = core
        defer {
            try? chat.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            UserDefaults.standard.removeObject(forKey: "notifications-enabled-" + account.uuidString.lowercased())
        }

        let gate = Rc6I17aGate()
        var registerCalls = 0
        var settingsReads = 0
        let push = PushNotifications(
            notificationSettingsProvider: {
                settingsReads += 1
                return NotificationSettingsSnapshot(
                    authorizationStatus: .authorized,
                    badgeSetting: settingsReads == 1 ? .notSupported : .enabled)
            },
            requestAuthorizationHandler: {
                await gate.arriveAndWait()
                return true
            },
            registerRemoteNotificationsHandler: { registerCalls += 1 },
            removeDeliveredNotificationsHandler: {},
            resetBadgeCountHandler: {},
            pushEnvironmentProvider: { "production" },
            badgeUpgradeDefaults: defaults,
            appVersionProvider: { "1.1.2+34" })

        let attachTask = Task { await push.attach(chat) }
        await gate.waitUntilArrived()
        await push.disable()
        XCTAssertFalse(push.enabled, "disable() must not be blocked by in-flight badge upgrade")
        await gate.open()
        await attachTask.value

        XCTAssertFalse(push.enabled)
        XCTAssertEqual(push.badgeSetting, .notSupported, "Cancelled badge upgrade must not apply post-opt-out settings")
        XCTAssertEqual(settingsReads, 1, "Cancelled badge upgrade must not re-poll notificationSettings")
        XCTAssertEqual(registerCalls, 0, "Cancelled badge upgrade must not register remote notifications")
    }

    func testReminderSchedulerAndPromptCoordinatorBadgeSiblings() async throws {
        let (_, suite) = makeDefaults("reminder-badge")
        defer { UserDefaults(suiteName: suite)?.removePersistentDomain(forName: suite) }

        let account = UUID(), peer = UUID(), msgID = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc6i17a-rem-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        struct UpgradeError: Error {}
        let notSupportedCenter = Rc6I17aSpyReminderCenter(
            status: .authorized, badge: .notSupported,
            requestHandler: { throw UpgradeError() })
        let first = try await MessageReminderScheduler.schedule(
            vault: vault, ref: .direct(peer), messageID: msgID, messageTimestampMs: 1_700_000_000_000,
            preset: .inOneHour, center: notSupportedCenter,
            badgeUpgradeSuiteName: suite, appVersion: "1.1.2+34")
        if case .scheduled = first {} else { XCTFail("Expected reminder to still schedule if badge upgrade throws") }
        XCTAssertEqual(notSupportedCenter.requestCount, 1)
        XCTAssertEqual(notSupportedCenter.addedCount, 1)

        // Repeated schedule on same version does not re-request.
        _ = try await MessageReminderScheduler.schedule(
            vault: vault, ref: .direct(peer), messageID: UUID(), messageTimestampMs: 1_700_000_001_000,
            preset: .inOneHour, center: notSupportedCenter,
            badgeUpgradeSuiteName: suite, appVersion: "1.1.2+34")
        XCTAssertEqual(notSupportedCenter.requestCount, 1)

        // Disabled or enabled badgeSetting must never call requestAuthorization.
        for badge: UNNotificationSetting in [.disabled, .enabled] {
            let (_, s) = makeDefaults("rem-skip-\(badge.rawValue)")
            defer { UserDefaults(suiteName: s)?.removePersistentDomain(forName: s) }
            let spy = Rc6I17aSpyReminderCenter(status: .authorized, badge: badge)
            _ = try await MessageReminderScheduler.schedule(
                vault: vault, ref: .direct(peer), messageID: UUID(), messageTimestampMs: 1_700_000_002_000,
                preset: .inOneHour, center: spy, badgeUpgradeSuiteName: s, appVersion: "1.1.2+34")
            XCTAssertEqual(spy.requestCount, 0)
        }

        // NotificationPromptCoordinator consistency.
        for status: UNAuthorizationStatus in [.authorized, .provisional, .ephemeral] {
            XCTAssertEqual(
                NotificationPromptCoordinator.resolveEnableAction(
                    authorization: status, badgeSetting: .notSupported),
                .requestAuthorization)
            XCTAssertEqual(
                NotificationPromptCoordinator.resolveEnableAction(authorization: status, badgeSetting: .disabled),
                .alreadyEnabled)
            XCTAssertEqual(
                NotificationPromptCoordinator.resolveEnableAction(authorization: status, badgeSetting: .enabled),
                .alreadyEnabled)
            XCTAssertFalse(
                NotificationPromptCoordinator.needsPrompt(checked: true, enabled: true, authorization: status))
        }
    }

    // MARK: - 2. NSE Non-PII `nse_finish` Reason Classification

    func testNSEFinishEmitsNonPIIReasonsAcrossFallbackAndSuccessPaths() async throws {
        let fx = try makePairFixture()
        defer {
            Rc6I17aURLProtocol.state.setHandler(nil)
            fx.cleanup()
        }
        let secretBody = "SuperSecretPlaintextMessage42"
        let senderName = "AliceSecretName"
        let ticket = String(repeating: "k", count: 96)
        let recorder = Rc6I17aFinishRecorder()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let grant = fx.grant
        let bobRoot = fx.root.appendingPathComponent("bob")

        let processor = NotificationServiceProcessor(
            sessionFactory: makeSessionFactory(),
            grantProvider: { grant },
            rootProvider: { bobRoot },
            nowMs: { nowMs },
            onFinish: { outcome, reason, decrypted, repeated in
                recorder.record(outcome: outcome, reason: reason, decrypted: decrypted, repeated: repeated)
            })

        // A. Non-inbox
        let nonInboxContent = UNMutableNotificationContent()
        nonInboxContent.body = "You have a new message."
        nonInboxContent.userInfo = ["kind": "other"]
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "a", content: nonInboxContent, trigger: nil))
        XCTAssertEqual(recorder.last, .init(outcome: .fallback, reason: "non_inbox", decrypted: false, repeated: false))

        // B. Missing ticket
        let missingTicketContent = UNMutableNotificationContent()
        missingTicketContent.body = "You have a new message."
        missingTicketContent.userInfo = ["kind": "inbox_changed"]
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "b", content: missingTicketContent, trigger: nil))
        XCTAssertEqual(
            recorder.last,
            .init(outcome: .fallback, reason: "missing_or_invalid_ticket", decrypted: false, repeated: false))

        // C. Call urgency missing ticket
        let callContent = UNMutableNotificationContent()
        callContent.body = "You have a new message."
        callContent.userInfo = ["kind": "inbox_changed", "urgency": "call"]
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "c", content: callContent, trigger: nil))
        XCTAssertEqual(
            recorder.last,
            .init(
                outcome: .callUrgencyFallback, reason: "call_urgency_missing_ticket", decrypted: false,
                repeated: false))

        // D. Missing grant
        let noGrantRecorder = Rc6I17aFinishRecorder()
        let noGrantProcessor = NotificationServiceProcessor(
            sessionFactory: makeSessionFactory(),
            grantProvider: { nil },
            rootProvider: { bobRoot },
            onFinish: { noGrantRecorder.record(outcome: $0, reason: $1, decrypted: $2, repeated: $3) })
        let ticketed = UNMutableNotificationContent()
        ticketed.body = "You have a new message."
        ticketed.userInfo = ["kind": "inbox_changed", "preview": ticket]
        _ = await deliver(
            noGrantProcessor, request: UNNotificationRequest(identifier: "d", content: ticketed, trigger: nil))
        XCTAssertEqual(
            noGrantRecorder.last,
            .init(outcome: .fallback, reason: "missing_grant_or_root", decrypted: false, repeated: false))

        // E. Budget exhausted
        let tightRecorder = Rc6I17aFinishRecorder()
        let tightProcessor = NotificationServiceProcessor(
            sessionFactory: makeSessionFactory(),
            grantProvider: { grant },
            rootProvider: { bobRoot },
            invocationBudgetSeconds: 1.0,
            uptimeProvider: { 100.0 },
            onFinish: { tightRecorder.record(outcome: $0, reason: $1, decrypted: $2, repeated: $3) })
        _ = await deliver(
            tightProcessor, request: UNNotificationRequest(identifier: "e", content: ticketed, trigger: nil))
        XCTAssertEqual(
            tightRecorder.last,
            .init(outcome: .fallback, reason: "budget_exhausted", decrypted: false, repeated: false))

        // F. HTTP 404 with empty local vault
        Rc6I17aURLProtocol.state.setHandler { _ in .init(statusCode: 404, body: Data("{}".utf8)) }
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "f", content: ticketed, trigger: nil))
        XCTAssertEqual(
            recorder.last,
            .init(outcome: .fallback, reason: "http_404:fallback_no_unread_head", decrypted: false, repeated: false))

        // G. HTTP 500
        Rc6I17aURLProtocol.state.setHandler { _ in .init(statusCode: 500, body: Data()) }
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "g", content: ticketed, trigger: nil))
        XCTAssertEqual(
            recorder.last, .init(outcome: .fallback, reason: "fetch:http(500)", decrypted: false, repeated: false))

        // G2. Direct envelope already_delivered with nothing in local vault
        let alreadyPayload = try JSONSerialization.data(withJSONObject: [
            "id": UUID().uuidString.lowercased(),
            "peer": fx.alice.uuidString.lowercased(),
            "accepted_at": Double(nowMs) / 1000.0,
            "already_delivered": true,
            "messages": [] as [String]
        ])
        Rc6I17aURLProtocol.state.setHandler { _ in .init(statusCode: 200, body: alreadyPayload) }
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "g2", content: ticketed, trigger: nil))
        XCTAssertEqual(
            recorder.last,
            .init(
                outcome: .fallback, reason: "already_delivered:fallback_hint_missing_or_ineligible",
                decrypted: false, repeated: false))

        // H. Group v2 missing roster
        let groupID = UUID(), groupMsgID = UUID()
        let aliceDeviceStr = fx.aliceCore.device.id.uuidString.lowercased()
        let missingRosterPayload: [String: Any] = [
            "kind": "group_v2",
            "group_id": groupID.uuidString.lowercased(),
            "broadcast_id": groupMsgID.uuidString.lowercased(),
            "seq": 1,
            "already_delivered": false,
            "accepted_at": Double(nowMs) / 1000.0,
            "accepted_at_ms": nowMs,
            "messages": []
        ]
        let missingRosterData = try JSONSerialization.data(withJSONObject: missingRosterPayload)
        Rc6I17aURLProtocol.state.setHandler { _ in
            .init(statusCode: 200, body: missingRosterData)
        }
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "h", content: ticketed, trigger: nil))
        XCTAssertEqual(
            recorder.last,
            .init(outcome: .fallback, reason: "group_roster_missing", decrypted: false, repeated: false))

        // I. Group v2 missing sender key (quarantined)
        let aliceSK = GroupsV2SenderKeys(vault: fx.aliceVault, core: fx.aliceCore)
        _ = try aliceSK.ensureLocalDistributionMessage(groupID: groupID, nowMs: nowMs)
        let clearBroadcast = try GroupV2BroadcastPayload(
            messageID: groupMsgID.uuidString.lowercased(), groupID: groupID.uuidString.lowercased(),
            senderID: fx.alice.uuidString.lowercased(), senderDeviceID: aliceDeviceStr,
            epoch: 2, membershipRevision: 1, createdAtMs: nowMs, text: secretBody
        ).encode()
        let encryptedGroup = try aliceSK.encryptBroadcast(clearBroadcast, groupID: groupID, nowMs: nowMs)
        let rosterJSON = try JSONSerialization.data(withJSONObject: [
            "id": groupID.uuidString.lowercased(), "title": "SecretGroup", "epoch": 2,
            "state": "active", "protocol_version": 2, "push_level": "all",
            "members": [["user_id": fx.alice.uuidString.lowercased()], ["user_id": fx.bob.uuidString.lowercased()]]
        ])
        let approvedJSON = try JSONSerialization.data(withJSONObject: [
            "members": [["user_id": fx.alice.uuidString.lowercased()], ["user_id": fx.bob.uuidString.lowercased()]]
        ])
        try fx.bobVault.transaction {
            try fx.bobVault.put("group-roster", groupID.uuidString.lowercased(), rosterJSON)
            try fx.bobVault.put("group-approved", groupID.uuidString.lowercased(), approvedJSON)
        }
        let quarantinePayload: [String: Any] = [
            "kind": "group_v2",
            "group_id": groupID.uuidString.lowercased(),
            "broadcast_id": groupMsgID.uuidString.lowercased(),
            "seq": 1,
            "already_delivered": false,
            "accepted_at": Double(nowMs) / 1000.0,
            "accepted_at_ms": nowMs,
            "messages": [
                [
                    "id": groupMsgID.uuidString.lowercased(),
                    "message_id": groupMsgID.uuidString.lowercased(),
                    "seq": 1,
                    "epoch": 2,
                    "kind": "message",
                    "sender_id": fx.alice.uuidString.lowercased(),
                    "sender_device_id": aliceDeviceStr,
                    "sender_display_name": senderName,
                    "cipher_type": encryptedGroup.cipherType,
                    "ciphertext": encryptedGroup.ciphertext.base64EncodedString(),
                    "attachment_ids": [],
                    "created_at": iso8601(nowMs),
                    "created_at_ms": nowMs,
                    "expires_at": iso8601(nowMs + 86_400_000),
                    "silent": false
                ]
            ]
        ]
        let quarantineData = try JSONSerialization.data(withJSONObject: quarantinePayload)
        Rc6I17aURLProtocol.state.setHandler { _ in
            .init(statusCode: 200, body: quarantineData)
        }
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "i", content: ticketed, trigger: nil))
        XCTAssertEqual(
            recorder.last,
            .init(
                outcome: .fallback, reason: "group_quarantined_missing_sender_key", decrypted: false,
                repeated: false))

        // J. Direct DM decrypted cleanly
        let dmID = UUID()
        let dm = try fx.aliceCore.queue(id: dmID, peer: fx.bob, text: secretBody, createdAt: nowMs, now: nowMs)
        let dmPayload: [String: Any] = [
            "id": dm.envelope.id.uuidString.lowercased(),
            "peer": fx.alice.uuidString.lowercased(),
            "display_name": senderName,
            "accepted_at": Double(nowMs) / 1000.0,
            "messages": [
                [
                    "id": dm.envelope.id.uuidString.lowercased(),
                    "sender_id": fx.alice.uuidString.lowercased(),
                    "sender_device_id": dm.senderDevice.uuidString.lowercased(),
                    "recipient_device_id": dm.recipientDevice.uuidString.lowercased(),
                    "created_at": iso8601(dm.envelope.createdAt),
                    "cipher_type": dm.envelope.type,
                    "ciphertext": dm.envelope.ciphertext.base64EncodedString()
                ]
            ]
        ]
        let dmData = try JSONSerialization.data(withJSONObject: dmPayload)
        Rc6I17aURLProtocol.state.setHandler { _ in
            .init(statusCode: 200, body: dmData)
        }
        let deliveredDM = await deliver(
            processor, request: UNNotificationRequest(identifier: "j", content: ticketed, trigger: nil))
        XCTAssertEqual(deliveredDM.body, secretBody)
        XCTAssertEqual(
            recorder.last, .init(outcome: .decryptedDM, reason: "ok", decrypted: true, repeated: false))

        // K. Extension expiration timeout
        Rc6I17aURLProtocol.state.setHandler { _ in .init(statusCode: 200, body: Data(), delayMs: 2_000) }
        _ = await deliver(
            processor, request: UNNotificationRequest(identifier: "k", content: ticketed, trigger: nil),
            expireAfterMs: 60)
        XCTAssertEqual(
            recorder.last,
            .init(outcome: .fallback, reason: "extension_time_expired", decrypted: false, repeated: false))

        // Verify zero PII (plaintext, sender display name, ticket, UUIDs) leaked into any finish reason.
        let forbidden = [
            secretBody, senderName, "SecretGroup", ticket,
            fx.alice.uuidString, fx.bob.uuidString, groupID.uuidString, groupMsgID.uuidString, dmID.uuidString
        ]
        for entry in recorder.all + noGrantRecorder.all + tightRecorder.all {
            for value in forbidden {
                XCTAssertFalse(
                    entry.reason.localizedCaseInsensitiveContains(value),
                    "Non-PII nse_finish reason leaked forbidden token: \(entry.reason)")
            }
        }
    }

    // MARK: - 3. Outgoing `serverAcceptedAtMs` Parity (Bug #7b)

    func testOutgoingApplyStatusPersistsServerAcceptedAtMsWithoutOverwriteAndOrdersBurst() throws {
        let fx = try makePairFixture()
        var aliceClosed = false
        defer {
            if !aliceClosed { try? fx.aliceVault.close() }
            try? fx.bobVault.close()
            try? FileManager.default.removeItem(at: fx.root)
            KeychainStore.delete(account: "messages-" + fx.alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + fx.bob.uuidString.lowercased())
        }
        let t0: Int64 = 1_760_000_000_000
        let id1 = UUID(), id2 = UUID(), idInvalid = UUID()
        // m1 authored LATER (t0 + 10_000) but accepted FIRST (t0 + 100);
        // m2 authored EARLIER (t0 + 1_000) but accepted SECOND (t0 + 200).
        _ = try fx.aliceCore.queue(id: id1, peer: fx.bob, text: "N9_07", createdAt: t0 + 10_000, now: t0 + 10_000)
        _ = try fx.aliceCore.queue(id: id2, peer: fx.bob, text: "N9_08", createdAt: t0 + 1_000, now: t0 + 10_000)
        _ = try fx.aliceCore.queue(
            id: idInvalid, peer: fx.bob, text: "invalid-accept", createdAt: t0 + 50, now: t0 + 10_000)

        try fx.aliceCore.journal.applyStatus(id1, state: "accepted", serverAcceptedAtMs: t0 + 100)
        // Re-applying with a newer timestamp must NEVER overwrite an already-persisted non-nil serverAcceptedAtMs.
        try fx.aliceCore.journal.applyStatus(id1, state: "delivered", serverAcceptedAtMs: t0 + 999)
        try fx.aliceCore.journal.applyStatus(id2, state: "accepted", serverAcceptedAtMs: t0 + 200)
        // Non-positive or non-accepted states must NOT persist serverAcceptedAtMs.
        try fx.aliceCore.journal.applyStatus(idInvalid, state: "accepted", serverAcceptedAtMs: 0)
        try fx.aliceCore.journal.applyStatus(idInvalid, state: "failed", serverAcceptedAtMs: t0 + 500)

        try fx.aliceVault.close()
        aliceClosed = true

        let reopened = try MessageVault(account: fx.alice, directory: fx.root.appendingPathComponent("alice"))
        defer { try? reopened.close() }
        let journal = MessageJournal(vault: reopened)
        XCTAssertEqual(try journal.outgoing(id1)?.serverAcceptedAtMs, t0 + 100)
        XCTAssertEqual(try journal.outgoing(id1)?.state, "delivered")
        XCTAssertEqual(try journal.outgoing(id2)?.serverAcceptedAtMs, t0 + 200)
        XCTAssertNil(try journal.outgoing(idInvalid)?.serverAcceptedAtMs)

        let history = try ConversationHistory(vault: reopened)
        let messages = try history.messages(peer: fx.bob)
        XCTAssertEqual(messages.map(\.text), ["N9_08", "N9_07", "invalid-accept"])
        XCTAssertEqual(try history.threads().first?.latest?.text, "N9_08")

        // Verify ChatSession.Status decodes optional accepted_at_ms cleanly for both current and future backends.
        let withoutField = try JSONDecoder().decode(ChatSession.Status.self, from: Data(#"{"state":"accepted"}"#.utf8))
        XCTAssertEqual(withoutField.state, "accepted")
        XCTAssertNil(withoutField.accepted_at_ms)
        let withField = try JSONDecoder().decode(
            ChatSession.Status.self, from: Data(#"{"state":"accepted","accepted_at_ms":1760000000200}"#.utf8))
        XCTAssertEqual(withField.state, "accepted")
        XCTAssertEqual(withField.accepted_at_ms, 1_760_000_000_200)
    }
}
