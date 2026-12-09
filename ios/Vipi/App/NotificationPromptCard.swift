import SwiftUI

struct EmptyInboxNotificationCard: View {
    let coordinator: NotificationPromptCoordinator
    let notifications = PushNotifications.shared
    @Environment(\.openURL) private var openURL

    private var useSettings: Bool {
        NotificationPromptCoordinator.resolveEnableAction(authorization: notifications.authorization)
            == .openSettings
    }

    var body: some View {
        VStack(spacing: 14) {
            Image(systemName: "bell.badge.fill")
                .font(.title2.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
                .frame(width: 48, height: 48)
                .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                .accessibilityHidden(true)

            VStack(spacing: 6) {
                Text("Turn on notifications")
                    .font(.headline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                Text("Know the moment a friend replies—even when Vipi is closed.")
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .multilineTextAlignment(.center)

            VStack(spacing: 4) {
                Button {
                    if useSettings {
                        openNotificationSettings(using: openURL)
                    } else {
                        Task { await notifications.enable() }
                    }
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "bell.badge")
                            .font(.subheadline.weight(.semibold))
                            .accessibilityHidden(true)
                        Text(
                            LocalizedStringKey(
                                useSettings ? "Open Settings" : "Turn on notifications")
                        )
                        .font(.body.weight(.semibold))
                        .fixedSize(horizontal: false, vertical: true)
                    }
                    .foregroundStyle(VipiDesign.onHighlight)
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .padding(.horizontal, 16)
                    .contentShape(Rectangle())
                    .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 16))
                }
                .buttonStyle(.plain)
                .disabled(notifications.busy)
                .accessibilityIdentifier("empty-inbox-notification-enable")

                Button {
                    coordinator.dismiss(.emptyInbox)
                } label: {
                    Text("Not now")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("empty-inbox-notification-dismiss")
            }

            if let notice = notifications.notice {
                Text(notice)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(20)
        .frame(maxWidth: 380)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 20))
        .overlay {
            RoundedRectangle(cornerRadius: 20)
                .strokeBorder(VipiDesign.highlight.opacity(0.24), lineWidth: 1)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("empty-inbox-notification-card")
        .frame(maxWidth: .infinity)
    }
}

struct PopulatedInboxNotificationBanner: View {
    let coordinator: NotificationPromptCoordinator
    let notifications = PushNotifications.shared
    @Environment(\.openURL) private var openURL
    @Environment(\.dynamicTypeSize) private var typeSize

    private var useSettings: Bool {
        NotificationPromptCoordinator.resolveEnableAction(authorization: notifications.authorization)
            == .openSettings
    }

    private var stackActions: Bool {
        typeSize >= .xxLarge || useSettings
    }

    private func triggerEnable() {
        if useSettings {
            openNotificationSettings(using: openURL)
        } else {
            Task { await notifications.enable() }
        }
    }

    var body: some View {
        let stackedLayout =
            typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(spacing: 12))
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 12) {
                if !typeSize.isAccessibilitySize {
                    Image(systemName: "bell.badge.fill")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(width: 38, height: 38)
                        .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                        .accessibilityHidden(true)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text("Turn on notifications")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .fixedSize(horizontal: false, vertical: true)
                    Text("Know the moment a friend replies.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if !stackActions {
                    Button(action: triggerEnable) {
                        Text(LocalizedStringKey("Turn on"))
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(VipiDesign.onHighlight)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 12)
                            .frame(minHeight: 34)
                            .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 10))
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(notifications.busy)
                    .accessibilityIdentifier("inbox-notification-enable")

                    Button {
                        coordinator.dismiss(.populatedInbox)
                    } label: {
                        Image(systemName: "xmark")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Not now")
                    .accessibilityIdentifier("inbox-notification-dismiss")
                }
            }

            if stackActions {
                stackedLayout {
                    Button(action: triggerEnable) {
                        Text(LocalizedStringKey(useSettings ? "Open Settings" : "Turn on"))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.onHighlight)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .frame(minHeight: 44)
                            .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                    .disabled(notifications.busy)
                    .accessibilityIdentifier("inbox-notification-enable")

                    Button {
                        coordinator.dismiss(.populatedInbox)
                    } label: {
                        Text("Not now")
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(minHeight: 44, alignment: .leading)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("inbox-notification-dismiss")
                }
            }

            if let notice = notifications.notice {
                Text(notice)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
        .overlay {
            RoundedRectangle(cornerRadius: 16)
                .strokeBorder(VipiDesign.highlight.opacity(0.24), lineWidth: 1)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("inbox-notification-banner")
    }
}
