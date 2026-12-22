import Foundation
import UIKit
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

final class Rc11IosQrSwipeInvitesTests: XCTestCase {
    // MARK: - 1. Callback-form UNUserNotificationCenterDelegate & Main-Thread Completion

    @MainActor
    func testAppDelegateRespondsToCallbackSelectorsAndCompletesOnMainThread() async throws {
        let delegate = VipiAppDelegate(
            backgroundInboxSync: { .newData },
            applicationStateProvider: { .inactive }
        )
        let willPresentSelector = NSSelectorFromString(
            "userNotificationCenter:willPresentNotification:withCompletionHandler:"
        )
        let didReceiveSelector = NSSelectorFromString(
            "userNotificationCenter:didReceiveNotificationResponse:withCompletionHandler:"
        )
        XCTAssertTrue(delegate.responds(to: willPresentSelector))
        XCTAssertTrue(delegate.responds(to: didReceiveSelector))

        let voidMainThread = expectation(description: "void completion runs on main thread")
        let voidIsMain = ManagedFlag()
        await Task.detached(priority: .userInitiated) {
            VipiAppDelegate.invokeOnMainActor({
                await Task.yield()
            }) {
                voidIsMain.set(Thread.isMainThread)
                voidMainThread.fulfill()
            }
        }.value
        await fulfillment(of: [voidMainThread], timeout: 5)
        XCTAssertTrue(voidIsMain.get(), "didReceive completionHandler must execute on main thread")

        let optionsMainThread = expectation(description: "value completion runs on main thread")
        let optionsIsMain = ManagedFlag()
        let capturedOptions = ManagedOptions()
        await Task.detached(priority: .userInitiated) {
            VipiAppDelegate.invokeOnMainActor({
                await delegate.presentForegroundNotification(kind: "inbox_changed")
            }) { options in
                optionsIsMain.set(Thread.isMainThread)
                capturedOptions.set(options)
                optionsMainThread.fulfill()
            }
        }.value
        await fulfillment(of: [optionsMainThread], timeout: 5)
        XCTAssertTrue(optionsIsMain.get(), "willPresent completionHandler must execute on main thread")
        XCTAssertEqual(capturedOptions.get(), [.banner, .sound])
    }

    func testNotificationResponsePayloadExtractionRoutesAllKinds() {
        let account = UUID()
        let peer = UUID()
        let group = UUID()
        let message = UUID()

        let replyPayload = VipiAppDelegate.NotificationResponsePayload.extract(
            userInfo: [
                "kind": "inbox_changed",
                "local_account": account.uuidString,
                "local_peer": peer.uuidString,
                "local_message": message.uuidString
            ],
            actionIdentifier: NotificationQuickReply.actionIdentifier,
            originalTitle: "Maya",
            replyText: "On my way!"
        )
        if case .quickReply(let extracted) = replyPayload {
            XCTAssertEqual(extracted.rawText, "On my way!")
            XCTAssertEqual(extracted.originalTitle, "Maya")
            XCTAssertEqual(extracted.target, .direct(account: account, peer: peer))
            XCTAssertEqual(extracted.localMessageID, message)
        } else {
            XCTFail("Expected .quickReply payload")
        }

        let snoozePayload = VipiAppDelegate.NotificationResponsePayload.extract(
            userInfo: [
                "kind": CallMeSnoozeScheduler.notificationKind,
                "local_account": account.uuidString,
                "local_peer": peer.uuidString
            ],
            actionIdentifier: UNNotificationDefaultActionIdentifier,
            originalTitle: "Maya",
            replyText: nil
        )
        XCTAssertEqual(
            snoozePayload,
            .callMeSnooze(account: account, peer: peer, actionIdentifier: UNNotificationDefaultActionIdentifier)
        )

        let groupPayload = VipiAppDelegate.NotificationResponsePayload.extract(
            userInfo: [
                "kind": "inbox_changed",
                "local_account": account.uuidString,
                "vipi_group_id": group.uuidString,
                "local_message": message.uuidString
            ],
            actionIdentifier: UNNotificationDefaultActionIdentifier,
            originalTitle: "Squad",
            replyText: nil
        )
        XCTAssertEqual(
            groupPayload,
            .standard(
                kind: "inbox_changed",
                actionIdentifier: UNNotificationDefaultActionIdentifier,
                account: account,
                peer: nil,
                group: group,
                message: message
            )
        )
    }

    // MARK: - 2. UIKit-Backed Two-Way Inbox Swipe Policy & Delegate Rules

    func testSwipePanPolicyHorizontalVerticalBackEdgeAndRTL() {
        // Horizontal drag allowed in both directions when outside leading pop zone.
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: 280, velocityY: 40, startX: 120, rowWidth: 375, settledOffset: 0, isRightToLeft: false
            )
        )
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: -280, velocityY: 40, startX: 120, rowWidth: 375, settledOffset: 0, isRightToLeft: false
            )
        )
        // Vertical / diagonal scrolling rejected so ScrollView stays responsive.
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: 100, velocityY: 200, startX: 120, rowWidth: 375, settledOffset: 0, isRightToLeft: false
            )
        )
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: 140, velocityY: 100, startX: 120, rowWidth: 375, settledOffset: 0, isRightToLeft: false
            )
        )
        // Leading edge rejected when closed, allowed when row is already open.
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: 300, velocityY: 0, startX: 12, rowWidth: 375, settledOffset: 0, isRightToLeft: false
            )
        )
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: -300, velocityY: 0, startX: 12, rowWidth: 375, settledOffset: 144, isRightToLeft: false
            )
        )
        // Arabic RTL mirrors the back-edge exclusion to the right edge.
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: -300, velocityY: 0, startX: 365, rowWidth: 375, settledOffset: 0, isRightToLeft: true
            )
        )
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: -300, velocityY: 0, startX: 12, rowWidth: 375, settledOffset: 0, isRightToLeft: true
            )
        )
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: 300, velocityY: 0, startX: 365, rowWidth: 375, settledOffset: -148, isRightToLeft: true
            )
        )
    }

    @MainActor
    func testInboxSwipePanDelegateArenaRules() {
        let view = UIView(frame: CGRect(x: 0, y: 0, width: 375, height: 72))
        let pan = InboxSwipePan.Pan()
        view.addGestureRecognizer(pan)
        let edgePan = UIScreenEdgePanGestureRecognizer()
        let scrollPan = UIPanGestureRecognizer()
        let verticalScroll = UIScrollView(frame: CGRect(x: 0, y: 0, width: 375, height: 600))
        verticalScroll.contentSize = CGSize(width: 375, height: 1200)
        let horizontalScroll = UIScrollView(frame: CGRect(x: 0, y: 0, width: 375, height: 60))
        horizontalScroll.contentSize = CGSize(width: 800, height: 60)
        let delegate = InboxSwipePan.Delegate(rtl: false, settledOffset: 0)
        InboxSwipePan.configure(pan, enabled: true, delegate: delegate)

        XCTAssertTrue(pan.cancelsTouchesInView)
        XCTAssertTrue(pan.isEnabled)
        XCTAssertFalse(delegate.gestureRecognizer(pan, shouldRecognizeSimultaneouslyWith: scrollPan))
        XCTAssertFalse(delegate.gestureRecognizer(pan, shouldRequireFailureOf: scrollPan))

        // Inside LTR back edge -> yield to screen-edge back gesture AND vertical ScrollView.
        pan.startWindowX = 10
        pan.windowWidth = 375
        XCTAssertFalse(delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: edgePan))
        XCTAssertFalse(
            delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: verticalScroll.panGestureRecognizer)
        )

        // Outside LTR back edge -> claim priority over edge/content-pop and vertical ScrollView,
        // NOT horizontal ScrollView or generic pan.
        pan.startWindowX = 120
        pan.windowWidth = 375
        XCTAssertTrue(delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: edgePan))
        XCTAssertTrue(
            delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: verticalScroll.panGestureRecognizer)
        )
        XCTAssertFalse(
            delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: horizontalScroll.panGestureRecognizer)
        )
        XCTAssertFalse(delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: scrollPan))

        // When open, even touches inside the back edge can claim priority to close cleanly.
        delegate.settledOffset = 144
        pan.startWindowX = 10
        pan.windowWidth = 375
        XCTAssertTrue(delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: edgePan))
        XCTAssertTrue(
            delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: verticalScroll.panGestureRecognizer)
        )

        // RTL mirrors the back-edge check to the right edge.
        delegate.rtl = true
        delegate.settledOffset = 0
        pan.startWindowX = 365
        pan.windowWidth = 375
        XCTAssertFalse(delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: edgePan))
        XCTAssertFalse(
            delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: verticalScroll.panGestureRecognizer)
        )
        pan.startWindowX = 120
        XCTAssertTrue(delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: edgePan))
        XCTAssertTrue(
            delegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: verticalScroll.panGestureRecognizer)
        )
    }

    // MARK: - 3. Home Group Invitations Visibility & Reused Strings

    func testHomeGroupInvitationsVisibilityRules() {
        XCTAssertTrue(
            HomeGroupInvitationsVisibility.shouldShow(
                invitationCount: 1, hasGroupSession: true, isSearching: false, isGuest: false
            )
        )
        XCTAssertFalse(
            HomeGroupInvitationsVisibility.shouldShow(
                invitationCount: 0, hasGroupSession: true, isSearching: false, isGuest: false
            )
        )
        XCTAssertFalse(
            HomeGroupInvitationsVisibility.shouldShow(
                invitationCount: 2, hasGroupSession: false, isSearching: false, isGuest: false
            )
        )
        XCTAssertFalse(
            HomeGroupInvitationsVisibility.shouldShow(
                invitationCount: 2, hasGroupSession: true, isSearching: true, isGuest: false
            )
        )
        XCTAssertFalse(
            HomeGroupInvitationsVisibility.shouldShow(
                invitationCount: 2, hasGroupSession: true, isSearching: false, isGuest: true
            )
        )
    }

    func testReusedGroupInvitationCopyExistsInAllShippedLocales() throws {
        let locales = [
            "ar", "de", "en", "es", "fr", "it", "ja", "ko", "pt", "pt-BR", "pt-PT", "sw", "zh-Hans", "zh-Hant"
        ]
        let keys = [
            "Invitations",
            "Join group",
            "Decline",
            "You’re invited to join. You’ll receive messages sent after you join; earlier messages stay private."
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

    // MARK: - 4. Compact Height Onboarding Layout Check

    func testOnboardingCompactHeightThresholdTargetsSE() {
        XCTAssertFalse(OnboardingView.isCompactHeight(0))
        XCTAssertTrue(OnboardingView.isCompactHeight(587))
        XCTAssertTrue(OnboardingView.isCompactHeight(620))
        XCTAssertFalse(OnboardingView.isCompactHeight(699))
        XCTAssertFalse(OnboardingView.isCompactHeight(760))
    }

    // MARK: - 5. Warm Quick-Reply Sync Lease & Newly-Committed Group Reload

    @MainActor
    func testSynchronizeRunsWhenNestedLeaseDeniedDuringActiveQuickReply() async throws {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc11-qr-sync-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let transport = Rc11CountingOfflineTransport()
        let session = ChatSession(
            qualificationAPI: transport,
            userID: "rc11_sync_\(UUID().uuidString)",
            ready: true,
            profile: ChatProfile(id: account, username: "bob", display_name: "Bob"),
            vault: vault
        )
        session.core = core
        session.isInBackground = true
        session.backgroundGate.isInBackground = true
        session.backgroundLeaseFactory = { name in
            BackgroundTaskLease(name: name, beginTask: { _, _ in .invalid }, endTask: { _ in })
        }

        session.quickReplyActive = false
        await session.synchronize()
        XCTAssertTrue(
            transport.recordedPaths.isEmpty,
            "Denied nested lease without quickReplyActive must still abort background sync"
        )

        session.quickReplyActive = true
        await session.synchronize()
        XCTAssertTrue(
            transport.recordedPaths.contains("GET /v1/messages/pending"),
            "Denied nested lease during active quickReplyActive must allow synchronize() to run"
        )
    }

    @MainActor
    func testSendQuickReplyGroupReloadsSavedGroupsWhenSnapshotMissingFromMemory() async throws {
        let bob = UUID()
        let alice = UUID()
        let aliceDevice = UUID()
        let groupID = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc11-qr-grp-\(UUID())")
        let vault = try MessageVault(account: bob, directory: root)
        let core = try MessagingCore(vault: vault)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }

        let transport = Rc11CountingOfflineTransport()
        let session = ChatSession(
            qualificationAPI: transport,
            userID: "rc11_grp_\(UUID().uuidString)",
            ready: true,
            profile: ChatProfile(id: bob, username: "bob", display_name: "Bob"),
            vault: vault
        )
        session.core = core
        session.isInBackground = true
        session.backgroundGate.isInBackground = true
        try session.openGroups(vault, core: core)
        let groups = try XCTUnwrap(session.groups)
        XCTAssertNil(groups.snapshot(groupID))

        // Persist a newly-joined Groups v2 snapshot to disk after GroupsSession initialization.
        let store = GroupsStore(vault: vault)
        let snap = GroupSnapshot(
            id: groupID,
            title: "Reloaded Squad",
            epoch: 2,
            state: "active",
            members: [
                .init(
                    user_id: alice, display_name: "Alice", username: "alice1", role: .owner,
                    joined_epoch: 1, device_id: aliceDevice),
                .init(
                    user_id: bob, display_name: "Bob", username: "bob1", role: .member,
                    joined_epoch: 1, device_id: core.device.id)
            ],
            invitations: [],
            protocol_version: 2,
            member_count: 2,
            max_members: 250
        )
        let approved = GroupApprovedRoster(
            group_id: groupID,
            revision: 1,
            members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)],
            epoch: 2
        )
        _ = try store.save(snap)
        try store.saveActiveIDs([groupID])
        try vault.transaction {
            try vault.put("group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(approved))
        }

        var committedID: UUID?
        let outcome = await session.sendQuickReplyGroup(
            groupID: groupID,
            localMessageID: nil,
            text: "Hello after reload",
            onCommitted: { committedID = $0 }
        )
        XCTAssertNotNil(groups.snapshot(groupID), "sendQuickReplyGroup must reload missing group snapshots")
        XCTAssertNotNil(committedID)
        XCTAssertEqual(outcome, .queuedOffline)
    }
}

private final class Rc11CountingOfflineTransport: ChatTransport, @unchecked Sendable {
    private let lock = NSLock()
    private var paths: [String] = []
    var recordedPaths: [String] { lock.withLock { paths } }

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        lock.withLock { paths.append("\(method) \(path)") }
        throw URLError(.notConnectedToInternet)
    }
}

private final class ManagedFlag: @unchecked Sendable {
    private let lock = NSLock()
    private var value = false
    func set(_ newValue: Bool) { lock.withLock { value = newValue } }
    func get() -> Bool { lock.withLock { value } }
}

private final class ManagedOptions: @unchecked Sendable {
    private let lock = NSLock()
    private var value: UNNotificationPresentationOptions = []
    func set(_ newValue: UNNotificationPresentationOptions) { lock.withLock { value = newValue } }
    func get() -> UNNotificationPresentationOptions { lock.withLock { value } }
}
