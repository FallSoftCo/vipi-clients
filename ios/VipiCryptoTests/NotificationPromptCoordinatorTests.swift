import Foundation
import UserNotifications
import XCTest
@testable import Vipi

@MainActor final class NotificationPromptCoordinatorTests: XCTestCase {
    private func makeDefaults(_ name: String) -> (UserDefaults, String) {
        let suite = "co.fallsoft.vipi.tests.notifications." + name + "." + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        return (defaults, suite)
    }

    func testPromptVisibilityRespectsCheckStatusAuthAppOptOutAndAuthorization() {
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

        // Never show inbox prompts when signed out or not ready.
        XCTAssertFalse(
            coordinator.shouldShowEmptyInbox(
                signedInReady: false, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined))
        XCTAssertFalse(
            coordinator.shouldShowPopulatedInbox(
                signedInReady: false, hasConversations: true, checked: true, enabled: true,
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

        // Immediately hide everywhere once authorized, provisional, or ephemeral.
        for status: UNAuthorizationStatus in [.authorized, .provisional, .ephemeral] {
            XCTAssertFalse(
                coordinator.shouldShowEmptyInbox(
                    signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: status))
            XCTAssertFalse(
                coordinator.shouldShowPopulatedInbox(
                    signedInReady: true, hasConversations: true, checked: true, enabled: true, authorization: status))
            XCTAssertFalse(coordinator.canShowConversationPrompt(checked: true, enabled: true, authorization: status))
        }
    }

    func testPerContextCooldownsPersistExpireAndIncrementRevision() {
        let (defaults, suite) = makeDefaults("cooldowns")
        defer { defaults.removePersistentDomain(forName: suite) }
        var now = Date(timeIntervalSince1970: 10_000)
        let coordinator = NotificationPromptCoordinator(defaults: defaults, now: { now })

        XCTAssertEqual(coordinator.revision, 0)
        coordinator.dismiss(.emptyInbox)
        XCTAssertEqual(coordinator.revision, 1)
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

        // Empty inbox cooldown persists across recreation before 72h elapse and expires at 72h.
        now = now.addingTimeInterval(NotificationPromptCoordinator.inboxCooldown - 1)
        let recreated = NotificationPromptCoordinator(defaults: defaults, now: { now })
        XCTAssertFalse(
            recreated.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined))
        now = now.addingTimeInterval(1)
        XCTAssertTrue(
            recreated.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined))

        // Populated inbox 72h persistence and expiry.
        recreated.dismiss(.populatedInbox)
        XCTAssertEqual(recreated.revision, 1)
        XCTAssertFalse(
            recreated.shouldShowPopulatedInbox(
                signedInReady: true, hasConversations: true, checked: true, enabled: true,
                authorization: .notDetermined))
        now = now.addingTimeInterval(NotificationPromptCoordinator.inboxCooldown - 1)
        let reopenedPopulated = NotificationPromptCoordinator(defaults: defaults, now: { now })
        XCTAssertFalse(
            reopenedPopulated.shouldShowPopulatedInbox(
                signedInReady: true, hasConversations: true, checked: true, enabled: true,
                authorization: .notDetermined))
        now = now.addingTimeInterval(1)
        XCTAssertTrue(
            reopenedPopulated.shouldShowPopulatedInbox(
                signedInReady: true, hasConversations: true, checked: true, enabled: true,
                authorization: .notDetermined))

        // Conversation 48h cooldown and revision increment.
        reopenedPopulated.recordConversationHandled()
        XCTAssertEqual(reopenedPopulated.revision, 1)
        XCTAssertFalse(
            reopenedPopulated.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))
        now = now.addingTimeInterval(NotificationPromptCoordinator.conversationCooldown - 1)
        XCTAssertFalse(
            reopenedPopulated.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))
        now = now.addingTimeInterval(1)
        XCTAssertTrue(
            reopenedPopulated.canShowConversationPrompt(checked: true, enabled: true, authorization: .notDetermined))
    }

    func testNegativeClockSkewDoesNotLockOutCooldown() {
        let (defaults, suite) = makeDefaults("clock-skew")
        defer { defaults.removePersistentDomain(forName: suite) }
        var now = Date(timeIntervalSince1970: 50_000)
        let coordinator = NotificationPromptCoordinator(defaults: defaults, now: { now })

        coordinator.dismiss(.populatedInbox)
        XCTAssertTrue(coordinator.isInCooldown(.populatedInbox))

        // Device clock moves backwards before the persisted dismissal timestamp.
        now = Date(timeIntervalSince1970: 40_000)
        XCTAssertFalse(coordinator.isInCooldown(.populatedInbox))
        XCTAssertTrue(
            coordinator.shouldShowPopulatedInbox(
                signedInReady: true, hasConversations: true, checked: true, enabled: true,
                authorization: .notDetermined))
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
        XCTAssertEqual(
            NotificationPromptCoordinator.resolveEnableAction(authorization: .ephemeral),
            .alreadyEnabled)
    }
}
