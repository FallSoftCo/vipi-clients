import SwiftUI

/// Lightweight dismissible chat-style notification prompt row matching real conversation geometry.
/// Auto-clears immediately once notifications are authorized in OS settings.
struct NotificationInboxRow: View {
    let coordinator: NotificationPromptCoordinator
    let surface: NotificationPromptCoordinator.Surface
    var notifications: PushNotifications = .shared
    @Environment(\.openURL) private var openURL

    private var useSettings: Bool {
        NotificationPromptCoordinator.resolveEnableAction(authorization: notifications.authorization)
            == .openSettings
    }

    private func triggerEnable() {
        if useSettings {
            openNotificationSettings(using: openURL)
        } else {
            Task { await notifications.enable() }
        }
    }

    var body: some View {
        HomeInboxActionRow(
            systemImage: "bell.badge",
            title: String(localized: "Turn on notifications"),
            subtitle: useSettings
                ? String(localized: "Allow alerts in Settings")
                : String(localized: "Know when a friend replies"),
            busy: notifications.busy,
            noticeMessage: notifications.notice,
            rowIdentifier: surface == .emptyInbox
                ? "empty-inbox-notification-row"
                : "inbox-notification-row",
            dismissIdentifier: surface == .emptyInbox
                ? "empty-inbox-notification-dismiss"
                : "inbox-notification-dismiss",
            action: triggerEnable,
            onDismiss: { coordinator.dismiss(surface) }
        )
    }
}
