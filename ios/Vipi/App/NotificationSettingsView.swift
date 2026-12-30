import SwiftUI
import UIKit

extension PushNotifications {
    func navigationDestination(for chat: ChatSession) -> HomeDestination? {
        switch navigationTarget(for: chat) {
        case .friend(let peer): return .friend(peer)
        case .group(let group): return .group(group)
        case nil: return nil
        }
    }
}

/// Tactile, card-based Notification & Delivery Studio replacing the default iOS `Form`.
struct NotificationSettingsView: View {
    var chat: ChatSession? = nil
    let notifications = PushNotifications.shared
    @State private var preferenceError = false

    private let shortcutColumns = [
        GridItem(.flexible(), spacing: SpatialSettingsStudioMetrics.gridSpacing),
        GridItem(.flexible(), spacing: SpatialSettingsStudioMetrics.gridSpacing)
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if let chat, chat.ready {
                    outsidePreviewCard(chat: chat)
                }

                systemDeliveryCard

                if let chat, chat.ready {
                    inAppBannerCard(chat: chat)

                    if !chat.isGuestAccount {
                        LazyVGrid(columns: shortcutColumns, spacing: SpatialSettingsStudioMetrics.gridSpacing) {
                            NavigationLink {
                                EtiquetteRoutineSettingsView(chat: chat)
                            } label: {
                                SpatialBentoTile(
                                    title: String(localized: "Set your routine"),
                                    subtitle: String(localized: "Wake & quiet hours")
                                ) {
                                    StudioTileIconBadge(systemImage: "moon.stars.fill", tint: .indigo)
                                }
                            }
                            .buttonStyle(VipiPressStyle())
                            .accessibilityIdentifier("settings-etiquette-routine")

                            NavigationLink {
                                CustomSoundSettingsView(chat: chat)
                            } label: {
                                SpatialBentoTile(
                                    title: String(localized: "Notification sounds"),
                                    subtitle: CustomSoundLabels.summary(
                                        for: chat.ownCustomSound(slot: .message)?.wire
                                    )
                                ) {
                                    SoundWaveMotifBadge()
                                }
                            }
                            .buttonStyle(VipiPressStyle())
                            .accessibilityIdentifier("settings-custom-sounds")
                        }
                    }
                }

                if preferenceError {
                    Text("Couldn’t save this change. Try again.")
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(VipiDesign.destructiveText)
                        .padding(.horizontal, 4)
                }

                if let notice = notifications.notice {
                    SpatialStudioCard {
                        Text(notice)
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 28)
        }
        .background(VipiDesign.canvas.ignoresSafeArea())
        .navigationTitle("Notifications")
        .navigationBarTitleDisplayMode(.inline)
        .task { await notifications.refresh() }
    }

    private func outsidePreviewCard(chat: ChatSession) -> some View {
        SpatialStudioCard {
            Toggle(
                "Show sender and message",
                isOn: Binding(
                    get: { chat.previewsOutsideApp },
                    set: { value in
                        do {
                            try chat.setOutsidePreviews(value)
                            preferenceError = false
                        } catch { preferenceError = true }
                    }
                )
            )
            .font(.subheadline.weight(.semibold))
            .tint(VipiDesign.highlight)
            .accessibilityIdentifier("settings-notification-content")

            // Live miniature Lock Screen notification card
            HStack(spacing: 12) {
                StudioTileIconBadge(systemImage: "bell.badge.fill", tint: VipiDesign.highlight)
                VStack(alignment: .leading, spacing: 2) {
                    VipiBrandText(
                        verbatim: chat.previewsOutsideApp ? "Maya" : "Vipi",
                        font: .subheadline.weight(.bold),
                        baseFontSize: 15,
                        foregroundColor: VipiDesign.ink
                    )
                    Text(
                        chat.previewsOutsideApp
                            ? String(localized: "Coffee at six?")
                            : String(localized: "You have a new message.")
                    )
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                }
                Spacer(minLength: 0)
            }
            .padding(12)
            .background(VipiDesign.canvas, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

            Text("Your device’s notification settings also control what appears on the Lock Screen.")
                .font(.caption)
                .foregroundStyle(VipiDesign.secondary)
        }
    }

    private var systemDeliveryCard: some View {
        let isAuthorized = notifications.enabled && notifications.authorization == .authorized
        return SpatialStudioCard {
            HStack(spacing: 12) {
                StudioTileIconBadge(
                    systemImage: isAuthorized ? "waveform.path.ecg" : "bell.slash.fill",
                    tint: isAuthorized ? VipiDesign.highlight : VipiDesign.secondary
                )
                VStack(alignment: .leading, spacing: 2) {
                    VipiBrandText(
                        "Outside Vipi",
                        font: .subheadline.weight(.bold),
                        baseFontSize: 15,
                        foregroundColor: VipiDesign.ink
                    )
                    Text(isAuthorized ? "Delivery active" : "Notifications paused")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }
                Spacer()
                if isAuthorized {
                    Button {
                        Task { await notifications.disable() }
                    } label: {
                        VipiBrandText(
                            "Turn off Vipi notifications",
                            font: .caption.weight(.semibold),
                            baseFontSize: 12,
                            foregroundColor: VipiDesign.secondary,
                            useBrandTint: false
                        )
                    }
                    .disabled(notifications.busy)
                } else {
                    Button("Enable notifications") { Task { await notifications.enable() } }
                        .font(.caption.weight(.bold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(VipiDesign.highlight, in: Capsule())
                        .disabled(notifications.busy)
                }
            }
            Divider().overlay(VipiDesign.separator)
            Link(
                "Open notification settings",
                destination: URL(string: UIApplication.openNotificationSettingsURLString)!
            )
            .font(.caption.weight(.semibold))
            .foregroundStyle(VipiDesign.highlight)
        }
    }

    private func inAppBannerCard(chat: ChatSession) -> some View {
        SpatialStudioCard {
            Toggle(
                "Preview messages while Vipi is open",
                isOn: Binding(
                    get: { chat.previewsWhileOpen },
                    set: { value in
                        do {
                            try chat.setPreviewsWhileOpen(value)
                            preferenceError = false
                        } catch { preferenceError = true }
                    }
                )
            )
            .font(.subheadline.weight(.semibold))
            .tint(VipiDesign.highlight)
            .accessibilityIdentifier("settings-message-previews")
            VipiBrandText(
                "This setting controls banners inside Vipi.",
                font: .caption,
                baseFontSize: 12,
                foregroundColor: VipiDesign.secondary
            )
        }
    }
}
