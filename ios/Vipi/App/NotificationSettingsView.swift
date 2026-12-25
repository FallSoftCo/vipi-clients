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

struct NotificationSettingsView: View {
    var chat: ChatSession? = nil
    let notifications = PushNotifications.shared
    @State private var preferenceError = false
    var body: some View {
        Form {
            Section("Outside Vipi") {
                if let chat, chat.ready {
                    Toggle(
                        "Show sender and message",
                        isOn: Binding(
                            get: { chat.previewsOutsideApp },
                            set: { value in
                                do {
                                    try chat.setOutsidePreviews(value)
                                    preferenceError = false
                                } catch { preferenceError = true }
                            })
                    ).accessibilityIdentifier("settings-notification-content")
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Notification example").font(.caption).foregroundStyle(VipiDesign.secondary)
                        Text(verbatim: chat.previewsOutsideApp ? "Maya" : "Vipi").font(.headline)
                        Text(
                            chat.previewsOutsideApp
                                ? String(localized: "Coffee at six?") : String(localized: "You have a new message."))
                    }
                    Text("Your device’s notification settings also control what appears on the Lock Screen.")
                        .font(.footnote).foregroundStyle(VipiDesign.secondary)
                }
                if notifications.enabled && notifications.authorization == .authorized {
                    Button("Turn off Vipi notifications") { Task { await notifications.disable() } }.disabled(
                        notifications.busy)
                } else {
                    Button("Enable notifications") { Task { await notifications.enable() } }.disabled(
                        notifications.busy)
                }
                Link(
                    "Open notification settings",
                    destination: URL(string: UIApplication.openNotificationSettingsURLString)!)
            }
            if let chat, chat.ready {
                Section {
                    Toggle(
                        "Preview messages while Vipi is open",
                        isOn: Binding(
                            get: { chat.previewsWhileOpen },
                            set: { value in
                                do {
                                    try chat.setPreviewsWhileOpen(value)
                                    preferenceError = false
                                } catch { preferenceError = true }
                            })
                    )
                    .accessibilityIdentifier("settings-message-previews")
                    if preferenceError {
                        Text("Couldn’t save this change. Try again.").foregroundStyle(VipiDesign.secondary)
                    }
                } footer: {
                    Text("This setting controls banners inside Vipi.")
                }
                if !chat.isGuestAccount {
                    Section {
                        NavigationLink {
                            EtiquetteRoutineSettingsView(chat: chat)
                        } label: {
                            Label("Etiquette & routine", systemImage: "moon.stars")
                        }
                        .accessibilityIdentifier("settings-etiquette-routine")
                        NavigationLink {
                            CustomSoundSettingsView(chat: chat)
                        } label: {
                            Label("Notification sounds", systemImage: "waveform")
                        }
                        .accessibilityIdentifier("settings-custom-sounds")
                    } footer: {
                        Text("Set your quiet hours, focus blocks, and optional server quiet window.")
                    }
                }
            }
            if let notice = notifications.notice { Section { Text(notice).foregroundStyle(VipiDesign.secondary) } }
        }.navigationTitle("Notifications").task { await notifications.refresh() }
    }
}
