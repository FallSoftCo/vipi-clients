import SwiftUI
import VipiCore

/// Dedicated screen displaying archived direct and group chats with full swipe, context menu,
/// and bulk-selection management.
struct ArchivedChatsView: View {
    let chat: ChatSession
    let onOpen: (HomeDestination) -> Void

    @Environment(AppState.self) private var state
    @State private var selectionMode = false
    @State private var selectedIDs: Set<HomeDestination> = []
    @State private var openSwipeID: HomeDestination?
    @State private var showPinLimitNotice = false
    @State private var pendingDestructive: [InboxConversation] = []
    @State private var showDestructiveConfirm = false

    private var groupSession: GroupsSession? { chat.groupComposeSession }

    private var archivedConversations: [InboxConversation] {
        let partitioned = MessageRequests.partitionThreads(
            chat.threads,
            blockedPeers: chat.blockedPeers,
            acceptedPeers: chat.acceptedPeers,
            pendingRequestPeers: chat.pendingRequestPeers
        )
        var items = partitioned.accepted.map(InboxConversation.friend)
        if let groups = groupSession {
            let joined = groups.groups.filter { $0.role(for: groups.account) != nil }
            items += joined.map { .group($0, groups.inboxSummaries[$0.id]) }
        }
        let archived = items.filter { $0.listPrefs(chat: chat).archived }
        return archived.sorted { lhs, rhs in
            let lTs = lhs.timestamp ?? .min
            let rTs = rhs.timestamp ?? .min
            if lTs != rTs { return lTs > rTs }
            return lhs.sortStorageKey < rhs.sortStorageKey
        }
    }

    private func selectedConversations(from rows: [InboxConversation]) -> [InboxConversation] {
        rows.filter { selectedIDs.contains($0.id) }
    }

    var body: some View {
        let rows = archivedConversations
        let selectedRows = selectedConversations(from: rows)
        ZStack {
            ConversationWaterScene(
                mode: state.immersionMode,
                motionEnabled: state.animateConversationBackground,
                listSurface: true
            )
            .ignoresSafeArea()
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if showPinLimitNotice {
                        PinLimitNoticeBanner {
                            showPinLimitNotice = false
                        }
                    }
                    if rows.isEmpty {
                        ContentUnavailableView {
                            Label("No archived chats", systemImage: "archivebox")
                        } description: {
                            Text("Chats you archive appear here.")
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 48)
                    } else {
                        LazyVStack(spacing: 0) {
                            ForEach(rows) { conversation in
                                archivedRow(conversation)
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 16)
                .frame(maxWidth: 680)
                .frame(maxWidth: .infinity)
            }
        }
        .navigationTitle("Archived")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !rows.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    let toggleKey: LocalizedStringKey = selectionMode ? "Done" : "Select"
                    Button(toggleKey) {
                        if selectionMode { selectedIDs.removeAll() }
                        selectionMode.toggle()
                    }
                    .accessibilityIdentifier("archived-select-toggle")
                }
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if selectionMode {
                HomeInboxBulkActionBar(
                    selectedCount: selectedRows.count,
                    isArchivedContext: true,
                    allSelectedMuted: !selectedRows.isEmpty
                        && selectedRows.allSatisfy { $0.listPrefs(chat: chat).muted },
                    allSelectedUnread: !selectedRows.isEmpty
                        && selectedRows.allSatisfy {
                            let prefs = $0.listPrefs(chat: chat)
                            return ChatListRules.showsUnread(
                                realUnread: $0.realUnreadCount,
                                manualUnread: prefs.manual_unread
                            )
                        },
                    onArchiveOrUnarchive: {
                        for item in selectedRows { setArchived(false, for: item) }
                        selectedIDs.removeAll()
                        selectionMode = false
                    },
                    onMuteOrUnmute: {
                        let nextMuted = !selectedRows.allSatisfy { $0.listPrefs(chat: chat).muted }
                        for item in selectedRows { setMuted(nextMuted, for: item) }
                        selectedIDs.removeAll()
                        selectionMode = false
                    },
                    onReadOrUnread: {
                        let allUnread = selectedRows.allSatisfy {
                            let prefs = $0.listPrefs(chat: chat)
                            return ChatListRules.showsUnread(
                                realUnread: $0.realUnreadCount,
                                manualUnread: prefs.manual_unread
                            )
                        }
                        for item in selectedRows { markReadOrUnread(markUnread: !allUnread, for: item) }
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
                Task { await InboxBulkActions.executeDestructive(targets, chat: chat, groups: groupSession) }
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
        .onChange(of: rows.map(\.id)) { _, validIDs in
            let validSet = Set(validIDs)
            selectedIDs.formIntersection(validSet)
            if validIDs.isEmpty { selectionMode = false }
        }
    }

    private func archivedRow(_ conversation: InboxConversation) -> some View {
        let prefs = conversation.listPrefs(chat: chat)
        let showsUnread = ChatListRules.showsUnread(
            realUnread: conversation.realUnreadCount,
            manualUnread: prefs.manual_unread
        )
        let actions = InboxRowActions(
            isPinned: prefs.isPinned,
            isMuted: prefs.muted,
            isArchived: true,
            showsUnread: showsUnread,
            isGroup: conversation.isGroup,
            isGuest: false,
            onOpen: { onOpen(conversation.id) },
            onTogglePin: {
                let decision: ChatListPinDecision
                switch conversation {
                case .friend(let thread):
                    decision = chat.togglePin(direct: thread.peer)
                case .group(let group, _):
                    decision = chat.togglePin(group: group.id)
                }
                if decision == .pinLimitReached { showPinLimitNotice = true }
            },
            onToggleRead: { markReadOrUnread(markUnread: !showsUnread, for: conversation) },
            onToggleMute: { setMuted(!prefs.muted, for: conversation) },
            onToggleArchive: { setArchived(false, for: conversation) },
            onRequestDestructive: {
                pendingDestructive = [conversation]
                showDestructiveConfirm = true
            }
        )
        return HomeInboxSwipeRow(
            id: conversation.id,
            accessibilityID: conversation.accessibilityID,
            selectionMode: selectionMode,
            isSelected: selectedIDs.contains(conversation.id),
            onToggleSelect: {
                if !selectedIDs.insert(conversation.id).inserted {
                    selectedIDs.remove(conversation.id)
                }
            },
            openSwipeID: $openSwipeID,
            actions: actions
        ) {
            switch conversation {
            case .friend(let thread):
                let ref = ConversationRef.direct(thread.peer)
                HomeConversationRow(
                    vault: chat.feedbackVault,
                    revision: chat.revision,
                    jpeg: chat.cachedAvatar(thread.peer),
                    name: chat.name(thread.peer),
                    thread: thread,
                    callMeRecord: chat.activeCallMeRecord(for: thread.peer),
                    listPrefs: prefs,
                    owner: chat.translationFor(ref),
                    expectedPair: .init(source: state.knownLanguage, target: chat.targetLanguage(ref))
                )
            case .group(let group, let summary):
                if let groups = groupSession {
                    HomeGroupInboxRow(group: group, summary: summary, groups: groups, listPrefs: prefs)
                }
            }
        }
    }

    private func setArchived(_ archived: Bool, for conversation: InboxConversation) {
        InboxListLayout.toggleArchive(conversation, archived: archived, chat: chat)
    }

    private func setMuted(_ muted: Bool, for conversation: InboxConversation) {
        InboxListLayout.toggleMute(conversation, muted: muted, chat: chat)
    }

    private func markReadOrUnread(markUnread: Bool, for conversation: InboxConversation) {
        InboxListLayout.toggleRead(conversation, markUnread: markUnread, chat: chat)
    }
}
