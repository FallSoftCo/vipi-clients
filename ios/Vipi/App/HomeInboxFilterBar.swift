import SwiftUI

/// Compact, 375pt iPhone SE–safe filter chip strip (`All` | `Unread` | `Groups` | conditional `No account`)
/// plus `Select` / `Done` and `Select all` / `Deselect all` toggles.
struct HomeInboxFilterBar: View {
    @Binding var filter: HomeInboxFilter
    @Binding var selectionMode: Bool
    let hasNoAccountChats: Bool
    let allVisibleSelected: Bool
    let hasVisibleRows: Bool
    let onSelectAllToggle: () -> Void
    let onClearSelection: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        filterChip(target: .standard(.all), icon: nil, title: "All")
                        filterChip(target: .standard(.unread), icon: nil, title: "Unread")
                        filterChip(target: .standard(.groups), icon: nil, title: "Groups")
                        if hasNoAccountChats {
                            filterChip(
                                target: .noAccount,
                                icon: "person.crop.circle.dashed",
                                title: "No account"
                            )
                        }
                    }
                    .padding(.vertical, 2)
                    .padding(.trailing, 4)
                }
                .scrollBounceBehavior(.basedOnSize)
                .frame(maxWidth: .infinity, alignment: .leading)
                .clipped()
                .accessibilityIdentifier("inbox-filter-scroll")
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
                        .contentTransition(.identity)
                        .transaction { $0.animation = nil }
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, 10)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .layoutPriority(1)
                .accessibilityIdentifier("inbox-select-toggle")
            }
            if selectionMode {
                Button(action: onSelectAllToggle) {
                    let key: LocalizedStringKey = allVisibleSelected ? "Deselect all" : "Select all"
                    Text(key)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(!hasVisibleRows)
                .accessibilityIdentifier("inbox-select-all-toggle")
            }
        }
    }

    private func filterChip(
        target: HomeInboxFilter,
        icon: String?,
        title: LocalizedStringKey
    ) -> some View {
        let selected = filter == target
        return Button {
            filter = target
        } label: {
            HStack(spacing: 5) {
                if let icon {
                    Image(systemName: icon)
                        .font(.caption.weight(.medium))
                        .accessibilityHidden(true)
                }
                Text(title)
                    .font(.subheadline.weight(selected ? .semibold : .medium))
            }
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
        .accessibilityIdentifier("inbox-filter-\(target.rawValue)")
    }
}

/// Compact row placed at the bottom of the chat list when one or more chats are archived.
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

/// Bottom safe-area action bar for bulk chat-list actions (375pt iPhone SE–safe & 100+ chats).
struct HomeInboxBulkActionBar: View {
    let selectedCount: Int
    let isArchivedContext: Bool
    let allSelectedMuted: Bool
    let allSelectedUnread: Bool
    var anySelectedPinned = false
    var hasSelectedDirectPeers = false
    var isBusy = false
    var onUnpin: (() -> Void)? = nil
    let onArchiveOrUnarchive: () -> Void
    let onMuteOrUnmute: () -> Void
    let onReadOrUnread: () -> Void
    var onBlock: (() -> Void)? = nil
    let onDelete: () -> Void

    private var enabled: Bool { selectedCount > 0 && !isBusy }

    var body: some View {
        Group {
            ViewThatFits(in: .horizontal) {
                actionButtons(flexible: true)
                ScrollView(.horizontal, showsIndicators: false) {
                    actionButtons(flexible: false)
                }
            }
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

    private func actionButtons(flexible: Bool) -> some View {
        HStack(spacing: 4) {
            if anySelectedPinned, let onUnpin {
                barButton(
                    title: Text("Unpin"),
                    systemImage: "pin.slash",
                    tint: VipiDesign.ink,
                    flexible: flexible,
                    action: onUnpin
                )
                .accessibilityIdentifier("inbox-bulk-unpin")
            }
            barButton(
                title: isArchivedContext ? Text("Unarchive") : Text("Archive"),
                systemImage: isArchivedContext ? "tray.and.arrow.up" : "archivebox",
                tint: VipiDesign.ink,
                flexible: flexible,
                action: onArchiveOrUnarchive
            )
            .accessibilityIdentifier("inbox-bulk-archive")
            barButton(
                title: allSelectedMuted ? Text("Unmute") : Text("Mute"),
                systemImage: allSelectedMuted ? "bell" : "bell.slash",
                tint: VipiDesign.ink,
                flexible: flexible,
                action: onMuteOrUnmute
            )
            .accessibilityIdentifier("inbox-bulk-mute")
            barButton(
                title: allSelectedUnread ? Text("Read") : Text("Unread"),
                systemImage: allSelectedUnread ? "envelope.open" : "envelope.badge",
                tint: VipiDesign.ink,
                flexible: flexible,
                action: onReadOrUnread
            )
            .accessibilityIdentifier("inbox-bulk-read")
            if hasSelectedDirectPeers, let onBlock {
                barButton(
                    title: Text("Block"),
                    systemImage: "nosign",
                    tint: VipiDesign.destructiveText,
                    flexible: flexible,
                    action: onBlock
                )
                .accessibilityIdentifier("inbox-bulk-block")
            }
            barButton(
                title: selectedCount > 0 ? Text("Delete (\(selectedCount))") : Text("Delete"),
                systemImage: "trash",
                tint: VipiDesign.destructiveText,
                flexible: flexible,
                action: onDelete
            )
            .accessibilityIdentifier("inbox-bulk-delete")
        }
    }

    private func barButton(
        title: Text,
        systemImage: String,
        tint: Color,
        flexible: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(spacing: 3) {
                if isBusy {
                    ProgressView().controlSize(.small)
                } else {
                    Image(systemName: systemImage)
                        .font(.body.weight(.semibold))
                }
                title
                    .font(.caption2.weight(.medium))
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            .foregroundStyle(tint)
            .padding(.horizontal, flexible ? 2 : 10)
            .frame(minWidth: flexible ? nil : 62, maxWidth: flexible ? .infinity : nil, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Inline status banner surfacing bulk progress, errors, and skipped sole-owner groups.
struct BulkOperationBanner: View {
    let busy: Bool
    let errorMessage: String?
    let skippedNotice: String?
    let onDismissError: () -> Void
    let onDismissSkipped: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if busy {
                HStack(spacing: 10) {
                    ProgressView()
                    Text("Updating chats…")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
                .accessibilityIdentifier("inbox-bulk-progress")
            }
            if let errorMessage {
                bannerCard(
                    icon: "exclamationmark.triangle.fill",
                    text: errorMessage,
                    tint: VipiDesign.destructiveText,
                    id: "inbox-bulk-error",
                    onDismiss: onDismissError
                )
            }
            if let skippedNotice {
                bannerCard(
                    icon: "person.badge.shield.checkmark",
                    text: skippedNotice,
                    tint: VipiDesign.highlight,
                    id: "inbox-bulk-sole-owner-notice",
                    onDismiss: onDismissSkipped
                )
            }
        }
    }

    private func bannerCard(
        icon: String,
        text: String,
        tint: Color,
        id: String,
        onDismiss: @escaping () -> Void
    ) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: icon)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(tint)
                .padding(.top, 2)
                .accessibilityHidden(true)
            Text(verbatim: text)
                .font(.subheadline)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 4)
            Button("Dismiss", action: onDismiss)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
                .frame(minHeight: 44)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 6)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
        .overlay {
            RoundedRectangle(cornerRadius: 12)
                .strokeBorder(tint.opacity(0.35), lineWidth: 1)
        }
        .accessibilityIdentifier(id)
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

    struct DestructiveOutcome: Equatable, Sendable {
        let deletedDirectCount: Int
        let leftGroupCount: Int
        let skippedSoleOwnerTitles: [String]
        let errorMessage: String?

        var skippedNotice: String? {
            guard !skippedSoleOwnerTitles.isEmpty else { return nil }
            let joined = skippedSoleOwnerTitles.joined(separator: ", ")
            return String(localized: "Transfer ownership before leaving: \(joined).")
        }

        var shouldClearSelection: Bool { errorMessage == nil }
    }

    static func isSoleOwnerGroup(_ group: GroupSnapshot, account: UUID) -> Bool {
        group.role(for: account) == .owner && group.effectiveMemberCount > 1
    }

    static func blockConfirmationTitle(directCount: Int) -> String {
        directCount == 1
            ? String(localized: "Block 1 person?")
            : String(localized: "Block \(directCount) people?")
    }

    static func blockConfirmationMessage(directCount: Int, includesGroups: Bool) -> String {
        if includesGroups {
            return String(
                localized:
                    "Selected direct peers won’t be able to message you again. Groups won’t be blocked; use Delete to leave them."
            )
        }
        return String(localized: "Selected people won’t be able to message you again.")
    }

    @MainActor
    static func executeDestructive(
        _ targets: [InboxConversation],
        chat: ChatSession,
        groups: GroupsSession?
    ) async -> DestructiveOutcome {
        var directPeers: [UUID] = []
        var groupTargets: [GroupSnapshot] = []
        for item in targets {
            switch item {
            case .friend(let thread): directPeers.append(thread.peer)
            case .group(let group, _): groupTargets.append(group)
            }
        }
        var deletedDirectCount = 0
        var leftGroupCount = 0
        var skippedOwners: [String] = []
        var errors: [String] = []

        if !directPeers.isEmpty {
            do {
                deletedDirectCount = try await chat.deleteConversationsBatchAsync(directPeers)
            } catch is CancellationError {
                return DestructiveOutcome(
                    deletedDirectCount: 0,
                    leftGroupCount: 0,
                    skippedSoleOwnerTitles: [],
                    errorMessage: nil
                )
            } catch {
                errors.append(ChatSession.explanation(error))
            }
        }

        if let groups {
            for group in groupTargets {
                if isSoleOwnerGroup(group, account: groups.account) {
                    let title = group.title.trimmingCharacters(in: .whitespacesAndNewlines)
                    skippedOwners.append(title.isEmpty ? String(localized: "Group") : title)
                    continue
                }
                let ok = await groups.leave(group)
                if ok {
                    leftGroupCount += 1
                } else {
                    errors.append(groups.notice ?? String(localized: "Couldn’t leave selected group."))
                }
            }
        } else if !groupTargets.isEmpty {
            errors.append(String(localized: "Couldn’t leave selected group."))
        }

        chat.scheduleBadgeReconciliation()
        return DestructiveOutcome(
            deletedDirectCount: deletedDirectCount,
            leftGroupCount: leftGroupCount,
            skippedSoleOwnerTitles: skippedOwners,
            errorMessage: errors.first
        )
    }

    static func splitTargets(_ targets: [InboxConversation]) -> (directPeers: [UUID], groupIDs: [UUID]) {
        var directPeers: [UUID] = []
        var groupIDs: [UUID] = []
        for item in targets {
            switch item {
            case .friend(let thread): directPeers.append(thread.peer)
            case .group(let group, _): groupIDs.append(group.id)
            }
        }
        return (directPeers, groupIDs)
    }
}

/// Extracted chat-list modifiers keeping `HomeView.body` fast to type-check under Swift 6.
struct HomeChatListModifiers: ViewModifier {
    let chat: ChatSession?
    let groupSession: GroupsSession?
    let baseInboxIsEmpty: Bool
    let hasNoAccountChats: Bool
    let visibleIDs: [HomeDestination]
    let selectedRows: [InboxConversation]
    let isArchivedContext: Bool
    @Binding var selectionMode: Bool
    @Binding var selectedIDs: Set<HomeDestination>
    @Binding var filter: HomeInboxFilter
    @Binding var showPinLimitNotice: Bool
    @Binding var pendingDestructive: [InboxConversation]
    @Binding var showDestructiveConfirm: Bool
    @Binding var pendingBlockPeers: [UUID]
    @Binding var showBlockConfirm: Bool
    @Binding var bulkBusy: Bool
    @Binding var bulkError: String?
    @Binding var skippedOwnerNotice: String?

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
                    let anyPinned = selectedRows.contains { $0.listPrefs(chat: chat).isPinned }
                    let directPeers = InboxBulkActions.splitTargets(selectedRows).directPeers
                    HomeInboxBulkActionBar(
                        selectedCount: selectedRows.count,
                        isArchivedContext: isArchivedContext,
                        allSelectedMuted: allMuted,
                        allSelectedUnread: allUnread,
                        anySelectedPinned: anyPinned,
                        hasSelectedDirectPeers: !directPeers.isEmpty,
                        isBusy: bulkBusy,
                        onUnpin: { runBulkPrefs(.unpin, rows: selectedRows, chat: chat) },
                        onArchiveOrUnarchive: {
                            runBulkPrefs(.archive(!isArchivedContext), rows: selectedRows, chat: chat)
                        },
                        onMuteOrUnmute: { runBulkPrefs(.mute(!allMuted), rows: selectedRows, chat: chat) },
                        onReadOrUnread: {
                            runBulkPrefs(.markReadOrUnread(markUnread: !allUnread), rows: selectedRows, chat: chat)
                        },
                        onBlock: {
                            pendingBlockPeers = directPeers
                            showBlockConfirm = !directPeers.isEmpty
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
                    runDestructive(targets)
                }
                Button("Cancel", role: .cancel) {
                    pendingDestructive = []
                }
            } message: {
                Text(InboxBulkActions.confirmationMessage(for: pendingDestructive))
            }
            .confirmationDialog(
                InboxBulkActions.blockConfirmationTitle(directCount: pendingBlockPeers.count),
                isPresented: $showBlockConfirm,
                titleVisibility: .visible
            ) {
                Button(String(localized: "Block (\(pendingBlockPeers.count))"), role: .destructive) {
                    let peers = pendingBlockPeers
                    pendingBlockPeers = []
                    runBulkBlock(peers)
                }
                Button("Cancel", role: .cancel) {
                    pendingBlockPeers = []
                }
            } message: {
                Text(
                    InboxBulkActions.blockConfirmationMessage(
                        directCount: pendingBlockPeers.count,
                        includesGroups: selectedRows.contains(where: \.isGroup)
                    )
                )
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
            .onChange(of: hasNoAccountChats) { _, available in
                if !available && filter == .noAccount { filter = .standard(.all) }
            }
            .onChange(of: chat?.isGuestAccount == true) { _, isGuest in
                guard isGuest else { return }
                selectedIDs.removeAll()
                selectionMode = false
                filter = .standard(.all)
            }
    }

    private func runBulkPrefs(_ action: BulkChatListAction, rows: [InboxConversation], chat: ChatSession) {
        guard !bulkBusy, !rows.isEmpty else { return }
        let split = InboxBulkActions.splitTargets(rows)
        bulkBusy = true
        bulkError = nil
        Task {
            defer { bulkBusy = false }
            do {
                try await chat.bulkUpdateConversationsAsync(
                    directPeers: split.directPeers,
                    groupIDs: split.groupIDs,
                    action: action
                )
                selectedIDs.removeAll()
                selectionMode = false
            } catch is CancellationError {
                return
            } catch {
                bulkError = ChatSession.explanation(error)
            }
        }
    }

    private func runBulkBlock(_ peers: [UUID]) {
        guard !bulkBusy, !peers.isEmpty, let chat else { return }
        bulkBusy = true
        bulkError = nil
        Task {
            defer { bulkBusy = false }
            do {
                _ = try await chat.blockPeersBatch(peers, deleteLocalChats: false)
                selectedIDs.removeAll()
                selectionMode = false
            } catch is CancellationError {
                return
            } catch {
                bulkError = ChatSession.explanation(error)
            }
        }
    }

    private func runDestructive(_ targets: [InboxConversation]) {
        guard !bulkBusy, !targets.isEmpty, let chat else { return }
        bulkBusy = true
        bulkError = nil
        skippedOwnerNotice = nil
        Task {
            defer { bulkBusy = false }
            let outcome = await InboxBulkActions.executeDestructive(targets, chat: chat, groups: groupSession)
            if let notice = outcome.skippedNotice {
                skippedOwnerNotice = notice
            }
            if let errorMessage = outcome.errorMessage {
                bulkError = errorMessage
            }
            if outcome.shouldClearSelection {
                selectedIDs.removeAll()
                selectionMode = false
            }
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
    var contacts: [UUID: ChatProfile] = [:]

    static func inviterLabel(for profile: ChatProfile?) -> String? {
        guard let profile else { return nil }
        let name = profile.display_name.trimmingCharacters(in: .whitespacesAndNewlines)
        let handle = profile.username.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "@"))
        if !name.isEmpty && !handle.isEmpty { return "\(name) (@\(handle))" }
        if !name.isEmpty { return name }
        if !handle.isEmpty { return "@\(handle)" }
        return nil
    }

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
                let inviter = Self.inviterLabel(for: contacts[invitation.invited_by])
                VStack(alignment: .leading, spacing: 10) {
                    Text(invitation.title)
                        .font(.headline)
                        .foregroundStyle(VipiDesign.ink)
                        .fixedSize(horizontal: false, vertical: true)
                    if let inviter {
                        Text(String(localized: "Invited by \(inviter)"))
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(VipiDesign.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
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
