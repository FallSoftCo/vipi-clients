import SwiftUI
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
                return String(localized: "Unblock the developer in Settings to start a chat.")
            }
            if let shared = VipiErrorCopy.message(for: failure, context: .direct) {
                return shared
            }
        }
        return String(
            localized: "You appear to be offline. Check your connection and try again to reach the developer.")
    }
}

/// Visibility and plain-English copy policy for unified chat-style inbox prompt rows.
enum HomeInboxPromptPolicy {
    static let findFriendTitle = String(localized: "Find a friend")
    static let findFriendSubtitle = String(localized: "Search by username or send an invite")
    static let developerTitle = String(localized: "The developer")
    static let developerSubtitle = String(localized: "Share feedback or say hi")
    static let profileSetupTitle = String(localized: "Set up your profile")
    static let profileSetupSubtitle = String(localized: "Choose your look and name")

    static func hasCustomizedProfileOrLook(
        activeIdentity: MirrorIdentityDescriptor?,
        hasCompletedMeWizard: Bool,
        hasProfileAvatar: Bool
    ) -> Bool {
        if hasCompletedMeWizard || hasProfileAvatar { return true }
        guard let identity = activeIdentity else { return false }
        return identity.revision > 1 || !identity.parts.isEmpty || !identity.tints.isEmpty
    }

    static func shouldShowFindFriendRow(
        isReady: Bool,
        hasProfile: Bool,
        isGuestAccount: Bool,
        hasFriendChats: Bool,
        searching: Bool,
        selectionMode: Bool,
        isAllFilter: Bool
    ) -> Bool {
        isReady && hasProfile && !isGuestAccount && !hasFriendChats && !searching && !selectionMode && isAllFilter
    }

    static func shouldShowDeveloperRow(
        canShowDeveloperPolicy: Bool,
        isDismissed: Bool,
        showingPostClaimPrompt: Bool,
        isReady: Bool,
        hasProfile: Bool,
        isGuestAccount: Bool,
        searching: Bool,
        selectionMode: Bool,
        isAllFilter: Bool
    ) -> Bool {
        guard isReady, hasProfile, !isGuestAccount, !searching, !selectionMode, isAllFilter,
            !isDismissed, !showingPostClaimPrompt
        else { return false }
        return canShowDeveloperPolicy
    }

    static func shouldShowProfileSetupRow(
        isReady: Bool,
        hasProfile: Bool,
        isGuestAccount: Bool,
        isDismissed: Bool,
        activeIdentity: MirrorIdentityDescriptor?,
        hasCompletedMeWizard: Bool,
        hasProfileAvatar: Bool,
        searching: Bool,
        selectionMode: Bool,
        isAllFilter: Bool
    ) -> Bool {
        guard isReady, hasProfile, !isGuestAccount, !searching, !selectionMode, isAllFilter,
            !isDismissed
        else { return false }
        return !hasCustomizedProfileOrLook(
            activeIdentity: activeIdentity,
            hasCompletedMeWizard: hasCompletedMeWizard,
            hasProfileAvatar: hasProfileAvatar
        )
    }
}

/// Renders lightweight chat-style inbox prompt rows without boxed promo cards.
struct HomeInboxPromptRowsView: View {
    let showFindFriend: Bool
    let showDeveloper: Bool
    let showProfileSetup: Bool
    var showNotifications: Bool = false
    var developerBusy: Bool = false
    var developerError: String? = nil
    let onFindFriend: () -> Void
    let onStartDeveloperChat: () -> Void
    let onDismissDeveloper: () -> Void
    let onOpenProfileSetup: () -> Void
    let onDismissProfileSetup: () -> Void

    private var hasAnyRow: Bool {
        showFindFriend || showDeveloper || showProfileSetup || showNotifications
    }

    var body: some View {
        if hasAnyRow {
            let items = activeItems
            VStack(spacing: 0) {
                ForEach(Array(items.enumerated()), id: \.element) { index, item in
                    row(for: item)
                    if index < items.count - 1 {
                        Divider()
                            .opacity(0.4)
                            .padding(.leading, 60)
                    }
                }
            }
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("inbox-prompt-rows")
        }
    }

    private enum PromptItem: Hashable {
        case findFriend
        case developer
        case profileSetup
        case notifications
    }

    private var activeItems: [PromptItem] {
        var list: [PromptItem] = []
        if showFindFriend { list.append(.findFriend) }
        if showDeveloper { list.append(.developer) }
        if showProfileSetup { list.append(.profileSetup) }
        if showNotifications { list.append(.notifications) }
        return list
    }

    @ViewBuilder
    private func row(for item: PromptItem) -> some View {
        switch item {
        case .findFriend:
            HomeInboxActionRow(
                systemImage: "person.badge.plus",
                title: HomeInboxPromptPolicy.findFriendTitle,
                subtitle: HomeInboxPromptPolicy.findFriendSubtitle,
                rowIdentifier: "inbox-find-friend-row",
                action: onFindFriend
            )
        case .developer:
            HomeInboxActionRow(
                systemImage: "bubble.left.and.bubble.right",
                title: HomeInboxPromptPolicy.developerTitle,
                subtitle: HomeInboxPromptPolicy.developerSubtitle,
                busy: developerBusy,
                errorMessage: developerError,
                rowIdentifier: "developer-contact-row",
                dismissIdentifier: "developer-contact-dismiss",
                action: onStartDeveloperChat,
                onDismiss: onDismissDeveloper
            )
        case .profileSetup:
            HomeInboxActionRow(
                systemImage: "person.crop.circle",
                title: HomeInboxPromptPolicy.profileSetupTitle,
                subtitle: HomeInboxPromptPolicy.profileSetupSubtitle,
                rowIdentifier: "inbox-setup-profile-row",
                dismissIdentifier: "inbox-setup-profile-dismiss",
                action: onOpenProfileSetup,
                onDismiss: onDismissProfileSetup
            )
        case .notifications:
            NotificationInboxRow(
                coordinator: NotificationPromptCoordinator.shared,
                surface: .emptyInbox
            )
        }
    }
}
