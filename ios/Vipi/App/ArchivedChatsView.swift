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
    @State private var pendingBlockPeers: [UUID] = []
    @State private var showBlockConfirm = false
    @State private var bulkBusy = false
    @State private var bulkError: String?
    @State private var skippedOwnerNotice: String?
    @State private var dummyFilter: HomeInboxFilter = .standard(.all)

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
        let visibleIDs = rows.map(\.id)
        let selectedRows = selectedConversations(from: rows)
        let allVisibleSelected = BulkSelectionHelper.allSelected(visible: visibleIDs, selected: selectedIDs)
        ZStack {
            ConversationWallpaperBackdropView(
                mode: state.immersionMode,
                motionEnabled: state.animateConversationBackground,
                listSurface: true
            )
            .ignoresSafeArea()
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if selectionMode && !rows.isEmpty {
                        Button(allVisibleSelected ? "Deselect all" : "Select all") {
                            selectedIDs = BulkSelectionHelper.toggledSelection(
                                visible: visibleIDs, selected: selectedIDs)
                        }
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(minHeight: 44, alignment: .leading)
                        .disabled(bulkBusy)
                        .accessibilityIdentifier("archived-select-all-toggle")
                    }
                    if bulkBusy || bulkError != nil || skippedOwnerNotice != nil {
                        BulkOperationBanner(
                            busy: bulkBusy,
                            errorMessage: bulkError,
                            skippedNotice: skippedOwnerNotice,
                            onDismissError: { bulkError = nil },
                            onDismissSkipped: { skippedOwnerNotice = nil }
                        )
                    }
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
                    .disabled(bulkBusy)
                    .accessibilityIdentifier("archived-select-toggle")
                }
            }
        }
        .modifier(
            HomeChatListModifiers(
                chat: chat,
                groupSession: groupSession,
                baseInboxIsEmpty: rows.isEmpty,
                hasNoAccountChats: false,
                visibleIDs: visibleIDs,
                selectedRows: selectedRows,
                isArchivedContext: true,
                selectionMode: $selectionMode,
                selectedIDs: $selectedIDs,
                filter: $dummyFilter,
                showPinLimitNotice: $showPinLimitNotice,
                pendingDestructive: $pendingDestructive,
                showDestructiveConfirm: $showDestructiveConfirm,
                pendingBlockPeers: $pendingBlockPeers,
                showBlockConfirm: $showBlockConfirm,
                bulkBusy: $bulkBusy,
                bulkError: $bulkError,
                skippedOwnerNotice: $skippedOwnerNotice
            )
        )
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
                    isNoAccountPeer: chat.isGuestPeer(thread.peer),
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
