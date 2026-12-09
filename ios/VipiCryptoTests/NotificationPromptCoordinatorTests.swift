import UserNotifications
import XCTest
@testable import Vipi

@MainActor final class NotificationPromptCoordinatorTests: XCTestCase {
    private func makeDefaults(_ name: String) -> (UserDefaults, String) {
        let suite = "co.fallsoft.vipi.tests.notifications." + name + "." + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        return (defaults, suite)
    }

    func testPromptVisibilityRespectsCheckStatusAppOptOutAndAuthorization() {
        let (defaults, suite) = makeDefaults("visibility")
        defer { defaults.removePersistentDomain(forName: suite) }
        let coordinator = NotificationPromptCoordinator(defaults: defaults, now: { Date(timeIntervalSince1970: 1_000) })

        // Never flash before initial OS status check finishes.
        XCTAssertFalse(
            coordinator.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: false, enabled: true, authorization: .notDetermined))
        XCTAssertFalse(
            coordinator.shouldShowPopulatedInbox(
                signedInReady: true, hasConversations: true, checked: false, enabled: true,
                authorization: .notDetermined))

        // Show when signed in, checked, enabled in app, and OS not yet authorized.
        XCTAssertTrue(
            coordinator.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined))
        XCTAssertTrue(
            coordinator.shouldShowPopulatedInbox(
                signedInReady: true, hasConversations: true, checked: true, enabled: true, authorization: .denied))
        XCTAssertTrue(
            coordinator.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))

        // Respect explicit in-app opt-out.
        XCTAssertFalse(
            coordinator.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: false, authorization: .notDetermined))
        XCTAssertFalse(
            coordinator.canShowConversationPrompt(checked: true, enabled: false, authorization: .notDetermined))

        // Immediately hide everywhere once authorized or provisional.
        for status: UNAuthorizationStatus in [.authorized, .provisional] {
            XCTAssertFalse(
                coordinator.shouldShowEmptyInbox(
                    signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: status))
            XCTAssertFalse(
                coordinator.shouldShowPopulatedInbox(
                    signedInReady: true, hasConversations: true, checked: true, enabled: true, authorization: status))
            XCTAssertFalse(coordinator.canShowConversationPrompt(checked: true, enabled: true, authorization: status))
        }
    }

    func testPerContextCooldownsPersistAndExpireCleanly() {
        let (defaults, suite) = makeDefaults("cooldowns")
        defer { defaults.removePersistentDomain(forName: suite) }
        var now = Date(timeIntervalSince1970: 10_000)
        let coordinator = NotificationPromptCoordinator(defaults: defaults, now: { now })

        coordinator.dismiss(.emptyInbox)
        XCTAssertFalse(
            coordinator.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined))
        // Populated inbox and conversation remain eligible independently.
        XCTAssertTrue(
            coordinator.shouldShowPopulatedInbox(
                signedInReady: true, hasConversations: true, checked: true, enabled: true,
                authorization: .notDetermined))
        XCTAssertTrue(
            coordinator.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))

        // Still hidden 1 second before 72h inbox cooldown ends.
        now = now.addingTimeInterval(NotificationPromptCoordinator.inboxCooldown - 1)
        let recreated = NotificationPromptCoordinator(defaults: defaults, now: { now })
        XCTAssertFalse(
            recreated.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined))

        // Re-enabled after 72h.
        now = now.addingTimeInterval(1)
        XCTAssertTrue(
            recreated.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined))

        // Conversation 48h cooldown.
        recreated.dismiss(.conversation)
        XCTAssertFalse(
            recreated.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))
        now = now.addingTimeInterval(NotificationPromptCoordinator.conversationCooldown - 1)
        XCTAssertFalse(
            recreated.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))
        now = now.addingTimeInterval(1)
        XCTAssertTrue(
            recreated.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))
    }

    func testResolveEnableActionMatchesAuthorizationState() {
        XCTAssertEqual(
            NotificationPromptCoordinator.resolveEnableAction(authorization: .notDetermined),
            .requestAuthorization)
        XCTAssertEqual(
            NotificationPromptCoordinator.resolveEnableAction(authorization: .denied),
            .openSettings)
        XCTAssertEqual(
            NotificationPromptCoordinator.resolveEnableAction(authorization: .authorized),
            .alreadyEnabled)
        XCTAssertEqual(
            NotificationPromptCoordinator.resolveEnableAction(authorization: .provisional),
            .alreadyEnabled)
    }
}
