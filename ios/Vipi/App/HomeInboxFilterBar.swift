import SwiftUI

/// Compact, 375pt iPhone SE–safe filter chip strip (`All` | `Unread` | `Groups`) plus `Select` toggle.
/// Placed inside the scroll content below header/search so the navigation bar stays uncluttered.
struct HomeInboxFilterBar: View {
    @Binding var filterMode: ChatListFilterMode
    @Binding var selectionMode: Bool
    let onClearSelection: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    filterChip(mode: .all, title: "All")
                    filterChip(mode: .unread, title: "Unread")
                    filterChip(mode: .groups, title: "Groups")
                }
                .padding(.vertical, 2)
            }
            Button {
                if selectionMode {
                    onClearSelection()
                }
                selectionMode.toggle()
            } label: {
                let toggleKey: LocalizedStringKey = selectionMode ? "Done" : "Select"
                Text(toggleKey)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .fixedSize(horizontal: true, vertical: false)
                    .padding(.horizontal, 10)
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("inbox-select-toggle")
        }
    }

    private func filterChip(mode: ChatListFilterMode, title: LocalizedStringKey) -> some View {
        let selected = filterMode == mode
        return Button {
            filterMode = mode
        } label: {
            Text(title)
                .font(.subheadline.weight(selected ? .semibold : .medium))
                .foregroundStyle(selected ? VipiDesign.onHighlight : VipiDesign.ink)
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .frame(minHeight: 36)
                .background(
                    selected ? VipiDesign.highlight : VipiDesign.surface,
                    in: Capsule()
                )
                .overlay {
                    Capsule()
                        .strokeBorder(
                            selected ? Color.clear : VipiPalette.color(.outline).opacity(0.45),
                            lineWidth: 1
                        )
                }
                .fixedSize(horizontal: true, vertical: false)
                .frame(minHeight: 44)
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
        .accessibilityIdentifier("inbox-filter-\(mode.rawValue)")
    }
}

/// Compact row pinned at the top of the inbox when one or more chats are archived.
struct ArchivedChatsRow: View {
    let count: Int
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: "archivebox")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .frame(width: 28, height: 28)
                    .accessibilityHidden(true)
                Text("Archived (\(count))")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Spacer(minLength: 8)
                Image(systemName: "chevron.forward")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .accessibilityHidden(true)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
            .contentShape(RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("inbox-archived-row")
    }
}

/// Bottom safe-area action bar for bulk chat-list actions (optimized for 100+ chats).
struct HomeInboxBulkActionBar: View {
    let selectedCount: Int
    let isArchivedContext: Bool
    let allSelectedMuted: Bool
    let allSelectedUnread: Bool
    let onArchiveOrUnarchive: () -> Void
    let onMuteOrUnmute: () -> Void
    let onReadOrUnread: () -> Void
    let onDelete: () -> Void

    private var enabled: Bool { selectedCount > 0 }

    var body: some View {
        HStack(spacing: 4) {
            barButton(
                title: isArchivedContext ? Text("Unarchive") : Text("Archive"),
                systemImage: isArchivedContext ? "tray.and.arrow.up" : "archivebox",
                tint: VipiDesign.ink,
                action: onArchiveOrUnarchive
            )
            .accessibilityIdentifier("inbox-bulk-archive")
            barButton(
                title: allSelectedMuted ? Text("Unmute") : Text("Mute"),
                systemImage: allSelectedMuted ? "bell" : "bell.slash",
                tint: VipiDesign.ink,
                action: onMuteOrUnmute
            )
            .accessibilityIdentifier("inbox-bulk-mute")
            barButton(
                title: allSelectedUnread ? Text("Read") : Text("Unread"),
                systemImage: allSelectedUnread ? "envelope.open" : "envelope.badge",
                tint: VipiDesign.ink,
                action: onReadOrUnread
            )
            .accessibilityIdentifier("inbox-bulk-read")
            barButton(
                title: selectedCount > 0 ? Text("Delete (\(selectedCount))") : Text("Delete"),
                systemImage: "trash",
                tint: VipiPalette.color(.failed),
                action: onDelete
            )
            .accessibilityIdentifier("inbox-bulk-delete")
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .background(.regularMaterial)
        .overlay(alignment: .top) {
            Divider()
        }
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.5)
    }

    private func barButton(
        title: Text,
        systemImage: String,
        tint: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(spacing: 3) {
                Image(systemName: systemImage)
                    .font(.body.weight(.semibold))
                title
                    .font(.caption2.weight(.medium))
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            .foregroundStyle(tint)
            .frame(maxWidth: .infinity, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Pure chat-list partitioning and sorting helpers shared by `HomeView` and `ArchivedChatsView`.
enum InboxListLayout {
    @MainActor
    static func splitAndSort(
        all: [InboxConversation],
        chat: ChatSession?
    ) -> (main: [InboxConversation], archivedCount: Int) {
        guard let chat, !chat.isGuestAccount else {
            return (all.sorted(by: InboxConversation.order), 0)
        }
        var main: [InboxConversation] = []
        var archivedCount = 0
        for item in all {
            if item.listPrefs(chat: chat).archived {
                archivedCount += 1
            } else {
                main.append(item)
            }
        }
        main.sort { lhs, rhs in
            let lPrefs = lhs.listPrefs(chat: chat)
            let rPrefs = rhs.listPrefs(chat: chat)
            return ChatListRules.isMainOrderedBefore(
                lhsPinnedAtMs: lPrefs.pinned_at_ms,
                lhsTimestampMs: lhs.timestamp ?? .min,
                lhsKey: lhs.sortStorageKey,
                rhsPinnedAtMs: rPrefs.pinned_at_ms,
                rhsTimestampMs: rhs.timestamp ?? .min,
                rhsKey: rhs.sortStorageKey
            )
        }
        return (main, archivedCount)
    }

    @MainActor
    static func toggleArchive(_ item: InboxConversation, archived: Bool, chat: ChatSession) {
        switch item {
        case .friend(let thread): chat.setArchived(archived, direct: thread.peer)
        case .group(let group, _): chat.setArchived(archived, group: group.id)
        }
    }

    @MainActor
    static func toggleMute(_ item: InboxConversation, muted: Bool, chat: ChatSession) {
        switch item {
        case .friend(let thread): chat.setMuted(muted, direct: thread.peer)
        case .group(let group, _): chat.setMuted(muted, group: group.id)
        }
    }

    @MainActor
    static func toggleRead(_ item: InboxConversation, markUnread: Bool, chat: ChatSession) {
        switch item {
        case .friend(let thread): chat.markDirectReadOrUnread(peer: thread.peer, markUnread: markUnread)
        case .group(let group, _): chat.markGroupReadOrUnread(groupID: group.id, markUnread: markUnread)
        }
    }

    @MainActor
    static func togglePin(_ item: InboxConversation, chat: ChatSession) -> ChatListPinDecision {
        switch item {
        case .friend(let thread): return chat.togglePin(direct: thread.peer)
        case .group(let group, _): return chat.togglePin(group: group.id)
        }
    }
}

/// Shared confirmation copy and destructive execution for single and bulk inbox delete/leave actions.
enum InboxBulkActions {
    static func confirmationTitle(for targets: [InboxConversation]) -> String {
        if targets.count == 1, let only = targets.first {
            return only.isGroup ? String(localized: "Leave group") : String(localized: "Delete chat")
        }
        return String(localized: "Delete \(targets.count) chats?")
    }

    static func confirmationButtonLabel(for targets: [InboxConversation]) -> String {
        if targets.count == 1, let only = targets.first {
            return only.isGroup ? String(localized: "Leave group") : String(localized: "Delete chat")
        }
        return String(localized: "Delete (\(targets.count))")
    }

    static func confirmationMessage(for targets: [InboxConversation]) -> String {
        if targets.count == 1, targets.first?.isGroup == true {
            return String(localized: "You’ll leave this group and remove its messages from this device.")
        }
        if targets.contains(where: \.isGroup) {
            return String(
                localized:
                    "Selected direct chats will be deleted from this device, and you’ll leave selected groups."
            )
        }
        return String(localized: "This deletes local chat history from this device.")
    }

    @MainActor
    static func executeDestructive(
        _ targets: [InboxConversation],
        chat: ChatSession,
        groups: GroupsSession?
    ) async {
        for item in targets {
            switch item {
            case .friend(let thread):
                try? await chat.deleteConversationAsync(thread.peer)
            case .group(let group, _):
                _ = await groups?.leave(group)
            }
        }
        chat.scheduleBadgeReconciliation()
    }
}

/// Extracted chat-list modifiers keeping `HomeView.body` fast to type-check under Swift 6.
struct HomeChatListModifiers: ViewModifier {
    let chat: ChatSession?
    let groupSession: GroupsSession?
    let baseInboxIsEmpty: Bool
    let visibleIDs: [HomeDestination]
    let selectedRows: [InboxConversation]
    @Binding var selectionMode: Bool
    @Binding var selectedIDs: Set<HomeDestination>
    @Binding var filterMode: ChatListFilterMode
    @Binding var showPinLimitNotice: Bool
    @Binding var pendingDestructive: [InboxConversation]
    @Binding var showDestructiveConfirm: Bool

    func body(content: Content) -> some View {
        content
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if selectionMode, let chat, !chat.isGuestAccount {
                    let allMuted = !selectedRows.isEmpty && selectedRows.allSatisfy { $0.listPrefs(chat: chat).muted }
                    let allUnread =
                        !selectedRows.isEmpty
                        && selectedRows.allSatisfy {
                            ChatListRules.showsUnread(
                                realUnread: $0.realUnreadCount,
                                manualUnread: $0.listPrefs(chat: chat).manual_unread
                            )
                        }
                    HomeInboxBulkActionBar(
                        selectedCount: selectedRows.count,
                        isArchivedContext: false,
                        allSelectedMuted: allMuted,
                        allSelectedUnread: allUnread,
                        onArchiveOrUnarchive: {
                            for item in selectedRows {
                                InboxListLayout.toggleArchive(item, archived: true, chat: chat)
                            }
                            selectedIDs.removeAll()
                            selectionMode = false
                        },
                        onMuteOrUnmute: {
                            for item in selectedRows {
                                InboxListLayout.toggleMute(item, muted: !allMuted, chat: chat)
                            }
                            selectedIDs.removeAll()
                            selectionMode = false
                        },
                        onReadOrUnread: {
                            for item in selectedRows {
                                InboxListLayout.toggleRead(item, markUnread: !allUnread, chat: chat)
                            }
                            selectedIDs.removeAll()
                            selectionMode = false
                        },
                        onDelete: {
                            pendingDestructive = selectedRows
                            showDestructiveConfirm = !selectedRows.isEmpty
                        }
                    )
                }
            }
            .confirmationDialog(
                InboxBulkActions.confirmationTitle(for: pendingDestructive),
                isPresented: $showDestructiveConfirm,
                titleVisibility: .visible
            ) {
                Button(InboxBulkActions.confirmationButtonLabel(for: pendingDestructive), role: .destructive) {
                    let targets = pendingDestructive
                    pendingDestructive = []
                    selectedIDs.removeAll()
                    selectionMode = false
                    if let chat {
                        Task {
                            await InboxBulkActions.executeDestructive(targets, chat: chat, groups: groupSession)
                        }
                    }
                }
                Button("Cancel", role: .cancel) {
                    pendingDestructive = []
                }
            } message: {
                Text(InboxBulkActions.confirmationMessage(for: pendingDestructive))
            }
            .task(id: showPinLimitNotice) {
                guard showPinLimitNotice else { return }
                try? await Task.sleep(for: .seconds(3))
                if !Task.isCancelled { showPinLimitNotice = false }
            }
            .onChange(of: visibleIDs) { _, ids in
                selectedIDs.formIntersection(Set(ids))
                if ids.isEmpty && baseInboxIsEmpty { selectionMode = false }
            }
            .onChange(of: chat?.isGuestAccount == true) { _, isGuest in
                guard isGuest else { return }
                selectedIDs.removeAll()
                selectionMode = false
                filterMode = .all
            }
    }
}

/// Pure visibility gate determining when pending group invitations surface on `HomeView`.
enum HomeGroupInvitationsVisibility {
    static func shouldShow(
        invitationCount: Int,
        hasGroupSession: Bool,
        isSearching: Bool,
        isGuest: Bool
    ) -> Bool {
        hasGroupSession && invitationCount > 0 && !isSearching && !isGuest
    }
}

/// Compact, 375pt iPhone SE–safe pending group invitations section rendered in `HomeView`.
struct HomeGroupInvitationsSection: View {
    let groups: GroupsSession

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Invitations")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
            if let notice = groups.notice {
                VStack(alignment: .leading, spacing: 8) {
                    Text(notice)
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.destructiveText)
                        .fixedSize(horizontal: false, vertical: true)
                    Button("Try again") {
                        Task { await groups.refresh() }
                    }
                    .font(.subheadline.weight(.semibold))
                    .frame(minHeight: 44, alignment: .leading)
                    .accessibilityIdentifier("home-group-invite-retry")
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
                .overlay {
                    RoundedRectangle(cornerRadius: 12)
                        .strokeBorder(VipiDesign.destructiveText.opacity(0.35), lineWidth: 1)
                }
                .accessibilityIdentifier("home-group-invite-notice")
            }
            ForEach(groups.invitations) { invitation in
                let idSuffix = invitation.id.uuidString.lowercased()
                VStack(alignment: .leading, spacing: 10) {
                    Text(invitation.title)
                        .font(.headline)
                        .foregroundStyle(VipiDesign.ink)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(
                        "You’re invited to join. You’ll receive messages sent after you join; earlier messages stay private."
                    )
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 10) {
                        Button {
                            Task { await groups.answer(invitation, accept: true) }
                        } label: {
                            Text("Join group")
                                .lineLimit(1)
                                .minimumScaleFactor(0.85)
                                .frame(minHeight: 44)
                        }
                        .buttonStyle(VipiProminentButtonStyle(cornerRadius: 10, verticalPadding: 0))
                        .accessibilityIdentifier("home-group-invite-join-\(idSuffix)")
                        Button {
                            Task { await groups.answer(invitation, accept: false) }
                        } label: {
                            Text("Decline")
                                .lineLimit(1)
                                .minimumScaleFactor(0.85)
                                .frame(minHeight: 30)
                        }
                        .buttonStyle(.bordered)
                        .frame(minHeight: 44)
                        .accessibilityIdentifier("home-group-invite-decline-\(idSuffix)")
                    }
                    .disabled(groups.busy)
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
                .overlay {
                    RoundedRectangle(cornerRadius: 14)
                        .strokeBorder(VipiPalette.color(.outline).opacity(0.35), lineWidth: 1)
                }
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier("home-group-invitation-\(idSuffix)")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("home-group-invitations")
    }
}

/// Compact inline notice surfaced when a user attempts to pin a 6th conversation.
struct PinLimitNoticeBanner: View {
    let onDismiss: () -> Void

    var body: some View {
        Button(action: onDismiss) {
            HStack(spacing: 8) {
                Image(systemName: "pin.slash")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityHidden(true)
                Text("You can pin up to 5 chats.")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 4)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
            .overlay {
                RoundedRectangle(cornerRadius: 12)
                    .strokeBorder(VipiDesign.highlight.opacity(0.35), lineWidth: 1)
            }
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("inbox-pin-limit-notice")
    }
}
