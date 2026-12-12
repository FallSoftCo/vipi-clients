import SwiftUI

struct EmptyInboxNotificationCard: View {
    let coordinator: NotificationPromptCoordinator
    let notifications = PushNotifications.shared
    @Environment(\.openURL) private var openURL
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.colorScheme) private var colorScheme

    private var useSettings: Bool {
        NotificationPromptCoordinator.resolveEnableAction(authorization: notifications.authorization)
            == .openSettings
    }

    private var shadowOpacity: Double { colorScheme == .dark ? 0.22 : 0.08 }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 12) {
                if !typeSize.isAccessibilitySize {
                    Image(systemName: "bell.badge.fill")
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(width: 42, height: 42)
                        .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                        .padding(.top, 2)
                        .accessibilityHidden(true)
                }

                VStack(alignment: .leading, spacing: 4) {
                    Text("Turn on notifications")
                        .font(.headline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .fixedSize(horizontal: false, vertical: true)
                    Text("Know the moment a friend replies—even when Vipi is closed.")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.top, 2)
                .frame(maxWidth: .infinity, alignment: .leading)

                Button {
                    coordinator.dismiss(.emptyInbox)
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Not now")
                .accessibilityIdentifier("empty-inbox-notification-dismiss")
            }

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
                .foregroundStyle(VipiDesign.highlight)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(VipiDesign.highlight.opacity(0.14), in: Capsule())
                .contentShape(Capsule())
            }
            .buttonStyle(VipiPressStyle(scale: 0.97))
            .disabled(notifications.busy)
            .opacity(notifications.busy ? 0.6 : 1)
            .padding(.trailing, 10)
            .accessibilityIdentifier("empty-inbox-notification-enable")

            if let notice = notifications.notice {
                Text(notice)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.trailing, 10)
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.leading, 16)
        .padding(.trailing, 6)
        .padding(.top, 12)
        .padding(.bottom, 16)
        .frame(maxWidth: 380)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 20))
        .overlay {
            RoundedRectangle(cornerRadius: 20)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        }
        .shadow(
            color: VipiLightBubbleDepth.shadowColor.opacity(shadowOpacity),
            radius: 8,
            y: 2
        )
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
    @Environment(\.colorScheme) private var colorScheme

    private var useSettings: Bool {
        NotificationPromptCoordinator.resolveEnableAction(authorization: notifications.authorization)
            == .openSettings
    }

    private var contentIndent: CGFloat { typeSize.isAccessibilitySize ? 0 : 50 }
    private var shadowOpacity: Double { colorScheme == .dark ? 0.2 : 0.07 }

    private func triggerEnable() {
        if useSettings {
            openNotificationSettings(using: openURL)
        } else {
            Task { await notifications.enable() }
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .top, spacing: 12) {
                if !typeSize.isAccessibilitySize {
                    Image(systemName: "bell.badge.fill")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(width: 38, height: 38)
                        .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                        .padding(.top, 2)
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
                .padding(.top, 2)
                .frame(maxWidth: .infinity, alignment: .leading)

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

            Button(action: triggerEnable) {
                Text(LocalizedStringKey(useSettings ? "Open Settings" : "Turn on"))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 7)
                    .background(VipiDesign.highlight.opacity(0.14), in: Capsule())
                    .frame(minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle(scale: 0.97))
            .disabled(notifications.busy)
            .opacity(notifications.busy ? 0.6 : 1)
            .padding(.leading, contentIndent)
            .padding(.trailing, 10)
            .accessibilityIdentifier("inbox-notification-enable")

            if let notice = notifications.notice {
                Text(notice)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.leading, contentIndent)
                    .padding(.trailing, 10)
                    .padding(.bottom, 6)
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.leading, 14)
        .padding(.trailing, 4)
        .padding(.top, 10)
        .padding(.bottom, 4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
        .overlay {
            RoundedRectangle(cornerRadius: 16)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        }
        .shadow(
            color: VipiLightBubbleDepth.shadowColor.opacity(shadowOpacity),
            radius: 6,
            y: 2
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("inbox-notification-banner")
    }
}
