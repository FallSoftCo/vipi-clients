import Foundation
import Observation
import SwiftUI
import UIKit
import UserNotifications

@MainActor @Observable final class NotificationPromptCoordinator {
    static let shared = NotificationPromptCoordinator()

    enum Surface: String, Sendable {
        case emptyInbox = "notification-prompt-empty-inbox-dismissed-at"
        case populatedInbox = "notification-prompt-populated-inbox-dismissed-at"
        case conversation = "notification-prompt-conversation-handled-at"

        var cooldown: TimeInterval {
            switch self {
            case .emptyInbox, .populatedInbox:
                return NotificationPromptCoordinator.inboxCooldown
            case .conversation:
                return NotificationPromptCoordinator.conversationCooldown
            }
        }
    }

    enum ConversationTrigger: Equatable, Sendable {
        case postSend
        case receivedMessage
    }

    struct ConversationPrompt: Equatable, Sendable {
        let targetName: String
        let trigger: ConversationTrigger
        let isGroup: Bool
    }

    enum EnableAction: Equatable, Sendable {
        case requestAuthorization
        case openSettings
        case alreadyEnabled
    }

    nonisolated static let inboxCooldown: TimeInterval = 72 * 60 * 60
    nonisolated static let conversationCooldown: TimeInterval = 48 * 60 * 60

    private let defaults: UserDefaults
    private let now: () -> Date
    private(set) var revision = 0

    init(defaults: UserDefaults = .standard, now: @escaping () -> Date = Date.init) {
        self.defaults = defaults
        self.now = now
    }

    static func resolveEnableAction(
        authorization: UNAuthorizationStatus,
        badgeSetting: UNNotificationSetting = .enabled
    ) -> EnableAction {
        switch authorization {
        case .notDetermined:
            return .requestAuthorization
        case .denied:
            return .openSettings
        case .authorized, .provisional, .ephemeral:
            return badgeSetting == .notSupported ? .requestAuthorization : .alreadyEnabled
        @unknown default:
            return .openSettings
        }
    }

    static func needsPrompt(
        checked: Bool, enabled: Bool, authorization: UNAuthorizationStatus
    ) -> Bool {
        guard checked, enabled else { return false }
        return authorization != .authorized && authorization != .provisional && authorization != .ephemeral
    }

    func isInCooldown(_ surface: Surface) -> Bool {
        let timestamp = defaults.double(forKey: surface.rawValue)
        guard timestamp > 0 else { return false }
        let elapsed = now().timeIntervalSince1970 - timestamp
        return elapsed >= 0 && elapsed < surface.cooldown
    }

    func shouldShowEmptyInbox(
        signedInReady: Bool, isEmpty: Bool, notifications: PushNotifications
    ) -> Bool {
        _ = revision
        return shouldShowEmptyInbox(
            signedInReady: signedInReady, isEmpty: isEmpty,
            checked: notifications.hasCheckedAuthorization,
            enabled: notifications.enabled,
            authorization: notifications.authorization)
    }

    func shouldShowEmptyInbox(
        signedInReady: Bool, isEmpty: Bool,
        checked: Bool, enabled: Bool, authorization: UNAuthorizationStatus
    ) -> Bool {
        _ = revision
        guard signedInReady, isEmpty,
            Self.needsPrompt(checked: checked, enabled: enabled, authorization: authorization)
        else { return false }
        return !isInCooldown(.emptyInbox)
    }

    func shouldShowPopulatedInbox(
        signedInReady: Bool, hasConversations: Bool, notifications: PushNotifications
    ) -> Bool {
        _ = revision
        return shouldShowPopulatedInbox(
            signedInReady: signedInReady, hasConversations: hasConversations,
            checked: notifications.hasCheckedAuthorization,
            enabled: notifications.enabled,
            authorization: notifications.authorization)
    }

    func shouldShowPopulatedInbox(
        signedInReady: Bool, hasConversations: Bool,
        checked: Bool, enabled: Bool, authorization: UNAuthorizationStatus
    ) -> Bool {
        _ = revision
        guard signedInReady, hasConversations,
            Self.needsPrompt(checked: checked, enabled: enabled, authorization: authorization)
        else { return false }
        return !isInCooldown(.populatedInbox)
    }

    func canShowConversationPrompt(notifications: PushNotifications) -> Bool {
        _ = revision
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-vipi-message-actions-qa") {
            return false
        }
        #endif
        return canShowConversationPrompt(
            checked: notifications.hasCheckedAuthorization,
            enabled: notifications.enabled,
            authorization: notifications.authorization)
    }

    func canShowConversationPrompt(
        checked: Bool, enabled: Bool, authorization: UNAuthorizationStatus
    ) -> Bool {
        _ = revision
        guard Self.needsPrompt(checked: checked, enabled: enabled, authorization: authorization)
        else { return false }
        return !isInCooldown(.conversation)
    }

    func dismiss(_ surface: Surface) {
        defaults.set(now().timeIntervalSince1970, forKey: surface.rawValue)
        revision += 1
    }

    func recordConversationHandled() {
        dismiss(.conversation)
    }

    nonisolated static func clearPersistedState(defaults: UserDefaults = .standard) {
        defaults.removeObject(forKey: Surface.emptyInbox.rawValue)
        defaults.removeObject(forKey: Surface.populatedInbox.rawValue)
        defaults.removeObject(forKey: Surface.conversation.rawValue)
    }

    func reset() {
        Self.clearPersistedState(defaults: defaults)
        revision += 1
    }
}

@MainActor func openNotificationSettings(using openURL: OpenURLAction) {
    let target =
        URL(string: UIApplication.openNotificationSettingsURLString)
        ?? URL(string: UIApplication.openSettingsURLString)
    guard let target else { return }
    openURL(target)
}
