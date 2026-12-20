import SwiftUI
import UIKit
import VipiCore

enum DeveloperContactPolicy {
    static let handle = "rjuniyer"

    static func copyableHandle(_ username: String) -> String? {
        let trimmed = username.trimmingCharacters(in: .whitespacesAndNewlines)
        let bare = trimmed.hasPrefix("@") ? String(trimmed.dropFirst()) : trimmed
        guard !bare.isEmpty else { return nil }
        return "@" + bare
    }

    static func displayHandle(_ username: String) -> String {
        guard let handle = copyableHandle(username) else { return "" }
        return "\u{2066}\(handle)\u{2069}"
    }

    static func matchesHandle(_ username: String?) -> Bool {
        guard let raw = username?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return false
        }
        let bare = raw.hasPrefix("@") ? String(raw.dropFirst()) : raw
        return bare.lowercased() == handle
    }

    static func shouldShow(
        ownUsername: String?,
        contacts: [ChatProfile],
        threadPeerIDs: Set<UUID> = [],
        blockedPeers: Set<UUID>,
        importedPeers: [UUID: HistoryBackupPeer] = [:]
    ) -> Bool {
        if matchesHandle(ownUsername) { return false }
        if contacts.contains(where: { matchesHandle($0.username) }) { return false }
        let matchingImportedIDs = importedPeers.compactMap { id, peer in
            matchesHandle(peer.username) ? id : nil
        }
        if matchingImportedIDs.contains(where: { threadPeerIDs.contains($0) || blockedPeers.contains($0) }) {
            return false
        }
        return true
    }

    @MainActor static func shouldShow(for chat: ChatSession?) -> Bool {
        guard let chat else { return true }
        return shouldShow(
            ownUsername: chat.profile?.username,
            contacts: Array(chat.contacts.values),
            threadPeerIDs: Set(chat.threads.map(\.peer)),
            blockedPeers: chat.blockedPeers,
            importedPeers: chat.importedPeers
        )
    }

    static func errorMessage(for error: Error) -> String {
        if let failure = error as? ServiceFailure {
            if failure.status == 404 || failure.code == "person_not_found" {
                return String(localized: "Couldn’t find the developer account right now. You can try again later.")
            }
            if failure.code == "own_username" {
                return String(localized: "That’s your own account.")
            }
            if failure.code == "contact_blocked" {
                return String(localized: "Unblock @rjuniyer in Settings to start a chat.")
            }
            if let shared = VipiErrorCopy.message(for: failure, context: .direct) {
                return shared
            }
        }
        return String(localized: "You appear to be offline. Check your connection and try again to reach @rjuniyer.")
    }
}

struct DeveloperContactCard: View {
    var busy = false
    var errorMessage: String? = nil
    let action: () -> Void
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "bubble.left.and.text.bubble.right.fill")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .frame(width: 40, height: 40)
                    .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text("Chat with @rjuniyer (developer)")
                        .font(.headline)
                        .foregroundStyle(VipiDesign.ink)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(
                        "Say hi, ask a question, or test end-to-end encrypted chat. Nothing is sent until you tap Send."
                    )
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            if let errorMessage {
                Text(errorMessage)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.destructiveText)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("developer-contact-error")
            }
            Button(action: action) {
                HStack(spacing: 8) {
                    if busy {
                        ProgressView().controlSize(.small).tint(VipiDesign.onHighlight)
                    } else {
                        Image(systemName: "paperplane.fill")
                            .font(.subheadline.weight(.semibold))
                            .accessibilityHidden(true)
                    }
                    Text("Start chat")
                        .font(.body.weight(.semibold))
                        .fixedSize(horizontal: false, vertical: true)
                }
                .foregroundStyle(VipiDesign.onHighlight)
                .frame(maxWidth: .infinity, minHeight: 46)
                .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(VipiPressStyle(scale: NavigationMotionMath.primaryPressScale))
            .disabled(busy)
            .accessibilityIdentifier("developer-contact-start")
        }
        .multilineTextAlignment(.leading)
        .padding(16)
        .frame(maxWidth: 420, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(VipiDesign.highlight.opacity(colorScheme == .dark ? 0.36 : 0.24), lineWidth: 1)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("developer-contact-card")
    }
}

struct EmptyInboxUsernameRow: View {
    let username: String
    @State private var copied = false
    @State private var copyToken = UUID()

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Your username")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                Text(verbatim: DeveloperContactPolicy.displayHandle(username))
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .textSelection(.enabled)
                    .accessibilityIdentifier("inbox-own-username")
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button {
                guard let handle = DeveloperContactPolicy.copyableHandle(username) else { return }
                UIPasteboard.general.string = handle
                copied = true
                copyToken = UUID()
                UIAccessibility.post(notification: .announcement, argument: String(localized: "Username copied"))
            } label: {
                Label(copied ? "Copied" : "Copy", systemImage: copied ? "checkmark" : "doc.on.doc")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 12)
                    .frame(minWidth: 44, minHeight: 44)
                    .background(VipiDesign.highlight.opacity(0.14), in: Capsule())
                    .foregroundStyle(VipiDesign.highlight)
            }
            .buttonStyle(.plain)
            .sensoryFeedback(VipiHaptics.selection, trigger: copyToken)
            .accessibilityIdentifier("inbox-copy-username")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .frame(maxWidth: 420)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        }
        .task(id: copyToken) {
            guard copied else { return }
            try? await Task.sleep(for: .seconds(2.5))
            if !Task.isCancelled { copied = false }
        }
    }
}

struct EmptyInboxContentView: View {
    let chat: ChatSession?
    let showNotificationCard: Bool
    let developerBusy: Bool
    let developerError: String?
    let onStartDeveloperChat: () -> Void
    let onInviteFriend: () -> Void
    let onFindUsername: () -> Void
    let onCreateGroup: () -> Void

    private var canCreateGroup: Bool {
        chat?.groupComposeSession != nil && chat?.groupDraftStore != nil
    }

    var body: some View {
        VStack(alignment: .center, spacing: 20) {
            if showNotificationCard {
                EmptyInboxNotificationCard(coordinator: NotificationPromptCoordinator.shared)
            }
            Image(systemName: "bubble.left.and.bubble.right")
                .font(.system(size: 40))
                .foregroundStyle(VipiDesign.secondary)
                .accessibilityHidden(true)
            VStack(alignment: .center, spacing: 8) {
                Text("Find a friend by username or send them an invite.")
                    .font(.title2.weight(.semibold))
                    .fixedSize(horizontal: false, vertical: true)
                Text("Your friend can write in their own language—Vipi translates on your phone.")
                    .font(.body)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let chat, chat.ready, let profile = chat.profile {
                EmptyInboxUsernameRow(username: profile.username)
                if DeveloperContactPolicy.shouldShow(for: chat) {
                    DeveloperContactCard(
                        busy: developerBusy,
                        errorMessage: developerError,
                        action: onStartDeveloperChat
                    )
                }
                VStack(spacing: 10) {
                    Button(action: onInviteFriend) {
                        Label("Invite a friend", systemImage: "person.badge.plus")
                            .font(.body.weight(.semibold))
                            .frame(maxWidth: 280, minHeight: 48)
                    }
                    .buttonStyle(VipiProminentButtonStyle(cornerRadius: 14, verticalPadding: 0))
                    .accessibilityIdentifier("inbox-invite-friend")

                    Button(action: onFindUsername) {
                        Label("Find by username", systemImage: "magnifyingglass")
                            .font(.body.weight(.medium))
                            .frame(maxWidth: 280, minHeight: 48)
                    }
                    .buttonStyle(.bordered)
                    .accessibilityIdentifier("inbox-find-username")

                    if canCreateGroup {
                        Button(action: onCreateGroup) {
                            Label("Create a group", systemImage: "person.3")
                                .font(.body.weight(.medium))
                                .frame(maxWidth: 280, minHeight: 48)
                        }
                        .buttonStyle(.bordered)
                        .accessibilityIdentifier("inbox-create-group")
                    }
                }
            }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .padding(.vertical, showNotificationCard ? 16 : 48)
    }
}
